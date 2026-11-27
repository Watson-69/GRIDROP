namespace GripDrop.Wpf;

using System.Collections.ObjectModel;
using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;
using GripDrop.Core.Gesture;
using GripDrop.Core.Models;
using GripDrop.Core.Storage;
using GripDrop.Core.Transfer;
using GripDrop.Core.Transport;
using GripDrop.Wpf.Controls;
using Microsoft.Win32;

public partial class MainWindow : Window
{
    private readonly HistoryRepository _historyRepo = new();
    private readonly ObservableCollection<DiscoveredPeer> _discoveredPeers = new();
    private readonly GestureStateMachine _gestureMachine = new();
    private List<TransferRecord> _allHistory = new();
    private string _historyDirFilter = "all";

    private DiscoveryService? _discovery;
    private HostServer? _hostServer;
    private JoinerClient? _joinerClient;
    private SidecarWebSocketClient? _sidecarClient;
    private SocketConnection? _activeConnection;
    private string _pairedPeerName = "Peer";
    private DeskFileItem? _selectedDeskFile;

    private ChunkSender? _activeSender;
    private CancellationTokenSource? _transferCts;
    private bool _isTransferPaused;

    private TaskCompletionSource<bool>? _confirmTapTcs;
    private DispatcherTimer? _ttlTimer;

    public MainWindow()
    {
        InitializeComponent();

        DeviceNameBox.Text = Environment.MachineName;
        if (App.LoopbackMode)
        {
            LoopbackBadge.Visibility = Visibility.Visible;
        }

        DiscoveredPeersList.ItemsSource = _discoveredPeers;

        DeskTray.FileSelected += item =>
        {
            _selectedDeskFile = item;
            SelectedFilePanel.Visibility = Visibility.Visible;
            SelectedFileNameText.Text = item.FileName;
            SelectedFileMetaText.Text = $"{item.FormattedSize} • {item.FilePath}";
        };
        DeskTray.AddFileRequested += OpenFilePickerForDesk;

        StartDiscovery();
        _ = RefreshHistoryAsync();

        Closing += (_, _) =>
        {
            _ttlTimer?.Stop();
            _sidecarClient?.Dispose();
            _discovery?.Dispose();
            _hostServer?.Dispose();
            _joinerClient?.Dispose();
        };
    }

    private void StartDiscovery()
    {
        int port = App.OverrideHostPort ?? HostServer.DefaultPort;
        _discovery = new DiscoveryService(DeviceNameBox.Text, port, DiscoveryService.DefaultDiscoveryPort, App.LoopbackMode);
        _discovery.PeerDiscovered += peer =>
        {
            Dispatcher.Invoke(() =>
            {
                if (_discoveredPeers.All(p => p.Fingerprint != peer.Fingerprint))
                {
                    _discoveredPeers.Add(peer);
                    NoPeersHint.Visibility = Visibility.Collapsed;
                }
            });
        };
        _discovery.Start();
    }

    // =========================================================================
    // NAVIGATION & DRAG-AND-DROP ("Put it on the desk")
    // =========================================================================

    private void OnNavClick(object sender, RoutedEventArgs e)
    {
        if (sender is not Button btn || btn.Tag is not string viewName) return;

        DeskView.Visibility = viewName == "Desk" ? Visibility.Visible : Visibility.Collapsed;
        HostView.Visibility = viewName == "Host" ? Visibility.Visible : Visibility.Collapsed;
        JoinView.Visibility = viewName == "Join" ? Visibility.Visible : Visibility.Collapsed;
        TransferView.Visibility = viewName == "Transfer" ? Visibility.Visible : Visibility.Collapsed;
        HistoryView.Visibility = viewName == "History" ? Visibility.Visible : Visibility.Collapsed;
        SettingsView.Visibility = viewName == "Settings" ? Visibility.Visible : Visibility.Collapsed;

        if (viewName == "History") _ = RefreshHistoryAsync();
    }

    private void SwitchToView(string viewName)
    {
        DeskView.Visibility = viewName == "Desk" ? Visibility.Visible : Visibility.Collapsed;
        HostView.Visibility = viewName == "Host" ? Visibility.Visible : Visibility.Collapsed;
        JoinView.Visibility = viewName == "Join" ? Visibility.Visible : Visibility.Collapsed;
        TransferView.Visibility = viewName == "Transfer" ? Visibility.Visible : Visibility.Collapsed;
        HistoryView.Visibility = viewName == "History" ? Visibility.Visible : Visibility.Collapsed;
        SettingsView.Visibility = viewName == "Settings" ? Visibility.Visible : Visibility.Collapsed;
    }

