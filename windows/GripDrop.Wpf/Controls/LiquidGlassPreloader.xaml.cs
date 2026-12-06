namespace GripDrop.Wpf.Controls;

using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Threading;

public partial class LiquidGlassPreloader : UserControl
{
    public event Action? Completed;
    private bool _completed;
    private DispatcherTimer? _odometerTimer;
    private DispatcherTimer? _failsafeTimer;
    private Storyboard? _activeStoryboard;
    private readonly Stopwatch _clock = new();

    public LiquidGlassPreloader()
    {
        InitializeComponent();
        Loaded += (_, _) => BeginIntro();
    }

    public void Replay()
    {
        if (TryFindResource("GlassAccentCyanBrush") is SolidColorBrush accentBrush)
        {
            var c = accentBrush.Color;
            GlowCenterStop.Color = Color.FromArgb(0x36, c.R, c.G, c.B);
        }
        _activeStoryboard?.Stop(this);
        _odometerTimer?.Stop();
        _failsafeTimer?.Stop();
        _completed = false;
        IsHitTestVisible = true;
        Opacity = 1.0;
        Visibility = Visibility.Visible;
        BeginIntro();
    }

    private void BeginIntro()
    {
        if (_completed) return;

        // Reset initial animated state
        SquircleTranslate.Y = -120;
        SquircleScale.ScaleX = 0.25;
        SquircleScale.ScaleY = 0.25;
        RippleScale.ScaleX = 0.3;
        RippleScale.ScaleY = 0.3;
        RippleRing.Opacity = 0;
        SpecularSheen.Opacity = 0;
        SheenTransform.X = -180;
        SkyGlow.Opacity = 0;
        WordmarkPanel.Opacity = 0;
        WordmarkTranslate.Y = 18;
        UpdateOdometer(0);

        _clock.Restart();
        _odometerTimer?.Stop();
        _odometerTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(24) };
        _odometerTimer.Tick += (_, _) =>
        {
            double t = Math.Clamp(_clock.Elapsed.TotalMilliseconds / 2000.0, 0.0, 1.0);
            double eased = 1.0 - Math.Pow(1.0 - t, 3.0);
            int pct = (int)Math.Round(eased * 100.0);
            UpdateOdometer(pct);
            if (t >= 1.0) _odometerTimer?.Stop();
        };
        _odometerTimer.Start();

        var sb = new Storyboard();

