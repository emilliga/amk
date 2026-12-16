# Android RC11 touch targets

Version 1.0.0-rc11 (16), based on RC10 cf150b1.

Letter gaps now route touches to the nearest key center using current view
bounds. Direct key hits retain priority. Control keys participate in selection
but only letters receive gap forwarding, protecting space, shift, backspace,
Enter, symbols and emoji controls. Numeric/symbol/emoji layouts retain their
existing handling. Visible key sizes, spacing and themes are unchanged.

The selected button receives the full translated gesture, preserving previews,
accent long presses and movement cancellation. A gesture stays with its initial
key; rerendering or detaching the layout cancels a pending forwarded gesture.

Validation: 183 existing JVM regressions and 13,454 geometry checks pass, including
horizontal and vertical gaps, deterministic ties, direct control hits, edges,
empty layouts and landscape dimensions. Android compilation passes. Physical
phone acceptance is pending; ADB is unavailable in this session.

Phone checks before Play upload: tap horizontal gaps and gaps between letter
rows, hold near an accented letter, move away before release, then check space,
shift, repeating backspace, Enter, symbols, emoji, portrait and landscape.
The local APK uses the existing alpha signing key. No Play Console upload is
part of this change. Signing keys and build outputs stay outside Git.
