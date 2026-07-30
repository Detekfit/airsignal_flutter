# AGENTS.md — airsignal_flutter

Instructions for AI agents and humans making changes to this repository.

Read this file **before** editing architecture, public APIs, wire protocol,
branding, or licensing.

---

## 1. What this project is

| | |
|---|---|
| **Product** | **Airsignal** — hosted push-notification platform |
| **Company** | **Detekfit** (Airsignal is Detekfit’s product / entity line) |
| **Package** | `airsignal_flutter` — Flutter plugin SDK for **receive-side** push in host apps |
| **Version** | See `pubspec.yaml` (currently `0.4.1`) |
| **API host** | Always `https://api.airsignal.dev` (no custom domain on `initialize`) |
| **Platform status** | **Android = production path.** **iOS = stub** (mutating APIs → `unimplemented`) |

This SDK is Detekfit’s official Flutter client for **Airsignal**. The source is
public under a **Modified MIT** license (service-use condition), similar in
spirit to other hosted push SDKs.

Host apps depend on **this package only**. Airsignal owns push client bootstrap
(credentials come from the Airsignal API, not host `google-services.json`).

---

## 2. Ownership and license

- **License:** Modified MIT — see [`LICENSE`](LICENSE).
- Copyright **Detekfit**. Condition: substantial portions may only be used in
  connection with **Airsignal** services (Detekfit).
- Public repo + contributions are welcome under the same license (`CONTRIBUTING.md`).
- Publishing to **pub.dev** is allowed and expected for host install DX
  (`airsignal_flutter: ^x.y.z`).
- Do **not** commit secrets: `.env`, REST keys (`nsk_...`), real production
  `appId`s, tokens, or credentials.
- Do **not** re-license to plain MIT/Apache (that would drop the Airsignal
  service-use condition) without a Detekfit decision.
- Keep README / CONTRIBUTING / CHANGELOG license wording accurate.

---

## 3. Product principles (non-negotiable)

1. **Thin Dart** — Dart = facade + MethodChannel + models. No Dart `http`, prefs, or device_info.
2. **Native owns the real work** — register, sessions, heartbeat, engagement, push bootstrap, HTTP, persistence live on Android (Kotlin).
3. **Fixed API host** — `Airsignal.initialize(appId:)` only; always `https://api.airsignal.dev`.
4. **camelCase JSON** everywhere on the wire.
5. **App ID auth only** in the client — header `X-Notify-App-Id`. Never ship `nsk_...` REST keys.
6. **Soft unsubscribe only** — no hard-delete subscriber APIs; prefer `?pushOnly=true` for push opt-out.
7. **Hide subscription UUIDs** — persist push `subscriptionId` (and optional email subscription id) privately; expose only `subscriberId` to host apps.
8. **Android-first** — ship and test Android thoroughly; keep MethodChannel contract stable for future iOS.
9. **Airsignal branding** — user-facing docs, comments, logs, and public names say **Airsignal / push**, not competitor names, and not “Firebase / FCM” as product branding.
10. **Transport vs brand** — Google Messaging may remain as the **Android transport** (Gradle deps, `FirebaseMessagingService` subclass, `MESSAGING_EVENT`). That is an implementation detail. Do **not** remove it when “removing Firebase names.” Do **not** put Firebase/FCM in public API paths or primary JSON keys.

---

## 4. Branding & naming rules

### Prefer

| Concept | Canonical name |
|---|---|
| Config endpoint | `GET /v1/config/push` |
| Token field (wire) | `token` (preferred) + `pushToken` (transition dual-send) |
| Config JSON wrapper | `push` (then flat root; legacy `firebase` wrapper may still be parsed defensively) |
| Messaging service class | `AirsignalMessagingService` |
| Bootstrap helper | `AirsignalPushBootstrap` |
| Local token property | `storage.pushToken` (prefs key may still be legacy `"fcmToken"` for upgrade continuity) |
| Channel attach | `POST /v1/subscriptions` only (no `/devices`) |

### Avoid in public / docs / new wire

- Path `/config/firebase`
- Field `fcmToken` as the primary/outbound key
- Comments or README that market the product as “FCM SDK” or “Firebase SDK”
- Mentions of competing push SDKs by name in marketing docs

