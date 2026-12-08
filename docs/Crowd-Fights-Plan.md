# Fights with several attackers, and beside a spirit: the plan (2026-11-29)

A draft (the `draft-addition` skill). **Every step is built** (1, 6 and 6b first; 2 to 5 and 7 to 10 on branch
`ccr-c59ee1b1-1pk97r`, 2026-12-07), built and compiled but not yet played. Andy answered questions 3 to 5 as recommended (2026-12-07); see section 9.

## 1. The ask

Andy: the Mordor clips "show how I want fights with several attackers to play out: especially Chrono's Time Flow, with
button indicators (prompts) over attackers; every other power relies on cues (the red glint and the like) instead of button
prompts. They also show how fighting alongside a spirit should look."

- **Who it's for**: an ascended Chrono in Time Flow (prompts); everyone else in a crowd (cues); mana-attuned keepers (spirit).
- **Ideas only.** Our own marks, names, poses and code, as docs/Rivals-Plan.md already rules for these games.
- **The three rules for living things**: no animal, plant or people's way of life is added, so they don't apply.

## 2. What the clips show

Each is a 10 s, 15 fps GIF, read at 4 frames a second; times are good to about 0.25 s. There's no sound. Button presses
can't be seen, so "answered" below means the counter's motion started.

### Mordor 1 (`Mordor.gif`): the spirit is you
- **0.0-1.5** A glassy green figure leaps from a roof with a bow drawn and bursts in dark smoke; by 1.5 it's among three foes
  far below. The camera stays on the roof, then cuts down to it.
- **1.75-3.5** One foe taken apart close in: the spirit passes round it, blade trails hang in the air, dust and a dark vignette
  close in (2.25). From 2.75 to 3.25 the poses barely change (slow motion). Two others stand and watch.
- **3.75-4.25** The head comes off and the spirit is already at the next foe: no walk between them.
- **4.5-7.25** The same again: a fan of spectral blades (4.5), then a held, slowed clinch (5.25-6.75).
- **7.5-8.5** The glass drains off from the body down and an ordinary cloaked fighter is left, finishing another foe.
- **9.75** Green glass on the fighter again as the next grab starts.
- **Telegraphs, prompts**: none seen. This is the player attacking; nobody swings at them.
- **Camera**: low, close (about two body lengths), orbiting to keep the pair in frame; one cut, no HUD.

### Mordor 2 (`Mordor 2.gif`): the spirit fights in your place, and a red warning
- **0.0-1.0** A white-blue blast; foes are dark shapes against it; colour comes back over about half a second.
- **1.25-3.5** The player's body *is* the white spirit while it strikes: four or so foes brought to their knees round it
  (1.75-2.25), one sweep (2.5) kills several; the counter at the top left goes 169 to 170.
- **3.75-4.0** It fades to the ordinary fighter, who steps over the nearest foe's shoulder (4.0-4.75).
- **5.5-6.25** A **red crown of spikes** stands over a big foe for about three quarters of a second, its button in it only
  part of the time (5.5 and 6.25). A heavy: the player is off its line by 6.5.
- **7.0-7.75** A blue, half-clear copy is stuck on a *foe* the player has hold of (the foe is wrapped in spirit light).
- **8.0-8.75** White spirit again, its glowing sword swung from the player's own spot; a second red crown at 8.0 and 8.75.
- **9.0-9.75** Back to the fighter, with a white ring on the ground under the captain.
- **Camera**: behind and above, swinging round fast (blur at 4.75-5.0 and 7.0) to put the next threat in view. Small red
  arrowheads mark foes off to the sides.

### Mordor 3 (`Mordor 3.gif`): counters in a crowd
- **Telegraph**: a white four-pointed star with the button in it, **over the attacker's head**, sized by depth. Two at once at
  0.5, 3.25 and 9.75; one at 3.5 and 6.25. Nobody else is marked, though ten or more stand round.
- **Timing**: each star is up about 0.25-0.5 s. At 0.5 two are up; by 0.75 the counter is under way and both are gone, so
  **one answer takes both**. At 3.25 two again; at 3.5 one is left; at 3.75 the player is between the two.
- **Counters**: 1.0-1.75 a throw straight into the next foe; 3.75-4.75 a pale copy of the player stays on the first foe while
  the player is already at the second; at 5.0-6.25 the sword glows gold.
