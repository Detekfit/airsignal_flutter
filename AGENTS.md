# AGENTS.md — airsignal_flutter

Read before changing public APIs, wire contracts, branding, or licensing.

This file is for **maintainers and coding agents**. Host apps should use
[`README.md`](README.md). Do **not** copy internal lexicon terms into README,
CHANGELOG marketing text, logs, or host-facing comments.

---

## 1. Product

| | |
|---|---|
| **Product** | **Airsignal** — hosted push for mobile apps |
| **Company** | **Detekfit** |
| **Package** | `airsignal_flutter` — receive-side Flutter plugin |
| **Version** | `pubspec.yaml` |
| **Ship focus** | Android production path · iOS stub (`unimplemented`, never fake success) |

Host apps depend on **this package only**. Airsignal owns client bootstrap;
hosts do not ship third-party push config files for Airsignal.

---

## 2. License & secrets

- **Modified MIT** — [`LICENSE`](LICENSE). Substantial use only with **Airsignal** services.
- Public repo + contributions OK under the same license.
- Never commit `.env`, REST keys (`nsk_…`), real production `appId`s, or credentials.
- Do not drop the Airsignal service-use condition without a Detekfit decision.

---

## 3. Non-negotiable principles

1. **Thin Dart** — facade + MethodChannel + models only (no Dart HTTP / prefs / device APIs).
2. **Native owns work** — register, session, heartbeat, engagement, bootstrap, HTTPS, persistence on Android.
3. **Fixed collect origin** — `initialize(appId:)` only; host never chooses domain. Origin lives in a **private** constant — not a public getter, not logs, not example UI.
4. **camelCase JSON** on the wire.
5. **App ID auth only** in the client — header `X-AirSignal-App-Id`. Never ship `nsk_…`.
6. **Soft opt-out only** — prefer `unsubscribe?pushOnly=true`.
7. **Hide channel UUIDs and push tokens** — persist push (and optional email) `subscriptionId` and delivery tokens privately; expose `subscriberId` only.
8. **Android-first** — keep MethodChannel stable for future iOS.
9. **Brand = Airsignal / push** — public docs, logs, comments, and API names. Never market transport vendors or competitor SDKs as the product.
10. **Logs stay branded** — redact tokens, collect host, full URLs, and `/v1` paths (`AirsignalLogSanitizer` / Dart redact). Prefer “couldn't reach Airsignal”.

---

## 4. Public surface (stable)

- `Airsignal.initialize(appId:, showNotificationOnForeground:)`
- `Airsignal.login` / `logout` · `user` · `notifications` · `optIn` / `optOut`
- `pushSubscription` (`subscriberId`, `optedIn`) · `debug.setLogLevel`
- Listeners **before** `initialize` (cold-start opens).
- `preventDefault()` on foreground display must be **synchronous**.
- Body-click `https` `launchUrl` always opens in the browser.
- Do **not** expose push tokens, raw platform payloads, dispatch helpers, or debug emit APIs.

---

## 5. Layout (high level)

```
Host app → lib/ (thin facade) → MethodChannel
                ↓
         Android Kotlin (source of truth)
                ↓
         Airsignal collect (private origin)
```

Important paths: `lib/`, `android/src/main/kotlin/.../`, `ios/` (stub), `example/`, `test/`, `CHANGELOG.md`, `LICENSE`.

Ship-critical native units stay tracked: messaging service, push bootstrap, open receiver, click tokens, `android/src/main/res/**`, example Gradle wrapper when CI needs it.

---

## 6. Behavior expectations (Android)

- Cold start: rehydrate app id + origin from storage before Dart `initialize`.
- Clicks: one-time tokens; SDK tray → trampoline `PendingIntent` → engage then URL XOR app; cold-start = `result.success` then later `flushPendingClick` (never same turn). Cleanest open needs data-only Android sends (no FCM `notification` block).
- Init is local only: `initialize` must never wait for HTTP (hosts await it before `runApp`). Config fetch, collect-auth check and register run in the background; failures are logged.
- Push config: saved options first, one background refresh per process; network only when nothing usable is saved.
- HTTPS only for images / `launchUrl`.
- Foreground tray: `showNotificationOnForeground` (default true) + lifecycle; honor `preventDefault`.
- Do not delete/recreate the default notification channel.
- If a host already has a **different** default push project/sender, refuse (no wrong-project token).
- Tags/aliases before registration → `not_registered`.
- Sessions: ~30s background grace; kill flushes `end` with `subscriptionId` + `durationSeconds`; heartbeat does not accrue usage.