### Do not break

- Android dependency on `com.google.firebase:firebase-messaging` (and BOM) until a different transport exists
- Subclassing `FirebaseMessagingService` / `MESSAGING_EVENT` intent filter
- Stable header `X-Notify-App-Id` and fields like `notifyNotificationId` without a coordinated backend migration

---

## 5. Architecture

```
Host Flutter app
    │
    ▼
lib/ (thin Dart facade)
    │  MethodChannel / EventChannel
    ▼
Android Kotlin (source of truth for push + HTTP)
    │
    ├── AirsignalFlutterPlugin     — channel glue, launch intents, sanitize maps
    ├── AirsignalSdk               — coordinator (init, sync, session, engagement)
    ├── AirsignalApiClient         — HTTPS /v1 collect + engagement
    ├── AirsignalStorage           — SharedPreferences
    ├── AirsignalPushBootstrap     — programmatic push app options from API
    ├── AirsignalMessagingService  — receives push messages
    ├── AirsignalNotificationOpenReceiver — tray open / action / launchUrl
    ├── AirsignalClickTokens       — one-time click tokens
    ├── AirsignalIdentityParser    — upsert response → subscriber / push / email ids
    ├── AirsignalApiErrorParser    — collect-auth + flat API error codes
    ├── AirsignalSessionPayload    — session start/end JSON (durationSeconds)
    └── DeviceCollector            — device payload for upsert/heartbeat
    │
    ▼
https://api.airsignal.dev/v1/...
```

**iOS** (`ios/…/AirsignalFlutterPlugin.swift`): stub. Mutating methods and `initialize` should return clear `unimplemented` — never silent fake success.

---

## 6. Repository layout

| Path | Role |
|---|---|
| `lib/airsignal_flutter.dart` | Public exports |
| `lib/src/airsignal.dart` | Facade (`initialize`, lifecycle, subscription cache) |
| `lib/src/user.dart` | Identity / tags / aliases |
| `lib/src/notifications.dart` | Permission + listeners |
| `lib/src/platform/` | MethodChannel bridge |
| `lib/src/models/` | `notification_event`, `push_subscription` |
| `lib/src/debug.dart` | Log levels + redaction |
| `android/src/main/kotlin/.../` | Native implementation (see §5) |
| `android/src/main/AndroidManifest.xml` | Service + receiver + permissions |
| `android/src/main/res/` | Default status icon (`ic_stat_airsignal`) |
| `android/src/test/` | JVM unit tests (sanitize helpers, etc.) |
| `ios/` | Stub plugin |
| `example/` | Runnable sample (use `.env.example`, never commit real `.env`) |
| `test/` | Dart facade tests |
| `.github/workflows/ci.yml` | analyze / test / Android unit job |
| `CHANGELOG.md` | User-visible behavior changes |
| `LICENSE` | Modified MIT — Airsignal service-use condition |
| `AGENTS.md` | This file |

**Ship-critical Android files** (must stay tracked in git):

- `AirsignalMessagingService.kt`
- `AirsignalPushBootstrap.kt`
- `AirsignalNotificationOpenReceiver.kt`
- `AirsignalClickTokens.kt`
- `android/src/main/res/**`
- Example Gradle wrapper if CI runs `./gradlew` from `example/android`

---

## 7. Public Dart API (keep stable)

Primary surface:

- `Airsignal.initialize(appId: …, showNotificationOnForeground:)` — `https` `launchUrl` on body clicks always opens in the browser
- `Airsignal.user` — `setExternalId`, `setEmail` / `setName` / `setPhone`, tags, aliases, `subscriberId`
- `Airsignal.notifications` — `requestPermission`, click / foreground listeners
- `Airsignal.optOut` / `Airsignal.optIn`
- `Airsignal.pushSubscription`, `Airsignal.debug`

Patterns:

- Register notification listeners **before** `initialize` so cold-start opens are delivered.
- `preventDefault()` on foreground display must be called **synchronously** (native awaits briefly ~2s).
- Single public path per concern (no duplicate top-level aliases for the same action).

---

## 8. Airsignal HTTP wire (Android client)

