namespace GripDrop.Core.Crypto;

using System.Text;

/// <summary>
/// Self-contained ISO/IEC 18004 Byte-mode QR Code encoder (Versions 1–6, ECC-M)
/// with GF(256) Reed-Solomon error correction and optimal mask selection.
/// </summary>
public static class QrCodeEncoder
{
    private readonly record struct VersionSpec(
        int Version,
        int Size,
        int MaxDataBytes,
        int Blocks,
        int DataCodewordsPerBlock,
        int EccCodewordsPerBlock);

    private static readonly VersionSpec[] Specs =
    [
        new(1, 21, 14,  1, 16, 10),
        new(2, 25, 26,  1, 28, 16),
        new(3, 29, 42,  1, 44, 26),
        new(4, 33, 62,  2, 32, 18),
        new(5, 37, 84,  2, 43, 24),
        new(6, 41, 106, 4, 27, 16),
    ];

    private static readonly byte[] GfExp = new byte[512];
    private static readonly byte[] GfLog = new byte[256];

    static QrCodeEncoder()
    {
        int x = 1;
        for (int i = 0; i < 255; i++)
        {
            GfExp[i] = (byte)x;
            GfLog[x] = (byte)i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++)
            GfExp[i] = GfExp[i - 255];
    }

    public static bool[,] Encode(string text)
    {
        byte[] utf8 = Encoding.UTF8.GetBytes(text);
        VersionSpec? spec = null;
        foreach (var s in Specs)
        {
            if (utf8.Length <= s.MaxDataBytes)
            {
                spec = s;
                break;
            }
        }
        if (spec == null)
            throw new ArgumentException($"Payload length {utf8.Length} exceeds QR V6 ECC-M capacity (106 bytes).");

        var v = spec.Value;
        int totalDataCodewords = v.Blocks * v.DataCodewordsPerBlock;
        byte[] dataCodewords = BuildDataCodewords(utf8, totalDataCodewords);

        // Split into blocks & compute RS ECC
        var interleaved = new List<byte>(totalDataCodewords + v.Blocks * v.EccCodewordsPerBlock);
        var eccBlocks = new byte[v.Blocks][];
        for (int b = 0; b < v.Blocks; b++)
        {
            var blockData = new byte[v.DataCodewordsPerBlock];
            Array.Copy(dataCodewords, b * v.DataCodewordsPerBlock, blockData, 0, v.DataCodewordsPerBlock);
            eccBlocks[b] = ComputeReedSolomonEcc(blockData, v.EccCodewordsPerBlock);
        }

        for (int i = 0; i < v.DataCodewordsPerBlock; i++)
            for (int b = 0; b < v.Blocks; b++)
                interleaved.Add(dataCodewords[b * v.DataCodewordsPerBlock + i]);

        for (int i = 0; i < v.EccCodewordsPerBlock; i++)
            for (int b = 0; b < v.Blocks; b++)
                interleaved.Add(eccBlocks[b][i]);

        int size = v.Size;
        var isFunction = new bool[size, size];
        var baseModules = new bool[size, size];

        DrawFunctionPatterns(v.Version, size, baseModules, isFunction);
        PlaceCodewords(size, interleaved, baseModules, isFunction);

        int bestPenalty = int.MaxValue;
        bool[,]? bestMatrix = null;
        for (int mask = 0; mask < 8; mask++)
        {
            var candidate = (bool[,])baseModules.Clone();
            ApplyMask(size, candidate, isFunction, mask);
            DrawFormatBits(size, mask, candidate);
            int penalty = ComputePenalty(size, candidate);
            if (penalty < bestPenalty)
            {
                bestPenalty = penalty;
                bestMatrix = candidate;
            }
        }

        return bestMatrix!;
    }

    private static byte[] BuildDataCodewords(byte[] payload, int totalCodewords)
    {
        var bits = new List<int>(totalCodewords * 8);

        void PushBits(int val, int count)
        {
            for (int i = count - 1; i >= 0; i--)
                bits.Add((val >> i) & 1);
        }

        // Byte mode = 0100, char count = 8 bits for V1–V9
        PushBits(0b0100, 4);
        PushBits(payload.Length, 8);
        foreach (byte b in payload)
            PushBits(b, 8);

        int capacityBits = totalCodewords * 8;
        int terminatorLen = Math.Min(4, capacityBits - bits.Count);
        PushBits(0, terminatorLen);

        while (bits.Count % 8 != 0)
            bits.Add(0);

        byte[] result = new byte[totalCodewords];
        int byteIdx = 0;
        for (int i = 0; i < bits.Count; i += 8)
        {
            int val = 0;
            for (int b = 0; b < 8; b++)
                val = (val << 1) | bits[i + b];
            result[byteIdx++] = (byte)val;
        }

        bool toggle = true;
        while (byteIdx < totalCodewords)
        {
            result[byteIdx++] = toggle ? (byte)0xEC : (byte)0x11;
            toggle = !toggle;
        }

        return result;
    }

