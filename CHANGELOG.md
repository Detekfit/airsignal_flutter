# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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

- OneSignal-style architecture: thin Dart MethodChannel facade; native owns FCM, Airsignal `/v1` HTTP, persistence, heartbeats
- Dart pubspec depends only on `flutter` (MethodChannel facade; no third-party Dart deps)
- `Airsignal.initialize(appId:, apiBaseUrl:)` — both required; forwarded to native
- `Airsignal.login` / `logout`, `Airsignal.user.setEmail` / `setName`
- `Airsignal.notifications.requestPermission`, click + foreground will-display listeners
- Native FCM via programmatic `FirebaseOptions` from `GET /v1/config/firebase`
- Never embeds REST keys (`nsk_...`) — App ID only for collect APIs
