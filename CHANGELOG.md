# Changelog

All notable changes to AbsPhone.

## [3.4.3] — 2027-01-02

### Incoming calls on a locked phone
- **Full-screen calls are much more reliable.** A ringing call now opens its own lock-screen call screen and wakes the display, even on phones that ignored it before.
- **New checks in incoming call setup:** "Call pop-up" (makes sure the incoming-call notification still pops up and rings) and, on Xiaomi, Vivo and Oppo, a shortcut to "Show on lock screen" and "Pop-up windows in background".

### Fixed
- **The first call now goes through.** If the account was still reconnecting after the app was idle, the call waits a moment for it instead of failing; a call that gets no answer from the server is retried once automatically.

### Keypad
- **Edit the number anywhere.** The number now has a cursor: tap to move it, type or delete in the middle, and long-press to select, copy or paste.

### Recents
- **Swipe to switch tabs.** Swipe left or right on the list to move between All, Missed, Incoming and Outgoing.

### Contacts
- **Animated A–Z bar.** Slide along the letters: the bar lights up, the current letter grows, and a big bubble shows the letter beside your finger so it is never hidden.

### Design
- **Titles that really collapse.** The big title of Contacts, Recents and Settings moves up with the list and shrinks into the top bar, then grows back when you scroll to the top.
- **Pop animations.** Pages and the call screen grow out of the button you tap and shrink back into it when closed.

### Donate reminder
- Now shown once every 45 app opens, and no longer after every update.

> This update is required.

## [3.4.1] — 2027-01-01

### Call screen
- **More button.** The call screen now shows six buttons: Keypad, Mute, Speaker, Hold, REC and More. More opens Add call, Transfer, Merge and Swap.
- **Glowing background.** A soft light drifts slowly behind incoming and active calls: it breathes while ringing and calms down once connected.

### Keypad
- **Redial your last call.** With no number typed, the call button is no longer greyed out: the first tap fills in the number of your last call (incoming, outgoing or missed), the second tap calls it.

## [3.4] — 2027-01-01

### Design
- **Full screen.** The Android navigation bar is now transparent and lists scroll underneath it.
- **Titles stay visible.** When you scroll Contacts, Recents or Settings, the large title shrinks into the top bar instead of disappearing.
- **Smoother animations.** Pages slide in and out in the right direction with a soft spring, and cards move smoothly when calls are deleted or filters change.

### Settings, reorganised
- Settings is now short and grouped: **Donate** stays on top, then Appearance & language, Calls, Call recording, SIP account, Background & incoming calls, Backup & data, Help & about and **Developer info** (GitHub, source code, Facebook, Instagram).

### Call recording
- **Auto record is back.** Settings → Call recording → Auto record calls. It is **off by default**; when on, every call is recorded once it connects, and you can stop it during the call.

### Incoming calls
- **Incoming call setup.** On the first open after updating, AbsPhone asks for what Android needs so calls ring while the app is closed: notifications, no battery restriction, background data, full-screen calls, staying connected, and autostart on phones that have it. Also in Settings → Help & about.

### Contacts & search
- Letter headers stay pinned while you scroll contacts.
- Search highlights the part of the name or number that matches.
- Contact and call detail pages now list the recordings of that number.

### Donate reminder
- A short, polite donate reminder on the first open after an update, then once every 1,000 opens. Tap Later to close it.

> This update is required. From 3.3, it downloads and installs inside the app.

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
