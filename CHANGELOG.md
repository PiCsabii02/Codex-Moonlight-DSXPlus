# Changelog

## v0.8.5

- Add a language picker to the PC screen and settings. English is the default, with Hungarian available as a work in progress.
- Use English resource defaults for the stream quick menu. Keep the existing Hungarian text under its locale.

## v0.8.4

- Add Start Sunshine and Restart PC to the computer menu, including while Sunshine is offline, using the updated SimHub plugin on the local network.
- Keep portrait zoom aligned to the visible viewport and allow up to 6× zoom in portrait mode.

## v0.8.3

- Open the TV quick menu from the normalized DualSense Options long press. Short Options presses still reach the host.
- Toggle DualSense touchpad mouse input in the TV quick menu or by holding Mute when Android delivers the button to Moonlight.
- Keep the HD haptic route active between diagnostic pulses, and return to normal output when another test starts or diagnostics closes.

## v0.8.2

- Use Android's regular pointer events on Android TV when the gamepad touchpad is set to control the host mouse.
- Add long-press shortcuts for the DualSense Create button and TV remotes that send Enter or Back.
- Show Android-reported DualSense battery levels and received pointer and key events in the diagnostics screen.
- Prime the Bluetooth HD haptics stream before the left or right actuator test starts.

## v0.8.1

- Let the video decoder recover when it stops providing input buffers, and keep the frame pacing queue from blocking if the display drains it first.
- Use a buffered audio path on Android TV and recover when the audio output stops accepting samples or needs to be reopened.
- Open the stream quick menu on Android TV with Menu/Info, a long press of the remote's OK button, or a long DualSense PS press when Android delivers it as a controller event.

## v0.8

- Added a standalone DualSense input and Bluetooth output test with rumble, stereo HD haptics, and short trigger pulses.
- Added Save and reconnect to the quick stream settings. It resumes only the current host app.
- Added optional Snapdragon fast decoding with standard decoder fallback, inspired by the sjpalicki fork.
- Added a quick menu monitor picker using Sunshine shortcuts, inspired by Moonbeam.
- Fix cancelling a stream during connection setup so it cannot leave the native connection locked or capture input later. Based on the PLN Moonlight fork.
- Added an optional portrait stream view for phones, with a separate on-screen controller layout.
- Fixed a startup crash in landscape mode caused by the missing update button.
- Moved the keyboard button into the stream quick menu header. The old floating position is available in quick menu customization.
- Added stream resolution, frame pacing, and bitrate to the quick menu. Saved settings apply on the next connection.
- Route mouse input from the touchpad, gamepad, and physical mouse through the same zoom tracking. Hardware validation is pending.

## v0.7

- Fixed update signing to match v0.5 and earlier installs.
- Added an update button to the home screen.
- Added a "Download only" choice that saves the verified APK to the device's Downloads folder.

## v0.6

- Added an in-stream keyboard button beside the quick menu.
- When three-finger zoom is enabled, a four-finger tap opens the keyboard.
- Three-finger zoom and pan now require exactly three fingers; adding a fourth finger stops the zoom gesture.

## v0.5

- Added an in-app check for updates from the public GitHub release feed; no GitHub sign-in is needed.
- Downloads are checked against the GitHub SHA-256 digest and installed package/signing certificate before Android's installer is opened.
- Android still requires per-app unknown-source permission and user confirmation for each update.

## v0.4

- Changed pinch zoom and panning to require three fingers so two-finger scrolling remains available during a stream.
- Removed the shared demo pairing key from the SimHub plugin defaults. Users must set their own bridge key in SimHub and Moonlight.
- Marked the repository as an unofficial, work-in-progress fork and disclosed that approximately 90% of the project was AI-generated.

## v0.3

- Marked mouse-follow zoom as WIP because it currently does not work. Pinch zoom and two-finger panning remain available.

## v0.2

- Fixed touchscreen pinch zoom and two-finger panning event routing.
- Made mouse-follow zoom activate the magnifier and persist its state.
- Added haptic buffering profiles: automatic, smooth, balanced, and low latency.
- Automatic buffering reduces the haptics queue when Android audio playback is backed up; haptics are skipped for audio chunks Moonlight drops.

## v0.1

- Added show/hide customization for quick-menu functions, including audio-based haptics and rumble-to-haptics.
- Added zoom level controls, pinch zoom, two-finger panning, and optional zoom-to-mouse behavior.
- Increased trigger-vibration pulse duration, frequency, and available amplitude; start vibration at the first trigger position.
- Added a direct DSX trigger-vibration test button in the SimHub plugin to compare PC output with Android output.
- Initialize the controller lightbar and player LEDs to replace the default blinking blue state with steady warm light.
- Updated version numbering to a simple v0.x series.

## v12.2-codex.3 (previous series)

- Added the stream quick menu, screen dimming, fixed magnifier, overlay/stat toggles, touchpad sensitivity, and trigger rumble threshold/strength controls.
- Added the PC sleep command through the SimHub UDP bridge.

## v12.2-codex.2

- Added rumble-to-HD-haptics and the first trigger-rumble assist.
- Refined the DualSense Bluetooth audio-haptics output.

## v12.2-codex.1

- First Moonlight Android build with the SimHub DSX bridge, Bluetooth DualSense output, touchpad mouse mode, and black-screen overlay.

The v12.2-codex.1, .2, and .3 APKs remain available as assets on their original GitHub release pages.
