# T inspect works, and freezes the screen while the box is up
- **Inspect (T)**: pressing T over a hover box now pins it. It never did before: Minecraft 26.3 numbers its keys its own way (T is 23, not the old 84), so the T check never matched. The same fix makes Shift+T item sharing in inventories work again.
- **Freeze**: while a box is pinned, the screen behind goes dark and holds still. Hovers and highlights stay where they were when you pressed T, and clicks and scrolling don't reach the screen. T or Esc lets go.
- Classes: `ItemShareClient` (T comes from `InputConstants.KEY_T`), `TooltipInspect` (frozen mouse, dim backdrop), `InspectScreenMixin` (now one `@WrapMethod` that passes the frozen mouse to the screen).
- Not built locally or played: the PR checks build it. Unchecked in game: how dark the backdrop reads, and long boxes scrolling.