- **Moving between foes**: the player turns and slides the last metre or two into each; about one foe every 1-1.5 s. The rest
  circle at 3-5 m, two or three stepping in at a time.
- **Finisher**: 6.5-9.0 the camera drops and closes in (a third of the frame is the pair), the world slows, the rest hang back.
  At 9.5 it pulls out, and at 9.75 two stars are up at once: the fight starts again the moment the finisher ends.
- **Camera**: otherwise wide and high, hardly turning, so the whole ring is in view.

## 3. What exists already (keep)

| Seen in the clips | Ours | Where |
|---|---|---|
| Two or three come in, the rest circle | `Crowds`: 3 active, a ring at 6, 100-tick turns | `combat/Crowds.java` |
| The same among people | `Turns` | `kingdoms/.../Turns.java` |
| A mark as a blow winds up | white, yellow and red stars, 10 or 20 ticks | `combat/AttackTells.java`; Kingdoms' `MobCombat.tell` uses it |
| Blows from out of view | arcs round the crosshair, gold when a parry is perfect | `combat/IncomingBlows`, `client/combat/IncomingBlowsClient` |
| Slide into the next foe | Time Flow's `LUNGE`, `KICK` (9 blocks) | `power/chrono/ChronoFlow`, `ChronoFlowClient` |
| Counter variants; one answer, all held blows | six variants and the crowd counter; every blow held is countered together | `ChronoFlow.parry`, `counterOne` |
| A held blow waiting for its answer | 14 ticks, a white flash over the attacker and a bell | `ChronoFlow.allowDamage`, `flash` |
| A button over a head | the red space bar over *your* head after a blow passes through you | `client/power/chrono/ChronoSpaceCue` |
| A timed key with a bar | prompted finishers, under the crosshair | `core/finisher/Prompts`, `client/finisher/PromptClient` |
| A parry turns you to the next blow | `Crowds.counter`: sets your view at once | `combat/Crowds.java` |
| Brutal kills make the rest hang back | `Dread` | `kingdoms/.../Dread.java` |
| You fight as the spirit, kill to kill | `AsOne`: blows echo, blows at you are answered, a kill leads to the next | `kingdoms/.../spirits/AsOne.java` |
| Over the shoulder, short step, blade all round | Grimsby's later arts | `spirits/GrimsbyArts.java` |
| The spirit as a faint figure | behind its keeper, flaring as it strikes | `client/spirits/SpiritManifest`, `SpiritFigure` |
| Lock-on | one target, middle mouse | `core/LockOn`, `client/LockOnClient` |

`docs/Rivals-Plan.md` row R12 and patches 7 and 9 already took a lot of this from the same games. This plan is what's left.

## 4. What's missing

1. **Time Flow warns late, and twice.** A mob's star shows for its wind-up (10 ticks), it swings, and only *then*
   does `allowDamage` hold the blow and flash. The clip's mark is up *during* the swing, and the answer meets it.
2. **No button over an attacker.** Time Flow's flash is a particle: it doesn't say F, and doesn't show time running out.
3. **Red means nothing in Time Flow.** `allowDamage` never looks at the heavy mark, so F answers a red blow like any other. The
   clip's red crown asks for a different button from the white star.
4. **The counter doesn't carry on.** A countered crowd is answered on the spot; nothing takes you to the next attacker.
5. **No finisher camera or slowed moment** at the end of a Time Flow set.
6. **The star stays where it was made.** It's a particle fixed in the world, so a foe (or you) moving leaves it behind: in our own clip
   (10-10-51 at 24.47-24.70) your red star is left on the ground after the dash that cancelled the blow. Everyone's cue.
7. **The spirit stands behind you; it never takes the body.** In Mordor 1 and 2 the fighter *turns into* it for a strike and
   back. `AsOne` keeps the figure over you the whole time.
8. **Spirit strikes leave nothing behind**: no copy staying on the foe while you move on (Mordor 3, 3.75-4.75).

## 5. The steps, by what players notice most

Every step stands alone. Sizes: S under a day's patch, M one PR, L more than one.

