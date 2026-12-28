# The Far Shore: a new galaxy

Andy, 2026-12-27, on the Pangaea picks: "players can venture to a new galaxy for new incursions". Picks sent and saved
2026-12-27 20:55 ET on the New galaxy picks page (https://claude.ai/artifact/T2BUsZUWA4Zx6hnq8ieox3).

## Andy's picks

| Question | Pick |
|---|---|
| When can you go | As soon as someone flies out far enough |
| How | Through a tear in the dark |
| Who | Anything that can reach deep space |
| Coming home | Whenever you like, both ways |
| The sun | A huge old red sun |
| Your gear | Start over once, for the whole galaxy: the first metal made there works on all of its worlds |
| How hard | Harder than anything in our own space |
| Who lives there | People who got out of dead worlds |
| From home | The Farwatch, at a small station |
| Where worlds fall | In either place, on the one clock |
| Its incursions | Sometimes you're on the one that falls: theirs is struck by a third, and its people ask you to help them push |
| Losing one of its worlds | It comes down on Pangaea as a new piece |
| Losing all of them | The galaxy goes dark |
| Saving one | As today, and its people take you in |
| If Oskar winds the Overworld back | It closes behind him after a few days' warning. "all of this is explained through talked if asked." |
| Name | The Far Shore |
| Worlds | All six: Halfday, Fathom, Twain, Cullet, Longbone, the Works |

## Where picks met, and what was settled (Andy's to change)

- It's open from the start, so the joining can't be what tore it: the tear is old, and nobody knows what made it.
- A world lost there before the lands have ever joined is simply gone, but it counts as lost, so it's a piece of Pangaea if they join later.
- Only Oskar's winding closes the tear. An operator's `/pangaea undo` doesn't.

## How it's laid out

It lies 120,000 blocks out in the same deep space (`FarShore.SUN`), so every ship, pod and flyer works there. `FarShore.over` says which
side a place is on; `sun`, `toward` and `way` are what anything that asked about "the sun" or "the way to" goes through.

## The six worlds

| World | The ground | What it's for |
|---|---|---|
| Halfday | One side always noon and burning, the other always night and frozen, a strip of evening between | You walk to change the hour |
| Fathom | All sea, no floor in sight; mats of weed as big as islands; ore on drowned peaks | Boats, diving, very large things below |
| Twain | Two lands facing each other with sky between | Halfway across your weight turns over and you fall up onto the other |
| Cullet | A desert melted to glass by lightning; ringing dunes; storms raise new spires | Nothing can sneak up on you, or you on it |
| Longbone | The body of something with weather on it: hide plains, ribs for mountains, red caves | Caves that aren't quite dead |
| The Works | Halls, belts and furnaces to the horizon, their makers long gone | Machines still making something and guarding it |

Each has a metal and three beasts of its own, by the suggestions on the Far Shore worlds page (https://claude.ai/artifact/9ptZx7i7Up3fsTPot4uCNV):
Andy, 2026-12-27 21:29 ET, "build it all i'll merge when done".

| World | Metal | Beasts |
|---|---|---|
| Halfday | Duskiron | Duskstrider, Sunback, Palehound |
| Fathom | Tidesteel | Raftback, Lampjaw, Skimmer |
| Twain | Twinsilver | Twinhorn, Gapwing, Underling |
| Cullet | Stormglass | Shardback, Glasswing, Chimer |
| Longbone | Marrowsteel | Hidewalker, Gorgetick, Whitecell |
| The Works | Gearbrass | Porter, Lamplegs, Dropforge |

## Who got out: Lastlight

A town on Halfday, in the strip of evening ("one long camp that has slowly become a town"), 130 blocks along it from the middle (`ShoreTown`, drawn by
`tools/gen_shore_town.py`). Three peoples who don't quite trust each other, one for each way a falling world can end:

- **The Orrish**, of Orr, were struck. They never looked up. Round clay houses with turf on. They keep the well.
- **The Veth**, of Vethis, were astronomers, and theirs was the world that fell. They sent the people under them their figures, to be helpful, and were
  broken with them. Tall dark houses with good windows.
- **The Sarn** came of the people who broke Vethis. Sixty years on another came for them, and nobody would fire. Longhouses under their own hulls.

Everything's said by them if asked, the tear's closing included. Whoever saves a world out there is taken in: a house, half prices, mending.
With Halfday lost, three of them turn up at the Farwatch's post.

## The camps, and three tongues

Andy saved the Far Shore worlds page on 2026-12-27 after the rest was merged. All the metals and beasts were as built; what differed:

- "A small camp on every world", with "the halfday camp is the furthest along": `ShoreCamp`, drawn by `tools/gen_shore_camps.py`, three people in each.
  Slackwater (Fathom), Overway (Twain), Rodfield (Cullet, inside its lightning rods), Ribstead (Longbone), the Lamp Room (the Works). When one's world is
  lost its people come in to Lastlight.
- Halfday "about 600 blocks" from noon to midnight: "I want the towns and visibility of the day night effect" (`ShoreWorld.STRIP`, `FarShoreSky.sides`).
- On Fathom "bladders of it hold air, and you can chew one for half a minute" (`ShoreBladder`).
- "how can you handle npcs that speak differing languages from one another?", then "Yes, build it that way", "the npcs should be unable to understand
  each other either", "and they can learn like you would too": `ShoreTongue`. Orrish, Vethi and Sarnish. What's said to you is in the speaker's tongue but
  for the words you know; `FULL` words heard is all of one. They learn yours from you, and each other's from each other (`ShoreChatter`: they try, get it
  wrong, and one day don't). One person in Lastlight, Merrin, has all three and will come round with you. Once you can follow two, people give you words to
  carry between them, which is the fastest way for them to learn. Names, prices and the options you pick from are always plain.

## What lets the worlds go

The Cradle, in the Works (`ShoreCradle`): built to carry worlds away from dying suns, with another at the far end to catch them. The makers died, and
it still lifts and lets go. Nobody meant it. Its brake takes a World Stay (all six metals round star metal), and while that's in no more worlds fall
anywhere. It's never itself under a falling world till it's the last one left; if it's lost they still fall at home, so there was more than one.

## Worlds falling there

`Comings.shore`: one clock, half of them out there once somebody online has been, Halfday three times as likely as the rest. On Halfday its people
throw three lights at it (`ShoreThrowers`), and you can lend your weight. A lost one, if the lands have joined, takes a piece of Pangaea no part of
which has ever been made (`PangaeaLanding`), or makes land in the sea when there's none. Its beasts live there; nobody else does, so it has no lord.

## In parts

1. **The way there**: the tear, the red sun, the post, the talk, its closing. *Merged 2026-12-27, not played.*
2. **All the rest**, in one: the six worlds, their metals and beasts, Lastlight, the Cradle and the falling. *Merged 2026-12-27, not played.*
3. **His saved picks**: Halfday drawn in, the weed's air, the camps, the three tongues. *Built, not played.*
