# combat mode blows land again
- **Combat mode hits land again**: with combat mode on, no blow of your string hurt anyone (Andy, 2026-12-15: "I CANT ATTACK ANYONE?"). On the tick a blow lands, Combo Clash puts its swing back to none; Reason's string engine (`combat.strings.StringEngine`) ticked after it, read every blow as cut short and landed none. The engine's tick now runs in its own phase (`jaymospowers:string_landing`), after `ComboClashCompat.EARLY` and before Combo Clash's end of tick.
- Built; not played.
