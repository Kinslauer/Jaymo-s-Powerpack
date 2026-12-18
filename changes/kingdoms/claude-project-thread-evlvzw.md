# road page figure shows in spectator
- **Life story road page**: if you were in spectator when the road page opened, the preview drew no body (only the faith sigil behind it), because the player renderer hides a spectator's body. While the story draws you, you now read as not spectating, so the figure is drawn whole. Nothing else is affected.
- `StoryFigure.unspectating` (set only around the figure's draw), new client mixin `SpectatorFigureMixin` on `Player.isSpectator`; `StoryFigure` made public for it.
- Compiled; not played. Check: `/gamemode spectator`, then reopen the life story road page.
