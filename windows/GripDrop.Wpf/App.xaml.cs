namespace GripDrop.Wpf;

using System.Windows;

public partial class App : Application
{
    public static bool LoopbackMode { get; private set; }
    public static int? OverrideHostPort { get; private set; }

    protected override void OnStartup(StartupEventArgs e)
    {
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
}
