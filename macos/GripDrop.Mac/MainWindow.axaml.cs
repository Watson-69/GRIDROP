namespace GripDrop.Mac;

using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Text.Json;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Shapes;
using Avalonia.Input;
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
    public string DisplayExt
    {
        get
        {
            string ext = System.IO.Path.GetExtension(FileName).TrimStart('.').ToUpperInvariant();
            return string.IsNullOrEmpty(ext) ? "FILE" : ext;
        }
    }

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
    private List<TransferRecord> _allHistory = new();
    private string _historyDirFilter = "all";

    private DiscoveryService? _discovery;
    private HostServer? _hostServer;
    private JoinerClient? _joinerClient;
    private SidecarWebSocketClient? _sidecarClient;
    private SocketConnection? _activeConnection;
    private string _pairedPeerName = "Peer";
    private MacDeskFileItem? _selectedDeskFile;

    private readonly GestureStateMachine _gestureMachine = new();
    private readonly CrossDeviceCatchTracker _crossCatchTracker = new();
    private readonly CrossDeviceHoldTracker _crossHoldTracker = new();
    private GestureState _lastUiGestureState = GestureState.IDLE;
    private long _lastCrossFrameTs = -1L;
    private MacDeskFileItem? _heldFileForCrossDrop;
    private long _heldCrossDropExpiresAtMs;
    private int _prevTransitionCount;

    private ChunkSender? _activeSender;
    private CancellationTokenSource? _transferCts;
    private CancellationTokenSource? _catchWatchdogCts;
    private bool _isTransferPaused;
    private string? _lastCompletedPath;

    private TaskCompletionSource<bool>? _confirmTapTcs;
    private DispatcherTimer? _ttlTimer;
    private bool _joinWifiMode = true;
    private string _parsedQrToken = "";
    private string _currentThemeKey = "Graphite";
    private string _currentView = "Desk";
    private bool _loadingSettings = true;

    private sealed class MacSettings
    {
        public string Theme { get; set; } = "Graphite";
        public bool GestureEnabled { get; set; }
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
        GestureToggleCheckBox.IsChecked = saved.GestureEnabled;
        DeskFilesList.ItemsSource = _deskFiles;
        DiscoveredPeersList.ItemsSource = _discoveredPeers;

        AddHandler(DragDrop.DragOverEvent, OnWindowDragOver);
        AddHandler(DragDrop.DropEvent, OnWindowDrop);
        AddHandler(KeyDownEvent, OnWindowKeyDown, RoutingStrategies.Tunnel);

        ApplyTheme(saved.Theme);
        RefreshDeskQueueUi();
        SwitchToView("Desk");
        _loadingSettings = false;
        StartDiscovery();
        _ = RefreshHistoryAsync();

        Loaded += async (_, _) =>
        {
            if (GestureToggleCheckBox.IsChecked == true && _sidecarClient == null)
            {
                await StartGestureSidecarAsync();
            }
        };

        Closing += (_, _) =>
        {
            _ttlTimer?.Stop();
            _catchWatchdogCts?.Cancel();
            _transferCts?.Cancel();
            _sidecarClient?.Dispose();
            _discovery?.Dispose();
            _hostServer?.Dispose();
            _joinerClient?.Dispose();
        };
    }

    private static string FormatBytes(long bytes) => bytes switch
    {
        < 1024 => $"{bytes} B",
        < 1024 * 1024 => $"{bytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{bytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{bytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };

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
                GestureEnabled = GestureToggleCheckBox.IsChecked == true,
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
        static SolidColorBrush BrushOf(string hex) => SolidColorBrush.Parse(hex);
        string bg, surface, elevated, border, rule, accent, onAccent, ctaBg, ctaFg, success, tertiary;
        switch (key)
        {
            case "Mist":
                bg = "#171C21"; surface = "#1F262D"; elevated = "#273038"; border = "#333E4A"; rule = "#3E4B59";
                accent = "#88C0D0"; onAccent = "#141B20"; ctaBg = "#D7E1E6"; ctaFg = "#171C21";
                success = "#7EC2A4"; tertiary = "#8592A0";
                break;
            case "Sandstone":
                bg = "#1C1917"; surface = "#25211E"; elevated = "#2E2925"; border = "#3D3631"; rule = "#4A413B";
                accent = "#E0A96D"; onAccent = "#1F1711"; ctaBg = "#E0D9D0"; ctaFg = "#1C1917";
                success = "#88BF96"; tertiary = "#948B82";
                break;
            case "Sage":
                bg = "#161B18"; surface = "#1E2521"; elevated = "#262F2A"; border = "#323E37"; rule = "#3D4B43";
                accent = "#94BFA7"; onAccent = "#141C17"; ctaBg = "#D7E2DC"; ctaFg = "#161B18";
                success = "#94BFA7"; tertiary = "#84938B";
                break;
            default:
                key = "Graphite";
                bg = "#16181D"; surface = "#1E2128"; elevated = "#262A33"; border = "#323744"; rule = "#3B4150";
                accent = "#8AB4F8"; onAccent = "#141820"; ctaBg = "#D8DEE8"; ctaFg = "#16181D";
                success = "#7BC49D"; tertiary = "#848C9B";
                break;
        }
        _currentThemeKey = key;
        if (Application.Current != null)
        {
            Application.Current.Resources["MacBgBrush"] = BrushOf(bg);
            Application.Current.Resources["MacSurfaceBrush"] = BrushOf(surface);
            Application.Current.Resources["MacElevatedBrush"] = BrushOf(elevated);
            Application.Current.Resources["MacBorderBrush"] = BrushOf(border);
            Application.Current.Resources["MacRuleBrush"] = BrushOf(rule);
            Application.Current.Resources["MacAccentBrush"] = BrushOf(accent);
            Application.Current.Resources["MacOnAccentBrush"] = BrushOf(onAccent);
            Application.Current.Resources["MacPrimaryCtaBrush"] = BrushOf(ctaBg);
            Application.Current.Resources["MacPrimaryCtaFgBrush"] = BrushOf(ctaFg);
            Application.Current.Resources["MacTextPrimaryBrush"] = BrushOf("#E4E7EC");
            Application.Current.Resources["MacTextSecondaryBrush"] = BrushOf("#9AA1AE");
            Application.Current.Resources["MacTextTertiaryBrush"] = BrushOf(tertiary);
            Application.Current.Resources["MacSuccessBrush"] = BrushOf(success);
            Application.Current.Resources["MacErrorBrush"] = BrushOf("#E08B8B");
        }
        UpdateThemeDotStates(key, border);
        UpdateActiveNavHighlight(_currentView, elevated, accent);
        RefreshDeskQueueUi();
        SaveSettings();
    }

    private void UpdateThemeDotStates(string activeKey, string idleBorderHex)
    {
        var activeStroke = SolidColorBrush.Parse("#E4E7EC");
        var idleStroke = SolidColorBrush.Parse(idleBorderHex);
        (Button? btn, string tag)[] dots =
        [
            (ThemeDotGraphite, "Graphite"),
            (ThemeDotMist, "Mist"),
            (ThemeDotSandstone, "Sandstone"),
            (ThemeDotSage, "Sage")
        ];
        foreach (var (btn, tag) in dots)
        {
            if (btn == null) continue;
            bool selected = tag == activeKey;
            btn.BorderBrush = selected ? activeStroke : idleStroke;
            btn.BorderThickness = new Thickness(selected ? 2 : 1);
        }
    }

    private void OnWindowKeyDown(object? sender, KeyEventArgs e)
    {
        if ((e.Key == Key.Back || e.Key == Key.Delete) && _currentView == "Desk" && FocusManager?.GetFocusedElement() is not TextBox)
        {
            if (_selectedDeskFile != null)
            {
                RemoveMacDeskFile(_selectedDeskFile);
                e.Handled = true;
            }
            return;
        }

        bool cmd = e.KeyModifiers.HasFlag(KeyModifiers.Meta) || e.KeyModifiers.HasFlag(KeyModifiers.Control);
        if (!cmd) return;

        switch (e.Key)
        {
            case Key.D1: SwitchToView("Desk"); e.Handled = true; break;
            case Key.D2: SwitchToView("Host"); e.Handled = true; break;
            case Key.D3: SwitchToView("Join"); e.Handled = true; break;
            case Key.D4: SwitchToView("Transfer"); e.Handled = true; break;
            case Key.D5: SwitchToView("History"); _ = RefreshHistoryAsync(); e.Handled = true; break;
            case Key.D6: SwitchToView("Settings"); e.Handled = true; break;
            case Key.O: OnAddFileClicked(sender, new RoutedEventArgs()); e.Handled = true; break;
            case Key.Return:
                if (_currentView == "Desk" && SendSelectedBtn.IsEnabled)
                {
                    _ = SendSelectedFileAsync(fromGesture: false);
                    e.Handled = true;
                }
                break;
        }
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
            if (idx >= 0)
            {
                var old = _discoveredPeers[idx];
                if (old.Name != peer.Name || old.Ip != peer.Ip || old.Port != peer.Port ||
                    old.IsHosting != peer.IsHosting || old.KeyTag != peer.KeyTag ||
                    old.AllowsWifiDirect != peer.AllowsWifiDirect)
                {
                    _discoveredPeers[idx] = peer;
                }
            }
            else
            {
                _discoveredPeers.Add(peer);
            }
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
        _currentView = view;
        DeskView.IsVisible = view == "Desk";
        HostView.IsVisible = view == "Host";
        JoinView.IsVisible = view == "Join";
        TransferView.IsVisible = view == "Transfer";
        HistoryView.IsVisible = view == "History";
        SettingsView.IsVisible = view == "Settings";

        (HeaderMetaText.Text, HeaderTitleText.Text) = view switch
        {
            "Host" => ("02 / HOST NODE", "SHARE KEY & QR"),
            "Join" => ("03 / JOIN PEER", "DISCOVER & AUTHENTICATE"),
            "Transfer" => ("04 / STREAM ENGINE", "ACTIVE TRANSFER"),
            "History" => ("05 / AUDIT LOG", "TRANSFER HISTORY"),
            "Settings" => ("06 / PREFERENCES", "SYSTEM & SECURITY"),
            _ => ("01 / DESK STAGE", "DROP WORKSPACE")
        };

        string elevated = _currentThemeKey switch
        {
            "Mist" => "#273038",
            "Sandstone" => "#2E2925",
            "Sage" => "#262F2A",
            _ => "#262A33"
        };
        string accent = _currentThemeKey switch
        {
            "Mist" => "#88C0D0",
            "Sandstone" => "#E0A96D",
            "Sage" => "#94BFA7",
            _ => "#8AB4F8"
        };
        UpdateActiveNavHighlight(view, elevated, accent);
    }

    private void UpdateActiveNavHighlight(string activeView, string elevatedHex, string accentHex)
    {
        Button?[] navButtons = [NavDeskBtn, NavHostBtn, NavJoinBtn, NavTransferBtn, NavHistoryBtn, NavSettingsBtn];
        var activeBg = SolidColorBrush.Parse(elevatedHex);
        var activeBorder = SolidColorBrush.Parse(accentHex);
        var activeFg = SolidColorBrush.Parse("#E4E7EC");
        var idleFg = SolidColorBrush.Parse("#9AA1AE");
        foreach (var b in navButtons)
        {
            if (b == null) continue;
            bool selected = (b.Tag as string) == activeView;
            b.Background = selected ? activeBg : Brushes.Transparent;
            b.BorderBrush = selected ? activeBorder : Brushes.Transparent;
            b.Foreground = selected ? activeFg : idleFg;
        }
    }

    private void OnWindowDragOver(object? sender, DragEventArgs e)
    {
        e.DragEffects = e.Data.Contains(DataFormats.Files) ? DragDropEffects.Copy : DragDropEffects.None;
    }

    private void OnWindowDrop(object? sender, DragEventArgs e)
    {
        var files = e.Data.GetFiles();
        if (files == null) return;
        bool addedAny = false;
        foreach (var f in files)
        {
            string? path = f.TryGetLocalPath();
            if (!string.IsNullOrWhiteSpace(path) && File.Exists(path))
            {
                AddLocalFilePathToDesk(path);
                addedAny = true;
            }
        }
        if (addedAny) SwitchToView("Desk");
    }

    private void AddLocalFilePathToDesk(string localPath)
    {
        var existing = _deskFiles.FirstOrDefault(f => string.Equals(f.FilePath, localPath, StringComparison.Ordinal));
        if (existing != null)
        {
            _selectedDeskFile = existing;
            DeskFilesList.SelectedItem = existing;
            RefreshDeskQueueUi();
            return;
        }
        var fi = new FileInfo(localPath);
        var item = new MacDeskFileItem(fi.Name, fi.FullName, fi.Length);
        _deskFiles.Add(item);
        _selectedDeskFile = item;
        DeskFilesList.SelectedItem = item;
        RefreshDeskQueueUi();
    }

    private void RemoveMacDeskFile(MacDeskFileItem item)
    {
        int idx = _deskFiles.IndexOf(item);
        if (idx < 0) return;

        if (_heldFileForCrossDrop != null && _heldFileForCrossDrop.FilePath == item.FilePath)
        {
            _crossHoldTracker.Clear();
            _heldFileForCrossDrop = null;
            _heldCrossDropExpiresAtMs = 0L;
            RefreshCrossGrabBanner();
            if (_activeConnection is { IsConnected: true }) _ = _activeConnection.SendGrabCancelAsync();
        }

        _deskFiles.RemoveAt(idx);
        if (_deskFiles.Count == 0)
        {
            _selectedDeskFile = null;
            DeskFilesList.SelectedItem = null;
        }
        else if (_selectedDeskFile?.FilePath == item.FilePath)
        {
            var next = _deskFiles[Math.Min(idx, _deskFiles.Count - 1)];
            _selectedDeskFile = next;
            DeskFilesList.SelectedItem = next;
        }
        RefreshDeskQueueUi();
    }

    private void RefreshDeskQueueUi()
    {
        bool empty = _deskFiles.Count == 0;
        DeskEmptyDropZone.IsVisible = empty;
        DeskActivePreviewCard.IsVisible = !empty;
        DeskQueueSection.IsVisible = !empty;

        DeskFileCountText.Text = empty
            ? "No files selected yet • Drop files anywhere on window or click Add"
            : _deskFiles.Count == 1
                ? "1 file queued • Drop more files anytime"
                : $"{_deskFiles.Count} files queued • Drop more files anytime";

        if (!empty)
        {
            var active = _selectedDeskFile ?? _deskFiles[0];
            _selectedDeskFile = active;
            int idx = Math.Max(0, _deskFiles.IndexOf(active));
            DeskPreviewExtBadge.Text = active.DisplayExt;
            DeskPreviewFileName.Text = active.FileName;
            string dir = System.IO.Path.GetDirectoryName(active.FilePath) ?? "";
            DeskPreviewFileDetails.Text = string.IsNullOrEmpty(dir) ? active.FormattedSize : $"{active.FormattedSize} • {dir}";
            DeskQueueCounterText.Text = $"{idx + 1} of {_deskFiles.Count}";
            DeskPaginationPanel.IsVisible = _deskFiles.Count > 1;
            SelectedFileNameText.Text = active.FileName;
            SelectedFileMetaText.Text = $"{active.FormattedSize} • {active.FilePath}";
        }
        else
        {
            SelectedFileNameText.Text = "No file selected";
            SelectedFileMetaText.Text = "Add or drop a file on the left to prepare a transfer.";
        }

        bool isPaired = _activeConnection is { IsConnected: true };
        bool isSending = _activeSender != null;
        SendSelectedBtn.IsEnabled = isPaired && _selectedDeskFile != null && !isSending;
        SendSelectedBtn.Content = !isPaired
            ? "Connect a Device First"
            : _selectedDeskFile == null
                ? "Select a File First"
                : isSending
                    ? "Sending…"
                    : $"Send to {_pairedPeerName} →";

        if (Application.Current?.Resources[isPaired ? "MacSuccessBrush" : "MacTextTertiaryBrush"] is IBrush dotBrush)
            DeskConnectionDot.Fill = dotBrush;
        DeskConnectionTitle.Text = isPaired ? $"Connected to {_pairedPeerName}" : "Not connected to a device";
        DeskConnectionSubtitle.Text = isPaired
            ? "Ready for direct encrypted LAN transfer."
            : "Choose Common Wi-Fi or QR Link to connect before sending.";
        DeskQuickPairRow.IsVisible = !isPaired;
    }

    private void OnDeskOpenFileClicked(object? sender, RoutedEventArgs e)
    {
        if (_selectedDeskFile == null || !File.Exists(_selectedDeskFile.FilePath)) return;
        try { Process.Start(new ProcessStartInfo("open", $"\"{_selectedDeskFile.FilePath}\"") { UseShellExecute = false }); } catch { }
    }

    private void OnDeskRevealFinderClicked(object? sender, RoutedEventArgs e)
    {
        if (_selectedDeskFile == null || !File.Exists(_selectedDeskFile.FilePath)) return;
        try { Process.Start(new ProcessStartInfo("open", $"-R \"{_selectedDeskFile.FilePath}\"") { UseShellExecute = false }); } catch { }
    }

    private void OnDeskRemoveActiveClicked(object? sender, RoutedEventArgs e)
    {
        if (_selectedDeskFile != null) RemoveMacDeskFile(_selectedDeskFile);
    }

    private void OnDeskRemoveRowClicked(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is MacDeskFileItem item) RemoveMacDeskFile(item);
    }

    private void OnDeskPrevFileClicked(object? sender, RoutedEventArgs e)
    {
        if (_deskFiles.Count <= 1 || _selectedDeskFile == null) return;
        int idx = _deskFiles.IndexOf(_selectedDeskFile);
        var prev = _deskFiles[(idx - 1 + _deskFiles.Count) % _deskFiles.Count];
        _selectedDeskFile = prev;
        DeskFilesList.SelectedItem = prev;
        RefreshDeskQueueUi();
    }

    private void OnDeskNextFileClicked(object? sender, RoutedEventArgs e)
    {
        if (_deskFiles.Count <= 1 || _selectedDeskFile == null) return;
        int idx = _deskFiles.IndexOf(_selectedDeskFile);
        var next = _deskFiles[(idx + 1) % _deskFiles.Count];
        _selectedDeskFile = next;
        DeskFilesList.SelectedItem = next;
        RefreshDeskQueueUi();
    }

    private void OnDeskFileDoubleTapped(object? sender, TappedEventArgs e) => OnDeskOpenFileClicked(sender, new RoutedEventArgs());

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
            AddLocalFilePathToDesk(localPath);
        }
    }

    private void OnDeskFileSelected(object? sender, SelectionChangedEventArgs e)
    {
        if (DeskFilesList.SelectedItem is MacDeskFileItem item)
        {
            if (_heldFileForCrossDrop != null && _heldFileForCrossDrop.FilePath != item.FilePath)
            {
                _crossHoldTracker.Clear();
                _heldFileForCrossDrop = null;
                _heldCrossDropExpiresAtMs = 0L;
                RefreshCrossGrabBanner();
                if (_activeConnection is { IsConnected: true }) _ = _activeConnection.SendGrabCancelAsync();
            }
            _selectedDeskFile = item;
            RefreshDeskQueueUi();
        }
    }

    private void OnDeskPairWifiClicked(object? sender, RoutedEventArgs e) { SetJoinMode(true); SwitchToView("Join"); }
    private void OnDeskPairQrClicked(object? sender, RoutedEventArgs e) { SetJoinMode(false); SwitchToView("Join"); }
    private void OnJoinModeWifiClicked(object? sender, RoutedEventArgs e) => SetJoinMode(true);
    private void OnJoinModeQrClicked(object? sender, RoutedEventArgs e) => SetJoinMode(false);

    private void SetJoinMode(bool wifiMode)
    {
        _joinWifiMode = wifiMode;
        JoinQrSection.IsVisible = !wifiMode;
        JoinWifiNoticeBox.IsVisible = wifiMode;
        JoinModeWifiBtn.Classes.Clear();
        JoinModeQrBtn.Classes.Clear();
        JoinModeWifiBtn.Classes.Add(wifiMode ? "MacPrimary" : "MacSecondary");
        JoinModeQrBtn.Classes.Add(wifiMode ? "MacSecondary" : "MacPrimary");
        ConnectJoinBtn.Content = wifiMode ? "Connect on Common Wi-Fi →" : "Connect via QR Link →";
    }

    private async void OnPasteCodeClicked(object? sender, RoutedEventArgs e)
    {
        var clip = GetTopLevel(this)?.Clipboard;
        if (clip == null) return;
        string? text = await clip.GetTextAsync();
        if (string.IsNullOrWhiteSpace(text)) return;
        var parsed = PairingPayload.Parse(text);
        if (!string.IsNullOrWhiteSpace(parsed.Ip)) JoinIpBox.Text = parsed.Ip;
        if (parsed.Port.HasValue) JoinPortBox.Text = parsed.Port.Value.ToString();
        if (!string.IsNullOrEmpty(parsed.Code))
        {
            _parsedQrToken = parsed.Code;
            JoinQrLinkBox.Text = text.Trim();
            JoinStatusText.Text = parsed.Code.Length >= 16 ? "QR pairing link applied." : $"Pasted link ({parsed.Code.Length}/16 token).";
        }
    }

    private void OnStartHostClicked(object? sender, RoutedEventArgs e)
    {
        bool wifiDirect = AllowWifiDirectCheckBox.IsChecked == true;
        _hostServer?.Dispose();
        _hostServer = new HostServer(name: DeviceNameBox.Text) { AllowWifiDirect = wifiDirect };
        string c = _hostServer.Code;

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
        HostStatusText.Text = $"Hosting on port {_hostServer.Port}. Share QR code or use Common Wi-Fi.";

        _ttlTimer?.Stop();
        _ttlTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _ttlTimer.Tick += (_, _) =>
        {
            if (_hostServer == null) return;
            int rem = _hostServer.RemainingTtlSeconds;
            HostTtlText.Text = $"QR TTL: {rem / 60:D2}:{rem % 60:D2}";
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
        string rawInput = (JoinQrLinkBox.Text ?? "").Trim();
        var parsed = PairingPayload.Parse(rawInput);
        if (!string.IsNullOrEmpty(parsed.Ip)) JoinIpBox.Text = parsed.Ip;
        if (parsed.Port.HasValue) JoinPortBox.Text = parsed.Port.Value.ToString();
        string code = !string.IsNullOrEmpty(parsed.Code)
            ? parsed.Code
            : (_parsedQrToken.Length == 16 ? _parsedQrToken : new string(rawInput.Where(char.IsDigit).ToArray()));

        if (!_joinWifiMode && code.Length != 16)
        {
            JoinStatusText.Text = "Paste a valid QR Link (gripdrop://...) or switch to Common Wi-Fi.";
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
            JoinStatusText.Text = _joinWifiMode
                ? $"Paired with {peerName} via Common Wi-Fi!"
                : $"Paired with {peerName} via QR Link!";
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
        if (Application.Current?.Resources["MacSuccessBrush"] is IBrush sb)
        {
            PeerDot.Fill = sb;
            PeerStatusLabel.Foreground = sb;
        }
        PeerStatusLabel.Text = $"Connected: {peerName}";
        RefreshDeskQueueUi();
    }

    private void HandleRemoteGrabControl(SocketConnection conn, string type, string fileName, long fileSize)
    {
        long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        switch (type)
        {
            case "grab_hold":
                _crossHoldTracker.Clear();
                _heldFileForCrossDrop = null;
                _heldCrossDropExpiresAtMs = 0L;
                _crossCatchTracker.OnRemoteGrabHold(fileName, fileSize, now);
                RefreshCrossGrabBanner();
                break;

            case "grab_cancel":
                _crossCatchTracker.Clear(resetSuppression: true);
                RefreshCrossGrabBanner();
                break;

            case "grab_declined":
                _catchWatchdogCts?.Cancel();
                _crossCatchTracker.Clear(resetSuppression: true);
                RefreshCrossGrabBanner();
                ShowProtocolError("NO_STAGED_FILE", string.IsNullOrWhiteSpace(fileName)
                    ? "Sender has no file locked/staged for fist drop."
                    : fileName);
                break;

            case "grab_drop":
                bool hadHeld = _crossHoldTracker.ConsumeHeld(now);
                MacDeskFileItem? fileToSend = (_heldFileForCrossDrop != null && (hadHeld || now <= _heldCrossDropExpiresAtMs))
                    ? _heldFileForCrossDrop
                    : null;
                if (fileToSend == null)
                {
                    _selectedDeskFile ??= _deskFiles.FirstOrDefault();
                    fileToSend = _selectedDeskFile;
                }

                if (fileToSend != null && _activeSender == null)
                {
                    _crossHoldTracker.Clear();
                    _heldFileForCrossDrop = null;
                    _heldCrossDropExpiresAtMs = 0L;
                    _selectedDeskFile = fileToSend;
                    _gestureMachine.Reset();
                    _prevTransitionCount = 0;
                    _lastUiGestureState = GestureState.SENDING;
                    RefreshCrossGrabBanner();
                    _ = SendSelectedFileAsync(fromGesture: true, fromGrabDrop: true);
                }
                else
                {
                    string reason = _activeSender != null ? "Mac sender is busy with another transfer." : "No file staged on Mac Desk.";
                    _ = conn.SendGrabDeclinedAsync(reason);
                }
                break;
        }
    }

    private void TriggerRemoteCatchDrop(RemoteGrabOffer? offer)
    {
        _crossCatchTracker.Clear();
        RefreshCrossGrabBanner();
        if (_activeConnection is not { IsConnected: true }) return;

        SwitchToView("Transfer");
        TransferHeaderText.Text = "Receiving File";
        TransferErrorBanner.IsVisible = false;
        TransferCompletedActions.IsVisible = false;
        TransferActiveActions.IsVisible = true;
        _lastCompletedPath = null;
        TransferFileNameText.Text = offer?.FileName ?? "Waiting for peer...";
        TransferPctText.Text = "0%";
        TransferProgressBar.Value = 0;
        TransferSpeedText.Text = "0 KB/s";
        TransferEtaText.Text = "Starting peer stream...";
        TransferSizeProgressText.Text = offer != null ? $"0 KB / {FormatBytes(offer.FileSize)}" : "0 KB / --";

        _catchWatchdogCts?.Cancel();
        _catchWatchdogCts = new CancellationTokenSource();
        var token = _catchWatchdogCts.Token;
        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(6000, token).ConfigureAwait(false);
                Dispatcher.UIThread.Post(() => ShowProtocolError("CATCH_TIMEOUT",
                    "Sender did not start transfer after fist release. Make a fist over a staged file on sender and retry."));
            }
            catch (OperationCanceledException) { }
        }, token);

        _ = _activeConnection.SendGrabDropAsync();
    }

    private void RefreshCrossGrabBanner()
    {
        long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var offer = _crossCatchTracker.ActiveOffer;
        if (offer != null)
        {
            bool locked = _crossCatchTracker.Phase == CatchPhase.FIST_DETECTED;
            CrossDeviceGrabBanner.IsVisible = true;
            CrossDeviceCatchBtn.IsVisible = true;
            CrossDeviceGrabTitle.Text = locked
                ? $"FIST LOCKED — OPEN PALM TO RECEIVE {offer.FileName}"
                : $"PEER HOLDING {offer.FileName} ({FormatBytes(offer.FileSize)})";
            CrossDeviceGrabSubtitle.Text = locked
                ? "Release your fist (open palm) now to receive file on this Mac!"
                : "Hold closed FIST to webcam & open palm to catch, or click Catch Now";
            return;
        }

        if (_heldFileForCrossDrop != null && now <= _heldCrossDropExpiresAtMs)
        {
            CrossDeviceGrabBanner.IsVisible = true;
            CrossDeviceCatchBtn.IsVisible = false;
            CrossDeviceGrabTitle.Text = $"IN FIST: {_heldFileForCrossDrop.FileName}";
            CrossDeviceGrabSubtitle.Text = "Carry fist to paired device's camera & open palm to drop!";
            return;
        }

        CrossDeviceGrabBanner.IsVisible = false;
    }

    private void OnManualCatchNowClicked(object? sender, RoutedEventArgs e)
        => TriggerRemoteCatchDrop(_crossCatchTracker.ActiveOffer);

    private async void OnDismissCrossGrabClicked(object? sender, RoutedEventArgs e)
    {
        _crossCatchTracker.Clear(resetSuppression: true);
        _crossHoldTracker.Clear();
        if (_heldFileForCrossDrop != null)
        {
            _heldFileForCrossDrop = null;
            _heldCrossDropExpiresAtMs = 0L;
            if (_activeConnection is { IsConnected: true })
            {
                try { await _activeConnection.SendGrabCancelAsync(); } catch { }
            }
        }
        RefreshCrossGrabBanner();
    }

    private void OnBackToDeskClicked(object? sender, RoutedEventArgs e) => SwitchToView("Desk");

    private void OnSendSelectedClicked(object? sender, RoutedEventArgs e)
        => _ = SendSelectedFileAsync(fromGesture: false);

    private async Task SendSelectedFileAsync(bool fromGesture = false, bool fromGrabDrop = false)
    {
        _selectedDeskFile ??= _deskFiles.FirstOrDefault();
        if (_activeSender != null || _selectedDeskFile == null) return;
        if (_activeConnection is not { IsConnected: true })
        {
            if (fromGesture)
            {
                SidecarNoticeText.Text = "Gesture Drop triggered, but no peer is connected. Pair in Host or Join tab first.";
                SidecarNoticeBanner.IsVisible = true;
            }
            return;
        }

        bool hadPendingCrossHold = _heldFileForCrossDrop != null || !string.IsNullOrEmpty(_crossHoldTracker.HeldFileName);
        _crossHoldTracker.Clear();
        _heldFileForCrossDrop = null;
        _heldCrossDropExpiresAtMs = 0L;
        RefreshCrossGrabBanner();
        if (hadPendingCrossHold && !fromGrabDrop)
        {
            _ = _activeConnection.SendGrabCancelAsync();
        }

        SwitchToView("Transfer");
        TransferHeaderText.Text = "Sending File";
        TransferErrorBanner.IsVisible = false;
        TransferCompletedActions.IsVisible = false;
        TransferActiveActions.IsVisible = true;
        _lastCompletedPath = null;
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
            _gestureMachine.OnTransferComplete(DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
            _lastUiGestureState = _gestureMachine.State;
            await _historyRepo.UpsertAsync(new TransferRecord
            {
                Id = senderEngine.FileId, Dir = "send", Peer = _pairedPeerName,
                Name = senderEngine.FileName, Mime = senderEngine.MimeType,
                Size = senderEngine.FileSize, Status = "done", Pct = 100.0, Sha256 = sha, Path = _selectedDeskFile.FilePath
            });
            await RefreshHistoryAsync();
            Dispatcher.UIThread.Post(() => ShowTransferCompletedState(true, senderEngine.FileName, senderEngine.FileSize, _selectedDeskFile.FilePath));
        }
        catch (ProtocolException pex)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
            Dispatcher.UIThread.Post(() => ShowProtocolError(pex.ErrorCode, pex.Message));
        }
        catch (OperationCanceledException)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
        }
        catch (Exception ex)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
            Dispatcher.UIThread.Post(() => ShowProtocolError("PEER_LEFT", ex.Message));
        }
        finally
        {
            _activeSender = null;
            RefreshDeskQueueUi();
        }
    }

    private async Task ListenForIncomingFilesAsync(SocketConnection conn, string peerName)
    {
        var receiver = new ChunkReceiver(conn);
        receiver.OfferReceived += offer => Dispatcher.UIThread.Post(() =>
        {
            _catchWatchdogCts?.Cancel();
            _crossCatchTracker.Clear(resetSuppression: true);
            _crossHoldTracker.Clear();
            _heldFileForCrossDrop = null;
            _heldCrossDropExpiresAtMs = 0L;
            RefreshCrossGrabBanner();
            SwitchToView("Transfer");
            TransferHeaderText.Text = "Receiving File";
            TransferErrorBanner.IsVisible = false;
            TransferCompletedActions.IsVisible = false;
            TransferActiveActions.IsVisible = true;
            _lastCompletedPath = null;
            TransferFileNameText.Text = offer.Name;
            TransferPctText.Text = "0%";
            TransferProgressBar.Value = 0;
            TransferSpeedText.Text = "0 KB/s";
            TransferEtaText.Text = "Receiving...";
            TransferSizeProgressText.Text = $"0 KB / {FormatBytes(offer.Size)}";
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
                Dispatcher.UIThread.Post(() => ShowTransferCompletedState(false, res.FileName, res.Size, res.FinalPath));
            }
        }
        catch (ProtocolException pex)
        {
            Dispatcher.UIThread.Post(() => ShowProtocolError(pex.ErrorCode, pex.Message));
        }
        catch { }
    }

    private void UpdateTransferUi(TransferProgressInfo info)
    {
        TransferFileNameText.Text = info.FileName;
        TransferPctText.Text = $"{(int)info.Percent}%";
        TransferProgressBar.Value = info.Percent;
        TransferSizeProgressText.Text = $"{FormatBytes(info.BytesTransferred)} / {FormatBytes(info.TotalBytes)}";

        bool isDone = string.Equals(info.Status, "done", StringComparison.OrdinalIgnoreCase) || info.Percent >= 100.0;
        if (info.BytesPerSecond > 0)
        {
            double mbps = info.BytesPerSecond / (1024.0 * 1024.0);
            TransferSpeedText.Text = mbps >= 1.0 ? $"{mbps:F1} MB/s" : $"{info.BytesPerSecond / 1024.0:F0} KB/s";
        }
        else if (isDone)
        {
            TransferSpeedText.Text = "DONE";
        }
        else
        {
            TransferSpeedText.Text = "0 KB/s";
        }

        DeskTransferStatusCard.IsVisible = true;
        DeskTransferProgressBar.IsVisible = true;
        DeskTransferProgressBar.Value = info.Percent;
        DeskTransferStatusTitle.Text = isDone ? $"Delivered {info.FileName}" : $"Transferring {info.FileName} ({(int)info.Percent}%)";
        DeskTransferStatusDetail.Text = $"{FormatBytes(info.BytesTransferred)} / {FormatBytes(info.TotalBytes)}";

        if (isDone)
        {
            TransferEtaText.Text = "Transfer Complete";
            return;
        }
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

    private void ShowTransferCompletedState(bool isSend, string fileName, long sizeBytes, string? filePath)
    {
        _lastCompletedPath = filePath;
        TransferHeaderText.Text = isSend ? "File Sent" : "File Received";
        TransferFileNameText.Text = fileName;
        TransferPctText.Text = "100%";
        TransferProgressBar.Value = 100.0;
        TransferSizeProgressText.Text = $"{FormatBytes(sizeBytes)} / {FormatBytes(sizeBytes)}";
        if (TransferSpeedText.Text is "0 KB/s" or "0 MB/s") TransferSpeedText.Text = "DONE";
        TransferEtaText.Text = isSend ? "Delivered" : "Saved to Downloads";
        TransferActiveActions.IsVisible = false;
        TransferCompletedActions.IsVisible = true;
        OpenCompletedFileBtn.IsEnabled = !string.IsNullOrEmpty(filePath) && File.Exists(filePath);

        DeskTransferStatusCard.IsVisible = true;
        DeskTransferProgressBar.IsVisible = false;
        DeskTransferStatusTitle.Text = isSend ? $"Sent {fileName}" : $"Received {fileName}";
        DeskTransferStatusDetail.Text = isSend
            ? $"Delivered ({FormatBytes(sizeBytes)}) over LAN"
            : $"Saved ({FormatBytes(sizeBytes)}) to Downloads";
    }

    private void ShowProtocolError(string code, string detail)
    {
        TransferErrorBanner.IsVisible = true;
        TransferErrorTitle.Text = $"Protocol Error: {code}";
        TransferErrorDetail.Text = detail;

        DeskTransferStatusCard.IsVisible = true;
        DeskTransferProgressBar.IsVisible = false;
        DeskTransferStatusTitle.Text = $"Error: {code}";
        DeskTransferStatusDetail.Text = detail;
    }

    private void OnDismissErrorClicked(object? sender, RoutedEventArgs e)
        => TransferErrorBanner.IsVisible = false;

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
        _gestureMachine.OnTransferAborted();
        _lastUiGestureState = _gestureMachine.State;
        _prevTransitionCount = _gestureMachine.GetTransitions().Count;
    }

    private void OnOpenCompletedTransferClick(object? sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_lastCompletedPath) || !File.Exists(_lastCompletedPath)) return;
        try { Process.Start(new ProcessStartInfo("open", $"\"{_lastCompletedPath}\"") { UseShellExecute = false }); } catch { }
    }

    private void OnRevealInFinderClicked(object? sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_lastCompletedPath)) return;
        try { Process.Start(new ProcessStartInfo("open", $"-R \"{_lastCompletedPath}\"") { UseShellExecute = false }); } catch { }
    }

    private async Task RefreshHistoryAsync()
    {
        _allHistory = await _historyRepo.GetAllAsync();
        await Dispatcher.UIThread.InvokeAsync(() =>
        {
            CompletedCountText.Text = _allHistory.Count.ToString();
            ApplyHistoryFilters();
        });
    }

    private void ApplyHistoryFilters()
    {
        if (HistoryListBox == null) return;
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

    private void OnHistoryDirFilterClick(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is string dir)
        {
            _historyDirFilter = dir;
            ApplyHistoryFilters();
        }
    }

    private void OnHistorySearchChanged(object? sender, TextChangedEventArgs e) => ApplyHistoryFilters();
    private void OnHistoryMimeChanged(object? sender, SelectionChangedEventArgs e) => ApplyHistoryFilters();

    private void OnHistoryOpenFileClick(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is TransferRecord rec && File.Exists(rec.Path))
        {
            try { Process.Start(new ProcessStartInfo("open", $"\"{rec.Path}\"") { UseShellExecute = false }); } catch { }
        }
    }

    private void OnHistoryOpenFolderClick(object? sender, RoutedEventArgs e)
    {
        if (sender is Button b && b.Tag is TransferRecord rec && File.Exists(rec.Path))
        {
            try { Process.Start(new ProcessStartInfo("open", $"-R \"{rec.Path}\"") { UseShellExecute = false }); } catch { }
        }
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

    // =========================================================================
    // CAMERA GESTURE ENGINE (PALM -> FIST -> RELEASE)
    // =========================================================================

    private async void OnGestureToggleChanged(object? sender, RoutedEventArgs e)
    {
        if (_loadingSettings || !IsLoaded) return;
        bool enabled = GestureToggleCheckBox.IsChecked == true;
        SaveSettings();

        if (enabled) await StartGestureSidecarAsync();
        else StopGestureSidecar();
    }

    private async Task StartGestureSidecarAsync()
    {
        GestureDebugPanel.IsVisible = true;
        GestureHeaderPill.IsVisible = true;
        SidecarNoticeBanner.IsVisible = false;

        _sidecarClient?.Dispose();
        _gestureMachine.Reset();
        UpdateGestureDebugUi(GestureState.IDLE, _gestureMachine.SmoothedAnchor);

        _sidecarClient = new SidecarWebSocketClient(_gestureMachine);
        GestureHeaderText.Text = "CAM • STARTING";
        _sidecarClient.StateUpdated += (state, anchor) => Dispatcher.UIThread.Post(() =>
        {
            if (SidecarNoticeBanner.IsVisible) SidecarNoticeBanner.IsVisible = false;
            UpdateGestureDebugUi(state, anchor);
        });
        _sidecarClient.SidecarCrashed += notice => Dispatcher.UIThread.Post(() =>
        {
            SidecarNoticeText.Text = $"{notice} (On Mac: run ./setup_camera_mac.sh once inside MACBUILD.)";
            SidecarNoticeBanner.IsVisible = true;
            GestureHeaderText.Text = "CAM • OFFLINE";
            if (Application.Current?.Resources["MacTextTertiaryBrush"] is IBrush tb)
                GestureHeaderDot.Fill = tb;
        });

        string[] candidates =
        [
            System.IO.Path.GetFullPath(System.IO.Path.Combine(AppContext.BaseDirectory, "GestureSidecar", "sidecar.py")),
            System.IO.Path.GetFullPath(System.IO.Path.Combine(AppContext.BaseDirectory, "..", "windows", "GestureSidecar", "sidecar.py")),
            System.IO.Path.GetFullPath(System.IO.Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "windows", "GestureSidecar", "sidecar.py")),
            System.IO.Path.GetFullPath(System.IO.Path.Combine(Environment.CurrentDirectory, "windows", "GestureSidecar", "sidecar.py")),
        ];
        string scriptPath = candidates.FirstOrDefault(File.Exists) ?? candidates[0];

        await _sidecarClient.StartWithProcessAsync(scriptPath, port: 0);
    }

    private void StopGestureSidecar()
    {
        GestureDebugPanel.IsVisible = false;
        GestureHeaderPill.IsVisible = false;
        SidecarNoticeBanner.IsVisible = false;
        _sidecarClient?.Dispose();
        _sidecarClient = null;
        _gestureMachine.Reset();
        _crossCatchTracker.Clear(resetSuppression: true);
        _crossHoldTracker.Clear();
        _heldFileForCrossDrop = null;
        _heldCrossDropExpiresAtMs = 0L;
        RefreshCrossGrabBanner();
        UpdateGestureDebugUi(GestureState.IDLE, _gestureMachine.SmoothedAnchor);
    }

    private void OnReplay30sGestureLogClicked(object? sender, RoutedEventArgs e)
    {
        try
        {
            string? path = FindFixtureLogPath();
            if (path == null)
            {
                SidecarNoticeText.Text = "Could not locate shared/fixtures/gesture_log_30s.json.";
                SidecarNoticeBanner.IsVisible = true;
                return;
            }
            var log = GestureLogReplay.Parse(File.ReadAllText(path));
            _gestureMachine.Reset();
            GestureLogReplay.Replay(log, _gestureMachine);
            GestureDebugPanel.IsVisible = true;
            UpdateGestureDebugUi(_gestureMachine.State, _gestureMachine.SmoothedAnchor);
        }
        catch (Exception ex)
        {
            SidecarNoticeText.Text = $"Replay error: {ex.Message}";
            SidecarNoticeBanner.IsVisible = true;
        }
    }

    private static string? FindFixtureLogPath()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir != null)
        {
            string candidate = System.IO.Path.Combine(dir.FullName, "shared", "fixtures", "gesture_log_30s.json");
            if (File.Exists(candidate)) return candidate;
            dir = dir.Parent;
        }
        return null;
    }

    private void UpdateGestureDebugUi(GestureState state, LandmarkPoint anchor)
    {
        var pose = _gestureMachine.CurrentPose;
        string poseTag = pose switch
        {
            RecognizedPose.OPEN_PALM => "PALM",
            RecognizedPose.FIST => "FIST",
            RecognizedPose.NEUTRAL => "HAND",
            _ => "LISTENING"
        };
        GestureStateText.Text = $"GESTURE: {state} • {poseTag}";
        GestureAnchorText.Text = $"Anchor (LERP 0.25): x={anchor.X:F2}, y={anchor.Y:F2}";
        GestureHeaderText.Text = $"{state} • {poseTag}";
        bool activePose = pose != RecognizedPose.NO_HAND || state != GestureState.IDLE;
        string dotKey = state is GestureState.SENDING or GestureState.DONE
            ? "MacSuccessBrush"
            : activePose ? "MacAccentBrush" : "MacTextTertiaryBrush";
        if (Application.Current?.Resources[dotKey] is IBrush dotBrush)
            GestureHeaderDot.Fill = dotBrush;
        if (Application.Current?.Resources[activePose ? "MacAccentBrush" : "MacBorderBrush"] is IBrush pillBrush)
            GestureHeaderPill.BorderBrush = pillBrush;

        GestureGuideHintText.Text = state switch
        {
            GestureState.IDLE => "Step 1: Hold OPEN PALM facing webcam (0.4s) to select file",
            GestureState.TRAY_OPEN => "Step 2: Close FIST to grab the staged file into your hand",
            GestureState.HOLDING => "Step 3: Move FIST to peer's camera & open palm to drop (or lift high here)",
            GestureState.ARMED => "Step 4: ARMED — OPEN PALM now to launch transfer!",
            GestureState.SENDING => "Hand drop triggered — sending file to paired peer...",
            GestureState.DONE => "Drop complete!",
            _ => ""
        };

        long nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var latestFrame = _sidecarClient?.LastFrame;
        bool isFreshCrossFrame = latestFrame == null || latestFrame.TimestampMs != _lastCrossFrameTs;
        if (latestFrame != null && isFreshCrossFrame)
            _lastCrossFrameTs = latestFrame.TimestampMs;

        var pendingOffer = _crossCatchTracker.ActiveOffer;
        if (pendingOffer != null && isFreshCrossFrame)
        {
            var catchPhase = latestFrame != null
                ? _crossCatchTracker.ProcessFrame(latestFrame, nowMs)
                : _crossCatchTracker.ProcessPose(pose, nowMs);
            if (catchPhase == CatchPhase.TRIGGERED) TriggerRemoteCatchDrop(pendingOffer);
            else RefreshCrossGrabBanner();
        }

        if ((state == GestureState.TRAY_OPEN || state == GestureState.HOLDING) && _selectedDeskFile == null)
        {
            _selectedDeskFile = _deskFiles.FirstOrDefault();
            if (_selectedDeskFile != null)
            {
                SelectedFileNameText.Text = _selectedDeskFile.FileName;
                SelectedFileMetaText.Text = $"{_selectedDeskFile.FormattedSize} • {_selectedDeskFile.FilePath}";
            }
        }

        if (_heldFileForCrossDrop != null && !_crossHoldTracker.IsHeldActive(nowMs))
        {
            _heldFileForCrossDrop = null;
            _heldCrossDropExpiresAtMs = 0L;
            RefreshCrossGrabBanner();
        }

        bool canSenderGrab = _activeSender == null &&
                             _activeConnection is { IsConnected: true } &&
                             !_crossCatchTracker.IsCatchSuppressionActive(nowMs);
        if (canSenderGrab && _selectedDeskFile == null)
        {
            _selectedDeskFile = _deskFiles.FirstOrDefault();
        }

        if (isFreshCrossFrame && canSenderGrab && _selectedDeskFile != null &&
            (latestFrame != null
                ? _crossHoldTracker.ProcessFrame(latestFrame, _selectedDeskFile.FileName, _selectedDeskFile.SizeBytes, true, nowMs)
                : _crossHoldTracker.ProcessPose(pose, _selectedDeskFile.FileName, _selectedDeskFile.SizeBytes, true, nowMs)))
        {
            _heldFileForCrossDrop = _selectedDeskFile;
            _heldCrossDropExpiresAtMs = nowMs + CrossDeviceHoldTracker.HoldTtlMs;
            RefreshCrossGrabBanner();
            _ = _activeConnection!.SendGrabHoldAsync(_selectedDeskFile.FileName, _selectedDeskFile.SizeBytes);
        }

        var transitions = _gestureMachine.GetTransitions();
        if (transitions.Count > _prevTransitionCount)
        {
            var lastTr = transitions[^1];
            _prevTransitionCount = transitions.Count;
            if (lastTr.To == GestureState.HOLDING && canSenderGrab && _selectedDeskFile != null && _heldFileForCrossDrop == null)
            {
                _crossHoldTracker.Lock(_selectedDeskFile.FileName, _selectedDeskFile.SizeBytes, nowMs);
                _heldFileForCrossDrop = _selectedDeskFile;
                _heldCrossDropExpiresAtMs = nowMs + CrossDeviceHoldTracker.HoldTtlMs;
                RefreshCrossGrabBanner();
                _ = _activeConnection!.SendGrabHoldAsync(_selectedDeskFile.FileName, _selectedDeskFile.SizeBytes);
            }
            else if ((lastTr.To == GestureState.SENDING || (lastTr.From == GestureState.HOLDING && lastTr.To == GestureState.IDLE)) && _heldFileForCrossDrop != null)
            {
                _crossHoldTracker.Clear();
                _heldFileForCrossDrop = null;
                _heldCrossDropExpiresAtMs = 0L;
                RefreshCrossGrabBanner();
                if (_activeConnection is { IsConnected: true }) _ = _activeConnection.SendGrabCancelAsync();
            }
        }
        else if (transitions.Count == 0)
        {
            _prevTransitionCount = 0;
        }

        if (state == GestureState.SENDING && _lastUiGestureState != GestureState.SENDING)
        {
            _lastUiGestureState = state;
            _ = SendSelectedFileAsync(fromGesture: true);
        }
        else
        {
            _lastUiGestureState = state;
        }

        var lines = transitions
            .Select(t => $"{t.From} -> {t.To} @ {t.Ts}ms (frames={t.Frames})")
            .Concat(_gestureMachine.GetMisTriggers().Select(m => $"[MIS-TRIGGER] {m.Candidate} ({m.MatchedFrames}/{m.Required}) @ {m.Ts}ms"))
            .Reverse()
            .ToList();
        GestureLogList.ItemsSource = lines;
    }
}
