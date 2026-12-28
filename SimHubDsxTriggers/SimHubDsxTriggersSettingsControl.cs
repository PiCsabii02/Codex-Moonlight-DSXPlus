using System;
using System.Collections.Generic;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Threading;

namespace User.SimHubDsxTriggers
{
    internal sealed class SimHubDsxTriggersSettingsControl : UserControl
    {
        private readonly SimHubDsxTriggersSettings _settings;
        private readonly Action<bool> _setTestMode;
        private readonly Func<bool> _isTestMode;
        private readonly Func<string> _getTelemetryStatus;
        private readonly Action _testHaptics;
        private readonly Action _testDirectTriggerVibration;
        private readonly Button _testButton;
        private readonly Button _hapticsTestButton;
        private readonly TextBlock _testStatus;
        private readonly TextBlock _telemetryStatus;
        private readonly DispatcherTimer _statusTimer;

        public SimHubDsxTriggersSettingsControl(SimHubDsxTriggersSettings settings, Action<bool> setTestMode,
            Func<bool> isTestMode, Func<string> getTelemetryStatus, Action testHaptics, Action testDirectTriggerVibration)
        {
            _settings = settings;
            _setTestMode = setTestMode;
            _isTestMode = isTestMode;
            _getTelemetryStatus = getTelemetryStatus;
            _testHaptics = testHaptics;
            _testDirectTriggerVibration = testDirectTriggerVibration;

            var panel = new StackPanel { Margin = new Thickness(12) };
            panel.Children.Add(new TextBlock
            {
                Text = "FH6 trigger effects, lightbar/player LEDs and controller haptics. Use the − / + buttons to tune settings without typing. Haptics require DSX Mod System → ‘Let mods play haptics and rumble’.",
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 0, 0, 9)
            });

