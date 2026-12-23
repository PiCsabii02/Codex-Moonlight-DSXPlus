# DSX+ / Moonlight audio haptics fork

> **Work in progress.** This project is estimated to be about 90% AI-generated and needs continued human review and device testing. It is an unofficial Moonlight fork.

New release series: v0.x. Release notes and installation steps are maintained in CHANGELOG.md and INSTALL-HU.md.

This is an isolated working copy. The working Moonlight and SimHub projects in the parent folder are not modified by this branch.

## Current implementation

The Moonlight Android audio renderer taps decoded game PCM before playback, filters it to a haptic-friendly band, resamples it to 3 kHz stereo, and sends signed 8-bit haptic frames to the DualSense paired to the Android client. The frames use the DualSense Bluetooth HD-haptics output report (`0x32`), preceded by the Bluetooth haptics-mode setup report. Ordinary rumble is suppressed while this mode is active because its output flags can disable audio haptics. The existing SimHub UDP bridge remains a separate output path.

This provides audio-derived haptics from the same streamed game audio DSX+ can capture on the PC. It does not read or modify DSX+'s private audio-processing state or selected DSX+ profile. It is an independent client-side audio-to-haptics path so the DualSense can stay paired to the phone/projector.

Settings are under **Moonlight → Settings → Gamepad Settings**. Change the toggle before connecting or reconnect after changing it; the current stream keeps the settings it started with.

- **DualSense audio haptics (DSX+ style)** toggles audio-derived haptics.
- **Audio haptics strength** controls the output gain (default 45%).
- **Trigger rumble assist** adds short trigger pulses while a trigger is held and game rumble is above its adjustable threshold. Strength and threshold are adjustable from the stream quick menu.
- **Rumble to HD haptics** converts the game's ordinary low/high motor levels into left/right high-definition haptic waveforms. It can be enabled alongside audio haptics, where it is mixed into each outgoing audio haptic frame.

## Stream quick menu and host sleep

The floating screen-dim button is now the stream quick menu. It includes screen dimming, adjustable zoom, three-finger zoom and panning, optional zoom-to-mouse (hardware validation pending), live trigger-rumble controls, audio haptics, rumble-to-haptics, the gamepad overlay, stream statistics, and touchpad mouse speed. The header keyboard button closes the menu and opens the keyboard. **Streambeállítások** saves resolution, frame pacing, and bitrate for the next connection. Two-finger scrolling remains available. Use **Testreszabás** to show or hide items and **Menüsorrend módosítása** to move an item up or down. Hold LT to slow pointer movement and RT to speed it up. The statistics header reports per-app received network throughput and the configured bitrate target.

The PC list context menu includes **Put PC to sleep** two entries below Wake-on-LAN. This command requires the updated SimHub plugin DLL in the release assets, SimHub running on the PC, the same bridge key in Moonlight and SimHub, the phone IP entered in SimHub's Client IP address list, and inbound UDP 6970 allowed through Windows Firewall on the private network. The plugin checks both the key and sender IP before asking Windows to sleep.

## In-app updates

Open **Settings → Gamepad settings → Check for app updates**. The client queries the public GitHub Releases API without a GitHub login, verifies the APK's published SHA-256 digest and matching package/signing certificate, then stages the APK with Android's PackageInstaller. Android requires the user to allow Moonlight as an install source and confirm each update in the system installer; silent installs are not available to a normal sideloaded app.

## Protocol reference

The Bluetooth haptics-only packet layout is based on public DualSense protocol work from [awalol/DS5Dongle](https://github.com/awalol/DS5Dongle), which documents report `0x32`, 3 kHz stereo haptics samples, and the Bluetooth CRC framing. No DSX binaries or private DSX interfaces are included. Review the upstream MPL-2.0 license before copying any upstream implementation code into this project.

## Build

Build the `nonRootDebug` APK using the Android SDK and Java 17 configuration already used for the parent Moonlight project.

The Bluetooth report layout and setup flags are based on public protocol work from [AnyPS5 issue #2056](https://github.com/boykopovar/AnyPS5/issues/2056). The corrected packet framing compiles, but still needs hardware validation on the S23 and EF-61W. Install only on a test client first; do not copy this branch over the working APK until that validation is complete.