    private static byte GfMul(byte a, byte b)
    {
        if (a == 0 || b == 0) return 0;
        return GfExp[GfLog[a] + GfLog[b]];
    }

    private static byte[] ComputeReedSolomonEcc(byte[] data, int eccLen)
    {
        byte[] gen = new byte[eccLen + 1];
        gen[0] = 1;
        for (int i = 0; i < eccLen; i++)
        {
            byte root = GfExp[i];
            for (int j = eccLen; j >= 1; j--)
                gen[j] = (byte)(gen[j - 1] ^ GfMul(gen[j], root));
            gen[0] = GfMul(gen[0], root);
        }

        byte[] rem = new byte[eccLen];
        foreach (byte d in data)
        {
            byte factor = (byte)(d ^ rem[0]);
            Array.Copy(rem, 1, rem, 0, eccLen - 1);
            rem[eccLen - 1] = 0;
            for (int i = 0; i < eccLen; i++)
                rem[i] ^= GfMul(gen[eccLen - 1 - i], factor);
        }
        return rem;
    }

    private static void SetFunc(int size, bool[,] modules, bool[,] isFunc, int x, int y, bool dark)
    {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        modules[y, x] = dark;
        isFunc[y, x] = true;
    }

    private static void DrawFinder(int size, bool[,] modules, bool[,] isFunc, int x0, int y0)
    {
        for (int dy = -1; dy <= 7; dy++)
        {
            for (int dx = -1; dx <= 7; dx++)
            {
                int dist = Math.Max(Math.Abs(dx - 3), Math.Abs(dy - 3));
                bool dark = dist != 2 && dist != 4;
                SetFunc(size, modules, isFunc, x0 + dx, y0 + dy, dark);
            }
        }
    }

    private static void DrawFunctionPatterns(int version, int size, bool[,] modules, bool[,] isFunc)
    {
        // Timing patterns
        for (int i = 0; i < size; i++)
        {
            SetFunc(size, modules, isFunc, 6, i, i % 2 == 0);
            SetFunc(size, modules, isFunc, i, 6, i % 2 == 0);
        }

        // Finder patterns + separators
        DrawFinder(size, modules, isFunc, 0, 0);
        DrawFinder(size, modules, isFunc, size - 7, 0);
        DrawFinder(size, modules, isFunc, 0, size - 7);

        // Alignment pattern (Versions 2..6 have single inner center at size - 7)
        if (version >= 2)
        {
            int cx = size - 7;
            int cy = size - 7;
            for (int dy = -2; dy <= 2; dy++)
            {
                for (int dx = -2; dx <= 2; dx++)
                {
                    int dist = Math.Max(Math.Abs(dx), Math.Abs(dy));
                    SetFunc(size, modules, isFunc, cx + dx, cy + dy, dist != 1);
                }
            }
        }

        // Format info reservation + Dark Module
        for (int i = 0; i <= 8; i++)
        {
            if (i != 6)
            {
                SetFunc(size, modules, isFunc, 8, i, false);
                SetFunc(size, modules, isFunc, i, 8, false);
            }
        }
        for (int i = 0; i < 8; i++)
        {
            SetFunc(size, modules, isFunc, size - 1 - i, 8, false);
            if (i < 7) SetFunc(size, modules, isFunc, 8, size - 1 - i, false);
        }
        SetFunc(size, modules, isFunc, 8, size - 8, true);
    }

