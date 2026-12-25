# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.5.1] - 2026-12-25

### Changed

- `Airsignal.initialize` no longer reports a rejected app id as an `AirsignalCollectAuthException`. The check now runs in the background and is logged as an error.
- Push setup starts from the last saved configuration and refreshes it in the background, so returning users register sooner.
- Requests to Airsignal give up sooner on a slow or unresponsive connection.
- Android: use current platform APIs for screen-close transitions and app version lookup on newer Android versions.

### Fixed

- `Airsignal.initialize` no longer waits for the network. Previously an unresponsive connection could keep an app on its splash screen for about 90 seconds.

## [0.5.0] - 2026-08-02

### Breaking

- Removed `Airsignal.apiDomain` / `Airsignal.apiBaseUrl`. The API host is fixed internally and is no longer readable or configurable.
- Removed `Airsignal.user.setExternalId`. Use `Airsignal.login(externalId)` / `Airsignal.logout()` instead.
- Removed `AirsignalPushSubscription.token`. Push tokens stay native-only; target sends with `subscriberId` / `externalId`.
- Removed non-product host APIs: `Airsignal.instance`, `AirsignalNotification.rawPayload`, `airsignalSdkVersion`, listener dispatch helpers, user cache helpers, and `Airsignal.debug` emit/forwarder methods. Keep `Airsignal.debug.setLogLevel`.

### Changed

- `Airsignal.login` / `Airsignal.logout` now fail loudly on error instead of silently succeeding; the cached identity only updates once the server confirms.
- More reliable notification engagement tracking.
- Logs and error messages are fully branded — failures never leak internal API details.
- Soft operational skips log at verbose only; default warn stays business-minimal.
- Android device `model` prefers the user-visible device name, then the OEM marketing name when needed, then the hardware model code.
- README is minimal and points to the hosted Flutter docs and account signup.

### Fixed

- Notification click callbacks now fire reliably when the app is opened from a background or killed state.
- Custom notification data is now delivered correctly to click and foreground listeners.
- Tapping a notification with a link no longer opens the app before the browser. The link now opens directly, and returning from the browser no longer forces the app into the foreground.
- Notification taps work on Android 12 and newer, where the system blocks the previous open path.
- Click engagement and open destination use one native processor (SDK tray → trampoline; system tray → inline). No host→trampoline handoff.
- Cold-start clicks emit once (native flush only; no Dart double-dispatch race).
- System-tray host dismiss runs only when the browser actually opened (not after app fallback).
- Android notifications request vibration permission and default sound + vibration together.
- Android posts to a vibrate-capable channel (`Airsignal Push`) so devices that already had an older channel still get vibration.

## [0.4.1] - 2026-07-28

### Changed

- More reliable push subscription syncing.
- Foreground tray notifications are shown by default.
- Notification body taps always open links in the browser.

### Removed

- The `openLaunchUrlAutomatically` initialize option (link opening is no longer configurable).

### Added

- Typed initialize errors so invalid or disabled apps fail clearly instead of silently.

## [0.4.0] - 2026-07-28

### Added

- `showNotificationOnForeground` option with a `preventDefault` hook to control foreground notifications.

### Changed

- `initialize` now only requires an `appId`.
- License updated to Modified MIT.

### Fixed

- Notification clicks no longer double-fire and always bring the app to the foreground.
- Image loading and link opening restricted to secure connections.
- Numerous stability and reliability improvements.

### Removed

- The `apiDomain` initialize option (the API host is fixed).

## [0.3.x] - 2026-07-28

### Changed

- Consolidated the public API into a single, consistent surface for identity, tags, and aliases.
- Simplified `initialize` to require only an `appId`.
- Rebranded the package and public API to Airsignal.
- Raised the minimum supported Flutter/Dart versions.

## [0.2.0] - 2026-07-28

### Added

- Tags, aliases, session tracking, and notification engagement reporting.

## [0.1.0] - 2026-07-28

### Added

- Initial release: thin Flutter facade with native Android push delivery.
