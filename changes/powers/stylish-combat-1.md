# stylish combat 1 - weapon swaps keep the string, jump cancel, enemy steps that show
- **Switch weapons mid-string** (`combat.SwapString`): a change of what's in the main hand (hotbar, weapon wheel, a
  power's own swap) while Combo Clash's string is going keeps its place, however long the swap took
  (`ComboClashCompat#keepString`), and the next blow within 20 ticks comes out like a riposte, quick and unspoilable (not
  more often than every 20 ticks). Darktide and Arsenal have it; anyone else learns it on the Thief's tree (Kingdoms'
  Sleight of Hand, `thief_switch`). A small ring flashes at the hand: pale for Darktide, the rift's violet for Arsenal.
- **Jump cancel** (Darktide and Arsenal): Jump in a blow's recovery clears the wait before the next blow, as a dash does
  (`ComboClashCompat#jumpCancel`); not after a whiff.
- **Enemy steps show** (`mortal.AirCombo`): a foe stepped off in the air flinches and reels (`combat.Stagger`); any body
  stepped on is drawn squeezed down a moment (`client.jump.StepSquash`, synced `AirCombo.STOMPED`).
- **Step off a head**: anyone in mid-air over a foe standing on the ground can press Jump to step off its head, no second
  jump needed. A heavy stepper (brawn 2+ or drawn 1.3x+) hurts it: 3, +1 a point of brawn, up to 8.
- **Heavy step in the air**: a heavy stepper with a second jump doesn't kick off a juggled mob; they ride it down pinned
  underfoot while Jump is held (up to 2 s). Let go, timed out or landed, the two are thrown apart, the stepper up and the
  foe down into a slam, harder the longer it was held.
- Plan: docs/StylishCombat-Plan.md (8 patches). Compiled; not played.
