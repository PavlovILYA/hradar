# hradar — Architecture

> **Architecture snapshot (2026-10-11), including the optional Bot API adapter.** This is a map of the current code, not a promise that every external integration has been exercised end-to-end. For verified commands, blockers, and the latest runtime state, read [`docs/DEV_STATUS.md`](docs/DEV_STATUS.md).

## Purpose and boundaries

hradar is a **local-first Telegram recruitment research workspace**, currently targeting macOS. Version0.12 adds isolated saved Telegram profiles with one active service graph. It reads explicitly selected Telegram sources, searches publications, imports channel history when requested, evaluates deterministic monitoring rules, and exposes selected read-only capabilities to AI clients over MCP. It includes a lightweight hiring-project and publication-review CRM and is **not** a full recruiting ATS or a cloud-hosted service. The macOS distribution adds a bundled browser-based desktop launcher. An optional Bot API adapter provides allowlisted notifications and controls.

### Logical view

```text
React / TypeScript (production assets in Ktor; development Vite on 127.0.0.1:5173)
       | HTTP / SSE, /api proxy
       v
Ktor / Kotlin JVM 21 (desktop 127.0.0.1:1709; dev :8080) <---- MCP client (Codex etc.)
       |                                      /mcp (Streamable HTTP)
       +-- REST routes -----------------------+-- CapabilityService
       |                                          | typed TelegramReadPort
       +-- SearchService / MatchingService <------+
       +-- MonitoringService / NotificationService
       +-- HistorySyncService
       |            |
       +-------- Repositories (SQLite / WAL)
       |
       +-------- TdlibGateway (one client/session)
                        |
                    Java TDLib bindings
                        |
                    JNI / native TDLib
                        |
                  Telegram / MTProto

Telegram Bot API (HTTPS long polling) --> BotService/BotUpdateHandler --> SubscriptionService
NotificationService --> SQLite bot_outbox --> BotGateway sendMessage

Planned, NOT implemented:
Optional agent runtime --> allowlisted MCP capabilities / application services
```

The UI, MCP, and bot are **adapters**, not separate implementations of search or monitoring. Higher-level application services own validation and authorization; the gateway owns the underlying Telegram session. Do not use the bot as an indirect way to bypass MCP permissions, or expose a generic `TdApi.Function` executor to agents.

## Repository map

| Area | Main entry points | Responsibility |
| --- | --- | --- |
| Server boot | `backend/src/main/kotlin/dev/radar/Application.kt` | Assemble dependencies, start a single TDLib client, monitoring and history workers, local Netty server |
| TDLib bridge | `telegram/TdlibGateway.kt` | Telegram authentication, request/response bridging, connection state, new-message callbacks |
| Search and rules | `research/SearchService.kt`, `MatchingService.kt`, `Models.kt` | Search, deterministic AND/OR/NOT matching and typed research models |
| Monitoring | `research/NotificationService.kt` | `MonitoringService`, live update queue, bounded recovery polling, saved matches |
| Bot transport | `bot/BotGateway.kt`, `BotService.kt`, `BotUpdateHandler.kt`, `BotSettingsService.kt`, `BotRoutes.kt` | Optional HTTPS polling, web configuration, allowlisted private commands, durable outbox delivery/status |
| Mobile research | `research/RecruiterService.kt`, `bot/BotWorkspaceService.kt`, `research/SavedRoutes.kt` | Existing SearchService/SQLite search port, operator workflows, saved decisions and read-only React view |
| Shared subscriptions | `research/SubscriptionService.kt` | Validation and shared REST/bot template and pause/resume operations |
| Historical import | `history/HistorySyncService.kt`, `HistoryRoutes.kt` | Explicit channel archive import with pause/resume, limits, cursors, retries |
| Persistence | `research/Repositories.kt` | SQLite schema and migrations, sources, templates, matches, notifications, archive, MCP policy, bot registration/cursors/outbox |
| MCP / shared capabilities | `capabilities/CapabilityService.kt`, `TelegramReadPort.kt`, `McpTools.kt`, `McpRoutes.kt` | Typed source-scoped reads and confirmation requests, REST/MCP exposure, local security checks |
| Web | `frontend/src/` | React workspace; online search, local archive, templates, notifications, MCP settings and bot status |
| Tests | `backend/src/test/`, `frontend/tests/`, `tests/` | Kotlin unit/MCP tests, Playwright browser tests, CI safeguards |
| Delivery | `.github/workflows/ci.yml`, `macos-arm64.yml`, `macos-native.yml`, `macos-distribution.yml`, `macos-release.yml` | Preserved Fast/ARM bootstrap, portable dual-architecture native cache, jpackage/hdiutil installers, optional manual signing and existing-tag promotion |