Base: `{apiBaseUrl}/v1` with `X-Notify-App-Id: {appId}`, `User-Agent: airsignal_flutter/{version}`.

### Collect

| Method | Path | Notes |
|---|---|---|
| `GET` | `/config/push` | Push client options; **no** `/config/firebase` fallback |
| `POST` | `/subscribers` | Upsert user + push; body includes `token` + `pushToken` (transition dual-send) |
| `POST` | `/subscribers/{id}/heartbeat` | Includes `token`/`pushToken` when known |
| `POST` | `/subscribers/{id}/sessions` | `start` / `end`; end must include push `subscriptionId` + `durationSeconds` (usage accrues here, **not** heartbeat) |
| `POST` | `/subscribers/{id}/unsubscribe` | Optional `?pushOnly=true` |
| `PUT`/`DELETE` | `/subscribers/{id}/tags` | Requires registered subscriber |
| `PUT`/`DELETE` | `/subscribers/{id}/aliases[/{key}]` | Requires registered subscriber |
| `POST` | `/subscriptions` | Push-channel attach after upsert (**only** path; `/devices` unused) |

### Engagement

| Method | Path |
|---|---|
| `POST` | `/notifications/{notifyNotificationId}/events` |

### Token / config naming

- Outbound push token: preferred **`pushToken`**, also send short **`token`** (API dual-reads). Do **not** send deprecated `fcmToken`.
- Inbound dual-read: `token` → `pushToken` → `fcmToken`.
- Nested `device` short fields: prefer `appVer` / `sdkVer` / `country` (ISO-2) / `timezone` / `platform` (dual-write legacy `appVersion` / `sdkVersion`). On the backend, `country` updates the subscriber profile (`subscribers.country`); device subscriptions do not store a per-device `country` column.
- Upsert response may include `subscriber` (with `channels.push` / `channels.email`), `subscriptions[]`, and compat `device` / `devices` (push only, response parse). Persist push `subscriptionId` + optional email `subscriptionId` privately.
- Setting `email` on upsert may create/update an email-channel subscription (separate UUID).
- `POST /subscriptions` identity: include `subscriberId` and/or `subscriptionId` and/or `externalId` (at least one).
- `409` / `pushTokenInUse` on subscription attach → soft warn, refresh token, retry sync (does not fail initialize).
- Config response: prefer `{ "push": { apiKey, appId, projectId, gcmSenderId, storageBucket? } }`; parser may still accept legacy `firebase` wrapper or flat root for resilience.
- Field names like `gcmSenderId` are Google option keys required by the transport SDK — keep them inside the push config object; do not rename without backend + bootstrap coordination.

### Collect auth errors

All collect `/v1` failures may include camelCase:

```json
{ "error": { "code": "appNotFound", "message": "..." } }
```

| Condition | HTTP | `error.code` |
|---|---|---|
| Missing / blank `X-Notify-App-Id` | 401 | `invalidAppId` |
| App id not in DB | 404 | `appNotFound` |
| App disabled / inactive | 401 | `appDisabled` |

Flat `{ "error": "someCode" }` is also accepted (`error` string → code). Host apps must branch on `AirsignalErrorCode` / `AirsignalCollectAuthException.code` — never parse message text. `Airsignal.initialize` surfaces these as `AirsignalCollectAuthException` when `GET /config/push` fails collect-auth.

---

## 9. Android behavior expectations

- **Background / cold start:** rehydrate `appId` / `apiBaseUrl` from storage so token sync and engagement work before Dart `initialize`.
- **Clicks:** one-time tokens (`AirsignalClickTokens`); single emit path via activity; receiver brings UI forward without double `emitClick`.
- **Cold-start click delivery:** set `dartReady`, complete MethodChannel `initialize` (`result.success`), then `flushPendingClick` on a later main-loop pass — never invoke `onNotificationClick` in the same turn as `result.success` (shared channel can drop the event). Defer `launchUrl` open until after the click is queued.
- **Initialize gate:** `GET /config/push` runs during native `initialize`; collect-auth failures fail initialize with typed codes; 5xx on later heartbeat/subscription attach stay soft-warn.
- **HTTPS only** for notification images and `launchUrl` (body-click `https` `launchUrl` always opens; not host-configurable).
- **Foreground tray:** gated by `showNotificationOnForeground` (default **true**) + `ProcessLifecycleOwner`; honor `preventDefault`.
- **Channels:** do not delete/recreate the default notification channel (preserves user prefs).
- **Host FirebaseApp mismatch:** if a default push app already exists for a different project/sender, refuse rather than register a wrong-project token.
- **Tags/aliases** before registration → MethodChannel `not_registered` (no silent success).
- **Sessions:** ~30s grace on background (cancel if resume). Kill/detach flushes `type: end` immediately. Persist session start with `commit()`. End body: push `subscriptionId` + `durationSeconds` (0..86400). Heartbeat does **not** increase `totalUsage`. Soft-fail only.
- **Logs:** respect log level; redact tokens; don’t dump raw HTTP error bodies into info logs.

