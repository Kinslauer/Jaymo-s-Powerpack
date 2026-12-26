---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: 
pr: 4237
---

# cr-9: shields

**Order:** step 9 of the combat rebuild. ON HOLD till cr-8 merges.

Read `Picklists/CombatRebuild-Plan.md` first.

## Scope
- Pick h3: a shield stops a blow only where the blade meets it. A blow under or round it lands. So a shield gets a real
  face in space, posed by the body as the weapon's line is in `Guard.line()`.
- Bucklers, round shields and towers differ by how much they cover and how fast they come up.
- Parry and bash with a shield, each its own switch.
- The guard must not hide the view. Andy, 2026-12-23: "blocking with a vanilla shield also still obscures the view, please
  return it and other tower shields to vanilla function and visual". So vanilla and tower shields keep their vanilla look in
  first person. **Ask Andy** whether they also keep vanilla blocking or take h3's; the two answers pull against each other.
- Arrows stopped by where they strike.

## Notes
- Until this step an off-hand shield works as vanilla and right click leaves it alone.
- Still there: `gear/shield/NetheriteShield`, the bronze round shield and their renderers.
