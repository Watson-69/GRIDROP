namespace GripDrop.Core.Tests;

using System.Net;
using System.Net.Sockets;
using GripDrop.Core.Gesture;
using Xunit;

/// <summary>
/// Phase 7 Acceptance Suite — 25 Test Cases (7 Normal + 18 Edge Cases)
/// Verifies identical transition trace to Android on the 30s recorded log,
/// live Python GestureSidecar localhost WebSocket streaming, and crash fallback notices.
/// </summary>
public sealed class Phase7GestureTests
{
    private static string FindRepoRoot()
    {
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        while (dir != null && !File.Exists(Path.Combine(dir.FullName, "PROGRESS.md")))
            dir = dir.Parent;
        return dir?.FullName ?? throw new DirectoryNotFoundException("Could not find repo root");
    }

    private static int GetFreePort()
    {
        using var listener = new TcpListener(IPAddress.Loopback, 0);
        listener.Start();
        return ((IPEndPoint)listener.LocalEndpoint).Port;
    }

    private static List<LandmarkPoint> MakeOpenPalm(
        float cx = 0.5f,
        float cy = 0.72f,
        string handedness = "Right",
        bool flippedAway = false,
        float zSpread = 0f)
    {
        float dir = string.Equals(handedness, "Left", StringComparison.OrdinalIgnoreCase) ? -1f : 1f;
        float xFlip = flippedAway ? -dir : dir;
        float wY = cy + 0.08f;
        float mcpY = cy - 0.04f;
        return
        [
            new(cx, wY, 0f),
            new(cx + 0.04f * xFlip, cy + 0.03f, zSpread),
            new(cx + 0.07f * xFlip, cy - 0.01f, 0f),
            new(cx + 0.09f * xFlip, cy - 0.05f, 0f),
            new(cx + 0.13f * xFlip, cy - 0.09f, 0f),
            new(cx + 0.06f * xFlip, mcpY, -zSpread),
            new(cx + 0.06f * xFlip, mcpY - 0.06f, 0f),
            new(cx + 0.06f * xFlip, mcpY - 0.11f, 0f),
            new(cx + 0.06f * xFlip, mcpY - 0.15f, 0f),
            new(cx + 0.02f * xFlip, mcpY - 0.01f, zSpread),
            new(cx + 0.02f * xFlip, mcpY - 0.08f, 0f),
            new(cx + 0.02f * xFlip, mcpY - 0.13f, 0f),
            new(cx + 0.02f * xFlip, mcpY - 0.18f, 0f),
            new(cx - 0.02f * xFlip, mcpY, -zSpread),
            new(cx - 0.02f * xFlip, mcpY - 0.06f, 0f),
            new(cx - 0.02f * xFlip, mcpY - 0.11f, 0f),
            new(cx - 0.02f * xFlip, mcpY - 0.15f, 0f),
            new(cx - 0.06f * xFlip, mcpY + 0.01f, zSpread),
            new(cx - 0.06f * xFlip, mcpY - 0.05f, 0f),
            new(cx - 0.06f * xFlip, mcpY - 0.09f, 0f),
            new(cx - 0.06f * xFlip, mcpY - 0.12f, 0f)
        ];
    }

    private static List<LandmarkPoint> MakeClosedFist(
        float cx = 0.5f,
        float cy = 0.72f,
        bool thumbOut = false)
    {
        float wY = cy + 0.08f;
        float mcpY = cy - 0.04f;
        var thumbTip = thumbOut
            ? new LandmarkPoint(cx + 0.25f, mcpY - 0.05f, 0f)
            : new LandmarkPoint(cx + 0.03f, mcpY - 0.05f, 0f);
        return
        [
            new(cx, wY, 0f),
            new(cx + 0.04f, cy + 0.03f, 0f),
            new(cx + 0.05f, mcpY, 0f),
            new(cx + 0.04f, mcpY - 0.04f, 0f),
            thumbTip,
            new(cx + 0.06f, mcpY, 0f),
            new(cx + 0.06f, mcpY - 0.06f, 0f),
            new(cx + 0.06f, mcpY - 0.01f, 0f),
            new(cx + 0.06f, mcpY + 0.03f, 0f),
            new(cx + 0.02f, mcpY - 0.01f, 0f),
            new(cx + 0.02f, mcpY - 0.07f, 0f),
            new(cx + 0.02f, mcpY - 0.01f, 0f),
            new(cx + 0.02f, mcpY + 0.03f, 0f),
            new(cx - 0.02f, mcpY, 0f),
            new(cx - 0.02f, mcpY - 0.06f, 0f),
            new(cx - 0.02f, mcpY - 0.01f, 0f),
            new(cx - 0.02f, mcpY + 0.03f, 0f),
            new(cx - 0.06f, mcpY + 0.01f, 0f),
            new(cx - 0.06f, mcpY - 0.05f, 0f),
            new(cx - 0.06f, mcpY, 0f),
            new(cx - 0.06f, mcpY + 0.03f, 0f)
        ];
    }

