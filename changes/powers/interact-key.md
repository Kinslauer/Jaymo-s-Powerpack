# interact key and the lift hold - body menu on the key, Shift + hold lifts everything
- **Interact key** (Kitchen's X): opens the body menu on someone downed, tied up or out cold, picks up a severed head or limb, and with sneak opens a Cooking for Blockheads oven's door. Its prompt is the first line of the list by the crosshair, now shown on blocks too.
- **Fire users** (Emberborn blood, a Pyre) light candles with the key with no flame on them.
- **Tap drags**: a tap of right-click on someone downed drags them; on a dead body Kitchen drags it, and a tap on one you're already dragging opens its menu. The body menu is no longer on a tap.
- **Lift**: Shift + hold right-click lifts anything liftable with a short gold bar: animals, severed parts and the tail grab now take the 12-tick hold instead of the instant scoop; people keep their longer hold. A plain right-click still takes a severed part at once.
- **Blocks**: the Use / Lift box is gone. Shift + hold right-click on a block Carry On can lift, or a lantern (whatever is in hand), fills the bar and lifts it; let go sooner and it's the sneak-click it was. `BlockChoiceScreen` replaced by `client/BlockLiftHold`; `LanternPickup` no longer takes on a sneak-click.
- The list by the crosshair: corpse "tap loot" and "pat out" and the body "more options" lines left out (the key's prompt covers them); "drag" is a tap.
- Classes: `core/InteractShare`, `BodyMenu.tapped/openMenu`, `Carry.onUseEntity/lifts/lift`, `BlockChoice`, `client/BlockLiftHold`, `ContextHints`.
- Built by CI only; not played.
