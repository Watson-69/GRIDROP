namespace GripDrop.Mac;

using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Text.Json;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Shapes;
using Avalonia.Interactivity;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using GripDrop.Core.Crypto;
using GripDrop.Core.Gesture;
using GripDrop.Core.Models;
using GripDrop.Core.Storage;
using GripDrop.Core.Transfer;
using GripDrop.Core.Transport;

public sealed record MacDeskFileItem(string FileName, string FilePath, long SizeBytes)
{
    public string FormattedSize => SizeBytes switch
    {
        < 1024 => $"{SizeBytes} B",
        < 1024 * 1024 => $"{SizeBytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{SizeBytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{SizeBytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}

public partial class MainWindow : Window
{
    private readonly HistoryRepository _historyRepo = new();
    private readonly ObservableCollection<DiscoveredPeer> _discoveredPeers = new();
    private readonly ObservableCollection<MacDeskFileItem> _deskFiles = new();

    private DiscoveryService? _discovery;
    private HostServer? _hostServer;
    private JoinerClient? _joinerClient;
    private SocketConnection? _activeConnection;
    private string _pairedPeerName = "Peer";
    private MacDeskFileItem? _selectedDeskFile;

    private ChunkSender? _activeSender;
    private CancellationTokenSource? _transferCts;
    private bool _isTransferPaused;
    private string? _lastCompletedPath;

    private TaskCompletionSource<bool>? _confirmTapTcs;
    private DispatcherTimer? _ttlTimer;
    private bool _joinWifiMode;
    private string _currentThemeKey = "Graphite";
    private bool _loadingSettings = true;
    private RemoteGrabOffer? _pendingRemoteGrabOffer;

    private sealed class MacSettings
    {
        public string Theme { get; set; } = "Graphite";
        public string? DeviceName { get; set; }
    }

    private static string SettingsPath => System.IO.Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
        "GripDrop", "settings.json"
    );

    public MainWindow()
    {
        InitializeComponent();

        var saved = LoadSettings();
        DeviceNameBox.Text = string.IsNullOrWhiteSpace(saved.DeviceName) ? Environment.MachineName : saved.DeviceName;
        DeskFilesList.ItemsSource = _deskFiles;
        DiscoveredPeersList.ItemsSource = _discoveredPeers;

        ApplyTheme(saved.Theme);
        _loadingSettings = false;
        StartDiscovery();
        _ = RefreshHistoryAsync();

        Closing += (_, _) =>
        {
            _ttlTimer?.Stop();
            _discovery?.Dispose();
            _hostServer?.Dispose();
            _joinerClient?.Dispose();
        };
    }

    private static MacSettings LoadSettings()
    {
        try
        {
            if (File.Exists(SettingsPath))
                return JsonSerializer.Deserialize<MacSettings>(File.ReadAllText(SettingsPath)) ?? new MacSettings();
        }
        catch { }
        return new MacSettings();
    }

    private void SaveSettings()
    {
        if (_loadingSettings) return;
        try
        {
            string? dir = System.IO.Path.GetDirectoryName(SettingsPath);
            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
            File.WriteAllText(SettingsPath, JsonSerializer.Serialize(new MacSettings
            {
                Theme = _currentThemeKey,
                DeviceName = DeviceNameBox.Text
            }));
        }
        catch { }
    }

    private void OnThemeClicked(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string key) ApplyTheme(key);
    }

