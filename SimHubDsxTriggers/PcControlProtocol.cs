using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Net;
using System.Security.Cryptography;
using System.Text;

namespace User.SimHubDsxTriggers
{
    // Called only on the SimHub UDP receiver thread, after the client-IP allowlist check.
    internal sealed class PcControlProtocol
    {
        private readonly Stopwatch _clock = Stopwatch.StartNew();
        private readonly Dictionary<IPEndPoint, Challenge> _pending = new Dictionary<IPEndPoint, Challenge>();

        private sealed class Challenge
        {
            public string Session;
            public long ExpiresAt;
        }

        internal sealed class Request
        {
            public string ChallengeReply;
            public string Command;
            public string Session;
        }

        public static bool IsValidKey(string key)
        {
            return key != null && IsLowerHex(key.ToLowerInvariant(), 32);
        }

        internal static string NewNonce()
        {
            byte[] nonce = new byte[16];
            using (var random = RandomNumberGenerator.Create()) random.GetBytes(nonce);
            return Hex(nonce);
        }

        public Request Receive(byte[] packet, IPEndPoint sender, string key)
        {
            if (packet.Length > 512 || !IsValidKey(key)) return null;
            string[] parts = Encoding.ASCII.GetString(packet).Split('|');
            if (parts.Length < 4 || parts[0] != "pc1" ||
                (parts[2] != "sunshine" && parts[2] != "restart") || !IsLowerHex(parts[3], 32)) return null;

            long now = _clock.ElapsedMilliseconds;
            if (parts[1] == "hello" && parts.Length == 4)
            {
                foreach (var expired in _pending.Where(item => item.Value.ExpiresAt <= now).Select(item => item.Key).ToArray())
                    _pending.Remove(expired);

                if (_pending.Count >= 64 && !_pending.ContainsKey(sender)) return null;
                string session = parts[2] + "|" + parts[3] + "|" + NewNonce();
                _pending[sender] = new Challenge { Session = session, ExpiresAt = now + 10000 };
                return new Request { ChallengeReply = "pc1|challenge|" + session };
            }

            Challenge challenge;
            if (parts[1] != "execute" || parts.Length != 6 || !IsLowerHex(parts[4], 32) || !IsLowerHex(parts[5], 64) ||
                !_pending.TryGetValue(sender, out challenge) || challenge.ExpiresAt <= now) return null;

            string response = parts[2] + "|" + parts[3] + "|" + parts[4];
            if (response != challenge.Session || !ConstantTimeEquals(parts[5], Sign(key, "pc1|execute|" + response)))
                return null;

            _pending.Remove(sender);
            return new Request { Command = parts[2], Session = response };
        }

        public static string Reply(string session, bool accepted, string key)
        {
            string message = "pc1|result|" + session + "|" + (accepted ? "accepted" : "rejected");
            return message + "|" + Sign(key, message);
        }

        private static string Sign(string key, string message)
        {
            using (var hmac = new HMACSHA256(Encoding.ASCII.GetBytes(key.ToLowerInvariant())))
                return Hex(hmac.ComputeHash(Encoding.ASCII.GetBytes(message)));
        }

        private static bool IsLowerHex(string value, int length)
        {
            return value.Length == length && value.All(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
        }

        private static string Hex(byte[] value)
        {
            return BitConverter.ToString(value).Replace("-", "").ToLowerInvariant();
        }

        private static bool ConstantTimeEquals(string a, string b)
        {
            int difference = 0;
            // Both MACs have already been constrained to the same fixed length.
            for (int i = 0; i < a.Length; ++i) difference |= a[i] ^ b[i];
            return difference == 0;
        }
    }
}
