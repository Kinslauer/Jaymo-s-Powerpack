# search downed foes with a tap, vows refuse a kill before the film
- **Search**: a Shift + right tap (let go before the spare's 0.3 s fill) on someone downed, tied or fainted, with an empty hand, searches them (`BodyMenu.Loot` from `TakedownsClient`). Holding still spares. The search hint line shows beside kill and spare (`ContextHints`).
- **Vows**: an execution, a standing finisher or a suit execution on someone your vows forbid you to kill (the Truth, an oath of Mercy, a pact) is refused on the press, before anything plays (`Finishers.vowsAllow` -> Kingdoms `Vows.mayFinish`). The same press again within 10 s breaks the vow, as before. Knockouts, questioning, drops and cleaves aren't asked.
- Built; not played.
