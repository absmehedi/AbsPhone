# Changelog

All notable changes to AbsPhone.

## [3.1] — 2026-12-30

### Added
- **In-call mini bar.** Leave the call screen during a call and keep using the app (keypad, contacts, recents, settings). A compact bar at the top shows the caller, a live call timer and signal bars. Tap it to return to the call.
- **Live signal bars** on the call screen and the mini bar, based on real call quality (packet loss, jitter, latency). Shows a neutral "Measuring…" state when no data is available yet.
- **Developer links** in About: GitHub, Facebook and Instagram.

### Improved
- Smooth, consistent animations across screens, dialogs and the mini bar.
- **Check for updates** now tells you the result: "You're up to date", the update dialog, or a connection error.

## [3.0]

### Changed
- Permanent app ID: `com.absphone.app`. Coming from 2.x, uninstall the old app first (back up your recordings).

### Added
- Automatic update check on launch. Required updates block the app until updated, but never interrupt an active call.
- **Settings → Check for updates.**

## [2.2]

### Added
- **Bluetooth call audio.** Talk through headsets and earbuds, pick the audio output from the call screen, automatic switching when a headset connects, and fallback to earpiece or speaker when it disconnects.
- **Permission welcome screen** explaining what each permission is for, asked once.
- **Settings → Background operation:** choose whether the app stays ready for calls in the background, with status for battery optimisation and notifications.
- Proximity sensor turns the screen off during earpiece calls.
- Haptic feedback on buttons, the dialpad, and call actions.
- Clearer call notifications with Answer, Mute and Speaker.

### Fixed
- The app now appears over the lock screen only while a call is ringing or active.

## [2.1]

### Added
- **Live balance** from amarip.net on the keypad. Refreshes on launch, after each call, and on tap.

### Improved
- Passwords are stored encrypted.
- Smaller and faster: app size reduced from 86 MB to 66 MB; calls and lists open faster.
- Permanent signing key, so future versions install as updates over the previous one.