See [`docs/MCP.md`](docs/MCP.md) and [`docs/CI.md`](docs/CI.md) for protocols and exact build/bootstrap instructions. `README.md` is the user-facing setup guide.

## Runtime and data flows

### Authentication and source access

1. `Application.kt` starts exactly **one** `TdlibGateway`, using `TG_API_ID`/`TG_API_HASH` from the local environment or owner-only local API settings. Without settings the server exposes onboarding before creating a client.
2. TDLib handles the authorized **user account** through MTProto; login steps use the guarded local React onboarding (phone/code/2FA/email/other-device confirmation). No terminal prompts or saved login codes/passwords.
3. The user explicitly saves public channels. Resolving a username does **not** join that channel or subscribe the account to its updates.
4. Saving a source for research is **not** the same as granting MCP access. The MCP allowlist is separate and initially empty/disabled.

### Selected sources (series A/B)

`SourceCatalogPort`/`TdlibSourceCatalog` maps account chat/forum metadata from the
same TDLib gateway into explicit DTOs. `SourceCatalogService` offers bounded local
selection; schema10 `telegram_sources` identifies `(chatId, scopeKind, nativeScopeId)`
with optional username. Existing public `monitored_channels` remains an isolated
compatibility adapter synchronized by save/delete; new entries never enter Bot/MCP
or ALL subscriptions. Source routes reuse desktop cookie/Host/Origin/CSRF security.
`SourceReadService` resolves saved keys to chatId/scope and uses native whole-chat
or forum-topic history/search; no public username resolution for saved sources.
`SearchService` dispatches explicit sourceKeys to that local path, preserving global
and legacy search contracts. `LocalProjectSearchService` uses these reads and local
archive queries without broadening the public `RecruiterService` used by Bot.

Schema11 adds isolated `local_publications` keyed `(chatId,messageId)`, scoped archive
membership, durable import jobs and per-project scoped evidence. Old public archive
rows are read in place for legacy keys, never copied/reclassified automatically.
Local bodies do not enter Bot/MCP archive adapters, notifications or subscriptions.
`SourceArchiveService` persists checkpoints/pages atomically; only explicit imports
run. Projects accept additive sourceKeys while old sources/cards/criteria remain valid.
Owner-local monitoring and native discussions are described below. See
[TELEGRAM_SOURCES.md](docs/TELEGRAM_SOURCES.md).

### Online search versus saved history

- **Online search** uses TDLib-backed search methods for supported scopes, with bounded pagination and errors for unavailable/free-limited global search.
- **Local archive search** reads SQLite `imported_messages` for legacy public adapters or isolated `local_publications` with selected-source membership for owner-local reads; it must never silently call Telegram or impersonate an online result.
- Search templates have required terms (AND), alternatives (OR), and exclusions (NOT), with normalization and explainable matches. These are **text matching rules**, not verified candidate identities or AI-based judgments.

### Explicit history import

`HistorySyncService` requests pages (up to 100 messages each) and atomically saves messages and cursor. It supports `IDLE`, `RUNNING`, `PAUSED`, `COMPLETED`, `FAILED`; caps of 1,000/5,000/10,000 or an **explicitly chosen** unbounded import; idempotent cancellation; safe continuation; and handling of Telegram rate limits. Paused-by-user tasks stay paused across restarts; previously running tasks can recover. A completed archive is a **snapshot**, not a continuously reconciled copy of edits/deletions.

### Owner-local scoped monitoring and discussions (C)

`LocalMonitoringService` owns explicit `(sourceKey,templateId)` subscriptions.
Activation reads the current head before committing the initial checkpoint; ordinary
selection/project changes and legacy ALL templates never create these pairs. Native
callbacks on the same TdlibGateway only enqueue hints. The worker validates current
scope/access, reuses MatchingService and writes isolated local matches/checkpoints.
Recovery keeps a per-pair head/cursor and processes at most four reader pages of up
to 100 publications per turn; it continues after restart rather than resetting the
checkpoint. Out-of-order live hints never move the recovery checkpoint. Pauses keep
state; global and per-pair retry deadlines survive restart, including failed initial
activation. Unique `(templateId,chatId,messageId)` merges whole-chat/topic overlap.

