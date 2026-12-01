# Bot mobile implementation plan

- [ ] Transport: typed safe errors, request operation, worker/probe diagnostics,
  edit fallback and fake gateway tests; no weakening of profile ownership/lifecycle.
- [ ] Data facade: explicit profile-local owner source/delivery grants, unified inbox,
  shared source search/archive/bookmarks/templates, local outbox bridge and revoke guards.
- [ ] Menu: nonce/message-bound persistent screen, /start reset, safe text input,
  callbacks/back/home/refresh/cancel, owner-only shared mutations, compatibility aliases.
- [ ] Web: real transport/recipient/queue state, saved-connection probe and explicit
  source/delivery consent; offline Playwright regression, no token disclosure.
- [ ] Version0.13 sync/check; fake/temp backend, frontend/Playwright/Python/macOS checks.
- [ ] Docs/manual acceptance, commits, one Draft PR master; no merge/Release.
