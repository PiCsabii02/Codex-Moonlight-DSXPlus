using System;
using System.Collections.Generic;

namespace User.SimHubDsxTriggers
{
    public sealed class VibrationProfile
    {
        public string Name = "Profile";
        public int RightTriggerMode = 23, RightTriggerStrength = 2, RightTriggerStart = 1, RightTriggerEnd = 8, RightTriggerFrequency = 22;
        public double RightSlipThreshold = 0.75;
        public int LeftTriggerMode = 23, LeftTriggerStrength = 2, LeftTriggerStart = 1, LeftTriggerEnd = 8, LeftTriggerFrequency = 20;
        public double LeftSlipThreshold = 0.15;
        public int ShiftPulseStrength = 1, ShiftPulseDurationMs = 100;
        public bool HapticsEnabled = true;
        public int HapticsWaveform = 0, HapticsIntensity = 40, HapticsFrequency = 140, HapticsDurationMs = 90, HapticsRepeatIntervalMs = 180;

        public VibrationProfile Copy(string name)
        {
            return (VibrationProfile)MemberwiseCloneWithName(name);
        }

        private object MemberwiseCloneWithName(string name)
        {
            var copy = (VibrationProfile)MemberwiseClone();
            copy.Name = name;
            return copy;
        }
    }

    public sealed class SimHubDsxTriggersSettings
    {
        // Intentionally blank: users must provide their own bridge key.
        public const string DefaultRemoteHapticsToken = "";
        public bool Enabled = true;
        public int DsxUdpPort = 6969;
        public int ControllerIndex = 0;
        public bool RemoteHapticsEnabled = false;
        public string RemoteHapticsAddress = "";
        public int RemoteHapticsPort = 6968;
        public string RemoteHapticsToken = DefaultRemoteHapticsToken;
        public string PcControlKey = "";

        // Legacy settings are retained for existing SimHub installations and migrated on load.
        public int RightTriggerMode = 23, RightTriggerStrength = 2, RightTriggerStart = 1, RightTriggerEnd = 8, RightTriggerFrequency = 22;
        public double RightSlipThreshold = 0.75;
        public int LeftTriggerMode = 23, LeftTriggerStrength = 2, LeftTriggerStart = 1, LeftTriggerEnd = 8, LeftTriggerFrequency = 20;
        public double LeftSlipThreshold = 0.15;
        public int ShiftPulseStrength = 1, ShiftPulseDurationMs = 100;
        public bool HapticsEnabled = true;
        public int HapticsWaveform = 0, HapticsIntensity = 40, HapticsFrequency = 140, HapticsDurationMs = 90, HapticsRepeatIntervalMs = 180;

        public List<VibrationProfile> DirectProfiles = new List<VibrationProfile>();
        public List<VibrationProfile> MoonlightProfiles = new List<VibrationProfile>();
        public string SelectedDirectProfile = "Direct - Balanced";
        public string SelectedMoonlightProfile = "Moonlight - Smooth";
        public string DirectDriftProfile = "Direct - Drift Gentle";
        public string MoonlightDriftProfile = "Moonlight - Drift Extra Gentle";
        public bool AutoDriftProfileEnabled = true;
        public double DriftRearSlipThreshold = 0.75;
        public int DriftEnterMs = 1500;
        public int DriftExitMs = 3000;

        public bool RgbLedEnabled = true;
        public bool PlayerLedEnabled = true;
        public int LedBrightness = 96;

        public VibrationProfile GetProfile(bool moonlight, bool drift)
        {
            var profiles = moonlight ? MoonlightProfiles : DirectProfiles;
            string name = drift && AutoDriftProfileEnabled
                ? (moonlight ? MoonlightDriftProfile : DirectDriftProfile)
                : (moonlight ? SelectedMoonlightProfile : SelectedDirectProfile);
            if (profiles != null)
                foreach (var profile in profiles)
                    if (profile != null && string.Equals(profile.Name, name, StringComparison.OrdinalIgnoreCase)) return profile;
            return profiles != null && profiles.Count > 0 ? profiles[0] : CreateDefaultProfile(moonlight, false);
        }