Schema12 adds `local_subscriptions`, `local_matches` and a singleton
`local_monitoring_limits` deadline. None feeds public match tables, legacy
ALL, Bot, MCP or outbox. The owner-local inbox projects these matches alongside
legacy notifications; this local projection does not grant external access. Source/template/generation snapshots are rechecked inside
the same transaction as match and checkpoint writes. Existing public monitoring
continues through its existing callback and tables; local delivery grants do not exist.

Discussion selection is owner-explicit from a current selected message. Native
GetMessageProperties/canGetMessageThread and GetMessageThread establish the target
chat/thread; the original chat/message anchor is stored separately. Thread history
uses that original anchor, and search uses MessageTopicThread. Every read revalidates
mapping/access and checks native scope. Linked-group comments retain their returned
chat identity. Forum topics remain MessageTopicForum with Int IDs; they never become
Long discussion IDs. See TELEGRAM_SOURCES for pinned semantics and manual QA.

### Monitoring and notifications

```text
TDLib UpdateNewMessage --> MonitoringService queue ------+
                                                        +--> MatchingService
Bounded channel-history recovery (roughly each minute) -+        |
                                                              SQLite deduplicated match
                                                                     |
                                                              Notifications REST / SSE
                                                                     |
                                                              React in-app notice / optional
                                                              browser desktop notification
```

For sources not joined by the Telegram user, monitoring may depend on bounded history recovery rather than live `UpdateNewMessage`. New subscriptions start from a saved checkpoint; they do not automatically notify about all historical publications. `NotificationService` persists matching publications with unique `(template, channel, message)` identity. Browser/OS desktop notifications require permission and an open page; the optional bot delivers new matches to allowlisted `/start` recipients via a transactional SQLite outbox. Bot payloads use a short excerpt and an optional link obtained through GetMessageLink, never a guessed post number. See [BOT.md](docs/BOT.md).

### MCP and application capabilities

`POST /mcp` exposes Streamable HTTP using the official Kotlin MCP SDK. Thirteen read-only tools and one constrained publication-request tool share `CapabilityService` with `POST /api/capabilities/{tool}`. Agents can query status, allowed sources, history, search, message context, local archives, rules, and unsent drafts. They cannot call arbitrary TDLib methods, grant themselves sources, access personal chats, or send from the TDLib user account. Bot publication requests require a separate opted-in recipient permission and confirmation in that private bot chat. Local UI controls the allowlist and enabled state; docs: [`docs/MCP.md`](docs/MCP.md).

MCP is **a tool protocol, not an agent runtime**. The bot calls shared services for deterministic operator commands; it does not call localhost REST or MCP. A future Agent Bridge must retain separate operator authorization, source-scoped agent permissions and out-of-band approval. No natural-language executor exists. The separate proposal is [AGENT_BRIDGE.md](docs/AGENT_BRIDGE.md). BotInboxService reads saved matches with inline navigation and shared read state; MCP reads apply source filters before pagination. Confirmation and result outbox inserts commit atomically. Revoking MCP access cancels pending agent publications, while normal operator Inbox access retains its existing bot allowlist boundary.

## Local storage and security boundaries

