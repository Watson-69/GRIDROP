namespace GripDrop.Core.Gesture;

using System.Diagnostics;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;

/// <summary>
/// Manages the localhost WebSocket connection to the Python GestureSidecar
/// and feeds LandmarkFrame payloads into IGestureStateSink.
/// If the sidecar crashes or fails to launch, gracefully notifies WPF so UI
/// falls back cleanly to buttons & drag-and-drop with a one-line notice.
/// </summary>
public sealed class SidecarWebSocketClient : IDisposable
{
    public const int DefaultPort = 52822;

    private readonly IGestureStateSink _sink;
    private Process? _sidecarProcess;
    private ClientWebSocket? _ws;
    private CancellationTokenSource? _cts;

    public bool IsRunning { get; private set; }
    public int FramesProcessed { get; private set; }
    public LandmarkFrame? LastFrame { get; private set; }

    public event Action<GestureState, LandmarkPoint>? StateUpdated;
    public event Action<string>? SidecarCrashed;
    public event Action? ReplayFinished;

    public SidecarWebSocketClient(IGestureStateSink sink)
    {
        _sink = sink;
    }

    public static string ResolvePythonExecutable(string scriptPath, string? preferred = null)
    {
        if (!string.IsNullOrWhiteSpace(preferred))
            return preferred;

        string? scriptDir = Path.GetDirectoryName(scriptPath);
        string[] candidates =
        [
            scriptDir != null ? Path.Combine(scriptDir, ".venv", "Scripts", "python.exe") : "",
            @"C:\Program Files\Python313\python.exe",
            @"C:\Python313\python.exe",
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "Python", "Python313", "python.exe"),
            @"C:\Program Files\Python312\python.exe",
            @"C:\Python312\python.exe",
            @"C:\Program Files\Python311\python.exe",
            @"C:\Python311\python.exe",
        ];

