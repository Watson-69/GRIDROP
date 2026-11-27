namespace GripDrop.Wpf.Controls;

using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media.Animation;

public partial class LiquidGlassPreloader : UserControl
{
    public event Action? Completed;
    private bool _completed;

    public LiquidGlassPreloader()
    {
        InitializeComponent();
        Loaded += OnLoaded;
    }

    private void OnLoaded(object sender, RoutedEventArgs e)
    {
        var sb = new Storyboard();

        // 1. Droplet drop Y: -120 -> 0 with bounce/deceleration
        var dropY = new DoubleAnimation(-120, 0, TimeSpan.FromMilliseconds(550))
        {
            EasingFunction = new BackEase { EasingMode = EasingMode.EaseOut, Amplitude = 0.35 }
        };
        Storyboard.SetTargetName(dropY, "SquircleTranslate");
        Storyboard.SetTargetProperty(dropY, new PropertyPath(System.Windows.Media.TranslateTransform.YProperty));
        sb.Children.Add(dropY);

        // 2. Squircle scale 0.25 -> 1.0
        var scaleX = new DoubleAnimation(0.25, 1.0, TimeSpan.FromMilliseconds(650))
        {
            BeginTime = TimeSpan.FromMilliseconds(150),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        var scaleY = new DoubleAnimation(0.25, 1.0, TimeSpan.FromMilliseconds(650))
        {
            BeginTime = TimeSpan.FromMilliseconds(150),
            EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
        };
        Storyboard.SetTarget(scaleX, SquircleGlass);
        Storyboard.SetTargetProperty(scaleX, new PropertyPath("RenderTransform.Children[0].ScaleX"));
        Storyboard.SetTarget(scaleY, SquircleGlass);
        Storyboard.SetTargetProperty(scaleY, new PropertyPath("RenderTransform.Children[0].ScaleY"));
        sb.Children.Add(scaleX);
        sb.Children.Add(scaleY);

        // 3. Liquid ripple expansion
        var rippleOp = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(450) };
        rippleOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.8, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(150))));
        rippleOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(750))));
        Storyboard.SetTarget(rippleOp, RippleRing);
        Storyboard.SetTargetProperty(rippleOp, new PropertyPath(OpacityProperty));
        sb.Children.Add(rippleOp);

        var rippleScX = new DoubleAnimation(0.3, 1.5, TimeSpan.FromMilliseconds(750)) { BeginTime = TimeSpan.FromMilliseconds(450) };
        var rippleScY = new DoubleAnimation(0.3, 1.5, TimeSpan.FromMilliseconds(750)) { BeginTime = TimeSpan.FromMilliseconds(450) };
        Storyboard.SetTarget(rippleScX, RippleRing);
        Storyboard.SetTargetProperty(rippleScX, new PropertyPath("RenderTransform.ScaleX"));
        Storyboard.SetTarget(rippleScY, RippleRing);
        Storyboard.SetTargetProperty(rippleScY, new PropertyPath("RenderTransform.ScaleY"));
        sb.Children.Add(rippleScX);
        sb.Children.Add(rippleScY);

        // 4. Specular sheen sweep
        var sheenOp = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(850) };
        sheenOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.9, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(100))));
        sheenOp.KeyFrames.Add(new LinearDoubleKeyFrame(0.0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(550))));
        Storyboard.SetTarget(sheenOp, SpecularSheen);
        Storyboard.SetTargetProperty(sheenOp, new PropertyPath(OpacityProperty));
        sb.Children.Add(sheenOp);

        var sheenX = new DoubleAnimation(-180, 180, TimeSpan.FromMilliseconds(550)) { BeginTime = TimeSpan.FromMilliseconds(850) };
        Storyboard.SetTarget(sheenX, SpecularSheen);
        Storyboard.SetTargetProperty(sheenX, new PropertyPath("RenderTransform.Children[1].X"));
        sb.Children.Add(sheenX);

        // 5. Dissolve out
        var fadeOut = new DoubleAnimation(1.0, 0.0, TimeSpan.FromMilliseconds(350))
        {
            BeginTime = TimeSpan.FromMilliseconds(1550)
        };
        Storyboard.SetTarget(fadeOut, this);
        Storyboard.SetTargetProperty(fadeOut, new PropertyPath(OpacityProperty));
        sb.Children.Add(fadeOut);

        sb.Completed += (_, _) => Finish();
        sb.Begin(this);
    }

    private void OnSkipClicked(object sender, MouseButtonEventArgs e) => Finish();

    private void Finish()
    {
        if (_completed) return;
        _completed = true;
        Visibility = Visibility.Collapsed;
        Completed?.Invoke();
    }
}
