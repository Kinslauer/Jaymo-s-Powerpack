# red glints show only as a charged blow comes out
- **Held heavies**: a charged (held) melee heavy no longer flashes its red star a moment into the charge. The red star, with its low bell and drum, now shows only as the blow is let go (key up, the 8 s charge running out, or a carried dash coming to its stop), about 3 ticks before it lands, so a foe can't read the timing from the start of the charge (`ComboClashCompat.release`).
- **Mobs' red blows**: charged the same way. A red blow winds up for 14 to 30 ticks (rolled each time) with the arms raised and no star; the red star, drum and crosshair cue come only 5 to 8 ticks before it lands (`AttackTells.windUp`, `redLead`). White and yellow blows are unchanged.
- Built; not played.
