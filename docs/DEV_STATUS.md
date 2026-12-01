# hradar — Development status / session handoff

## Telegram Bot mobile 0.13.0 — 2026-12-01

Branch `feat/telegram-bot-ui-0.13`, isolated worktree `hradar-bot-ui`, from fetched
master `578cfef` with PR21 verified merged 2026-12-01T12:03:47Z. Version **0.13.0** once,
root appVersion + version.py sync/check. SQLite remains **14**, native/dependencies
unchanged. One new Draft PR targets master; no changes to PR21's branch.

VERIFIED:
- Saved enabled/GetMe owner startup path exists; missing start call NOT established.
  Java HTTP causes were collapsed to code0. Safe enum diagnostics now preserve
  operation/category/retry; getMe-only saved probe does not poll/send or claim healthy
  polling. Token-free curl and equivalent Java21 root probes both HTTP302; this is
  NOT proof of a real authenticated Bot API request.
- Modern local matches previously never entered bot_outbox. They now enqueue atomically
  with match/cursor for explicitly consented owner sources/delivery and /start opt-in.
  Legacy owner delivery follows the same consent; pre-consent old pending notifications
  pause without blocking menu replies. Guest public permissions remain separate.
- BotMenuService uses shared BotMobileData/application services, source-scoped unified
  inbox/read, selected Telegram/archive search, bookmarks and saved-search tracking.
  One versioned menu/message, idempotent callbacks, explicit input, bounded async work
  with cancel, safe edit fallback. No document/project aggregate export or MCP expansion.
- Independent review found cached-publication export after source revocation: runtime
  RED2/2 reproduced it, then fixed prior-state access check, cache reset, card/list
  reauthorization and guest delivery source binding. Three regression cases added;
  review of fix reports no unresolved critical issue.
- Repeated-close failure regression reproduced: a second close could falsely acknowledge
  an unfinished worker. Every close now waits/throws safely, transport shutdown retries,
  and failed teardown cannot launch a replacement or report running. Reviewed separately.
- Paused local-scope regression reproduced despite active/subscribed template flags.
  Menu now derives effective/partial state from local subscriptions; shared workflow
  resumes scopes without resetting unchanged checkpoints/generations.
- Backend build + stageDesktop + desktopMenuSmoke: exit0, **331 tests**, no
  failures/errors/skips; real SystemTray + stalled health/browser exit checks passed.
  Frontend production build passed; full offline Playwright **105/105**; final
  Bot UI regression **3/3** after scope-title rendering; Python **32/32**.
  version.py check, bundled-frontend equality and tracked secret scan passed.
- Local Intel DMG/ZIP build + mounted validation: exit0, 185 matching files,
  real packaged JVM/JNI/parser, production UI, Host/Origin/cookie/CSRF denial, fake
  A→B→A isolation, restart persistence, future-schema refusal and graceful shutdown.
  Package code SHA `2057623b510e0ee5ffde06747ba78c42304a2596`; later commit docs only.
  Generated artifacts retained locally; unsigned/ad-hoc, not published/notarized.
- Final source code `2057623b510e0ee5ffde06747ba78c42304a2596` launched with existing
  ~/.hradar via one JVM PID4213 at http://127.0.0.1:1709; health HTTP200. No real
  bot token inspection, external test send, session/data deletion or migration.

NOT VERIFIED:
- Specific earlier real-Mac Bot connectivity failure, real /start/menu/callbacks,
  actual notification delivery, sleep/wake and two real profiles/bots. The locally
  active profile has no configured bot; no real token was read or test message sent.
- Hosted Fast CI, Intel/ARM64 jobs and new hosted artifacts. Latest owner instruction:
  **create PR, then finish without checking/waiting pipelines**. Local Intel is not ARM64.

NEXT ACTION:
- Owner checks new-head CI/artifacts and follows TELEGRAM_BOT_MOBILE.md manual guide.
  Experimental limits: no Bot project board/documents/Mini App/AI; guest shared
  mutations denied; menus may reset after restart/access change; external Bot API
  delivery can repeat after ambiguous ack/crash despite logical event deduplication.
  Original workspace/secrets/untracked hradar_stop.py preserved; no merge/Release/tag.

## PR21 CI fix — 2026-11-25

Same `feat/telegram-profiles-0.12` / Draft PR21, starting at verified head204f49f.
Version remains **0.12.0**: fixes belong to the same unreleased PR, no schema/native/
dependency/workflow changes.

VERIFIED:
- Inspected original installer run45202902588: both package jobs failed before
  installer upload. ARM64 failed the overview stale-values test; Intel also reported
  page.evaluate Test ended in the shared route fixture. Native jobs succeeded.
- Reproduced original overview failure (33/34 passed in two repeats). Added explicit
  profile503 regression: verified workspace disappeared before fix. A blocked browser
  Telegram fetch reproduced the fixture's exact page.evaluate Test ended failure.
- ProfileGate now retains only an already verified READY/confirmed workspace on
  transport/5xx/429 polling failure, with a warning and automatic recovery. Initial
  bootstrap errors, access denial/invalid replies, owner/state changes and generation
  changes still discard workspace. Generation changes freeze before navigation.
- Offline compatibility fixture uses explicit per-test synthetic profile state, with
  onboarding transitions set by the test. No page.evaluate or nested network request
  in route callbacks, no timeout increase, skipped check or ignored callback error.
- Frontend production build and fresh JDK21 backend build/stage passed; **307 backend
  tests**, zero failures/errors/skips. Actual SystemTray and stalled-health/browser
  Quit smoke passed with both leases released.
- Problematic suites plus fixture/onboarding: **66/66** across three repeats. Profile
  security/recovery suite **16/16**. Complete offline Playwright **102/102** (CI=1).
- Current staged production JAR/assets (not a new installer archive): Ktor/browser
  origin/cookie/CSRF checks, synthetic A→B→A database/FTS/file isolation, saved-tab
  restart/recovery, newer-schema refusal and graceful shutdown all passed.
- Source app started normally with saved settings at http://127.0.0.1:1709, health200.
  No real phone/code/logout/switch actions were exercised. Version/diff/secret checks
  passed; no changes to SQLite14, TDLib, dependencies or workflows.

NOT VERIFIED:
- New-head hosted Fast CI/Intel/ARM64 and new DMG artifacts: per latest owner steering,
  **finish immediately after push; do not inspect or wait new pipelines**.
- Two real Telegram accounts/session switching/logout/avatars/Bot delivery remain
  manual acceptance. Synthetic regression tests do not establish these behaviors.

NEXT ACTION:
- Owner checks new-head Actions and both installer artifacts, then follows the
  TELEGRAM_PROFILES.md manual two-account guide. No new PR, merge or Release.

## Telegram profiles 0.12.0 — 2026-11-23

Branch `feat/telegram-profiles-0.12`, isolated worktree `hradar-profiles`, from
master `8583075` with PR20 verified merged. Application/package source SHA
**a2c9323**; subsequent changes are documentation only. Version **0.12.0** once,
canonical gradle.properties + version.py sync/check; SQLite stays **14**.

VERIFIED:
- Private UUID registry and per-profile TDLib/SQLite/documents/FTS/Bot/avatar paths;
  shared API credentials/source indicator. GetMe/owner gate, duplicate/wrong identity
  refusal, no automatic external legacy session resurrection. See TELEGRAM_PROFILES.md.
- Sequential complete graph restart, official Close vs explicit confirmed LogOut,
  Closed acknowledgement, worker/Bot teardown and lease failure safety. Rotating
  workspace generation/cookie/CSRF, REST/SSE/file/React isolation, closed old popups.
- JDK21 `:backend:build :backend:stageDesktop :backend:desktopMenuSmoke
  -PbundledWeb=true`: exit0, **307 tests, zero failures/errors/skips**. Fake TDLib,
  temporary SQLite14/FTS, migration WAL/backup/interruption/receipt/identity/path
  checks, avatars/limits, logout, lifecycle/order/error gates. Actual macOS SystemTray
  and stalled-health/browser Quit cleanup release application/profile leases.
- Frontend build exit0; complete offline Playwright **93/93** on final UI, including
  profiles/onboarding, stale async responses/events/notices and390px layouts. Python
  unittest **32/32**; version, whitespace and tracked-secret checks.
- Local Intel x86_64 DMG/ZIP at application SHA a2c9323: exit0, 185 byte-identical
  files, strict ad-hoc seal/icon/checksum/Mach-O and packaged JVM/JNI/parser checks.
  Mounted-image production UI/Host/Origin/cookie/CSRF, synthetic A→B→A graph isolation
  (separate identities, SQLite/FTS/documents/Bot configs, old REST/SSE/file refusal),
  same-tab restart/recovery, duplicate/legacy-port refusal, future-schema/FTS
  preservation and graceful shutdown all passed. No Telegram client/session created.
- Authorized real source launch: installed PID90970 stopped cleanly, private consistent
  SQLite backup `~/.hradar/backups/research.pre-profiles-20261123-180821.sqlite` created
  before startup. Source PID97981 at http://127.0.0.1:1709, health200, retained session
  GetMe verified, **CONFIRM_OWNER** awaiting the human's explicit identity confirmation.
  Automatic full migration backup and originals retained; schema14 integrity/FK and
  row counts of all **43 tables** match the pre-migration backup. No messages or
  document contents inspected, no real logout/phone request/switch performed.
- Root cause of package headless-failure regression: outer graph exception handler
  returned success. It now throws a sanitized startup error; existing failing smoke
  is retained. No timeout increase or disabled check.

NOT VERIFIED:
- Two real Telegram accounts, phone/code/2FA/FLOOD_WAIT delivery, native session reuse
  A→B→A, real LogOut/reauthentication, actual avatars and live Bot polling/delivery.
  Synthetic identity/lifecycle tests are not proof of those external behaviors.
- Hosted Fast CI, Intel CI and ARM64 installer. Per latest owner instruction **do not
  inspect or wait pipelines after PR creation**; owner checks them. No ARM64 claim.

NEXT ACTION:
- Open the single Draft PR; no merge/release/tag/installer publication. Owner checks
  pipelines and follows TELEGRAM_PROFILES.md two-account guide. Confirm the displayed
  migrated identity only if correct; do not bypass the owner gate. Profile deletion
  remains unavailable; unknown old data stay quarantined. Recovery uses complete
  backups without lowering SQLite user_version or removing receipts.

## Telegram documents 0.11.0 — 2026-11-23

Branch `feat/telegram-files-0.11`, isolated worktree `hradar-files`, based on fetched
master with merged PR19 `f6ed9af`. Application code/package SHA **9c93fc4**;
subsequent commits change test tooling/documentation only. Version **0.11.0** once,
canonical gradle.properties + version.py sync/check. SQLite **13→14**.

VERIFIED:
- Explicit scoped PDF/DOCX/TXT metadata discovery, one bounded download queue,
  existing gateway DownloadFile/GetFile/CancelDownloadFile, private SHA256 originals,
  separate bounded SQLite text/FTS5 and original-publication links. No automatic
  archive import/download or Bot/MCP document exposure. See TELEGRAM_DOCUMENTS.md.
- JDK21 `:backend:build :backend:stageDesktop :backend:desktopMenuSmoke
  -PbundledWeb=true`: exit0, **275 tests, zero failures/errors/skips**. Synthetic
  formats, parser subprocess limits, fake RPC lifecycle/cancel/network retry/flood,
  path/protected-source denial, quotas, dedup/reindex/restart, atomic migration14
  rollback/retry/preservation and Ktor HTTP content search/file/CSRF guards.
- `npm run build --prefix frontend`: exit0; full offline Playwright **85/85**,
  then latest document-control changes **4/4**. SSE outside-click bug reproduced
  before fix; controlled popover tested for toggle/outside/Escape/focus/navigation.
  Documents, separate text dialog, progress/cancel/errors and390px themes verified.
- Python unittest **32/32**, version check, diff whitespace and tracked-secret scan.
- Actual Intel SystemTray and stalled-health/browser quit cleanup passed. Portable
  TDLib bc9c263 JAR/JNI pair reused with matching SHA256 manifest, no native rebuild.
  Local0.11 Intel DMG/ZIP smoke **exit0** at app code9c93fc4:185 identical files,
  ICNS, Mach-O/JNI/bundled PDF/DOCX/TXT child runtime, production UI, Host/Origin/
  cookie/CSRF, duplicate-instance/legacy-port refusal, synthetic restart/recovery,
  newer-schema refusal preserving FTS shadow tables and graceful shutdown.
- Independent review identified and fixed missing document CSRF classification and
  incomplete native-cache disk accounting. Regression found silent omission of
  later query words; fixed and red/green verified. Legacy profile validator supports14;
  established private profile paths resolve macOS /var alias before strict file checks.
- Authorized real source update: installed PID55507 stopped cleanly; consistent0600
  SQLite backup `/Users/pavlov/.hradar/backups/research.pre-documents-v14-20261123T000639.sqlite` retained. Source PID **83349**, URL
  **http://hradar.localhost:1709/**, health200, schema14/integrity ok; row counts for
  ten durable tables are nondecreasing versus backup (not proof of every workflow).
  Existing Telegram session is **authorized / Ready**, no login codes inspected.
  Backup/probe connections closed before migration; launcher log outside profile.
  No real document discovery/download, sends, joins or test imports were performed.
- Original root untracked hradar_stop.py and existing worktrees preserved. No merge,
  Release, tag or installer publication. The source backend is intentionally running.

NOT VERIFIED:
- Final-head hosted Fast CI/Intel/ARM64 success. Inspect once after Draft PR creation;
  per user instruction do not wait or poll. Local Intel is not ARM64 evidence.
- Real Telegram file transfer/progress/cancel/permission failure, remote identity
  reuse and original link, physical macOS file opening, actual monitoring document
  arrival and real-session restart of interrupted downloads. Tests are synthetic;
  authorization/health and schema integrity alone do not prove these scenarios.
