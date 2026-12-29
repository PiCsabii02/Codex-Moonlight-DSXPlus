# Changelog

## v0.8.8

- Pin Blackout and Monitor at the top of the quick menu with icons and press-and-hold help.
- Collapse zoom, haptics buffer, trigger settings and touchpad speed. Show current zoom and buffer settings while collapsed.
- Move customization and section ordering into the menu header. Improve focus indicators for TV navigation.

## v0.8.7

- Keep the Older releases button visible in the updater and changelog, including when you are up to date or offline.

## v0.8.6

- Show release notes by version in the updater and under Settings → Changelog, with an archive for older entries.
- Show DualSense battery levels in the quick menu header and dock the menu to the right in landscape.
- Explain common Sunshine startup failures and retry when the PC advertises a different HTTPS port.

## v0.8.5

- Add a language picker on the PC screen and in Settings. English is the default, with Magyar (WIP) available.
- Apply the selected language to the stream quick menu.

## v0.8.4

- Start Sunshine or restart the PC from its menu through the SimHub companion, even while Sunshine is offline.
- Center portrait zoom on the visible image and raise the portrait zoom limit to 6×.

## v0.8.3

- Open the Android TV quick menu by holding DualSense Options. Short presses still reach the PC.
- Toggle touchpad mouse mode in the TV quick menu or by holding Mute on devices that pass that button to the app.
- Keep Bluetooth HD haptics active between diagnostic tests.

## v0.8.2

- Route Android TV touchpad mouse input through standard Android pointer events when mouse mode is enabled.
- Support long presses of DualSense Create and compatible TV remote buttons for the quick menu.
- Show DualSense battery levels and received input events in diagnostics. Prime the HD haptic output before each test.

## v0.8.1

- Recover from a stalled video decoder and prevent a stalled frame pacing queue.
- Buffer Android TV audio and reopen the output when playback stalls.
- Support TV remote Menu, Info and long OK presses, plus long DualSense PS presses on devices that pass the event to the app.

## v0.8

- Add standalone DualSense diagnostics for input, rumble, stereo HD haptics and adaptive triggers.
- Add monitor switching, resolution, frame pacing and bitrate to the quick menu, with Save and reconnect for the running app.
- Add portrait streaming, shared mouse-follow zoom and optional Snapdragon fast decoding with standard fallback.
- Fix the landscape startup crash and release the stream connection when setup is canceled. Move the keyboard shortcut to the quick menu header.

## v0.7

- Add an Update button on the PC screen and a Download only option for the verified APK.
- Restore signing compatibility with v0.5 and earlier builds.

## v0.6

- Add a keyboard button and a four-finger keyboard gesture when three-finger zoom is enabled.
- Require exactly three fingers for zoom and pan.
- This build uses a different signing certificate. See the update instructions on the project home page.

## v0.5

- Add in-app updates from GitHub without a sign-in. Verify the APK checksum, package, version and signing certificate before installation.

## v0.4

- Use three fingers for zoom and pan, leaving two fingers available for scrolling.
- Remove the shared demo pairing key. Set your own key in SimHub and Moonlight.

## v0.3

- Mark mouse-follow zoom as work in progress. Pinch zoom and panning remain available.

## v0.2

- Fix touchscreen pinch zoom and panning. Save the mouse-follow zoom setting and activate the magnifier when selected.
- Add automatic, smooth, balanced and low-latency haptic buffering. Reduce the automatic queue when audio playback backs up.

## v0.1

- Add quick menu customization, haptics options and touchscreen zoom controls.
- Extend trigger-vibration settings and add a direct trigger test in the SimHub plugin.
- Initialize the controller lightbar and player LEDs. Begin the v0.x version series.

## v12.2-codex.3 (previous series)

- Add the stream quick menu, screen dimming, fixed magnifier, overlay toggles and touchpad sensitivity.
- Add trigger rumble controls and PC sleep through the SimHub bridge.

## v12.2-codex.2

- Add rumble-to-HD-haptics and trigger-rumble assist. Refine Bluetooth audio haptics.

## v12.2-codex.1

- Introduce the SimHub DSX bridge, Bluetooth DualSense output, touchpad mouse mode and black-screen overlay.
