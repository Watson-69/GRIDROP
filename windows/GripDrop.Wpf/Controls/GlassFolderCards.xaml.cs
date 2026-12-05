namespace GripDrop.Wpf.Controls;

using System.Collections.ObjectModel;
using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;

public sealed record DeskFileItem(string FilePath, string FileName, long SizeBytes, string Extension)
{
    public string DisplayExt => string.IsNullOrWhiteSpace(Extension) ? "FILE" : Extension;

    public string FormattedSize => SizeBytes switch
    {
        < 1024 => $"{SizeBytes} B",
        < 1024 * 1024 => $"{SizeBytes / 1024.0:F1} KB",
        < 1024L * 1024 * 1024 => $"{SizeBytes / (1024.0 * 1024.0):F1} MB",
        _ => $"{SizeBytes / (1024.0 * 1024.0 * 1024.0):F2} GB"
    };
}

/// <summary>
/// Spacious desktop file staging queue & static preview control.
/// Replaces the old orbital spin UI with clear drag-and-drop, static preview,
/// Open / Show in Explorer / Remove buttons, and Previous/Next pagination.
/// </summary>
public partial class GlassFolderCards : UserControl
{
    private readonly ObservableCollection<DeskFileItem> _files = new();
    private DeskFileItem? _selectedItem;
    private bool _syncingSelection;

    public event Action<DeskFileItem>? FileSelected;
    public event Action<DeskFileItem>? FileRemoved;
    public event Action? AddFileRequested;
    public event Action<string[]>? FilesDropped;

    public IReadOnlyList<DeskFileItem> Files => _files;

    public GlassFolderCards()
    {
        InitializeComponent();
        QueueListBox.ItemsSource = _files;
        RefreshUi();
    }

    public void SetOpen(bool open)
    {
        // Queue stays visibly accessible; kept for API compatibility with gesture tray state
    }

    public void SetPreset(string presetName)
    {
        // DynamicResource brushes automatically follow theme preset changes
    }

    public void SelectFirstIfNone(DeskFileItem? currentSelected)
    {
        if (currentSelected != null || _files.Count == 0) return;
        SelectItem(_files[0]);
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
            SelectItem(item);
        }
        else
        {
            SelectItem(existing);
        }
    }

    public void RemoveSelected()
    {
        if (_selectedItem != null)
            RemoveFile(_selectedItem);
    }

    public void RemoveFile(DeskFileItem item)
    {
        int idx = _files.IndexOf(item);
        if (idx < 0) return;

        _files.RemoveAt(idx);
        FileRemoved?.Invoke(item);

        if (_files.Count == 0)
        {
            _selectedItem = null;
            RefreshUi();
        }
        else
        {
            int nextIdx = Math.Min(idx, _files.Count - 1);
            SelectItem(_files[nextIdx]);
        }
    }

    private void SelectItem(DeskFileItem item)
    {
        _selectedItem = item;
        _syncingSelection = true;
        QueueListBox.SelectedItem = item;
        _syncingSelection = false;
        RefreshUi();
        FileSelected?.Invoke(item);
    }

    private void RefreshUi()
    {
        bool empty = _files.Count == 0;
        EmptyDropZone.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
        ActivePreviewCard.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
        QueueListSection.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;

        if (empty)
        {
            TrayCountText.Text = "No files selected yet • Drag & drop files anywhere here";
            return;
        }

        TrayCountText.Text = $"{_files.Count} {(_files.Count == 1 ? "file" : "files")} queued • Drop more files anytime";
        var active = _selectedItem ?? _files[0];
        int activeIndex = Math.Max(0, _files.IndexOf(active));

        PreviewExtBadge.Text = active.DisplayExt;
        PreviewFileName.Text = active.FileName;
        string folder = Path.GetDirectoryName(active.FilePath) ?? "";
        PreviewFileDetails.Text = string.IsNullOrEmpty(folder)
            ? active.FormattedSize
            : $"{active.FormattedSize} • {folder}";

        QueueCounterText.Text = $"{activeIndex + 1} of {_files.Count}";
        PaginationPanel.Visibility = _files.Count > 1 ? Visibility.Visible : Visibility.Collapsed;
    }

    private void OnQueueListSelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (_syncingSelection) return;
        if (QueueListBox.SelectedItem is DeskFileItem item)
            SelectItem(item);
    }

    private void OnStepPrevClicked(object sender, RoutedEventArgs e)
    {
        if (_files.Count <= 1 || _selectedItem == null) return;
        int idx = _files.IndexOf(_selectedItem);
        int prev = (idx - 1 + _files.Count) % _files.Count;
        SelectItem(_files[prev]);
    }

    private void OnStepNextClicked(object sender, RoutedEventArgs e)
    {
        if (_files.Count <= 1 || _selectedItem == null) return;
        int idx = _files.IndexOf(_selectedItem);
        int next = (idx + 1) % _files.Count;
        SelectItem(_files[next]);
    }

    private void OnOpenActiveClicked(object sender, RoutedEventArgs e)
    {
        if (_selectedItem == null || !File.Exists(_selectedItem.FilePath)) return;
        try
        {
            Process.Start(new ProcessStartInfo(_selectedItem.FilePath) { UseShellExecute = true });
        }
        catch (Exception ex)
        {
            MessageBox.Show($"Could not open file: {ex.Message}", "GripDrop");
        }
    }

    private void OnRevealActiveClicked(object sender, RoutedEventArgs e)
    {
        if (_selectedItem == null || !File.Exists(_selectedItem.FilePath)) return;
        try
        {
            Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{_selectedItem.FilePath}\"") { UseShellExecute = true });
        }
        catch { }
    }

    private void OnRemoveActiveClicked(object sender, RoutedEventArgs e)
    {
        if (_selectedItem != null)
            RemoveFile(_selectedItem);
    }

    private void OnRemoveRowClicked(object sender, RoutedEventArgs e)
    {
        e.Handled = true;
        if (sender is Button b && b.Tag is DeskFileItem item)
            RemoveFile(item);
    }

    private void OnEmptyZoneClicked(object sender, MouseButtonEventArgs e)
        => AddFileRequested?.Invoke();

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