- OCR, Whisper, embeddings/AI, cloud processing and automatic downloads are absent.
  Discovery is one explicit page up to50 messages; MVP downloads are individually
  confirmed. Legacy/old snapshots need a selected-source refresh for file controls.
  PDF200 pages/text200k chars, local query256 chars/AND tokens, 25MiB/file,
  500MiB combined managed/native documents budget, 20m total text,10k metadata.
  Old0.10 refuses schema14; never downgrade user_version or overwrite current data.

NEXT ACTION:
- One Draft PR to master with acceptance checklist, test evidence and one CI snapshot.
  Manual real-account steps, storage boundaries and backup/recovery:
  [TELEGRAM_DOCUMENTS.md](TELEGRAM_DOCUMENTS.md). No merge/Release/tag/publication.

## Recruiter UX 0.10.0 — 2026-11-22

Branch `feat/ux-workflow-0.10`, isolated worktree `hradar-ux`, based on merged
PR #18 / master `c879bb6`. Latest tested application code: `6803346`.
Version **0.10.0**, version.py sync/check; SQLite remains **v13**, no migration,
runtime/dependency upgrades or native TDLib rebuild.

VERIFIED:
- Guided three-panel chat search, saved-search scope ownership (including legacy),
  explicit tracking/popup consent, shared publication dialog without navigation,
  contextual dismissible errors, unified inbox grouping, local-data navigation,
  updated overview, approved transparent logo and responsive project board.
- JDK21 `:backend:build`: **255 tests, zero failures/errors/skips**. Fake Telegram,
  temporary SQLite, scope/owner isolation, restart, cursor and duplicate regressions.
- `npm run build --prefix frontend`: exit0; full offline Playwright **81/81**.
  Deterministic SSE delayed-claim/reconnect test also **3/3** repeated. New failures
  reproduced before fixes: stale popup selection and retry leaving an old error.
- Python unittest **32/32**; real Ktor + fake Telegram browser project flow **1/1**:
  bounded online pagination, card creation, stage/notes/rating and reload persistence.
- Intel JNI smoke without creating a client/session; actual desktop SystemTray and
  stalled-health/browser quit cleanup. Local Intel DMG/ZIP smoke includes production
  UI, byte identity, architecture/JNI, Host/Origin/CSRF, duplicate-instance refusal,
  synthetic-profile restart/recovery, newer-schema refusal and graceful shutdown.
  Latest package source SHA and exact outcomes are recorded in the Draft PR.
- Desktop/laptop/390px layouts and light/dark inspected; logo alpha and DPR2 verified.
  Root untracked `hradar_stop.py`, existing worktrees and installed app PID12073
  preserved. No tests used real private messages/session/SQLite or external sends.

NOT VERIFIED:
- Hosted Fast CI/Intel/ARM64 results at the final PR SHA until Actions reports them.
  Local Intel evidence is not ARM64 evidence. Per user instruction, inspect Actions
  once after push; do not wait/poll pipelines.
- Real 0.10 Telegram post → matching → Chrome/macOS popup, physical Focus/permissions,
  real-profile restart cursor preservation and equally named search rules. User's
  physical 0.9 results remain prior evidence, not 0.10 acceptance.
- Closed-browser native Notification Center remains unimplemented. Local project
  tracking uses separately configured saved searches and manual card addition.
  Fresh legacy public results may require searching inside the target project.
  Popup claims are at-most-once attempts per rule; a crash after claim can lose a
  popup, never its inbox record. Presentation grouping does not merge rule records.

NEXT ACTION:
- One Draft PR into master, with all 18 acceptance statuses and current CI snapshot.
  No merge, Release, tags or installer publication. Manual steps and retained limits:
  [UX_WORKFLOW_0_10.md](UX_WORKFLOW_0_10.md).

## Unified chat search and template monitoring — 2026-11-17

Feature `feat/unified-search-monitoring`, isolated from fetched master
`4836d87b94694e9581c5a57f8c5911e6548e4461`. Root checkout/untracked hradar_stop.py
and all existing worktrees preserved. Compatible MINOR **0.9.0**; version.py sync/check.
SQLite **12→13**, independent of the application version.

VERIFIED:
- Account catalog selection without a separate save-source step; metadata-only lazy
  browse/filter/topic pagination. Up to ten explicit scopes, visible select-all bound,
  sequential paged search with per-chat partial/access/timeout errors and durable
  actual FLOOD_WAIT. Optional links resolve on explicit detail open, preserving pages.
- OwnerWorkflowService snapshots new heads through the existing monitoring ready/
  request/flood gate, then atomically writes template + selected subscriptions.
  Pause/resume preserves checkpoints. Existing public flags and old local pairs are
  retained on legacy edits; new chat rules cannot enter public matching, Bot control
  menus/callbacks, MCP rule reads or public notification outbox.
- One owner-local inbox projection with identity template/chat/message, shared read/
  unread/pagination/SSE. Both workers insert transactionally; raw historical backfill
  neither rewrites old records nor creates delivery events. Legacy adapters stay isolated.
- Explicit timestamped cache: returned excerpts only, 50 pages, 100 items/page,
  4000 chars/item, 24-hour read TTL. Clear affects only cache. Search-result bookmarks
  are isolated from Bot/MCP and survive cache clear and restart.
- Global opt-in and per-template delivery opt-out, private previews hidden by default;
  durable at-most-once browser delivery claim, click-to-match, no historic backfill.
  Crash after claim may lose the popup; persisted match remains. No native guarantee.
- Final JDK21 `./gradlew :backend:build --console=plain
  -Pkotlin.compiler.execution.strategy=in-process`: **248 tests, 0 failures/errors/skips**,
  exit0. Real Ktor routes + fake TDLib workflow; new/nonmatching AND/OR/NOT messages,
  subscription atomicity, migration12/13 rollback/overlap/reopen, private isolation,
  long flood wait/restart, slow-link pagination and existing migration/cursor matrices.
- `npm run build --prefix frontend`: exit0. `HRADAR_TEST_PORT=5191 npm run test:ci
  --prefix frontend`: **69 passed**, including source reading/discussions, unified
  inbox, browser permission/claim flow, template setup, partial search and narrow UI.
  Python unittest discovery: **32 passed**. version.py check and git diff --check pass.
- Independent read-only whole-branch review found initial activation gate bypass,
  legacy public-scope expansion, Bot controls exposure, slow-link page loss,
  short volatile flood deadline and partial-selection select-all bug. Fixed with
  corresponding regressions; existing read-state compatibility also synchronized.
- Bundled source `:backend:stageDesktop -PbundledWeb=true` exit0. Reused exact
  matching portable Intel JAR/JNI assets, SHA256 verified against their manifest,
  pinned TDLib bc9c263; no native rebuild or installer publication.
- Real source launcher started on **127.0.0.1:1709**, PID **65216**;
  `/health` HTTP200, URL `http://hradar.localhost:1709/`. Established ~/.hradar
  database upgraded12→13 after consistent owner-only backup
  `~/.hradar/backups/research.pre-unified-v13-20261117T175346Z.sqlite`, integrity ok.
  All pre-upgrade table row counts preserved. No test sends, joins or imports.
  Normal startup uses the owner's existing session/settings; Docker on8080 untouched.

NOT VERIFIED:
- Fresh live hradar QA post→match, real browser/OS notification display and click,
  physical macOS permissions/Focus behavior. Fake delivery is not OS delivery proof.
- Native Notification Center delivery with browser closed is **not implemented**.
  JDK21 AWT launcher has no reliable native permission/delegate/click lifecycle;
  chose the task's allowed browser fallback instead of an unverified native subsystem.
- Select-all is the visible bounded snapshot (up to10), not exhaustive account-wide
  Telegram search/monitoring. Later chats never silently join a template scope.
- No new hosted CI/ARM64 or installer test is claimed from local Intel checks.

NEXT ACTION:
- Push feature branch and create one Draft PR into master; inspect exact-head CI.
  No merge, tag, Release or installer publication. Manual hradar QA steps and
  migration recovery: [UNIFIED_SEARCH.md](UNIFIED_SEARCH.md).
- In the opened source app select hradar QA directly, search Java, save an active
  template with monitoring, personally publish a fresh synthetic post. Check one
  inbox match/unread and browser popup only after explicit global/permission opt-in.
  Pause/resume/restart and denial/privacy toggles need physical user confirmation.


## PR #17 rebased after merged Stage C — 2026-11-08

Existing `feat/macos-app-icon` / PR#17 rebased onto fetched master
**2418c04b4afaa6ebd88fcb32c9d4acb852849cad**. GitHub and Git ancestry confirm
#14/#15/#16 merged. App **0.8.1**, PATCH from master0.8.0, version.py sync/check.
Conflicts: gradle.properties, frontend/package.json, frontend/package-lock.json
(version fields), docs/DEV_STATUS.md (both historical checkpoints retained).
Earlier version/Draft/new-PR/merge-order instructions below are historical.

VERIFIED:
- Approved PNG SHA256 `990232c647ed1c7b52004b45c100d2b8a1b4ddb6db50169c11b6e6ce1f317ea7`,
  generator and icon regression unchanged from original9c1196b. PNG1254×1254 RGBA;
  native test verifies ten ICNS sizes/alpha, byte-identical regeneration and
  replaced/missing bundle resource rejection. No new artwork or dependency.
- Diff against master has no backend/frontend runtime, workflow, config or existing
  smoke changes. Stage C/schema12, migrations, desktop Host/Origin/cookie/CSRF,
  hostname1709, Menu Bar, shared launcher and shutdown/restart remain intact.
  Packaging auto-merge retains schema12 and all existing Java/Menu Bar flags;
  only icon generation/--icon is added before final codesign. Independent review
  found no actionable integration issue.
- Local Intel / MicrosoftJDK21.0.12.1 backend build/stageDesktop/desktopMenuSmoke
  exit0: **236 tests,0 failures/errors/skips**, real AWT actions/disposal and both
  stalled-startup quit checks passed. Frontend build exit0 and bundled web files
  match fresh dist bytes. **67 offline Playwright** at5189 and **32 Python tests**
  passed. Native TDLib reused with matching pinned identity/SHA256, not rebuilt.
- Fresh Intel package and `verify-macos-dmg.sh x86_64
  .tdlib-build/distribution-x86_64 17159` exit0. ICNS/plist exact reference,
  only branded icon in Resources, stable hradar.app/dev.hradar.desktop/LSUIElement,
  codesign deep/strict, Mach-O/JVM/JNI, schema12 metadata, DMG/ZIP SHA256 and
  **181-file identity** passed. Full mounted-DMG production UI, Stage C access/read
  and cursor persistence, restart/recovery/CSRF, newer-schema refusal and graceful
  shutdown passed. Versioned0.8.1 DMG/ZIP and unchanged version-derived Actions names.
- Tests ran sequentially before DMG work; all profiles/data were synthetic and
  temporary. Real ~/.hradar, other branches/worktrees and Desktop original untouched.
  Prior0.7.1 generated package retained in .tdlib-build/icon-0.7.1-before-rebase-x86_64.

NOT VERIFIED: new hosted CI/ARM64, CI-pinned Temurin, physical Finder/Applications
installation/cache/Retina, Developer ID/notarization, live Telegram or real-profile
upgrade. Local ad-hoc signature/resource checks do not prove those scenarios.

NEXT ACTION: lease-protected push to existing PR#17 after remote-tip check, update
its description and mark Ready for review. Inspect Actions once immediately and
stop; owner checks final exact-head CI/Intel/ARM64 before merge and follows icon
manual QA in MACOS_DISTRIBUTION.md. No new PR, merge, tag or Release.


## Branded macOS application icon — 2026-11-08

Isolated `feat/macos-app-icon`, based on fetched master `ec9f629`. PATCH **0.7.1**
from 0.7.0 for the application-icon correction; coordinate version at merge with
PR #14's planned 0.8.0. No changes to master, #14 or other task branches.

VERIFIED:
- Copied the approved Desktop PNG to `branding/hradar-source.png`; original untouched.
  1254×1254 RGBA, transparent corners. Cleaned only 20,126 outer alpha values beyond
  radius485 about (621,614); decoded RGB everywhere and all RGBA inside that radius
  remain identical to original. Radar, h and adjacent glow retained; no redrawn art.
- `generate-macos-icon.sh` uses only sips/iconutil and one PNG master; generated
  `.tdlib-build/branding/hradar.icns` has ten standard 1×/2× representations,
  16–1024px, all alpha-enabled, with byte-identical repeated generation.
- `jpackage --icon` embeds the icon before final codesign. Bundle verification
  regenerates its reference in temporary storage (also works in fresh signing jobs),
  checks CFBundleIconFile and exact resource bytes. Regression rejects replacement
  by a default icon and missing resource. Independent review's cache issue fixed;
  focused re-review found no further issues.
- JDK21 local Intel `./gradlew :backend:build :backend:stageDesktop
  :backend:desktopMenuSmoke -PbundledWeb=true
  -Pkotlin.compiler.execution.strategy=in-process --console=plain` exit0;
  **207 tests, zero failures/errors/skips**, Menu Bar GUI/lifecycle smoke passed.
  Frontend build exit0; **32 Python tests passed**; shell syntax/version/diff checks pass.
- Local Intel package: branded resource/plist, unchanged `hradar.app`,
  `dev.hradar.desktop`, LSUIElement/template glyph, codesign --verify --deep --strict,
  Mach-O closure/JVM/JNI and DMG checksum passed. Only hradar.icns in Resources;
  no default Java icon. Mounted-DMG/ZIP identity: **181 files**.
  `verify-macos-dmg.sh x86_64 .tdlib-build/distribution-x86_64 17149` exit0:
  production UI/settings, access denials, restart/recovery/CSRF isolation, temporary
  SQLite/session preservation and graceful shutdown passed.

NOT VERIFIED: physical Finder/Applications installation, icon cache/Retina appearance,
ARM64 execution, hosted CI, Developer ID/notarization or live Telegram. Menu Bar code,
React logo/favicon, user data, launcher/lifecycle and workflow artifact names unchanged.
All runtime tests use synthetic temporary profiles/isolated17149; no real-profile launch.