    private void ApplyTheme(string key)
    {
        static IBrush BrushOf(string hex) => SolidColorBrush.Parse(hex);
        string bg, surface, elevated, border, accent, rule;
        switch (key)
        {
            case "Mist":
                bg = "#171C21"; surface = "#1F262D"; elevated = "#273038"; border = "#333E4A"; accent = "#88C0D0"; rule = "#3E4B59";
                break;
            case "Sandstone":
                bg = "#1C1917"; surface = "#25211E"; elevated = "#2E2925"; border = "#3D3631"; accent = "#E0A96D"; rule = "#4A413B";
                break;
            case "Sage":
                bg = "#161B18"; surface = "#1E2521"; elevated = "#262F2A"; border = "#323E37"; accent = "#94BFA7"; rule = "#3D4B43";
                break;
            default:
                key = "Graphite";
                bg = "#16181D"; surface = "#1E2128"; elevated = "#262A33"; border = "#323744"; accent = "#8AB4F8"; rule = "#3B4150";
                break;
        }
        _currentThemeKey = key;
        if (Application.Current != null)
        {
            Application.Current.Resources["MacBgBrush"] = BrushOf(bg);
            Application.Current.Resources["MacSurfaceBrush"] = BrushOf(surface);
            Application.Current.Resources["MacElevatedBrush"] = BrushOf(elevated);
            Application.Current.Resources["MacBorderBrush"] = BrushOf(border);
            Application.Current.Resources["MacAccentBrush"] = BrushOf(accent);
            Application.Current.Resources["MacTextPrimaryBrush"] = BrushOf("#E4E7EC");
            Application.Current.Resources["MacTextSecondaryBrush"] = BrushOf("#9AA1AE");
        }
        Background = BrushOf(bg);
        SidebarBorder.Background = BrushOf(surface);
        SidebarBorder.BorderBrush = BrushOf(border);
        ThemeBarBorder.Background = BrushOf(elevated);
        ThemeBarBorder.BorderBrush = BrushOf(border);
        HeaderMetaText.Foreground = BrushOf(accent);
        HeaderRule.Background = BrushOf(rule);
        SaveSettings();
    }

    private void StartDiscovery()
    {
        _discovery = new DiscoveryService(DeviceNameBox.Text ?? Environment.MachineName, HostServer.DefaultPort);
        _discovery.PeerDiscovered += peer => Dispatcher.UIThread.Post(() =>
        {
            int idx = -1;
            for (int i = 0; i < _discoveredPeers.Count; i++)
            {
                if (_discoveredPeers[i].Fingerprint == peer.Fingerprint) { idx = i; break; }
            }
            if (idx >= 0) _discoveredPeers[idx] = peer;
            else _discoveredPeers.Add(peer);
            NoPeersHint.IsVisible = false;
            if (string.IsNullOrWhiteSpace(JoinIpBox.Text) && (peer.IsHosting || _discoveredPeers.Count == 1))
            {
                JoinIpBox.Text = peer.Ip;
                JoinPortBox.Text = peer.Port.ToString();
            }
        });
        _discovery.Start();
    }

