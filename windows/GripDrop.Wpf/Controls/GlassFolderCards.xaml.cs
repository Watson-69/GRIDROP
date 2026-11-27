namespace GripDrop.Wpf.Controls;

using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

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
    private readonly DispatcherTimer _orbitTimer;

    private bool _isOpen = true;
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
        _orbitTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(16) };
        _orbitTimer.Tick += OnOrbitTick;
        Loaded += (_, _) => _orbitTimer.Start();
        Unloaded += (_, _) => _orbitTimer.Stop();
        RefreshCards();
    }

    private void OnOrbitTick(object? sender, EventArgs e)
    {
        if (!_isOpen || _files.Count <= 1 || _isDraggingOrbit) return;

        _orbitAngleDeg = (_orbitAngleDeg + 0.14 + _orbitVelocityDeg) % 360.0;
        _orbitVelocityDeg *= 0.92;
        if (Math.Abs(_orbitVelocityDeg) < 0.01) _orbitVelocityDeg = 0.0;
        UpdateOrbitTransforms();
    }

    public void SetPreset(string presetName)
    {
        var stops = presetName switch
        {
            "Aurora" => new[] { "#064E3B", "#0F766E", "#38BDF8", "#A855F7" },
            "Ember" => new[] { "#450A0A", "#7F1D1D", "#DC2626", "#F59E0B" },
            "Verdant" => new[] { "#052E16", "#14532D", "#16A34A", "#86EFAC" },
            _ => new[] { "#082F49", "#0369A1", "#38BDF8", "#BAE6FD" } // Glacier
        };

        var brush = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
        brush.GradientStops.Add(new GradientStop((Color)ColorConverter.ConvertFromString(stops[0]), 0.0));
        brush.GradientStops.Add(new GradientStop((Color)ColorConverter.ConvertFromString(stops[1]), 0.4));
        brush.GradientStops.Add(new GradientStop((Color)ColorConverter.ConvertFromString(stops[2]), 0.8));
        brush.GradientStops.Add(new GradientStop((Color)ColorConverter.ConvertFromString(stops[3]), 1.0));
        BackArtPanel.Background = brush;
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
            FileSelected?.Invoke(item);
        }
        else
        {
            _selectedPath = existing.FilePath;
            RefreshCards();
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
                CornerRadius = new CornerRadius(14),
                BorderThickness = new Thickness(isSelected ? 2 : 1),
                BorderBrush = isSelected
                    ? new SolidColorBrush((Color)ColorConverter.ConvertFromString("#38BDF8"))
                    : new SolidColorBrush((Color)ColorConverter.ConvertFromString("#33FFFFFF")),
                Background = new LinearGradientBrush(
                    (Color)ColorConverter.ConvertFromString("#1E293B"),
                    (Color)ColorConverter.ConvertFromString("#0F172A"),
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
                Background = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#3338BDF8")),
                CornerRadius = new CornerRadius(6),
                Padding = new Thickness(8, 3, 8, 3),
                HorizontalAlignment = HorizontalAlignment.Left
            };
            badge.Child = new TextBlock
            {
                Text = string.IsNullOrEmpty(file.Extension) ? "FILE" : file.Extension,
                Foreground = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#38BDF8")),
                FontSize = 10,
                FontWeight = FontWeights.Bold
            };
            stack.Children.Add(badge);

            var infoPanel = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom };
            Grid.SetRow(infoPanel, 2);
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FileName,
                Foreground = Brushes.White,
                FontSize = 14,
                FontWeight = FontWeights.SemiBold,
                TextTrimming = TextTrimming.CharacterEllipsis
            });
            infoPanel.Children.Add(new TextBlock
            {
                Text = file.FormattedSize,
                Foreground = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#94A3B8")),
                FontSize = 12,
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

        double spacingDeg = 360.0 / Math.Max(n, 4);

        foreach (var cv in _cardVisuals)
        {
            bool isSelected = cv.Item.FilePath == _selectedPath;

            if (n == 1)
            {
                cv.Scale.ScaleX = _isOpen ? 1.0 : 0.96;
                cv.Scale.ScaleY = _isOpen ? 1.0 : 0.96;
                cv.Rotate.Angle = 0.0;
                cv.Translate.X = 0.0;
                cv.Translate.Y = _isOpen ? -16.0 : 42.0;
                cv.Card.Opacity = 1.0;
                Panel.SetZIndex(cv.Card, 100);
                continue;
            }

            if (!_isOpen)
            {
                double slot = (2.0 * cv.Index / (n - 1)) - 1.0;
                cv.Scale.ScaleX = 0.94;
                cv.Scale.ScaleY = 0.94;
                cv.Rotate.Angle = 0.0;
                cv.Translate.X = slot * 8.0;
                cv.Translate.Y = 42.0;
                cv.Card.Opacity = 0.90;
                Panel.SetZIndex(cv.Card, cv.Index);
                continue;
            }

            double deg = (cv.Index * spacingDeg + _orbitAngleDeg) % 360.0;
            if (deg > 180.0) deg -= 360.0;
            if (deg < -180.0) deg += 360.0;

            double rad = deg * Math.PI / 180.0;
            double depth = Math.Cos(rad);      // +1 = front center, -1 = far back
            double sinA = Math.Sin(rad);       // -1 = left, +1 = right
            double depthNorm = (depth + 1.0) * 0.5;

            cv.Translate.X = sinA * 136.0;
            cv.Translate.Y = -20.0 + (1.0 - depthNorm) * 28.0;
            double scale = 0.74 + 0.26 * depthNorm;
            cv.Scale.ScaleX = scale;
            cv.Scale.ScaleY = scale;
            cv.Rotate.Angle = sinA * 5.5;
            cv.Card.Opacity = 0.35 + 0.65 * depthNorm;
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
    }

    private void OnOrbitMouseLeave(object sender, MouseEventArgs e)
    {
        if (_isDraggingOrbit)
        {
            _isDraggingOrbit = false;
            FileCardsCanvas.ReleaseMouseCapture();
        }
    }

    private void OnToggleTrayClicked(object sender, MouseButtonEventArgs e)
    {
        _isOpen = !_isOpen;
        RefreshCards();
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