| # | Step | Where | Proof |
|---|---|---|---|
| **1 (built)** | **The F mark over attackers in Time Flow.** A bright diamond over the head of each foe whose blow is held on you, with your bound guard key's name in it and its edge running out over the 14 ticks. Only you see it. Replaces the white flash for you. (M) | a new synced list of held blows (attacker, lands at) from `ChronoFlow.HELD`; `client/power/chrono/ChronoPromptMarks`, drawn as `ChronoSpaceCue` is | build; two zombies: two marks, one F clears both |
| **2 (built)** | **The mark comes with the wind-up.** `IncomingBlows.aimed` already tells your client of a mob's blow: in Time Flow draw the mark from then, and let F answer inside its last ticks (the early window grows from 5 to about the wind-up's last 8). The blow is held only if you haven't answered. (M) | `ChronoPromptMarks`, `ChronoFlow.parry`, `Crowds.INCOMING` | a zombie: mark at the glint, F before contact counters |
| **3 (built)** | **Red asks for something else.** A red blow's mark is a red crown with your Dodge key in it. F doesn't answer it; Alt does, and slips you round to its back. (M) | `AttackTells` tag read in `ChronoFlow.allowDamage`, `DodgeClient` | a ravager: F fails, Alt works |
| **4 (built)** | **Cues follow the body and stop when the blow does.** The star rides its owner's hand or head, and goes when the blow is cancelled. Every power. (M) | `AttackTells.Glint` gets the entity's id; `TellGlintParticle` | dash out of a held blow: no star left |
| **5 (built)** | **Counter to counter.** After a Time Flow counter, with another blow coming, the next F slides you to *that* attacker, up to 5 blocks. (M) | `ChronoFlow.counter`, `Crowds.INCOMING`, `ChronoFlowClient.dash` | three zombies: three F presses, three foes |
| 6, 6b (built) | **Time Flow loops too.** No fourth-blow finisher: every blow stuns and holds its foe, and only counters and the barrage's last punch throw; in the same PR, a full evasive meter breaks a Time Flow stun (Andy, 2026-11-30: "no, time flow should infinite loop as well"). Step 6b, after it: the close camera (third person, 12 ticks, no FOV change; the crowd holds its wind-ups) on the last killing blow: one that kills while no other blow is held on you (Andy, 2026-11-30). (S, then M) | `ChronoFlow.land` (`SET_SIZE`, `FINISHER_PUSH`), then `ChronoFlowClient` and `Crowds` | ten blows on one zombie: none throws it; kill one of two mid-swing: no camera; kill the last: camera |
| **7 (built)** | **Other powers: cues, sharper.** A second star's ring pulses when two blows land within 6 ticks of each other; the parry's turn eases over 4 ticks instead of snapping. No letters. (S) | `IncomingBlowsClient`, `Crowds.counter` | parry one of two |
| **8 (built)** | **The spirit strikes in your place.** In `AsOne`, each blow of yours draws **your mana spirit itself** striking, for about 8 ticks, its weapon long and bright; then it drains away (Andy, 2026-11-30: "it draws your mana spirit, and the non attuned just see the enemy reaction to the hit"). The unattuned get no spirit and no light, only the foe reacting. **The Quiet One** is the white-hooded figure of the Long Defence film (Andy, same day). (L) | `SpiritManifest`, `SpiritFigure`; for the Quiet One the film's look (`LoreFilmClient.QUIET_RAGS`, its white hooded cloak) | watch it as the keeper, as another attuned player, as one who isn't, and with the Quiet One |
| **9 (built)** | **It stays on the last one.** When `AsOne` takes you to the next foe, the spirit's figure (the hooded figure for the Quiet One) stays 20 ticks on the one you left, finishing its swing. Looks only, for the attuned only. (M) | `SpiritManifest` (a second, placed figure) | kill one, watch behind |
| **10 (built)** | **Knees before the sweep.** Grimsby's Pale Glaive: foes hit sink to a knee for 15 ticks, so a second sweep takes them together. (S) | `GrimsbyArts.glaiveNow`, `Staggered` | four zombies |

**Simplest first step: 1.** It's playable by itself and shows whether letters over heads feel right before more hangs on them.

## 6. The sceptic

- **Letters over heads may be too much in first person.** The clips are wide and high; first person sees maybe two foes. The
  arcs round the crosshair have to stay for those behind you. Time Flow takes the view over the shoulder, which helps.
- **"Mordor 1" isn't about crowds at all.** Nobody attacks. It's only evidence for the spirit's look (steps 8, 9).
- **Step 2 makes Time Flow easier**: today you get wind-up plus 14 ticks; with the mark, you'll use all of it. Expect to
  shorten the 14 after playing.
