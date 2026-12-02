# AAA polish: hit weight, hurt side, music in a fight, jump buffer, warm-up
From Andy's AAA polish tips (2026-12-02). Only the gaps; what the pack already had is listed at the end.
- **Light hit-stop** (`HitWeightClient`, `HitStopClient.flick`): your own melee blow holds you and the one you hit for 40 ms (about two frames). Heavies keep `HitStop`'s 2 to 4 ticks.
- **White hit flash** (`HitFlashMixin`, `HitFlashGeoMixin`): a body struck flashes white for 90 ms, then the red tint as before. GeckoLib mobs too.
- **Finishing push** (`HitWeight.Push`): a killing melee blow, or an execution's last blow, pushes your view in a touch (0.16 blocks, more on a big body) and eases back over 12 ticks. No FOV change. Less under Reduced motion, none with `/shake off`.
- **Two-layer hit sound** (`HitWeight`, `tools/gen_impact_layers.py`): every melee blow that lands gets a low thump (louder and deeper the harder it hit and the bigger the hitter) and a short bright tick (higher for a quick weapon). Both quiet; the material sounds still say flesh, bone, metal or plate.
- **Music dip before a heavy** (`MusicFilter`): while your heavy is held back the music sinks a little; as you let go it dips to 40% until the blow lands, then comes back over a second.
- **Hit side, not a flash all round** (`PainHud`): the red hurt edge now brightens on the side the blow came from (top ahead, bottom behind, the sides), with a faint frame elsewhere. A hit from nowhere (a fall, poison) still frames all round.
- **Muffled music when hit** (`MusicFilter`): the music's high end is cut for a moment when you take a hit and comes back over a little over a second. Needs OpenAL EFX (every normal sound device has it); without it nothing changes.
- **Grey at low health** (`HurtGrey`, `post_effect/hurt_grey_1..4`): under 30% head or body the world's colour drains in four steps, most at 5%. The heartbeat is the one `PainHud` already played. Not while downed (that has its own grey).
- **Jump buffer** (`JumpBufferClient`): a tap of Jump let go up to 4 ticks before landing jumps as you land. Not if the air already used the press (a second jump, coyote time).
- **Title screen warm-up** (`Warmup`): every Powers, Kingdoms and Kitchen screen effect is loaded and run once off screen while the title screen is up, one a tick, so its first use mid-fight doesn't hitch. The blade sounds and the hit layers load with the game (`preload`).
- Already in the pack, kept as is: heavy hit-stop (`HitStop`), screen shake on hits dealt and taken (`Impacts`, `ScreenShake`), crit flash and camera punch (`CritCue`), hit flinches (`HitReactions`), blood and bone chips, the heartbeat at low head/body (`PainHud`), blast debris budget (`BlastFx`), coyote time, Combo Clash's own swing buffer.
- Built; not played.
