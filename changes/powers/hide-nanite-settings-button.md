# nanites - settings button hidden until you have nanites
- **Pause menu**: the "Nanites" button in the corner only shows once you have nanites absorbed (Andy 2026-12-09). The nanites menu key and `/nano menu` don't open the Nanites screen before then either; the same check the H menu tab and the ] wheel slot already used (`NanoAttachments.absorbed()`), via `NaniteBodyClient.hasNanites` and `NanoInput.tick`.
- Built by CI; not played.
