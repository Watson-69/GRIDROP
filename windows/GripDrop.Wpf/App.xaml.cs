namespace GripDrop.Wpf;

using System.IO;
using System.Windows;
using System.Windows.Threading;

public partial class App : Application
{
    public static bool LoopbackMode { get; private set; }
    public static int? OverrideHostPort { get; private set; }

    protected override void OnStartup(StartupEventArgs e)
    {
        DispatcherUnhandledException += OnDispatcherUnhandledException;
        AppDomain.CurrentDomain.UnhandledException += (_, args) =>
        {
            if (args.ExceptionObject is Exception ex) LogCrash("AppDomain", ex);
        };
        TaskScheduler.UnobservedTaskException += (_, args) =>
        {
            LogCrash("TaskScheduler", args.Exception);
            args.SetObserved();
        };

        base.OnStartup(e);

        for (int i = 0; i < e.Args.Length; i++)
        {
            if (e.Args[i].Equals("--loopback", StringComparison.OrdinalIgnoreCase))
            {
                LoopbackMode = true;
            }
            else if (e.Args[i].Equals("--port", StringComparison.OrdinalIgnoreCase) && i + 1 < e.Args.Length)
            {
                if (int.TryParse(e.Args[i + 1], out int p)) OverrideHostPort = p;
            }
        }
    }

    private static void OnDispatcherUnhandledException(object sender, DispatcherUnhandledExceptionEventArgs e)
    {
        LogCrash("UI", e.Exception);
        e.Handled = true;
        try
        {
            MessageBox.Show(
                $"GripDrop recovered from an unexpected error:\n{e.Exception.Message}\n\nDetails written to %LocalAppData%\\GripDrop\\crash.log",
                "GripDrop",
                MessageBoxButton.OK,
                MessageBoxImage.Warning
            );
        }
        catch { }
    }

    private static void LogCrash(string source, Exception ex)
    {
        try
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "GripDrop");
            Directory.CreateDirectory(dir);
            string line = $"[{DateTimeOffset.Now:O}] [{source}] {ex}\n---\n";
            File.AppendAllText(Path.Combine(dir, "crash.log"), line);
        }
        catch { }
    }
}