    private void Window_DragOver(object sender, DragEventArgs e)
    {
        e.Effects = e.Data.GetDataPresent(DataFormats.FileDrop) ? DragDropEffects.Copy : DragDropEffects.None;
        e.Handled = true;
    }

    private void Window_Drop(object sender, DragEventArgs e)
    {
        if (e.Data.GetDataPresent(DataFormats.FileDrop) && e.Data.GetData(DataFormats.FileDrop) is string[] files)
        {
            foreach (var f in files) DeskTray.AddFile(f);
            SwitchToView("Desk");
        }
    }

    private void OpenFilePickerForDesk()
    {
        var dlg = new OpenFileDialog { Multiselect = true, Title = "Select files to put on the GripDrop desk" };
        if (dlg.ShowDialog() == true)
        {
            foreach (var f in dlg.FileNames) DeskTray.AddFile(f);
        }
    }

    private void OnPresetClick(object sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string preset)
            DeskTray.SetPreset(preset);
    }

    private void OnReplayPreloaderClicked(object sender, RoutedEventArgs e)
    {
        Preloader.Replay();
    }

    // =========================================================================
    // HOST MODE
    // =========================================================================

    private void OnStartHostClicked(object sender, RoutedEventArgs e)
    {
        int port = App.OverrideHostPort ?? HostServer.DefaultPort;
        _hostServer?.Dispose();
        _hostServer = new HostServer(port: port, name: DeviceNameBox.Text, loopbackOnly: App.LoopbackMode);

        string c = _hostServer.Code;
        HostCode0.Text = c[..4];
        HostCode1.Text = c[4..8];
        HostCode2.Text = c[8..12];
        HostCode3.Text = c[12..16];

        _hostServer.ConfirmIncomingPeerAsync = (devId, peerName) =>
            PromptConfirmTapAsync($"Device \"{peerName}\" wants to pair with your PC.", devId);

        _hostServer.OnPaired += (conn, peerName) =>
        {
            Dispatcher.Invoke(() =>
            {
                SetPairedState(conn, peerName);
                HostStatusText.Text = $"Paired with {peerName}! Listening for incoming files...";
            });
            _ = ListenForIncomingFilesAsync(conn, peerName);
        };

        _hostServer.OnError += (errCode, detail) =>
        {
            Dispatcher.Invoke(() => ShowProtocolError(errCode, detail));
        };

        _hostServer.Start();

        StartHostBtn.IsEnabled = false;
        StopHostBtn.IsEnabled = true;
        HostStatusText.Text = $"Hosting on port {_hostServer.Port}. Share the 16-digit code.";

        _ttlTimer?.Stop();
        _ttlTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _ttlTimer.Tick += (_, _) =>
        {
            if (_hostServer == null) return;
            int rem = _hostServer.RemainingTtlSeconds;
            HostTtlText.Text = $"Code TTL: {rem / 60:D2}:{rem % 60:D2}";
            if (rem <= 0) OnStopHostClicked(this, new RoutedEventArgs());
        };
        _ttlTimer.Start();
    }

    private void OnStopHostClicked(object sender, RoutedEventArgs e)
    {
        _ttlTimer?.Stop();
        _hostServer?.Stop();
        _hostServer = null;
        HostCode0.Text = "••••";
        HostCode1.Text = "••••";
        HostCode2.Text = "••••";
        HostCode3.Text = "••••";
        HostStatusText.Text = "Host stopped.";
        StartHostBtn.IsEnabled = true;
        StopHostBtn.IsEnabled = false;
    }

    private void OnCopyHostCodeClicked(object sender, RoutedEventArgs e)
    {
        if (_hostServer != null)
        {
            Clipboard.SetText(_hostServer.Code);
            HostStatusText.Text = "16-digit code copied to clipboard.";
        }
    }

    // =========================================================================
    // JOINER MODE
    // =========================================================================

    private void OnDiscoveredPeerSelected(object sender, SelectionChangedEventArgs e)
    {
        if (DiscoveredPeersList.SelectedItem is DiscoveredPeer peer)
        {
            JoinIpBox.Text = peer.Ip;
            JoinPortBox.Text = peer.Port.ToString();
        }
    }

    private void OnCodeBoxTextChanged(object sender, TextChangedEventArgs e)
    {
        if (sender is not TextBox tb || tb.Tag is not string idxStr) return;
        string digits = new string(tb.Text.Where(char.IsAsciiDigit).ToArray());
        if (tb.Text != digits)
        {
            tb.Text = digits;
            tb.CaretIndex = digits.Length;
        }
        if (digits.Length == 4)
        {
            switch (idxStr)
            {
                case "0": JoinCode1.Focus(); break;
                case "1": JoinCode2.Focus(); break;
                case "2": JoinCode3.Focus(); break;
            }
        }
    }

    private void OnPasteCodeClicked(object sender, RoutedEventArgs e)
    {
        if (!Clipboard.ContainsText()) return;
        string digits = new string(Clipboard.GetText().Where(char.IsAsciiDigit).ToArray());
        if (digits.Length >= 16)
        {
            JoinCode0.Text = digits[..4];
            JoinCode1.Text = digits[4..8];
            JoinCode2.Text = digits[8..12];
            JoinCode3.Text = digits[12..16];
            JoinStatusText.Text = "16-digit code pasted from clipboard.";
        }
        else
        {
            JoinStatusText.Text = "Clipboard does not contain 16 digits.";
        }
    }

    private async void OnConnectJoinClicked(object sender, RoutedEventArgs e)
    {
        string ip = JoinIpBox.Text.Trim();
        if (!int.TryParse(JoinPortBox.Text.Trim(), out int port)) port = HostServer.DefaultPort;
        string code = (JoinCode0.Text + JoinCode1.Text + JoinCode2.Text + JoinCode3.Text).Trim();

        if (code.Length != 16)
        {
            ShowProtocolError("CODE_MISMATCH", "Please enter all 16 digits across the 4 boxes.");
            return;
        }

        ConnectJoinBtn.IsEnabled = false;
        JoinStatusText.Text = $"Connecting to {ip}:{port}...";

        try
        {
            _joinerClient?.Dispose();
            _joinerClient = new JoinerClient(ip, port, name: DeviceNameBox.Text);

            var conn = await _joinerClient.ConnectAndHandshakeAsync((hostId, hostName) =>
                PromptConfirmTapAsync($"Confirm pairing with Host \"{hostName}\"?", hostId));

            JoinStatusText.Text = "Verifying 16-digit code...";
            await _joinerClient.SubmitCodeAsync(code);

            string peerName = _joinerClient.HostName ?? "Host";
            SetPairedState(conn, peerName);
            JoinStatusText.Text = $"Paired with {peerName}!";
            _ = ListenForIncomingFilesAsync(conn, peerName);
        }
        catch (ProtocolException pex)
        {
            ShowProtocolError(pex.ErrorCode, pex.Message);
            JoinStatusText.Text = pex.Message;
        }
        catch (Exception ex)
        {
            JoinStatusText.Text = $"Connection error: {ex.Message}";
        }
        finally
        {
            ConnectJoinBtn.IsEnabled = true;
        }
    }

    // =========================================================================
    // MUTUAL CONFIRM TAP
    // =========================================================================

    private Task<bool> PromptConfirmTapAsync(string message, string devId)
    {
        return Dispatcher.InvokeAsync(() =>
        {
            _confirmTapTcs = new TaskCompletionSource<bool>();
            ConfirmTapMessage.Text = message;
            ConfirmTapDevId.Text = $"ID: {devId}";
            ConfirmTapOverlay.Visibility = Visibility.Visible;
            return _confirmTapTcs.Task;
        }).Task.Unwrap();
    }

    private void OnConfirmTapClicked(object sender, RoutedEventArgs e)
    {
        ConfirmTapOverlay.Visibility = Visibility.Collapsed;
        _confirmTapTcs?.TrySetResult(true);
    }

    private void OnRejectTapClicked(object sender, RoutedEventArgs e)
    {
        ConfirmTapOverlay.Visibility = Visibility.Collapsed;
        _confirmTapTcs?.TrySetResult(false);
    }

    private void SetPairedState(SocketConnection conn, string peerName)
    {
        _activeConnection = conn;
        _pairedPeerName = peerName;
        PeerDot.Fill = (Brush)FindResource("GlassSuccessBrush");
        PeerStatusLabel.Text = $"Paired: {peerName}";
        PeerStatusLabel.Foreground = (Brush)FindResource("GlassSuccessBrush");
    }

    // =========================================================================
    // FILE TRANSFER (SEND & RECEIVE)
    // =========================================================================

    private async void OnSendSelectedClicked(object sender, RoutedEventArgs e)
    {
        if (_selectedDeskFile == null) return;
        if (_activeConnection == null || !_activeConnection.IsConnected)
        {
            MessageBox.Show("Pair with a peer in Host or Join tab first.", "GripDrop", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }

        SwitchToView("Transfer");
        TransferHeaderText.Text = "Sending File";
        TransferErrorBanner.Visibility = Visibility.Collapsed;
        _isTransferPaused = false;
        PauseResumeBtn.Content = "Pause";

        _transferCts?.Cancel();
        _transferCts = new CancellationTokenSource();

        var senderEngine = new ChunkSender(_activeConnection, _selectedDeskFile.FilePath);
        _activeSender = senderEngine;

        var record = new TransferRecord
        {
            Id = senderEngine.FileId,
            Dir = "send",
            Peer = _pairedPeerName,
            Name = senderEngine.FileName,
            Mime = senderEngine.MimeType,
            Size = senderEngine.FileSize,
            Status = "sending",
            Pct = 0.0,
            Path = _selectedDeskFile.FilePath
        };
        await _historyRepo.UpsertAsync(record);

        senderEngine.ProgressChanged += info => Dispatcher.Invoke(() => UpdateTransferUi(info));

        try
        {
            string sha = await senderEngine.SendAsync(0, _transferCts.Token);
            await _historyRepo.UpsertAsync(record with { Status = "done", Pct = 100.0, Sha256 = sha });
            await RefreshHistoryAsync();
        }
        catch (ProtocolException pex)
        {
            await _historyRepo.UpsertAsync(record with { Status = "failed" });
            ShowProtocolError(pex.ErrorCode, pex.Message);
        }
        catch (OperationCanceledException)
        {
            await _historyRepo.UpsertAsync(record with { Status = "paused" });
        }
        catch (Exception ex)
        {
            await _historyRepo.UpsertAsync(record with { Status = "failed" });
            ShowProtocolError("PEER_LEFT", ex.Message);
        }
        finally
        {
            _activeSender = null;
        }
    }

    private async Task ListenForIncomingFilesAsync(SocketConnection conn, string peerName)
    {
        var receiver = new ChunkReceiver(conn);
        receiver.OfferReceived += offer => Dispatcher.Invoke(() =>
        {
            SwitchToView("Transfer");
            TransferHeaderText.Text = "Receiving File";
            TransferErrorBanner.Visibility = Visibility.Collapsed;
            TransferFileNameText.Text = offer.Name;
        });

        receiver.ProgressChanged += info => Dispatcher.Invoke(() => UpdateTransferUi(info));

        try
        {
            while (conn.IsConnected)
            {
                var result = await receiver.ReceiveOneFileAsync();
                var record = new TransferRecord
                {
                    Id = result.FileId,
                    Dir = "receive",
                    Peer = peerName,
                    Name = result.FileName,
                    Mime = result.MimeType,
                    Size = result.Size,
                    Sha256 = result.Sha256,
                    Status = "done",
                    Pct = 100.0,
                    Path = result.FinalPath
                };
                await _historyRepo.UpsertAsync(record);
                await Dispatcher.InvokeAsync(async () =>
                {
                    await RefreshHistoryAsync();
                });
            }
        }
        catch (ProtocolException pex)
        {
            Dispatcher.Invoke(() => ShowProtocolError(pex.ErrorCode, pex.Message));
        }
        catch (Exception)
        {
            // Peer closed or left
        }
    }

    private void UpdateTransferUi(TransferProgressInfo info)
    {
        TransferFileNameText.Text = info.FileName;
        TransferPctText.Text = $"{(int)info.Percent}%";
        TransferProgressBar.Value = info.Percent;
        TransferSizeProgressText.Text = $"{FormatBytes(info.BytesTransferred)} / {FormatBytes(info.TotalBytes)}";

        double mbPerSec = info.BytesPerSecond / (1024.0 * 1024.0);
        TransferSpeedText.Text = mbPerSec >= 1.0 ? $"{mbPerSec:F1} MB/s" : $"{info.BytesPerSecond / 1024.0:F0} KB/s";

        long remBytes = Math.Max(0, info.TotalBytes - info.BytesTransferred);
        if (info.BytesPerSecond > 0)
        {
            long etaSec = (long)(remBytes / info.BytesPerSecond);
            TransferEtaText.Text = etaSec < 60 ? $"ETA: {etaSec}s" : $"ETA: {etaSec / 60}m {etaSec % 60}s";
        }
        else
        {
            TransferEtaText.Text = "ETA: --";
        }
    }

    private void OnPauseResumeClicked(object sender, RoutedEventArgs e)
    {
        if (_activeSender == null) return;
        _isTransferPaused = !_isTransferPaused;
        if (_isTransferPaused)
        {
            _activeSender.Pause();
            PauseResumeBtn.Content = "Resume";
        }
        else
        {
            _activeSender.Resume();
            PauseResumeBtn.Content = "Pause";
        }
    }

    private void OnCancelTransferClicked(object sender, RoutedEventArgs e)
    {
        _activeSender?.Cancel();
        _transferCts?.Cancel();
    }

    private void ShowProtocolError(string code, string detail)
    {
        TransferErrorBanner.Visibility = Visibility.Visible;
        TransferErrorTitle.Text = $"Protocol Error: {code}";
        TransferErrorDetail.Text = detail;
    }

    private void OnDismissErrorClicked(object sender, RoutedEventArgs e)
    {
        TransferErrorBanner.Visibility = Visibility.Collapsed;
    }

    // =========================================================================
    // HISTORY VIEW + SHELL-OPEN
    // =========================================================================

    private async Task RefreshHistoryAsync()
    {
        _allHistory = await _historyRepo.GetAllAsync();
        if (CompletedCountText != null)
        {
            CompletedCountText.Text = _allHistory.Count.ToString();
        }
        ApplyHistoryFilters();
    }

    private void ApplyHistoryFilters()
    {
        string search = HistorySearchBox?.Text?.Trim() ?? "";
        string mimeTag = (HistoryMimeFilter?.SelectedItem as ComboBoxItem)?.Tag?.ToString() ?? "All";

        var filtered = _allHistory.Where(item =>
        {
            if (_historyDirFilter != "all" && !item.Dir.Equals(_historyDirFilter, StringComparison.OrdinalIgnoreCase))
                return false;

            if (!string.IsNullOrEmpty(search) &&
                !item.Name.Contains(search, StringComparison.OrdinalIgnoreCase) &&
                !item.Peer.Contains(search, StringComparison.OrdinalIgnoreCase))
                return false;

            return mimeTag switch
            {
                "Images" => item.Mime.StartsWith("image/", StringComparison.OrdinalIgnoreCase),
                "Videos" => item.Mime.StartsWith("video/", StringComparison.OrdinalIgnoreCase),
                "Documents" => item.Mime.Contains("pdf") || item.Mime.Contains("text") || item.Mime.Contains("doc"),
                "Archives" => item.Mime.Contains("zip") || item.Mime.Contains("tar"),
                _ => true
            };
        }).ToList();

        HistoryListBox.ItemsSource = filtered;
    }

    private void OnHistoryDirFilterClick(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string dir)
        {
            _historyDirFilter = dir;
            ApplyHistoryFilters();
        }
    }

    private void OnHistorySearchChanged(object sender, TextChangedEventArgs e) => ApplyHistoryFilters();
    private void OnHistoryMimeChanged(object sender, SelectionChangedEventArgs e) => ApplyHistoryFilters();

    private void OnHistoryOpenFileClick(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is TransferRecord rec && File.Exists(rec.Path))
        {
            try
            {
                Process.Start(new ProcessStartInfo(rec.Path) { UseShellExecute = true });
            }
            catch (Exception ex)
            {
                MessageBox.Show($"Could not open file: {ex.Message}", "GripDrop");
            }
        }
    }

    private void OnHistoryOpenFolderClick(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is TransferRecord rec && File.Exists(rec.Path))
        {
            try
            {
                Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{rec.Path}\"") { UseShellExecute = true });
            }
            catch { }
        }
    }

    private async void OnHistoryDeleteClick(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is TransferRecord rec)
        {
            await _historyRepo.DeleteAsync(rec.Id);
            await RefreshHistoryAsync();
        }
    }

    private void OnDeviceNameChanged(object sender, TextChangedEventArgs e)
    {
        if (_discovery != null) _discovery.DeviceName = DeviceNameBox.Text;
    }

    private async void OnGestureToggleChanged(object sender, RoutedEventArgs e)
    {
        bool enabled = GestureToggleCheckBox.IsChecked == true;
        if (!IsLoaded) return;

        GestureDebugPanel.Visibility = enabled ? Visibility.Visible : Visibility.Collapsed;
        SidecarNoticeBanner.Visibility = Visibility.Collapsed;

        if (enabled)
        {
            _sidecarClient?.Dispose();
            _gestureMachine.Reset();
            _sidecarClient = new SidecarWebSocketClient(_gestureMachine);
            _sidecarClient.StateUpdated += (state, anchor) => Dispatcher.Invoke(() => UpdateGestureDebugUi(state, anchor));
            _sidecarClient.SidecarCrashed += notice => Dispatcher.Invoke(() =>
            {
                SidecarNoticeText.Text = notice;
                SidecarNoticeBanner.Visibility = Visibility.Visible;
                GestureToggleCheckBox.IsChecked = false;
            });

            string scriptPath = Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "GestureSidecar", "sidecar.py"));
            if (!File.Exists(scriptPath))
                scriptPath = Path.GetFullPath(Path.Combine(Environment.CurrentDirectory, "windows", "GestureSidecar", "sidecar.py"));

            await _sidecarClient.StartWithProcessAsync(scriptPath);
        }
        else
        {
            _sidecarClient?.Dispose();
            _sidecarClient = null;
            _gestureMachine.Reset();
            UpdateGestureDebugUi(GestureState.IDLE, _gestureMachine.SmoothedAnchor);
        }
    }

    private void OnReplay30sGestureLogClicked(object sender, RoutedEventArgs e)
    {
        try
        {
            string? path = FindFixtureLogPath();
            if (path == null)
            {
                SidecarNoticeText.Text = "Could not locate shared/fixtures/gesture_log_30s.json — button fallback active.";
                SidecarNoticeBanner.Visibility = Visibility.Visible;
                return;
            }
            var log = GestureLogReplay.Parse(File.ReadAllText(path));
            _gestureMachine.Reset();
            GestureLogReplay.Replay(log, _gestureMachine);
            GestureDebugPanel.Visibility = Visibility.Visible;
            UpdateGestureDebugUi(_gestureMachine.State, _gestureMachine.SmoothedAnchor);
        }
        catch (Exception ex)
        {
            SidecarNoticeText.Text = $"Replay error: {ex.Message}";
            SidecarNoticeBanner.Visibility = Visibility.Visible;
        }
    }

    private void UpdateGestureDebugUi(GestureState state, LandmarkPoint anchor)
    {
        GestureStateText.Text = $"GESTURE DEBUG: {state}";
        GestureAnchorText.Text = $"Anchor (LERP 0.25): x={anchor.X:F2}, y={anchor.Y:F2}";
        var lines = _gestureMachine.GetTransitions()
            .Select(t => $"{t.From} -> {t.To} @ {t.Ts}ms (frames={t.Frames})")
            .Concat(_gestureMachine.GetMisTriggers().Select(m => $"[MIS-TRIGGER] {m.Candidate} ({m.MatchedFrames}/{m.Required}) @ {m.Ts}ms"))
            .Reverse()
            .ToList();
        GestureLogList.ItemsSource = lines;
    }

    private static string? FindFixtureLogPath()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir != null)
        {
            string candidate = Path.Combine(dir.FullName, "shared", "fixtures", "gesture_log_30s.json");
            if (File.Exists(candidate)) return candidate;
            dir = dir.Parent;
        }
        return null;
    }

    private static string FormatBytes(long bytes) => bytes switch
    {
        < 1024 => $"{bytes} B",
        < 1024 * 1024 => $"{bytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{bytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{bytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}