    private void OnNavClick(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string view)
        {
            SwitchToView(view);
            if (view == "History") _ = RefreshHistoryAsync();
        }
    }

    private void SwitchToView(string view)
    {
        DeskView.IsVisible = view == "Desk";
        HostView.IsVisible = view == "Host";
        JoinView.IsVisible = view == "Join";
        TransferView.IsVisible = view == "Transfer";
        HistoryView.IsVisible = view == "History";
        SettingsView.IsVisible = view == "Settings";

        HeaderMetaText.Text = view switch
        {
            "Desk" => "01 / DESK STAGE",
            "Host" => "02 / HOST NODE",
            "Join" => "03 / JOIN PEER",
            "Transfer" => "04 / STREAM ENGINE",
            "History" => "05 / AUDIT LOG",
            "Settings" => "06 / SETTINGS",
            _ => "01 / DESK STAGE"
        };
    }

    private async void OnAddFileClicked(object? sender, RoutedEventArgs e)
    {
        var topLevel = GetTopLevel(this);
        if (topLevel == null) return;
        var picked = await topLevel.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = "Select files for GripDrop",
            AllowMultiple = true
        });
        foreach (var f in picked)
        {
            string? localPath = f.TryGetLocalPath();
            if (string.IsNullOrWhiteSpace(localPath) || !File.Exists(localPath)) continue;
            var fi = new FileInfo(localPath);
            var item = new MacDeskFileItem(fi.Name, fi.FullName, fi.Length);
            _deskFiles.Add(item);
            _selectedDeskFile = item;
        }
        DeskFileCountText.Text = _deskFiles.Count == 1 ? "1 file staged" : $"{_deskFiles.Count} files staged";
        if (_selectedDeskFile != null)
        {
            SelectedFileNameText.Text = _selectedDeskFile.FileName;
            SelectedFileMetaText.Text = $"{_selectedDeskFile.FormattedSize} • {_selectedDeskFile.FilePath}";
        }
    }

    private void OnDeskFileSelected(object? sender, SelectionChangedEventArgs e)
    {
        if (DeskFilesList.SelectedItem is MacDeskFileItem item)
        {
            _selectedDeskFile = item;
            SelectedFileNameText.Text = item.FileName;
            SelectedFileMetaText.Text = $"{item.FormattedSize} • {item.FilePath}";
        }
    }

    private void OnDeskPairKeyClicked(object? sender, RoutedEventArgs e) { SetJoinMode(false); SwitchToView("Join"); }
    private void OnDeskPairWifiClicked(object? sender, RoutedEventArgs e) { SetJoinMode(true); SwitchToView("Join"); }
    private void OnJoinModeKeyClicked(object? sender, RoutedEventArgs e) => SetJoinMode(false);
    private void OnJoinModeWifiClicked(object? sender, RoutedEventArgs e) => SetJoinMode(true);

    private void SetJoinMode(bool wifiMode)
    {
        _joinWifiMode = wifiMode;
        JoinKeySection.IsVisible = !wifiMode;
        JoinWifiNoticeBox.IsVisible = wifiMode;
        ConnectJoinBtn.Content = wifiMode ? "Connect on Common Wi-Fi →" : "Connect via 16-Digit Key →";
    }

    private void OnStartHostClicked(object? sender, RoutedEventArgs e)
    {
        bool wifiDirect = AllowWifiDirectCheckBox.IsChecked == true;
        _hostServer?.Dispose();
        _hostServer = new HostServer(name: DeviceNameBox.Text) { AllowWifiDirect = wifiDirect };
        string c = _hostServer.Code;
        HostCode0.Text = c[..4];
        HostCode1.Text = c[4..8];
        HostCode2.Text = c[8..12];
        HostCode3.Text = c[12..16];

        _hostServer.ConfirmIncomingPeerAsync = (devId, peerName) =>
            PromptConfirmTapAsync($"Device \"{peerName}\" wants to pair with your Mac.", devId);

        _hostServer.OnPaired += (conn, peerName) =>
        {
            _discovery?.SetHostingState(false);
            Dispatcher.UIThread.Post(() =>
            {
                SetPairedState(conn, peerName);
                HostStatusText.Text = $"Paired with {peerName}! Listening for incoming files...";
            });
            _ = ListenForIncomingFilesAsync(conn, peerName);
        };
        _hostServer.OnError += (_, detail) => Dispatcher.UIThread.Post(() => HostStatusText.Text = detail);
        _hostServer.Start();
        _discovery?.SetHostingState(true, c, wifiDirect);
        RenderHostQr(c, _hostServer.Port);
        StartHostBtn.IsEnabled = false;
        StopHostBtn.IsEnabled = true;
        HostStatusText.Text = $"Hosting on port {_hostServer.Port}. Share 16-digit key or use Common Wi-Fi.";

        _ttlTimer?.Stop();
        _ttlTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _ttlTimer.Tick += (_, _) =>
        {
            if (_hostServer == null) return;
            int rem = _hostServer.RemainingTtlSeconds;
            HostTtlText.Text = $"Code TTL: {rem / 60:D2}:{rem % 60:D2}";
            if (rem <= 0) OnStopHostClicked(null, new RoutedEventArgs());
        };
        _ttlTimer.Start();
    }

    private void OnAllowWifiDirectChanged(object? sender, RoutedEventArgs e)
    {
        bool allowed = AllowWifiDirectCheckBox.IsChecked == true;
        if (_hostServer != null)
        {
            _hostServer.AllowWifiDirect = allowed;
            _discovery?.SetHostingState(true, _hostServer.Code, allowed);
        }
    }

    private void OnStopHostClicked(object? sender, RoutedEventArgs e)
    {
        _ttlTimer?.Stop();
        _discovery?.SetHostingState(false);
        _hostServer?.Stop();
        _hostServer = null;
        HostCode0.Text = HostCode1.Text = HostCode2.Text = HostCode3.Text = "••••";
        HostQrCard.IsVisible = false;
        HostQrCanvas.Children.Clear();
        HostStatusText.Text = "Host stopped.";
        StartHostBtn.IsEnabled = true;
        StopHostBtn.IsEnabled = false;
    }

    private void RenderHostQr(string code, int port)
    {
        string? ip = PairingPayload.GetLocalIpv4Address();
        string uri = PairingPayload.BuildPairingUri(code, ip, port);
        HostQrEndpointText.Text = ip != null ? $"{ip}:{port}" : $"Port {port}";

        bool[,] modules = QrCodeEncoder.Encode(uri);
        int size = modules.GetLength(0);
        double cell = 180.0 / size;
        HostQrCanvas.Children.Clear();
        var dark = SolidColorBrush.Parse("#070B12");
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                if (!modules[y, x]) continue;
                var rect = new Rectangle { Width = Math.Ceiling(cell), Height = Math.Ceiling(cell), Fill = dark };
                Canvas.SetLeft(rect, x * cell);
                Canvas.SetTop(rect, y * cell);
                HostQrCanvas.Children.Add(rect);
            }
        }
        HostQrCard.IsVisible = true;
    }

    private async void OnCopyHostCodeClicked(object? sender, RoutedEventArgs e)
    {
        if (_hostServer == null) return;
        var clip = GetTopLevel(this)?.Clipboard;
        if (clip != null) await clip.SetTextAsync(_hostServer.Code);
        HostStatusText.Text = "Copied 16-digit key to clipboard.";
    }

    private async void OnCopyHostLinkClicked(object? sender, RoutedEventArgs e)
    {
        if (_hostServer == null) return;
        string uri = PairingPayload.BuildPairingUri(_hostServer.Code, PairingPayload.GetLocalIpv4Address(), _hostServer.Port);
        var clip = GetTopLevel(this)?.Clipboard;
        if (clip != null) await clip.SetTextAsync(uri);
        HostStatusText.Text = "Copied gripdrop:// link to clipboard.";
    }

    private void OnDiscoveredPeerSelected(object? sender, SelectionChangedEventArgs e)
    {
        if (DiscoveredPeersList.SelectedItem is DiscoveredPeer peer)
        {
            JoinIpBox.Text = peer.Ip;
            JoinPortBox.Text = peer.Port.ToString();
        }
    }

    private async void OnConnectJoinClicked(object? sender, RoutedEventArgs e)
    {
        string rawInput = (JoinKeyInputBox.Text ?? "").Trim();
        var parsed = PairingPayload.Parse(rawInput);
        if (!string.IsNullOrEmpty(parsed.Ip)) JoinIpBox.Text = parsed.Ip;
        if (parsed.Port.HasValue) JoinPortBox.Text = parsed.Port.Value.ToString();
        string code = !string.IsNullOrEmpty(parsed.Code) ? parsed.Code : new string(rawInput.Where(char.IsDigit).ToArray());

        if (!_joinWifiMode && code.Length != 16)
        {
            JoinStatusText.Text = $"Enter 16-digit pairing key ({code.Length}/16) or switch to Common Wi-Fi.";
            return;
        }

        string ip = (JoinIpBox.Text ?? "").Trim();
        if (string.IsNullOrWhiteSpace(ip))
        {
            DiscoveredPeer? matched = null;
            if (!_joinWifiMode)
            {
                string tag = CryptoService.ComputeKeyTag(code);
                matched = _discoveredPeers.FirstOrDefault(p => !string.IsNullOrEmpty(tag) && p.KeyTag == tag);
            }
            matched ??= _discoveredPeers.FirstOrDefault(p => p.IsHosting) ?? _discoveredPeers.FirstOrDefault();
            if (matched != null)
            {
                ip = matched.Ip;
                JoinIpBox.Text = matched.Ip;
                JoinPortBox.Text = matched.Port.ToString();
            }
        }

        if (string.IsNullOrWhiteSpace(ip))
        {
            JoinStatusText.Text = "No host IP found yet — keep both devices on common Wi-Fi or enter Host IP.";
            return;
        }

        int port = int.TryParse(JoinPortBox.Text, out int p) && p is >= 1 and <= 65535 ? p : HostServer.DefaultPort;
        ConnectJoinBtn.IsEnabled = false;
        JoinStatusText.Text = $"Connecting to {ip}:{port}...";

        try
        {
            _joinerClient?.Dispose();
            _joinerClient = new JoinerClient(ip, port, name: DeviceNameBox.Text);
            var conn = await _joinerClient.ConnectAndHandshakeAsync((hostId, hostName) =>
                PromptConfirmTapAsync($"Confirm pairing with \"{hostName}\"?", hostId));

            if (_joinWifiMode) await _joinerClient.SubmitWifiPairAsync();
            else await _joinerClient.SubmitCodeAsync(code);

            string peerName = _joinerClient.HostName ?? "Host";
            SetPairedState(conn, peerName);
            JoinStatusText.Text = $"Paired with {peerName}!";
            _ = ListenForIncomingFilesAsync(conn, peerName);
        }
        catch (Exception ex)
        {
            JoinStatusText.Text = $"Pairing error: {ex.Message}";
        }
        finally
        {
            ConnectJoinBtn.IsEnabled = true;
        }
    }

    private Task<bool> PromptConfirmTapAsync(string message, string devId)
    {
        return Dispatcher.UIThread.InvokeAsync(() =>
        {
            _confirmTapTcs = new TaskCompletionSource<bool>();
            ConfirmTapMessage.Text = message;
            ConfirmTapDevId.Text = $"ID: {devId}";
            ConfirmTapOverlay.IsVisible = true;
            return _confirmTapTcs.Task;
        });
    }

    private void OnConfirmTapClicked(object? sender, RoutedEventArgs e)
    {
        ConfirmTapOverlay.IsVisible = false;
        _confirmTapTcs?.TrySetResult(true);
    }

    private void OnRejectTapClicked(object? sender, RoutedEventArgs e)
    {
        ConfirmTapOverlay.IsVisible = false;
        _confirmTapTcs?.TrySetResult(false);
    }

    private void SetPairedState(SocketConnection conn, string peerName)
    {
        conn.StartSessionDemux();
        conn.GrabControlReceived += (type, fileName, fileSize) =>
            Dispatcher.UIThread.Post(() => HandleRemoteGrabControl(conn, type, fileName, fileSize));
        _activeConnection = conn;
        _pairedPeerName = peerName;
        PeerDot.Fill = SolidColorBrush.Parse("#7BC49D");
        PeerStatusLabel.Text = $"Paired: {peerName}";
        DeskQuickPairRow.IsVisible = false;
    }

    private void HandleRemoteGrabControl(SocketConnection conn, string type, string fileName, long fileSize)
    {
        switch (type)
        {
            case "grab_hold":
                _pendingRemoteGrabOffer = new RemoteGrabOffer(fileName, fileSize, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
                CrossDeviceGrabTitle.Text = $"PEER HOLDING {fileName}";
                CrossDeviceGrabSubtitle.Text = "Click Catch Now to receive encrypted file on this Mac";
                CrossDeviceGrabBanner.IsVisible = true;
                break;

            case "grab_cancel":
            case "grab_declined":
                _pendingRemoteGrabOffer = null;
                CrossDeviceGrabBanner.IsVisible = false;
                if (type == "grab_declined")
                {
                    TransferHeaderText.Text = string.IsNullOrWhiteSpace(fileName) ? "Sender has no staged file." : fileName;
                }
                break;

            case "grab_drop":
                _selectedDeskFile ??= _deskFiles.FirstOrDefault();
                if (_selectedDeskFile != null && _activeSender == null)
                {
                    _ = SendSelectedFileAsync();
                }
                else
                {
                    string reason = _activeSender != null ? "Mac sender is busy with another transfer." : "No file staged on Mac Desk.";
                    _ = conn.SendGrabDeclinedAsync(reason);
                }
                break;
        }
    }

    private void OnManualCatchNowClicked(object? sender, RoutedEventArgs e)
    {
        var offer = _pendingRemoteGrabOffer;
        _pendingRemoteGrabOffer = null;
        CrossDeviceGrabBanner.IsVisible = false;
        if (_activeConnection is not { IsConnected: true }) return;
        SwitchToView("Transfer");
        TransferHeaderText.Text = "Receiving File";
        TransferFileNameText.Text = offer?.FileName ?? "Waiting for peer...";
        TransferPctText.Text = "0%";
        TransferProgressBar.Value = 0;
        OpenFolderBtn.IsVisible = false;
        _ = _activeConnection.SendGrabDropAsync();
    }

    private void OnDismissCrossGrabClicked(object? sender, RoutedEventArgs e)
    {
        _pendingRemoteGrabOffer = null;
        CrossDeviceGrabBanner.IsVisible = false;
    }

    private void OnBackToDeskClicked(object? sender, RoutedEventArgs e) => SwitchToView("Desk");

    private void OnSendSelectedClicked(object? sender, RoutedEventArgs e)
        => _ = SendSelectedFileAsync();

    private async Task SendSelectedFileAsync()
    {
        _selectedDeskFile ??= _deskFiles.FirstOrDefault();
        if (_activeSender != null || _selectedDeskFile == null || _activeConnection is not { IsConnected: true }) return;
        SwitchToView("Transfer");
        TransferHeaderText.Text = "Sending File";
        OpenFolderBtn.IsVisible = false;
        _isTransferPaused = false;
        PauseResumeBtn.Content = "Pause";
        _transferCts?.Cancel();
        _transferCts = new CancellationTokenSource();

        var senderEngine = new ChunkSender(_activeConnection, _selectedDeskFile.FilePath);
        _activeSender = senderEngine;
        senderEngine.ProgressChanged += info => Dispatcher.UIThread.Post(() => UpdateTransferUi(info));
        try
        {
            string sha = await senderEngine.SendAsync(0, _transferCts.Token);
            await _historyRepo.UpsertAsync(new TransferRecord
            {
                Id = senderEngine.FileId, Dir = "send", Peer = _pairedPeerName,
                Name = senderEngine.FileName, Mime = senderEngine.MimeType,
                Size = senderEngine.FileSize, Status = "done", Pct = 100.0, Sha256 = sha, Path = _selectedDeskFile.FilePath
            });
            await RefreshHistoryAsync();
            Dispatcher.UIThread.Post(() =>
            {
                TransferHeaderText.Text = "File Sent";
                TransferPctText.Text = "100%";
                TransferProgressBar.Value = 100.0;
            });
        }
        catch (Exception ex)
        {
            Dispatcher.UIThread.Post(() => TransferHeaderText.Text = $"Error: {ex.Message}");
        }
        finally { _activeSender = null; }
    }

    private async Task ListenForIncomingFilesAsync(SocketConnection conn, string peerName)
    {
        var receiver = new ChunkReceiver(conn);
        receiver.OfferReceived += offer => Dispatcher.UIThread.Post(() =>
        {
            _pendingRemoteGrabOffer = null;
            CrossDeviceGrabBanner.IsVisible = false;
            SwitchToView("Transfer");
            TransferHeaderText.Text = "Receiving File";
            TransferFileNameText.Text = offer.Name;
            TransferPctText.Text = "0%";
            TransferProgressBar.Value = 0;
            OpenFolderBtn.IsVisible = false;
        });
        receiver.ProgressChanged += info => Dispatcher.UIThread.Post(() => UpdateTransferUi(info));
        try
        {
            while (conn.IsConnected)
            {
                var res = await receiver.ReceiveOneFileAsync();
                await _historyRepo.UpsertAsync(new TransferRecord
                {
                    Id = res.FileId, Dir = "receive", Peer = peerName, Name = res.FileName,
                    Mime = res.MimeType, Size = res.Size, Sha256 = res.Sha256,
                    Status = "done", Pct = 100.0, Path = res.FinalPath
                });
                await RefreshHistoryAsync();
                Dispatcher.UIThread.Post(() =>
                {
                    _lastCompletedPath = res.FinalPath;
                    TransferHeaderText.Text = "File Received";
                    TransferPctText.Text = "100%";
                    TransferProgressBar.Value = 100.0;
                    OpenFolderBtn.IsVisible = true;
                });
            }
        }
        catch { }
    }

    private void UpdateTransferUi(TransferProgressInfo info)
    {
        TransferFileNameText.Text = info.FileName;
        TransferPctText.Text = $"{(int)info.Percent}%";
        TransferProgressBar.Value = info.Percent;
        TransferSizeProgressText.Text = $"{info.BytesTransferred / 1024.0:F1} KB / {info.TotalBytes / 1024.0:F1} KB";
        TransferSpeedText.Text = info.BytesPerSecond >= 1024 * 1024
            ? $"{info.BytesPerSecond / (1024.0 * 1024.0):F1} MB/s"
            : $"{info.BytesPerSecond / 1024.0:F0} KB/s";
    }

    private void OnPauseResumeClicked(object? sender, RoutedEventArgs e)
    {
        if (_activeSender == null) return;
        if (_isTransferPaused) { _activeSender.Resume(); PauseResumeBtn.Content = "Pause"; }
        else { _activeSender.Pause(); PauseResumeBtn.Content = "Resume"; }
        _isTransferPaused = !_isTransferPaused;
    }

    private void OnCancelTransferClicked(object? sender, RoutedEventArgs e)
    {
        _activeSender?.Cancel();
        _transferCts?.Cancel();
    }

    private void OnRevealInFinderClicked(object? sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_lastCompletedPath)) return;
        try { Process.Start(new ProcessStartInfo("open", $"-R \"{_lastCompletedPath}\"") { UseShellExecute = false }); } catch { }
    }

    private async Task RefreshHistoryAsync()
    {
        var list = await _historyRepo.GetAllAsync();
        await Dispatcher.UIThread.InvokeAsync(() =>
        {
            CompletedCountText.Text = list.Count.ToString();
            HistoryListBox.ItemsSource = list;
        });
    }

    private async void OnHistoryDeleteClick(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string id)
        {
            await _historyRepo.DeleteAsync(id);
            await RefreshHistoryAsync();
        }
    }

    private void OnDeviceNameChanged(object? sender, TextChangedEventArgs e)
    {
        if (_discovery != null && !string.IsNullOrWhiteSpace(DeviceNameBox.Text))
            _discovery.DeviceName = DeviceNameBox.Text;
        SaveSettings();
    }
}