        public void EnsureProfiles()
        {
            if (DirectProfiles == null) DirectProfiles = new List<VibrationProfile>();
            if (MoonlightProfiles == null) MoonlightProfiles = new List<VibrationProfile>();
            if (DirectProfiles.Count == 0)
            {
                var legacy = CreateDefaultProfile(false, false);
                legacy.Name = "Direct - Balanced";
                legacy.RightTriggerMode = RightTriggerMode; legacy.RightTriggerStrength = RightTriggerStrength; legacy.RightTriggerStart = RightTriggerStart; legacy.RightTriggerEnd = RightTriggerEnd; legacy.RightTriggerFrequency = RightTriggerFrequency; legacy.RightSlipThreshold = RightSlipThreshold;
                legacy.LeftTriggerMode = LeftTriggerMode; legacy.LeftTriggerStrength = LeftTriggerStrength; legacy.LeftTriggerStart = LeftTriggerStart; legacy.LeftTriggerEnd = LeftTriggerEnd; legacy.LeftTriggerFrequency = LeftTriggerFrequency; legacy.LeftSlipThreshold = LeftSlipThreshold;
                legacy.ShiftPulseStrength = ShiftPulseStrength; legacy.ShiftPulseDurationMs = ShiftPulseDurationMs;
                legacy.HapticsEnabled = HapticsEnabled; legacy.HapticsWaveform = HapticsWaveform; legacy.HapticsIntensity = HapticsIntensity; legacy.HapticsFrequency = HapticsFrequency; legacy.HapticsDurationMs = HapticsDurationMs; legacy.HapticsRepeatIntervalMs = HapticsRepeatIntervalMs;
                DirectProfiles.Add(legacy);
                DirectProfiles.Add(CreateDefaultProfile(false, true));
            }
            if (MoonlightProfiles.Count == 0)
            {
                MoonlightProfiles.Add(CreateDefaultProfile(true, false));
                MoonlightProfiles.Add(CreateDefaultProfile(true, true));
            }
            if (Find(DirectProfiles, SelectedDirectProfile) == null) SelectedDirectProfile = DirectProfiles[0].Name;
            if (Find(MoonlightProfiles, SelectedMoonlightProfile) == null) SelectedMoonlightProfile = MoonlightProfiles[0].Name;
            if (Find(DirectProfiles, DirectDriftProfile) == null) DirectDriftProfile = DirectProfiles[Math.Min(1, DirectProfiles.Count - 1)].Name;
            if (Find(MoonlightProfiles, MoonlightDriftProfile) == null) MoonlightDriftProfile = MoonlightProfiles[Math.Min(1, MoonlightProfiles.Count - 1)].Name;
        }

        private static VibrationProfile Find(List<VibrationProfile> list, string name)
        {
            if (list == null) return null;
            foreach (var p in list) if (p != null && string.Equals(p.Name, name, StringComparison.OrdinalIgnoreCase)) return p;
            return null;
        }

        public static VibrationProfile CreateDefaultProfile(bool moonlight, bool drift)
        {
            var p = new VibrationProfile();
            if (!moonlight && !drift) { p.Name = "Direct - Balanced"; return p; }
            if (!moonlight)
            {
                p.Name = "Direct - Drift Gentle"; p.RightTriggerStrength = 1; p.RightTriggerStart = 2; p.RightTriggerEnd = 6; p.RightTriggerFrequency = 8; p.RightSlipThreshold = 0.85;
                p.LeftTriggerStrength = 1; p.LeftTriggerFrequency = 10; p.HapticsIntensity = 8; p.HapticsDurationMs = 40; p.HapticsRepeatIntervalMs = 450; p.ShiftPulseStrength = 1;
            }
            else if (!drift)
            {
                p.Name = "Moonlight - Smooth"; p.RightTriggerStrength = 1; p.RightTriggerFrequency = 12; p.RightSlipThreshold = 0.75;
                p.LeftTriggerStrength = 1; p.LeftTriggerFrequency = 12; p.HapticsIntensity = 16; p.HapticsDurationMs = 55; p.HapticsRepeatIntervalMs = 320;
            }
            else
            {
                p.Name = "Moonlight - Drift Extra Gentle"; p.RightTriggerStrength = 1; p.RightTriggerStart = 2; p.RightTriggerEnd = 5; p.RightTriggerFrequency = 6; p.RightSlipThreshold = 0.85;
                p.LeftTriggerStrength = 1; p.LeftTriggerFrequency = 8; p.HapticsIntensity = 6; p.HapticsDurationMs = 35; p.HapticsRepeatIntervalMs = 500; p.ShiftPulseStrength = 1;
            }
            return p;
        }
    }
}
