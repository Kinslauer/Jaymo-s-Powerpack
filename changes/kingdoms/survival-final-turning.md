# Turning takes three times as long, with no hints

- The Hollow's blight takes three Minecraft days to turn you, not one.
- A vampire's bite turns you at the third nightfall after it, not the next. A Nightborn's Old Blood fever runs 90 seconds, not 30.
- No word of the turning any more: the blight's "the wound feels cold" and its two stage lines are gone, zombies no longer speak to you while you carry it (they still stand down, stop and look at you), the Skeleton Lord's curse gives no line and its effect icon is hidden, and the Nightborn fever's line is gone. A Medicine perk no longer shows the blight's motes on your own body.
- What others see and hear stays: the grey skin, the cough, the flies, the motes on someone else, a healer saying so.

Classes: HollowBlight (TURN_TICKS, take, tick, standDownAndSpeak), BlightSigns (tell), SkeletonCurse (curse, icon), VampirePlayers (BITTEN_NIGHTS), NightbornBlood (OLD_BLOOD_TICKS, fever).

Not tested in game: only built by the PR checks. Vampire mobs bitten by vampires still turn at the next nightfall.
