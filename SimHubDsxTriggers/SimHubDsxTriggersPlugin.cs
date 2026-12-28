using GameReaderCommon;
using SimHub.Plugins;
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows.Controls;
using System.Windows.Media;

namespace User.SimHubDsxTriggers
{
    [PluginName("SimHub DSX Triggers")]
    [PluginDescription("Maps Forza Horizon telemetry to DualSense triggers, LEDs and haptics through DSX.")]
    [PluginAuthor("Codex")]
    public sealed class SimHubDsxTriggersPlugin : IPlugin, IDataPlugin, IWPFSettingsV2
    {
        private const int InstructionTriggerUpdate = 1;
        private const int InstructionRgbUpdate = 2;
        private const int InstructionPlayerLedNewRevision = 6;
        private const int InstructionHaptics = 10;
        private const int TriggerLeft = 1;
        private const int TriggerRight = 2;
        private const int TriggerOff = 20;
        private const int TestAmplitude = 8;
        private const int TestFrequency = 20;
        private const int MinimumSendIntervalMs = 35;
        private const int DefaultShiftPulseStrength = 1;
        private const int DefaultShiftPulseDurationMs = 100;

        private UdpClient _udp;
        private UdpClient _sleepCommandUdp;
        private Thread _sleepCommandThread;
        private volatile bool _sleepCommandStopping;
        private const int SleepCommandPort = 6970;
        private readonly PcControlProtocol _pcControl = new PcControlProtocol();
        private string _lastLeftInstruction;
        private string _lastRightInstruction;
        private string _lastRgbInstruction;
        private string _lastPlayerLedInstruction;
        private int _remoteSequence;
        private DateTime _lastSendUtc = DateTime.MinValue;
        private DateTime _lastHapticsUtc = DateTime.MinValue;
        private DateTime _lastRemoteHapticsUtc = DateTime.MinValue;
        private string _lastRemoteSignature;
        private DateTime _lastStatusUpdateUtc = DateTime.MinValue;
        private DateTime _gearChangedUtc = DateTime.MinValue;
        private DateTime _driftCandidateSinceUtc = DateTime.MinValue;
        private DateTime _driftLastCandidateUtc = DateTime.MinValue;
        private bool _driftMode;
        private bool _wasDriving;
        private bool _testMode;
        private volatile bool _directTriggerTestActive;
        private string _lastGear;
        private volatile string _telemetryStatus = "Waiting for SimHub game data.";
        private volatile string _lastUdpResult = "No DSX packet sent yet.";
        private volatile string _lastRemoteResult = "Remote bridge has not sent a packet yet.";

        public PluginManager PluginManager { get; set; }
        public ImageSource PictureIcon { get { return null; } }
        public string LeftMenuTitle { get { return "DSX Triggers"; } }
        public SimHubDsxTriggersSettings Settings { get; private set; }

        public void Init(PluginManager pluginManager)
        {
            PluginManager = pluginManager;
            Settings = this.ReadCommonSettings<SimHubDsxTriggersSettings>("GeneralSettings", () => new SimHubDsxTriggersSettings());
            Settings.EnsureProfiles();
            _udp = new UdpClient();
            try
            {
                _sleepCommandUdp = new UdpClient(SleepCommandPort);
                _sleepCommandThread = new Thread(ListenForSleepCommands) { IsBackground = true, Name = "Moonlight-PC-Sleep-Bridge" };
                _sleepCommandThread.Start();
            }
            catch (Exception ex)
            {
                _lastRemoteResult = "PC sleep bridge could not listen on UDP " + SleepCommandPort + ": " + ex.GetType().Name;
            }
        }

