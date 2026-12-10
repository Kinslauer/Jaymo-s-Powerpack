# Talks and bubbles agree, long speeches in paragraphs, hails while downed
Andy's hail and talk picks (2026-12-09), part 3 (b1-b5, l1-l3, f4):
- **Long speeches** (l1): a line of theirs over 140 letters comes in paragraphs of about 120, split at sentence ends, each a click (`DialogueCinematic.paragraphs`).
- **Cut in / Leave** (l2): while a speech has more to come, a small wheel right of the box offers Cut in (the rest is dropped and the answers come up now) and Leave (the talk ends at once); a click anywhere else goes on to the next paragraph. With no screen up, the dot where your look points picks on it.
- **Minding it** (l3): a proud or hotheaded one loses a heart with you (once a minute at most) and says so (`BubbleTalk.CutIn`); most don't mind. A story or quest offer cut short stays: leaving never declined it.
- **Reply to a bubble** (b1): anything said to you in a bubble, out of a talk, gets a Reply spoke on the hail wheel for 30 seconds, worded for what they said; you say a line of your own (never the spoke's words) and they answer as the talk's reply would (`BubbleTalk.ReplyLine`, `SpeechBubbles.toYou`, `LastWords.toYou`).
- **Talk opens on their line** (b3): opening a talk within 30 seconds of a line to you starts on that line, theirs in the box, no new greeting (`McaBridge.bubbleOpening`).
- **No weather remark over an open matter** (b4): with a favour not yet thanked for (a faint, a revive), an offer waiting on you, or a quest of theirs, the talk opens on a plain word instead of MCA's remark on the weather, the hour or the work (`McaBridge.matterOpening`).
- **Last words linger** (b5): when a talk ends, the last thing they said in it stays over their head 4 seconds (`SpeechBubbles.afterTalk`).
- **Downed hails** (b2, f4): downed and awake, the hail wheel works on anyone in earshot, with only Reply: Help me (a rescuer's offer taken, or someone called over: `Downed.summon`), I can manage (they leave you be for 2 minutes: `Downed.decline`), Watch out (with the foe you've seen: they fight it or run and shout for help) and Leave me (danger near: they run for help); answering their line ("Let's get you up") works too. Once up, Reply has Thank them for the help (`SharedHistory.thank`). No plain right-click talk from the ground.
- New lang part `bubble-talk.json`; new acts THANK_HELP, HELP_ME, MANAGE, WATCH_OUT, LEAVE_ME at the end of `Hails.Act`.
- Needs this Powers' `LockOnClient.downedHails` / `hailWheelUp` for the downed wheel; with an older Powers everything else works.
- Built; not played.