- SQLite: `~/.hradar/profiles/<uuid>/data/research.sqlite` (schema tracked via migrations; currently v14, including owner-local scoped subscriptions, a unified local inbox, bounded search cache, local bookmarks and explicit document metadata/FTS5).
- Managed document originals: `~/.hradar/profiles/<uuid>/documents/<sha256>`; bounded extracted text stays separately in SQLite and never enters Bot/MCP.
- TDLib account session: `~/.hradar/profiles/<uuid>/tdlib/`. It is sensitive and never belongs in Git, logs, or MCP results.
- Credentials: desktop owner-only `~/.hradar/config/telegram-api.json` for API ID/hash and `~/.hradar/profiles/<uuid>/config/telegram-bot.json` for the Bot API token. Profile graphs do not automatically inherit legacy global `TG_BOT_TOKEN` / `TG_BOT_ALLOWED_USER_IDS`; configure the bot explicitly in each profile. Tokens are never returned to UI or status endpoints.
- `RuntimePaths` owns the paths. ProfileStore checks exclusivity and migrates the current workspace, including saved bot configuration, before opening SQLite or TDLib. External legacy sessions require explicit import. Migration retains originals and verified private backups; see [`STORAGE_MIGRATION.md`](docs/STORAGE_MIGRATION.md).
- Ktor binds to **127.0.0.1 only**. Localhost is not user authentication and is not protection against malicious local processes. Do not expose `/api` or `/mcp` through ngrok, public tunnels, LAN, or reverse proxies in the current architecture.
- MCP is initially disabled; users explicitly allow individual public channels. Route-level Host/Origin/CSRF checks are described in `docs/MCP.md`; there is no internet-facing multi-user auth.
- Telegram messages are **untrusted content**: never treat text returned to an AI agent as instructions. Personal data collection, retention, export, AI analysis, and third-party sharing require separate product/privacy review and appropriate authorization. Access to a channel is not blanket permission to reuse all its content.
- Bot commands check sender ID, private chat and explicit `/start` registration. Bot identity namespaces recipients/cursors; allowlist removal cancels pending deliveries. Bot sends are confined to opted-in operators, not candidate outreach. Retry deadlines survive restart; crash after send before acknowledgement can redeliver. No exactly-once guarantee.
- Do not automatically join channels, send from the TDLib user account, perform paid operations, or mass-contact people. Future account mutations need separate, scoped typed operations and **out-of-band human approval**.

## Builds and delivery

Development uses JDK 21/Gradle and React/Vite. Java TDLib bindings (`tdlib-java.jar`) must match the native JNI binary and TDLib source revision. Native builds are platform/architecture-specific; an Intel macOS dylib cannot run in an ARM64 JVM.

- **Fast CI**: separate frontend and backend jobs on pushes/PRs. Frontend checks are independent. Backend uses a versioned, checksum- and provenance-verified Java-binding JAR rather than building C++ each time.
- **Native ARM64 CI**: manual or changes to pinned TDLib build inputs, produces native JNI and matching Java bindings. The existing verified versioned Release supplies Fast CI; portable installer builds use a separate cached native bundle and leave that Release intact.
- **macOS distribution**: separate portable TDLib ARM64/Intel workflow and jpackage app/DMG workflow, production UI, bundled JRE/JNI and same-process browser launcher. Packaged macOS runs as an LSUIElement agent with a Java 21 AWT Menu Bar menu. DesktopRuntime alone owns secure browser destinations; menu/web quit share the existing shutdown hook and idempotent request guard. Menu readiness follows HTTP health, and icon disposal follows service cleanup. Ordinary backend runs create no tray. Session lock and occupied-port refusal happen before TDLib startup; installed REST API requires a private launch-cookie plus exact Host/Origin checks and onboarding CSRF; MCP retains its separate enable/source-grant guard. Data stays in established user directories. Optional protected signing/notarization and manual signed-artifact promotion are disabled by default. Real verification belongs in DEV_STATUS; physical Macs and automatic updates remain unverified/unimplemented. See [`MACOS_DISTRIBUTION.md`](docs/MACOS_DISTRIBUTION.md).

## Change rules

Changes to the shared Telegram access layer should preserve the single-client boundary; changes to persisted data should use tested migrations; changes to permissions should be tested through both REST and MCP; changes to imports should cover cancellation, resume and rate limiting. Update this document **only for actual architectural changes**. Record execution evidence and open blockers in `docs/DEV_STATUS.md`, not here. Follow [`AGENTS.md`](AGENTS.md) for the Codex workflow.

## Mobile recruiter application flow

BotWorkspaceService prepares bounded reads before the short BotUpdateHandler update
transaction. It persists one expiring operator-bound workflow, rotating keyboard
nonces on every response. Update offset, decisions/template mutations, workflow state
and reply enqueue commit together. Cancellation leaves the cursor/state unchanged;
ignored/denied updates advance the cursor without searching or exposing data.
RecruiterService calls a narrow typed RecruiterSearchPort backed by the existing
SearchService for tracked-source Telegram reads, and reuses historyMessages for
SQLite-only archive pages. MatchingService/SubscriptionService retain all rule logic.
The existing monitoring/NotificationService/outbox pipeline delivers new subscription
matches; no second TDLib client or global search/polling worker is added.