    private static void PlaceCodewords(int size, List<byte> codewords, bool[,] modules, bool[,] isFunc)
    {
        int bitIdx = 0;
        int totalBits = codewords.Count * 8;
        bool upward = true;

        for (int right = size - 1; right >= 1; right -= 2)
        {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++)
            {
                int y = upward ? size - 1 - vert : vert;
                for (int j = 0; j < 2; j++)
                {
                    int x = right - j;
                    if (!isFunc[y, x] && bitIdx < totalBits)
                    {
                        bool dark = ((codewords[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0;
                        modules[y, x] = dark;
                        bitIdx++;
                    }
                }
            }
            upward = !upward;
        }
    }

    private static void ApplyMask(int size, bool[,] modules, bool[,] isFunc, int mask)
    {
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                if (isFunc[y, x]) continue;
                bool invert = mask switch
                {
                    0 => (x + y) % 2 == 0,
                    1 => y % 2 == 0,
                    2 => x % 3 == 0,
                    3 => (x + y) % 3 == 0,
                    4 => (x / 3 + y / 2) % 2 == 0,
                    5 => (x * y) % 2 + (x * y) % 3 == 0,
                    6 => ((x * y) % 2 + (x * y) % 3) % 2 == 0,
                    7 => ((x + y) % 2 + (x * y) % 3) % 2 == 0,
                    _ => false
                };
                if (invert) modules[y, x] = !modules[y, x];
            }
        }
    }

    private static void DrawFormatBits(int size, int mask, bool[,] modules)
    {
        // ECC Level M = 00
        int data = (0b00 << 3) | mask;
        int rem = data;
        for (int i = 0; i < 10; i++)
            rem = (rem << 1) ^ (((rem >> 9) & 1) * 0x537);
        int bits = ((data << 10) | rem) ^ 0x5412;

        // First copy: bits 0..5 -> (8,0)..(8,5); 6 -> (8,7); 7 -> (8,8); 8 -> (7,8); 9..14 -> (5,8)..(0,8)
        for (int i = 0; i <= 5; i++) modules[i, 8] = ((bits >> i) & 1) != 0;
        modules[7, 8] = ((bits >> 6) & 1) != 0;
        modules[8, 8] = ((bits >> 7) & 1) != 0;
        modules[8, 7] = ((bits >> 8) & 1) != 0;
        for (int i = 9; i < 15; i++) modules[8, 14 - i] = ((bits >> i) & 1) != 0;

        // Second copy: bits 0..7 -> (size-1, 8)..(size-8, 8); bits 8..14 -> (8, size-7)..(8, size-1)
        for (int i = 0; i < 8; i++) modules[8, size - 1 - i] = ((bits >> i) & 1) != 0;
        for (int i = 8; i < 15; i++) modules[size - 15 + i, 8] = ((bits >> i) & 1) != 0;
    }

    private static int ComputePenalty(int size, bool[,] m)
    {
        int penalty = 0;

        // Rule 1: 5+ consecutive same-color modules
        for (int y = 0; y < size; y++)
        {
            int runX = 1, runY = 1;
            for (int x = 1; x < size; x++)
            {
                if (m[y, x] == m[y, x - 1]) runX++;
                else { if (runX >= 5) penalty += 3 + (runX - 5); runX = 1; }

                if (m[x, y] == m[x - 1, y]) runY++;
                else { if (runY >= 5) penalty += 3 + (runY - 5); runY = 1; }
            }
            if (runX >= 5) penalty += 3 + (runX - 5);
            if (runY >= 5) penalty += 3 + (runY - 5);
        }

        // Rule 2: 2x2 blocks
        for (int y = 0; y < size - 1; y++)
            for (int x = 0; x < size - 1; x++)
                if (m[y, x] == m[y, x + 1] && m[y, x] == m[y + 1, x] && m[y, x] == m[y + 1, x + 1])
                    penalty += 3;

        // Rule 3: Finder-like 1:1:3:1:1 patterns
        static bool MatchesFinder(Func<int, bool> get, int start, int len)
        {
            if (start < 0 || start + 7 > len) return false;
            bool p = get(start) && !get(start + 1) && get(start + 2) && get(start + 3) && get(start + 4) && !get(start + 5) && get(start + 6);
            if (!p) return false;
            bool left4 = start >= 4 && !get(start - 1) && !get(start - 2) && !get(start - 3) && !get(start - 4);
            bool right4 = start + 11 <= len && !get(start + 7) && !get(start + 8) && !get(start + 9) && !get(start + 10);
            return left4 || right4;
        }
        for (int i = 0; i < size; i++)
        {
            int row = i;
            for (int j = 0; j <= size - 7; j++)
            {
                if (MatchesFinder(k => m[row, k], j, size)) penalty += 40;
                if (MatchesFinder(k => m[k, row], j, size)) penalty += 40;
            }
        }

        // Rule 4: Dark balance
        int darkCount = 0;
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (m[y, x]) darkCount++;
        int total = size * size;
        int k = Math.Abs(darkCount * 20 - total * 10) / total;
        penalty += k * 10;

        return penalty;
    }
}