- **Step 3 takes something away**: red blows are answered by F today. That's a nerf to Chrono. Andy said yes to it (question 1).
- **Crowds skips creative players** (`Crowds.step`), so testing in creative shows every foe coming at once. Test in survival.
- **Lag**: steps 1 and 5 are tight windows on a server. `IncomingBlowsClient` already allows for ping (4 ticks at most); the marks
  must use the same.
- **Step 5 could drag you into lava or off a ledge.** It must use Time Flow's own footing check, or refuse.
- **PvP**: step 1 shows a Chrono a player's blow as it's held. They're shown one already (the flash), so no new knowledge.
- **The look**: our own diamond and crown, drawn, not traced; never that game's four-pointed star with a face button in it. Note ours:
  `TellGlintParticle`'s star is four-pointed too, and white. It's been ours since 0.20.4 and has no letter, so leave it.
- **Looping Time Flow can lock a foe for good.** Every blow would stun for 15 ticks, refreshed by the next, while the combo climbs to
  triple damage. Today's fourth blow is what lets a foe out. Others still come at you, but a lone foe, or a player, may never act.
  **Answered (Andy, 2026-11-30): let it lock** ("chrono should feel extrememly strong"); a player breaks out with the evasive meter.
  **But the evasive can't do that today**: Combo Clash only lets it go while its own `stunUntil` runs, and Time Flow stuns by its own
  `ChronoFlow.STUN`. Step 6 must make it: Alt with a full meter in a Time Flow stun ends the stun and goes. Its meter fills by itself
  (0.25 a tick, 20 s from empty) and by Combo Clash's hits; Time Flow's blows aren't those, so they must be made to fill it too
  (Andy, 2026-11-30: "Yes, fill it").
- **The Quiet One's body overrules 2026-11-08** ("never manifests a body, only its large arms"). Read here as: in Two as One only.
  `SpiritManifest` still says "no body, ever" and stays so everywhere else unless Andy says otherwise.
- **The film has two looks for him**: the white hooded cloak, and Fantasy Armor's Redeemer plate woven over it when that mod is in.
  Read here as the hood, which is what Andy named.
- **Missed chance**: `PromptClient` draws a key and a timer bar already. Steps 1 and 3 should share its art.

## 7. Choices

**Where the mark goes.** Over the head in the world (the clip; scales with depth, hidden behind walls) or on the HUD at the
edge of the screen (never hidden). *Recommended: over the head, plus the existing arcs for those behind.* Playing mostly in
first person would change this.

