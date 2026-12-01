# Bot mobile implementation plan

- [x] Transport: typed safe errors, request operation, worker/probe diagnostics,
  edit fallback and fake gateway tests; no weakening of profile ownership/lifecycle.
- [x] Data facade: explicit profile-local owner source/delivery grants, unified inbox,
  shared source search/archive/bookmarks/templates, local outbox bridge and revoke guards.
- [x] Menu: nonce/message-bound persistent screen, /start reset, safe text input,
  callbacks/back/home/refresh/cancel, owner-only shared mutations, compatibility aliases.
- [x] Web: real transport/recipient/queue state, saved-connection probe and explicit
  source/delivery consent; offline Playwright regression, no token disclosure.
- [x] Version0.13 sync/check; fake/temp backend, frontend/Playwright/Python/macOS checks.
- [x] Docs/manual acceptance guide and commits; Draft PR master prepared, no merge/Release.

Verification: backend331, full offline Playwright105, Python32; local Intel mounted
DMG production/lifecycle smoke passed. Real Bot API, physical sleep/wake/two bots
and hosted Fast CI/Intel/ARM64 remain unverified; owner requested no CI waiting.