        foreach (string c in candidates)
        {
            if (!string.IsNullOrWhiteSpace(c) && File.Exists(c) && HasVisionPackages(c))
                return c;
        }
        return string.IsNullOrWhiteSpace(preferred) ? "python" : preferred;
    }

    private static bool HasVisionPackages(string pythonExe)
    {
        try
        {
            using var p = Process.Start(new ProcessStartInfo
            {
                FileName = pythonExe,
                Arguments = "-c \"import cv2, mediapipe, websockets\"",
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            });
            if (p == null) return false;
            p.WaitForExit(3000);
            return p.ExitCode == 0;
        }
        catch
        {
            return false;
        }
    }

    public async Task StartWithProcessAsync(
        string scriptPath,
        int port = DefaultPort,
        string? extraArgs = null,
        string? pythonExe = null,
        CancellationToken ct = default)
    {
        Stop();
        if (!File.Exists(scriptPath))
        {
            const string msg = "Gesture sidecar script not found — switched to button & drag-and-drop fallback.";
            SidecarCrashed?.Invoke(msg);
            return;
        }

        string resolvedPython = string.IsNullOrWhiteSpace(extraArgs)
            ? ResolvePythonExecutable(scriptPath, pythonExe)
            : (string.IsNullOrWhiteSpace(pythonExe) ? "python" : pythonExe);

        _cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        var args = $"\"{scriptPath}\" --port {port}" + (string.IsNullOrWhiteSpace(extraArgs) ? "" : $" {extraArgs}");

        var psi = new ProcessStartInfo
        {
            FileName = resolvedPython,
            Arguments = args,
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true
        };

        try
        {
            _sidecarProcess = Process.Start(psi);
            if (_sidecarProcess == null)
            {
                SidecarCrashed?.Invoke("Failed to launch gesture sidecar — switched to button fallback.");
                return;
            }

            // Wait for SIDECAR_READY or early crash
            var readyTcs = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
            _sidecarProcess.EnableRaisingEvents = true;
            _sidecarProcess.Exited += (_, _) =>
            {
                readyTcs.TrySetResult(false);
                if (IsRunning || !(_cts?.IsCancellationRequested ?? true))
                {
                    IsRunning = false;
                    SidecarCrashed?.Invoke("Gesture sidecar stopped unexpectedly — switched to button & drag-and-drop fallback.");
                }
            };

            _ = Task.Run(async () =>
            {
                while (_sidecarProcess != null && !_sidecarProcess.HasExited)
                {
                    string? line = await _sidecarProcess.StandardOutput.ReadLineAsync().ConfigureAwait(false);
                    if (line == null) break;
                    if (line.Contains("SIDECAR_READY", StringComparison.Ordinal))
                    {
                        readyTcs.TrySetResult(true);
                        break;
                    }
                }
            }, _cts.Token);

            var readyTask = await Task.WhenAny(readyTcs.Task, Task.Delay(5000, _cts.Token)).ConfigureAwait(false);
            if (readyTask != readyTcs.Task || !await readyTcs.Task.ConfigureAwait(false))
            {
                string errDetail = "";
                try { errDetail = (await _sidecarProcess.StandardError.ReadToEndAsync().ConfigureAwait(false)).Trim(); } catch { }
                Stop();
                SidecarCrashed?.Invoke(
                    string.IsNullOrEmpty(errDetail)
                        ? "Gesture sidecar unavailable — switched to button & drag-and-drop fallback."
                        : $"Gesture sidecar unavailable ({errDetail.Split('\n')[0]}) — button fallback active."
                );
                return;
            }

            await ConnectWebSocketAsync(new Uri($"ws://127.0.0.1:{port}"), _cts.Token).ConfigureAwait(false);
        }
        catch (OperationCanceledException) { }
        catch (Exception ex)
        {
            Stop();
            SidecarCrashed?.Invoke($"Gesture sidecar error ({ex.Message}) — button fallback active.");
        }
    }

    public async Task ConnectWebSocketAsync(Uri wsUri, CancellationToken ct = default)
    {
        _cts ??= CancellationTokenSource.CreateLinkedTokenSource(ct);
        _ws = new ClientWebSocket();
        await _ws.ConnectAsync(wsUri, _cts.Token).ConfigureAwait(false);
        IsRunning = true;

        _ = Task.Run(() => ReceiveLoopAsync(_ws, _cts.Token), _cts.Token);
    }

    private async Task ReceiveLoopAsync(ClientWebSocket ws, CancellationToken ct)
    {
        var buffer = new byte[64 * 1024];
        using var ms = new MemoryStream();
        try
        {
            while (!ct.IsCancellationRequested && ws.State == WebSocketState.Open)
            {
                ms.SetLength(0);
                WebSocketReceiveResult res;
                do
                {
                    res = await ws.ReceiveAsync(buffer, ct).ConfigureAwait(false);
                    if (res.MessageType == WebSocketMessageType.Close)
                    {
                        IsRunning = false;
                        if (!ct.IsCancellationRequested)
                        {
                            SidecarCrashed?.Invoke("Gesture sidecar closed unexpectedly — switched to button & drag-and-drop fallback.");
                        }
                        return;
                    }
                    ms.Write(buffer, 0, res.Count);
                } while (!res.EndOfMessage);

                string json = Encoding.UTF8.GetString(ms.GetBuffer(), 0, (int)ms.Length);
                ProcessIncomingJson(json);
            }
        }
        catch (OperationCanceledException) { }
        catch (Exception)
        {
            if (!ct.IsCancellationRequested)
            {
                IsRunning = false;
                SidecarCrashed?.Invoke("Gesture sidecar connection lost — switched to button & drag-and-drop fallback.");
            }
        }
    }

    public void ProcessIncomingJson(string json)
    {
        try
        {
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;

            if (root.TryGetProperty("event", out var evProp))
            {
                string? ev = evProp.GetString();
                if (ev == "transfer_complete")
                {
                    long ts = root.TryGetProperty("timestampMs", out var tsEl) ? tsEl.GetInt64() : DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                    _sink.OnTransferComplete(ts);
                    StateUpdated?.Invoke(_sink.State, _sink.SmoothedAnchor);
                }
                else if (ev == "replay_finished")
                {
                    ReplayFinished?.Invoke();
                }
                return;
            }

            var frame = JsonSerializer.Deserialize<LandmarkFrame>(json);
            if (frame == null) return;

            LastFrame = frame;
            FramesProcessed++;
            var newState = _sink.ProcessFrame(frame);
            StateUpdated?.Invoke(newState, _sink.SmoothedAnchor);
        }
        catch
        {
            // Ignore malformed JSON frames without crashing host UI
        }
    }

    public void Stop()
    {
        IsRunning = false;
        try { _cts?.Cancel(); } catch { }
        try { _ws?.Dispose(); } catch { }
        _ws = null;
        try
        {
            if (_sidecarProcess is { HasExited: false })
            {
                _sidecarProcess.Kill(entireProcessTree: true);
            }
            _sidecarProcess?.Dispose();
        }
        catch { }
        _sidecarProcess = null;
        _cts?.Dispose();
        _cts = null;
    }

    public void Dispose() => Stop();
}
