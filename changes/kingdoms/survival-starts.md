# Starts: the escape at night, Sworn open to all, two rags, warnings on screen

- Escaped from barbarian captors now wakes you at night: when you press Begin Journey and nobody else is out in the world, the clock moves on to early night (by day only). At night the camp's sleepers don't join the hunt, and crouching in the dark hides you from the trackers. With other players out in the world the clock is left as it is.
- Sworn to a kingdom is open to everyone from the first day. Its deed still earns its advancement.
- Escaped from barbarian captors and Rock bottom wake with two dirty rags (androids still get none).
- A hard start's warning ("The camp has found your cut ropes...") still goes to chat, and now also shows on screen as you begin: a tip card in the top right (or over the hotbar with tips turned off).
- While a hunted escaped captive lies downed, the camp's raiders aren't set on them again; they're the camp's to bind and carry back. Getting up before that still lets you run.

Classes: StoryBegin (wakeAtNight, ensureNight, alone, WAKE_NIGHT), LifeStory (the CAPTIVE landing, the hard-start warning, hunt), StoryMeds (EMPTY_HANDED_RAGS), RoadLocks (OPEN). Powers' hint_keys.txt lists the hard-start warnings. docs/AI-HANDBOOK.md: Sworn moves to the open starts.

Not tested in game: only built by the PR checks.
