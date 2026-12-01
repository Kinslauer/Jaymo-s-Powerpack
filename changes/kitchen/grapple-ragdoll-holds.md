# grappled mobs hang limp from the holder's hands
- MobRagdolls.grip / letGo: Jaymo's Powers' grapple holds a mob limp by its two top torso corners (a person's shoulders) or one hand by the scruff; it doesn't get up while held, and drops and lies a while when let go. RagdollBody.gripOne.
- **A corpse in your arms throws like everything else in your hands**: sneak + hold right click, let go (it was a sneak click). A bar shows the wind-up; under 0.25 s nothing is thrown, then 45% of the old throw rising to all of it at 1 s. Payloads.TossHold, CorpseEntity.tossHold, client corpse.TossHoldClient.
- Built (compiles); not played.
