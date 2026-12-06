---
status: running
task: look-inventory-style
branch: claude/look-inventory-style
with: 
pr: 
mods: powers
versions: 
started: 2026-12-06
owns:
  - src/client/java/com/jaymospowers/client/packlook/DarkPanels.java
  - src/client/java/com/jaymospowers/client/mixin/ContainerScreenAccessor.java
  - src/client/java/com/jaymospowers/client/menu/MenuBar.java
  - src/client/java/com/jaymospowers/client/menu/MenuTabs.java
  - src/client/java/com/jaymospowers/client/jei/TinkeringJei.java
  - src/client/java/com/jaymospowers/client/baubles/BaublesScreen.java
  - src/client/java/com/jaymospowers/client/baubles/BaublesTab.java
  - src/client/java/com/jaymospowers/client/PowerInventoryTab.java
  - src/client/java/com/jaymospowers/client/HiddenArmorClient.java
  - src/client/java/com/jaymospowers/client/wounds/BodyButton.java
  - src/client/java/com/jaymospowers/client/bits/PullApartClient.java
  - changes/powers/claude-look-inventory-style.md
---
# Inventory in the Reason look

**Task:** Style the survival inventory (and worn/baubles panel and inventory buttons) to match the dark Reason look and gold frame under the gold top bar, and keep JEI's item list from covering the menu bar or active hints.

## Plan
- Repaint vanilla `minecraft:textures/gui/container/inventory.png` dark in `DarkPanels` when `/screenlook dark` is active (leaving `/screenlook grey` vanilla grey), and lighten vanilla's `0xFF404040` labels on `InventoryScreen` and `BaublesScreen`.
- Draw `UiStyle.frame(..., UiStyle.GOLD)` around `InventoryScreen` (before `MenuBar`'s `nextStratum()` so dropdowns stay on top) and around `BaublesScreen`'s inventory and worn panel.
- Update inventory-attached widgets (`BaublesScreen`, `BaublesTab`, `PowerInventoryTab`, `HiddenArmorClient`, `BodyButton`, `PullApartClient`) to match the dark/gold palette when `DarkPanels.dark()` is true.
- Report JEI exclusion areas in `TinkeringJei.registerGuiHandlers` for `MenuTabs`' top bar / side list, active top-right `TipCard` hints (`TipCard.busy()`), and `PowerInventoryTab` on `InventoryScreen`.

## Notes
- 2026-12-06: Claimed task and checked `Live/Agents/`; no file ownership conflicts (avoided touching `TipCard.java` and `jaymospowers.client.mixins.json` which are owned by open PR #2847 `look-switch-clutter`).

## Done
Pending implementation and build verification.