---

## 10. Security checklist

- [ ] No `nsk_...` in app code, examples committed to git, or docs as real values
- [ ] Only `appId` leaves the device for Airsignal collect auth
- [ ] `.env` gitignored; example uses placeholders / `.env.example`
- [ ] Click intents require one-time tokens (not forgeable static extras alone)
- [ ] Image / launchUrl restricted to `https`
- [ ] Modified MIT preserved (including Airsignal service-use condition); do not switch to plain MIT

---

## 11. How to change things safely

| Change type | Do |
|---|---|
| New host-facing Dart API | Keep thin; add native method; update facade tests + README + CHANGELOG |
| New HTTP endpoint | Add to `AirsignalApiClient` + call site in `AirsignalSdk`; camelCase; document in this file §8 |
| Rename wire field/path | **Coordinate with Airsignal backend first**; update client + CHANGELOG + this file |
| Branding scrub | Comments/docs/UI only — **never** delete Google Messaging transport by accident |
| iOS work | Implement same MethodChannel contract as Android; no fake success |
| Dependencies | Dart pubspec stays Flutter-only; Android may use Google Messaging BOM |

### Code comments (agents)

- **Default: no new comments** on code changes.
- Add a comment only when the reason is non-obvious and **high priority** (e.g. race, security, wire contract). Keep it **one short line**.
- Do not narrate what the next line does; do not leave long block explanations in diffs.
- Prefer updating this `AGENTS.md` / `CHANGELOG.md` for behavior notes instead of inline essays.

Before finishing a task:

1. `flutter analyze`
2. `flutter test`
3. Android compile / unit tests via example Gradle when native changed
4. Update `CHANGELOG.md` for user-visible behavior
5. Update this `AGENTS.md` if architecture or wire rules changed

---

## 12. What “production-ready Android” means here

Code quality alone is not enough. Before calling a release production-ready:

1. Ship-critical Kotlin + `res/` + CI wrapper files are **committed**
2. Backend accepts `GET /config/push`, `token`/`pushToken`, and `POST /subscriptions`
3. Device smoke: cold tap, warm tap, killed→tap, image push, `preventDefault`, action button
4. No secrets in the tree
5. License remains Modified MIT with the Airsignal service-use condition

Residual accepted risks (unless asked to harden): fire-and-forget tag/identity HTTP after local success; thin native unit coverage outside sanitize helpers; iOS stub.

---

## 13. Explicit non-goals

- Do not add custom `apiDomain` back to public `initialize`
- Do not reintroduce competitor SDK comparisons in README
- Do not implement hard-delete user APIs
- Do not grow Dart into a second HTTP stack
- Do not drop the Airsignal service-use license condition or dual-license without Detekfit decision
- Do not remove push transport libraries to satisfy branding

---

## 14. Quick commands

```bash
flutter pub get
cd example && flutter pub get && cd ..
flutter analyze
flutter test
# Native (from example/android, when wrapper present):
# ./gradlew :airsignal_flutter:compileDebugKotlin
# ./gradlew :airsignal_flutter:testDebugUnitTest
```

---

## 15. Contact / ownership

- **Copyright & license:** Detekfit
- **Product:** Airsignal
- **Package:** `airsignal_flutter`

When unsure, prefer: **read-only investigation → smallest native-first change → preserve wire + branding rules → keep Modified MIT (Airsignal service condition).**
