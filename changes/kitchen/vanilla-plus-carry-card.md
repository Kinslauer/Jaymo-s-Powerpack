# Vanilla+ carry action card; sneak + tap right-click searches a body you hold
- Andy (Vanilla+, 2026-12-12): "when carrying anything, the possible actions should show like they do in reason, and a shift right click while dragging or lifting should open the inventory too"; his pick for the shared input: "Tap opens, hold places".
- Only without Jaymo's Powers' body menu (Vanilla+). The Powers pack keeps its own hint card and inputs.
- Dragging or carrying a body shows a card in the top right (client `corpse.CarryCard`, drawn like Powers' TipCard): a gold title, then the actions one to a line, wrapped. It comes up when you take hold (or switch from dragging to carrying), stays 9s and fades. The long "Dragging it..." action-bar line is no longer sent there.
- Sneak + right-click on a body you drag or carry is timed (client `corpse.SneakPressClient`): let go within 0.4s, it lets go of the body and opens its inventory (`TapBody` second tap, `CorpseEntity#doubleTapped`); held 0.4s, a dragged one is set down where you look (as before) and a carried one's throw winds up (as before, from 0.4s in). A hand-sized body held by the neck, or a carcass, isn't let go by the tap.
- `MinecraftUseMixin`, `CorpseEntity` (`drag`, `doubleTapped`), new lang part `carry_card.json`; `drag_tap.json` loses `dragging_tap`.
- Built in CI only (this machine can't reach Fabric's maven); not played.
