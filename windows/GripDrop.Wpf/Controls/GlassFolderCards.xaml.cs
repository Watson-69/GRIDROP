namespace GripDrop.Wpf.Controls;

using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shapes;

public sealed record DeskFileItem(string FilePath, string FileName, long SizeBytes, string Extension)
{
    public string FormattedSize => SizeBytes switch
    {
        < 1024 => $"{SizeBytes} B",
        < 1024 * 1024 => $"{SizeBytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{SizeBytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{SizeBytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}

public partial class GlassFolderCards : UserControl
{
    private sealed record CardVisual(
        Border Card,
        DeskFileItem Item,
        int Index,
        ScaleTransform Scale,
        RotateTransform Rotate,
        TranslateTransform Translate,
        Grid InnerContent,
        Ellipse ActiveDot);

    private readonly List<DeskFileItem> _files = new();
    private readonly List<CardVisual> _cardVisuals = new();
    private readonly Stopwatch _frameClock = new();
    private readonly Stopwatch _dragClock = Stopwatch.StartNew();

    private bool _renderHooked;
    private double _lastFrameSeconds;
    private bool _isOpen = true;
    private double _openProgress = 1.0;
    private string? _selectedPath;
    private double _orbitAngleDeg;
    private double _orbitVelocityDegPerSec;
    private double? _snapTargetDeg;
    private bool _isDraggingOrbit;
    private bool _dragMoved;
    private double _dragStartX;
    private double _lastDragX;
    private double _lastDragSeconds;

    public event Action<DeskFileItem>? FileSelected;
    public event Action? AddFileRequested;
    public event Action<string[]>? FilesDropped;

    public IReadOnlyList<DeskFileItem> Files => _files;

    public GlassFolderCards()
    {
        InitializeComponent();
        Loaded += (_, _) => EnsureRenderLoop();
        Unloaded += (_, _) => StopRenderLoop();
        RefreshCards();
    }

    private static double ShortestDegDelta(double target, double current)
    {
        double diff = (target - current) % 360.0;
        if (diff > 180.0) diff -= 360.0;
        if (diff < -180.0) diff += 360.0;
        return diff;
    }

    private int FindFrontIndex()
    {
        int n = _files.Count;
        if (n <= 1) return 0;
        double spacingDeg = 360.0 / n;
        int bestIdx = 0;
        double bestCos = -2.0;
        for (int i = 0; i < n; i++)
        {
            double deg = (i * spacingDeg + _orbitAngleDeg) * Math.PI / 180.0;
            double c = Math.Cos(deg);
            if (c > bestCos)
            {
                bestCos = c;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void RotateToIndex(int index)
    {
        if (_files.Count == 0) return;
        int n = _files.Count;
        int safeIdx = ((index % n) + n) % n;
        double idealMod = -safeIdx * (360.0 / n);
        _orbitVelocityDegPerSec = 0.0;
        _snapTargetDeg = _orbitAngleDeg + ShortestDegDelta(idealMod, _orbitAngleDeg);

        var item = _files[safeIdx];
        if (_selectedPath != item.FilePath)
        {
            _selectedPath = item.FilePath;
            FileSelected?.Invoke(item);
        }
        EnsureRenderLoop();
    }

    private void EnsureRenderLoop()
    {
        if (_renderHooked || !IsLoaded) return;
        bool needsAnim = Math.Abs((_isOpen ? 1.0 : 0.0) - _openProgress) > 0.002 ||
                         (_isOpen && _files.Count > 1 && (Math.Abs(_orbitVelocityDegPerSec) > 1.0 || _snapTargetDeg != null));
        if (!needsAnim) return;

        _frameClock.Restart();
        _lastFrameSeconds = 0.0;
        CompositionTarget.Rendering += OnRenderFrame;
        _renderHooked = true;
    }

    private void StopRenderLoop()
    {
        if (!_renderHooked) return;
        CompositionTarget.Rendering -= OnRenderFrame;
        _renderHooked = false;
    }

    private void OnRenderFrame(object? sender, EventArgs e)
    {
        double now = _frameClock.Elapsed.TotalSeconds;
        double dt = Math.Clamp(now - _lastFrameSeconds, 0.001, 0.05);
        _lastFrameSeconds = now;

        bool active = false;

        // Smoothly ease pocket open/close
        double targetOpen = _isOpen ? 1.0 : 0.0;
        if (Math.Abs(targetOpen - _openProgress) > 0.002)
        {
            _openProgress += (targetOpen - _openProgress) * (1.0 - Math.Exp(-12.0 * dt));
            active = true;
        }
        else
        {
            _openProgress = targetOpen;
        }

        // Force-momentum spin + magnetic detent snap to nearest card
        if (_isOpen && !_isDraggingOrbit && _files.Count > 1)
        {
            if (Math.Abs(_orbitVelocityDegPerSec) > 32.0)
            {
                _orbitAngleDeg += _orbitVelocityDegPerSec * dt;
                _orbitVelocityDegPerSec *= Math.Exp(-3.8 * dt);
                active = true;
            }
            else
            {
                _orbitVelocityDegPerSec = 0.0;
                int frontIdx = FindFrontIndex();
                double target = _snapTargetDeg ?? (_orbitAngleDeg + ShortestDegDelta(-(frontIdx * (360.0 / _files.Count)), _orbitAngleDeg));
                _snapTargetDeg = target;

                double diff = target - _orbitAngleDeg;
                if (Math.Abs(diff) < 0.2)
                {
                    _orbitAngleDeg = target;
                    _snapTargetDeg = null;
                    int settledIdx = FindFrontIndex();
                    var settledItem = _files[settledIdx];
                    if (_selectedPath != settledItem.FilePath)
                    {
                        _selectedPath = settledItem.FilePath;
                        FileSelected?.Invoke(settledItem);
                    }
                }
                else
                {
                    _orbitAngleDeg += diff * (1.0 - Math.Exp(-11.5 * dt));
                    active = true;
                }
            }
        }

        UpdateOrbitTransforms();
        if (!active) StopRenderLoop();
    }

    public void SetPreset(string presetName)
    {
        var stops = presetName switch
        {
            "Aurora" => new[] { "#09121E", "#134E4A", "#2DD4BF", "#1D1B4B" },
            "Ember" => new[] { "#160B0D", "#6B1D1D", "#FB923C", "#2A1418" },
            "Verdant" => new[] { "#09140E", "#14532D", "#34D399", "#102218" },
            _ => new[] { "#0A1220", "#163B6E", "#38BDF8", "#131D30" } // Glacier
        };

        var targetColors = stops.Select(hex => (Color)ColorConverter.ConvertFromString(hex)).ToArray();

        if (BackArtPanel.Background is not LinearGradientBrush existingBrush || existingBrush.IsFrozen || existingBrush.GradientStops.Count != 4)
        {
            var fresh = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
            fresh.GradientStops.Add(new GradientStop(targetColors[0], 0.0));
            fresh.GradientStops.Add(new GradientStop(targetColors[1], 0.45));
            fresh.GradientStops.Add(new GradientStop(targetColors[2], 0.85));
            fresh.GradientStops.Add(new GradientStop(targetColors[3], 1.0));
            BackArtPanel.Background = fresh;
        }
        else
        {
            var ease = new CubicEase { EasingMode = EasingMode.EaseInOut };
            var duration = TimeSpan.FromMilliseconds(420);
            for (int i = 0; i < 4; i++)
            {
                var anim = new ColorAnimation(targetColors[i], duration) { EasingFunction = ease };
                existingBrush.GradientStops[i].BeginAnimation(GradientStop.ColorProperty, anim);
            }
        }

        RefreshCards();
    }

    public void AddFile(string path)
    {
        if (!File.Exists(path)) return;
        var info = new FileInfo(path);
        var existing = _files.FirstOrDefault(f => string.Equals(f.FilePath, path, StringComparison.OrdinalIgnoreCase));
        if (existing == null)
        {
            var item = new DeskFileItem(path, info.Name, info.Length, info.Extension.TrimStart('.').ToUpperInvariant());
            _files.Add(item);
            _selectedPath = item.FilePath;
            _isOpen = true;
            int idx = _files.Count - 1;
            _orbitVelocityDegPerSec = 0.0;
            _snapTargetDeg = _files.Count > 1
                ? _orbitAngleDeg + ShortestDegDelta(-(idx * (360.0 / _files.Count)), _orbitAngleDeg)
                : 0.0;
            RefreshCards();
            EnsureRenderLoop();
            FileSelected?.Invoke(item);
        }
        else
        {
            int idx = _files.IndexOf(existing);
            RotateToIndex(idx);
            RefreshCards();
        }
    }

    private void RefreshCards()
    {
        FileCardsCanvas.Children.Clear();
        _cardVisuals.Clear();
        EmptyHintText.Visibility = _files.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        OrbitCounterPill.Visibility = (_isOpen && _files.Count > 1) ? Visibility.Visible : Visibility.Collapsed;

        string stateLabel = _isOpen ? "Halo Orbit" : "Tucked";
        string dragHint = _files.Count > 1 && _isOpen ? " • Flick fast or scroll to spin" : " • Drop files onto window";
        TrayCountText.Text = $"{_files.Count} {(_files.Count == 1 ? "file" : "files")} • {stateLabel}{dragHint}";

        var surfaceBrush = (TryFindResource("GlassSurfaceBrush") as SolidColorBrush)?.Color ?? Color.FromRgb(15, 22, 36);
        var elevatedBrush = (TryFindResource("GlassSurfaceElevatedBrush") as SolidColorBrush)?.Color ?? Color.FromRgb(23, 34, 54);
        var borderBrushRes = TryFindResource("GlassBorderBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(38, 54, 84));
        var bgBadgeBrush = TryFindResource("GlassBgBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(8, 12, 20));
        var accentBrush = TryFindResource("GlassAccentCyanBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(56, 189, 248));
        var fgBrush = TryFindResource("GlassTextPrimaryBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(242, 246, 252));
        var fgSecBrush = TryFindResource("GlassTextSecondaryBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(159, 179, 206));

        int n = _files.Count;
        for (int i = 0; i < n; i++)
        {
            var file = _files[i];

            var scaleTransform = new ScaleTransform(1.0, 1.0);
            var rotateTransform = new RotateTransform(0.0);
            var translateTransform = new TranslateTransform(0.0, 0.0);

            var card = new Border
            {
                Width = 228,
                Height = 136,
                CornerRadius = new CornerRadius(12),
                BorderThickness = new Thickness(1),
                BorderBrush = borderBrushRes,
                Background = new LinearGradientBrush(elevatedBrush, surfaceBrush, 90),
                Padding = new Thickness(14),
                Cursor = Cursors.Hand,
                Opacity = 1.0, // Always opaque so rear cards never bleed text through!
                RenderTransformOrigin = new Point(0.5, 0.75),
                RenderTransform = new TransformGroup
                {
                    Children = new TransformCollection
                    {
                        scaleTransform,
                        rotateTransform,
                        translateTransform
                    }
                }
            };

            var stack = new Grid();
            stack.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            stack.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            stack.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            var headerRow = new Grid();
            var badge = new Border
            {
                Background = bgBadgeBrush,
                BorderBrush = borderBrushRes,
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(6),
                Padding = new Thickness(8, 3, 8, 3),
                HorizontalAlignment = HorizontalAlignment.Left
            };
            badge.Child = new TextBlock
            {
                Text = string.IsNullOrEmpty(file.Extension) ? "FILE" : file.Extension,
                Foreground = accentBrush,
                FontFamily = new FontFamily("Consolas"),
                FontSize = 10,
                FontWeight = FontWeights.Bold
            };
            headerRow.Children.Add(badge);

            var activeDot = new Ellipse
            {
                Width = 7,
                Height = 7,
                Fill = accentBrush,
                HorizontalAlignment = HorizontalAlignment.Right,
                VerticalAlignment = VerticalAlignment.Center,
                Visibility = Visibility.Collapsed
            };
            headerRow.Children.Add(activeDot);
            stack.Children.Add(headerRow);

            var infoPanel = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom };
            Grid.SetRow(infoPanel, 2);
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FileName,
                Foreground = fgBrush,
                FontSize = 13.5,
                FontWeight = FontWeights.Bold,
                TextTrimming = TextTrimming.CharacterEllipsis
            });
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FormattedSize,
                Foreground = fgSecBrush,
                FontFamily = new FontFamily("Consolas"),
                FontSize = 11,
                Margin = new Thickness(0, 3, 0, 0)
            });
            stack.Children.Add(infoPanel);

            card.Child = stack;
            int captureIndex = i;
            card.MouseLeftButtonUp += (_, args) =>
            {
                if (_dragMoved) return;
                args.Handled = true;
                if (_files.Count > 1)
                {
                    RotateToIndex(captureIndex);
                }
                else
                {
                    _selectedPath = file.FilePath;
                    FileSelected?.Invoke(file);
                    UpdateOrbitTransforms();
                }
            };

            FileCardsCanvas.Children.Add(card);
            _cardVisuals.Add(new CardVisual(card, file, i, scaleTransform, rotateTransform, translateTransform, stack, activeDot));
        }

        UpdateOrbitTransforms();
    }

    private void UpdateOrbitTransforms()
    {
        int n = _cardVisuals.Count;
        if (n == 0) return;

        double openK = _openProgress;
        double spacingDeg = 360.0 / n;
        int frontIdx = FindFrontIndex();

        OrbitCounterText.Text = $"{frontIdx + 1} / {n}  •  FLICK TO SPIN";

        var accentBrush = TryFindResource("GlassAccentCyanBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(56, 189, 248));
        var idleBorderBrush = TryFindResource("GlassBorderBrush") as Brush ?? new SolidColorBrush(Color.FromRgb(38, 54, 84));

        foreach (var cv in _cardVisuals)
        {
            bool isFront = cv.Index == frontIdx;

            if (n == 1)
            {
                double scale = 0.96 + 0.05 * openK;
                cv.Scale.ScaleX = scale;
                cv.Scale.ScaleY = scale;
                cv.Rotate.Angle = 0.0;
                cv.Translate.X = 0.0;
                cv.Translate.Y = 38.0 - 52.0 * openK;
                cv.InnerContent.Opacity = 1.0;
                cv.ActiveDot.Visibility = Visibility.Visible;
                cv.Card.BorderThickness = new Thickness(1.5);
                cv.Card.BorderBrush = accentBrush;
                Panel.SetZIndex(cv.Card, 100);
                continue;
            }

            double deg = (cv.Index * spacingDeg + _orbitAngleDeg) % 360.0;
            if (deg > 180.0) deg -= 360.0;
            if (deg < -180.0) deg += 360.0;

            double rad = deg * Math.PI / 180.0;
            double depth = Math.Cos(rad);
            double sinA = Math.Sin(rad);
            double depthNorm = Math.Clamp((depth + 1.0) * 0.5, 0.0, 1.0);

            double slot = (2.0 * cv.Index / (n - 1)) - 1.0;
            double openX = sinA * 144.0;
            double closedX = slot * 8.0;
            double openY = -20.0 + (1.0 - depthNorm) * 26.0 - (isFront ? 6.0 : 0.0);
            double closedY = 38.0;

            cv.Translate.X = closedX + (openX - closedX) * openK;
            cv.Translate.Y = closedY + (openY - closedY) * openK;

            double openScale = 0.76 + 0.25 * depthNorm;
            double finalScale = 0.94 + (openScale - 0.94) * openK;
            cv.Scale.ScaleX = finalScale;
            cv.Scale.ScaleY = finalScale;
            cv.Rotate.Angle = sinA * 5.0 * openK;

            // Keep Card.Opacity = 1.0 so underlying cards stay obscured; dim inner content instead!
            cv.InnerContent.Opacity = 0.42 + 0.58 * depthNorm;
            cv.ActiveDot.Visibility = isFront ? Visibility.Visible : Visibility.Collapsed;
            cv.Card.BorderThickness = new Thickness(isFront ? 1.5 : 1.0);
            cv.Card.BorderBrush = isFront ? accentBrush : idleBorderBrush;

            // Depth-strict ZIndex eliminates selected-card bleeding when rotated around back
            Panel.SetZIndex(cv.Card, (int)Math.Round(depthNorm * 100.0));
        }
    }

    private void OnOrbitMouseDown(object sender, MouseButtonEventArgs e)
    {
        if (!_isOpen || _files.Count <= 1) return;
        _isDraggingOrbit = true;
        _dragMoved = false;
        _snapTargetDeg = null;
        _orbitVelocityDegPerSec = 0.0;
        _dragStartX = e.GetPosition(FileCardsCanvas).X;
        _lastDragX = _dragStartX;
        _lastDragSeconds = _dragClock.Elapsed.TotalSeconds;
        FileCardsCanvas.CaptureMouse();
    }

    private void OnOrbitMouseMove(object sender, MouseEventArgs e)
    {
        if (!_isDraggingOrbit) return;
        double x = e.GetPosition(FileCardsCanvas).X;
        if (Math.Abs(x - _dragStartX) > 6.0) _dragMoved = true;

        double now = _dragClock.Elapsed.TotalSeconds;
        double dtDrag = Math.Max(0.004, now - _lastDragSeconds);
        double dx = x - _lastDragX;
        _lastDragX = x;
        _lastDragSeconds = now;

        double canvasW = Math.Max(260.0, FileCardsCanvas.ActualWidth);
        double degPerPx = 360.0 / (canvasW * 1.15);
        double dDeg = dx * degPerPx;

        double instantVel = dDeg / dtDrag;
        double forceBoost = 1.0 + Math.Min(0.35, Math.Abs(instantVel) / 1400.0);
        _orbitVelocityDegPerSec = Math.Clamp(0.50 * instantVel * forceBoost + 0.50 * _orbitVelocityDegPerSec, -480.0, 480.0);
        _orbitAngleDeg = (_orbitAngleDeg + dDeg) % 360.0;
        UpdateOrbitTransforms();
    }

    private void OnOrbitMouseUp(object sender, MouseButtonEventArgs e)
    {
        if (!_isDraggingOrbit) return;
        _isDraggingOrbit = false;
        FileCardsCanvas.ReleaseMouseCapture();
        EnsureRenderLoop();
    }

    private void OnOrbitMouseLeave(object sender, MouseEventArgs e)
    {
        if (_isDraggingOrbit)
        {
            _isDraggingOrbit = false;
            FileCardsCanvas.ReleaseMouseCapture();
            EnsureRenderLoop();
        }
    }

    private void OnOrbitMouseWheel(object sender, MouseWheelEventArgs e)
    {
        if (!_isOpen || _files.Count <= 1) return;
        e.Handled = true;
        _snapTargetDeg = null;
        double impulse = e.Delta * 1.1; // Smooth controlled multi-card scroll glide
        _orbitVelocityDegPerSec = Math.Clamp(_orbitVelocityDegPerSec + impulse, -480.0, 480.0);
        EnsureRenderLoop();
    }

    private void OnStepPrevClicked(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        if (_files.Count > 1) RotateToIndex(FindFrontIndex() - 1);
    }

    private void OnStepNextClicked(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        if (_files.Count > 1) RotateToIndex(FindFrontIndex() + 1);
    }

    private void OnToggleTrayClicked(object sender, MouseButtonEventArgs e)
    {
        _isOpen = !_isOpen;
        RefreshCards();
        EnsureRenderLoop();
    }

    private void OnAddFileClicked(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        AddFileRequested?.Invoke();
    }

    private void OnDragOver(object sender, DragEventArgs e)
    {
        e.Effects = e.Data.GetDataPresent(DataFormats.FileDrop) ? DragDropEffects.Copy : DragDropEffects.None;
        e.Handled = true;
    }

    private void OnDrop(object sender, DragEventArgs e)
    {
        if (e.Data.GetDataPresent(DataFormats.FileDrop) && e.Data.GetData(DataFormats.FileDrop) is string[] dropped)
        {
            foreach (var f in dropped) AddFile(f);
            FilesDropped?.Invoke(dropped);
        }
    }
}
