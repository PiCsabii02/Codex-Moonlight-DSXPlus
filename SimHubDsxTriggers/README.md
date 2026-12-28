# SimHub DSX Triggers

SimHub plugin for Forza Horizon 6. It maps wheelspin, braking slip, ABS, gear changes and RPM to DSX-controlled DualSense adaptive triggers, lightbar/player LEDs and mono haptic pulses.

## Build

Build with the .NET Framework 4.8 compiler and the SimHub SDK assemblies installed at `C:\Program Files (x86)\SimHub`:

```powershell
$sim = 'C:\Program Files (x86)\SimHub'
$out = Join-Path $PSScriptRoot 'bin\Release'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe'
& $csc /nologo /target:library /out:"$out\User.SimHubDsxTriggers.dll" `
  /reference:"$sim\GameReaderCommon.dll" `
  /reference:"$sim\SimHub.Plugins.dll" `
  /reference:"$sim\WoteverCommon.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\WPF\PresentationCore.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\WPF\PresentationFramework.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\WPF\WindowsBase.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\System.Xaml.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\System.dll" `
  /reference:"$env:WINDIR\Microsoft.NET\Framework\v4.0.30319\System.Core.dll" `
  "$PSScriptRoot\PcControlProtocol.cs" `
  "$PSScriptRoot\SimHubDsxTriggersPlugin.cs" `
  "$PSScriptRoot\SimHubDsxTriggersSettings.cs" `
  "$PSScriptRoot\SimHubDsxTriggersSettingsControl.cs"
```

The build output stays in this project's `bin\Release` folder. This project has no post-build copy step.

## Use

Copy `bin\Release\User.SimHubDsxTriggers.dll` into the SimHub install directory and restart SimHub. In DSX, enable **Settings → Networking → Mod System** and allow mods to control trigger haptics/rumble. The plugin's default DSX UDP port is 6969 and its default controller index is 0; both can be changed in the plugin page.

Only FH6 telemetry is acted on. R2 reacts to positive wheel slip while accelerating; L2 reacts to wheel slip (either sign) while braking or to ABS while braking. A short R2 pulse marks gear changes. Trigger output supports DSX vibration, feedback, weapon, slope feedback, and multi-position modes.

The settings page provides click-only `−` / `+` controls for thresholds, strengths, positions, frequencies, pulse durations, and haptic parameters. The RGB lightbar fades green-to-red with RPM; the player LEDs step up as RPM rises. Mono haptic pulses follow wheelspin, braking slip/ABS, and gear changes. DSX must have **Settings → Networking → Mod System** enabled, with **Let mods play haptics and rumble** enabled for haptic pulses.

## Wireless Moonlight bridge (prototype)

The **Wireless DualSense bridge** settings send the current L2/R2 and haptic state over UDP. The DSX localhost Mod System packet remains enabled independently. Enter one or more client IPv4 addresses separated by commas or semicolons, UDP port (default `6968`), and your own random key of at least 8 characters. No default key is shipped. Each custom Moonlight client needs the same key in **Settings → Gamepad → SimHub DSX bridge key**. The plugin sends the same state to all listed clients; only the client with the DualSense connected can output it. Stock Moonlight does not consume these packets.

The preferred setup keeps Moonlight on the Epson EF-61W and pairs the DualSense to the projector. The custom Android build receives the UDP state and attempts to send rumble/adaptive-trigger Bluetooth HID reports. This path is an experimental prototype: it has not been tested on the EF-61W, and it does not yet carry full DSX+ features or audio-derived HD haptics. Buds 3 audio on the screen-off S23 is a later, secondary feature. See [the wireless S23/Epson plan](Wireless-Moonlight-DSX-Terv.md) for setup and limits.

The DSX UDP message types and parameter layouts follow the official DSX v3.1+ C# example. The trigger mapping uses SimHub's `FeedbackData` wheel-slip values, `ABSActive`, `Throttle`, `Brake`, `Gear`, `Rpms`, and `MaxRpm`.

## Moonlight PC control

Install the updated DLL and open **DSX Triggers → Moonlight PC control → Copy PC control key** in SimHub. Paste it into **Moonlight → Settings → Gamepad settings → SimHub PC control key**. Use **Client IP address(es)** in SimHub to allow the projector or phone. The PC must be awake and SimHub running, with UDP 6970 allowed on the private network.

The computer menu offers **Start Sunshine** and **Restart PC** even when Sunshine is offline. **Start Sunshine** starts the installed Windows `SunshineService`; the account running SimHub needs permission to start it. **Restart PC** asks for confirmation in Moonlight so the user can save open work.