        public void DataUpdate(PluginManager pluginManager, ref GameData data)
        {
            try
            {
                PollDsxResponses();
                if (_directTriggerTestActive)
                    return;
                if (_testMode)
                {
                    UpdateTelemetryStatus("Manual trigger test active; telemetry mapping is paused.");
                    return;
                }

                string gameName = data.GameName ?? "(empty)";
                bool fh6 = IsForzaHorizon6(gameName);
                bool hasData = data.NewData != null;
                bool gameRunning = data.GameRunning;
                double rawThrottle = hasData ? data.NewData.Throttle : 0;
                double rawBrake = hasData ? data.NewData.Brake : 0;
                double rawRpm = hasData ? data.NewData.Rpms : 0;
                double rawMaxRpm = hasData ? data.NewData.MaxRpm : 0;
                double throttle = NormalizePedal(rawThrottle);
                double brake = NormalizePedal(rawBrake);
                double rpm = rawMaxRpm > 0 ? Clamp01(rawRpm / rawMaxRpm) : 0;
                GameReaderCommon.Feedback.FeedbackData feedback = hasData ? data.NewData.FeedbackData : null;
                double flSlip = feedback == null ? 0 : feedback.FrontLeftWheelSlip;
                double frSlip = feedback == null ? 0 : feedback.FrontRightWheelSlip;
                double rlSlip = feedback == null ? 0 : feedback.RearLeftWheelSlip;
                double rrSlip = feedback == null ? 0 : feedback.RearRightWheelSlip;
                int absActive = feedback == null ? 0 : feedback.ABSActive;
                string gear = feedback == null ? (hasData ? data.NewData.Gear : null) : feedback.Gear.ToString(CultureInfo.InvariantCulture);
                bool enabled = Settings != null && Settings.Enabled;
                bool driving = enabled && fh6 && gameRunning && hasData;

                if (!driving)
                {
                    if (_wasDriving)
                        SendOff();
                    _wasDriving = false;
                    _lastGear = null;
                    string reason = !enabled ? "Effects disabled" :
                        !fh6 ? "GameName did not match FH6" :
                        !gameRunning ? "GameRunning is false" :
                        "No new data frame";
                    UpdateTelemetryStatus(FormatTelemetryStatus(reason, gameName, gameRunning, hasData,
                        throttle, brake, rpm, flSlip, frSlip, rlSlip, rrSlip, absActive, gear, 0, 0, false));
                    return;
                }

                _wasDriving = true;
                if (!string.IsNullOrEmpty(gear))
                {
                    if (!string.IsNullOrEmpty(_lastGear) && !string.Equals(gear, _lastGear, StringComparison.Ordinal))
                        _gearChangedUtc = DateTime.UtcNow;
                    _lastGear = gear;
                }

                double wheelspin = Math.Max(Math.Max(flSlip, frSlip), Math.Max(rlSlip, rrSlip));
                double brakingSlip = Math.Max(Math.Max(Math.Abs(flSlip), Math.Abs(frSlip)),
                    Math.Max(Math.Abs(rlSlip), Math.Abs(rrSlip)));
                UpdateDriftDetection(throttle, brake, flSlip, frSlip, rlSlip, rrSlip);
                DateTime now = DateTime.UtcNow;
                var directProfile = Settings.GetProfile(false, _driftMode);
                var moonlightProfile = Settings.GetProfile(true, _driftMode);
                bool directShift = now < _gearChangedUtc.AddMilliseconds(Clamp(directProfile.ShiftPulseDurationMs, 50, 250));
                bool moonlightShift = now < _gearChangedUtc.AddMilliseconds(Clamp(moonlightProfile.ShiftPulseDurationMs, 50, 250));
                var direct = CalculateFrame(directProfile, throttle, brake, wheelspin, brakingSlip, absActive, directShift);
                var moonlight = CalculateFrame(moonlightProfile, throttle, brake, wheelspin, brakingSlip, absActive, moonlightShift);

                SendTelemetryEffects(direct, moonlight, rpm);
                UpdateTelemetryStatus(FormatTelemetryStatus("ACTIVE", gameName, gameRunning, hasData,
                    throttle, brake, rpm, flSlip, frSlip, rlSlip, rrSlip, absActive, gear,
                    direct.LeftAmplitude, direct.RightAmplitude, direct.HapticsActive) +
                    "\nDrift profile=" + (_driftMode ? "ON" : "off"));
            }
            catch (Exception ex)
            {
                UpdateTelemetryStatus("Plugin error: " + ex.GetType().Name + ": " + ex.Message);
            }
        }

        public Control GetWPFSettingsControl(PluginManager pluginManager)
        {
            return new SimHubDsxTriggersSettingsControl(Settings, SetTestMode, () => _testMode,
                () => _telemetryStatus, TestHaptics, TestDirectTriggerVibration);
        }

        public void End(PluginManager pluginManager)
        {
            _sleepCommandStopping = true;
            if (_sleepCommandUdp != null)
            {
                _sleepCommandUdp.Close();
                _sleepCommandUdp = null;
            }
            try { SendOff(); } catch { }
            if (_udp != null)
            {
                _udp.Dispose();
                _udp = null;
            }
            if (Settings != null)
                this.SaveCommonSettings("GeneralSettings", Settings);
        }

        private void ListenForSleepCommands()
        {
            while (!_sleepCommandStopping)
            {
                try
                {
                    IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                    byte[] bytes = _sleepCommandUdp.Receive(ref remote);
                    string json = Encoding.UTF8.GetString(bytes);
                    if (json.StartsWith("pc1|", StringComparison.Ordinal))
                    {
                        if (IsAllowedSleepClient(remote.Address)) HandlePcControl(bytes, remote);
                        continue;
                    }
                    string type = ReadJsonString(json, "type");
                    string token = ReadJsonString(json, "token");
                    string configuredToken = Settings == null ? "" : (Settings.RemoteHapticsToken ?? "").Trim();
                    if (!string.Equals(type, "moonlight-sleep", StringComparison.Ordinal) ||
                        configuredToken.Length < 8 || !string.Equals(token, configuredToken, StringComparison.Ordinal) ||
                        !IsAllowedSleepClient(remote.Address))
                    {
                        _lastRemoteResult = "Ignored an unauthenticated or unapproved PC sleep request.";
                        continue;
                    }

                    _lastRemoteResult = "Authenticated PC sleep request received.";
                    Thread.Sleep(150);
                    if (!SetSuspendState(false, false, false))
                        _lastRemoteResult = "Windows rejected the sleep request (error " + Marshal.GetLastWin32Error() + ").";
                }
                catch (ObjectDisposedException) { return; }
                catch (SocketException) { if (_sleepCommandStopping) return; }
                catch (Exception ex) { _lastRemoteResult = "PC sleep request failed: " + ex.GetType().Name; }
            }
        }

