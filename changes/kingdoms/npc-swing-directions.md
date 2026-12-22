# NPC blows come from their real swing
- **Swings picked by where they go**: a trained fighter picks a swing that goes at the gap in your guard; a skilled duellist one that starts on the side its weapon ended on (the old left-right flip, now a habit of duellists); anyone else throws the combo's next swing from wherever it starts (`MobCombat.aimed`). A heavy swing is only swapped for another heavy one.
- **Held wind-up**: a fighter draws its swing back to where it starts and holds it there until the blow, a heavy blow drawn further back (`PalMobAnimator`; `MobSwing` carries the wind-up and whether it's heavy).
- Monsters that know their weapon swing from all its angles (its offered swings too); green ones keep their basic two.
- Built; not played.
