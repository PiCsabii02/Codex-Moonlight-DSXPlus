# Moonlight DSX+

> **Unofficial work-in-progress fork.** Approximately 90% of this project was created with AI assistance; it still needs human review and testing across devices. The fork is based on [Moonlight Android](https://github.com/moonlight-stream/moonlight-android), retains its GPL-3.0 license and upstream notices, and is not an official Moonlight release.

Moonlight and DSX/DSX+ are referenced only to identify the upstream project and compatibility targets. This fork is not endorsed by or affiliated with their maintainers or rights holders.

The DSX+ fork's experimental features, limitations, installation notes, release history, and third-party notices are described in [README-DSXPlus.md](README-DSXPlus.md), [INSTALL-HU.md](INSTALL-HU.md), [CHANGELOG.md](CHANGELOG.md), and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Install and update

Install `app-nonRoot-debug.apk` from the [latest GitHub release](https://github.com/PiCsabii02/Codex-Moonlight-DSXPlus/releases/latest). For an existing DSX+ install, use **Update** on the PC screen or **Check for app updates** under **Settings → Gamepad settings**. You can skip releases and install the latest compatible APK directly. Android may ask you to allow installs from this app and confirm the update. **Changelog** in the same section shows release notes by version, with earlier entries under **Older releases**.

The v0.6 APK is a signing exception. If you have v0.5 or an earlier build with the same signing certificate, go directly to the latest release. Replacing an installed v0.6 APK with the latest release requires uninstalling v0.6 first, which removes its local settings and pairings.

For **Start Sunshine** and **Restart PC**, run the SimHub companion included in the release on the PC, add the Android device to its allowlist and enter its PC-control key in Moonlight DSX+. The Windows account running SimHub needs permission to start the Sunshine service. See the [companion setup](SimHubDsxTriggers/README.md#moonlight-pc-control).

## Feature status

| Feature | Status |
| --- | --- |
| Android TV quick menu and touchpad mouse | Verified on an Epson EF-61W. Hold DualSense **Options** and release to open the menu, then use its touchpad mouse toggle. Remote shortcuts and DualSense PS/Mute depend on which buttons Android passes to the app. |
| DualSense battery | Verified in diagnostics on the EF-61W. The v0.8.6 quick menu header uses the same Android-reported level when available. |
| DualSense HD haptics | The left diagnostic pulse has been intermittent on the EF-61W. |
| Portrait streaming | Supports up to 6× zoom. Portrait mouse-follow and zoom still need confirmation on a physical device. |
| Android TV audio and video | Includes recovery for stalled audio or video. Long-session testing on the EF-61W is pending. |
| Sunshine startup | A reported DSX+ connection failure cleared on the older client before updating. v0.8.6 adds more specific error messages and recovery for a stale HTTPS port. The original cause is unconfirmed. |
| PC control through SimHub | Uses the companion, a matching PC-control key and the client allowlist. End-to-end testing from the projector is pending. |
| Language | English by default. **Magyar (WIP)** uses English where Hungarian text is unavailable. |

The [development status and backlog](FEJLESZTES-HU.md) compares the Cloud fork research with the released features and device tests.

[![AppVeyor Build Status](https://ci.appveyor.com/api/projects/status/232a8tadrrn8jv0k/branch/master?svg=true)](https://ci.appveyor.com/project/cgutman/moonlight-android/branch/master)
[![Translation Status](https://hosted.weblate.org/widgets/moonlight/-/moonlight-android/svg-badge.svg)](https://hosted.weblate.org/projects/moonlight/moonlight-android/)

[Moonlight for Android](https://moonlight-stream.org) is an open source client for NVIDIA GameStream and [Sunshine](https://github.com/LizardByte/Sunshine).

Moonlight for Android will allow you to stream your full collection of games from your Windows PC to your Android device,
whether in your own home or over the internet.

Moonlight also has a [PC client](https://github.com/moonlight-stream/moonlight-qt) and [iOS/tvOS client](https://github.com/moonlight-stream/moonlight-ios).

You can follow development on our [Discord server](https://moonlight-stream.org/discord) and help translate Moonlight into your language on [Weblate](https://hosted.weblate.org/projects/moonlight/moonlight-android/).

## Downloads
* **Unofficial DSX+ builds (WIP):** [release APKs and notes](https://github.com/PiCsabii02/Codex-Moonlight-DSXPlus/releases)
* [Google Play Store](https://play.google.com/store/apps/details?id=com.limelight)
* [Amazon App Store](https://www.amazon.com/gp/product/B00JK4MFN2)
* [F-Droid](https://f-droid.org/packages/com.limelight)
* [APK](https://github.com/moonlight-stream/moonlight-android/releases)

## Building
* Install Android Studio and the Android NDK
* Run ‘git submodule update --init --recursive’ from within moonlight-android/
* In moonlight-android/, create a file called ‘local.properties’. Add an ‘ndk.dir=’ property to the local.properties file and set it equal to your NDK directory.
* Build the APK using Android Studio or gradle

## Authors

* [Cameron Gutman](https://github.com/cgutman)  
* [Diego Waxemberg](https://github.com/dwaxemberg)  
* [Aaron Neyer](https://github.com/Aaronneyer)  
* [Andrew Hennessy](https://github.com/yetanothername)

Moonlight is the work of students at [Case Western](http://case.edu) and was
started as a project at [MHacks](http://mhacks.org).
