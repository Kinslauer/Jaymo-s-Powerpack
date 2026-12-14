# Guard: quicker, blocks everyone in front, shields stop piercing arrows, big shields held in front
- **Quicker guard**: F pressed just after a blow lands raises the guard at once as a plain block (no parry window) instead of the shaky block that held it down; F held through a swing or a flinch raises it the moment it's free, also with no parry window, instead of waiting for F to be pressed again (`Guard.rush`, `Tempo`, `GuardKey`, `GuardKeyClient`).
- **Off-line blows**: a weapon guard stops its own share of a blow off its stance's line (as from anyone in front) instead of a tenth; on its line it still stops all of it (`GuardStances.blocked`).
- **Shields and arrows**: a raised shield facing the shot now stops piercing arrows and bolts too (`GuardStanceBlockMixin`).
- **Big shields held in front**: the vanilla shield, the netherite and tall shields and other big shields stay held up in front in high and low guard instead of moving with the stance; round shields and bucklers still move (`FieryCombatClient.heldInFront`).
- Built by the PR checks; not played.
