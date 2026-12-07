# One hold and one camera kick per blow; five silent sounds fixed
- **One hold per blow**: in combat mode Combo Clash's hit-stop is the only one (our own heavy hit-stop no longer fires on top of it), and outside combat mode every melee blow you land holds for 1 tick (Andy said yes, docs/LookAndFeel-Plan.md question 5), heavies 2-4 as before.
- **One camera kick per blow**: in combat mode the hit shake no longer comes on top of Combo Clash's camera kick, for the one striking or the one struck. Outside combat mode it's as before. Explosions and powers keep their shakes.
- **The unheld fourth blow** now holds its target 2 ticks, which is what everyone sees, instead of 4.
- **Sounds that were silent**: Cube Animals' marmot, capuchin and elephant calls and Macaw's shoji and garage doors play now (each mod asked for a sound its own list didn't name).
- Classes: `HitStop`, `Impacts`, `ComboClashCompat.holdTicks`, `CombatManagerMixin`; `assets/cubeanimals/sounds.json`, `assets/mcwdoors/sounds.json`. docs/LookAndFeel-Plan.md f3 and missing-sounds.
- Built; not played. Left for later: one body response (flinch, Combo Clash's body shake and the stagger pose on one weight).
