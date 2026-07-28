# Agent prompt: Airsignal `setExternalId` (server + docs)

Paste this into an agent working on the **Airsignal backend/dashboard monorepo** (formerly Notify).

---

## Goal

Align server collect APIs + documentation with the Flutter SDK identity model:

- Public Flutter API: **`Airsignal.setExternalId(String id)`** / **`Airsignal.user.setExternalId(String id)`**
- **Not** `login(externalId)` — login-style naming confused auth with identity linking
- Push opt-in/out stays separate: `requestPermission` / `optIn` / `optOut` / `logout` (soft push unsub)

Do **not** invent breaking wire renames (`X-Notify-App-Id`, `/v1`, camelCase, `nsk_...` stay).

## Why this matters

Flutter SDK always persists and resends:

1. `subscriberId` (public)
2. `subscriptionId` (SDK-internal device UUID)
3. `fcmToken` when available
4. `externalId` when set via `setExternalId`

Server identity resolution **must** prefer device continuity over “externalId-only create”:

1. `subscriberId` if provided and exists for this app  
2. else same `subscriptionId` (device)  
3. else same `fcmToken`  
4. else same `externalId`  
5. else create  

So when a device already registered anonymously later calls `setExternalId('user_123')`, the upsert includes existing `subscriberId` + `subscriptionId` → server **updates that subscriber’s externalId**. It must **not** create a second subscriber merely because `externalId` is new.

## Required server/docs work

1. **Docs (`documentation.md` + OpenAPI)**  
   - Document SDK call as **setExternalId** (identity link), not login.  
   - Explicit use case: “Anonymous device → later setExternalId” with request body showing `subscriberId` + `subscriptionId` + `externalId`.  
   - Clarify: many devices may share one `externalId`; targeting may use `includeExternalIds` or `includeSubscriberIds`.

2. **Upsert safety (`POST /v1/subscribers`)**  
   - Keep priority order above.  
   - When request has `subscriberId` (or resolvable `subscriptionId`/`fcmToken`) **and** `externalId`:
     - Attach/update `externalId` on that subscriber.
     - If `externalId` already belongs to a **different** subscriber → keep `external_id_in_use` (or document merge policy if you intentionally support merge — default: reject clash).  
   - When request has **only** `externalId` and **no** `subscriberId` / `subscriptionId` / `fcmToken`:
     - Prefer **reject** with a clear error (`missing_device_identity`) instead of silently creating an empty audience user — SDK should always send device identity after init.  
     - If create-by-externalId remains for backend tools, gate it behind REST key auth, not App ID collect.

3. **Optional dedicated route (recommended DX)**  
   ```http
   PATCH /v1/subscribers/{subscriberId}
   X-Notify-App-Id: app_...
   { "externalId": "user_123" }
   ```
   and/or  
   ```http
   PUT /v1/subscribers/{subscriberId}/external-id
   { "externalId": "user_123" }
   ```  
   Semantics: require path `subscriberId`; never create; never resolve solely by the new externalId. Flutter can keep using upsert for now if this lands later.

4. **Logout / soft unsub**  
   - `POST /v1/subscribers/{id}/unsubscribe?pushOnly=true` must **not** clear `externalId`.  
   - Clearing externalId (if ever needed) is a separate explicit API.

5. **Dashboard copy**  
   - Label field as External ID (set by SDK `setExternalId`), not “login id”.

## Acceptance checks

- [ ] Anonymous register → `setExternalId` → same `subscriberId`, `externalId` updated  
- [ ] Two devices set same `externalId` → both devices under one subscriber (or documented multi-device model)  
- [ ] Clash: externalId owned by another subscriber → stable error, no silent steal  
- [ ] Collect App ID path cannot create orphan subscribers with zero devices when only externalId is sent  
- [ ] Docs + OpenAPI updated; no rename of `X-Notify-App-Id` / `notifyNotificationId`

## Out of scope

- Renaming header `X-Notify-App-Id`  
- Changing `nsk_` prefix  
- Flutter package work (already on `setExternalId`)
