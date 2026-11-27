namespace GripDrop.Wpf.Controls;

using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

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
    private readonly List<DeskFileItem> _files = new();
    private bool _isOpen = true;
    private string? _selectedPath;

    public event Action<DeskFileItem>? FileSelected;
    public event Action? AddFileRequested;
    public event Action<string[]>? FilesDropped;

    public IReadOnlyList<DeskFileItem> Files => _files;

    public GlassFolderCards()
    {
        InitializeComponent();
        RefreshCards();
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
        EmptyHintText.Visibility = _files.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

        string stateLabel = _isOpen ? "Open" : "Closed";
        TrayCountText.Text = $"{_files.Count} {(_files.Count == 1 ? "file" : "files")} • {stateLabel} • Drop files onto window";

        int n = _files.Count;
        for (int i = 0; i < n; i++)
        {
            var file = _files[i];
            double slot = n > 1 ? (2.0 * i / (n - 1)) - 1.0 : 0.0;
            double dx = _isOpen ? slot * 36.0 : slot * 8.0;
            double dy = _isOpen ? -16.0 + Math.Abs(slot) * 10.0 : 42.0;
            double angle = _isOpen ? slot * 5.0 : 0.0;
            bool isSelected = file.FilePath == _selectedPath;

            var card = new Border
            {
                Width = 260,
                Height = 148,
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
                RenderTransformOrigin = new Point(0.5, 1.0),
                RenderTransform = new TransformGroup
                {
                    Children = new TransformCollection
                    {
                        new RotateTransform(angle),
                        new TranslateTransform(dx, dy)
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
            card.MouseLeftButtonDown += (_, args) =>
            {
                args.Handled = true;
                _selectedPath = file.FilePath;
                RefreshCards();
                FileSelected?.Invoke(file);
            };

            FileCardsCanvas.Children.Add(card);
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
