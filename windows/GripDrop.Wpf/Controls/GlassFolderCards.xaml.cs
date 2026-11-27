namespace GripDrop.Wpf.Controls;

using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;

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
        TranslateTransform Translate);

    private readonly List<DeskFileItem> _files = new();
    private readonly List<CardVisual> _cardVisuals = new();
    private readonly Stopwatch _frameClock = new();

    private bool _renderHooked;
    private double _lastFrameSeconds;
    private bool _isOpen = true;
    private double _openProgress = 1.0;
    private string? _selectedPath;
    private double _orbitAngleDeg;
    private double _orbitVelocityDeg;
    private bool _isDraggingOrbit;
    private bool _dragMoved;
    private double _dragStartX;
    private double _lastDragX;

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

    private void EnsureRenderLoop()
    {
        if (_renderHooked || !IsLoaded) return;
        bool needsAnim = Math.Abs((_isOpen ? 1.0 : 0.0) - _openProgress) > 0.002 ||
                         (_isOpen && _files.Count > 1) ||
                         Math.Abs(_orbitVelocityDeg) > 0.01;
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
        double frameScale = dt * 60.0;

        bool active = false;

        // Smoothly ease pocket open/close
        double targetOpen = _isOpen ? 1.0 : 0.0;
        if (Math.Abs(targetOpen - _openProgress) > 0.002)
        {
            _openProgress += (targetOpen - _openProgress) * Math.Min(1.0, 0.18 * frameScale);
            active = true;
        }
        else
        {
            _openProgress = targetOpen;
        }

        // Smooth VSync Halo Ring orbit & momentum decay
        if (_isOpen && (_files.Count > 1 || Math.Abs(_orbitVelocityDeg) > 0.01) && !_isDraggingOrbit)
        {
            if (_files.Count > 1)
            {
                _orbitAngleDeg = (_orbitAngleDeg + (0.14 + _orbitVelocityDeg) * frameScale) % 360.0;
                active = true;
            }
            _orbitVelocityDeg *= Math.Pow(0.92, frameScale);
            if (Math.Abs(_orbitVelocityDeg) < 0.01) _orbitVelocityDeg = 0.0;
        }

        UpdateOrbitTransforms();
        if (!active) StopRenderLoop();
    }

    public void SetPreset(string presetName)
    {
        var stops = presetName switch
        {
            "Aurora" => new[] { "#0D2818", "#0F766E", "#0032FF", "#E8E4DC" },
            "Ember" => new[] { "#2A0A0A", "#7F1D1D", "#DC2626", "#F59E0B" },
            "Verdant" => new[] { "#111112", "#14532D", "#10B981", "#E8E4DC" },
            _ => new[] { "#090D16", "#0032FF", "#3B82F6", "#E8E4DC" } // Glacier
        };

        var targetColors = stops.Select(hex => (Color)ColorConverter.ConvertFromString(hex)).ToArray();

        if (BackArtPanel.Background is not LinearGradientBrush existingBrush || existingBrush.IsFrozen || existingBrush.GradientStops.Count != 4)
        {
            var fresh = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
            fresh.GradientStops.Add(new GradientStop(targetColors[0], 0.0));
            fresh.GradientStops.Add(new GradientStop(targetColors[1], 0.4));
            fresh.GradientStops.Add(new GradientStop(targetColors[2], 0.8));
            fresh.GradientStops.Add(new GradientStop(targetColors[3], 1.0));
            BackArtPanel.Background = fresh;
            return;
        }

        var ease = new CubicEase { EasingMode = EasingMode.EaseInOut };
        var duration = TimeSpan.FromMilliseconds(520);
        for (int i = 0; i < 4; i++)
        {
            var anim = new ColorAnimation(targetColors[i], duration) { EasingFunction = ease };
            existingBrush.GradientStops[i].BeginAnimation(GradientStop.ColorProperty, anim);
        }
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
            RefreshCards();
            EnsureRenderLoop();
            FileSelected?.Invoke(item);
        }
        else
        {
            _selectedPath = existing.FilePath;
            RefreshCards();
            EnsureRenderLoop();
            FileSelected?.Invoke(existing);
        }
    }

    private void RefreshCards()
    {
        FileCardsCanvas.Children.Clear();
        _cardVisuals.Clear();
        EmptyHintText.Visibility = _files.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

        string stateLabel = _isOpen ? "Halo Orbit" : "Tucked";
        string dragHint = _files.Count > 1 && _isOpen ? " • Drag to spin" : " • Drop files onto window";
        TrayCountText.Text = $"{_files.Count} {(_files.Count == 1 ? "file" : "files")} • {stateLabel}{dragHint}";

        int n = _files.Count;
        for (int i = 0; i < n; i++)
        {
            var file = _files[i];
            bool isSelected = file.FilePath == _selectedPath;

            var scaleTransform = new ScaleTransform(1.0, 1.0);
            var rotateTransform = new RotateTransform(0.0);
            var translateTransform = new TranslateTransform(0.0, 0.0);

            var card = new Border
            {
                Width = 248,
                Height = 144,
                CornerRadius = new CornerRadius(12),
                BorderThickness = new Thickness(isSelected ? 2 : 1),
                BorderBrush = isSelected
                    ? new SolidColorBrush((Color)ColorConverter.ConvertFromString("#0032FF"))
                    : new SolidColorBrush((Color)ColorConverter.ConvertFromString("#2C2C30")),
                Background = new LinearGradientBrush(
                    (Color)ColorConverter.ConvertFromString("#1D1D21"),
                    (Color)ColorConverter.ConvertFromString("#111112"),
                    90),
                Padding = new Thickness(14),
                Cursor = Cursors.Hand,
                RenderTransformOrigin = new Point(0.5, 0.8),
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

            var badge = new Border
            {
                Background = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#260032FF")),
                BorderBrush = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#660032FF")),
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(6),
                Padding = new Thickness(8, 3, 8, 3),
                HorizontalAlignment = HorizontalAlignment.Left
            };
            badge.Child = new TextBlock
            {
                Text = string.IsNullOrEmpty(file.Extension) ? "FILE" : file.Extension,
                Foreground = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#E8E4DC")),
                FontFamily = new FontFamily("Consolas"),
                FontSize = 10,
                FontWeight = FontWeights.Bold
            };
            stack.Children.Add(badge);

            var infoPanel = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom };
            Grid.SetRow(infoPanel, 2);
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FileName,
                Foreground = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#E8E4DC")),
                FontSize = 14,
                FontWeight = FontWeights.Bold,
                TextTrimming = TextTrimming.CharacterEllipsis
            });
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FormattedSize,
                Foreground = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#A6A29A")),
                FontFamily = new FontFamily("Consolas"),
                FontSize = 11,
                Margin = new Thickness(0, 2, 0, 0)
            });
            stack.Children.Add(infoPanel);

            card.Child = stack;
            card.MouseLeftButtonUp += (_, args) =>
            {
                if (_dragMoved) return;
                args.Handled = true;
                _selectedPath = file.FilePath;
                RefreshCards();
                FileSelected?.Invoke(file);
            };

            FileCardsCanvas.Children.Add(card);
            _cardVisuals.Add(new CardVisual(card, file, i, scaleTransform, rotateTransform, translateTransform));
        }

        UpdateOrbitTransforms();
    }

    private void UpdateOrbitTransforms()
    {
        int n = _cardVisuals.Count;
        if (n == 0) return;

        double openK = _openProgress;
        double spacingDeg = 360.0 / Math.Max(n, 4);

        foreach (var cv in _cardVisuals)
        {
            bool isSelected = cv.Item.FilePath == _selectedPath;

            if (n == 1)
            {
                double scale = 0.96 + 0.04 * openK;
                cv.Scale.ScaleX = scale;
                cv.Scale.ScaleY = scale;
                cv.Rotate.Angle = 0.0;
                cv.Translate.X = 0.0;
                cv.Translate.Y = 42.0 - 58.0 * openK;
                cv.Card.Opacity = 1.0;
                Panel.SetZIndex(cv.Card, 100);
                continue;
            }

            double deg = (cv.Index * spacingDeg + _orbitAngleDeg) % 360.0;
            if (deg > 180.0) deg -= 360.0;
            if (deg < -180.0) deg += 360.0;

            double rad = deg * Math.PI / 180.0;
            double depth = Math.Cos(rad);
            double sinA = Math.Sin(rad);
            double depthNorm = (depth + 1.0) * 0.5;

            double slot = (2.0 * cv.Index / (n - 1)) - 1.0;
            double openX = sinA * 136.0;
            double closedX = slot * 8.0;
            double openY = -20.0 + (1.0 - depthNorm) * 28.0;
            double closedY = 42.0;

            cv.Translate.X = closedX + (openX - closedX) * openK;
            cv.Translate.Y = closedY + (openY - closedY) * openK;

            double openScale = 0.74 + 0.26 * depthNorm;
            double finalScale = 0.94 + (openScale - 0.94) * openK;
            cv.Scale.ScaleX = finalScale;
            cv.Scale.ScaleY = finalScale;
            cv.Rotate.Angle = sinA * 5.5 * openK;
            cv.Card.Opacity = 0.90 + ((0.35 + 0.65 * depthNorm) - 0.90) * openK;
            Panel.SetZIndex(cv.Card, (int)Math.Round(depthNorm * 100.0) + (isSelected ? 4 : 0));
        }
    }

    private void OnOrbitMouseDown(object sender, MouseButtonEventArgs e)
    {
        if (!_isOpen || _files.Count <= 1) return;
        _isDraggingOrbit = true;
        _dragMoved = false;
        _dragStartX = e.GetPosition(FileCardsCanvas).X;
        _lastDragX = _dragStartX;
        FileCardsCanvas.CaptureMouse();
    }

    private void OnOrbitMouseMove(object sender, MouseEventArgs e)
    {
        if (!_isDraggingOrbit) return;
        double x = e.GetPosition(FileCardsCanvas).X;
        if (Math.Abs(x - _dragStartX) > 6.0) _dragMoved = true;

        double dx = x - _lastDragX;
        _lastDragX = x;
        _orbitVelocityDeg = dx * 0.45;
        _orbitAngleDeg = (_orbitAngleDeg + _orbitVelocityDeg) % 360.0;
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