NEXT ACTION: commit/push and open a separate Draft PR against master, then stop without waiting for Actions. Owner reviews
exact-head CI and performs the icon installation steps in MACOS_DISTRIBUTION.md.
No merge, tag or Release.



## PR #14 integrated with master #15/#16 — 2026-11-08

Existing `hradar-sources-c` / `feat/telegram-sources-stage-c`, starting dc359c2,
rebased onto **ec9f629fc568779b8f11693265f23c52576eea57**. GitHub confirmed
#15 merged as ec9f629 and #16 as 74cb8d6. App **0.8.0**, compatible MINOR after
master0.7.0; version.py sync/check used. SQLite **11->12** remains additive.
Earlier checkpoints below are historical; their Draft/version/order/CI instructions
are superseded by this integration and the user's latest task.

VERIFIED:
- Conflicts in Application lifecycle, gradle/npm versions, schema smoke and handoff
  resolved semantically. One gateway, Menu Bar, single-use DesktopAccess launch,
  hostname/loopback policy, encoded-path guards and response-flush shutdown retained.
  Local callback starts with the existing client and is detached before local worker,
  TDLib and SQLite cleanup; no second client or old token flow introduced.
- SourceRoutes now uses the shared authority policy instead of a stale IPv4-only
  special case. Local-notification mutations remain in the decoded-path CSRF guard.
  Expanded local route test covers hostname launch handshake and encoded cookie/CSRF
  denials for monitoring, discussions and local reads. New started-worker cancellation
  test verifies close joins pending recovery, rejects late hints and preserves state.
- JDK21 Microsoft21.0.12.1 on local macOS Intel: final `./gradlew :backend:build
  :backend:stageDesktop :backend:desktopMenuSmoke -PbundledWeb=true
  -Pkotlin.compiler.execution.strategy=in-process` exit0: **236 tests,0 failures,
  errors or skips**. Includes authentic v11 migration/rollback/reopen/data snapshots,
  future13 refusal, native-fake group/channel/topic/thread matrix, events, multiple
  source/rule overlap, durable recovery/rate/access deadlines, dedup and cancellation.
  Real AWT actions/disposal and two menu-quit child JVMs passed; marker, lease and
  port released even while health/browser adapters stalled.
- Initial full backend run had 234/235 passing, with one storage-migration lsof
  guard refusal on a synthetic temporary directory during concurrent DMG work.
  After packaging/unmount, the full final run above passed including the new test.
  An ignored wrapper captured 43 actual /usr/sbin/lsof calls without stderr warnings;
  it forwarded output/exit codes unchanged. Guard not weakened or test suppressed.
  The original refusal's exact cause was not captured and remains unproven.
- Frontend production build exit0; **67 offline Playwright passed** on isolated5188.
  **31 Python safeguards**, version consistency, Node/shell/Python syntax and diff
  checks passed. Native bundle reused read-only from an existing local cache with
  SHA256/pinned bc9c263 identity checks; no native rebuild or dependency upgrade.
- Fresh Intel package and mounted-DMG verify/smoke on **17149** exit0: JVM/JNI,
  Mach-O/linkage, LSUIElement/template glyph, ad-hoc signature, DMG checksum and
  **181-file DMG/ZIP identity**. Production JS matches frontend build. Versioned
  0.8.0 DMG/ZIP contain `hradar.app`; installer metadata matches schema12.
- Packaged smoke covers real hostname home/settings launch, Host/Origin/cookie/CSRF
  and encoded Stage C denials, local match read/read-state, paused subscription and
  checkpoint/recovery cursor preservation across restart, graceful shutdown,
  duplicate/foreign/forged listener refusal, saved-tab cookie/CSRF rotation,
  future13 refusal and headless cleanup. Synthetic local tables join old CRM/archive
  snapshot comparisons; no Telegram client or real ~/.hradar was used.
- Independent read-only review of integration and additional fixtures found no
  actionable issue. Existing Intel/ARM64 workflows and version-derived artifact
  names retained. Other branches/worktrees and real user data were not changed.

NOT VERIFIED: hosted exact-head CI/ARM64 execution, CI-pinned Temurin, real Telegram
updates/discussions/access/recovery or Close, physical Finder/Dock/menu pointer/
appearance tests, Gatekeeper/notarization, real profile11->12 upgrade. Local matches
remain in-app owner-local evidence, not OS/phone delivery or Bot/MCP/outbox grants.
The initial non-reproduced lsof refusal is a remaining test-environment risk.

NEXT ACTION: commit/push only existing PR#14 using explicit --force-with-lease
against checked remote dc359c2b6541d6d948cca1c8969c936333d5b3f6; Ready for review
is authorized after these local checks. Inspect CI once immediately after push,
then stop without waiting/polling. Owner checks final exact-head Fast/Intel/ARM64
results before merge and performs the synthetic-chat QA in STAGE_C_HANDOFF.
For a real upgrade, first quit0.7.0 and back up a consistent stopped pre12 profile;
restore that stopped backup for downgrade, never lower user_version. No real startup,
merge, tag or Release is part of this task.


## PR #15 integrated with merged Menu Bar #16 — 2026-11-08

Existing `feat/local-domain-1709` in `hradar-local-domain` rebased onto fetched
`origin/master` **74cb8d6d1d76e91d480bcdac25c0b2905d54c74b**. GitHub confirmed
#16 merged on 2026-11-07. Version **0.7.0**, compatible MINOR after master 0.6.0;
canonical version.py sync/check used, SQLite schema remains 11.

VERIFIED:
- Resolved Application/DesktopRuntime, frontend handshake, smoke script and docs
  conflicts by preserving #16's AWT lifecycle/cleanup and #15's DesktopAccess,
  HMAC reopen, encoded-path guards and response-flush shutdown. Startup and both
  menu destinations use shared `openInterface` with fresh single-use launch codes;
  process capability never enters their URLs. Settings query survives consumption.
- Fixed an automatically merged packaged settings smoke that retained the obsolete
  process-token/IPv4 URL. Updated offline reload fixture for the recovery POST.
- JDK21 Microsoft 21.0.12.1 / local macOS Intel: `./gradlew :backend:clean
  :backend:build :backend:stageDesktop :backend:desktopMenuSmoke -PbundledWeb=true
  -Pkotlin.compiler.execution.strategy=in-process` exit0; **207 tests, 0 failures,
  errors or skips**. Real AWT listeners issue fresh home/settings codes at production
  hostname/port and dispose the tray. Menu quit in two child JVMs with stalled
  health/browser adapters exits0 and releases marker, port and session lease.
- Initial concurrent Gradle attempts collided in incremental output; stopped only
  owned builds, then the complete sequential clean build above passed.
- `npm run build --prefix frontend` exit0; **64 offline Playwright passed** at
  isolated test port5187. Initial settings reload failed without the recovery
  fixture; final full suite passed after correction. **31 Python safeguards**,
  version consistency, Node/shell syntax and diff checks passed.
- Fresh Intel `package-macos.sh` and mounted-DMG `verify-macos-dmg.sh ... 17139`
  exit0: JVM/JNI, Mach-O/linkage, LSUIElement/template glyph, ad-hoc codesign,
  checksums and **181-file** DMG/ZIP identity. Versioned 0.7.0 DMG/ZIP contain
  `hradar.app`. Production JS in JAR matches frontend build byte-for-byte.
- Mounted-DMG production home/settings, cookie/Host/Origin/CSRF and encoded-path
  denials, duplicate/foreign/forged-listener refusal, saved-tab restart/recovery,
  synthetic SQLite/session preservation, newer-schema refusal, headless cleanup
  and graceful web shutdown passed at `http://hradar.localhost:17139/`.
  Existing Intel/ARM64 CI and version-derived Actions artifact names retained.
- Independent read-only integration review found no actionable issues. All runtime
  checks used temporary synthetic homes, no Telegram account or real `~/.hradar`.
  Previous generated Intel output preserved in `.tdlib-build/pr15-before-integration-x86_64`.

NOT VERIFIED: new hosted CI/ARM64 execution, CI-pinned Temurin, physical Finder
launch/Dock absence/pointer clicks, appearance/Retina, live Telegram continuation
or Close, Developer ID/Gatekeeper/notarization. Automated listener smoke used
17139 to avoid the existing installed app; production remains fixed at1709.

