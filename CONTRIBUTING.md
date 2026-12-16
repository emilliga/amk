# Contributing to AMK

Thank you for helping. Contributions are welcome for keyboard layouts, word lists, translations of the interface, bug reports and code.

## Licence of contributions

Contributions are accepted under the same licences as the part they change (see [LICENSING.md](LICENSING.md)), with no separate agreement:
- code under the Apache License 2.0 (section 5 of the licence: what you submit is licensed under it);
- documentation under CC BY 4.0;
- dictionary and word-list data under CC BY-SA 4.0.

By opening a pull request you confirm you have the right to submit the work under those terms. Add a `Signed-off-by:` line to each commit ([Developer Certificate of Origin](https://developercertificate.org/)), for example with `git commit -s`.

Keyboard layouts may be passed on to CLDR and Keyman; say in the pull request if you do not want that.

## Before you open a pull request

- Run `powershell -ExecutionPolicy Bypass -File scripts/guardrails.ps1` and the tests for the platform you changed (`scripts/build.ps1` for Android; the Xcode tests for iOS).
- Use synthetic text in examples and tests, never real messages or personal data.
- Never commit signing keys, passwords, API keys or `google-services.json`.

## Data sources

New dictionary data must come from a source whose licence allows redistribution and commercial use. Pin every downloaded file by SHA-256, as the scripts in `scripts/` do, and add its credit to `assets/licenses/`.
