# Two-headed zombies
- **Two-headed dead**: 1 in 50 grown zombies, husks and drowned that spawn naturally have a second head instead of a baby twin riding them (villagers keep their twins). It's the zombie's own head from its own texture, no new art: on the left or right shoulder on a short neck, or snug beside the main head; whole size, 80% or half; it either looks about on its own (at the nearest player, else the nearest mob, else drifting) or follows the main head a beat late. All rolled per zombie and saved (`mutation/TwoHeads`).
- They have 20% more health and notice you from 25% further off.
- Zombie twins already riding in older worlds go away when they load and their carrier grows the second head.
- Bodies keep the head: it rides on the trunk of its own small model (`client/mutation/TwoHeadLayer`), so ragdolls, carried and dragged bodies pose it; a dead body's head hangs out and down.
- Built; not played. Not checked: how it sits with Fresh Animations' zombie animations (EMF), and the ragdoll in game.