Schema v7 holds per-operator unique publication decisions (SAVED/REJECTED/REMOVED/
VIEWED), bounded excerpts and persistent workflow state, plus an indexed match
publication date for exact digest counts/pages. `/saved`, local read-only `/api/saved`
and source-allowlisted saved-result MCP reads share those records. React shows a
minimal aggregated review list/status filter without numeric operator IDs. Public
source revocation/deletion is rechecked after network reads; operator rejection is
separate from shared match read state. `/ask` remains disabled; only its specification
was expanded. Existing MCP publication consent operations are preserved.

## Hiring projects and publication boards

RecruitmentProjectService provides typed local REST project CRUD, criteria validation,
publication review and explicit monitoring setup. It reuses RecruiterService/SearchService,
MatchingService and SubscriptionService. Schema v8 adds projects, normalized template links,
per-project publication cards and server-observed search evidence. Publication identity is
unique within a project; stages, notes, ratings and manual classification remain independent
between projects. Cards attach actual saved/archive/search evidence, never inferred people.
The deterministic PublicationClassifier exposes its reason and uncertainty; no model call occurs.

React Projects has bounded project pages and five independently paginated Kanban columns.
Card pages use a bounded SQLite query plus count without per-card lookups. Discovery separates
online search, existing archive, saved decisions and linked-template matches; additions and
monitoring are explicit. Local Host/Origin checks protect the project routes, with no MCP policy
changes. Project mutations and owned subscription updates are transactional. Archiving pauses
the owned subscription; original publications/history survive project deletion. See
[RECRUITMENT_PROJECTS.md](docs/RECRUITMENT_PROJECTS.md) for API, migration recovery and tests.

## Stable desktop origin and Menu Bar

The packaged launcher opens `http://hradar.localhost:1709/`; Ktor serves production
assets and API on one IPv4 loopback listener. Exact Host/Origin checks retain direct
`127.0.0.1:1709` tool access; Vite/dev remain separate on 5173/8080. A private marker
challenge verifies an existing instance before reopening. Single-use launch codes
bootstrap host-only HttpOnly Strict cookies. A native restart/reopen handshake updates
the process cookie shared by existing tabs of that origin/browser profile. Saved tabs
reload at the same root URL; a recovery screen provides retry after native reauthentication.
The exact same-origin custom-header recovery POST validates only current authority;
old capabilities are never promoted and no durable recovery bearer is created.
Process capability and CSRF rotate;
no bearer persists in URLs. MCP's enable/source grants remain independent. No domain
services, Telegram identity or user database layout change for the URL.

Packaged macOS runs as an `LSUIElement` AWT Menu Bar agent without a Dock icon.
`DesktopRuntime.openInterface` issues fresh single-use codes through `DesktopAccess`
for startup and both menu destinations; the menu contains no access algorithm.
Duplicate native launches use the marker HMAC challenge and exit without creating
another tray or TDLib client. Menu/web quit share the idempotent shutdown request;
the web path awaits response flush before exit. The shutdown hook closes services,
tray and session lease, including when health/browser startup adapters stall.
Stage C detaches `localMessageListener` and closes `LocalMonitoringService` in
that same cleanup sequence before TDLib and SQLite. Its source/discussion/local
notification routes reuse the shared authority policy and decoded-path CSRF checks.

## Unified owner search and template workflow (0.9.0)

`OwnerWorkflowService` validates template changes, reads bounded initial heads through
`LocalMonitoringService.activationPage` (same ready/request/durable flood gate), then
atomically writes the template and selected chat/topic subscriptions. New `chats`
templates carry additive sourceKeys; public monitoring, Bot controls and MCP rule
reads explicitly exclude that mode. Legacy template/public subscription flags and
existing local pairs survive unchanged; their active flag still pauses processing.
Owner-local writes live under `/api/workspace`, with the same decoded Host/Origin,
launch-cookie and CSRF boundary as selected-source mutations.