        private void HandlePcControl(byte[] bytes, IPEndPoint remote)
        {
            string key = (Settings.PcControlKey ?? "").Trim();
            PcControlProtocol.Request request = _pcControl.Receive(bytes, remote, key);
            if (request == null) return;

            if (request.ChallengeReply != null)
            {
                SendPcControlReply(request.ChallengeReply, remote);
                return;
            }

            if (request.Command == "restart")
            {
                // Acknowledge receipt before asking Windows to restart. Do not force apps closed.
                SendPcControlReply(PcControlProtocol.Reply(request.Session, true, key), remote);
                ThreadPool.QueueUserWorkItem(_ =>
                {
                    int exitCode = RunSystemCommand("shutdown.exe", "/r /t 0");
                    _lastRemoteResult = exitCode == 0 ? "Windows accepted the restart request." :
                        "Windows rejected the restart request (exit code " + exitCode + ").";
                });
                return;
            }

            int sunshineResult = RunSystemCommand("sc.exe", "start SunshineService");
            bool started = sunshineResult == 0 || sunshineResult == 1056; // ERROR_SERVICE_ALREADY_RUNNING
            _lastRemoteResult = started ? "Windows accepted the Sunshine service start." :
                "Could not start SunshineService (exit code " + sunshineResult + ").";
            SendPcControlReply(PcControlProtocol.Reply(request.Session, started, key), remote);
        }

        private void SendPcControlReply(string message, IPEndPoint remote)
        {
            byte[] data = Encoding.ASCII.GetBytes(message);
            _sleepCommandUdp.Send(data, data.Length, remote);
        }

        private static int RunSystemCommand(string executable, string arguments)
        {
            try
            {
                var start = new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, executable), arguments)
                {
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                using (var process = Process.Start(start))
                    return process != null && process.WaitForExit(4500) ? process.ExitCode : -1;
            }
            catch (System.ComponentModel.Win32Exception e) { return e.NativeErrorCode; }
            catch (InvalidOperationException) { return -1; }
        }

