# Downed: dress your own cuts, tear a rag, rise with a breath

- Awake and downed, use with a bandage, a rag, a clean rag, yarrow, a windlass or the healer's satchel in hand treats your own worst wound where you lie. It takes twice as long as standing, and a blow breaks it off.
- Struggling up with a bandage or rag now ties it on your worst wound as it's used up (it used to be spent without dressing anything).
- Getting up leaves you at least 3 health (1.5 hearts), and after a battered rise your cuts don't bleed for 8 seconds, long enough to tie a bandage.
- While you're downed and awake, the ] wheel shows only the Downed ring: Hold wound, Tear a rag and Pull out. Its picks act at once, and a tap of ] does the last one again.
- Tear a rag (Utility slice, and the Downed ring): with an open cut and nothing to dress it, tears a dirty rag from your clothes. Once every 5 minutes.
- Bleeding and not holding your wounds, the downed hint line adds that Hold wound on ] slows it, until you've held your wounds once.

Classes: core.wounds.TearRag (new), Treatment (canDressDowned, downedUse, struggleDress, DOWNED_SLOWER), Downed (RISE_FLOOR, BREATH_TICKS, breathing, riseHealth, holdTip), WoundHold (TOLD_TAG, share), HealStruggle, client ActionWheelScreen (DOWNED ring, TEAR_RAG), client mixin DownedKeysMixin (] and use stay live).

Not tested in game: only built by the PR checks. Kitchen's own ] wheel (Vanilla+) is left alone, since wounds are Powers only.
