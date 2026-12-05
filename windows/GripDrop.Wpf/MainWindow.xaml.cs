namespace GripDrop.Wpf;

using System.Collections.ObjectModel;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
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
    private readonly CrossDeviceCatchTracker _crossCatchTracker = new();
    private readonly CrossDeviceHoldTracker _crossHoldTracker = new();
    private CancellationTokenSource? _catchWatchdogCts;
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
    private string? _lastCompletedTransferPath;
    private GestureState _lastUiGestureState = GestureState.IDLE;
    private long _lastCrossFrameTs = -1L;
    private DeskFileItem? _heldFileForCrossDrop;
    private long _heldCrossDropExpiresAtMs;
    private int _prevTransitionCount;
    private bool _joinWifiMode = true;

    private TaskCompletionSource<bool>? _confirmTapTcs;
    private DispatcherTimer? _ttlTimer;
    private bool _isLoadingSettings = true;
    private string _currentThemeKey = "Graphite";

    private sealed class AppSettings
    {
        public string Theme { get; set; } = "Graphite";
        public bool GestureEnabled { get; set; }
        public string? DeviceName { get; set; }
    }

    private static string SettingsFilePath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "GripDrop",
        "settings.json"
    );

    public MainWindow()
    {
        InitializeComponent();

        var saved = LoadSettings();
        DeviceNameBox.Text = string.IsNullOrWhiteSpace(saved.DeviceName) ? Environment.MachineName : saved.DeviceName;
        GestureToggleCheckBox.IsChecked = saved.GestureEnabled;
        if (App.LoopbackMode)
        {
            LoopbackBadge.Visibility = Visibility.Visible;
            JoinIpBox.Text = "127.0.0.1";
        }

        DiscoveredPeersList.ItemsSource = _discoveredPeers;

        DeskTray.FileSelected += item =>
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
            RefreshDeskActionState();
        };
        DeskTray.FileRemoved += removed =>
        {
            if (_heldFileForCrossDrop != null && _heldFileForCrossDrop.FilePath == removed.FilePath)
            {
                _crossHoldTracker.Clear();
                _heldFileForCrossDrop = null;
                _heldCrossDropExpiresAtMs = 0L;
                RefreshCrossGrabBanner();
                if (_activeConnection is { IsConnected: true }) _ = _activeConnection.SendGrabCancelAsync();
            }
            if (_selectedDeskFile?.FilePath == removed.FilePath)
            {
                _selectedDeskFile = null;
            }
            RefreshDeskActionState();
        };
        DeskTray.AddFileRequested += OpenFilePickerForDesk;

        StartDiscovery();
        _ = RefreshHistoryAsync();
        UpdateActiveNavHighlight("Desk");
        ApplyTheme(saved.Theme);
        _isLoadingSettings = false;

        SourceInitialized += (_, _) => ApplyWindowTitleBarColor(_activeThemeSurfaceHex, _activeThemeFgHex);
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
            _sidecarClient?.Dispose();
            _discovery?.Dispose();
            _hostServer?.Dispose();
            _joinerClient?.Dispose();
        };
    }

    private static AppSettings LoadSettings()
    {
        try
        {
            if (File.Exists(SettingsFilePath))
            {
                var json = File.ReadAllText(SettingsFilePath);
                return JsonSerializer.Deserialize<AppSettings>(json) ?? new AppSettings();
            }
        }
        catch { }
        return new AppSettings();
    }

    private void SaveSettings()
    {
        if (_isLoadingSettings) return;
        try
        {
            string? dir = Path.GetDirectoryName(SettingsFilePath);
            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
            var settings = new AppSettings
            {
                Theme = _currentThemeKey,
                GestureEnabled = GestureToggleCheckBox.IsChecked == true,
                DeviceName = DeviceNameBox.Text
            };
            File.WriteAllText(SettingsFilePath, JsonSerializer.Serialize(settings));
        }
        catch { }
    }

    private void StartDiscovery()
    {
        int port = App.OverrideHostPort ?? HostServer.DefaultPort;
        _discovery = new DiscoveryService(DeviceNameBox.Text, port, DiscoveryService.DefaultDiscoveryPort, App.LoopbackMode);
        _discovery.PeerDiscovered += peer =>
        {
            SafeUiInvoke(() =>
            {
                int idx = -1;
                for (int i = 0; i < _discoveredPeers.Count; i++)
                {
                    if (_discoveredPeers[i].Fingerprint == peer.Fingerprint)
                    {
                        idx = i;
                        break;
                    }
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

                NoPeersHint.Visibility = Visibility.Collapsed;
                if (string.IsNullOrWhiteSpace(JoinIpBox.Text) && (peer.IsHosting || _discoveredPeers.Count == 1))
                {
                    JoinIpBox.Text = peer.Ip;
                    JoinPortBox.Text = peer.Port.ToString();
                }
            });
        };
        _discovery.Start();
    }

    // =========================================================================
    // NAVIGATION & DRAG-AND-DROP ("Put it on the desk")
    // =========================================================================

    private bool _sidebarCollapsed;
    private string _currentView = "Desk";

    private void OnNavClick(object sender, RoutedEventArgs e)
    {
        if (sender is not Button btn || btn.Tag is not string viewName) return;
        SwitchToView(viewName);
        if (viewName == "History") _ = RefreshHistoryAsync();
    }

    private void SwitchToView(string viewName)
    {
        bool changed = _currentView != viewName;
        _currentView = viewName;

        FrameworkElement target = viewName switch
        {
            "Host" => HostView,
            "Join" => JoinView,
            "Transfer" => TransferView,
            "History" => HistoryView,
            "Settings" => SettingsView,
            _ => DeskView
        };

        DeskView.Visibility = viewName == "Desk" ? Visibility.Visible : Visibility.Collapsed;
        HostView.Visibility = viewName == "Host" ? Visibility.Visible : Visibility.Collapsed;
        JoinView.Visibility = viewName == "Join" ? Visibility.Visible : Visibility.Collapsed;
        TransferView.Visibility = viewName == "Transfer" ? Visibility.Visible : Visibility.Collapsed;
        HistoryView.Visibility = viewName == "History" ? Visibility.Visible : Visibility.Collapsed;
        SettingsView.Visibility = viewName == "Settings" ? Visibility.Visible : Visibility.Collapsed;

        UpdateActiveNavHighlight(viewName);

        if (changed)
        {
            var slide = new TranslateTransform(0, 12);
            target.RenderTransform = slide;
            target.Opacity = 0.0;
            var ease = new System.Windows.Media.Animation.CubicEase { EasingMode = System.Windows.Media.Animation.EasingMode.EaseOut };
            target.BeginAnimation(OpacityProperty, new System.Windows.Media.Animation.DoubleAnimation(0.0, 1.0, TimeSpan.FromMilliseconds(220)) { EasingFunction = ease });
            slide.BeginAnimation(TranslateTransform.YProperty, new System.Windows.Media.Animation.DoubleAnimation(12.0, 0.0, TimeSpan.FromMilliseconds(240)) { EasingFunction = ease });
        }
    }

    private void UpdateActiveNavHighlight(string activeView)
    {
        var (meta, title) = activeView switch
        {
            "Host" => ("02 / HOST NODE", "SHARE KEY & QR"),
            "Join" => ("03 / JOIN PEER", "DISCOVER & AUTHENTICATE"),
            "Transfer" => ("04 / STREAM ENGINE", "ACTIVE TRANSFER"),
            "History" => ("05 / AUDIT LOG", "TRANSFER HISTORY"),
            "Settings" => ("06 / PREFERENCES", "SYSTEM & SECURITY"),
            _ => ("01 / DESK STAGE", "DROP WORKSPACE")
        };
        if (WorkspaceSectionMeta != null) WorkspaceSectionMeta.Text = meta;
        if (WorkspaceHeaderTitle != null) WorkspaceHeaderTitle.Text = title;

        Button[] navButtons = [NavDeskBtn, NavHostBtn, NavJoinBtn, NavTransferBtn, NavHistoryBtn, NavSettingsBtn];
        foreach (var btn in navButtons)
        {
            if (btn == null) continue;
            bool isSelected = (btn.Tag as string) == activeView;
            btn.Background = isSelected ? (Brush)FindResource("GlassSurfaceElevatedBrush") : Brushes.Transparent;
            btn.BorderBrush = isSelected ? (Brush)FindResource("GlassAccentCyanBrush") : Brushes.Transparent;
            btn.Foreground = isSelected ? (Brush)FindResource("GlassTextPrimaryBrush") : (Brush)FindResource("GlassTextSecondaryBrush");
        }
    }

    private void OnToggleSidebarClicked(object sender, RoutedEventArgs e)
    {
        _sidebarCollapsed = !_sidebarCollapsed;
        SidebarColumn.Width = new GridLength(_sidebarCollapsed ? 70 : 232);
        CollapseSidebarBtn.Content = _sidebarCollapsed ? "»" : "«";
        var vis = _sidebarCollapsed ? Visibility.Collapsed : Visibility.Visible;

        SidebarBrandText.Visibility = vis;
        ThemeModeLabel.Visibility = vis;
        SidebarSectionLabel.Visibility = vis;
        SidebarToolsLabel.Visibility = vis;
        NavLabelDesk.Visibility = vis;
        NavKeyDesk.Visibility = vis;
        NavLabelHost.Visibility = vis;
        NavKeyHost.Visibility = vis;
        NavLabelJoin.Visibility = vis;
        NavKeyJoin.Visibility = vis;
        NavLabelTransfer.Visibility = vis;
        NavKeyTransfer.Visibility = vis;
        NavLabelHistory.Visibility = vis;
        NavKeyHistory.Visibility = vis;
        NavLabelSettings.Visibility = vis;
        NavKeySettings.Visibility = vis;
        NavLabelAdd.Visibility = vis;
        NavKeyAdd.Visibility = vis;
        NavLabelReplay.Visibility = vis;
        NavKeyReplay.Visibility = vis;
        PeerStatusLabel.Visibility = vis;
    }

    private void OnQuickAddFileClicked(object sender, RoutedEventArgs e) => OpenFilePickerForDesk();

    private void RefreshDeskActionState()
    {
        bool isPaired = _activeConnection is { IsConnected: true };
        bool isSending = _activeSender != null;

        if (_selectedDeskFile != null)
        {
            SelectedFileNameText.Text = _selectedDeskFile.FileName;
            SelectedFileMetaText.Text = $"{_selectedDeskFile.FormattedSize} • {_selectedDeskFile.FilePath}";
        }
        else
        {
            SelectedFileNameText.Text = "No file selected";
            SelectedFileMetaText.Text = "Add or drop a file on the left to prepare a transfer.";
        }

        SendSelectedBtn.IsEnabled = isPaired && _selectedDeskFile != null && !isSending;
        SendSelectedBtn.Content = !isPaired
            ? "Connect a Device First"
            : _selectedDeskFile == null
                ? "Select a File First"
                : isSending
                    ? "Sending…"
                    : $"Send to {_pairedPeerName} →";

        if (DeskConnectionDot != null)
            DeskConnectionDot.Fill = (Brush)FindResource(isPaired ? "GlassSuccessBrush" : "GlassTextTertiaryBrush");
        if (DeskConnectionTitle != null)
            DeskConnectionTitle.Text = isPaired ? $"Connected to {_pairedPeerName}" : "Not connected to a device";
        if (DeskConnectionSubtitle != null)
            DeskConnectionSubtitle.Text = isPaired
                ? "Ready for direct encrypted LAN transfer."
                : "Choose Common Wi-Fi or QR Link to connect before sending.";
        DeskQuickPairRow.Visibility = isPaired ? Visibility.Collapsed : Visibility.Visible;
    }

    private void Window_PreviewKeyDown(object sender, System.Windows.Input.KeyEventArgs e)
    {
        if (e.Key == System.Windows.Input.Key.Delete &&
            _currentView == "Desk" &&
            System.Windows.Input.Keyboard.FocusedElement is not TextBox)
        {
            DeskTray.RemoveSelected();
            e.Handled = true;
            return;
        }
        if (System.Windows.Input.Keyboard.Modifiers != System.Windows.Input.ModifierKeys.Control) return;
        switch (e.Key)
        {
            case System.Windows.Input.Key.D1: SwitchToView("Desk"); e.Handled = true; break;
            case System.Windows.Input.Key.D2: SwitchToView("Host"); e.Handled = true; break;
            case System.Windows.Input.Key.D3: SwitchToView("Join"); e.Handled = true; break;
            case System.Windows.Input.Key.D4: SwitchToView("Transfer"); e.Handled = true; break;
            case System.Windows.Input.Key.D5: SwitchToView("History"); _ = RefreshHistoryAsync(); e.Handled = true; break;
            case System.Windows.Input.Key.D6: SwitchToView("Settings"); e.Handled = true; break;
            case System.Windows.Input.Key.O: OpenFilePickerForDesk(); e.Handled = true; break;
            case System.Windows.Input.Key.Return:
                if (_currentView == "Desk" && SendSelectedBtn.IsEnabled)
                {
                    _ = SendSelectedFileAsync(fromGesture: false);
                    e.Handled = true;
                }
                break;
            case System.Windows.Input.Key.R: Preloader.Replay(); e.Handled = true; break;
            case System.Windows.Input.Key.B: OnToggleSidebarClicked(sender, new RoutedEventArgs()); e.Handled = true; break;
        }
    }

    private string _activeThemeSurfaceHex = "#1E2128";
    private string _activeThemeFgHex = "#E4E7EC";

    [DllImport("dwmapi.dll", PreserveSig = true)]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

    private void ApplyWindowTitleBarColor(string surfaceHex, string fgHex)
    {
        try
        {
            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd == IntPtr.Zero) return;
            int darkMode = 1;
            _ = DwmSetWindowAttribute(hwnd, 20, ref darkMode, sizeof(int));

            var sc = (Color)ColorConverter.ConvertFromString(surfaceHex);
            int captionColorRef = sc.R | (sc.G << 8) | (sc.B << 16);
            _ = DwmSetWindowAttribute(hwnd, 35, ref captionColorRef, sizeof(int));

            var fc = (Color)ColorConverter.ConvertFromString(fgHex);
            int textColorRef = fc.R | (fc.G << 8) | (fc.B << 16);
            _ = DwmSetWindowAttribute(hwnd, 36, ref textColorRef, sizeof(int));
        }
        catch { }
    }

    private void OnThemeDotClicked(object sender, RoutedEventArgs e)
    {
        if (sender is not Button b || b.Tag is not string themeKey) return;
        ApplyTheme(themeKey);
    }

    private void ApplyTheme(string themeKey)
    {
        static SolidColorBrush BrushOf(string hex) => new((Color)ColorConverter.ConvertFromString(hex));

        var res = Application.Current.Resources;
        switch (themeKey)
        {
            case "Mist":
                _activeThemeSurfaceHex = "#1F262D";
                _activeThemeFgHex = "#E4E7EC";
                res["GlassBgBrush"] = BrushOf("#FF171C21");
                res["GlassSurfaceBrush"] = BrushOf("#FF1F262D");
                res["GlassSurfaceElevatedBrush"] = BrushOf("#FF273038");
                res["GlassBorderBrush"] = BrushOf("#FF333E4A");
                res["GlassAccentCyanBrush"] = BrushOf("#FF88C0D0");
                res["GlassAccentTextBrush"] = BrushOf("#FF88C0D0");
                res["GlassAccentIndigoBrush"] = BrushOf("#FF6EA5B8");
                res["GlassOnAccentBrush"] = BrushOf("#FF141B20");
                res["GlassPrimaryCtaBrush"] = BrushOf("#FFD7E1E6");
                res["GlassPrimaryCtaFgBrush"] = BrushOf("#FF171C21");
                res["GlassRuleBrush"] = BrushOf("#FF3E4B59");
                res["GlassTextPrimaryBrush"] = BrushOf("#FFE4E7EC");
                res["GlassTextSecondaryBrush"] = BrushOf("#FF9AA1AE");
                res["GlassTextTertiaryBrush"] = BrushOf("#FF8592A0");
                res["GlassSuccessBrush"] = BrushOf("#FF7EC2A4");
                break;

            case "Sandstone":
                _activeThemeSurfaceHex = "#25211E";
                _activeThemeFgHex = "#E4E7EC";
                res["GlassBgBrush"] = BrushOf("#FF1C1917");
                res["GlassSurfaceBrush"] = BrushOf("#FF25211E");
                res["GlassSurfaceElevatedBrush"] = BrushOf("#FF2E2925");
                res["GlassBorderBrush"] = BrushOf("#FF3D3631");
                res["GlassAccentCyanBrush"] = BrushOf("#FFE0A96D");
                res["GlassAccentTextBrush"] = BrushOf("#FFE0A96D");
                res["GlassAccentIndigoBrush"] = BrushOf("#FFC68E55");
                res["GlassOnAccentBrush"] = BrushOf("#FF1F1711");
                res["GlassPrimaryCtaBrush"] = BrushOf("#FFE0D9D0");
                res["GlassPrimaryCtaFgBrush"] = BrushOf("#FF1C1917");
                res["GlassRuleBrush"] = BrushOf("#FF4A413B");
                res["GlassTextPrimaryBrush"] = BrushOf("#FFE4E7EC");
                res["GlassTextSecondaryBrush"] = BrushOf("#FF9AA1AE");
                res["GlassTextTertiaryBrush"] = BrushOf("#FF948B82");
                res["GlassSuccessBrush"] = BrushOf("#FF88BF96");
                break;

            case "Sage":
                _activeThemeSurfaceHex = "#1E2521";
                _activeThemeFgHex = "#E4E7EC";
                res["GlassBgBrush"] = BrushOf("#FF161B18");
                res["GlassSurfaceBrush"] = BrushOf("#FF1E2521");
                res["GlassSurfaceElevatedBrush"] = BrushOf("#FF262F2A");
                res["GlassBorderBrush"] = BrushOf("#FF323E37");
                res["GlassAccentCyanBrush"] = BrushOf("#FF94BFA7");
                res["GlassAccentTextBrush"] = BrushOf("#FF94BFA7");
                res["GlassAccentIndigoBrush"] = BrushOf("#FF7AA38C");
                res["GlassOnAccentBrush"] = BrushOf("#FF141C17");
                res["GlassPrimaryCtaBrush"] = BrushOf("#FFD7E2DC");
                res["GlassPrimaryCtaFgBrush"] = BrushOf("#FF161B18");
                res["GlassRuleBrush"] = BrushOf("#FF3D4B43");
                res["GlassTextPrimaryBrush"] = BrushOf("#FFE4E7EC");
                res["GlassTextSecondaryBrush"] = BrushOf("#FF9AA1AE");
                res["GlassTextTertiaryBrush"] = BrushOf("#FF84938B");
                res["GlassSuccessBrush"] = BrushOf("#FF94BFA7");
                break;

            default: // Graphite (default matte theme)
                themeKey = "Graphite";
                _activeThemeSurfaceHex = "#1E2128";
                _activeThemeFgHex = "#E4E7EC";
                res["GlassBgBrush"] = BrushOf("#FF16181D");
                res["GlassSurfaceBrush"] = BrushOf("#FF1E2128");
                res["GlassSurfaceElevatedBrush"] = BrushOf("#FF262A33");
                res["GlassBorderBrush"] = BrushOf("#FF323744");
                res["GlassAccentCyanBrush"] = BrushOf("#FF8AB4F8");
                res["GlassAccentTextBrush"] = BrushOf("#FF8AB4F8");
                res["GlassAccentIndigoBrush"] = BrushOf("#FF7197D9");
                res["GlassOnAccentBrush"] = BrushOf("#FF141820");
                res["GlassPrimaryCtaBrush"] = BrushOf("#FFD8DEE8");
                res["GlassPrimaryCtaFgBrush"] = BrushOf("#FF16181D");
                res["GlassRuleBrush"] = BrushOf("#FF3B4150");
                res["GlassTextPrimaryBrush"] = BrushOf("#FFE4E7EC");
                res["GlassTextSecondaryBrush"] = BrushOf("#FF9AA1AE");
                res["GlassTextTertiaryBrush"] = BrushOf("#FF848C9B");
                res["GlassSuccessBrush"] = BrushOf("#FF7BC49D");
                break;
        }
        _currentThemeKey = themeKey;
        SaveSettings();
        ApplyWindowTitleBarColor(_activeThemeSurfaceHex, _activeThemeFgHex);
        DeskTray.SetPreset(themeKey);
        UpdateActiveNavHighlight(_currentView);
        UpdateThemeDotStates(themeKey);
        RefreshDeskActionState();
    }

    private void UpdateThemeDotStates(string activeThemeKey)
    {
        var activeStroke = (Brush)FindResource("GlassTextPrimaryBrush");
        var idleStroke = (Brush)FindResource("GlassBorderBrush");
        (Button btn, string tag)[] dots =
        [
            (ThemeDotGraphite, "Graphite"),
            (ThemeDotMist, "Mist"),
            (ThemeDotSandstone, "Sandstone"),
            (ThemeDotSage, "Sage")
        ];
        foreach (var (btn, tag) in dots)
        {
            if (btn == null) continue;
            bool isSelected = tag == activeThemeKey;
            btn.BorderBrush = isSelected ? activeStroke : idleStroke;
            btn.RenderTransformOrigin = new Point(0.5, 0.5);
            btn.RenderTransform = new ScaleTransform(isSelected ? 1.22 : 1.0, isSelected ? 1.22 : 1.0);
        }
    }

    private void OpenFilePickerForDesk()
    {
        var dlg = new OpenFileDialog { Multiselect = true, Title = "Select files to add to GripDrop" };
        if (dlg.ShowDialog() == true)
        {
            foreach (var f in dlg.FileNames) DeskTray.AddFile(f);
        }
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
        bool wifiDirect = AllowWifiDirectCheckBox.IsChecked == true;
        _hostServer?.Dispose();
        _hostServer = new HostServer(port: port, name: DeviceNameBox.Text, loopbackOnly: App.LoopbackMode)
        {
            AllowWifiDirect = wifiDirect
        };

        string c = _hostServer.Code;

        _hostServer.ConfirmIncomingPeerAsync = (devId, peerName) =>
            PromptConfirmTapAsync($"Device \"{peerName}\" wants to pair with your PC.", devId);

        _hostServer.OnPaired += (conn, peerName) =>
        {
            _discovery?.SetHostingState(false);
            SafeUiInvoke(() =>
            {
                SetPairedState(conn, peerName);
                HostStatusText.Text = $"Paired with {peerName}! Listening for incoming files...";
            });
            _ = ListenForIncomingFilesAsync(conn, peerName);
        };

        _hostServer.OnError += (errCode, detail) =>
        {
            SafeUiInvoke(() => ShowProtocolError(errCode, detail));
        };

        _hostServer.Start();
        _discovery?.SetHostingState(true, c, wifiDirect);

        RenderHostQr(c, _hostServer.Port);
        StartHostBtn.IsEnabled = false;
        StopHostBtn.IsEnabled = true;
        HostStatusText.Text = $"Hosting on port {_hostServer.Port}. Pair via Common Wi-Fi or Instant QR.";

        _ttlTimer?.Stop();
        _ttlTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _ttlTimer.Tick += (_, _) =>
        {
            if (_hostServer == null) return;
            int rem = _hostServer.RemainingTtlSeconds;
            HostTtlText.Text = $"QR TTL: {rem / 60:D2}:{rem % 60:D2}";
            if (rem <= 0) OnStopHostClicked(this, new RoutedEventArgs());
        };
        _ttlTimer.Start();
    }

    private void OnAllowWifiDirectChanged(object sender, RoutedEventArgs e)
    {
        bool allowed = AllowWifiDirectCheckBox.IsChecked == true;
        if (_hostServer != null)
        {
            _hostServer.AllowWifiDirect = allowed;
            _discovery?.SetHostingState(true, _hostServer.Code, allowed);
        }
    }

    private void OnStopHostClicked(object sender, RoutedEventArgs e)
    {
        _ttlTimer?.Stop();
        _discovery?.SetHostingState(false);
        _hostServer?.Stop();
        _hostServer = null;
        HostQrCard.Visibility = Visibility.Collapsed;
        HostQrCanvas.Children.Clear();
        HostStatusText.Text = "Host stopped.";
        StartHostBtn.IsEnabled = true;
        StopHostBtn.IsEnabled = false;
    }

    private void RenderHostQr(string code, int port)
    {
        string? lanIp = App.LoopbackMode ? "127.0.0.1" : PairingPayload.GetLocalIpv4Address();
        string uri = PairingPayload.BuildPairingUri(code, lanIp, port);
        HostQrEndpointText.Text = lanIp != null ? $"{lanIp}:{port}" : $"LAN Port {port}";

        bool[,] modules = GripDrop.Core.Crypto.QrCodeEncoder.Encode(uri);
        int size = modules.GetLength(0);
        double cell = HostQrCanvas.Width / size;
        var darkBrush = new SolidColorBrush(Color.FromRgb(7, 11, 18));

        HostQrCanvas.Children.Clear();
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                if (!modules[y, x]) continue;
                var rect = new System.Windows.Shapes.Rectangle
                {
                    Width = cell + 0.35,
                    Height = cell + 0.35,
                    Fill = darkBrush
                };
                Canvas.SetLeft(rect, x * cell);
                Canvas.SetTop(rect, y * cell);
                HostQrCanvas.Children.Add(rect);
            }
        }
        HostQrCard.Visibility = Visibility.Visible;
    }

    private void OnCopyHostLinkClicked(object sender, RoutedEventArgs e)
    {
        if (_hostServer != null)
        {
            string? lanIp = App.LoopbackMode ? "127.0.0.1" : PairingPayload.GetLocalIpv4Address();
            Clipboard.SetText(PairingPayload.BuildPairingUri(_hostServer.Code, lanIp, _hostServer.Port));
            HostStatusText.Text = "Pairing QR link copied to clipboard.";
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

    private string _parsedQrToken = "";

    private void OnQrLinkBoxTextChanged(object sender, TextChangedEventArgs e)
    {
        var parsed = PairingPayload.Parse(JoinQrLinkBox.Text ?? "");
        if (!string.IsNullOrWhiteSpace(parsed.Ip))
            JoinIpBox.Text = parsed.Ip;
        if (parsed.Port.HasValue)
            JoinPortBox.Text = parsed.Port.Value.ToString();
        _parsedQrToken = parsed.Code ?? "";
    }

    private void OnPasteCodeClicked(object sender, RoutedEventArgs e)
    {
        if (!Clipboard.ContainsText()) return;
        string raw = Clipboard.GetText().Trim();
        JoinQrLinkBox.Text = raw;
        var parsed = PairingPayload.Parse(raw);
        if (!string.IsNullOrWhiteSpace(parsed.Ip)) JoinIpBox.Text = parsed.Ip;
        if (parsed.Port.HasValue) JoinPortBox.Text = parsed.Port.Value.ToString();
        _parsedQrToken = parsed.Code ?? "";
        JoinStatusText.Text = _parsedQrToken.Length >= 16
            ? "QR pairing link applied."
            : "Clipboard does not contain a valid gripdrop:// QR link.";
    }

    private void OnDeskPairQrClicked(object sender, RoutedEventArgs e)
    {
        SetJoinMode(wifiMode: false);
        SwitchToView("Join");
    }

    private void OnDeskPairWifiClicked(object sender, RoutedEventArgs e)
    {
        SetJoinMode(wifiMode: true);
        SwitchToView("Join");
    }

    private void OnJoinModeQrClicked(object sender, RoutedEventArgs e) => SetJoinMode(wifiMode: false);
    private void OnJoinModeWifiClicked(object sender, RoutedEventArgs e) => SetJoinMode(wifiMode: true);

    private void SetJoinMode(bool wifiMode)
    {
        _joinWifiMode = wifiMode;
        JoinQrSection.Visibility = wifiMode ? Visibility.Collapsed : Visibility.Visible;
        JoinWifiNoticeBox.Visibility = wifiMode ? Visibility.Visible : Visibility.Collapsed;
        JoinModeWifiBtn.Style = (Style)FindResource(wifiMode ? "GlassPrimaryButton" : "GlassSecondaryButton");
        JoinModeQrBtn.Style = (Style)FindResource(wifiMode ? "GlassSecondaryButton" : "GlassPrimaryButton");
        ConnectJoinBtn.Content = wifiMode ? "Connect on Common Wi-Fi →" : "Connect via QR Link →";
        JoinErrorCard.Visibility = Visibility.Collapsed;
    }

    private async void OnConnectJoinClicked(object sender, RoutedEventArgs e)
    {
        JoinErrorCard.Visibility = Visibility.Collapsed;
        var parsed = PairingPayload.Parse(JoinQrLinkBox?.Text ?? "");
        string code = !string.IsNullOrEmpty(parsed.Code) ? parsed.Code : _parsedQrToken;
        string ip = !string.IsNullOrWhiteSpace(parsed.Ip) && !_joinWifiMode ? parsed.Ip : JoinIpBox.Text.Trim();
        if (parsed.Port.HasValue && !_joinWifiMode) JoinPortBox.Text = parsed.Port.Value.ToString();

        if (!_joinWifiMode && code.Length != 16)
        {
            JoinErrorTitle.Text = "QR pairing link required";
            JoinErrorMessage.Text = "Paste a gripdrop:// QR link from the Host's Instant QR card, or switch to Common Wi-Fi Quick Pair.";
            JoinErrorTechDetail.Text = "Missing gripdrop://pair QR link.";
            JoinErrorCard.Visibility = Visibility.Visible;
            return;
        }

        if (string.IsNullOrWhiteSpace(ip))
        {
            DiscoveredPeer? matched = null;
            if (!_joinWifiMode)
            {
                string keyTag = GripDrop.Core.Crypto.CryptoService.ComputeKeyTag(code);
                matched = _discoveredPeers.FirstOrDefault(p => !string.IsNullOrEmpty(keyTag) && p.KeyTag == keyTag);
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
            JoinErrorTitle.Text = "No host IP selected";
            JoinErrorMessage.Text = "Select a discovered peer from the list on the left, keep both devices on the same Wi-Fi, or enter the host's LAN IPv4 address.";
            JoinErrorTechDetail.Text = "Target Host IP was blank.";
            JoinErrorCard.Visibility = Visibility.Visible;
            JoinIpBox.Focus();
            return;
        }

        if (!int.TryParse(JoinPortBox.Text.Trim(), out int port) || port < 1 || port > 65535)
            port = HostServer.DefaultPort;

        ConnectJoinBtn.IsEnabled = false;
        JoinStatusText.Text = $"Connecting to {ip}:{port}...";

        try
        {
            _joinerClient?.Dispose();
            _joinerClient = new JoinerClient(ip, port, name: DeviceNameBox.Text);

            var conn = await _joinerClient.ConnectAndHandshakeAsync((hostId, hostName) =>
                PromptConfirmTapAsync($"Confirm pairing with Host \"{hostName}\"?", hostId));

            if (_joinWifiMode)
            {
                JoinStatusText.Text = "Confirming Common Wi-Fi encrypted session...";
                await _joinerClient.SubmitWifiPairAsync();
            }
            else
            {
                JoinStatusText.Text = "Verifying QR pairing session...";
                await _joinerClient.SubmitCodeAsync(code);
            }

            string peerName = _joinerClient.HostName ?? "Host";
            SetPairedState(conn, peerName);
            JoinStatusText.Text = _joinWifiMode
                ? $"Paired with {peerName} via Common Wi-Fi!"
                : $"Paired with {peerName} via QR Link!";
            _ = ListenForIncomingFilesAsync(conn, peerName);
        }
        catch (ProtocolException pex)
        {
            ShowProtocolError(pex.ErrorCode, pex.Message);
            JoinStatusText.Text = "";
            JoinErrorTitle.Text = pex.ErrorCode == "CODE_MISMATCH" ? "Incorrect 16-digit key" : $"Protocol error ({pex.ErrorCode})";
            JoinErrorMessage.Text = pex.Message;
            JoinErrorTechDetail.Text = pex.ToString();
            JoinErrorCard.Visibility = Visibility.Visible;
        }
        catch (System.Net.Sockets.SocketException sex)
        {
            JoinStatusText.Text = "";
            JoinErrorTitle.Text = "Couldn't reach host on LAN";
            JoinErrorMessage.Text = (ip == "127.0.0.1" || ip == "::1")
                ? $"Refused on localhost ({ip}:{port}). To connect to another device, select it in Discovered Peers or enter its Wi-Fi IPv4."
                : $"Couldn't connect to {ip}:{port}. Check that Host Mode is running and firewall allows TCP port {port}.";
            JoinErrorTechDetail.Text = $"{sex.SocketErrorCode}: {sex.Message}";
            JoinErrorCard.Visibility = Visibility.Visible;
        }
        catch (TimeoutException tex)
        {
            JoinStatusText.Text = "";
            JoinErrorTitle.Text = "Connection timed out";
            JoinErrorMessage.Text = tex.Message;
            JoinErrorTechDetail.Text = tex.ToString();
            JoinErrorCard.Visibility = Visibility.Visible;
        }
        catch (Exception ex)
        {
            JoinStatusText.Text = "";
            JoinErrorTitle.Text = "Connection error";
            JoinErrorMessage.Text = ex.Message;
            JoinErrorTechDetail.Text = ex.ToString();
            JoinErrorCard.Visibility = Visibility.Visible;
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

    private void SetPairedState(SocketConnection conn, string peerName)
    {
        conn.StartSessionDemux();
        conn.GrabControlReceived += (type, fileName, fileSize) =>
            SafeUiInvoke(() => HandleRemoteGrabControl(conn, type, fileName, fileSize));
        _activeConnection = conn;
        _pairedPeerName = peerName;
        PeerDot.Fill = (Brush)FindResource("GlassSuccessBrush");
        PeerStatusLabel.Text = $"Connected: {peerName}";
        PeerStatusLabel.Foreground = (Brush)FindResource("GlassSuccessBrush");
        RefreshDeskActionState();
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
                DeskFileItem? fileToSend = (_heldFileForCrossDrop != null && (hadHeld || now <= _heldCrossDropExpiresAtMs))
                    ? _heldFileForCrossDrop
                    : null;
                if (fileToSend == null)
                {
                    DeskTray.SelectFirstIfNone(_selectedDeskFile);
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
                    string reason = _activeSender != null
                        ? "Sender is busy with an active transfer."
                        : "No file staged on sender Desk.";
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
        TransferErrorBanner.Visibility = Visibility.Collapsed;
        TransferCompletedActions.Visibility = Visibility.Collapsed;
        TransferActiveActions.Visibility = Visibility.Visible;
        _lastCompletedTransferPath = null;
        TransferFileNameText.Text = offer?.FileName ?? "Waiting for peer...";
        TransferPctText.Text = "0%";
        TransferProgressBar.Value = 0;
        TransferSpeedText.Text = "0 KB/s";
        TransferEtaText.Text = "Starting peer stream...";
        TransferSizeProgressText.Text = offer != null ? $"0 KB / {FormatBytes(offer.FileSize)}" : "0 KB / --";

        _catchWatchdogCts?.Cancel();
        _catchWatchdogCts = new CancellationTokenSource();
        var watchdogToken = _catchWatchdogCts.Token;
        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(6000, watchdogToken).ConfigureAwait(false);
                SafeUiInvoke(() => ShowProtocolError("CATCH_TIMEOUT",
                    "Sender did not start transfer after fist release. Make a fist over a staged file on the sender and retry."));
            }
            catch (OperationCanceledException) { }
        }, watchdogToken);

        _ = _activeConnection.SendGrabDropAsync();
    }

    private void RefreshCrossGrabBanner()
    {
        long now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var offer = _crossCatchTracker.ActiveOffer;
        if (offer != null)
        {
            bool locked = _crossCatchTracker.Phase == CatchPhase.FIST_DETECTED;
            CrossDeviceGrabBanner.Visibility = Visibility.Visible;
            CrossDeviceCatchBtn.Visibility = Visibility.Visible;
            CrossDeviceGrabTitle.Text = locked
                ? $"FIST LOCKED — OPEN PALM TO RECEIVE {offer.FileName}"
                : $"PEER HOLDING {offer.FileName} ({FormatBytes(offer.FileSize)})";
            CrossDeviceGrabSubtitle.Text = locked
                ? "Release your fist (open palm) now to receive file on this PC!"
                : "Hold closed FIST in front of webcam, then open palm to drop";
            return;
        }

        if (_heldFileForCrossDrop != null && now <= _heldCrossDropExpiresAtMs)
        {
            CrossDeviceGrabBanner.Visibility = Visibility.Visible;
            CrossDeviceCatchBtn.Visibility = Visibility.Collapsed;
            CrossDeviceGrabTitle.Text = $"IN FIST: {_heldFileForCrossDrop.FileName}";
            CrossDeviceGrabSubtitle.Text = "Carry fist to paired device's camera & open palm to drop!";
            return;
        }

        CrossDeviceGrabBanner.Visibility = Visibility.Collapsed;
    }

    private void OnManualCatchNowClicked(object sender, RoutedEventArgs e)
        => TriggerRemoteCatchDrop(_crossCatchTracker.ActiveOffer);

    private async void OnDismissCrossGrabClicked(object sender, RoutedEventArgs e)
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

    // =========================================================================
    // FILE TRANSFER (SEND & RECEIVE)
    // =========================================================================

    private void OnSendSelectedClicked(object sender, RoutedEventArgs e)
        => _ = SendSelectedFileAsync(fromGesture: false);

    private async Task SendSelectedFileAsync(bool fromGesture = false, bool fromGrabDrop = false)
    {
        if (_activeSender != null) return;
        if (_selectedDeskFile == null)
        {
            if (!fromGesture) MessageBox.Show("Select or drop a file on the Desk first.", "GripDrop", MessageBoxButton.OK, MessageBoxImage.Information);
            return;
        }
        if (_activeConnection == null || !_activeConnection.IsConnected)
        {
            if (fromGesture)
            {
                SidecarNoticeText.Text = "Gesture Drop triggered, but no peer is connected. Pair in Host or Join tab first.";
                SidecarNoticeBanner.Visibility = Visibility.Visible;
            }
            else
            {
                MessageBox.Show("Pair with a peer in Host or Join tab first.", "GripDrop", MessageBoxButton.OK, MessageBoxImage.Information);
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
        TransferErrorBanner.Visibility = Visibility.Collapsed;
        TransferCompletedActions.Visibility = Visibility.Collapsed;
        TransferActiveActions.Visibility = Visibility.Visible;
        _lastCompletedTransferPath = null;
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

        senderEngine.ProgressChanged += info => SafeUiInvoke(() => UpdateTransferUi(info));

        try
        {
            string sha = await senderEngine.SendAsync(0, _transferCts.Token);
            _gestureMachine.OnTransferComplete(DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
            _lastUiGestureState = _gestureMachine.State;
            await _historyRepo.UpsertAsync(record with { Status = "done", Pct = 100.0, Sha256 = sha });
            await RefreshHistoryAsync();
            ShowTransferCompletedState(isSend: true, senderEngine.FileName, senderEngine.FileSize, _selectedDeskFile.FilePath);
        }
        catch (ProtocolException pex)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
            await _historyRepo.UpsertAsync(record with { Status = "failed" });
            ShowProtocolError(pex.ErrorCode, pex.Message);
        }
        catch (OperationCanceledException)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
            await _historyRepo.UpsertAsync(record with { Status = "paused" });
        }
        catch (Exception ex)
        {
            _gestureMachine.OnTransferAborted();
            _lastUiGestureState = _gestureMachine.State;
            _prevTransitionCount = _gestureMachine.GetTransitions().Count;
            await _historyRepo.UpsertAsync(record with { Status = "failed" });
            ShowProtocolError("PEER_LEFT", ex.Message);
        }
        finally
        {
            _activeSender = null;
            RefreshDeskActionState();
        }
    }

    private async Task ListenForIncomingFilesAsync(SocketConnection conn, string peerName)
    {
        var receiver = new ChunkReceiver(conn);
        receiver.OfferReceived += offer => SafeUiInvoke(() =>
        {
            _catchWatchdogCts?.Cancel();
            _crossCatchTracker.Clear(resetSuppression: true);
            _crossHoldTracker.Clear();
            SwitchToView("Transfer");
            _heldFileForCrossDrop = null;
            _heldCrossDropExpiresAtMs = 0L;
            RefreshCrossGrabBanner();
            TransferHeaderText.Text = "Receiving File";
            TransferErrorBanner.Visibility = Visibility.Collapsed;
            TransferCompletedActions.Visibility = Visibility.Collapsed;
            TransferActiveActions.Visibility = Visibility.Visible;
            _lastCompletedTransferPath = null;
            TransferFileNameText.Text = offer.Name;
            TransferPctText.Text = "0%";
            TransferProgressBar.Value = 0;
            TransferSizeProgressText.Text = $"0 KB / {FormatBytes(offer.Size)}";
        });

        receiver.ProgressChanged += info => SafeUiInvoke(() => UpdateTransferUi(info));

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
                await (await Dispatcher.InvokeAsync(async () =>
                {
                    ShowTransferCompletedState(isSend: false, result.FileName, result.Size, result.FinalPath);
                    await RefreshHistoryAsync();
                })).ConfigureAwait(false);
            }
        }
        catch (ProtocolException pex)
        {
            SafeUiInvoke(() => ShowProtocolError(pex.ErrorCode, pex.Message));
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

        bool isDone = string.Equals(info.Status, "done", StringComparison.OrdinalIgnoreCase) || info.Percent >= 100.0;

        if (info.BytesPerSecond > 0)
        {
            double mbPerSec = info.BytesPerSecond / (1024.0 * 1024.0);
            TransferSpeedText.Text = mbPerSec >= 1.0 ? $"{mbPerSec:F1} MB/s" : $"{info.BytesPerSecond / 1024.0:F0} KB/s";
        }
        else if (isDone)
        {
            TransferSpeedText.Text = "DONE";
        }
        else
        {
            TransferSpeedText.Text = "0 KB/s";
        }

        DeskTransferStatusCard.Visibility = Visibility.Visible;
        DeskTransferProgressBar.Visibility = Visibility.Visible;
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
        _lastCompletedTransferPath = filePath;
        TransferHeaderText.Text = isSend ? "File Sent" : "File Received";
        TransferFileNameText.Text = fileName;
        TransferPctText.Text = "100%";
        TransferProgressBar.Value = 100.0;
        TransferSizeProgressText.Text = $"{FormatBytes(sizeBytes)} / {FormatBytes(sizeBytes)}";
        if (TransferSpeedText.Text == "0 KB/s" || TransferSpeedText.Text == "0 MB/s")
            TransferSpeedText.Text = "DONE";
        TransferEtaText.Text = isSend ? "Delivered" : "Saved to Downloads";
        TransferActiveActions.Visibility = Visibility.Collapsed;
        TransferCompletedActions.Visibility = Visibility.Visible;
        OpenCompletedFileBtn.IsEnabled = !string.IsNullOrEmpty(filePath) && File.Exists(filePath);

        DeskTransferStatusCard.Visibility = Visibility.Visible;
        DeskTransferProgressBar.Visibility = Visibility.Collapsed;
        DeskTransferStatusTitle.Text = isSend ? $"Sent {fileName}" : $"Received {fileName}";
        DeskTransferStatusDetail.Text = isSend
            ? $"Delivered ({FormatBytes(sizeBytes)}) over LAN"
            : $"Saved ({FormatBytes(sizeBytes)}) to Downloads";
    }

    private void OnOpenCompletedTransferClick(object sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_lastCompletedTransferPath) || !File.Exists(_lastCompletedTransferPath)) return;
        try
        {
            Process.Start(new ProcessStartInfo(_lastCompletedTransferPath) { UseShellExecute = true });
        }
        catch (Exception ex)
        {
            MessageBox.Show($"Could not open file: {ex.Message}", "GripDrop");
        }
    }

    private void OnOpenCompletedFolderClick(object sender, RoutedEventArgs e)
    {
        if (string.IsNullOrEmpty(_lastCompletedTransferPath) || !File.Exists(_lastCompletedTransferPath)) return;
        Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{_lastCompletedTransferPath}\"") { UseShellExecute = true });
    }

    private void OnBackToDeskClicked(object sender, RoutedEventArgs e) => SwitchToView("Desk");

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
        _gestureMachine.OnTransferAborted();
        _lastUiGestureState = _gestureMachine.State;
        _prevTransitionCount = _gestureMachine.GetTransitions().Count;
    }

    private void ShowProtocolError(string code, string detail)
    {
        TransferErrorBanner.Visibility = Visibility.Visible;
        TransferErrorTitle.Text = $"Protocol Error: {code}";
        TransferErrorDetail.Text = detail;

        DeskTransferStatusCard.Visibility = Visibility.Visible;
        DeskTransferProgressBar.Visibility = Visibility.Collapsed;
        DeskTransferStatusTitle.Text = $"Error: {code}";
        DeskTransferStatusDetail.Text = detail;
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
        SaveSettings();
    }

    private async void OnGestureToggleChanged(object sender, RoutedEventArgs e)
    {
        if (_isLoadingSettings || !IsLoaded) return;
        bool enabled = GestureToggleCheckBox.IsChecked == true;
        SaveSettings();

        if (enabled)
        {
            await StartGestureSidecarAsync();
        }
        else
        {
            StopGestureSidecar();
        }
    }

    private async Task StartGestureSidecarAsync()
    {
        GestureDebugPanel.Visibility = Visibility.Visible;
        GestureHeaderPill.Visibility = Visibility.Visible;
        SidecarNoticeBanner.Visibility = Visibility.Collapsed;

        _sidecarClient?.Dispose();
        _gestureMachine.Reset();
        UpdateGestureDebugUi(GestureState.IDLE, _gestureMachine.SmoothedAnchor);

        _sidecarClient = new SidecarWebSocketClient(_gestureMachine);
        GestureHeaderText.Text = "CAM • STARTING";
        _sidecarClient.StateUpdated += (state, anchor) => SafeUiInvoke(() =>
        {
            if (SidecarNoticeBanner.Visibility == Visibility.Visible)
                SidecarNoticeBanner.Visibility = Visibility.Collapsed;
            UpdateGestureDebugUi(state, anchor);
        });
        _sidecarClient.SidecarCrashed += notice => SafeUiInvoke(() =>
        {
            SidecarNoticeText.Text = notice;
            SidecarNoticeBanner.Visibility = Visibility.Visible;
            GestureHeaderText.Text = "CAM • OFFLINE";
            GestureHeaderDot.Fill = (Brush)FindResource("GlassTextTertiaryBrush");
        });

        string[] candidateScripts =
        [
            Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "GestureSidecar", "sidecar.py")),
            Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "windows", "GestureSidecar", "sidecar.py")),
            Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "..", "..", "..", "..", "GestureSidecar", "sidecar.py")),
            Path.GetFullPath(Path.Combine(Environment.CurrentDirectory, "windows", "GestureSidecar", "sidecar.py")),
        ];
        string scriptPath = candidateScripts.FirstOrDefault(File.Exists) ?? candidateScripts[0];

        await _sidecarClient.StartWithProcessAsync(scriptPath, port: 0);
    }

    private void StopGestureSidecar()
    {
        GestureDebugPanel.Visibility = Visibility.Collapsed;
        GestureHeaderPill.Visibility = Visibility.Collapsed;
        SidecarNoticeBanner.Visibility = Visibility.Collapsed;
        _sidecarClient?.Dispose();
        _sidecarClient = null;
        _gestureMachine.Reset();
        UpdateGestureDebugUi(GestureState.IDLE, _gestureMachine.SmoothedAnchor);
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
        GestureHeaderDot.Fill = (Brush)FindResource(
            state is GestureState.SENDING or GestureState.DONE
                ? "GlassSuccessBrush"
                : activePose ? "GlassAccentCyanBrush" : "GlassTextTertiaryBrush"
        );
        GestureHeaderPill.BorderBrush = (Brush)FindResource(
            activePose ? "GlassAccentCyanBrush" : "GlassBorderBrush"
        );
        GestureGuideHintText.Text = state switch
        {
            GestureState.IDLE => "Step 1: Hold OPEN PALM facing webcam (0.4s) to select file",
            GestureState.TRAY_OPEN => "Step 2: Close FIST to grab the staged file card into your hand",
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
            if (catchPhase == CatchPhase.TRIGGERED)
            {
                TriggerRemoteCatchDrop(pendingOffer);
            }
            else
            {
                RefreshCrossGrabBanner();
            }
        }

        if (state == GestureState.TRAY_OPEN)
        {
            DeskTray.SetOpen(true);
            DeskTray.SelectFirstIfNone(_selectedDeskFile);
        }
        if (state == GestureState.HOLDING)
        {
            DeskTray.SelectFirstIfNone(_selectedDeskFile);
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
            DeskTray.SelectFirstIfNone(_selectedDeskFile);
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

    private void SafeUiInvoke(Action action)
    {
        if (Dispatcher.HasShutdownStarted || Dispatcher.HasShutdownFinished) return;
        Dispatcher.BeginInvoke(action);
    }

    private static string FormatBytes(long bytes) => bytes switch
    {
        < 1024 => $"{bytes} B",
        < 1024 * 1024 => $"{bytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{bytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{bytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}