**What a mark means in Time Flow.** (a) "a blow is held, press now" (today's rule, step 1) or (b) "a blow is coming, meet it"
(the clip, step 2). *Recommended: 1 first, then 2; they share the art.* (b) alone means touching Time Flow's core twice.

**The spirit's body.** Decided (Andy, 2026-11-30): the spirit's own figure, not you redrawn in its light. For the attuned it stands
where you stand, in the pose of your blow, and you aren't drawn under it for those ticks; the unattuned see you as ever (my reading).

## 8. Lore placement

The spirit half (steps 8 to 10) needs none: **Two as One** is approved in `Lore.md` ("for a short while the spirit can step into
the keeper and work with the keeper's own hands"), and step 8 only draws it. For Time Flow:

(new) *In the Flow, each blow aimed at a time-bender hangs a moment in the air, marked, waiting to be answered.*

## 9. Questions for Andy

1. Red blows in Time Flow: should F stop answering them, so they're dodged (step 3)? **Answered (Andy): yes.**
2. Letters (your bound key) or a picture of the key? *Recommended: the bound key's name, as the finisher prompts.*
   **Answered (Andy, 2026-12-07): the bound key's name**, as built.
3. Does the spirit take the body only in Two as One, or for every spirit move? *Recommended: Two as One only, at first.*
   **Answered (Andy, 2026-12-07): Two as One only.**
4. Should prompts also show for Web's counters? You said every other power relies on cues. *Recommended: no, cues only.*
   **Answered (Andy, 2026-12-07): no, cues only.**
5. The finisher camera (step 6): third person only? *Recommended: yes.* **Answered (Andy, 2026-12-07): third person only**, as step 6b was built.
6. Does Time Flow keep its fourth-blow finisher? **Answered (Andy, 2026-11-30): no, it loops too**, and the close
   camera goes on the last killing blow (a kill while no other blow is held on you).

## 10. Checked

- **Confirmed**: the clips, frame by frame at 4 a second. Read in full or in the part named: `Crowds`, `AttackTells`, `IncomingBlows`,
  `ChronoFlow.allowDamage` and `flash`, `AsOne`; the head of `ChronoSpaceCue`, `PromptClient`, `Prompts`, `Turns`, `SpiritManifest`,
  `GrimsbyArts`. Gaps 1 to 3 and 6 are read from that code.
- **Assumed or inferred**: that the spirit's figure can take your blow's pose, and that the film's hooded look can be drawn outside the film; that `ChronoFlowClient.dash` can be aimed at any
  foe; what each button press was; the sizes. From the codemap only: `Dread`, `LockOn`, `TellGlintParticle`, `SpiritFigure`, `Staggered`.
- **Decisions and Lore**: searched by keyword on the `vault-live` branch on 2026-11-30 (Time Flow, prompts, spirits, Two as One,
  crowds, dodges, Combo Clash); not read line by line. An earlier version of this doc said they weren't on this PC: they were.
- **Not checked**: nothing was run. The lore line above isn't in `Lore.md` yet, and there is no agent note. Sound in the clips: none.

## 11. As built (2026-12-07)

- **2**: `IncomingBlows.send` tells `ChronoFlow.coming` of each blow on its way to a Chrono in Time Flow (within 6 blocks; gunners aim from
  further and keep the old rule). Its mark shows from then; F answers it within its last 8 ticks (`PARRY_AHEAD`), and an answered blow is
  dropped when it lands.
- **3**: a blow is red if its attacker has `Guard.UNPARRYABLE_TAG` or its warning was red. Its mark is a red crown with the Dodge key's name;
  F only clicks on it; Dodge (`DodgeClient` -> `ChronoFlowClient.slip` -> `ChronoFlow.Slip`) answers it with the counter that circles to the
  back.
- **4**: `AttackTells.Glint` carries its owner's id; `TellGlintParticle` rides the owner (turning with its body) and goes with it. A blow
  called off (`AttackTells.cancel`: spoiled, answered, a player's swing cut short in Combo Clash, a Kingdoms swing spoiled through `Tempo`)
  takes its stars and the cue round the crosshair with it. Kingdoms' fighters, the troll, grave hag, frost giant, grave brute and bloated
  dead pass themselves through `PowersCompat.tellGlint(..., owner)`; the Wither's head glints stay fixed.
- **5**: within 40 ticks of a counter, F with no blow held or near answers the soonest blow still coming from up to 5 blocks, and slides you
  to its thrower with one of the circling, vaulting or throwing counters. Refused (the guard goes up as before) unless `ChronoFlow.safeWay`
  finds ground under every half block of the way and no lava or fire.
- **7**: `IncomingBlowsClient`: a cue landing within 6 ticks after another attacker's pulses and wears a ring. `Crowds.counter` sends
  `Crowds.Turn`, and `CrowdTurnClient` eases the view over 4 ticks (an older client still snaps).
- **8**: `AsOne.TAKE` (stamped at each of the keeper's own blows) -> `AsOneFigure`: the spirit's staged figure at the keeper's spot,
  facing the one struck, swinging over 8 ticks and draining over 6, with an arc of sparks for its blade; `AsOneHidesKeeperMixin` hides the
  keeper meanwhile. Between blows, the faint figure as any spirit's (no longer full the whole time). The Quiet One is drawn whole here only,
  in the film's white suit (`stranger.png`, whose hat layer is the hood; `stranger_rags` is the brown rags he wears before the white
  comes). Attuned viewers only.
- **9**: `AsOne.LEFT`, set when a kill's carry-on moves the keeper more than 2 blocks (Grimsby's step, the Quiet One's thread; Varro hauls
  the foe and Thessaly binds it, so neither leaves one): the figure stays 20 ticks where they were, facing the one that fell.
- **10**: `GrimsbyArts.sweep`: a foe the glaive hits sinks to a knee for 15 ticks (`Staggered.kneel`, `KNEE`, drawn by `KneePose`); a
  kneeling foe hit again is thrown and staggered.
- **Not done**: the clip's glass draining "from the body down" (ours fades whole); no slowed moment.
