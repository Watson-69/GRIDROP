namespace GripDrop.Core.Crypto;

using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

/// <summary>
/// Cryptographic primitives matching Node.js (shared/transport/crypto.js) and Android (Crypto.kt):
/// - key = HKDF-SHA256(ikm=16-digit code, salt=SHA256(hostSalt || joinerSalt), info="gripdrop-v1")
/// - AES-256-GCM with 12-byte nonce [4-byte BE role][8-byte BE counter] and 16-byte tag
/// - Wire frame: [4-byte BE length][12-byte nonce][16-byte tag][N-byte ciphertext]
/// </summary>
public static class CryptoService
{
    public static readonly byte[] HkdfInfo = Encoding.UTF8.GetBytes("gripdrop-v1");
    public static readonly byte[] WifiHkdfInfo = Encoding.UTF8.GetBytes("gripdrop-wifi-v1");
    public const int KeyLen = 32;
    public const int NonceLen = 12;
    public const int TagLen = 16;

    public const int RoleHost = 0x01;
    public const int RoleJoiner = 0x02;

    public static byte[] DeriveSessionKey(string code, string hostSalt, string joinerSalt)
    {
        if (string.IsNullOrEmpty(code) || code.Length != 16 || !code.All(char.IsAsciiDigit))
            throw new ArgumentException("Pairing code must be exactly 16 decimal digits", nameof(code));

        byte[] combinedInput = Encoding.UTF8.GetBytes(hostSalt + joinerSalt);
        byte[] salt = SHA256.HashData(combinedInput);
        byte[] ikm = Encoding.UTF8.GetBytes(code);

        // RFC 5869 HKDF-Extract: PRK = HMAC-SHA256(salt, ikm)
        byte[] prk = HMACSHA256.HashData(salt, ikm);

        // HKDF-Expand: T(1) = HMAC-SHA256(PRK, info || 0x01) -> first 32 bytes
        byte[] expandInput = new byte[HkdfInfo.Length + 1];
        Buffer.BlockCopy(HkdfInfo, 0, expandInput, 0, HkdfInfo.Length);
        expandInput[HkdfInfo.Length] = 0x01;

        byte[] full = HMACSHA256.HashData(prk, expandInput);
        return full[..KeyLen];
    }

    public static byte[] DeriveWifiSessionKey(string hostDevId, string joinerDevId, string hostSalt, string joinerSalt)
    {
        byte[] salt = SHA256.HashData(Encoding.UTF8.GetBytes(hostSalt + joinerSalt));
        byte[] ikm = SHA256.HashData(Encoding.UTF8.GetBytes($"gripdrop-wifi:{hostDevId}:{joinerDevId}"));
        byte[] prk = HMACSHA256.HashData(salt, ikm);

        byte[] expandInput = new byte[WifiHkdfInfo.Length + 1];
        Buffer.BlockCopy(WifiHkdfInfo, 0, expandInput, 0, WifiHkdfInfo.Length);
        expandInput[WifiHkdfInfo.Length] = 0x01;

        byte[] full = HMACSHA256.HashData(prk, expandInput);
        return full[..KeyLen];
    }

    public static string ComputeKeyTag(string code)
    {
        if (string.IsNullOrEmpty(code) || code.Length != 16 || !code.All(char.IsAsciiDigit))
            return "";
        byte[] hash = SHA256.HashData(Encoding.UTF8.GetBytes($"gripdrop-key:{code}"));
        return Convert.ToHexString(hash.AsSpan(0, 6)).ToLowerInvariant();
    }

    public static byte[] CreateNonce(int role, long counter)
    {
        byte[] nonce = new byte[NonceLen];
        BinaryPrimitives.WriteInt32BigEndian(nonce.AsSpan(0, 4), role);
        BinaryPrimitives.WriteInt64BigEndian(nonce.AsSpan(4, 8), counter);
        return nonce;
    }

    public static byte[] PackEncryptedFrame(byte[] plaintext, byte[] key, int role, long counter)
    {
        if (key.Length != KeyLen) throw new ArgumentException("Key must be 32 bytes", nameof(key));

        byte[] nonce = CreateNonce(role, counter);
        byte[] ciphertext = new byte[plaintext.Length];
        byte[] tag = new byte[TagLen];

        using (var aes = new AesGcm(key, TagLen))
        {
            aes.Encrypt(nonce, plaintext, ciphertext, tag);
        }

        int payloadLen = NonceLen + TagLen + ciphertext.Length;
        byte[] frame = new byte[4 + payloadLen];
        BinaryPrimitives.WriteInt32BigEndian(frame.AsSpan(0, 4), payloadLen);
        Buffer.BlockCopy(nonce, 0, frame, 4, NonceLen);
        Buffer.BlockCopy(tag, 0, frame, 4 + NonceLen, TagLen);
        Buffer.BlockCopy(ciphertext, 0, frame, 4 + NonceLen + TagLen, ciphertext.Length);
        return frame;
    }

    public static byte[] UnpackEncryptedFrame(ReadOnlySpan<byte> framePayload, byte[] key)
    {
        if (framePayload.Length < NonceLen + TagLen)
            throw new InvalidOperationException("Frame payload too short for AES-GCM headers");
        if (key.Length != KeyLen)
            throw new ArgumentException("Key must be 32 bytes", nameof(key));

        var nonce = framePayload[..NonceLen];
        var tag = framePayload.Slice(NonceLen, TagLen);
        var ciphertext = framePayload[(NonceLen + TagLen)..];
        byte[] plaintext = new byte[ciphertext.Length];

        using var aes = new AesGcm(key, TagLen);
        aes.Decrypt(nonce, ciphertext, tag, plaintext);
        return plaintext;
    }

    public static byte[] PackPlainFrame(byte[] jsonUtf8)
    {
        byte[] frame = new byte[4 + jsonUtf8.Length];
        BinaryPrimitives.WriteInt32BigEndian(frame.AsSpan(0, 4), jsonUtf8.Length);
        Buffer.BlockCopy(jsonUtf8, 0, frame, 4, jsonUtf8.Length);
        return frame;
    }

    public static string GenerateCode()
    {
        var chars = new char[16];
        for (int i = 0; i < 16; i++)
        {
            chars[i] = (char)('0' + RandomNumberGenerator.GetInt32(0, 10));
        }
        return new string(chars);
    }

    public static string GenerateSalt()
    {
        byte[] bytes = RandomNumberGenerator.GetBytes(32);
        return Convert.ToHexString(bytes).ToLowerInvariant();
    }
}
