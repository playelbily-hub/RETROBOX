# RETROBILY — Android starter (v0.1)

RETROBILY is a native Android/Jetpack Compose starter for a classic-console frontend.

## Included in this first build
- Retro-inspired dark UI
- Console selector: Game Boy/GBA, SNES, Mega Drive, Nintendo DS, PlayStation 1, Arcade, MAME and Nintendo 64
- Local multi-file picker with persistent read permission
- Basic local-library count
- On-screen retro controller mockup: D-pad, A/B/X/Y, Start and Select

## Important status
This is a frontend prototype, **not yet a functioning emulator**. It does not execute game files. Real gameplay requires integrating legally distributable emulator cores (for example through a compatible libretro-based implementation), implementing per-system core selection, controller input, audio/video rendering, save states and BIOS handling where required.

## Legal note
Import only game files and firmware/BIOS files that you are legally entitled to use. RETROBILY does not include games, BIOS files, copyrighted assets or download links.

## Build
1. Open this folder in Android Studio (recent stable version).
2. Let Gradle sync.
3. Build > Build Bundle(s) / APK(s) > Build APK(s).
4. Install the debug APK on an Android device for testing.

Package: `com.retrobox.app`
Minimum Android: 8.0 (API 26)
Target SDK: 35
