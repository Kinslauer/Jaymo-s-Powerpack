# F + M1 grab: hold and let go, two-hand sweep, attach or clap on air; fewer bars
- Andy (2026-12-08): "it should also animate both hands sweeping forward, then attaching if the grab goes through. no more
  progress bars", with his answers on the "F+M1 grab sweep" question page and the card (sneak takes the charged bash).
- **Keys** (`client/combat/BashClient`, `combat/Bash`, `combat/Seize.Ready`): with F held, a tap of attack is the shove.
  Hold it past 0.5 s (`Seize.HOLD_TO_GRAB`) and the hands draw back out to the sides, for as long as you hold; let go and
  you grab. Sneak + F + attack held is the charged bash now (it was plain F + attack held).
- **The sweep** (`Seize`, `client/combat/GrapplePose`, `FirstPersonArms.grapple`): both arms swing out wide, then sweep
  forward and in together and close in front of the chest, over 0.6 s (was a 1.2 s slow reach). You're committed: the view
  turns onto the foe and you take a small step into it, with no slowdown. Something smaller than a person is taken one-handed,
  the other arm out for balance. First person shows the same: the hands come in from the edges of the view.
- **Attaching** (Kitchen `MobRagdolls.grip`): a person's size, a hand on each shoulder (as before); a beast, one hand on the
  scruff of its neck and one on its back, spaced as they are on its body; something small, one hand round its middle.
- **Missing**: nothing to grab, or the foe slipped out of reach, and the hands clap past each other on air with an empty clap,
  a 0.3 s stumble forward, and no grab again for 1 s.
- **Sounds**: a cloth rush and a soft swish on the sweep; a low thud and a grunt when it lands (`grapple.grunt`, a stand-in
  in sounds.json until a recording replaces it); the clap on a miss.
- **No more bars**: the execution lock's struggle bar, and the carry bars (lifting, taking hold to drag, setting down,
  heaving and winding up a throw) are gone.
- Not changed: spiders and other block-shaped bodies are still held by their corners when taken two-handed.
- Built; not played.