        // 0. Atmospheric sky bloom + editorial wordmark rise
        var skyIn = new DoubleAnimation(0.0, 1.0, TimeSpan.FromMilliseconds(1100))
        {
            BeginTime = TimeSpan.FromMilliseconds(180),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(skyIn, SkyGlow);
        Storyboard.SetTargetProperty(skyIn, new PropertyPath(OpacityProperty));
        sb.Children.Add(skyIn);

        var wordmarkOp = new DoubleAnimation(0.0, 1.0, TimeSpan.FromMilliseconds(700))
        {
            BeginTime = TimeSpan.FromMilliseconds(100),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(wordmarkOp, WordmarkPanel);
        Storyboard.SetTargetProperty(wordmarkOp, new PropertyPath(OpacityProperty));
        sb.Children.Add(wordmarkOp);

        var wordmarkY = new DoubleAnimation(18, 0, TimeSpan.FromMilliseconds(700))
        {
            BeginTime = TimeSpan.FromMilliseconds(100),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(wordmarkY, WordmarkPanel);
        Storyboard.SetTargetProperty(wordmarkY, new PropertyPath("RenderTransform.Y"));
        sb.Children.Add(wordmarkY);

        // 1. Droplet drop Y: -120 -> 0 with bounce/deceleration
        var dropY = new DoubleAnimation(-120, 0, TimeSpan.FromMilliseconds(700))
        {
            EasingFunction = new BackEase { EasingMode = EasingMode.EaseOut, Amplitude = 0.35 }
        };
        Storyboard.SetTarget(dropY, SquircleGlass);
        Storyboard.SetTargetProperty(dropY, new PropertyPath("RenderTransform.Children[1].Y"));
        sb.Children.Add(dropY);

        // 2. Squircle scale 0.25 -> 1.0
        var scaleX = new DoubleAnimation(0.25, 1.0, TimeSpan.FromMilliseconds(800))
        {
            BeginTime = TimeSpan.FromMilliseconds(180),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        var scaleY = new DoubleAnimation(0.25, 1.0, TimeSpan.FromMilliseconds(800))
        {
            BeginTime = TimeSpan.FromMilliseconds(180),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(scaleX, SquircleGlass);
        Storyboard.SetTargetProperty(scaleX, new PropertyPath("RenderTransform.Children[0].ScaleX"));
        Storyboard.SetTarget(scaleY, SquircleGlass);
        Storyboard.SetTargetProperty(scaleY, new PropertyPath("RenderTransform.Children[0].ScaleY"));
        sb.Children.Add(scaleX);
        sb.Children.Add(scaleY);

        // 3. Liquid ripple expansion
        var rippleOp = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(550) };
        rippleOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.85, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(220))));
        rippleOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(1050))));
        Storyboard.SetTarget(rippleOp, RippleRing);
        Storyboard.SetTargetProperty(rippleOp, new PropertyPath(OpacityProperty));
        sb.Children.Add(rippleOp);

        var rippleScX = new DoubleAnimation(0.3, 1.55, TimeSpan.FromMilliseconds(1050)) { BeginTime = TimeSpan.FromMilliseconds(550) };
        var rippleScY = new DoubleAnimation(0.3, 1.55, TimeSpan.FromMilliseconds(1050)) { BeginTime = TimeSpan.FromMilliseconds(550) };
        Storyboard.SetTarget(rippleScX, RippleRing);
        Storyboard.SetTargetProperty(rippleScX, new PropertyPath("RenderTransform.ScaleX"));
        Storyboard.SetTarget(rippleScY, RippleRing);
        Storyboard.SetTargetProperty(rippleScY, new PropertyPath("RenderTransform.ScaleY"));
        sb.Children.Add(rippleScX);
        sb.Children.Add(rippleScY);

        // 4. Specular sheen sweep
        var sheenOp = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(1200) };
        sheenOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.95, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(150))));
        sheenOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(800))));
        Storyboard.SetTarget(sheenOp, SpecularSheen);
        Storyboard.SetTargetProperty(sheenOp, new PropertyPath(OpacityProperty));
        sb.Children.Add(sheenOp);

        var sheenX = new DoubleAnimation(-180, 180, TimeSpan.FromMilliseconds(800)) { BeginTime = TimeSpan.FromMilliseconds(1200) };
        Storyboard.SetTarget(sheenX, SpecularSheen);
        Storyboard.SetTargetProperty(sheenX, new PropertyPath("RenderTransform.Children[1].X"));
        sb.Children.Add(sheenX);

        // 5. Smooth eased dissolve out + gentle scale lift
        var fadeOut = new DoubleAnimation(1.0, 0.0, TimeSpan.FromMilliseconds(420))
        {
            BeginTime = TimeSpan.FromMilliseconds(2020),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(fadeOut, this);
        Storyboard.SetTargetProperty(fadeOut, new PropertyPath(OpacityProperty));
        sb.Children.Add(fadeOut);

        var outScaleX = new DoubleAnimation(1.0, 1.04, TimeSpan.FromMilliseconds(420))
        {
            BeginTime = TimeSpan.FromMilliseconds(2020),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        var outScaleY = new DoubleAnimation(1.0, 1.04, TimeSpan.FromMilliseconds(420))
        {
            BeginTime = TimeSpan.FromMilliseconds(2020),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(outScaleX, SquircleGlass);
        Storyboard.SetTargetProperty(outScaleX, new PropertyPath("RenderTransform.Children[0].ScaleX"));
        Storyboard.SetTarget(outScaleY, SquircleGlass);
        Storyboard.SetTargetProperty(outScaleY, new PropertyPath("RenderTransform.Children[0].ScaleY"));
        sb.Children.Add(outScaleX);
        sb.Children.Add(outScaleY);

        _failsafeTimer?.Stop();
        _failsafeTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(2650) };
        _failsafeTimer.Tick += (_, _) => Finish();
        _failsafeTimer.Start();

        sb.Completed += (_, _) => Finish();
        _activeStoryboard = sb;
        sb.Begin(this, true);
    }

    private void UpdateOdometer(int pct)
    {
        int clamped = Math.Clamp(pct, 0, 100);
        OdometerHundreds.Text = ((clamped / 100) % 10).ToString();
        OdometerTens.Text = ((clamped / 10) % 10).ToString();
        OdometerOnes.Text = (clamped % 10).ToString();
    }

    private void OnSkipClicked(object sender, MouseButtonEventArgs e)
    {
        IsHitTestVisible = false;
        Finish();
    }

    private void Finish()
    {
        if (_completed) return;
        _completed = true;
        IsHitTestVisible = false;
        _odometerTimer?.Stop();
        _failsafeTimer?.Stop();
        Visibility = Visibility.Collapsed;
        Completed?.Invoke();
    }
}
