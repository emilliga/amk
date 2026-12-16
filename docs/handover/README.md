# Handover

Since 2 December 2026, every handover entry is its own file in [entries/](entries/), named `YYYY-MM-DD-HHMM-<slug>.md`. Before that, the entries were all at the top of one file, so every merge conflicted there. With one file each, parallel branches never touch the same file.

- **Write one:** `python -I scripts/handover.py new "<title>"`. It creates the file from the template; fill in the owner's words, branch and commits, what changed, the checks, and what's pending.
- **Read the latest:** `python -I scripts/handover.py list` shows the newest entries first. Start there when picking up work.
- **Checked:** `tests/handover_test.py` checks the names and titles.
- **Archive:** everything up to 2 December 2026 stays in [../handover.md](../handover.md), newest first. Older references to "the handover" mean that file plus these entries.

Each entry is short: the owner's words, the branch and commits, what changed, the checks with results, and what's pending (who or what it waits for).