            _testButton = new Button { MinWidth = 210, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 0, 0, 3) };
            _testButton.Click += (s, e) => { _setTestMode(!_isTestMode()); RefreshTestStatus(); };
            panel.Children.Add(_testButton);
            _testStatus = new TextBlock { TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 8) };
            panel.Children.Add(_testStatus);
            RefreshTestStatus();
            _hapticsTestButton = new Button { Content = "Test controller haptics", MinWidth = 210, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 0, 0, 8) };
            _hapticsTestButton.Click += (s, e) => _testHaptics();
            panel.Children.Add(_hapticsTestButton);
            var triggerVibrationTestButton = new Button { Content = "Test direct DSX trigger vibration", MinWidth = 250, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 0, 0, 8) };
            triggerVibrationTestButton.Click += (s, e) => _testDirectTriggerVibration();
            panel.Children.Add(triggerVibrationTestButton);

            AddHeader(panel, "Live telemetry");
            _telemetryStatus = new TextBlock { TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 9) };
            panel.Children.Add(_telemetryStatus);
            RefreshTelemetryStatus();
            _statusTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(250) };
            _statusTimer.Tick += (s, e) => RefreshTelemetryStatus();
            _statusTimer.Start();
            Unloaded += (s, e) => _statusTimer.Stop();

            var enabled = new CheckBox { Content = "Enable DSX effects", IsChecked = settings.Enabled, Margin = new Thickness(0, 0, 0, 7) };
            enabled.Checked += (s, e) => settings.Enabled = true;
            enabled.Unchecked += (s, e) => settings.Enabled = false;
            panel.Children.Add(enabled);

            AddHeader(panel, "DSX connection");
            AddStepper(panel, "UDP port", settings.DsxUdpPort, 1, 65535, 1, v => settings.DsxUdpPort = v);
            AddStepper(panel, "Controller index", settings.ControllerIndex, 0, 8, 1, v => settings.ControllerIndex = v);

            AddHeader(panel, "Wireless DualSense bridge");
            panel.Children.Add(new TextBlock
            {
                Text = "Enter one or more local client IPs separated by commas or semicolons. Each Moonlight client needs the same pairing key; only a client with the DualSense connected will output the effects.",
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 0, 0, 4)
            });
            var remoteEnabled = new CheckBox { Content = "Also send effects to the Moonlight Android client", IsChecked = settings.RemoteHapticsEnabled, Margin = new Thickness(0, 0, 0, 4) };
            remoteEnabled.Checked += (s, e) => settings.RemoteHapticsEnabled = true;
            remoteEnabled.Unchecked += (s, e) => settings.RemoteHapticsEnabled = false;
            panel.Children.Add(remoteEnabled);
            AddTextEntry(panel, "Client IP address(es)", settings.RemoteHapticsAddress, value => settings.RemoteHapticsAddress = value);
            AddStepper(panel, "Client UDP port", settings.RemoteHapticsPort, 1, 65535, 1, v => settings.RemoteHapticsPort = v);
            AddTextEntry(panel, "Pairing key", settings.RemoteHapticsToken, value => settings.RemoteHapticsToken = value);

            AddHeader(panel, "Moonlight PC control");
            panel.Children.Add(new TextBlock
            {
                Text = "Copy this separate key to Moonlight’s PC control setting. Requests must come from a client IP listed above.",
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 0, 0, 4)
            });
            var copyPcKey = new Button { Content = "Copy PC control key", HorizontalAlignment = HorizontalAlignment.Left };
            copyPcKey.Click += (s, e) =>
            {
                string key = PcControlProtocol.IsValidKey(settings.PcControlKey) ? settings.PcControlKey : PcControlProtocol.NewNonce();
                try
                {
                    Clipboard.SetText(key);
                    settings.PcControlKey = key;
                    copyPcKey.Content = "PC control key copied";
                }
                catch (System.Runtime.InteropServices.ExternalException)
                {
                    copyPcKey.Content = "Clipboard unavailable — try again";
                }
            };
            panel.Children.Add(copyPcKey);

            AddProfileManager(panel);

            AddHeader(panel, "RPM LEDs");
            var rgbEnabled = new CheckBox { Content = "RPM lightbar color", IsChecked = settings.RgbLedEnabled, Margin = new Thickness(0, 0, 0, 4) };
            rgbEnabled.Checked += (s, e) => settings.RgbLedEnabled = true;
            rgbEnabled.Unchecked += (s, e) => settings.RgbLedEnabled = false;
            panel.Children.Add(rgbEnabled);
            var playerLedEnabled = new CheckBox { Content = "RPM player LED steps", IsChecked = settings.PlayerLedEnabled, Margin = new Thickness(0, 0, 0, 4) };
            playerLedEnabled.Checked += (s, e) => settings.PlayerLedEnabled = true;
            playerLedEnabled.Unchecked += (s, e) => settings.PlayerLedEnabled = false;
            panel.Children.Add(playerLedEnabled);
            AddStepper(panel, "Lightbar brightness", settings.LedBrightness, 0, 255, 5, v => settings.LedBrightness = v);

            Content = new ScrollViewer
            {
                VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
                HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
                Content = panel
            };
        }

        private void RefreshTestStatus()
        {
            bool active = _isTestMode();
            _testButton.Content = active ? "Trigger vibration test: Stop" : "Trigger vibration test: Start";
            _testStatus.Text = active
                ? "Both trigger motors are being tested. Squeeze L2 or R2; press Stop when finished."
                : "No game needed for the trigger test.";
        }

        private void RefreshTelemetryStatus()
        {
            _telemetryStatus.Text = _getTelemetryStatus();
        }

        private void AddProfileManager(Panel panel)
        {
            _settings.EnsureProfiles();
            AddHeader(panel, "Vibration profiles");
            panel.Children.Add(new TextBlock { Text = "Direct DSX and Moonlight have independent profiles. Create a copy, tune it below, then choose which profile is used automatically for sustained rear wheelspin.", TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 0, 0, 5) });
            var target = new ComboBox { Width = 220, Margin = new Thickness(0, 2, 0, 4) };
            target.Items.Add("Direct PC → DSX"); target.Items.Add("Moonlight client"); target.SelectedIndex = 0;
            panel.Children.Add(target);
            var selected = new ComboBox { Width = 240, Margin = new Thickness(0, 2, 0, 4) };
            panel.Children.Add(selected);
            var drift = new ComboBox { Width = 240, Margin = new Thickness(0, 2, 0, 4) };
            panel.Children.Add(new TextBlock { Text = "Profile used when drift-like wheelspin is detected:", TextWrapping = TextWrapping.Wrap });
            panel.Children.Add(drift);
            var auto = new CheckBox { Content = "Automatically use drift profile", IsChecked = _settings.AutoDriftProfileEnabled, Margin = new Thickness(0, 3, 0, 3) };
            auto.Checked += (s, e) => _settings.AutoDriftProfileEnabled = true;
            auto.Unchecked += (s, e) => _settings.AutoDriftProfileEnabled = false;
            panel.Children.Add(auto);
            AddDoubleStepper(panel, "Rear slip threshold", _settings.DriftRearSlipThreshold, 0.05, 5.0, 0.05, v => _settings.DriftRearSlipThreshold = v);
            AddStepper(panel, "Enter delay (ms)", _settings.DriftEnterMs, 250, 10000, 250, v => _settings.DriftEnterMs = v);
            AddStepper(panel, "Exit delay (ms)", _settings.DriftExitMs, 500, 15000, 500, v => _settings.DriftExitMs = v);
            var create = new Button { Content = "Create copy of selected profile", HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(0, 3, 0, 6), Padding = new Thickness(6, 3, 6, 3) };
            panel.Children.Add(create);
            var editor = new StackPanel(); panel.Children.Add(editor);
            bool refreshing = false;

            Func<bool> isMoon = () => target.SelectedIndex == 1;
            Func<List<VibrationProfile>> profiles = () => isMoon() ? _settings.MoonlightProfiles : _settings.DirectProfiles;
            Func<string> selectedName = () => isMoon() ? _settings.SelectedMoonlightProfile : _settings.SelectedDirectProfile;
            Action<string> saveSelected = name => { if (isMoon()) _settings.SelectedMoonlightProfile = name; else _settings.SelectedDirectProfile = name; };
            Action<string> saveDrift = name => { if (isMoon()) _settings.MoonlightDriftProfile = name; else _settings.DirectDriftProfile = name; };
            Func<string> driftName = () => isMoon() ? _settings.MoonlightDriftProfile : _settings.DirectDriftProfile;

            Action refresh = null;
            refresh = () =>
            {
                refreshing = true;
                var list = profiles();
                selected.Items.Clear(); drift.Items.Clear();
                foreach (var profile in list) { selected.Items.Add(profile.Name); drift.Items.Add(profile.Name); }
                selected.SelectedItem = selectedName();
                drift.SelectedItem = driftName();
                editor.Children.Clear();
                var p = list.Find(x => x.Name == selectedName()) ?? list[0];
                AddHeader(editor, p.Name + " · R2 wheelspin");
                AddModeSelector(editor, "Trigger mode", p.RightTriggerMode, v => p.RightTriggerMode = v);
                AddStepper(editor, "Maximum strength", p.RightTriggerStrength, 1, 8, 1, v => p.RightTriggerStrength = v);
                AddStepper(editor, "Vibration frequency", p.RightTriggerFrequency, 1, 40, 1, v => p.RightTriggerFrequency = v);
                AddStepper(editor, "Start position", p.RightTriggerStart, 1, 9, 1, v => p.RightTriggerStart = v);
                AddStepper(editor, "End position", p.RightTriggerEnd, 2, 9, 1, v => p.RightTriggerEnd = v);
                AddDoubleStepper(editor, "Wheelspin threshold", p.RightSlipThreshold, 0.01, 5.0, 0.05, v => p.RightSlipThreshold = v);
                AddHeader(editor, "L2 · braking slip / ABS");
                AddModeSelector(editor, "Trigger mode", p.LeftTriggerMode, v => p.LeftTriggerMode = v);
                AddStepper(editor, "Maximum strength", p.LeftTriggerStrength, 1, 8, 1, v => p.LeftTriggerStrength = v);
                AddStepper(editor, "Vibration frequency", p.LeftTriggerFrequency, 1, 40, 1, v => p.LeftTriggerFrequency = v);
                AddStepper(editor, "Start position", p.LeftTriggerStart, 1, 9, 1, v => p.LeftTriggerStart = v);
                AddStepper(editor, "End position", p.LeftTriggerEnd, 2, 9, 1, v => p.LeftTriggerEnd = v);
                AddDoubleStepper(editor, "Brake slip threshold", p.LeftSlipThreshold, 0.01, 5.0, 0.05, v => p.LeftSlipThreshold = v);
                AddHeader(editor, "Gear change pulse");
                AddStepper(editor, "R2 pulse strength", p.ShiftPulseStrength, 1, 3, 1, v => p.ShiftPulseStrength = v);
                AddStepper(editor, "Pulse duration (ms)", p.ShiftPulseDurationMs, 50, 250, 10, v => p.ShiftPulseDurationMs = v);
                AddHeader(editor, "Controller haptics");
                var enabled = new CheckBox { Content = "Enable controller haptic pulses", IsChecked = p.HapticsEnabled, Margin = new Thickness(0, 0, 0, 4) };
                enabled.Checked += (s, e) => p.HapticsEnabled = true; enabled.Unchecked += (s, e) => p.HapticsEnabled = false; editor.Children.Add(enabled);
                AddWaveformSelector(editor, p.HapticsWaveform, v => p.HapticsWaveform = v);
                AddStepper(editor, "Intensity (0–255)", p.HapticsIntensity, 0, 255, 2, v => p.HapticsIntensity = v);
                AddStepper(editor, "Frequency (Hz)", p.HapticsFrequency, 20, 500, 10, v => p.HapticsFrequency = v);
                AddStepper(editor, "Pulse duration (ms)", p.HapticsDurationMs, 1, 5000, 10, v => p.HapticsDurationMs = v);
                AddStepper(editor, "Repeat interval (ms)", p.HapticsRepeatIntervalMs, 70, 1000, 10, v => p.HapticsRepeatIntervalMs = v);
                refreshing = false;
            };
            target.SelectionChanged += (s, e) => refresh();
            selected.SelectionChanged += (s, e) => { if (!refreshing && selected.SelectedItem != null) { saveSelected(selected.SelectedItem.ToString()); refresh(); } };
            drift.SelectionChanged += (s, e) => { if (!refreshing && drift.SelectedItem != null) saveDrift(drift.SelectedItem.ToString()); };
            create.Click += (s, e) =>
            {
                var p = profiles().Find(x => x.Name == selectedName()) ?? profiles()[0];
                string baseName = isMoon() ? "Moonlight - Custom" : "Direct - Custom";
                int n = 1; while (profiles().Exists(x => x.Name == baseName + " " + n)) n++;
                var copy = p.Copy(baseName + " " + n); profiles().Add(copy); saveSelected(copy.Name); refresh();
            };
            refresh();
        }

        private static void AddHeader(Panel panel, string title)
        {
            panel.Children.Add(new TextBlock { Text = title, FontWeight = FontWeights.Bold, Margin = new Thickness(0, 8, 0, 2) });
        }

        private static void AddStepper(Panel panel, string label, int value, int min, int max, int step, Action<int> changed)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 1, 0, 1) };
            row.Children.Add(new TextBlock { Text = label, Width = 172, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap });
            var box = new TextBox { Text = value.ToString(CultureInfo.InvariantCulture), Width = 54, IsReadOnly = true, Focusable = false, Margin = new Thickness(0, 0, 3, 0), VerticalContentAlignment = VerticalAlignment.Center };
            row.Children.Add(box);
            var minus = new Button { Content = "−", Width = 26, Height = 24, Margin = new Thickness(1, 0, 2, 0), Padding = new Thickness(0) };
            minus.Click += (s, e) => { value = Math.Max(min, value - step); changed(value); box.Text = value.ToString(CultureInfo.InvariantCulture); };
            row.Children.Add(minus);
            var plus = new Button { Content = "+", Width = 26, Height = 24, Margin = new Thickness(1, 0, 0, 0), Padding = new Thickness(0) };
            plus.Click += (s, e) => { value = Math.Min(max, value + step); changed(value); box.Text = value.ToString(CultureInfo.InvariantCulture); };
            row.Children.Add(plus);
            panel.Children.Add(row);
        }

        private static void AddDoubleStepper(Panel panel, string label, double value, double min, double max, double step, Action<double> changed)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 1, 0, 1) };
            row.Children.Add(new TextBlock { Text = label, Width = 172, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap });
            var box = new TextBox { Text = value.ToString("0.00", CultureInfo.InvariantCulture), Width = 54, IsReadOnly = true, Focusable = false, Margin = new Thickness(0, 0, 3, 0), VerticalContentAlignment = VerticalAlignment.Center };
            row.Children.Add(box);
            var minus = new Button { Content = "−", Width = 26, Height = 24, Margin = new Thickness(1, 0, 2, 0), Padding = new Thickness(0) };
            minus.Click += (s, e) => { value = Math.Max(min, Math.Round(value - step, 2)); changed(value); box.Text = value.ToString("0.00", CultureInfo.InvariantCulture); };
            row.Children.Add(minus);
            var plus = new Button { Content = "+", Width = 26, Height = 24, Margin = new Thickness(1, 0, 0, 0), Padding = new Thickness(0) };
            plus.Click += (s, e) => { value = Math.Min(max, Math.Round(value + step, 2)); changed(value); box.Text = value.ToString("0.00", CultureInfo.InvariantCulture); };
            row.Children.Add(plus);
            panel.Children.Add(row);
        }

        private static void AddTextEntry(Panel panel, string label, string value, Action<string> changed)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 2, 0, 2) };
            row.Children.Add(new TextBlock { Text = label, Width = 172, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap });
            var box = new TextBox { Text = value ?? "", MinWidth = 140, MaxWidth = 220, Margin = new Thickness(0, 0, 3, 0), VerticalContentAlignment = VerticalAlignment.Center };
            box.TextChanged += (s, e) => changed(box.Text.Trim());
            row.Children.Add(box);
            panel.Children.Add(row);
        }

        private static void AddModeSelector(Panel panel, string label, int selected, Action<int> changed)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 2, 0, 2) };
            row.Children.Add(new TextBlock { Text = label, Width = 172, VerticalAlignment = VerticalAlignment.Center });
            var combo = new ComboBox { Width = 148, MinHeight = 24 };
            AddMode(combo, "Off", 20);
            AddMode(combo, "Vibration", 23);
            AddMode(combo, "Feedback", 21);
            AddMode(combo, "Weapon", 22);
            AddMode(combo, "Slope feedback", 24);
            AddMode(combo, "Position feedback", 25);
            AddMode(combo, "Position vibration", 26);
            foreach (ComboBoxItem item in combo.Items)
                if ((int)item.Tag == selected) { combo.SelectedItem = item; break; }
            if (combo.SelectedItem == null) combo.SelectedIndex = 0;
            combo.SelectionChanged += (s, e) => { if (combo.SelectedItem is ComboBoxItem) changed((int)((ComboBoxItem)combo.SelectedItem).Tag); };
            row.Children.Add(combo);
            panel.Children.Add(row);
        }

        private static void AddMode(ComboBox combo, string text, int mode)
        {
            combo.Items.Add(new ComboBoxItem { Content = text, Tag = mode });
        }

        private static void AddWaveformSelector(Panel panel, int selected, Action<int> changed)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 2, 0, 2) };
            row.Children.Add(new TextBlock { Text = "Haptic waveform", Width = 172, VerticalAlignment = VerticalAlignment.Center });
            var combo = new ComboBox { Width = 148, MinHeight = 24 };
            string[] names = { "Sine", "Square", "Triangle", "Sawtooth", "White noise", "Pink noise" };
            for (int i = 0; i < names.Length; i++) combo.Items.Add(new ComboBoxItem { Content = names[i], Tag = i });
            combo.SelectedIndex = Math.Max(0, Math.Min(names.Length - 1, selected));
            combo.SelectionChanged += (s, e) => { if (combo.SelectedItem is ComboBoxItem) changed((int)((ComboBoxItem)combo.SelectedItem).Tag); };
            row.Children.Add(combo);
            panel.Children.Add(row);
        }
    }
}
