# Timed links: click as your blow lands
- (Andy, 2026-12-26: "like absolver, attacking as your attack lands within a sweetspot, increases the speed of the next attack, or decreases windup, however they handle it") Click just as your blade lands and the rest of the stroke is skipped: the string's next stroke winds up at once. A sword saves about 4 ticks of 14, a greatsword about 9 of 28.
- **The sweet spot** is from 2 ticks before the blow lands to 4 after. Only the first click of a stroke counts, so mashing gives the plain string. A miss, a full block or a glance off a wall never links, and the fourth stroke still ends the string.
- A linked stroke leaves a **gold trail** and a soft chime.
- Not for fists (their punches already follow at once) or mobs.
- A linked stroke always hurts, however soon after your last blow.
- Switch: `timed_links` in `config/jaymospowers/fight.properties` (needs `strings`). Classes: `fight/Swing#links`, `SwingTrails`; tests in `fight/LinkTests`.
- Built, all 324 game tests run; not played.
