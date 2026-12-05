namespace GripDrop.Core.Gesture;

/// <summary>
/// Geometric finger & palm classification matching spec/fingerlogic.md and Android FingerLogic.kt bit-for-bit.
/// </summary>
public static class FingerLogic
{
    public const int Wrist = 0;
    public const int ThumbCmc = 1;
    public const int ThumbMcp = 2;
    public const int ThumbIp = 3;
    public const int ThumbTip = 4;
    public const int IndexMcp = 5;
    public const int IndexPip = 6;
    public const int IndexTip = 8;
    public const int MiddleMcp = 9;
    public const int MiddlePip = 10;
    public const int MiddleTip = 12;
    public const int RingMcp = 13;
    public const int RingPip = 14;
    public const int RingTip = 16;
    public const int PinkyMcp = 17;
    public const int PinkyPip = 18;
    public const int PinkyTip = 20;

    private static readonly int[] McpIndices = [ThumbCmc, IndexMcp, MiddleMcp, RingMcp, PinkyMcp];
    private static readonly (int Tip, int Pip)[] LongFingerPairs =
    [
        (IndexTip, IndexPip),
        (MiddleTip, MiddlePip),
        (RingTip, RingPip),
        (PinkyTip, PinkyPip)
    ];

    public static float Distance(LandmarkPoint a, LandmarkPoint b)
    {
        float dx = a.X - b.X;
        float dy = a.Y - b.Y;
        float dz = a.Z - b.Z;
        return MathF.Sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static bool IsFingerExtended(IReadOnlyList<LandmarkPoint> landmarks, int tipIdx, int pipIdx)
    {
        if (landmarks.Count != 21) return false;
        var wrist = landmarks[Wrist];
        return Distance(landmarks[tipIdx], wrist) > Distance(landmarks[pipIdx], wrist);
    }

    public static bool IsThumbExtended(IReadOnlyList<LandmarkPoint> landmarks)
    {
        if (landmarks.Count != 21) return false;
        var pinkyMcp = landmarks[PinkyMcp];
        return Distance(landmarks[ThumbTip], pinkyMcp) > Distance(landmarks[ThumbIp], pinkyMcp);
    }

    public static float ComputePalmNormalZ(
        IReadOnlyList<LandmarkPoint> landmarks,
        string handedness = "Right",
        bool isMirroredSelfie = false)
    {
        if (landmarks.Count != 21) return 0f;
        var wrist = landmarks[Wrist];
        var indexMcp = landmarks[IndexMcp];
        var pinkyMcp = landmarks[PinkyMcp];

        float ux = indexMcp.X - wrist.X;
        float uy = indexMcp.Y - wrist.Y;
        float uz = indexMcp.Z - wrist.Z;

        float vx = pinkyMcp.X - wrist.X;
        float vy = pinkyMcp.Y - wrist.Y;
        float vz = pinkyMcp.Z - wrist.Z;

        bool isLeft = string.Equals(handedness, "Left", StringComparison.OrdinalIgnoreCase) ^ isMirroredSelfie;
        float ax = isLeft ? vx : ux, ay = isLeft ? vy : uy, az = isLeft ? vz : uz;
        float bx = isLeft ? ux : vx, by = isLeft ? uy : vy, bz = isLeft ? uz : vz;

        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;

        float norm = MathF.Sqrt(nx * nx + ny * ny + nz * nz);
        return norm < 1e-6f ? 0f : nz / norm;
    }

    public static float ComputeMcpZStdDev(IReadOnlyList<LandmarkPoint> landmarks)
    {
        if (landmarks.Count != 21) return float.MaxValue;
        float sum = 0f;
        foreach (int idx in McpIndices) sum += landmarks[idx].Z;
        float mean = sum / McpIndices.Length;

        float sqSum = 0f;
        foreach (int idx in McpIndices)
        {
            float d = landmarks[idx].Z - mean;
            sqSum += d * d;
        }
        return MathF.Sqrt(sqSum / McpIndices.Length);
    }

    public static bool IsOpenPalmFacingCamera(LandmarkFrame frame)
    {
        if (!frame.HasValidHand || frame.Landmarks == null) return false;
        var lm = frame.Landmarks;
        if (!LongFingerPairs.All(p => IsFingerExtended(lm, p.Tip, p.Pip))) return false;
        if (!IsThumbExtended(lm)) return false;
        if (ComputePalmNormalZ(lm, frame.Handedness, frame.IsMirroredSelfie) >= -0.15f) return false;
        float palmScale = Distance(lm[Wrist], lm[MiddleMcp]);
        float maxZStdDev = MathF.Max(0.08f, palmScale * 0.50f);
        return ComputeMcpZStdDev(lm) < maxZStdDev;
    }

    public static bool IsClosedFist(LandmarkFrame frame)
    {
        if (!frame.HasValidHand || frame.Landmarks == null) return false;
        var lm = frame.Landmarks;
        var wrist = lm[Wrist];

        int strictlyCurled = 0;
        float totalTipToWrist = 0f;
        foreach (var (tipIdx, pipIdx) in LongFingerPairs)
        {
            float tipDist = Distance(lm[tipIdx], wrist);
            float pipDist = Distance(lm[pipIdx], wrist);
            totalTipToWrist += tipDist;

            // Any single clearly pointing/extended finger disqualifies closed fist
            if (tipDist > pipDist * 1.10f) return false;
            if (tipDist <= pipDist * 1.03f) strictlyCurled++;
        }
        // Tolerate at most 1 slightly loose curled finger on fast grabs, never >1
        if (strictlyCurled < 3) return false;

        float palmScale = Distance(wrist, lm[MiddleMcp]);
        if ((totalTipToWrist / LongFingerPairs.Length) > palmScale * 1.50f) return false;

        float maxThumbDist = MathF.Max(0.12f, palmScale * 0.95f);
        float thumbToIndexPip = Distance(lm[ThumbTip], lm[IndexPip]);
        float thumbToMiddlePip = Distance(lm[ThumbTip], lm[MiddlePip]);
        float thumbToIndexMcp = Distance(lm[ThumbTip], lm[IndexMcp]);
        return thumbToIndexPip < maxThumbDist ||
               thumbToMiddlePip < maxThumbDist ||
               thumbToIndexMcp < maxThumbDist * 0.90f;
    }

    /// <summary>
    /// Tilt-tolerant release check used after fist lock or while ARMED:
    /// triggers when full open palm passes, >= 3 long fingers clearly uncurl past PIP,
    /// or >= 2 long fingers clearly uncurl alongside an extended thumb.
    /// </summary>
    public static bool IsHandReleasedOpen(LandmarkFrame frame)
    {
        if (!frame.HasValidHand || frame.Landmarks == null) return false;
        if (IsOpenPalmFacingCamera(frame)) return true;
        var lm = frame.Landmarks;
        var wrist = lm[Wrist];
        int extendedCount = LongFingerPairs.Count(p => Distance(lm[p.Tip], wrist) > Distance(lm[p.Pip], wrist) * 1.03f);
        if (extendedCount >= 3) return true;
        int clearlyExtended = LongFingerPairs.Count(p => Distance(lm[p.Tip], wrist) > Distance(lm[p.Pip], wrist) * 1.08f);
        return clearlyExtended >= 2 && IsThumbExtended(lm);
    }

    public static LandmarkPoint ComputeAnchorCentroid(IReadOnlyList<LandmarkPoint> landmarks)
    {
        if (landmarks.Count != 21) return new LandmarkPoint(0.5f, 0.5f, 0f);
        var w = landmarks[Wrist];
        var i = landmarks[IndexMcp];
        var m = landmarks[MiddleMcp];
        return new LandmarkPoint(
            (w.X + i.X + m.X) / 3f,
            (w.Y + i.Y + m.Y) / 3f,
            (w.Z + i.Z + m.Z) / 3f
        );
    }

    public static LandmarkPoint Lerp(LandmarkPoint prev, LandmarkPoint target, float alpha = 0.25f)
    {
        float clamped = Math.Clamp(alpha, 0f, 1f);
        return new LandmarkPoint(
            prev.X + clamped * (target.X - prev.X),
            prev.Y + clamped * (target.Y - prev.Y),
            prev.Z + clamped * (target.Z - prev.Z)
        );
    }
}
