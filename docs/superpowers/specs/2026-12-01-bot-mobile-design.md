# hradar 0.13 Telegram Bot

User-approved scope: native inline mobile UI for one active profile; existing long
polling, GetMe owner gate, local recruiter DB and durable outbox. No webhook server,
AI, document export, concurrent TDLib accounts or complete Telegram kanban.

## Existing map / observed evidence

Application -> verified ProfileSession -> BotSettingsService -> BotService (getMe,
getUpdates, handler/outbox) -> HttpsBotGateway. BotUpdateHandler authorizes private
allowlisted users and /start opt-in. BotWorkspaceService already stores expiring
nonce-bound workflows and reuses RecruiterService/SubscriptionService, but only
legacy public channels. New local monitoring writes owner_inbox, not bot_outbox.
Java transport causes are collapsed to code0. Token-free curl and Java21 root
requests succeed; authenticated real-bot failure remains UNPROVEN, not diagnosed
as TLS or missing start call without evidence.

## Selected approach and alternatives

Extend existing Bot API and outbox, using one persistent menu message and short
versioned callbacks. Reuse shared source search, unified inbox/read, saved searches
and bookmarks behind a typed bot actor/scope facade. Keep legacy public paths for
compatibility, never broaden guests' private access. A wholesale bot rewrite or a
Mini App adds unrelated lifecycle/security work; merely adding buttons to old
commands leaves the modern inbox gap unresolved.

Main menu: Overview, Matches, Search, Saved searches/Tracking, Saved publications,
Settings. Do not expose Projects unless scoped aggregate privacy can be verified;
no placeholder project/document buttons. Search explicitly selects one granted
saved source and Telegram vs local archive, bounded pagination and cancellation.
Owner scope grants are explicit desktop choices stored in existing profile bot
configuration, default absent; guests retain only legacy permitted public data.
Modern notifications require an explicit owner scope/delivery opt-in and /start.

Persist menu nonce/message ID in existing serialized bot_workspace, no new DB.
Each successful transition rotates nonce, callbacks bind recipient + message + nonce;
double presses/old messages cannot mutate data. /start resets input, edits previous
menu if known. Outbox carries menu nonce and skips superseded menu payloads; separate
notifications are not removed. Handle edit-not-modified as success, missing/uneditable
menu by safe new send and best-effort old markup removal. No arbitrary deletes.

Safe diagnostic enums classify DNS/TLS/connect/request timeout/network/HTTP/API,
operation and retry timestamps; never retain raw transport exceptions, URLs or API
descriptions. Identity probe uses saved config but never a second getUpdates or send.
Keep fatal401, rate deadlines, cancellation and failed message retention explicit.

## Verification

Fake gateway/temp SQLite: polling/start, owner/guest denial, nonce/message replay,
edit/fallback, callbacks, input/cancel/restart, inbox/shared read/bookmarks/tracking,
scoped local delivery/revoke/retry/429/conflict and profile teardown. Full backend,
frontend/offline Playwright, Python safeguards and desktop production lifecycle.
Real bot /start, sleep/wake and two profiles need manual evidence. Version0.13 once.
