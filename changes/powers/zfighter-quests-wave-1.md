# Z Fighter quests wave 1 - the shared scene tools
Andy's Z Fighter beat sheet (2026-12-02), rows Z2 to Z10 and S1: the tools every Z Fighter quest calls on, hooked into
the three sagas as they are now (they move to the tale engine in wave 2).
- **Sensing a power far off** (Z2, `ZFighterScenes.sense`, `ZFighterScenesClient`): the saga's "The place lies about
  300 blocks to the north-east" chat line is gone. Your view drifts toward the place for a moment (further for a bigger
  power, at most 40 degrees) and back, a faint roll of ki motes comes in from that side and a low thrum sounds. A held-down
  power is felt only with Ki Sense on or on a roll, and a miss has its own thin sound. A place step calls again every two
  minutes with Ki Sense on (a Giant always).
- **A foe lands** (Z3, `ZFighterScenes.arrive`): bars slide in, the view swings to him, his name comes up on the title
  card with his music. Movement is never locked: three fresh steps break out of it, the bars go, the name and music play
  on. The Ash Rival drops from 12 blocks up and the ground rings when he lands (dust ring, ki ring, a heavy thud); the
  Hollow King walks out of a heat haze 20 blocks off; others come down in (harmless) lightning. The "steps out of the
  dust" chat line is gone.
- **Words before the fight** (Z4, `ZFighterWords`): a saga boss stops 5 blocks off and says his piece in a bubble, and
  Kingdoms' hails wheel reaches him (the lock on him stays social while he talks: `LockOnClient.PARLEY`). Taunt him and he
  opens in a rage (Strength, Speed, 6 armour off); greet or compliment him and he tells a line of his story; defuse,
  apologise or stand down and he waits for your first move and is slow to answer it. Six seconds of silence, or a blow,
  starts it. A foe you've beaten before backs down once you're 1.6 times as trained as when you beat him, and one whose
  grievance you've answered (you spared his kin) walks away. Without Kingdoms the words go over the action bar and the
  wait runs out.
- **The beam struggle as a scene** (Z5, Andy's note): a clash starts by itself and holds through the 50-tick camera
  swing (no taps or shoves count meanwhile), and as the swing comes back the bars fade and you're straight into the
  struggle. A friend within 4.5 blocks who holds use feeds your side (a quarter of a base push each, at most three, and it
  tires them), seen as a stream of pale blue ki from their hands into yours.
- **Training shown, not counted** (Z6, `ZFighterTasks`): on a saga's "grow stronger" step a master you speak to sets a
  real task and says why the story needs it: the first saga, dodge ten river stones in a row then hold a crouched stance
  20 seconds while he shoves you; the third, carry a Training Boulder 10 blocks up (it slows you) then stand 30 seconds
  under falling water while it drains you. A short nod from him ends each. Catching a wild horse without ki is built for
  later quests. The stat count still ends the step too.
- **A bean at the last breath** (Z7, `ZFighterStoryFight`): once a saga, if you go down in a story fight with a master
  or a companion of yours within 32 blocks, they run in, your view glances to them, and they press a Hermit Bean into your
  hand: you're up and whole and the foe turns on them. No one near, nothing happens.
- **Word of what you did** (Z8): the server-wide "has told the saga" and "has earned a title" lines are gone. Townsfolk who
  saw a saga's end, a planet freed or a story foe's fate talk of it for days (Kingdoms' town talk); masters hear of it; a
  child near you plays at being you (your name, a pretend blast); folk near a master try the technique you last told a
  saga with.
- **The downed foe** (Z9): a saga boss going down is the win (he lies where he fell). Bring him round and he thanks you
  and leaves; finish him; or walk away (48 blocks or 3 minutes) and he gets up and limps off. Each is remembered.
- **The master remembers** (Z10, `ZFighterMemory`, kept through death): masters greet you by it (heard you spared him,
  heard how it ended, the whole town's telling your story, cold once you've taken a dark lesson: a good master's lessons
  are then worth half; a dark master warms to a killer). A master who has taught you three lessons watches your story
  fights from afar: as the foe falls you feel him, and he says so next time. (His visit to your door is left for wave 4's
  masters.)
- **The aura follows the form** (S1, Andy's note): the aura button is gone from the training screen; base and Supers 1 to
  3 (and the Legend line) burn Sparking, Super 4 and the divine forms Godly, Primal Super, God and the rubber forms Smooth.
  The saga button's removal comes with wave 2's in-world starts, so sagas are never left without a way to begin.
- Compiled; not played.
