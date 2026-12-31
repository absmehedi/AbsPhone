# Changelog

All notable changes to AbsPhone.

## [3.3] — 2026-12-31

### Everything is free now
- **Premium has been removed.** Call recording, multiple SIP accounts, call transfer, conference, call blocking, speed dial and widget, backup and export, themes, app icons and ringtones are now free for every user. We want AbsPhone to be useful to everyone, so no feature sits behind a payment any more. Thank you to everyone who supported the app.

### Added
- **In-app updates.** Updates download inside the app with a progress bar and install in one tap. Android asks once for permission to install updates.
- **Donate** (Settings → Donate), if you would like to support development: worldwide with PayPal, or from Bangladesh with Bangla QR / bKash.
- **Language** (Settings → Language): English by default, Bengali when you choose it.
- **Privacy policy** (Settings → About → Privacy policy): what AbsPhone stores on your phone and what it sends.
- **Recording notice** before each recording, reminding you to tell the other person. You can turn it off in Settings.
- **Email support** in Settings.

### Improved
- **Balance is optional.** Turn the amarip.net balance on or off in Settings → General → Show balance.
- **Signal bars from the start of a call**, based on your Wi-Fi or mobile signal while calling, then on real call quality once connected.
- Signal bars on the green in-call mini bar are now easier to see.

> Coming from 3.1: this update is required. 3.1 opens the download in your browser; from 3.3 onward updates install inside the app.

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