    private static RecordedGestureLog Load30sFixture()
    {
        string path = Path.Combine(FindRepoRoot(), "shared", "fixtures", "gesture_log_30s.json");
        return GestureLogReplay.Parse(File.ReadAllText(path));
    }

    // ==================== 7 NORMAL TEST CASES ====================

    [Fact]
    public void Normal01_Replay30sLogMatchesAndroidTraceExactly()
    {
        var log = Load30sFixture();
        Assert.Equal(900, log.Frames.Count);

        var machine = GestureLogReplay.Replay(log);
        var trace = machine.GetTransitions().Select(t => $"{t.From}->{t.To}").ToList();

        Assert.Equal(
            new[]
            {
                "IDLE->TRAY_OPEN",
                "TRAY_OPEN->HOLDING",
                "HOLDING->ARMED",
                "ARMED->SENDING",
                "SENDING->DONE"
            },
            trace
        );
        Assert.Equal(GestureState.DONE, machine.State);
        Assert.Empty(machine.GetMisTriggers());
    }

    [Fact]
    public async Task Normal02_LivePythonSidecarWebSocketStreams30sLogToCSharpSeam()
    {
        string root = FindRepoRoot();
        string script = Path.Combine(root, "windows", "GestureSidecar", "sidecar.py");
        string logPath = Path.Combine(root, "shared", "fixtures", "gesture_log_30s.json");
        int port = GetFreePort();

        var machine = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(machine);
        var doneTcs = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        client.ReplayFinished += () => doneTcs.TrySetResult(true);

        await client.StartWithProcessAsync(script, port, $"--replay \"{logPath}\" --interval-ms 0");
        await Task.WhenAny(doneTcs.Task, Task.Delay(10000));
        Assert.True(doneTcs.Task.IsCompletedSuccessfully, "Sidecar WebSocket replay should finish cleanly");
        Assert.Equal(900, client.FramesProcessed);

        var trace = machine.GetTransitions().Select(t => $"{t.From}->{t.To}").ToList();
        Assert.Equal(
            new[]
            {
                "IDLE->TRAY_OPEN",
                "TRAY_OPEN->HOLDING",
                "HOLDING->ARMED",
                "ARMED->SENDING",
                "SENDING->DONE"
            },
            trace
        );
    }

    [Fact]
    public void Normal03_OpenPalmRightAndLeftHandednessSymmetric()
    {
        var right = new LandmarkFrame(0, "Right", MakeOpenPalm(handedness: "Right"));
        var left = new LandmarkFrame(0, "Left", MakeOpenPalm(handedness: "Left"));
        Assert.True(FingerLogic.IsOpenPalmFacingCamera(right));
        Assert.True(FingerLogic.IsOpenPalmFacingCamera(left));
    }

    [Fact]
    public void Normal04_ClosedFistAndAnchorCentroidCalculation()
    {
        var lm = MakeClosedFist(0.42f, 0.68f);
        var frame = new LandmarkFrame(0, "Right", lm);
        Assert.True(FingerLogic.IsClosedFist(frame));
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(frame));

