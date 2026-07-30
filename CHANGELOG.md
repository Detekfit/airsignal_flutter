# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Fixed

- **Notification Click Callbacks**: Resolved issue where clicking FCM notifications from background/killed state failed to trigger `Airsignal.notifications.addClickListener`.
- **Notification ID Parsing**: Extended `extractAirsignalNotificationId` to recognize `notificationId`, `id`, and snake_case variants in addition to `notifyNotificationId`.
- **Engagement Tracking**: Ensure click and delivery engagement events (`POST /v1/notifications/{id}/events`) are posted using `subscriptionId` even if `subscriberId` is pending.
- **Payload Parsing**: Improved Dart `AirsignalNotification.fromMap` to merge root map keys so `event.notification.additionalData` correctly delivers all custom send data.

## [0.4.1] - 2026-07-28

### Changed

- `POST /v1/subscriptions` for push-channel attach (**no** `/devices` fallback)
- Outbound token dual-send: preferred `pushToken` + short `token` (still no `fcmToken`)
- Nested `device` prefers `appVer` / `sdkVer` (dual-writes legacy `appVersion` / `sdkVersion`)
- Upsert response parsing: `subscriber.channels`, `subscriptions[]`, compat `device` / `devices`
- Persist optional email-channel `subscriptionId` privately (still not exposed on MethodChannel)
- `showNotificationOnForeground` default is now **`true`**
- Body-click `https` `launchUrl` always opens in the browser (not host-configurable)
- Soft-handle `409` / `pushTokenInUse` on subscription attach (refresh token + retry; never fails initialize)
- Cold-start click: complete `initialize` MethodChannel result before flushing pending `onNotificationClick`
- Session end sends push `subscriptionId` + clamped `durationSeconds` (removed legacy `usageSeconds` field); flush end on detach/kill; session prefs use `commit()`; fix retroactive session termination on app resume when timer was suspended in background.

### Removed

- Public `openLaunchUrlAutomatically` initialize argument

### Added

- Android unit tests for identity parser + device JSON field builders
- Typed collect-auth errors: `AirsignalErrorCode` / `AirsignalCollectAuthException` (`invalidAppId`, `appNotFound`, `appDisabled`)
- `initialize` fails when `GET /v1/config/push` returns collect-auth errors (no silent success)

## [0.4.0] - 2026-07-28

### Added

- `openLaunchUrlAutomatically` initialize flag (default `true`)
- Android: await Dart `preventDefault` before posting a foreground tray
- Android: `ProcessLifecycleOwner` foreground detection for tray gating
- Android: `fallbackToSettings` opens app notification settings when appropriate
- Android unit tests for payload sanitization helpers
- CI Android unit-test job

### Fixed

- Warm notification taps no longer double-fire click / CTR / launchUrl (single activity delivery path)
- Click intents require a one-time token issued when the tray notification is posted
- Host FirebaseApp project mismatch is detected and refused (no silent wrong-project token)
- `preventDefault` decision timeout raised to 2s
- Action-button taps dismiss the tray notification
- Image / launchUrl open restricted to `https`
- API error logs no longer embed response bodies or bypass log-level routing
- iOS `initialize` returns `unimplemented` (Android-only honesty)
- Example cleartext traffic flag removed; CI writes `local.properties`; Gradle wrapper tracked
- Background push: rehydrate `appId` / `apiBaseUrl` from storage so token sync and engagement work without Dart `initialize`
- Warm notification taps always bring the host activity to the foreground
- Tags/aliases MethodChannel errors with `not_registered` instead of silent success
- Concurrent `syncSubscription` queues a follow-up resync instead of dropping updates
- Session end is delayed until the 30s grace window expires (no unpaired end/start)
- Notification channel is never deleted/recreated (preserves user preferences)
- Host apps can override the status-bar icon via `notification_icon` / `ic_notification`
- Bounded HTTPS image download with size limits and timeouts
- Native logs respect configured log level

### Changed

