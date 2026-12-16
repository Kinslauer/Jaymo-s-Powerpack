# The Within's Shadowbox calls an opponent to fight you
Andy (2026-12-16): "within shadowboxing should spawn an opponent to fight instead of throwing your combo"; his picks the same day.
- **Shadowbox** in the Within's string editor (String and Footings pages) no longer plays your string at nothing: it
  calls an opponent up in the realm to fight you. From the Footings page, the Footings stance is turned on and you fight it in it.
- **Three pickers beside the button**, remembered for each string (left click the next, right click the one before):
  - **Who**: the **grey figure** (first and the default: a faceless grey person, our own skin), or one like any kind
    you've seen fight. A guard, monk or barbarian is the grey figure dressed and armed as that calling is; a creature
    stands up as itself (a spider fights as a spider). Every opponent is drawn grey.
  - **How it fights**: your string (your four blows in order, in the versions you set, with the weapon's real swings,
    lines, reds and feints; a boxing string's punches drawn as a boxer's), the weapon's default string, its own way, or
    only guarding. Your string and the default one are offered only for ones that hold weapons, and hold the weapon of
    the string you were setting (bare hands for a boxing string).
  - **How hard**: Light, Steady or Hard, as a training partner's spar (rest 50/25/0 ticks between blows, a quarter, half
    or all of each blow taken).
- Up to **three at once**, each press one more with its own picks, all fighting you together. **Anyone in the realm can
  join**: it turns on whoever struck it last, for a while.
- It **guards a line** (shown over it, changed after every exchange); a blow on that line meets a block, a parry, a dodge
  or your own stance ability. A creature that isn't a person dodges.
- **Read-outs** as the dummies': each blow's number, the bout, how your blows fell against its rhythm (first, in its
  opening, late) and how you met its blows. Combat mode is on through the bout, as with a training partner.
- **The bout ends** when you fall to a quarter of your health: nothing more is taken, its fighters fade, and your health
  comes back as it was. **Beaten**, a humanoid goes down like a person and you can try your executions on it for 20 s;
  then (or whatever would kill it) it breaks into smoke. Nothing dropped, no body. It fades too when you leave the Within,
  open the editor again, or sneak and use it.
- **Nothing bleeds anywhere in the Within** (you, friends, opponents, dummies).
- An opponent's blast (a creeper) hurts but breaks none of the realm's blocks. Opponents never add to the kinds you've
  seen fight, and Crowds doesn't make them take turns.
- Z Fighter and tail strings have no move a figure can throw: it fights those bare-handed, boxing. A tail move set in a
  weapon string is thrown as that place's default swing (a figure has no tail).
- Classes: `core/within/WithinFoes` (calling, picks, bouts, defence, read-outs), `WithinShadow` (the entity), `WithinEditor`
  (`FOE` edit, `Open` carries the list), client `WithinShadowRenderer`, `WithinFoeLook` + `mixin/WithinFoeTintMixin`,
  `mixin/WithinFoesHurtMixin`, `mixin/WithinFoeBlastMixin`; skin from `tools/gen_within_shadow_skin.py`. Old shadow
  playback removed; stale "Footings not connected yet" comments fixed.
- Built; not played.