        var anchor = FingerLogic.ComputeAnchorCentroid(lm);
        Assert.Equal((lm[0].X + lm[5].X + lm[9].X) / 3f, anchor.X, 4);
        Assert.Equal((lm[0].Y + lm[5].Y + lm[9].Y) / 3f, anchor.Y, 4);
    }

    [Fact]
    public void Normal05_LerpSmoothingAlpha025ConvergesSmoothly()
    {
        var prev = new LandmarkPoint(0.2f, 0.8f, 0f);
        var target = new LandmarkPoint(0.6f, 0.4f, 0f);
        var lerped = FingerLogic.Lerp(prev, target, 0.25f);
        Assert.Equal(0.3f, lerped.X, 4);
        Assert.Equal(0.7f, lerped.Y, 4);
    }

    [Fact]
    public void Normal06_ArmedRetreatAndHoldingReleaseStatePaths()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm(0.5f, 0.72f)));
        for (int i = 0; i <= 12; i++) sm.ProcessFrame(new LandmarkFrame(1100L + i * 33L, "Right", MakeClosedFist(0.5f, 0.72f)));
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(2200L + i * 33L, "Right", MakeClosedFist(0.5f, 0.20f)));
        Assert.Equal(GestureState.ARMED, sm.State);

        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(3400L + i * 33L, "Right", MakeClosedFist(0.5f, 0.72f)));
        Assert.Equal(GestureState.HOLDING, sm.State);

        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(4600L + i * 33L, "Right", MakeOpenPalm(0.5f, 0.72f)));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Normal07_DoneAutoResetsToIdleAfter1000ms()
    {
        var log = Load30sFixture();
        var sm = GestureLogReplay.Replay(log);
        Assert.Equal(GestureState.DONE, sm.State);

        sm.ProcessFrame(new LandmarkFrame(30600L, "Right", []));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    // ==================== 18 EDGE TEST CASES ====================

    [Fact]
    public async Task Edge01_SidecarProcessCrashMidStreamTriggersFallbackNotice()
    {
        string root = FindRepoRoot();
        string script = Path.Combine(root, "windows", "GestureSidecar", "sidecar.py");
        string logPath = Path.Combine(root, "shared", "fixtures", "gesture_log_30s.json");
        int port = GetFreePort();

        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        var crashNoticeTcs = new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
        client.SidecarCrashed += msg => crashNoticeTcs.TrySetResult(msg);

        await client.StartWithProcessAsync(script, port, $"--replay \"{logPath}\" --interval-ms 0 --simulate-crash-after 10");
        await Task.WhenAny(crashNoticeTcs.Task, Task.Delay(5000));

        Assert.True(crashNoticeTcs.Task.IsCompletedSuccessfully, "Sidecar crash should trigger fallback notice");
        string notice = await crashNoticeTcs.Task;
        Assert.False(string.IsNullOrWhiteSpace(notice));
        Assert.False(client.IsRunning);
    }

    [Fact]
    public async Task Edge02_MissingPythonScriptTriggersFallbackNoticeImmediately()
    {
        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        string? notice = null;
        client.SidecarCrashed += m => notice = m;

        await client.StartWithProcessAsync("nonexistent_sidecar_script.py");
        Assert.NotNull(notice);
        Assert.Contains("fallback", notice, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public async Task Edge03_LiveModeStartsWhenVisionAvailableOrTriggersFallbackNotice()
    {
        string script = Path.Combine(FindRepoRoot(), "windows", "GestureSidecar", "sidecar.py");
        int port = GetFreePort();
        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        string? notice = null;
        var noticeTcs = new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
        client.SidecarCrashed += m =>
        {
            notice = m;
            noticeTcs.TrySetResult(m);
        };

        await client.StartWithProcessAsync(script, port);
        // Either webcam+MediaPipe live mode connected cleanly, or missing webcam triggered fallback notice
        if (!client.IsRunning && notice == null)
        {
            await Task.WhenAny(noticeTcs.Task, Task.Delay(2000));
        }
        Assert.True(client.IsRunning || !string.IsNullOrEmpty(notice));
    }

    [Fact]
    public async Task Edge03b_MissingVisionInterpreterTriggersFallbackNotice()
    {
        string script = Path.Combine(FindRepoRoot(), "windows", "GestureSidecar", "sidecar.py");
        int port = GetFreePort();
        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        string? notice = null;
        client.SidecarCrashed += m => notice = m;

        await client.StartWithProcessAsync(script, port, pythonExe: "nonexistent-python-interpreter");
        Assert.NotNull(notice);
        Assert.Contains("fallback", notice, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public async Task Edge03c_EphemeralPortZeroResolvesLiveSidecarOrFallback()
    {
        string script = Path.Combine(FindRepoRoot(), "windows", "GestureSidecar", "sidecar.py");
        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        var noticeTcs = new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
        string? notice = null;
        client.SidecarCrashed += m =>
        {
            notice = m;
            noticeTcs.TrySetResult(m);
        };

        await client.StartWithProcessAsync(script, port: 0);
        if (!client.IsRunning && notice == null)
            await Task.WhenAny(noticeTcs.Task, Task.Delay(2000));

        Assert.True(client.IsRunning || !string.IsNullOrEmpty(notice));
    }

    [Fact]
    public void Edge04_MalformedJsonOverWebSocketIgnoredWithoutCrash()
    {
        var sm = new GestureStateMachine();
        using var client = new SidecarWebSocketClient(sm);
        client.ProcessIncomingJson("{broken json");
        client.ProcessIncomingJson("");
        client.ProcessIncomingJson("[]");
        client.ProcessIncomingJson("{\"timestampMs\": 100}");
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Edge05_100RandomNoiseFramesProduceZeroTransitions()
    {
        var sm = new GestureStateMachine();
        var rng = new Random(42);
        for (int i = 0; i < 100; i++)
        {
            var lm = Enumerable.Range(0, 21)
                .Select(_ => new LandmarkPoint((float)rng.NextDouble(), (float)rng.NextDouble(), ((float)rng.NextDouble() - 0.5f) * 0.4f))
                .ToList();
            sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", lm));
        }
        Assert.Equal(GestureState.IDLE, sm.State);
        Assert.Empty(sm.GetTransitions());
    }

    [Fact]
    public void Edge06_OpenPalmHeldUnder400msRejected()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i < 10; i++)
            sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Edge07_7Of10StabilityRejectedAndLoggedAsMisTrigger()
    {
        var sm = new GestureStateMachine();
        var neutral = MakeClosedFist(thumbOut: true);
        for (int i = 0; i < 7; i++) sm.ProcessFrame(new LandmarkFrame(i * 70L, "Right", MakeOpenPalm()));
        for (int i = 7; i < 10; i++) sm.ProcessFrame(new LandmarkFrame(i * 70L, "Right", neutral));

        Assert.Equal(GestureState.IDLE, sm.State);
        Assert.Contains(sm.GetMisTriggers(), m => m.Candidate == "OPEN_PALM" && m.MatchedFrames == 7);
    }

    [Fact]
    public void Edge08_Cooldown500msBlocksBackToBackTransition()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
        long ts = sm.GetTransitions()[^1].Ts;

        for (int i = 1; i <= 10; i++)
            sm.ProcessFrame(new LandmarkFrame(ts + i * 35L, "Right", MakeClosedFist()));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
    }

    [Fact]
    public void Edge09_NoHand2000msTimeoutFromTrayOpen()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
        sm.ProcessFrame(new LandmarkFrame(3000L, "Right", []));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Edge10_NoHand2000msTimeoutFromHolding()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        for (int i = 0; i <= 12; i++) sm.ProcessFrame(new LandmarkFrame(1200L + i * 33L, "Right", MakeClosedFist()));
        Assert.Equal(GestureState.HOLDING, sm.State);
        sm.ProcessFrame(new LandmarkFrame(4000L, "Right", []));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Edge11_NoHand2000msTimeoutFromArmed()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        for (int i = 0; i <= 12; i++) sm.ProcessFrame(new LandmarkFrame(1200L + i * 33L, "Right", MakeClosedFist(0.5f, 0.72f)));
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(2400L + i * 33L, "Right", MakeClosedFist(0.5f, 0.20f)));
        Assert.Equal(GestureState.ARMED, sm.State);
        sm.ProcessFrame(new LandmarkFrame(5500L, "Right", []));
        Assert.Equal(GestureState.IDLE, sm.State);
    }

    [Fact]
    public void Edge12_NoHand1999msDoesNotResetEarly()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        long lastTs = 14 * 33L;
        sm.ProcessFrame(new LandmarkFrame(lastTs + 1999L, "Right", []));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
    }

    [Fact]
    public void Edge13_BackOfHandFacingAwayRejected()
    {
        var back = MakeOpenPalm(flippedAway: true);
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", back)));
    }

    [Fact]
    public void Edge14_NonPlanarHighZSpreadPalmRejected()
    {
        var nonPlanar = MakeOpenPalm(zSpread: 0.25f);
        Assert.True(FingerLogic.ComputeMcpZStdDev(nonPlanar) >= 0.08f);
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", nonPlanar)));
    }

    [Fact]
    public void Edge15_ThumbExtendedOutsidePipWhileCurledNotFist()
    {
        var frame = new LandmarkFrame(0, "Right", MakeClosedFist(thumbOut: true));
        Assert.False(FingerLogic.IsClosedFist(frame));
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(frame));
    }

    [Fact]
    public void Edge16_NaNInfinityAndPartialLandmarksSafe()
    {
        var sm = new GestureStateMachine();
        Assert.Equal(GestureState.IDLE, sm.ProcessFrame(new LandmarkFrame(100, "Right", MakeOpenPalm().Take(10).ToList())));
        Assert.Equal(GestureState.IDLE, sm.ProcessFrame(new LandmarkFrame(200, "Right", Enumerable.Repeat(new LandmarkPoint(float.NaN, 0.5f, 0f), 21).ToList())));
        Assert.Equal(GestureState.IDLE, sm.ProcessFrame(new LandmarkFrame(300, "Right", Enumerable.Repeat(new LandmarkPoint(float.PositiveInfinity, 0.5f, 0f), 21).ToList())));
    }

    [Fact]
    public void Edge17_OutOfOrderNonMonotonicTimestampsIgnored()
    {
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
        Assert.Equal(GestureState.TRAY_OPEN, sm.ProcessFrame(new LandmarkFrame(10L, "Right", [])));
    }

    [Fact]
    public void Edge18_ClosedFistOutsideCardBoundsAndPrematureTransferCompleteIgnored()
    {
        var sm = new GestureStateMachine(isOverFileCard: (_, y) => y >= 0.65f);
        sm.OnTransferComplete(100L);
        Assert.Equal(GestureState.IDLE, sm.State);

        for (int i = 0; i <= 14; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm()));
        for (int i = 0; i <= 12; i++) sm.ProcessFrame(new LandmarkFrame(1200L + i * 33L, "Right", MakeClosedFist(0.5f, 0.35f)));
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
    }

    [Fact]
    public void SelfieMirroredWebcamPalmAndCloseUpFistAreClassifiedAccurately()
    {
        var mirroredRightPalm = MakeOpenPalm(handedness: "Right", flippedAway: false)
            .Select(p => p with { X = 1f - p.X })
            .ToList();
        var mirroredRightBack = MakeOpenPalm(handedness: "Right", flippedAway: true)
            .Select(p => p with { X = 1f - p.X })
            .ToList();
        var mirroredLeftPalm = MakeOpenPalm(handedness: "Left", flippedAway: false)
            .Select(p => p with { X = 1f - p.X })
            .ToList();

        Assert.True(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", mirroredRightPalm, IsMirroredSelfie: true)));
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", mirroredRightBack, IsMirroredSelfie: true)));
        Assert.True(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Left", mirroredLeftPalm, IsMirroredSelfie: true)));

        var closeUpFist = MakeClosedFist(thumbOut: false)
            .Select(p => new LandmarkPoint(0.5f + (p.X - 0.5f) * 2.5f, 0.65f + (p.Y - 0.72f) * 2.5f, p.Z * 2.5f))
            .ToList();
        Assert.True(FingerLogic.IsClosedFist(new LandmarkFrame(0, "Right", closeUpFist)));
    }

    [Fact]
    public void CrossDeviceEdge01_MirroredSelfieBackOfHandAndThumbOutFistRejected()
    {
        var mirroredRightPalm = MakeOpenPalm(handedness: "Right", flippedAway: false).Select(p => p with { X = 1f - p.X }).ToList();
        var mirroredRightBack = MakeOpenPalm(handedness: "Right", flippedAway: true).Select(p => p with { X = 1f - p.X }).ToList();
        var mirroredLeftPalm = MakeOpenPalm(handedness: "Left", flippedAway: false).Select(p => p with { X = 1f - p.X }).ToList();
        var mirroredLeftBack = MakeOpenPalm(handedness: "Left", flippedAway: true).Select(p => p with { X = 1f - p.X }).ToList();

        Assert.True(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", mirroredRightPalm, IsMirroredSelfie: true)));
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", mirroredRightBack, IsMirroredSelfie: true)));
        Assert.True(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Left", mirroredLeftPalm, IsMirroredSelfie: true)));
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Left", mirroredLeftBack, IsMirroredSelfie: true)));

        var thumbOutScaledFist = MakeClosedFist(thumbOut: true)
            .Select(p => new LandmarkPoint(0.5f + (p.X - 0.5f) * 2.2f, 0.65f + (p.Y - 0.72f) * 2.2f, p.Z * 2.2f))
            .ToList();
        Assert.False(FingerLogic.IsClosedFist(new LandmarkFrame(0, "Right", thumbOutScaledFist)));
    }

    [Fact]
    public void CrossDeviceEdge02_ReceiverSuppressesPingPongAndExpiresStaleOffers()
    {
        var receiver = new CrossDeviceCatchTracker();
        Assert.False(receiver.IsCatchSuppressionActive(1000L));

        receiver.OnRemoteGrabHold("clip.mp4", 1_048_576L, 1000L);
        Assert.True(receiver.IsCatchSuppressionActive(1050L));
        Assert.Equal(CatchPhase.WAITING_FOR_FIST, receiver.ProcessPose(RecognizedPose.OPEN_PALM, 1100L));

        receiver.ProcessPose(RecognizedPose.FIST, 1200L);
        Assert.Equal(CatchPhase.FIST_DETECTED, receiver.ProcessPose(RecognizedPose.FIST, 1233L));
        Assert.Equal(CatchPhase.WAITING_FOR_FIST, receiver.ProcessPose(RecognizedPose.NO_HAND, 8000L));

        Assert.Equal(CatchPhase.INACTIVE, receiver.ProcessPose(RecognizedPose.FIST, 27_000L));
        Assert.False(receiver.IsCatchSuppressionActive(27_000L));
    }

    [Fact]
    public void CrossDeviceEdge03_QuickPalmThenFistCarrySurvivesCameraGapUntil30s()
    {
        var senderHold = new CrossDeviceHoldTracker();
        Assert.False(senderHold.ProcessPose(RecognizedPose.FIST, null, 0L, canGrab: true, nowMs: 100L));

        Assert.False(senderHold.ProcessPose(RecognizedPose.OPEN_PALM, "notes.pdf", 2048L, canGrab: true, nowMs: 1000L));
        Assert.False(senderHold.ProcessPose(RecognizedPose.FIST, "notes.pdf", 2048L, canGrab: true, nowMs: 1100L));
        Assert.True(senderHold.ProcessPose(RecognizedPose.FIST, "notes.pdf", 2048L, canGrab: true, nowMs: 1133L));

        senderHold.ProcessPose(RecognizedPose.NO_HAND, "notes.pdf", 2048L, canGrab: true, nowMs: 5000L);
        senderHold.ProcessPose(RecognizedPose.NEUTRAL, "notes.pdf", 2048L, canGrab: true, nowMs: 9000L);
        Assert.True(senderHold.IsHeldActive(13_000L));
        Assert.Equal("notes.pdf", senderHold.HeldFileName);

        Assert.False(senderHold.IsHeldActive(32_000L));
    }

    [Fact]
    public void CrossDeviceEdge04_CatchTriggersOnceWithCooldownSuppressionAndCleanReset()
    {
        var receiver = new CrossDeviceCatchTracker();
        receiver.OnRemoteGrabHold("photo.png", 5120L, 10_000L);

        Assert.Equal(CatchPhase.WAITING_FOR_FIST, receiver.ProcessPose(RecognizedPose.FIST, 10_033L));
        Assert.Equal(CatchPhase.FIST_DETECTED, receiver.ProcessPose(RecognizedPose.FIST, 10_066L));
        Assert.Equal(CatchPhase.FIST_DETECTED, receiver.ProcessPose(RecognizedPose.OPEN_PALM, 10_100L));
        Assert.Equal(CatchPhase.TRIGGERED, receiver.ProcessPose(RecognizedPose.OPEN_PALM, 10_133L));

        Assert.True(receiver.IsCatchSuppressionActive(11_000L));
        Assert.False(receiver.IsCatchSuppressionActive(13_000L));
        Assert.Equal(CatchPhase.INACTIVE, receiver.ProcessPose(RecognizedPose.OPEN_PALM, 13_033L));
    }

    [Fact]
    public void CrossDeviceEdge05_FullAndroidWindowsRoundTripConsumePreventsZeroPercentStall()
    {
        var senderHold = new CrossDeviceHoldTracker();
        var receiverCatch = new CrossDeviceCatchTracker();

        for (int i = 0; i < 3; i++)
            Assert.False(senderHold.ProcessPose(RecognizedPose.FIST, "bundle.zip", 10_240_000L, true, 100L + i * 33L));
        Assert.True(senderHold.ProcessPose(RecognizedPose.FIST, "bundle.zip", 10_240_000L, true, 200L));

        receiverCatch.OnRemoteGrabHold(senderHold.HeldFileName!, senderHold.HeldFileSize, 250L);
        senderHold.ProcessPose(RecognizedPose.NO_HAND, "bundle.zip", 10_240_000L, true, 3200L);

        receiverCatch.ProcessPose(RecognizedPose.FIST, 3500L);
        receiverCatch.ProcessPose(RecognizedPose.FIST, 3533L);
        receiverCatch.ProcessPose(RecognizedPose.OPEN_PALM, 3600L);
        Assert.Equal(CatchPhase.TRIGGERED, receiverCatch.ProcessPose(RecognizedPose.OPEN_PALM, 3633L));

        Assert.True(senderHold.ConsumeHeld(3660L));
        Assert.False(senderHold.ConsumeHeld(3700L));
    }

    [Fact]
    public void CrossDeviceEdge06_TiltedOrJitteredFistReleaseTriggersReliablyOnceLocked()
    {
        var tracker = new CrossDeviceCatchTracker();
        tracker.OnRemoteGrabHold("video.mp4", 2048L, 1000L);

        var fistFrame = new LandmarkFrame(1033L, "Right", MakeClosedFist());
        Assert.Equal(CatchPhase.WAITING_FOR_FIST, tracker.ProcessFrame(fistFrame, 1033L));
        Assert.Equal(CatchPhase.FIST_DETECTED, tracker.ProcessFrame(fistFrame with { TimestampMs = 1066L }, 1066L));

        // Tilted open hand (zSpread rejects strict IsOpenPalmFacingCamera, but fingers uncurled)
        var tiltedLm = MakeOpenPalm(zSpread: 0.25f).Select(p => p with { X = 1f - p.X }).ToList();
        var tiltedFrame = new LandmarkFrame(1100L, "Right", tiltedLm, IsMirroredSelfie: true);
        Assert.False(FingerLogic.IsOpenPalmFacingCamera(tiltedFrame));
        Assert.True(FingerLogic.IsHandReleasedOpen(tiltedFrame));

        Assert.Equal(CatchPhase.FIST_DETECTED, tracker.ProcessFrame(tiltedFrame, 1100L));
        Assert.Equal(CatchPhase.FIST_DETECTED, tracker.ProcessFrame(fistFrame with { TimestampMs = 1133L }, 1133L));
        Assert.Equal(CatchPhase.TRIGGERED, tracker.ProcessFrame(tiltedFrame with { TimestampMs = 1166L }, 1166L));
    }

    [Fact]
    public void CrossDeviceEdge07_MultiTransferDailyUseRecoversFromClockSkewAbortAndRepeatsHold()
    {
        var sm = new GestureStateMachine();
        var openLm = MakeOpenPalm(cy: 0.7f);
        var armOpenLm = MakeOpenPalm(cy: 0.25f);
        var fistLm = MakeClosedFist(cy: 0.7f);
        var armFistLm = MakeClosedFist(cy: 0.25f);

        long t = 1_000L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", openLm)); t += 50L; }
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", fistLm)); t += 50L; }
        Assert.Equal(GestureState.HOLDING, sm.State);
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", armFistLm)); t += 50L; }
        Assert.Equal(GestureState.ARMED, sm.State);
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", armOpenLm)); t += 50L; }
        Assert.Equal(GestureState.SENDING, sm.State);

        // Foreign epoch timestamp must be normalized to frame clock domain
        sm.OnTransferComplete(1_795_900_000_000L);
        Assert.Equal(GestureState.DONE, sm.State);

        t += 1_050L;
        sm.ProcessFrame(new LandmarkFrame(t, "Right", openLm));
        Assert.Equal(GestureState.IDLE, sm.State);

        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", openLm)); t += 50L; }
        Assert.Equal(GestureState.TRAY_OPEN, sm.State);
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", fistLm)); t += 50L; }
        Assert.Equal(GestureState.HOLDING, sm.State);

        // Abort recovers SENDING -> IDLE
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", armFistLm)); t += 50L; }
        t += 550L;
        for (int i = 0; i < 10; i++) { sm.ProcessFrame(new LandmarkFrame(t, "Right", armOpenLm)); t += 50L; }
        Assert.Equal(GestureState.SENDING, sm.State);
        sm.OnTransferAborted();
        Assert.Equal(GestureState.IDLE, sm.State);

        // Repeated cross-device hold/catch cycles work back-to-back
        var hold = new CrossDeviceHoldTracker();
        var catchTracker = new CrossDeviceCatchTracker();
        for (int round = 0; round < 3; round++)
        {
            long baseTs = (round + 1) * 10_000L;
            for (int f = 0; f < 4; f++) hold.ProcessPose(RecognizedPose.FIST, $"file_{round}.png", 1024L, true, baseTs + f * 33L);
            Assert.Equal($"file_{round}.png", hold.HeldFileName);
            catchTracker.OnRemoteGrabHold($"file_{round}.png", 1024L, baseTs + 200L);
            catchTracker.Clear(resetSuppression: true);
            Assert.True(hold.ConsumeHeld(baseTs + 300L));
            Assert.Null(hold.HeldFileName);
        }
    }

    [Fact]
    public void RefinedHandLogic_SingleDropCloseUpPalmStaleGlitchAndHysteresis()
    {
        // Close-up open palm scaled 2.5x with realistic Z spread (0.045 * 2.5 ~ 0.11) passes
        var closeUpPalm = MakeOpenPalm(zSpread: 0.045f)
            .Select(p => new LandmarkPoint(0.5f + (p.X - 0.5f) * 2.5f, 0.65f + (p.Y - 0.72f) * 2.5f, p.Z * 2.5f))
            .ToList();
        Assert.True(FingerLogic.IsOpenPalmFacingCamera(new LandmarkFrame(0, "Right", closeUpPalm)));

        // Sender hold survives 1 dropped NO_HAND frame, rejects stale >700ms single fist glitches, enforces consume cooldown
        var hold = new CrossDeviceHoldTracker();
        Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 100L));
        Assert.False(hold.ProcessPose(RecognizedPose.NO_HAND, "doc.pdf", 1024L, true, 2000L)); // stale >700ms resets on next fist
        Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2033L));
        Assert.False(hold.ProcessPose(RecognizedPose.NO_HAND, "doc.pdf", 1024L, true, 2066L)); // single dropped frame tolerated
        Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2100L));
        Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2133L));
        Assert.True(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2166L));

        Assert.True(hold.ConsumeHeld(2200L));
        // Cooldown prevents instant re-grab right after consume
        for (int i = 0; i < 4; i++)
            Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 2300L + i * 33L));
        // Works cleanly again after 1,000ms cooldown
        for (int i = 0; i < 3; i++)
            Assert.False(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 3300L + i * 33L));
        Assert.True(hold.ProcessPose(RecognizedPose.FIST, "doc.pdf", 1024L, true, 3400L));

        // Receiver catch survives 1 dropped NO_HAND frame
        var catchTracker = new CrossDeviceCatchTracker();
        catchTracker.OnRemoteGrabHold("doc.pdf", 1024L, 5000L);
        Assert.Equal(CatchPhase.WAITING_FOR_FIST, catchTracker.ProcessPose(RecognizedPose.FIST, 5033L));
        Assert.Equal(CatchPhase.WAITING_FOR_FIST, catchTracker.ProcessPose(RecognizedPose.NO_HAND, 5066L));
        Assert.Equal(CatchPhase.FIST_DETECTED, catchTracker.ProcessPose(RecognizedPose.FIST, 5100L));

        // Send zone hysteresis keeps ARMED steady around y = 0.52 (below 0.56 retreat threshold)
        var sm = new GestureStateMachine();
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(i * 33L, "Right", MakeOpenPalm(0.5f, 0.72f)));
        for (int i = 0; i <= 12; i++) sm.ProcessFrame(new LandmarkFrame(1100L + i * 33L, "Right", MakeClosedFist(0.5f, 0.72f)));
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(2200L + i * 33L, "Right", MakeClosedFist(0.5f, 0.25f)));
        Assert.Equal(GestureState.ARMED, sm.State);
        for (int i = 0; i <= 15; i++) sm.ProcessFrame(new LandmarkFrame(3400L + i * 33L, "Right", MakeClosedFist(0.5f, 0.52f)));
        Assert.Equal(GestureState.ARMED, sm.State);
    }
}