- Version **0.4.0** — Android-first; iOS documented as stub until APNs
- `Airsignal.initialize` takes `appId` only for the API — always uses `https://api.airsignal.dev` (no custom `apiDomain`)
- Collect wire: `GET /v1/config/push`; request bodies use `pushToken`
- License: **Modified MIT** (Airsignal service-use condition; see `LICENSE`)
- Docs describe Airsignal as the hosted push platform (no “self-hosted” wording)
- iOS mutating MethodChannel calls return `unimplemented` instead of fake success
- Docs no longer compare to third-party push SDKs by name
- Example loads only `.env.example` as a Flutter asset
- Align podspec / User-Agent version strings with `0.4.0`

### Removed

- Public `apiDomain` initialize argument
- Legacy `ios/notify_flutter` package leftover from the Notify rebrand

## [0.3.4] - 2026-07-28

### Changed

- Updates the minimum supported SDK version to Flutter 3.44 / Dart 3.12
- Migrates Android plugin to built-in Kotlin (no longer applies Kotlin Gradle Plugin)

## [0.3.3] - 2026-07-28

### Changed

- `Airsignal.initialize(appId:)` — `apiDomain` is **optional**; defaults to `api.airsignal.dev` → `https://api.airsignal.dev`
- Removed required `apiBaseUrl` from the public initialize API

## [0.3.2] - 2026-07-28

### Changed

- Single API path per concern (no top-level duplicates of `Airsignal.user`):
  - Identity: only `Airsignal.user.setExternalId`
  - Push soft-unsub: only `Airsignal.optOut` / `Airsignal.optIn` (removed `logout`)
  - Tags: only `addTags(Map|List)` (removed `addTag`)
  - Aliases: only `addAliases(Map)` (removed `addAlias(key:, value:)`)

## [0.3.1] - 2026-07-28

### Fixed

- Example app no longer lists gitignored `.env` under `flutter: assets` (CI `asset_does_not_exist`)

### Changed

- Identity API: only `Airsignal.user.setExternalId(id)` (replaces `login(externalId)`)

## [0.3.0] - 2026-07-28

### Changed

- **Rebrand** package and public Dart API: `notify_flutter` / `Notify` → `airsignal_flutter` / `Airsignal`
- Class prefixes `Notify*` → `Airsignal*` (`AirsignalUser`, `AirsignalNotification`, …)
- Docs, logs, example app, and native package ids updated to Airsignal

### Unchanged (wire protocol)

- Collect header still `X-Notify-App-Id`
- REST key prefix still `nsk_...` (server/send only — never in the app)
- Paths still `/v1/...`; JSON still camelCase including `notifyNotificationId`

## [0.2.0] - 2026-07-28

### Changed

- Collect contract aligned with Airsignal docs / OpenAPI: `pushEnabled` (not `subscribed`), dedicated tags/aliases, sessions, engagement events
- Soft unsubscribe uses `?pushOnly=true` for push opt-out / logout (email channel unchanged)
- Upsert always resends public `subscriberId` + SDK-internal `subscriptionId` (device UUID hidden from host apps)

### Added

- `Airsignal.user.addTag(key:, value:)` / `addTags({...}|[...])` / `removeTags`
- `Airsignal.user.addAlias(key:, value:)` / `addAliases({...})` / `removeAlias(key)`
- `Airsignal.user.setPhone`, `Airsignal.user.subscriberId`
- Session start/end on app resume/pause; heartbeat includes `pushEnabled` + locale/timezone
- Notification engagement: `received` / `clicked` / `buttonClicked` via `POST /v1/notifications/{notifyNotificationId}/events`

## [0.1.0] - 2026-07-28

### Added

- Thin Dart MethodChannel facade; native owns FCM, Airsignal `/v1` HTTP, persistence, heartbeats
- Dart pubspec depends only on `flutter` (MethodChannel facade; no third-party Dart deps)
- `Airsignal.initialize(appId:, apiBaseUrl:)` — both required; forwarded to native
- `Airsignal.login` / `logout`, `Airsignal.user.setEmail` / `setName`
- `Airsignal.notifications.requestPermission`, click + foreground will-display listeners
- Native FCM via programmatic `FirebaseOptions` from `GET /v1/config/firebase`
