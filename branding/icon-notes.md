# AMK supplied logo — 15 October 2026

The user supplied ChatGPT Image Oct 14, 2026, 07_57_04 PM.png and requested this
exact design. branding/amk-icon-master.png is a byte-identical copy. No image
generation or design editing was used for this update. Android and iOS exports
only resize the source to their packaging dimensions. The adaptive foreground
uses an 18.5% inset, keeping the complete white mark within Android’s
guaranteed 66dp safe zone on its 108dp layer. The outer fill samples the supplied
image’s teal edges, avoiding a contrasting border. A circle test confirms all bright white strokes fit (maximum radius
590.2 pixels versus available radius 627 in the original 1254-square image).

The mapped bright-white radius is 32.0dp, below the 33dp guaranteed radius.
Reference: https://developer.android.com/develop/ui/compose/system/icon_design_adaptive

The supplied design includes its complete brow, eye, pupil, descending stroke
and curl. Prior generated-icon prompts/history are preserved in icon-notes-rc1.md
and earlier notes. Do not regenerate or replace this master without user direction.
