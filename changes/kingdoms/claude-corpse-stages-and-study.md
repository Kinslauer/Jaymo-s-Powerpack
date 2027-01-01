# study a beast you've locked onto
- **Hold T to study** (Andy, 2026-12-31: "lock onto a rat and study it with a key"): lock onto a beast with the middle mouse button and hold the Inspect key for a second and a half (half a second for a Ranger). It gets its Field Guide page, with everything a spyglass scan gives (a Druid's shape, a Ranger's star). In sight, and within 8 blocks, or 16 for a Ranger.
- **T: Show info** once you know it: opens its page.
- **Sneak + T: Track**, only for Rangers and anyone with Read the Ground, on a beast they know: its prints alone show for 90 seconds, in sight of it or not, as far and as old as they can read. Again to stop.
- The prompt sits with the other key hints at the right edge, with a bar that fills while you hold. The camera follows the beast while you study it; turning the mouse takes it back.
- **Tinkerers** holding T on someone using an ability they can copy take notes three times as fast, with a bar showing how far along they are.
- `fieldguide.Studying`, client `StudyClient`, `MimicStudy#noting`/`#note`. `TrailReading#follow`. Game tests `BodyRotTests` (Kitchen's rot, end to end) and `StudyingTests` (who can track, and how far each studies).
- Not played.