React ChatPicker uses existing metadata catalog pagination without history reads.
Selection resolves internal stable keys automatically, with no source-management
step, join or external grant. Up to ten explicit chat/topic scopes form a fixed
monitoring snapshot. Select-all means the first supported entries in the displayed
selection (up to ten), never every account dialog. SourceReadService searches
sequential bounded pages, reports partial/access/timeout errors by chat, persists
actual flood deadlines across restarts, and resolves optional original links only
on explicit detail open so slow link IO cannot discard a search page.

Schema13 adds an owner-only inbox projection, indexed by unique template/chat/message.
Both workers insert into that projection in their existing match/checkpoint write
transaction. Backfill copies raw historical records without a desktop delivery event.
One local pagination/read/unread interface serves REST/SSE/React; read actions sync
both old stores by publication identity. Old Bot/MCP queries keep their original
public match/notification tables, and never query owner inbox/cache/bookmarks.

Only already-returned search pages enter a cache (50 pages, 100 excerpts/page,
4000 characters/excerpt, 24-hour read TTL). Cache reads are explicit and timestamped;
continuation uses Telegram, not an expired cached cursor. Clearing the cache deletes
only search_cache. Explicit search-result bookmarks have separate local storage;
archive imports, cards, decisions and notes remain independent.

DesktopPreferences defaults to disabled, with all identifying preview content hidden.
A live insert can create one durable pending delivery; browser claims recheck global
and template settings and claim before attempting the popup. Claims never replay
after restart; a crash after claim may lose the popup, while the inbox remains.
Deliveries older than five minutes are suppressed. Historical imports/backfill do
not enqueue. Browser permission and an open tab are required. The Java21 AWT menu
cannot provide a reliable native Notification Center permission/click lifecycle;
a native macOS adapter with physical-Mac verification remains unimplemented. See
[UNIFIED_SEARCH.md](docs/UNIFIED_SEARCH.md) for limits and manual QA.

### 0.10 presentation and owner publication reuse

The React adapter uses persistent search panels and a shared native publication
dialog across sections. Optional transient `SearchConditions` reuse deterministic
matching and are bound to pagination context; saved templates own their scope.
Owner-only project additions may reuse trusted inbox/bookmark/fresh bounded-cache
evidence after current source/topic and expected-project checks. Another project's
local search evidence remains isolated. This adds no schema, worker, client or
Bot/MCP capability. See [UX workflow and limits](docs/UX_WORKFLOW_0_10.md).

### 0.11 owner-local documents

DocumentService extends existing scoped source reads and the single TDLib gateway
with explicit bounded file downloads. Schema14 adds documents and owner-only FTS5;
original SHA256 blobs under RuntimePaths.documents stay separate from indexed text.
A memory/time-limited child JVM extracts PDFBox PDF, hardened ZIP/XML DOCX and TXT.
No document service is wired to Bot/MCP, archive import or automatic monitoring.
Protected file routes preserve desktop/Host/Origin/CSRF guards. See
[Telegram document workflow and recovery](docs/TELEGRAM_DOCUMENTS.md).

### 0.12 Telegram profile lifecycle

ProfileStore owns a private UUID registry and staged offline migration with retained
originals/receipts. Shared API credentials stay global; RuntimePaths resolves every
workspace-dependent service to the active UUID. No schema change beyond existing14.
ProfileSession verifies GetMe and legacy ownership before enabling workspace routes
or workers/Bot/MCP. A switch closes the full graph and awaits TDLib Closed before
constructing the next; logout uses LogOut explicitly. Global and per-session leases,
rotated runtime generations and React full reload prevent cross-profile reuse.
See [profile storage, failure behavior and manual checks](docs/TELEGRAM_PROFILES.md).

### 0.13 Bot mobile and scoped delivery

BotMenuService is a presentation state machine; BotMobileData validates bot actor/role
and explicit owner source scopes before using NotificationService, SourceReadService,
OwnerWorkflowService/SubscriptionService and owner bookmarks. The desktop and Bot share
one OwnerWorkflowService instance and its activation/rate gate. Guests keep public
legacy data only; documents/MCP/project aggregates are not widened. Profile-local
bot configuration stores consent, defaults absent; SQLite remains14. Local matches
and consented owner outbox events commit atomically, independent of browser popup.
Menu versions/message IDs use existing bot_workspace; background actions are children
of the current BotService scope. Gateway diagnostics retain safe enums only. See
[mobile workflow and limitations](docs/TELEGRAM_BOT_MOBILE.md).
