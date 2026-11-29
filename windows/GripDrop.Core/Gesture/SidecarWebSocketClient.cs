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

    private static string? _cachedPythonExe;

    public static string ResolvePythonExecutable(string scriptPath, string? preferred = null)
    {
        if (!string.IsNullOrWhiteSpace(preferred))
            return preferred;
        if (!string.IsNullOrEmpty(_cachedPythonExe) && File.Exists(_cachedPythonExe))
            return _cachedPythonExe;

        string? scriptDir = Path.GetDirectoryName(scriptPath);
        string[] candidates;

        if (OperatingSystem.IsWindows())
        {
            string localPyBase = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "Python");
            candidates =
            [
                scriptDir != null ? Path.Combine(scriptDir, ".venv", "Scripts", "python.exe") : "",
                @"C:\Program Files\Python314\python.exe",
                @"C:\Python314\python.exe",
                Path.Combine(localPyBase, "Python314", "python.exe"),
                @"C:\Program Files\Python313\python.exe",
                @"C:\Python313\python.exe",
                Path.Combine(localPyBase, "Python313", "python.exe"),
                @"C:\Program Files\Python312\python.exe",
                @"C:\Python312\python.exe",
                Path.Combine(localPyBase, "Python312", "python.exe"),
                @"C:\Program Files\Python311\python.exe",
                @"C:\Python311\python.exe",
                Path.Combine(localPyBase, "Python311", "python.exe"),
            ];
        }
        else
        {
            string appSupportVenv = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                "GripDrop", "venv", "bin", "python3"
            );
            string homeVenv = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
                "Library", "Application Support", "GripDrop", "venv", "bin", "python3"
            );
            candidates =
            [
                appSupportVenv,
                homeVenv,
                scriptDir != null ? Path.Combine(scriptDir, ".venv", "bin", "python3") : "",
                scriptDir != null ? Path.Combine(scriptDir, ".venv", "bin", "python") : "",
                "/opt/homebrew/bin/python3",
                "/usr/local/bin/python3",
                "/Library/Frameworks/Python.framework/Versions/3.12/bin/python3",
                "/Library/Frameworks/Python.framework/Versions/3.11/bin/python3",
                "/Library/Frameworks/Python.framework/Versions/Current/bin/python3",
                "/usr/bin/python3",
            ];
        }

        foreach (string c in candidates)
        {
            if (!string.IsNullOrWhiteSpace(c) && File.Exists(c) && HasVisionPackages(c))
            {
                _cachedPythonExe = c;
                return c;
            }
        }
        if (!OperatingSystem.IsWindows() && HasVisionPackages("python3"))
        {
            return "python3";
        }
        return OperatingSystem.IsWindows() ? "python" : "python3";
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
            if (!p.WaitForExit(8000))
            {
                try { p.Kill(entireProcessTree: true); } catch { }
                return false;
            }
            return p.ExitCode == 0;
        }
        catch
        {
            return false;
        }
    }

    public static void CleanupOrphanedSidecars()
    {
        if (!OperatingSystem.IsWindows()) return;
        try
        {
            using var p = Process.Start(new ProcessStartInfo
            {
                FileName = "powershell",
                Arguments = "-NoProfile -Command \"Get-CimInstance Win32_Process -Filter \\\"Name LIKE 'python%'\\\" | Where-Object { $_.CommandLine -match 'sidecar\\.py' -and -not (Get-Process -Id $_.ParentProcessId -ErrorAction SilentlyContinue) } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }\"",
                UseShellExecute = false,
                CreateNoWindow = true
            });
            p?.WaitForExit(3000);
        }
        catch
        {
            // Best-effort cleanup of stale sidecar processes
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

        if (string.IsNullOrWhiteSpace(extraArgs))
        {
            await Task.Run(CleanupOrphanedSidecars, ct).ConfigureAwait(false);
        }

        _cts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        var args = $"\"{scriptPath}\" --port {port} --parent-pid {Environment.ProcessId}" +
                   (string.IsNullOrWhiteSpace(extraArgs) ? "" : $" {extraArgs}");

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

            // Wait for SIDECAR_READY ws://127.0.0.1:<port> or early crash
            var readyTcs = new TaskCompletionSource<string?>(TaskCreationOptions.RunContinuationsAsynchronously);
            var errBuilder = new StringBuilder();
            _sidecarProcess.EnableRaisingEvents = true;
            _sidecarProcess.Exited += (_, _) =>
            {
                readyTcs.TrySetResult(null);
                if (IsRunning || !(_cts?.IsCancellationRequested ?? true))
                {
                    IsRunning = false;
                    SidecarCrashed?.Invoke("Gesture sidecar stopped unexpectedly — switched to button & drag-and-drop fallback.");
                }
            };

            _ = Task.Run(async () =>
            {
                try
                {
                    while (_sidecarProcess != null && !_sidecarProcess.HasExited)
                    {
                        string? line = await _sidecarProcess.StandardError.ReadLineAsync().ConfigureAwait(false);
                        if (line == null) break;
                        lock (errBuilder) { if (errBuilder.Length < 1024) errBuilder.AppendLine(line); }
                    }
                }
                catch { }
            }, _cts.Token);

            _ = Task.Run(async () =>
            {
                try
                {
                    while (_sidecarProcess != null && !_sidecarProcess.HasExited)
                    {
                        string? line = await _sidecarProcess.StandardOutput.ReadLineAsync().ConfigureAwait(false);
                        if (line == null) break;
                        const string prefix = "SIDECAR_READY ";
                        int idx = line.IndexOf(prefix, StringComparison.Ordinal);
                        if (idx >= 0)
                        {
                            string uriPart = line[(idx + prefix.Length)..].Trim();
                            readyTcs.TrySetResult(uriPart);
                            break;
                        }
                    }
                }
                catch { }
            }, _cts.Token);

            var readyTask = await Task.WhenAny(readyTcs.Task, Task.Delay(12000, _cts.Token)).ConfigureAwait(false);
            string? wsUrl = readyTask == readyTcs.Task ? await readyTcs.Task.ConfigureAwait(false) : null;
            if (string.IsNullOrWhiteSpace(wsUrl))
            {
                string errDetail;
                lock (errBuilder) { errDetail = errBuilder.ToString().Trim(); }
                Stop();
                SidecarCrashed?.Invoke(
                    string.IsNullOrEmpty(errDetail)
                        ? "Gesture sidecar unavailable — switched to button & drag-and-drop fallback."
                        : $"Gesture sidecar unavailable ({errDetail.Split('\n')[0].Trim()}) — button fallback active."
                );
                return;
            }

            await ConnectWebSocketAsync(new Uri(wsUrl), _cts.Token).ConfigureAwait(false);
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