NEXT ACTION: commit and push only this existing PR branch with an explicit
`--force-with-lease` against checked remote tip aed45949ad21e18e02a7bbb7f6c5ed78e1267a13.
Inspect Actions once immediately, without waiting/polling. Owner checks final
exact-head Fast CI and Intel/ARM64 installer results before merge, then performs
[manual QA](MACOS_DISTRIBUTION.md#manual-qa--repeat-separately-on-intel-and-arm64-macos-15).
No merge/tag/Release or real-profile launch; master/#14/#16 worktrees untouched.
Earlier checkpoints below are historical; their version/order instructions are superseded.


## PR #16 versioned Actions artifact names — 2026-11-05

VERIFIED: Installer workflow exposes the full canonical appVersion from version.py
as a shared job output. Unsigned upload/download and signed upload now use
`hradar-<version>-macos-<arch>-unsigned|signed`. Release promotion downloads the
signed artifact using the tag version already checked against its commit's
canonical gradle.properties; no publication/tagging was performed.

VERIFIED: 31 Python tests passed, including workflow reference/name regressions
and fake release downloads/checksums for both architectures with stable and
`1.2.3-rc.1+build.2` versions (new checks failed before the fix). Version sync/check,
workflow YAML parsing, actual version-output shell step with a temporary build
counter, script syntax and diff checks passed. Existing Intel ZIP/DMG/JAR/plist/
distribution.json versions match and ZIP still contains hradar.app. Packaging,
application version **0.6.0**, file names and bundle name were not changed.

NOT VERIFIED: new hosted artifact upload/download or real signing/promotion.
No native/backend/GUI rebuild needed or run for this naming-only follow-up.
NEXT ACTION: commit/push only feat/macos-menu-bar, then stop; owner checks CI.
Master and PR #14/#15 remain untouched. Download/update instructions are in
MACOS_DISTRIBUTION.md; SemVer prerelease/build suffixes remain intact.

## PR #16 frontend fixture correction — 2026-11-05

VERIFIED: PR #16 is the existing Draft on `feat/macos-menu-bar`, starting at
`4ba97e8`. Fast CI42064710792 backend passed; frontend63/64 failed on the missing
project-settings heading. Original local test passed, but holding project details
until list rendering reproduced `criteria.description.slice` on undefined.
Copied only the `overview.spec.ts` fixture correction from PR #14 (`dc359c2`):
mandatory empty description plus explicit list-before-detail ordering, retaining
all existing assertions/timeouts. No Stage C or production/Menu Bar code changed.

VERIFIED: `CI=true HRADAR_TEST_PORT=5186 npm run test:ci --prefix frontend` exited0:
**64 passed**. `npm run build --prefix frontend` exited0; version/diff checks passed.
Synthetic browser fixtures only; no backend or real profile/session used. Version
stays **0.6.0**: tests/docs-only follow-up, no additional bump for this PR.

NOT VERIFIED: new hosted pipelines; Kotlin/native/GUI checks were not rerun for
this tests-only correction. Prior Menu Bar manual QA limits below still apply.
NEXT ACTION: commit/push only this existing PR branch, then stop immediately.
The owner/ChatGPT checks pipeline results separately; no post-push CI requests,
waiting or polling. Master, PR #14/#15 and their worktrees remain unchanged.

## macOS Menu Bar checkpoint — 2026-11-05

Branch `feat/macos-menu-bar`, isolated `hradar-menu-bar`, based on fetched master
`6760635`. Independent of PR #14/#15; no merges or changes to their branches.
App **0.6.0**: one compatible MINOR feature bump from master 0.5.0; schema unchanged.

VERIFIED (local macOS 15.8.1 Intel, Microsoft OpenJDK 21.0.12.1):
- Java AWT tray/native menu, lifecycle-bound status, guarded actions and one shared
  menu/web shutdown request; existing hook owns cleanup. DesktopRuntime alone owns
  home/settings launch URLs. Dev launch does not install a tray.
- `./gradlew :backend:build :backend:stageDesktop :backend:desktopMenuSmoke
  -PbundledWeb=true`: exit 0; **199 tests, 0 failures/errors/skips**. Real SystemTray
  registration/actions/disposal passed. Two child JVMs quit through menu handlers
  while health/browser adapters were stalled; exit 0, released port/session lease,
  removed marker. The health case failed before the reviewed startup-lock fix.
- Frontend production build exit 0; **64 offline Playwright tests passed**, including
  settings query retention across launch handshake/reload. **29 Python safeguards
  passed**; version synchronization, Node/Python/shell syntax and diff checks passed.
- Fresh Intel app/DMG built with LSUIElement and template-image JVM option before
  final ad-hoc signing. Glyph/resource, Mach-O architecture/linkage, bundled JVM/JNI,
  codesign and DMG checksum passed. Mounted DMG/ZIP **181 files** matched byte-for-byte.
- Mounted-DMG lifecycle smoke on isolated port **17129** exit 0: production home and
  settings through real launch endpoint, auth/security denials, duplicate refusal,
  restart/data preservation, newer-schema refusal, headless-startup cleanup and web
  shutdown. Port rebind uses SO_REUSEADDR, matching restart semantics with TIME_WAIT.
- No real profile/session/credentials or Telegram client used; existing installed
  app untouched. Native artifact reused read-only and checked against pinned TDLib.

NOT VERIFIED: ARM64 execution or hosted CI; local JDK is not the CI-pinned Temurin.
Physical Finder launch/no Dock, pointer clicks, light/dark/Retina appearance, physical
Mac installation and Developer ID/Gatekeeper/notarization need manual evidence.
Fake-TDLib cleanup does not establish a real Telegram Close exchange.

NEXT ACTION: commit/push only this feature branch and create Draft PR into master;
inspect CI once without waiting. Owner checks final hosted ARM64/Intel results and
[manual QA](MACOS_DISTRIBUTION.md#manual-qa--repeat-separately-on-intel-and-arm64-macos-15).
Integration with #15 must adapt only DesktopRuntime access issuance, preserve the
settings query and its response-flush shutdown fix, and reconcile the shared next
version. No merge/tag/Release or real-profile launch authorized by this task.
## PR #15 shutdown response ordering — 2026-11-02

Existing branch/worktree `feat/local-domain-1709` / `hradar-local-domain`, starting
at `78f596c`. App version stays **0.6.0**: correction within the same feature PR.

VERIFIED:
- Read exact ARM64 job124894514315 in installer run41321321620: first restart-smoke
  `stop()` failed with `page.evaluate: TypeError: Failed to fetch`. Fast CI and Intel
  installer passed at78f596c. Three ordinary isolated Intel restart runs also passed;
  these do not reproduce the intermittent ARM64 failure itself.
- Ktor3.6.0 `respond(200)` queues the response before the socket flush. Existing
  shutdown immediately started JVM exit afterward. A real-Netty regression holding
  the outbound flush failed on that ordering before the fix.
- Shutdown now awaits the response writer and a socket flush barrier for persistent
  connections. For `Connection: close` (or non-persistent HTTP/1.0), it awaits Netty's
  close-after-response instead. The intermediate unconditional barrier correctly
  failed a new close-connection regression and lifecycle smoke; both final cases pass.
  No sleeps, retries or blanket error suppression were added.
- Browser restart smoke now requires the complete200 JSON `{ok:true}`, retaining
  exit0, port reuse by a foreign listener, new process/capability, saved-tab recovery
  and stale-cookie/CSRF denial assertions.
- Final JDK21 backend build: **201 tests,0failures/errors/skips**. Bundled desktop
  staging,29Python safeguards, Node syntax, version and diff checks passed.
- Fresh Intel package/JVM/JNI/linkage/resource seal and DMG checksum passed. Mounted
  DMG/ZIP matched181files; full production UI/lifecycle smoke on isolated17119 passed,
  including graceful shutdown, restart/recovery and SQLite/session preservation.

NOT VERIFIED: new hosted ARM64/Intel result, physical installation or live Telegram.
All runtime checks used temporary synthetic profiles; `~/.hradar`, other worktrees,
master and PR#14 were untouched.

NEXT ACTION: push this fix to existing PR#15. Owner checks the new CI separately;
do not wait, watch or poll GitHub Actions after push. No merge, tag or Release.

## PR #15 independent final review — 2026-11-01

Existing draft [PR #15](https://github.com/PavlovILYA/hradar/pull/15), branch
`feat/local-domain-1709`, reviewed starting at `3e74206`; fetched master remains
`6760635` (0.5.0). Keep this PR at **0.6.0** and merge it before Stage C #14.
No Stage C integration, user-profile access, live Telegram client, merge or Release.

VERIFIED:
- Found and reproduced **High/P1** authorization bypass inherited from master:
  packaged `/%61pi/onboarding` returned 200 without a cookie while the canonical
  path returned 403. Ktor decodes segments/skips empty segments, but guards used
  raw paths. Encoded MCP management routes also bypassed Origin/CSRF classification.
  New regressions failed before the fix (14 targeted tests, 2 failures).
- Fixed both guards with one shared path classifier matching Ktor's segment
  decoding/empty-segment handling; malformed encoding fails closed. Regression
  coverage checks cookie/CSRF denial, authorized requests and unchanged MCP policy.
  Independent read-only re-review found no remaining actionable security finding.
- Found **Low** stale installer schema metadata (10 versus actual 11) and v9/v10
  distribution documentation. A new packaged assertion reproduced the mismatch;
  corrected metadata/docs and pass metadata into mounted-DMG lifecycle smoke.
- JDK21 `./gradlew :backend:build :backend:stageDesktop -PbundledWeb=true` exit0:
  **199 tests, 0 failures/errors/skips**. Frontend build exit0, full offline
  Playwright **63 passed**, Python **29 passed**, version and shell syntax checks pass.
- Fresh Intel package/JVM/JNI/linkage/resource seal and DMG checksum passed.
  Mounted DMG matched ZIP (181 files); complete production UI/lifecycle smoke passed
  on1709 and separate-port17119, including new path/metadata assertions, HMAC/forged
  marker denial, old-cookie/CSRF rejection, saved-tab recovery, SQLite/session
  preservation, newer-schema refusal and graceful shutdown (Chromium156.0.8078.4).
- Extra synthetic checks passed real authenticated SSE, cross-port interprocess
  session exclusion, SIGTERM cleanup and SQLite integrity. Production runtime
  defaults ignore smokePort without smoke and exclude Vite authority. System
  resolver returned both ::1 and127.0.0.1; smoke inspected IPv4-only listeners.
- Rechecked original-head hosted Fast CI40565762836 and macOS40565762872: SUCCESS;
  both architecture job logs include mounted-DMG lifecycle and restart success.
  Those results apply to3e74206, not this review's follow-up commit.

NOT VERIFIED: physical Finder installation/default-browser visual activation,
Gatekeeper/notarization, live Telegram session continuation, other browser/OS
combinations. All runs used synthetic temporary homes; `~/.hradar` was untouched.
No new complexity reduction is justified: bounded launch codes/HMAC/recovery each
retain a distinct security/lifecycle role.

NEXT ACTION: push this correction to the existing draft PR, wait for exact-head
Fast CI and both macOS architecture jobs, and record their final URLs/status in
the PR description and review handoff. No merge, tag or Release is authorized.

## Stable desktop origin checkpoint — 2026-10-27

Branch `feat/local-domain-1709` in isolated `hradar-local-domain`, base
`6760635` (Stage B merged); proposed app version **0.6.0** from master 0.5.0.
No Stage C logic or live profile changes. Canonical packaged UI:
**http://hradar.localhost:1709/**, listener strictly **127.0.0.1:1709**.
Dev stays 8080/Vite5173; account-free smoke retains an explicit separate port.

VERIFIED:
- macOS15.8.1 system resolver returns127.0.0.1; installed Chrome155.0.8059.85
  opened the hostname without hosts/DNS edits. Packaged production assets/REST
  passed actual Chromium UI/CRM and Chrome saved-tab restart/re-authentication.
- Final JDK21 `./gradlew :backend:build :backend:stageDesktop -PbundledWeb=true`
  exit0: **198tests,0failures/errors/skips**. Frontend build exit0; full offline
  Playwright **63passed**; Python **29safeguards** and version sync/check passed.
- x86_64 matching portable JNI synchronous smoke, packaged JVM/JNI/linkage,
  ad-hoc resource seal, DMG creation/checksum verification passed locally. Mounted
  read-only DMG matched ZIP byte-for-byte (181 files), then passed the complete
  production UI/Chrome restart/lifecycle smoke on1709. Full separate-port smoke
  on17119 also passed (installed Chrome156.0.8078.48 on2026-10-27).
- Packaged lifecycle on1709 passed exact listener inspection, Host/Origin/API cookie/
  CSRF/MCP-disabled denials, duplicate/foreign-port refusal, forged-marker HMAC
  denial without leaking marker secret, SQLite/session sentinel preservation,
  future-schema refusal and graceful shutdown. No Telegram client was created.
- Chrome kept the original tab across backend restart; a foreign listener captured
  its old cookie during downtime, which the next process rejected. The new native
  handshake in that browser profile restored the saved tab at the same root URL;
  old CSRF remained forbidden. Native launcher without smoke ignored smokePort17119,
  listened only on1709, used an empty isolated home and shut down cleanly.
- Independent review rejected an initial durable recovery bearer; removed entirely.
  Current process cookie/CSRF rotate, and re-authentication requires native launch.
  Re-review found no actionable issues. Packaged smoke caught concurrent launch
  codes invalidating each other; a red regression test reproduced it, fixed with
  at most8 pending individually single-use owner codes, verified by full build.

NOT VERIFIED / limits:
- Default-browser visual activation could not be observed: Chrome Apple-event
  automation timed out. The non-smoke launcher executed OS browse; actual packaged
  Chrome UI/restart were verified independently in an isolated browser context.
- Physical installation/Gatekeeper, live Telegram session continuation and other
  supported macOS/browser configurations were not exercised. Existing production
  8080/profile remained untouched. HTTP cookies are not port-scoped; these controls
  do not sandbox arbitrary local code stealing a current capability.
- Exact-head hosted ARM64/Intel checks are pending at this checkpoint; use the
  draft PR's live checks for subsequent evidence.
  Base master6760635 Fast CI had an Intel `hdiutil create: Resource busy` failure;
  backend/frontend/ARM64 passed. This is not evidence of our branch's hosted result.

NEXT ACTION: commit/push and open a draft PR; local checks are complete.
Inspect exact-head Fast CI and both hosted macOS architectures. Stage C is open
as PR#14 with the same proposed0.6.0: reconcile SemVer with current master before
the second merge, and rebase/retest this branch if Stage C merges first. No merge, tag or Release. Upgrade0.5.0 instructions:
[MACOS_DISTRIBUTION.md](MACOS_DISTRIBUTION.md#stable-local-address-and-upgrade-from-050).

---
## Stage C PR #14 repair and critical review — 2026-11-01

Continued clean existing `hradar-sources-c`/`feat/telegram-sources-stage-c`, starting
at actual PR head `a1241be9e9d94cd719adf2c6530e5c4c3f742cc5`. Fetched master remains
`6760635`; #15 is OPEN at `3e74206`, not merged. No real profile/session/messages,
other worktree or native client used. Review: [STAGE_C_REVIEW.md](STAGE_C_REVIEW.md).

VERIFIED:
- Historical Fast CI40394120563 failure reproduced locally: overview fixture omitted
  DTO description, and list-before-detail rendering crashed Projects on `.slice`.
  Fixture corrected; test explicitly gates that response order and retains original
  assertions. No timeout increase/removal. GitHub API returned zero run artifacts.
- Fixed local-read failure incorrectly returning success/navigating away from error.
  Browser regression RED before fix, GREEN after; unread/error/retry covered.
- Primary and independent backend inspection found no proven backend production
  correctness defect. Added atomic match/publication/checkpoint rollback; stalled
  recovery/access deadlines through two reopens; future13 refusal; local route
  cookie/Origin/CSRF/no-store regressions. Migration fixture preserves consistent
  legacy subscription/catalog/cursor/read notification/MCP grant plus B archive,
  project/card/note/rating/import/outbox via unchanged old-table snapshots.
- Final JDK21 `./gradlew :backend:build --no-daemon --console=plain` exit0:
  222tests,0failures/errors/skips (after final migration-fixture review correction).
  `npm run build --prefix frontend` exit0;
  `HRADAR_TEST_PORT=5184 npm run test:ci --prefix frontend` exit0,66passed.
  `python3 -B -m unittest discover -s tests -v` exit0,29passed. Canonical version
  and diff checks pass; staged secret check is required immediately before commit.
- App stays0.6.0/schema12: one version bump per existing PR, no advance to0.7.0.
  No architecture, port/hostname, external grants/sends, master/#15 integration,
  tag/Release or user data changes.

NOT VERIFIED at this pre-push checkpoint: hosted checks on the forthcoming commit.
Historical macOS40394120682 success belongs to a1241be only. Exact pushed-head
Fast/macOS results will be recorded in the existing Draft PR#14 description after
the authorized push. Live Telegram/owned-chat/native discussion, OS/phone/manual
installation and recovery against Telegram remain unverified by fake tests.

NEXT ACTION: commit/push only this branch, update Draft PR#14 and inspect exact-head
CI through completion, investigate relevant failures. Keep Draft pending #15 merge.
Then a separate authorized task must integrate master/version and repeat tests;
especially reconcile SourceRoutes old-Origin predicate, DesktopRoutes local-read
CSRF, Application lifecycle/DesktopAccess, frontend launch/local views and schema12
smoke expectations. Full risk list and owner QA are in STAGE_C_REVIEW/HANDOFF.

## Stage C implementation checkpoint — 2026-10-26

Isolated worktree `hradar-sources-c`, branch `feat/telegram-sources-stage-c`, base
fetched master6760635 (PR#13 merged), app0.6.0/schema12. Detailed handoff:
[STAGE_C_HANDOFF.md](STAGE_C_HANDOFF.md). No other worktree/profile was modified.

VERIFIED:
- Explicit owner-local source/template monitoring, activation checkpoint/no old-history
  flood, durable per-pair recovery, pause/resume, bounded backlog and out-of-order/overlap
  dedup. Local matches/subscriptions/rate deadline use isolated SQLite12 tables.
- Native-confirmed discussion discovery preserves original anchor separately from
  returned chat/thread; linked-group reads/search/archive/CRM enforce native scope.
- Targeted backend41tests passed, including fake-native source matrix, cancellation,
  HTTP security, access/rate errors and authentic schema11 migration rollback/reopen.
- Targeted Playwright2passed. Final JDK21 `./gradlew :backend:build
  :backend:stageDesktop -PbundledWeb=true` exit0:219tests,0failures/errors/skips.
  Frontend production build exit0; full offline Playwright65passed; Python29safeguards
  and canonical version check passed. Full suites ran once before PR.
- Scoped feature review and retry-fix re-review have no open findings. Latest master
  rechecked immediately before completion:6760635/app0.5.0, no incoming parallel PR.
  MINOR0.6.0 is synchronized; schema12 remains independent.

NOT VERIFIED: hosted Fast CI/macOS ARM64+Intel checks before initial PR push;
  live Telegram/account/OS/phone/manual installation are not exercised.
No local external permission/send path exists; no Bot/MCP/outbox expansion.

NEXT ACTION: review the DRAFT PR for feat/telegram-sources-stage-c and hosted Fast/
macOS ARM64+Intel results. Agent checks status once, never polls/dispatches. Owner QA
is in handoff. If parallel URL/port PR lands first, integrate master, choose next
MINOR and repeat affected checks before merge. No merge/tag/Release or real startup.

## Stage B implementation checkpoint — 2026-10-25

Branch `feat/telegram-source-reading` in isolated `hradar-sources-b`, base fetched
`origin/master`565edd8 including PR#11 merge1ceb871. App0.5.0, schema11.
Detailed code map, decisions, limits, commands and next-session recovery:
[STAGE_B_HANDOFF.md](STAGE_B_HANDOFF.md). Previous A handoff below is historical.

VERIFIED:
- Actual saved-key/chatId/scope recent/detail/search for normal cloud chats, basic
  groups, public/private supergroups/channels and wholeforums/native topics;
  username optional, no public resolution for private saved sources.
- Isolated scoped local archive with atomic forward10->11 migration, durable import
  checkpoints/limits/pause/resume/restart/rate waits, publication dedup, moved-topic
  membership invalidation and legacy archive read-in-place compatibility.
- Additive sourceKeys in local/mixed CRM projects; manual cards, notes/rating/stage,
  per-project scope evidence and restart persistence. Public Bot/MCP/archive adapters
  do not query local tables; local subscriptions remain disabled pending C.
- Final JDK21 `./gradlew :backend:build :backend:stageDesktop -PbundledWeb=true`
  exit0:194tests,0failures/errors/skips. Frontend build exit0; full offline
  Playwright63passed; Python29safeguards/version/staged-secret checks passed.
- Independent whole-change review found a mixed-project legacy evidence regression;
  corrected and covered for archive/favorite/template matches and wrong-source denial.
  Scoped re-review reports no outstanding actionable findings.
- Actual REST/services/temporary SQLite/fake-TDLib Playwright vertical workflow1passed;
  topic recent/search/archive/project/card/note/rating/stage/reload. No live account.

NOT VERIFIED: PR hosted workflows pending before first push;
real Telegram account/manual Mac installation not exercised. Completed archives
remain snapshots, searches have ephemeral bounded continuations. See handoff.
Existing production447551a runtime/profile untouched; no second TDLib session.

NEXT ACTION: commit/push this verified branch, open PR
against master and inspect exact-head Fast/macOS CI. Do not merge/tag/publish.

## Historical merged A handoff — universal Telegram sources — 2026-10-25

### VERIFIED: repository and CI

- [PR #11](https://github.com/PavlovILYA/hradar/pull/11) is **MERGED** into master
  (2026-10-25 11:30 UTC), merge commit `1ceb87156093c4b232561270de5f921c8fb17149`.
  Its final functional SHA is `447551a7e1ce0ba2af5d20799800676cbbc1608b`.
- Stage **A is implemented and automated-test verified**. B and C are not started;
  full all-chat reading/search/CRM/monitoring is not implemented by the catalog.
- Both PR workflows succeeded on that exact functional SHA:
  [Fast CI](https://github.com/PavlovILYA/hradar/actions/runs/40187356225) and
  [macOS Installers](https://github.com/PavlovILYA/hradar/actions/runs/40187356218).
  ARM64 and Intel each passed native checks, packaging, offline browsers and
  `Production UI and lifecycle smoke without Telegram/tools`.
- Local checks: **162 Kotlin tests**, **61 offline Playwright tests**, **29 Python
  safeguards**, frontend production build, bundled backend build/stage, version/JAR
  checks and source production lifecycle smoke. No real Telegram account was used
  by automated tests. Tracked/index secret scan passed before push.
- App version **0.4.0** is canonical in `gradle.properties`; SQLite schema is **10**.
  They are independent. This handoff is documentation-only: no version bump.
- The separate [post-merge master run](https://github.com/PavlovILYA/hradar/actions/runs/40189170465)
  was still running when checked. Do not infer its/tagging success from PR checks;
  recheck it if relevant. Tags belong to CI; no manual tag/Release is authorized.

### VERIFIED: A implementation and fixes

The catalog supports explicit metadata selection/save/delete/access recheck for
cloud personal chats, basic groups, public/private supergroups and channels, and
whole forums or native forum topics. `telegram_sources` uniquely identifies
`(chatId, scopeKind, nativeScopeId)`; username is optional metadata, not identity.
An opaque source key is a local row handle. Metadata DTOs exclude message bodies,
drafts and user phone fields. Secret/special topic chats are excluded.

Schema 9 -> 10 adds the catalog transactionally and copies existing stored chat IDs.
Legacy rows, templates, archives, CRM cards, notifications, bot data and cursors are
preserved. The authentic empty v9 fixture came from 0.3.0 code; synthetic preservation,
rollback/retry and reopen tests pass. Legacy public save/delete stays synchronized.
New entries are local-only and never enter `repo.channels()`, ALL subscriptions,
Bot menus/outbox or MCP grants. Cookie/Host/Origin/CSRF/no-store protections remain.

Fixed before merge, with regressions:
- Stable keys survive username changes; source refresh cannot resurrect a deleted
  row, and older browser responses cannot overwrite newer catalog state.
- Refresh now retries `/api/sources`, including recovery after an initial failure.
- Forum membership loss/non-forum metadata and known access denials persist
  UNAVAILABLE with the same key/scope. Recovery can restore AVAILABLE. Identity,
  transient-network and rate-limit errors are not blanket-caught as access loss.
- Failed run [40155481458](https://github.com/PavlovILYA/hradar/actions/runs/40155481458)
  had **two distinct UI causes**, not a SQLite/JNI/version failure: ARM64 job
  `121058417828` observed late archive initialization overwrite selected 5000 with
  server 1000; Intel job `121058417735` matched duplicate project text across a
  hidden retained Dashboard and active Projects screen. An edited-limit guard fixes
  the first; smoke hydrates Dashboard then scopes selection to active Projects for
  the second. Existing CRM/auth/restart/future-schema assertions were retained.

### NOT VERIFIED / limits

- Account-specific catalog completeness, actual forum/access-loss behavior and
  physical-Mac installation still need owner-controlled manual E2E. Fake tests and
  hosted installer smoke do not prove live Telegram message/phone delivery.
- New catalog entries, including public ones, are **metadata-only in A**. Their
  reading/search/archive/CRM and monitoring controls are intentionally unavailable.
  Existing username-based public-channel workflows remain functional.
- Catalog pages are bounded samples of known chats, not exhaustive Telegram search.
  Access is last observed metadata; UNKNOWN/AVAILABLE are not export/read grants.
  Topic Int IDs and discussion-thread Long IDs are distinct. Thread saves are
  explicitly rejected until C; no invented URLs or fallback to whole chat.
- Details, native signatures, limits and manual checks: [TELEGRAM_SOURCES.md](TELEGRAM_SOURCES.md).

### Local runtime and safety

The last verified real source launch uses existing `~/.hradar`, backend on
`127.0.0.1:8080`, UI at http://127.0.0.1:5173/. It runs functional SHA `447551a`;
its frozen classpath is in `hradar-sources/build/local-runtime/447551a/`, separately
from rebuild outputs. The synthetic preview was shut down. Do not assume process
IDs remain valid: inspect listeners/cwd before stopping or starting anything.
There must be one TDLib client/session. Do not read secret values/session contents.
The app consumes saved settings itself; real updates use the profile per AGENTS.md.
The original 9 -> 10 deployment was preceded by a stopped-database backup under
`~/.hradar/backups/`. Database/secret files are owner-only 600, directories 700.
This documentation task does not restart the app or touch user data.

### NEXT ACTION for a clean-context agent

1. Read AGENTS.md, this current section, TELEGRAM_SOURCES.md, ARCHITECTURE.md and
   VERSIONING.md. Historical entries below are not current run/permission commands.
2. `git fetch origin`; confirm current master includes PR #11. Create a new isolated
   feature branch/worktree from **current** origin/master; do not continue the merged
   A branch or alter main/other agents' worktrees. Preserve uncommitted work.
3. Wait for an explicit B task before coding. Follow the ordered B plan and acceptance
   gates in TELEGRAM_SOURCES.md. B must precede C; this handoff starts neither.
4. Before any private message storage/read path, audit shared Bot/MCP/archive/saved
   result adapters. Do not broaden `repo.channels()` or expose private data merely
   because local UI processing now supports it. Keep old public contracts working.
5. Use fake TDLib/temporary SQLite/browser fixtures for tests. Run backend build,
   frontend build/offline browsers, Python/version/secret checks and source lifecycle
   smoke; require both hosted architectures. B gets one next MINOR bump if authorized
   (0.5.0 if master remains 0.4.0); C follows its then-current version policy.

## Historical checkpoints — context only

Entries below predate this handoff. Their pending actions, PIDs, CI availability
and publication permissions may be obsolete; verify against current code/user task.

## Automatic stable version tags — 2026-10-25

VERIFIED: Existing Fast CI now reuses the dual-architecture installer workflow on
master pushes after frontend/backend checks; the final tag job requires all three.
Only the tag job gains contents:write and pull-requests:read. It checks exact
merged-PR SHA, stable canonical version and the immutable triggering push before
SHA, with ancestor validation. Unchanged versions skip; same-SHA tags are no-ops;
collisions fail without force updates. No release/signing is triggered.

VERIFIED: All 29 Python safeguards passed, including fake GitHub annotation/ref,
retry, races, conflict, unchanged version, feature/PR/manual guards, scoped workflow
permissions, sanitized API errors and old PR-base handling. YAML parsing passed.
Read-only review found one older-base issue; fixed by using push.before instead
of PR base.sha, with a regression test. Dashboard review found no other issues.
No actual Git tag was created and no GitHub-token mutation was exercised locally.

NOT VERIFIED: Live post-merge automatic tag creation; deliberately requires owner
merge followed by successful master CI. NEXT ACTION: review PR and check hosted
CI; do not merge/publish during this task. Normal stable tags now belong to CI,
per AGENTS.md and docs/VERSIONING.md. Version remains 0.3.0 once for this PR.

## Dashboard and workspace setup — 2026-10-25

VERIFIED: PR #9 is merged; `feat/workspace-dashboard` is isolated at
`hradar-dashboard`, based on fetched origin/master 88b2cee. Dashboard uses five
existing read-only endpoints for exact active-project/unread/source/subscription
counts, bounded recent projects/notifications and Telegram state. Existing SSE
and notification opening/read semantics are reused. No backend/auth/SQLite or
Telegram-login source changes. Setup derives dependencies from saved facts and
explicitly checks criteria of the latest active project, not all projects.

VERIFIED: Canonical appVersion is 0.3.0 (MINOR for Dashboard), synchronized by
scripts/version.py. Frontend production build and backend build passed (150 Kotlin
tests, zero failures/errors/skips). Offline browsers cover empty/partial/populated
workspace, unknown/failed/stale data, disconnected Telegram, monitoring, read flow,
rapid navigation, drafts, mobile and themes: all 51 offline tests passed.
Synthetic visual checks use no personal data. Existing backend/session left intact.

NOT VERIFIED: Real account/phone delivery, physical-Mac acceptance and GitHub
installer jobs for this branch. Dashboard health means observed read/event state,
not proof of successful external notification delivery. API inventory and setup
scope: docs/DASHBOARD.md. No merge, tag, release or application replacement.

NEXT ACTION: Complete final browser/workflow checks, commit Dashboard and the
separately requested automatic-tag CI changes separately, push and open one PR.

## Unified navigation and application version — 2026-10-25

VERIFIED: `feat/unified-navigation` starts at fetched `origin/master` fa65a5f
(merged PR #8). One grouped sidebar replaces competing navigation; sources,
templates and application controls have dedicated screens. Publication details
appear only beside search/archive publications. Visited forms retain in-memory
drafts; mobile navigation supports focus, Escape and both themes. Onboarding,
REST/authentication, SQLite and user storage behavior are unchanged.

VERIFIED: Canonical `gradle.properties` appVersion=0.2.0 (MINOR for new screens)
feeds Gradle/JAR, synchronized npm metadata, runtime identity and macOS packaging.
Apple build numbers are separate from SemVer; both CI architectures share one
allocation. `docs/VERSIONING.md` and AGENTS.md require a version decision at task
completion. CI checks metadata consistency without new dependencies.

VERIFIED: Baseline 35 offline browser tests passed before changes; all 41 pass
after changes. Production frontend build and bundled `:backend:build
:backend:stageDesktop -PbundledWeb=true` passed (150 Kotlin tests). All 16 Python
tests and staged-JAR version verification passed. Synthetic desktop/mobile
screens were visually inspected; a separate read-only navigation review found no
concrete issues. Tests use fake APIs/temporary data; no real Telegram client was
started and the existing user backend was left running unchanged.

NOT VERIFIED: Native Intel/ARM64 DMG lifecycle on GitHub runners and real account
flows for this branch. Overview is intentionally a useful placeholder. Screen
selection has no URL/browser-history routing; drafts survive screen changes, not
reload or logout. Independent offline machines do not share the local monotonic
build counter; normal distribution CI runs are serialized (see VERSIONING.md).

NEXT ACTION: Review/push this feature branch and open a PR to master; inspect its
Fast CI and macOS installer checks. Do not merge, tag, release or install over the
running application. Regression checklist: docs/NAVIGATION_REGRESSION.md.

## Safe onboarding diagnostics — 2026-10-25

VERIFIED: Error responses now carry a bounded numeric TDLib code, strict enum
identifier, known current auth stage and retry interval. Exact known errors retain
PHONE_CODE_INVALID/PHONE_CODE_EXPIRED; wait formats normalize to FLOOD_WAIT.
Unknown text and 406 remain opaque. Local failures have LOCAL_* identifiers and
no fabricated Telegram code. A compact details block displays diagnostics; copying
constructs exactly four independently validated fields, excluding raw error text,
form inputs, phone/email (including masked values), credentials and session tokens.
Clipboard failures use fixed text. Auth operations, desktop guards and storage did
not change; no dependency was added.

VERIFIED: `:backend:build` passed 150 tests (zero failures/errors/skips), TypeScript
production build passed, all 35 offline Playwright tests passed. Synthetic backend
fixtures test exact identifiers, unknown/prefix-injected messages, 406, numeric-code
bounds and stage sanitization. Browser fixtures test the four-field export, wait
values, injected extras and clipboard denial without writing the real clipboard.

NOT VERIFIED: Real Telegram delivery/physical Mac; no user secrets, profile or
TDLib session were read. NEXT ACTION: push this correction to the same branch;
gh is unavailable, so use the manual PR link. No merge or release is authorized.

## Telegram onboarding UX — 2026-10-25

VERIFIED: Isolated `hradar-onboarding` worktree/`feat/telegram-onboarding-ux`
starts at `origin/master` 19a8eaf, including merged PRs #6 and #7. Onboarding
now exposes masked delivery information, next method, cooldown and action status.
Finite guarded resend/phone operations use pinned TDLib methods; changing phone
keeps the real auth state until TDLib reports a transition. Concurrent/stale
requests and server wait intervals are enforced. Known errors map to safe fixed
messages; 406 stays opaque. Login codes/passwords/raw errors are never persisted
or logged. Test JVM excludes inherited TG_* credentials.

VERIFIED: New responsive themed login card, progress, delivery hints, phone editor,
countdown, loading states and preserved failed input. `:backend:build` passed with
149 tests, zero failures/errors/skips; frontend TypeScript/Vite build passed; all
34 offline Playwright tests and seven Python safeguards passed. New tests use fake
TDLib/HTTP, injected time and synthetic data. Desktop/light and narrow/dark UI
were visually inspected with synthetic fixtures. Packaged UI smoke selector was
updated for the new heading; script syntax and Git diff checks passed.

NOT VERIFIED: Live code delivery, account-specific SMS/email restrictions, real
2FA/phone replacement and mounted-DMG smoke for this branch. No real credentials,
user profile, session or database were opened; no real TDLib client was started.
Existing storage layout/security and Bot API behavior were retained.

NEXT ACTION: gh is unavailable; push the feature branch and provide the compare
URL for manual PR creation. After PR CI, use a controlled account on a Mac to
follow docs/TELEGRAM_LOGIN.md. Do not merge, release or overwrite an installed app.

## Bot settings + unified storage integration — 2026-10-23

VERIFIED: PR #6 unified-storage is in `origin/master` (`250628c`). The
`feat/bot-web-settings` worktree merges that commit and keeps the Bot API settings,
access controls, queue and invitation changes. `RuntimePaths` places the bot token
file at `~/.hradar/config/telegram-bot.json`; the unified startup migrator copies
an old saved bot file with private backup and conflict checks. SQLite v9 is accepted
as an old-layout database and includes bot access and invitation tables.

VERIFIED: Installer run 39855466503 passed Kotlin/React builds and all 32 browser
tests on both architectures. Both package jobs then failed in `scripts/smoke-desktop.py`
because it asserted schema v8 while the bot branch creates v9. The smoke and
installer metadata now expect v9; its newer-schema refusal fixture uses v10.

VERIFIED AUTOMATION: `:backend:build :backend:stageDesktop -PbundledWeb=true`
passed; `:backend:test` passed 146 tests with no failures/errors/skips. React
production build, 32 offline Playwright scenarios, seven Python safeguards,
Python smoke syntax and package shell syntax checks passed. All local tests used
fake Telegram ports and temporary storage. No real user storage or secrets were
opened.

VERIFIED CI: [Fast CI run 39915118552](https://github.com/PavlovILYA/hradar/actions/runs/39915118552)
and [macOS installer run 39915118520](https://github.com/PavlovILYA/hradar/actions/runs/39915118520)
completed successfully at `a4e15b4`. Both Intel and Apple Silicon passed native
and package jobs, including mounted-DMG production UI/lifecycle smoke; both unsigned
installer artifacts were uploaded. No signing or release was requested.

NOT VERIFIED: a real account upgrade, BotFather token or Telegram deep-link
activation. The local worktree has no native JNI bundle; installed-app smoke was
verified by the hosted macOS runners.

NEXT ACTION: test with a controlled bot on a Mac as described in docs/BOT.md,
then review PR #7. Do not merge or publish a Release without a separate decision.

## CRM master synchronization — 2026-10-12

VERIFIED: PR #4 was merged by the maintainer as origin/master `0a24f2e`.
Clean distribution worktree retained local integration `ba417de` and all prepared
CRM/desktop changes. Merged master into feat/macos-distribution only; four conflicts
were the previously integrated React navigation, desktop-aware CRM guard and docs.
Resolved with the verified integration versions; application code remains identical
to ba417de. Ports 8080/5173 free. No user profile/session/installed app touched.

VERIFIED: pushed integration head `1e8de4f`; Fast CI 38175051557 succeeded:
React build, 32 offline Playwright scenarios, 7 safeguards and Kotlin build.
Installer 38175051744 passed both native jobs and Intel packaging/mounted-DMG
CRM v8 lifecycle. ARM packaging found a fake-auth browser race: real SSE Credentials
status overwrote mocked HTTP Ready status. Reproduced locally; isolate SSE in the
CRM fake-auth context, preserve separate real onboarding and actual CRM REST/SQLite.

NOT VERIFIED: final dual-architecture installer run after the test correction.
NEXT ACTION: authorized push only to distribution, verify both installer artifacts,
checksums and provenance. No master merge, tag or Release publication.

## CRM v8 / macOS integration — 2026-10-11

Prepared in `feat/macos-distribution` from distribution `381e4c8` and CRM
`c754b63`. PR #4 and PR #5 remain OPEN; master/AI branch, live backend PID 72388,
user SQLite/TDLib session and secrets untouched. No PR merge or Release publication.

VERIFIED:
- Initial worktree clean; fetched origin and confirmed both PR heads/base master
  `077c974`. PRs mergeable. CRM Fast run 38145621920 and distribution Fast
  38167019291 / installer 38167019519 succeeded; both hosted architecture jobs
  passed. These prior installer artifacts do NOT contain CRM.
- CRM services/routes, migrations v8, production React project/Kanban navigation
  integrated with desktop onboarding/shutdown and localhost cookie/origin guard.
  Installer metadata declares schema v8 / recruitment-crm; both package jobs now
  run offline Playwright. Future-schema preservation test now uses v9.
- JDK 21 isolated `:backend:build :backend:stageDesktop -PbundledWeb=true` with
  checksum-verified Intel TDLib JAR: exit 0, 117 tests, zero failures/errors/skips.
  Migration matrix v1–v7 → v8/reopen and failed v8 DDL transaction rollback pass.
  React build exit 0; offline Playwright on owned port 5175: 32 passed; Python
  safeguards: 7 passed. `git diff --check` clean.
- Local Intel DMG/app ZIP created; hdiutil integrity, signatures, Mach-O linkage,
  bundled JVM/JNI and byte-for-byte mounted-DMG comparison (254 files) passed.
  Mounted-DMG smoke exit 0 on isolated port 18082/temporary home: real CRM REST
  creation/archive search/card notes/stage; production browser CRM (only Telegram
  authorization status mocked); v8 reopen preserves exact CRM/archive/source/template
  rows, integrity_check=ok / foreign_key_check empty; future v9 refused with rows
  intact; cookie/origin/CSRF denials, duplicate/busy-port refusal and shutdown pass.
- Local Homebrew JDK packaging correctly refused its external giflib dependency.
  Local smoke instead used the checksum-verified existing CI Intel app runtime;
  repository workflow continues to build with pinned Temurin 21.0.12+8-LTS.
  Initial overlapping isolated Gradle staging failed; sequential build succeeded.
  Browser smoke's incorrect status mock URL fixed and final check succeeded.

NOT VERIFIED:
- New GitHub Actions runs / hosted ARM64 and Intel installer artifacts for this
  integration: pending explicit branch-push authorization required by AGENTS.md.
  Local Intel smoke is not hosted dual-architecture CI evidence.
- Physical/quarantined installation, Developer ID/notarization, real Telegram
  onboarding/session continuation, notifications and real-user upgrade remain
  unverified. No real user database was opened or migrated. macOS 15+ only.

NEXT ACTION:
- After owner authorizes pushing this prepared distribution branch, push only
  `feat/macos-distribution`; run Fast CI and unsigned macos-distribution workflows
  on its exact head, verify both jobs/artifact checksums and strict provenance.
  Do not merge either PR, tag or publish a Release without separate approval.
- For manual upgrade stop old backend, back up stopped data/session privately,
  replace the app and verify CRM records/session on each physical architecture.
  Rollback restores the stopped pre-upgrade backup; never downgrade user_version.

## Standalone macOS distribution — 2026-10-11

Branch `feat/macos-distribution`, functional commit `d03b10a84525e7c70c074dcfeba6e03c647030fc`.
[PR #5](https://github.com/PavlovILYA/hradar/pull/5), targeting master; no merge, tag
or Release publication. This checkpoint supersedes the initial distribution notes.

VERIFIED:
- [Installer CI 38165466566](https://github.com/PavlovILYA/hradar/actions/runs/38165466566)
  concluded **success** on GitHub-hosted `macos-15` ARM64 and `macos-15-intel` x86_64.
  Both native and both packaging jobs passed; optional signing was skipped.
  [Fast CI 38165466300](https://github.com/PavlovILYA/hradar/actions/runs/38165466300)
  also succeeded. Original Fast/native-ARM workflows and `config/tdlib.json` are
  unchanged; the existing verified TDLib Release remains intact.
- Real installer artifacts, each containing DMG, executable/symlink-preserving app
  ZIP, SHA256SUMS and distribution/provenance metadata:
  [ARM64 artifact 11711454728](https://github.com/PavlovILYA/hradar/actions/runs/38165466566/artifacts/11711454728),
  [Intel artifact 11711887163](https://github.com/PavlovILYA/hradar/actions/runs/38165466566/artifacts/11711887163).
  Both are **unsigned internal beta** (ad-hoc seal, no Developer ID/notarization),
  product version 0.1.0, internal macOS bundle version 1.0.0, minimum macOS **15.0**.
- Both official pinned native builds passed architecture checks, account-free JNI
  execution, source identity, SHA256 and provenance. Separate portable build/cache
  namespace and static checksum-pinned OpenSSL 3.5.9; linkage lists only system
  libraries and `@rpath/libjvm.dylib`, provided by the bundled JVM. Independently
  downloaded native bundles and verified both binary hashes and exact-source,
  exact-workflow GitHub-hosted attestations. Public Java API and TDLib constructor
  IDs match across all 3426 classes; bytecode debug attributes/ZIP hashes can differ.
- Native jobs in subsequent installer runs restored successful architecture-specific
  bundle caches and skipped C++ compilation. First ARM native job took about 20 min;
  Intel about 39 min. Their original caller run 38161372825 was later cancelled
  after successful native uploads/cache saves to stop obsolete packaging. Final
  run rechecked/re-attested cached bundles and all installer jobs succeeded.
- Each installer job built production React/Kotlin, used Temurin 21.0.12+8-LTS,
  checked all Mach-O dependencies/OS targets and executed the bundled JVM/JNI.
  CI mounted the actual read-only DMG, compared **182 app files byte-for-byte** with
  app ZIP (including resource seals), then repeated native/runtime and real
  production-browser/lifecycle checks from the mounted volume. DMG creation uses
  hdiutil to preserve the app; jpackage's DMG repacking was found to change seals.
- Backend build: 78 tests, zero failures/errors/skips; React production build passed;
  17 offline Playwright tests passed, including fake phone/code/error/2FA/email and
  other-device-confirmation onboarding. No real Telegram credentials/client/session
  in automatic tests. Packaged smoke used isolated temporary homes, scrubbed TG
  environment and restricted PATH: cookie/Host/Origin/CSRF denial, duplicate and
  legacy-port refusal, SQLite/session sentinel preservation across restart,
  newer-schema refusal without downgrade/data loss, and graceful UI shutdown.
- Independently downloaded final DMG/ZIP pairs: all four SHA256 checks and all four
  provenance checks passed with repository, signer workflow, exact PR merge source
  `a1e7bdb0810d213ba15ed22e773ff25c69a3eb1a`, refs/pull/5/merge and denied self-hosted
  runners. Earlier successful installers also passed local hdiutil integrity checks
  and Intel mounted-DMG fake lifecycle smoke on macOS 15.5. App archives contain
  runtime/JNI/production code, not session/SQLite/API settings.
- Existing user backend PID 72388 on 127.0.0.1:8080 was left running; no real TDLib
  startup, authorization, user-data deletion, unrelated branch mutation or paid
  resource creation. Owned local test processes/temporary mounts were stopped.

NOT VERIFIED:
- Downloaded/quarantined installation on **physical** Intel and Apple Silicon Macs,
  Finder/LaunchServices browser activation/relaunch, real Telegram onboarding and
  continuation of a real existing session, live monitoring/notifications, sleep/
  network recovery and real-user upgrade. No Telegram authorization was attempted.
- Apple Developer ID signing, hardened-runtime operation and notarized/offline
  Gatekeeper acceptance: protected optional jobs are implemented but no paid Apple
  credentials supplied or used. Automatic updates are not implemented. CI tested
  macOS 15; later versions and all macOS <15 are not established as compatible.
- Current application supports SQLite through schema v7. A newer feature database
  is visibly refused and retained; use a build with that newer schema/features.
  Optional Bot API credentials remain environment-based, outside user-account UI
  onboarding. Existing MCP default-disabled/source-grant boundaries are retained.

NEXT ACTION (owner/manual QA): download the architecture-matching artifact, verify
checksums, stop the old development backend, open DMG and drag hradar.app into
Applications on macOS 15+. Confirm startup/onboarding and shutdown, then test a
stopped-data backup/upgrade preserving archive/subscriptions/session. Do not bypass
newer-schema refusal by deleting data. Configure protected Apple environments/secrets
and validate signed builds on both physical Macs before any separately authorized
public release. Exact setup/limitations: [MACOS_DISTRIBUTION.md](MACOS_DISTRIBUTION.md).

## CRM technical QA audit — 2026-10-11

Branch `feat/recruiting-crm`; PR #4 OPEN. Full report: [CRM_QA_REPORT.md](CRM_QA_REPORT.md).

VERIFIED:
- Reproduced and fixed actual search defects: swallowed link 429, lost completed
  sources on later 429, optional-link timeout, linked-template duplicates across
  pages, stale list template IDs and cross-project matching explanations.
- Atomic monitoring writes recheck current rules/saved sources. Removing a source
  during history RPC no longer writes revoked evidence or crashes recovery with FK.
- React regressions fixed: lost visible unsaved notes/rating, stale monitoring link,
  criteria caret mutation, delayed open overwriting another project, ineffective
  column retry, pending-save navigation/repeated submit and misleading link errors.
- Final isolated JDK 21 backend build: **114 tests, zero failures/errors/skips**,
  exit 0. v1–v7 migration/reopen matrix, failed-v8 DDL rollback, ten-source full
  bounded traversal, concurrent continuation and criteria-change races covered.
- Frontend build exit 0; offline Playwright **31 passed**; real REST/temporary SQLite/
  production SearchService with fake RPC browser workflow **1 passed** (desktop/mobile).
- 10k/50k archive and card data: bounded pages/filter/stats/search measured 300/1318 ms
  aggregate; 50k publications/100k linked notifications: two pages 1206 ms aggregate.
  These local Intel measurements are not a production latency/ARM64 guarantee.
- Pushed code head `4c2d018`: [Fast CI 38145471459](https://github.com/PavlovILYA/hradar/actions/runs/38145471459)
  completed successfully, both jobs green; logs confirm backend build and 31 browser tests.
- Schema remains v8, no user database operations or live Telegram tests. Live backend
  class files were not rebuilt; CI/native/AI/MCP/Bot production files unchanged.

NOT VERIFIED: live Telegram cursor changes/rate limits and original links; actual
in-flight TDLib RPC cancellation. Backend PID 72388 remains `0e833b7`, not restarted.
Search tokens remain ephemeral and limited to 10k inspected identities per chain;
matching uses existing 4000-character excerpts. See report for other practical limits.

NEXT ACTION: Review audit commits and final-head Actions in PR #4. Merge is
recommended only with green final CI; no merge is performed.
Manual testing needs a normal restart of the single backend, not a competing session.

## Project search and UX checkpoint — 2026-10-11

Branch `feat/recruiting-crm`; PR #4 remains OPEN against master. AI branch/module,
MCP security, native TDLib and CI workflows were not changed.

VERIFIED:
- Project search fills up to ten matches by traversing at most five raw pages /
  fifty publications per step, with a twenty-second source-fetch budget. Required
  terms remain AND, exclusions NOT, desired terms do not gate matches.
- Opaque continuations retain the last completed source cursor and seen publication
  identities. Overlapping pages, unchanged cursors, source/query/project changes,
  foreign/malformed/restarted continuations, partial failures, 429/FLOOD_WAIT,
  timeout and parent cancellation have automated coverage.
- Per-step unique scanned/matched counts, limit/exhaustion state, actual required /
  desired words and a bounded SQL lookup for already-added publications. Empty
  selected archive and missing saved sources have distinct states. No schema change:
  v8 remains current, existing migration/rollback/10,000-card regressions pass.
- UI orders sources before requirements, explains the next step, distinguishes
  archive/Telegram and failure/empty/budget states, offers continuation and cancellation,
  links actual originals and disables duplicate additions. Navigation remains unchanged.
- JDK 21 `./gradlew -p .tdlib-build/crm-search-check :backend:build`:
  **96 tests, zero failures/errors/skips**, exit 0. Source copy excludes native,
  credentials and user databases; live backend class files were not rebuilt.
- `npm run build --prefix frontend`: exit 0. Offline Playwright on owned port 5175:
  **23 passed**, including six search UX scenarios and existing sections.
- `scripts/test-recruitment-browser.sh`: real Ktor routes + temporary SQLite + fake
  Telegram, **1 passed**. Traverses thirty incomplete archive publications, then
  fifty Telegram non-matches followed by continuation to the real synthetic match;
  adds/reviews/moves the card, reloads notes, exercises mobile and archiving.
  Fixture compilation is now isolated from running backend classes; owned processes
  exit cleanly. No live Telegram/account/database operation was used for these checks.

NOT VERIFIED: Fresh live Telegram behavior under the new pagination. The existing
backend PID 72388 still runs the earlier `0e833b7` deployment; it was not restarted
or queried during this task. Frontend dev server serves working-tree UI changes.
Continuations are ephemeral (10 minutes, 128 cached states, max 10,000 inspected
identities per chain), not durable search snapshots. Evidence uses existing 4,000-
character excerpts; counts are not channel totals. See PR #4 checks for pushed-head CI.

NEXT ACTION: Review PR #4 and its checks. To manually try the new server behavior,
restart the single existing backend from this branch without starting a competing
TDLib client, then follow RECRUITMENT_PROJECTS.md. This task deliberately did not
redeploy against the user's database or merge master.

## CRM runtime deployment — 2026-10-11

VERIFIED: At the user's explicit request, stopped the old backend (PID 54482,
feat/bot-workspace `2e3f336`, adjacent hradar-feature checkout) and old frontend.
Confirmed both ports released before starting feat/recruiting-crm `0e833b7` from
hradar-crm. Reused the existing matching Java/JNI pair and private runtime environment;
no native rebuild, credential output, session deletion or competing TDLib client.

Created private-permission stopped-database backup
`~/.hradar/research.pre-crm-v8-20261011-135535.sqlite`; backup integrity check is `ok`.
Actual v7→v8 migration preserved 8942 imported_messages, one search_template,
zero matches, one bot_recipient and two publication_decisions. Projects endpoint
returns HTTP 200 with zero existing projects. Backend PID 72388 listens only on
127.0.0.1:8080; frontend PID 72372 serves this checkout on 127.0.0.1:5173, including
Projects.tsx. Health 200; TDLib authorized / connection Ready. No test project,
Telegram send, join or history import was initiated during deployment.

NOT VERIFIED: User's real project creation/review workflow and fresh live subscription
notification remain for manual testing. Automated CRM/SQLite/Kanban evidence is below.

NEXT ACTION: Open http://127.0.0.1:5173/, hard-refresh, choose Projects and follow
RECRUITMENT_PROJECTS.md. Create Senior Java Backend, find/add an existing publication,
save notes/rating/stage, refresh and verify persistence; compare stages in two projects.
Do not restore the pre-v8 backup without stopping the backend; restoration would remove
project work created after this deployment.

## Recruitment CRM checkpoint — 2026-10-11

Branch `feat/recruiting-crm`, based on master `077c974` (Bot PR #2 already merged).

VERIFIED:
- Typed RecruitmentProjectService and local REST CRUD, ACTIVE/ARCHIVED projects,
  mandatory/desired/excluded terms, saved source selection and template associations.
  Shared RecruiterService/SearchService, MatchingService and SubscriptionService;
  one stable explicit subscription per project, synchronized criteria and archive pause.
- React Projects list/form/settings and five-stage publication Kanban, notes, rating,
  manual classification correction with automatic reason, source/technology filters,
  text/notes search, sorting, statistics and bounded independent column pagination.
  Archive/Telegram discovery, saved publications and linked-template matches remain
  distinct; add is manual and duplicate-safe. Same publication has independent project state.
- SQLite v8 adds four tables and indexes; existing v1/v4/v5/v6/v7 fixtures survive
  forward migration. Temporary-database restart persistence, injected transaction rollback,
  duplicate identity, wrong-project/missing-resource denial and 10,000-card pagination pass.
  Source removal preserves existing cards and blocks new additions from removed sources.
- Final `./gradlew :backend:build --console=plain` exit 0: **86 tests, 0 failures,
  0 errors, 0 skipped**, JDK 21 test/toolchain. Existing Java bindings reused locally;
  no native build or live account used. `npm run build --prefix frontend` exit 0.
- `npm run test:ci --prefix frontend -- --config playwright.projects.config.ts`
  exit 0: **17 passed**, with all APIs mocked and owned frontend on 127.0.0.1:5175.
  `./scripts/test-recruitment-browser.sh` exit 0: **1 passed** against actual Ktor
  project REST and temporary SQLite, other APIs mocked. Scenario covers create/search/add,
  notes/rating/classification/stage change, filters, reload, 390px phone controls and archive.
  Script stops its fixture on 18081 and frontend on 5175; ports verified released.
- No BotService/BotUpdateHandler/MCP/Agent Bridge/LLM/agent-jobs.sqlite, CI or TDLib build
  script changes. Existing backend/session and user database were not modified/restarted.
  `git diff --check` passes. Guide: docs/RECRUITMENT_PROJECTS.md.
- Feature commit `8972aeb` pushed only to feat/recruiting-crm. [PR #4](https://github.com/PavlovILYA/hradar/pull/4)
  targets master. [Fast CI 38098840366](https://github.com/PavlovILYA/hradar/actions/runs/38098840366)
  completed **success** for `8972aeb3664abed288e926b78e96dc3d9f563beb`: frontend production
  build / 17 offline browser tests and backend pinned/attested Java JAR bootstrap,
  safeguard tests / Kotlin build and account-free tests. No merge or release.

NOT VERIFIED:
- Production v7→v8 startup and live project Telegram search/monitoring were deliberately
  not run against the user's existing session. Live delivery is not established by fixtures.
- Online/saved excerpts keep the shared 4,000-character limit; full text is in the original.
  Classification is conservative phrase matching, not semantic understanding. Offset pages
  can shift under concurrent edits. No drag and drop; accessible select/save controls exist.

NEXT ACTION:
- Review PR #4; no merge/release is performed or authorized. The documentation follow-up records the verified feature commit/run above.
- For manual deployment stop the single existing backend, make a stopped-database/SQLite
  backup, then start this checkout once. Follow docs/RECRUITMENT_PROJECTS.md. Rollback
  requires restoring the pre-v8 backup, not changing user_version in place.

## Feature/master integration — 2026-10-11

VERIFIED: Clean feature worktree before `git fetch origin`; merged `origin/master`
(`44828cf`, maintainer merge of CI PR #1) into `feat/bot-workspace` only. The sole
conflict was this handoff; both CI bootstrap and current mobile Bot/MCP reports are
preserved below. Historical deployment, missing-pin and approval statements refer
to their original checkpoints. Imported workflow/config/CI documentation match
master exactly; no TDLib build scripts were edited.

Local checks: `git diff --check` and staged check pass; no unmerged files or conflict
markers. `./gradlew -p .tdlib-build/merge-check :backend:build --console=plain` exited
0: 75 tests, zero failures/errors/skips. Source copy stays inside this worktree,
uses the existing Java JAR and excludes credentials, JNI and sessions; it avoids
recompiling classes used by the running backend. React production build exited 0;
offline Playwright passed all 16 tests using an owned frontend on port 5174 and
mocked APIs. Temporary Playwright config removed. Existing backend was not restarted;
no second backend, TDLib rebuild, user SQLite/session changes or merge into master.

NOT VERIFIED at commit time: PR #2 Actions for this merge commit; pending push.
Phone verification gaps from the mobile checkpoint remain unchanged.

NEXT ACTION: Push only the feature branch, verify PR #2 is mergeable and inspect
its Fast CI frontend/backend jobs to completion. No PR merge is authorized.

## CI bootstrap checkpoint — 2026-10-11

Worktree `/Users/pavlov/Projects/hradar-ci`, branch `ci/tdlib-bootstrap` only.

- **VERIFIED:** GitHub native run [38045478478](https://github.com/PavlovILYA/hradar/actions/runs/38045478478)
  succeeded at `ce6363e9da5d1d7bf2069241f8738ad4303b18ce` on master, including
  ARM64/JNI checks, Kotlin tests, provenance creation and artifact upload.
  Artifact `11667860623` is available until 2027-01-08. Earlier Fast run
  [38050957209](https://github.com/PavlovILYA/hradar/actions/runs/38050957209)
  passed frontend; backend log shows bootstrap guard exit 1 before Kotlin build.
  Downloaded artifact via authenticated CLI. Both SHA256 values match SHA256SUMS/metadata;
  both `gh attestation verify` commands exited 0 with exact repository, signer,
  master ref, build commit and GitHub-hosted runner requirements. Certificates
  identify that exact run. JAR classes/source identity, ARM64 `lipo`, and pinned
  upstream schema/original/patched CMake hashes passed independent checks.
  `otool -L` confirms external JDK/Homebrew OpenSSL dependencies. Verified hashes
  and build commit are now pinned in config/tdlib.json (see docs/CI.md).
  Seven Python safeguard tests passed again. JDK 21 `./gradlew :backend:build
  --no-daemon --console=plain` exited 0 with the downloaded verified JAR, no JNI,
  no Telegram credentials/session: 56 tests, zero failures/errors/skips.
  Fast CI supports bootstrap branch
  pushes and manual dispatch; no native workflow or product code changed.
  Commit `4b8272d` was pushed with explicit user authorization. Its Fast run
  [38093744547](https://github.com/PavlovILYA/hradar/actions/runs/38093744547)
  passed frontend and stopped backend at the unpinned bootstrap guard.
  With explicit user approval, the [first TDLib Release](https://github.com/PavlovILYA/hradar/releases/tag/tdlib-bc9c263e2bfee06aaab41e82db51a103376030bc-v1)
  is published with all four original assets. Uploaded asset digests match all
  originals, and the tag resolves to the exact verified native build commit.
  Local `fetch-tdlib-java.py` exited 0 using the permanent Release URL and
  installed the SHA256/provenance/class-verified JAR without JNI.
  Pinning commit `20d646d` is pushed to ci/tdlib-bootstrap. Its
  [Fast CI 38095719750, attempt 2](https://github.com/PavlovILYA/hradar/actions/runs/38095719750/attempts/2)
  concluded success: frontend production build and 14 offline Playwright tests;
  backend verified Release fetch, seven Python safeguard tests, Kotlin build and
  account-free unit tests (`BUILD SUCCESSFUL in 1m 15s`). No check was bypassed.
- **NOT VERIFIED at the CI checkpoint:** master Fast CI with these pins (no merge performed in that task).
  Intel local checks do not replace the GitHub ARM64 JNI smoke test; ARM64 JNI
  was not loaded locally. No TDLib rebuild, backend startup, master modification
  or merge occurred. Application processes in other worktrees were left untouched.
- **NEXT ACTION at that checkpoint:** maintainer review of [PR #1](https://github.com/PavlovILYA/hradar/pull/1)
  from ci/tdlib-bootstrap to master. Bootstrap is verified on the feature branch;
  merge remains a separate maintainer action, outside agent authorization.

PR #1 has since been merged by the maintainer into master (`44828cf`). Its changes
are being integrated into the Bot feature branch; no merge into master is performed
by this task. Historical bootstrap guards and missing-pin statements below are
superseded by the published Release and committed hashes above.

## Mobile recruiter checkpoint — 2026-10-11

This checkpoint supersedes runtime and task status below. Branch `feat/bot-workspace`;
previous Inbox work preserved in `dfa8aa0` and `b5fbcdd`. Feature push authorized;
no master merge, CI configuration or TDLib build-script changes.

VERIFIED:
- `/find` reuses SearchService/TDLib for saved public sources and existing SQLite
  archive reads. Explicit mode/source selection, ten results per page, five-page
  budget, navigation, original links, per-operator save/reject and watch creation.
  No claim of global Telegram coverage. Archive query is a literal phrase.
- `/watch` persists the dialog, previews and confirms a genuine SearchTemplate via
  SubscriptionService. React refreshes shared templates on opening its tab and with
  “Обновить подписки”. `/saved` and React “Избранное” expose durable decisions.
- SQLite v7 preserves archive/templates/recipients, adds unique operator/publication
  decisions, expiring bot workspace and match publication dates. Rejects suppress
  untreated results and future notification of that publication for that operator.
  Digest uses actual matches for today/rolling seven days; read state remains shared.
- Read-only MCP `list_saved_results`/`get_saved_result` enforce the existing source
  grants. There are 14 tools including the preserved separately consented publication
  tool. `/ask` remains unconnected; isolated-runtime specification in AGENT_BRIDGE.md.
- Backend build exit 0: 75 tests, zero failures/errors. Built an isolated copy with
  identical backend sources and existing matching TDLib JAR, without credentials,
  native session or a second backend. Tests use fake BotGateway/Telegram and temporary
  SQLite, covering migrations, bounded pagination, duplicate save/events, rejection,
  stale callbacks, cancellation/restart, denied access and transaction rollback.
- React production build exit 0. Offline Playwright: 16 passed. Temporary config used
  an owned frontend at 127.0.0.1:5174 with mocked APIs; removed after verification.
- Stopped old backend/frontend before deployment, backed up SQLite privately at
  `~/.hradar/research.pre-mobile-v7-*.sqlite`, then started this checkout. Exactly one
  backend listens at 127.0.0.1:8080 (PID 54482); frontend at 127.0.0.1:5173.
  Health 200, TDLib authorized/Ready, Bot API running with successful polling.
  Actual v6→v7 migration preserved 8942 archive messages, one template and one bot
  recipient. Real bounded `java` search in one saved public source returned five
  Telegram results with next cursor; archive returned five of 1681 matches.
  Live saved endpoint and browser view respond correctly with empty saved state.

NOT VERIFIED:
- No real phone command/callback or outgoing test message was initiated. Complete
  phone workflow, newly created real subscription, fresh matching publication delivery
  and period digest navigation require operator verification. Current match count is
  zero; fake-port notification evidence does not establish real phone delivery.
- No Codex/AI runtime is executed from Telegram. Agent Bridge remains a specification.

NEXT ACTION:
- In the registered private bot chat send `/find java`, choose Telegram and a saved
  public source, navigate and save a card; check `/saved` and React “Избранное”.
- Use `/watch`, complete the fields/source selection and confirm the preview. Open
  React “Шаблоны” or press “Обновить подписки”; verify the same active subscription.
- Personally publish a new matching post in an authorized monitored test source;
  verify the existing notification arrives, then `/digest` today/seven days and open
  the match. Use `/help` and docs/BOT.md for cancellation and limits.
- For rollback stop the backend and restore the stopped-database backup before
  running an older binary; do not downgrade v7 in place or run a second TDLib client.

## Runtime follow-up — 2026-10-11 (historical)

VERIFIED: User reported new commands unavailable. Listener PID 68501 was still the
old adjacent `hradar` checkout; its live MCP listing had nine tools. Stopped that
backend with SIGTERM, verified port release, created a private-permission SQLite
backup (`~/.hradar/research.pre-inbox-*.sqlite`) and started exactly one backend from
`feat/bot-workspace` at `dfa8aa0` (listener PID 50722). Existing ignored local config
and compatible JNI were reused; no native build or tracked scripts were changed.
`/health`=200; live MCP lists 12 tools including the three new operations; Bot API
state=running, no notice, successful poll recorded; TDLib authorization/connection
Ready. Production migration to v6 preserved 8,942 archive messages, one template,
one bot recipient and the prior match/source counts. There are currently zero saved
matches and zero MCP source grants; empty Inbox is expected, not a search failure.

NOT VERIFIED: Phone display and new command/callback responses still require the
operator to send commands. No ad-hoc outgoing message or competing getUpdates was
issued during diagnosis. Earlier statements below that this branch was not deployed
refer to the preceding checkpoint and are superseded by this runtime follow-up.

NEXT ACTION: In the existing registered private bot chat, resend `/help`, `/sources`,
`/matches`. To populate Inbox, enable monitoring and personally publish a fresh
matching post in an authorized test source. MCP match reads additionally need explicit
source grants. No push or merge.


Historical checkpoint: 2026-10-11, Telegram Inbox and safe MCP publication, branch
`feat/bot-workspace`, based on `ae7b322`. No push, merge, CI/script changes or backend
restart. Previous checkpoint evidence is retained below as historical context.

## VERIFIED — previous Inbox task (historical)
- `/matches`, `/sources`, `/digest`, `/help`, inline saved-publication navigation,
  read marking shared with React, and verified original-link buttons implemented.
  Normal navigation edits the current bot card through the existing durable outbox;
  proposal review opens separate cards to preserve confirmation controls.
- MCP has 12 registered operations: eleven reads, including `list_recent_matches`
  and `get_match_details`, plus non-read-only `bot_publish_matches`. Reads filter
  saved matches by the existing source allowlist before pagination; no Telegram
  call is needed. Structured match text is clipped to 2000 characters.
- Publication accepts only 1–10 existing allowed match IDs for a registered operator.
  Separate `/agent_publish on` and per-request private-chat confirmation required.
  Ten-minute expiry, recipient binding, three-request budget, transactional outbox
  creation, replay protection and restart persistence verified with fake ports.
  Permission/source revocation cancels pending publications. Delivery rechecks before
  optional original-link lookup and immediately before Bot API send.
- SQLite v6 migration adds publication consent/request tables and expiry index.
  v1/v4/v5 migration fixtures preserve existing research and bot queue/cursor records.
  Confirmation/outbox rollback tested with a rejecting SQLite trigger. Recovery and
  older-binary rollback require a stopped-database backup, documented in BOT.md.
- Final `./gradlew :backend:build --console=plain`: exit 0, **62 tests, 0 failures,
  0 errors**, JDK 21 toolchain. Existing TDLib Java JAR reused from adjacent checkout;
  no JNI/native build. Tests use isolated temporary databases and fake Telegram ports.
- `npm run build --prefix frontend`: exit 0. Offline Playwright: **14 passed** via
  `npm run test:ci --prefix frontend -- --config playwright.inbox.local.config.ts`.
  Temporary config used an owned frontend on 127.0.0.1:5174 to avoid the running
  checkout's UI; all test APIs mocked, no second backend. Config removed afterwards.
- Agent Bridge proposal in `docs/AGENT_BRIDGE.md` defines consent, source scope,
  isolated bounded worker, cancellation/restart and review stages. No model/CLI/shell
  execution is connected to Telegram.

## NOT VERIFIED — previous Inbox task (historical)
- Real bot command/edit/phone delivery and MCP publication confirmation were not
  exercised against Telegram. Fake API success does not prove phone display.
- Existing backend PID 68501 was identified in the adjacent `/Users/pavlov/Projects/hradar`
  checkout and left running. This branch has not been deployed; production SQLite
  was not migrated. No messages were sent to real recipients.
- Bot API has no exactly-once send guarantee; a send already in flight cannot be
  recalled by revocation. Deleted/uneditable bot cards can produce a permanent edit
  failure; reopening `/matches` provides a fresh card.

## NEXT ACTION — previous Inbox task (historical)
Stop the one existing backend; back up its SQLite database; deploy this branch with
compatible existing TDLib artifacts and start exactly one backend. Follow the manual
Inbox, original-link, consent/cancel/confirm/revoke and phone checks in `docs/BOT.md`.
Do not run a competing getUpdates consumer. Push requires separate user approval.

---

## Previous checkpoint — 2026-10-10 (historical)

Verified 2026-10-10. Milestone: optional Telegram Bot API notifications and controls.
Existing documentation changes preserved separately in checkpoint `b3440d0`.
Previous CI fix: `ce6363e`; CI files, TDLib build scripts and config/tdlib.json were not changed. No git push.

## VERIFIED
- Independent HTTPS BotGateway / BotService / BotUpdateHandler use getUpdates long polling and shared application services. One TDLib user client remains read-only. No webhook, public endpoint, LLM/Codex execution or MCP bot-send tools.
- TG_BOT_TOKEN is optional. Missing/invalid allowlist blocks all bot processing; token is never serialized/logged. Every message/callback checks numeric sender ID, private-chat type, chat/user identity and bot sender flag. /start is explicit opt-in. /status, /subscriptions, /pause and /resume use bounded inline menus and the same SubscriptionService as REST; all operators control shared subscriptions.
- SQLite v5 migration adds bot recipients, bot-specific cursor/cooldowns and outbox. Match, existing in-app notification and opted-in delivery rows commit atomically through the existing NotificationService/repository pipeline. Unique event/recipient identity prevents duplicate creation; old matches are not backfilled and pre-registration publications are skipped. Command action/reply/update cursor commit together; replays cannot reapply actions.
- Durable retries handle network failures with backoff and global 429/retry_after cooldown (including callback errors). Permanent 400/403 sends become failed; 401 stops requests until restart. Delivery attempts are spaced by at least 1.1 seconds. Cancellation leaves pending events intact. Removing allowed users cancels pending deliveries; bot identities are isolated.
- Optional original link is obtained through GetMessageLink with a bounded lookup and validated Telegram HTTPS URL. TDLib IDs are never converted to guessed post numbers. Payloads contain only a short excerpt; sent/cancelled payloads are cleared while deduplication keys remain.
- React “Интеграции → Telegram Bot” shows safe status, registration count, pending/sent/failed messages and retries; refresh and periodic updates work. /api/integrations/bot contains no token, user IDs or message content. .env.example, README, ARCHITECTURE, ROADMAP and docs/BOT.md describe setup and real verification.
- Backend build passed: 56 Kotlin tests, zero failures/errors (16 bot tests plus all existing 40, including MCP). Fake Bot API tests cover opt-in/denial, no historical backfill, match dedup, transactional rollback, network/429/callback cooldowns, restart, shared pause/resume, cancellation, permanent failures, migration preservation, safe response decoding and disabled status REST. Tests need no bot token, internet or authorized TDLib account.
- Frontend TypeScript/production build passed; all 14 offline Playwright tests passed, including bot status/queue/error/refresh and existing UI/MCP regressions. Six live-Telegram frontend scenarios were not rerun.
- Single local backend restarted successfully without bot configuration. Real /health, /api/integrations/bot (disabled), /api/telegram/me and latest-N @telegram history returned 200; authorization/connection Ready and 10 real messages. A real browser displayed bot status from the actual backend.
- Local v4 → v5 migration retained 8,942 archive messages and existing template, notification and MCP source counts. A private-permission local pre-migration backup was created outside Git. TDLib/session/native artifacts were reused; no native rebuild or local-data deletion.

## NOT VERIFIED / limitations
- Follow-up runtime restart: previous backend PID 61565 stopped with SIGTERM, port released, ./scripts/run-local.sh relaunched detached with current .env. Current listener PID 68501; /health=200 and TDLib authorization/connection Ready. Real Bot API identity/getUpdates succeeded: state=running, no notice, successful poll timestamp, zero registered recipients. No token or secrets printed.
- Real sendMessage and notification arrival/read on a phone are still NOT verified; no outgoing test message was sent. Fake API success and Bot API acceptance do not prove phone display.
- Bot API cannot guarantee exactly-once delivery: crash/cancellation between Telegram acceptance and SQLite acknowledgement can redeliver. Permanent errors may prevent delivery; failed rows are not automatically resent by /start. Queue counts include command replies.
- Backend/Mac must remain running/online for delivery; browser may be closed. Existing bounded monitoring recovery is reused, not a global/public-message stream. Pausing a rule stops future matching, not already queued events.
- All allowlisted operators can see/control all existing monitored subscriptions. This is separate from agent/MCP source permissions; no Agent Bridge or unrestricted bot sender exists. Credentials/allowlist changes require local configuration and restart.
- v5 is forward-only; an older binary requires restoration of the pre-upgrade backup. Existing history import, global-search, browser-notification and MCP limitations remain; see their documentation.
- Native ARM64 CI and trusted-release bootstrap remain separate pending work. Previous native run failed before compilation on unavailable CMake 3.31.8; the 3.31.10 fix was committed separately. No new CI execution or publication was performed here; real artifact checksums remain unfilled.

## Run / checks
Backend: `./scripts/run-local.sh`; frontend: `npm run dev --prefix frontend`.
Checks: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew :backend:build`; `npm run build --prefix frontend`; `npm run test:ci --prefix frontend`.
Stop the backend before rebuilding/restarting; never run two clients against the same session or two pollers for the bot.
Bot setup and manual phone check: [BOT.md](BOT.md). Existing MCP: [MCP.md](MCP.md). Separate CI bootstrap: [CI.md](CI.md).

## Single next action
Bot API is now running with current local configuration. Send /start from an allowlisted private account, then personally publish a fresh matching test post in an authorized test source and verify delivery on your phone using docs/BOT.md.