---

## 7. Security checklist

- [ ] No `nsk_…` in tree / examples
- [ ] Only public `appId` for collect auth
- [ ] No secrets in tree; example uses a public demo `appId` only (never `nsk_…`)
- [ ] Click intents need one-time tokens
- [ ] Image / launchUrl = `https` only
- [ ] Modified MIT + service-use condition preserved
- [ ] No collect host / wire paths in host-facing logs or README

---

## 8. Change safely

| Change | Rule |
|---|---|
| Host Dart API | Thin + native method + facade tests + README + CHANGELOG |
| New collect route | `AirsignalApiClient` + `AirsignalSdk`; camelCase; update §9 lexicon |
| Wire rename | Coordinate backend first |
| Brand scrub | Docs/UI/logs only — **never** delete the delivery stack (see §9 `T0`) |
| iOS | Same MethodChannel contract; no fake success |
| Deps | Dart pubspec = Flutter only |

**Comments:** default none. One short line only for high-priority non-obvious races / security / wire. Prefer this file + CHANGELOG for behavior notes.

**Before finish:** `flutter analyze` · `flutter test` · Android unit tests when native changed · CHANGELOG if user-visible · update §9 if wire/ops rules changed.

---

## 9. Agent ops lexicon (internal)

> **For coding agents only.** Expand these codes when editing native/wire code.
> Do **not** spell vendor stacks, legacy field names, or collect host in README,
> public API docs, CHANGELOG blurbs, or user-visible logs.
> Humans maintaining the product: treat this section as opaque; follow §3–§8
> and read the Kotlin sources when unsure.

| Code | Meaning for agents (compact) |
|---|---|
| `ORIG` | Fixed collect origin in private Dart `_apiBaseUrl` + native storage; never public getter; never log host/URL/`/v1…` |
| `AUTH` | Collect header `X-AirSignal-App-Id`; errors `invalidAppId` / `appNotFound` / `appDisabled` (nested or flat `error`) |
| `W-CFG` | `GET /v1/config/push` only; parse `push` → flat → legacy wrapper; keep transport option keys inside object (`apiKey`,`appId`,`projectId`,`gcmSenderId`,`storageBucket?`) |
| `W-UPSERT` | `POST /v1/subscribers`; send `pushToken`+`token`; no `externalId` on routine sync; dual-read inbound `token`→`pushToken`→legacy |
| `W-LOGIN` | `POST …/login` · `POST …/logout` |
| `W-HB` | `POST …/heartbeat` with token fields when known |
| `W-SESS` | `POST …/sessions` `start`/`end`; end needs push `subscriptionId` + `durationSeconds` |
| `W-OPT` | `POST …/unsubscribe?pushOnly=true` for push opt-out |
| `W-TAG` / `W-ALS` | Dedicated tags/aliases routes; require registered subscriber |
| `W-ATT` | Channel attach = `POST /v1/subscriptions` **only** (no devices alias in client) |
| `W-ENG` | `POST /v1/notifications/{id}/events` · types `clicked`/`buttonClicked` only · id key prefer `airsignalNotificationId` (dual-read legacy) |
| `DEV` | Nested `device`: prefer `appVer`/`sdkVer`/`country`/`timezone`/`platform`; dual-write legacy `appVersion`/`sdkVersion` |
| `ID-HIDE` | Persist push (+ optional email) `subscriptionId` and delivery tokens privately; MethodChannel exposes `subscriberId` (+ `optedIn`) only — never `token`/`pushToken` |
| `T0` | Android **delivery stack** must stay: Gradle messaging artifact + BOM, service subclass + messaging intent filter, programmatic app options from `W-CFG`. Brand scrub ≠ remove `T0`. Prefs may keep legacy token key for upgrades only. |
| `T0-GUARD` | Host default push app for another project/sender → refuse |
| `L-SAFE` | All log sinks through sanitizer/redact; MethodChannel errors branded |

**Non-goals:** custom public API domain · competitor comparisons in README · hard-delete user APIs · second HTTP stack in Dart · removing `T0` for branding · relicensing without Detekfit.

**When unsure:** read-only investigate → smallest native-first change → keep `ORIG`/`AUTH`/`T0`/`L-SAFE` → preserve Modified MIT.