        private bool IsAllowedSleepClient(IPAddress address)
        {
            if (Settings == null) return false;
            string[] allowed = (Settings.RemoteHapticsAddress ?? "").Split(new[] { ',', ';', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
            foreach (string value in allowed)
            {
                IPAddress candidate;
                if (IPAddress.TryParse(value.Trim(), out candidate) && candidate.Equals(address)) return true;
            }
            return false;
        }

        private static string ReadJsonString(string json, string key)
        {
            string marker = "\"" + key + "\":\"";
            int start = json.IndexOf(marker, StringComparison.Ordinal);
            if (start < 0) return "";
            start += marker.Length;
            int end = json.IndexOf('"', start);
            return end < 0 ? "" : json.Substring(start, end - start);
        }

        [DllImport("powrprof.dll", SetLastError = true)]
        [return: MarshalAs(UnmanagedType.Bool)]
        private static extern bool SetSuspendState(bool hibernate, bool forceCritical, bool disableWakeEvent);

        private sealed class EffectFrame
        {
            public VibrationProfile Profile;
            public int LeftAmplitude, LeftFrequency, RightAmplitude, RightFrequency;
            public bool HapticsActive;
        }

        private EffectFrame CalculateFrame(VibrationProfile profile, double throttle, double brake,
            double wheelspin, double brakingSlip, int absActive, bool shiftPulse)
        {
            double rt = GetThreshold(profile.RightSlipThreshold, 0.75);
            double lt = GetThreshold(profile.LeftSlipThreshold, 0.15);
            bool spin = throttle >= 0.05 && wheelspin >= rt;
            bool slip = brake >= 0.05 && brakingSlip >= lt;
            bool abs = brake >= 0.05 && absActive != 0;
            int right = spin ? GetAmplitude(wheelspin, rt, profile.RightTriggerStrength) : 0;
            if (shiftPulse) right = Math.Min(8, right + Clamp(profile.ShiftPulseStrength, 1, 3));
            int left = (slip || abs) ? (abs ? Clamp(profile.LeftTriggerStrength, 1, 8) : GetAmplitude(brakingSlip, lt, profile.LeftTriggerStrength)) : 0;
            return new EffectFrame { Profile = profile, LeftAmplitude = left, LeftFrequency = Clamp(profile.LeftTriggerFrequency, 1, 40),
                RightAmplitude = right, RightFrequency = Clamp(profile.RightTriggerFrequency, 1, 40), HapticsActive = spin || slip || abs || shiftPulse };
        }

        private void UpdateDriftDetection(double throttle, double brake, double fl, double fr, double rl, double rr)
        {
            if (Settings == null || !Settings.AutoDriftProfileEnabled) { _driftMode = false; _driftCandidateSinceUtc = DateTime.MinValue; return; }
            DateTime now = DateTime.UtcNow;
            double rear = Math.Max(Math.Abs(rl), Math.Abs(rr));
            double front = Math.Max(Math.Abs(fl), Math.Abs(fr));
            bool candidate = throttle >= 0.15 && brake < 0.5 && rear >= GetThreshold(Settings.DriftRearSlipThreshold, 0.75) && rear > front * 1.15;
            if (candidate)
            {
                _driftLastCandidateUtc = now;
                if (_driftCandidateSinceUtc == DateTime.MinValue) _driftCandidateSinceUtc = now;
                if ((now - _driftCandidateSinceUtc).TotalMilliseconds >= Clamp(Settings.DriftEnterMs, 250, 10000)) _driftMode = true;
            }
            else
            {
                _driftCandidateSinceUtc = DateTime.MinValue;
                if (_driftMode && (now - _driftLastCandidateUtc).TotalMilliseconds >= Clamp(Settings.DriftExitMs, 500, 15000)) _driftMode = false;
            }
        }

        private void SendTelemetryEffects(EffectFrame direct, EffectFrame moonlight, double rpm)
        {
            DateTime now = DateTime.UtcNow;
            var p = direct.Profile;
            string left = TriggerInstruction(TriggerLeft, p.LeftTriggerMode, direct.LeftAmplitude,
                direct.LeftFrequency, p.LeftTriggerStart, p.LeftTriggerEnd);
            string right = TriggerInstruction(TriggerRight, p.RightTriggerMode, direct.RightAmplitude,
                direct.RightFrequency, p.RightTriggerStart, p.RightTriggerEnd);
            string rgb = Settings.RgbLedEnabled ? RgbInstruction(rpm) : RgbOffInstruction();
            string playerLed = Settings.PlayerLedEnabled ? PlayerLedInstruction(rpm) : PlayerLedOffInstruction();
            bool hapticDue = p.HapticsEnabled && direct.HapticsActive &&
                (now - _lastHapticsUtc).TotalMilliseconds >= Math.Max(70, Math.Min(1000, p.HapticsRepeatIntervalMs));
            var rp = moonlight.Profile;
            bool remoteHapticDue = rp.HapticsEnabled && moonlight.HapticsActive &&
                (now - _lastRemoteHapticsUtc).TotalMilliseconds >= Math.Max(70, Math.Min(1000, rp.HapticsRepeatIntervalMs));

            var instructions = new List<string>();
            bool leftChanged = left != _lastLeftInstruction;
            bool rightChanged = right != _lastRightInstruction;
            bool rgbChanged = rgb != _lastRgbInstruction;
            bool playerLedChanged = playerLed != _lastPlayerLedInstruction;
            if (leftChanged) instructions.Add(left);
            if (rightChanged) instructions.Add(right);
            if (rgbChanged) instructions.Add(rgb);
            if (playerLedChanged) instructions.Add(playerLed);
            if (hapticDue) instructions.Add(HapticsInstruction(p));

            string remoteSignature = rp.Name + ":" + moonlight.LeftAmplitude + ":" + moonlight.LeftFrequency + ":" + moonlight.RightAmplitude + ":" + moonlight.RightFrequency + ":" + rp.LeftTriggerMode + ":" + rp.RightTriggerMode + ":" + rp.LeftTriggerStart + ":" + rp.LeftTriggerEnd + ":" + rp.RightTriggerStart + ":" + rp.RightTriggerEnd + ":" + rp.HapticsIntensity + ":" + _driftMode;
            if (leftChanged || rightChanged || remoteHapticDue || remoteSignature != _lastRemoteSignature)
                SendRemoteState(moonlight.LeftAmplitude, moonlight.LeftFrequency, moonlight.RightAmplitude, moonlight.RightFrequency, remoteHapticDue, false, rp);
            if (remoteHapticDue) _lastRemoteHapticsUtc = now;
            _lastRemoteSignature = remoteSignature;

            if (instructions.Count == 0 || (now - _lastSendUtc).TotalMilliseconds < MinimumSendIntervalMs)
                return;

            if (!SendPacket("[" + string.Join(",", instructions.ToArray()) + "]"))
                return;
            if (leftChanged) _lastLeftInstruction = left;
            if (rightChanged) _lastRightInstruction = right;
            if (rgbChanged) _lastRgbInstruction = rgb;
            if (playerLedChanged) _lastPlayerLedInstruction = playerLed;
            if (hapticDue) _lastHapticsUtc = now;
            _lastSendUtc = now;
        }

        private void SetTestMode(bool enabled)
        {
            if (enabled == _testMode) return;
            _testMode = enabled;
            _lastLeftInstruction = null;
            _lastRightInstruction = null;
            _wasDriving = false;
            if (enabled)
                SendVibrationTest();
            else
                SendOff();
        }

        private void SendVibrationTest()
        {
            string left = TriggerInstruction(TriggerLeft, 23, TestAmplitude, TestFrequency, 1, 8);
            string right = TriggerInstruction(TriggerRight, 23, TestAmplitude, TestFrequency, 1, 8);
            SendRemoteState(TestAmplitude, TestFrequency, TestAmplitude, TestFrequency, false, false, Settings.GetProfile(true, false));
            if (SendPacket("[" + left + "," + right + "]"))
            {
                _lastLeftInstruction = left;
                _lastRightInstruction = right;
                _lastSendUtc = DateTime.UtcNow;
                _telemetryStatus = "Trigger vibration test active.\n" + _lastUdpResult + "\n" + _lastRemoteResult;
            }
        }

        private void TestHaptics()
        {
            if (Settings == null || !Settings.GetProfile(false, false).HapticsEnabled)
            {
                UpdateTelemetryStatus("Haptics test not sent: enable Haptics output first.");
                return;
            }
            // The local DSX Mod System and the wireless bridge are independent
            // destinations. A missing DSX process must not suppress the remote test.
            var local = Settings.GetProfile(false, false);
            var remote = Settings.GetProfile(true, false);
            SendRemoteState(0, 0, 0, 0, remote.HapticsEnabled, false, remote);
            if (SendPacket("[" + HapticsInstruction(local) + "]"))
            {
                _lastHapticsUtc = DateTime.UtcNow;
                _telemetryStatus = "Haptics test pulse sent.\n" + _lastUdpResult + "\n" + _lastRemoteResult;
            }
        }

        private void TestDirectTriggerVibration()
        {
            if (Settings == null) return;
            if (_directTriggerTestActive) return;
            _directTriggerTestActive = true;
            int amplitude = TestAmplitude;
            int frequency = 30;
            string left = TriggerInstruction(TriggerLeft, 23, amplitude, frequency, 0, 8);
            string right = TriggerInstruction(TriggerRight, 23, amplitude, frequency, 0, 8);
            SendPacket("[" + left + "," + right + "]");
            _telemetryStatus = "Direct DSX trigger-vibration test sent (amplitude " + amplitude + ", frequency " + frequency + ").";
            ThreadPool.QueueUserWorkItem(_ =>
            {
                Thread.Sleep(700);
                SendPacket("[" + OffInstruction(TriggerLeft) + "," + OffInstruction(TriggerRight) + "]");
                _lastLeftInstruction = null;
                _lastRightInstruction = null;
                _directTriggerTestActive = false;
                _telemetryStatus = "Direct DSX trigger-vibration test ended.";
            });
        }

        private void SendOff()
        {
            if (_udp == null || Settings == null) return;
            string left = OffInstruction(TriggerLeft);
            string right = OffInstruction(TriggerRight);
            string hapticsOff = "{\"type\":" + InstructionHaptics.ToString(CultureInfo.InvariantCulture) +
                ",\"parameters\":[" + Settings.ControllerIndex.ToString(CultureInfo.InvariantCulture) + ",0]}";
            string rgbOff = RgbOffInstruction();
            string playerLedOff = PlayerLedOffInstruction();
            SendRemoteState(0, 0, 0, 0, false, true, Settings.GetProfile(true, false));
            SendPacket("[" + left + "," + right + "," + hapticsOff + "," + rgbOff + "," + playerLedOff + "]");
            _lastLeftInstruction = left;
            _lastRightInstruction = right;
            _lastRgbInstruction = rgbOff;
            _lastPlayerLedInstruction = playerLedOff;
            _lastSendUtc = DateTime.UtcNow;
        }

        private string TriggerInstruction(int trigger, int mode, int strength, int frequency, int start, int end)
        {
            if (strength <= 0 || mode == TriggerOff)
                return OffInstruction(trigger);

            mode = NormalizeTriggerMode(mode);
            int max = Clamp(strength, 1, 8);
            start = Clamp(start, 0, 9);
            end = Clamp(end, start, 9);
            frequency = Clamp(frequency, 1, 40);
            var p = new List<int> { Settings.ControllerIndex, trigger, mode };

            if (mode == 21) // FEEDBACK: start position, resistance.
            {
                p.Add(Math.Max(1, start)); p.Add(max);
            }
            else if (mode == 22) // WEAPON: start, end, resistance.
            {
                start = Clamp(start, 2, 7);
                end = Clamp(end, Math.Max(3, start + 1), 8);
                p.Add(start); p.Add(end); p.Add(max);
            }
            else if (mode == 23) // VIBRATION: start, amplitude, frequency.
            {
                p.Add(Math.Max(1, start)); p.Add(max); p.Add(frequency);
            }
            else if (mode == 24) // SLOPE_FEEDBACK: start/end and the two resistance levels.
            {
                start = Clamp(start, 1, 8);
                end = Clamp(end, Math.Max(2, start + 1), 9);
                p.Add(start); p.Add(end); p.Add(max); p.Add(Math.Max(1, max / 2));
            }
            else if (mode == 25) // Ten feedback regions.
            {
                for (int i = 0; i < 10; i++) p.Add(max);
            }
            else if (mode == 26) // Frequency followed by ten vibration regions.
            {
                p.Add(frequency);
                for (int i = 0; i < 10; i++) p.Add(max);
            }
            else
            {
                p.Add(Math.Max(1, start)); p.Add(max); p.Add(frequency);
            }

            return InstructionJson(InstructionTriggerUpdate, p.ToArray());
        }

        private string OffInstruction(int trigger)
        {
            return InstructionJson(InstructionTriggerUpdate, Settings.ControllerIndex, trigger, TriggerOff);
        }

        private string RgbInstruction(double rpm)
        {
            double level = Clamp01(rpm);
            int red;
            int green;
            if (level < 0.5)
            {
                red = (int)Math.Round(level * 510);
                green = 255;
            }
            else
            {
                red = 255;
                green = (int)Math.Round((1.0 - level) * 510);
            }
            int brightness = Clamp(Settings.LedBrightness, 0, 255);
            return InstructionJson(InstructionRgbUpdate, Settings.ControllerIndex, Clamp(red, 0, 255),
                Clamp(green, 0, 255), 0, brightness);
        }

        private string PlayerLedInstruction(double rpm)
        {
            int led = rpm < 0.55 ? 0 : rpm < 0.68 ? 1 : rpm < 0.80 ? 2 : rpm < 0.91 ? 3 : 4;
            return InstructionJson(InstructionPlayerLedNewRevision, Settings.ControllerIndex, led);
        }

        private string RgbOffInstruction()
        {
            return InstructionJson(InstructionRgbUpdate, Settings.ControllerIndex, 0, 0, 0, 0);
        }

        private string PlayerLedOffInstruction()
        {
            return InstructionJson(InstructionPlayerLedNewRevision, Settings.ControllerIndex, 5);
        }

        private string HapticsInstruction(VibrationProfile profile)
        {
            int waveform = Clamp(profile.HapticsWaveform, 0, 5);
            int frequency = Clamp(profile.HapticsFrequency, 20, 500);
            int intensity = Clamp(profile.HapticsIntensity, 0, 255);
            int duration = Clamp(profile.HapticsDurationMs, 1, 5000);
            return InstructionJson(InstructionHaptics, Settings.ControllerIndex, 1, waveform, frequency, intensity, duration);
        }

        private static string InstructionJson(int type, params int[] parameters)
        {
            var sb = new StringBuilder();
            sb.Append("{\"type\":").Append(type.ToString(CultureInfo.InvariantCulture)).Append(",\"parameters\":[");
            for (int i = 0; i < parameters.Length; i++)
            {
                if (i > 0) sb.Append(',');
                sb.Append(parameters[i].ToString(CultureInfo.InvariantCulture));
            }
            sb.Append("]}");
            return sb.ToString();
        }

        private bool SendPacket(string instructions)
        {
            if (_udp == null || Settings == null) return false;
            int port = Clamp(Settings.DsxUdpPort, 1, 65535);
            string json = "{\"instructions\":" + instructions +
                ",\"Diagnostics\":true,\"ModId\":\"simhub-dsx-triggers\"}";
            byte[] payload = Encoding.ASCII.GetBytes(json);
            int sent = _udp.Send(payload, payload.Length, new IPEndPoint(IPAddress.Loopback, port));
            _lastUdpResult = "Sent " + sent.ToString(CultureInfo.InvariantCulture) +
                " bytes to 127.0.0.1:" + port.ToString(CultureInfo.InvariantCulture);
            return true;
        }

        private void SendRemoteState(int leftAmplitude, int leftFrequency, int rightAmplitude,
            int rightFrequency, bool pulse, bool stop, VibrationProfile profile)
        {
            if (_udp == null || Settings == null)
                return;
            if (!Settings.RemoteHapticsEnabled)
            {
                _lastRemoteResult = "Remote bridge is disabled in SimHub settings.";
                return;
            }

            string host = (Settings.RemoteHapticsAddress ?? "").Trim();
            string token = (Settings.RemoteHapticsToken ?? "").Trim();
            if (host.Length == 0)
            {
                _lastRemoteResult = "Remote bridge has no client IP address.";
                return;
            }
            if (token.Length < 8)
            {
                _lastRemoteResult = "Remote bridge key must be at least 8 characters.";
                return;
            }

            string[] targets = host.Split(new[] { ',', ';', '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
            var uniqueTargets = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            int sentCount = 0;
            int invalidCount = 0;
            int failedCount = 0;
            foreach (string target in targets)
            {
                string candidate = target.Trim();
                IPAddress address;
                if (!IPAddress.TryParse(candidate, out address))
                {
                    invalidCount++;
                    continue;
                }
                if (!uniqueTargets.Add(address.ToString())) continue;

                try
                {
                    byte[] payload = BuildRemotePayload(leftAmplitude, leftFrequency, rightAmplitude,
                        rightFrequency, pulse, stop, token, profile);
                    _udp.Send(payload, payload.Length,
                        new IPEndPoint(address, Clamp(Settings.RemoteHapticsPort, 1, 65535)));
                    sentCount++;
                }
                catch (Exception ex)
                {
                    failedCount++;
                    _lastRemoteResult = "Remote bridge send failed: " + ex.GetType().Name;
                }
            }

            if (sentCount > 0)
                _lastRemoteResult = "Remote bridge datagram sent to " + sentCount.ToString(CultureInfo.InvariantCulture) +
                    " client(s)." + (invalidCount > 0 ? " Ignored " + invalidCount.ToString(CultureInfo.InvariantCulture) + " invalid address(es)." : "") +
                    (failedCount > 0 ? " Failed for " + failedCount.ToString(CultureInfo.InvariantCulture) + " address(es)." : "");
            else if (invalidCount > 0)
                _lastRemoteResult = "No valid remote client IP address was configured.";
            else if (sentCount == 0)
                _lastRemoteResult = "Remote bridge did not find any client IP addresses.";

            if (pulse || stop)
                _telemetryStatus = "Remote bridge: " + _lastRemoteResult;

            return;
        }

        private byte[] BuildRemotePayload(int leftAmplitude, int leftFrequency, int rightAmplitude,
            int rightFrequency, bool pulse, bool stop, string token, VibrationProfile profile)
        {

            int leftMode = stop || leftAmplitude <= 0 ? TriggerOff : NormalizeTriggerMode(profile.LeftTriggerMode);
            int rightMode = stop || rightAmplitude <= 0 ? TriggerOff : NormalizeTriggerMode(profile.RightTriggerMode);
            int leftStart = Clamp(profile.LeftTriggerStart, 1, 9);
            int leftEnd = Clamp(profile.LeftTriggerEnd, leftStart, 9);
            int rightStart = Clamp(profile.RightTriggerStart, 1, 9);
            int rightEnd = Clamp(profile.RightTriggerEnd, rightStart, 9);
            int hapticIntensity = pulse ? Clamp(profile.HapticsIntensity, 0, 255) : 0;
            int hapticDuration = pulse ? Clamp(profile.HapticsDurationMs, 1, 5000) : 0;
            int sequence = System.Threading.Interlocked.Increment(ref _remoteSequence);

            string json = "{\"type\":\"simhub-dsx-state\",\"version\":1,\"seq\":" + sequence.ToString(CultureInfo.InvariantCulture) +
                ",\"token\":\"" + EscapeJson(token) + "\",\"stop\":" + (stop ? "true" : "false") +
                ",\"left\":{\"mode\":" + leftMode.ToString(CultureInfo.InvariantCulture) +
                ",\"amplitude\":" + Clamp(leftAmplitude, 0, 8).ToString(CultureInfo.InvariantCulture) +
                ",\"frequency\":" + Clamp(leftFrequency, 0, 500).ToString(CultureInfo.InvariantCulture) +
                ",\"start\":" + leftStart.ToString(CultureInfo.InvariantCulture) +
                ",\"end\":" + leftEnd.ToString(CultureInfo.InvariantCulture) + "}" +
                ",\"right\":{\"mode\":" + rightMode.ToString(CultureInfo.InvariantCulture) +
                ",\"amplitude\":" + Clamp(rightAmplitude, 0, 8).ToString(CultureInfo.InvariantCulture) +
                ",\"frequency\":" + Clamp(rightFrequency, 0, 500).ToString(CultureInfo.InvariantCulture) +
                ",\"start\":" + rightStart.ToString(CultureInfo.InvariantCulture) +
                ",\"end\":" + rightEnd.ToString(CultureInfo.InvariantCulture) + "}" +
                ",\"haptics\":{\"active\":" + (pulse ? "true" : "false") +
                ",\"waveform\":" + Clamp(profile.HapticsWaveform, 0, 5).ToString(CultureInfo.InvariantCulture) +
                ",\"frequency\":" + Clamp(profile.HapticsFrequency, 20, 500).ToString(CultureInfo.InvariantCulture) +
                ",\"intensity\":" + hapticIntensity.ToString(CultureInfo.InvariantCulture) +
                ",\"durationMs\":" + hapticDuration.ToString(CultureInfo.InvariantCulture) + "}}";

            return Encoding.UTF8.GetBytes(json);
        }

        private static string EscapeJson(string value)
        {
            var escaped = new StringBuilder();
            string text = value ?? "";
            for (int i = 0; i < text.Length; i++)
            {
                char ch = text[i];
                switch (ch)
                {
                    case '"': escaped.Append("\\\""); break;
                    case '\\': escaped.Append("\\\\"); break;
                    case '\b': escaped.Append("\\b"); break;
                    case '\f': escaped.Append("\\f"); break;
                    case '\n': escaped.Append("\\n"); break;
                    case '\r': escaped.Append("\\r"); break;
                    case '\t': escaped.Append("\\t"); break;
                    default:
                        if (ch < 0x20)
                            escaped.Append("\\u").Append(((int)ch).ToString("x4", CultureInfo.InvariantCulture));
                        else
                            escaped.Append(ch);
                        break;
                }
            }
            return escaped.ToString();
        }

        private void PollDsxResponses()
        {
            if (_udp == null) return;
            try
            {
                int drained = 0;
                while (_udp.Available > 0 && drained < 8)
                {
                    IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                    byte[] response = _udp.Receive(ref remote);
                    string json = Encoding.ASCII.GetString(response);
                    string result = DescribeDsxResponse(json);
                    _lastUdpResult = "DSX: " + result;
                    drained++;
                }
            }
            catch (SocketException ex)
            {
                if (ex.SocketErrorCode != SocketError.WouldBlock)
                    _lastUdpResult = "DSX response read failed: " + ex.SocketErrorCode.ToString();
            }
            catch (ObjectDisposedException) { }
        }

        private static string DescribeDsxResponse(string json)
        {
            if (json.IndexOf("DisabledByUser", StringComparison.OrdinalIgnoreCase) >= 0)
                return "a requested feature is disabled in DSX Mod System settings.";
            if (json.IndexOf("NoController", StringComparison.OrdinalIgnoreCase) >= 0)
                return "no connected controller is available for this index.";
            if (json.IndexOf("InvalidParameter", StringComparison.OrdinalIgnoreCase) >= 0)
                return "DSX rejected an instruction parameter.";
            if (json.IndexOf("Unsupported", StringComparison.OrdinalIgnoreCase) >= 0)
                return "the connected controller does not support one of the requested effects.";
            if (json.IndexOf("NotActivated", StringComparison.OrdinalIgnoreCase) >= 0)
                return "the controller is not active in DSX.";
            if (json.IndexOf("RateLimited", StringComparison.OrdinalIgnoreCase) >= 0)
                return "DSX rate-limited an output update.";
            return "instruction packet received.";
        }

        private static int NormalizeTriggerMode(int mode)
        {
            return mode == TriggerOff || mode == 21 || mode == 22 || mode == 23 || mode == 24 || mode == 25 || mode == 26 ? mode : 23;
        }

        private static double GetThreshold(double value, double fallback)
        {
            if (double.IsNaN(value) || double.IsInfinity(value)) return fallback;
            return Math.Max(0.01, Math.Min(5.0, value));
        }

        private static int GetAmplitude(double slip, double threshold, int configuredMax)
        {
            int maximum = Clamp(configuredMax, 1, 8);
            if (slip < threshold) return 0;
            double scaled = Clamp01((slip - threshold) / Math.Max(0.01, 1.0 - threshold));
            return 1 + (int)Math.Round(scaled * (maximum - 1), MidpointRounding.AwayFromZero);
        }

        private static int Clamp(int value, int min, int max)
        {
            return Math.Max(min, Math.Min(max, value));
        }

        private static bool IsForzaHorizon6(string gameName)
        {
            string normalized = gameName.Replace(" ", "").Replace("-", "").Replace("_", "");
            return normalized.IndexOf("ForzaHorizon6", StringComparison.OrdinalIgnoreCase) >= 0 ||
                string.Equals(normalized, "FH6", StringComparison.OrdinalIgnoreCase);
        }

        private void UpdateTelemetryStatus(string status)
        {
            DateTime now = DateTime.UtcNow;
            if ((now - _lastStatusUpdateUtc).TotalMilliseconds < 250) return;
            _telemetryStatus = status + "\n" + _lastUdpResult;
            _lastStatusUpdateUtc = now;
        }

        private static string FormatTelemetryStatus(string state, string gameName, bool gameRunning, bool hasData,
            double throttle, double brake, double rpm, double flSlip, double frSlip, double rlSlip, double rrSlip,
            int absActive, string gear, int leftAmplitude, int rightAmplitude, bool hapticsActive)
        {
            return string.Format(CultureInfo.InvariantCulture,
                "{0} | Game='{1}' | Running={2} | Data={3}\nThrottle={4:0.##} Brake={5:0.##} RPM={6:0.##}\nSlip FL={7:0.###} FR={8:0.###} RL={9:0.###} RR={10:0.###} | ABS={11} | Gear={12}\nL2={13}/8 R2={14}/8 | Haptics={15}",
                state, gameName, gameRunning, hasData, throttle, brake, rpm, flSlip, frSlip, rlSlip, rrSlip,
                absActive, gear ?? "?", leftAmplitude, rightAmplitude, hapticsActive);
        }

        private static double NormalizePedal(double value)
        {
            if (double.IsNaN(value) || double.IsInfinity(value) || value <= 0) return 0;
            if (value <= 1.0) return Clamp01(value);
            if (value <= 100.0) return Clamp01(value / 100.0);
            return Clamp01(value / 255.0);
        }

        private static double Clamp01(double value)
        {
            if (double.IsNaN(value) || double.IsInfinity(value)) return 0;
            return Math.Max(0, Math.Min(1, value));
        }
    }
}
