---
type: picklist
source: Andy's video transcript on Marvel's incursions (New Avengers, Time Runs Out, Secret Wars), against our own incursions
url: none given (transcript pasted in chat)
licence: Marvel, all rights reserved · verdict: ideas only, our own words, names and looks
status: picked
created: 2026-12-28
tags: [inbox, picklist, incursions]
picked: 2026-12-28
---

# Incursions, closer to the comics: pick-list

Our incursions already have most of what the video describes, so this lists only what we don't have. Checked against the released code at Kingdoms 0.26.93. Nothing here is built, and none of it has been tried in the game. No Marvel names or looks would go in.

Tick what you want and add a note under anything. Sizes: S is small, M is a normal pull request, L is several.

## Questions

### If incursions speed up, how far should it go? ^howfar
**Andy's answer:** Faster, but winning slows it again ^winback
Today one comes about every 40 days of play, for good. This only matters if you tick "Each collision brings the next one sooner".
- (*) **Faster, but with a floor** ^floor
  Each one that lands shortens the wait, never below about 10 days. Your world stays playable however badly it goes.
- ( ) **All the way to a last one** ^tothelast
  It keeps shortening until one final incursion decides everything. This needs the row "The last incursion".
- ( ) **Faster, but winning slows it again** ^winback
  Landings speed it up and saves slow it down, so a good run gets you back to 40 days.

### What should killing the Gatekeeper do to incursions? ^afterhim
**Andy's answer:** They come half as often, and people say why ^half
Right now they keep coming at the same pace after he's dead. The lore covers it (the Cradle on the Works lets worlds go, he only chooses what's underneath), but nobody in the game says so.
- (*) **They come half as often, and people say why** ^half
  Killing him matters, and the Cradle's brake is still what ends it for good.
- ( ) **Nothing changes, but somebody explains it** ^explain
  Only talk is added, pointing you to the Cradle.
- ( ) **They stop for good** ^stop
  The cleanest ending, but then the Cradle's brake has little left to do.

### How long should you have? ^clock
**Andy's answer:** A rare sudden one ^sudden
The comics give 8 hours. Ours gives four game days, 80 minutes of play: two of warning, two of closing in. Eight game hours would be under 7 minutes.
- (*) **Keep the 80 minutes** ^keep
  Room to fly up, fight through the city, and lift people off.
- ( ) **80 for the first, shorter each time** ^shrink
  Down to about 40 minutes, so later ones feel desperate.
- ( ) **A rare sudden one** ^sudden
  Most stay at 80. Now and then one appears already closing in, with 40 minutes left.

## The multiverse is running out

- [x] **Each collision brings the next one sooner** `S` ^iw-sooner
  In the video: every collision makes the next happen faster. With ours, a world landing shortens the wait before the next.
  For us: one count kept with the world, read by the clock that already picks when one comes (`Comings`).
  Notes:

- [x] **Big powers leave a footprint** `M` ^iw-footprint
  In the video: the bigger the footprint you leave, the greater the risk. Chrono wormholes, World Breaking and World Making would each bring the next incursion a little nearer, and somebody from the Farwatch tells you so.
  For us: a small nudge to the same clock, with a cap so one player can't bring one down on everybody.
  Notes:

- [x] **Stars go out** `S` ^iw-stars
  Each world lost, or broken with people on it, puts out some of the stars in your night sky for good. By the end the sky is nearly bare.
  For us: the client is already told which worlds are lost. Worlds you broke would need counting too.
  Notes:

- [x] **Two at once** `L` ^iw-two
  In the video: a second incursion opens during the first, and is somebody's way out. Two worlds fall together, and you can't be at both.
  For us: this goes against your earlier pick of one at a time. The code holds only one, so nearly every incursion class changes.
  Notes:

- [x] **The last incursion** `L` ^iw-last
  One final world, once enough have been lost. Its people know it's the last too, and they throw everything at you. Win and no more ever come. Lose and the lands join for good.
  For us: a fourth kind of falling world. "For good" would close both ways back, Oskar's and the Gatekeeper's, for that ending only.
  Notes:

## The people on the other world

- [x] **Talk to their champions before you fight them** `M` ^iw-parley
  In the video: heroes from two worlds meet, and both only want to save their own. Today their three champions just attack. This lets you come down without a weapon drawn and talk: push together, buy time for people to leave, or fight.
  For us: talk for the living world's champions at the landing. A deal makes pushing faster while they help.
  Notes:

- [x] **Their heroes come down to break your world first** `M` ^iw-theirs
  In the video: the other side has the same plan as you. On the last day a champion lands by the star gun with a charge of their own, and you have a few minutes to stop or talk down somebody who isn't evil.
  For us: joins the raids. If they win, your world loses the star gun and the time it bought, not the world itself.
  Notes:

- [x] **Their champions are people you know** `M` ^iw-doubles
  On a living world, the champions are other versions of townsfolk from your side: same name and face, a different life. Tell the one at home about it afterwards.
  For us: the Wroth already does this for evil doubles. These would be good people.
  Notes:

- [x] **A survivor who won't forgive you** `M` ^iw-survivor
  Break a living world and one champion may get out. They turn up weeks later, by name, to settle it. Karma, or people you lifted off that world, can talk them down.
  For us: a named foe who remembers how that incursion ended.
  Notes:

- [x] **A world already stripped bare** `L` ^iw-stripped
  In the video: raiders who ride incursions from world to world and strip each one. You land on a silent world with nobody in it, then find their camp, and they're already looking down at yours.
  For us: a new kind of falling world with its own crew, beside living, dead and Wroth.
  Notes:

## Your own side disagrees

- [x] **The rulers vote on it** `M` ^iw-vote
  In the video: a small group of leaders decides in secret, and splits over it. Rulers meet in an emergency sitting and vote to push it or break it. You speak, and you can lose the vote.
  For us: they already meet every 30 days at the island cathedral (`Council`). This calls them early. The vote decides what their people help with, never what you're allowed to do.
  Notes:

- [x] **Somebody else pushes the button** `M` ^iw-button
  In the video: nobody can do it, until one of them does. If a living world is close and no player has acted, a hard ruler breaks it. Your world is saved, the karma is theirs, and other realms turn on them.
  For us: only near the very end, and always with a warning, so you can stop them.
  Notes:

- [x] **The one who said no is made to forget** `M` ^iw-forget
  In the video: the hero who objects has his memory wiped and is thrown out. After a vote, the adviser who argued for another way doesn't remember the meeting. You can find out who did it, and give it back.
  For us: a short quest from the ruler's court. Townsfolk only, never a player's memory.
  Notes:

- [x] **A bomb you can build** `M` ^iw-bomb
  In the video: they build a world-breaking bomb as a last resort. You build one from star metal, carry it down to the heart, and choose whether to set it off. It gives players without big attacks a way to break a world.
  For us: single use, only works on a falling world, slow to carry. On a living world it costs the same karma as breaking it any other way.
  Notes:

## The one behind it

- [x] **Women in black who break worlds in his name** `L` ^iw-order
  In the video: followers of a hidden master destroy worlds and call it mercy. In your first incursion or two, a stranger comes down and offers to break it for you. Take one prisoner and she gives you his other name.
  For us: a small order serving the Gatekeeper without knowing who he is. Our own name and look. New lore for you to approve.
  Notes:

- [x] **Follow a shard back to him** `M` ^iw-shard
  In the video: a piece of a dead world is used to trace who started it. A shard from a broken world's heart hums and pulls toward the gate he's sitting at.
  For us: today you find him by chance at ruined portals, or at his gate on the joined land. This gives you a trail.
  Notes:

- [x] **He says he did it to stop something worse** `M` ^iw-worse
  In the video: the villain broke worlds to stop beings who would have ended all of them at once. Accuse him and he claims the same. It's left open whether he's lying.
  For us: talk only. It has to sit beside your lore that he breaks worlds for the pieces, so he'd be giving a reason, not changing the truth.
  Notes:

## How it looks and feels

- [x] **Bells count down the last day** `S` ^iw-bells
  In the video: everyone knows the hour. On the last day, town bells ring each hour, one stroke fewer each time, down to one before it lands.
  For us: heard in the world with no timer on screen, which fits your pick that it's learned in the world, not from chat.
  Notes:

- [x] **A scene for your first one** `M` ^iw-first
  The first time a world shows in the sky, a short scene: people stop in the street, somebody points, and you look up.
  For us: best built on the cutscene engine (pull request 4358), which was still open when this was written.
  Notes:

## Already ours, so not listed

Another world in the sky that people live on. Pushing it away or breaking it, with karma for each. Landing on it, its three champions and its heart. Lifting people off in ships. Dead worlds with a tyrant's army. An evil double of our own world. Oskar winding time back once at the cost of his life. Rulers asking whether to tell their people. Townsfolk thanking or shunning you after. A mastermind who took his power, and winning it from him. The joined land with a lord on every piece. A way to stop the falling for good, at the Cradle.

Towns kneeling to the Gatekeeper and paying him tribute are in your Gatekeeper picks already.

## Left out of this list

Setting off every world's bomb at once, and the beings behind it: our Gatekeeper already fills that place. A life raft for the final collision: bases and towns already come through the joining whole.
