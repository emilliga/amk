# AMK Plus: archived snapshot

On 28 Nov 2026 the owner asked to remove AMK Plus from the apps and keep a copy so it can come
back "when we have enough users that actually generate a cost to us". The same day the owner
chose instead to keep AMK Plus hidden until a user reaches the free monthly limit; see
`docs/plus-at-limit-test.md`. The copy was made first and stays as a reference.

- **Branch** `archive/amk-plus` and **tag** `amk-plus-archive-2026-11-28` point to `725116f` (main,
  Android rc40). They hold the complete state:
  - Android `PlusActivity`, the menu entry and keyboard row, Play Billing and Integrity in
    `android/store/java`.
  - iOS `PlusController`, StoreKit 2 and the keyboard AMK Plus section.
  - Gateway sessions, entitlements, webhooks, Family, plus-for-all and founder slots.
  - The tests and `docs/monetization-plan.md`.
- **To see or restore a file:** `git show amk-plus-archive-2026-11-28:<path>`, or
  `git checkout amk-plus-archive-2026-11-28 -- <path>` on a new branch. Then run the gateway
  tests, `scripts/build.ps1`, the iOS XCTests and the guardrails.
- **Never** delete or move the tag. A later full removal should start from it.
