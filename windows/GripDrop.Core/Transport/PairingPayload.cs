namespace GripDrop.Core.Transport;

using System.Net.NetworkInformation;
using System.Net.Sockets;

public sealed record ParsedPairingPayload(string? Code, string? Ip, int? Port);

/// <summary>
/// Builds and parses GripDrop pairing URIs (gripdrop://pair?c=...&ip=...&p=...)
/// and discovers the local LAN IPv4 address for instant QR pairing.
/// </summary>
public static class PairingPayload
{
    public static string? GetLocalIpv4Address()
    {
        try
        {
            var candidates = NetworkInterface.GetAllNetworkInterfaces()
                .Where(ni =>
                {
                    if (ni.OperationalStatus != OperationalStatus.Up ||
                        ni.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                        ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel)
                        return false;

                    string desc = $"{ni.Name} {ni.Description}";
                    return !desc.Contains("vEthernet", StringComparison.OrdinalIgnoreCase) &&
                           !desc.Contains("WSL", StringComparison.OrdinalIgnoreCase) &&
                           !desc.Contains("VirtualBox", StringComparison.OrdinalIgnoreCase) &&
                           !desc.Contains("VMware", StringComparison.OrdinalIgnoreCase) &&
                           !desc.Contains("Hyper-V", StringComparison.OrdinalIgnoreCase);
                })
                .OrderByDescending(ni => ni.NetworkInterfaceType == NetworkInterfaceType.Wireless80211 ? 2 :
                    ni.NetworkInterfaceType == NetworkInterfaceType.Ethernet ? 1 : 0);

            foreach (var ni in candidates)
            {
                var props = ni.GetIPProperties();
                foreach (var ua in props.UnicastAddresses)
                {
                    if (ua.Address.AddressFamily == AddressFamily.InterNetwork &&
                        !System.Net.IPAddress.IsLoopback(ua.Address))
                    {
                        return ua.Address.ToString();
                    }
                }
            }
        }
        catch { }
        return null;
    }

    public static string BuildPairingUri(string code, string? ip, int port)
    {
        string cleanCode = new string(code.Where(char.IsAsciiDigit).Take(16).ToArray());
        string? cleanIp = string.IsNullOrWhiteSpace(ip) ? null : ip.Trim();
        return cleanIp != null
            ? $"gripdrop://pair?c={cleanCode}&ip={cleanIp}&p={port}"
            : $"gripdrop://pair?c={cleanCode}&p={port}";
    }

    public static ParsedPairingPayload Parse(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw))
            return new ParsedPairingPayload(null, null, null);

        string trimmed = raw.Trim();
        if (trimmed.StartsWith("gripdrop://", StringComparison.OrdinalIgnoreCase) &&
            Uri.TryCreate(trimmed, UriKind.Absolute, out var uri))
        {
            string? code = null;
            string? ip = null;
            int? port = null;

            string query = uri.Query.TrimStart('?');
            foreach (string part in query.Split('&', StringSplitOptions.RemoveEmptyEntries))
            {
                int eq = part.IndexOf('=');
                if (eq <= 0) continue;
                string key = Uri.UnescapeDataString(part[..eq]).ToLowerInvariant();
                string val = Uri.UnescapeDataString(part[(eq + 1)..]);

                switch (key)
                {
                    case "c":
                    case "code":
                        string digits = new string(val.Where(char.IsAsciiDigit).Take(16).ToArray());
                        if (digits.Length > 0) code = digits;
                        break;
                    case "ip":
                        if (!string.IsNullOrWhiteSpace(val)) ip = val.Trim();
                        break;
                    case "p":
                    case "port":
                        if (int.TryParse(val, out int parsedPort)) port = parsedPort;
                        break;
                }
            }

            return new ParsedPairingPayload(code, ip, port);
        }

        string plainDigits = new string(trimmed.Where(char.IsAsciiDigit).ToArray());
        return new ParsedPairingPayload(plainDigits.Length > 0 ? plainDigits : null, null, null);
    }
}
