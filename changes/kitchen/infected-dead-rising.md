# Only the infected dead get up; players' and infected bodies rot 3x slower
- Andy: "dead players and npcs should still reanimate after dying, but only if they were infected already. it is currently too difficult to get to the body before 5m and it turns. they should also rot at 3x slower rate than any other npcs." Answers on the question page: all suggestions.
- A player's body no longer gets up as a zombie by itself after 5 minutes (`CorpseEntity.rises()` is zombies and skeletons only). One that died infected is raised by Kingdoms the next night (`riseNow`); the Reaper still raises any player's body as before.
- Every player's body, and any body marked infected (`Corpses.INFECTED_TAG`, `jaymoskitchen.infected`, set by Kingdoms), rots 3x slower: 30 minutes instead of 10 (`CorpseEntity.SLOW_ROT`). A player's body that rots away leaves everything it carried lying where it lay for good, as when a body burns, with a few bones.
- A player's body in the Other World still fades instead of rotting.
- Built; not played.
