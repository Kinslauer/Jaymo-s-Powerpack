---
updated: 2026-12-30
---
# Bio-built redesigns

Two distinct Bio-built android redesigns (**Brassbound** and **Opaline**), keeping the current Cell-inspired look as the **Seamed** (`base`) variant.

## Upgraded skins

Front and back views rendered offline from the generated textures and model parts on `codex/biobuilt-vault-upgrade`. Seamed keeps its existing skin and model.

![[bio-built-upgrade.png]]

## Original reference

![[bio-built-redesigns-preview.png]]

## Variants

### 1. Seamed (Current — kept intact)
Green, amber, and black Cell-inspired bio-organic forms:
- **Form 0 (Imperfect)**: Hunched insectoid with V-horns, beak, beetle wings, claws, and segmented tail.
- **Form 1 (Semi-Perfect)**: Bulked silhouette with crown horns, pauldrons, steel gauntlets, and thick plated tail.
- **Form 2 (Perfect)**: Sleek armored warrior with crown horns, shoulder plates, dorsal blades, and folded stinger.

### 2. Brassbound (Industrial Clockwork & Steam-Furnace)
- **Form 0 (Scrap-Vat Automaton)**: Dark-iron furnace-cage helm with a single glowing amber cyclops-lens, tilted brass smokestack on the right temple, winding key on the left, asymmetric copper turbine backpack, heavier right pile-driver arm (`1.14x`) vs. leaner left skeletal claw (`0.90x`), and a low-dragging cable tail.
- **Form 1 (Furnace Siege-Juggernaut)**: Wide tank proportions (`1.20x` body, `1.18x` arms), sunken anvil-hooded helm with a glowing horizontal furnace-slit visor, twin shoulder-mounted exhaust cannons, riveted copper gauntlets and forearm gear-shields, twin-cylinder back steam engine, and an arched scorpion-cannon tail.
- **Form 2 (Grand Clockwork Seraph)**: Broad-shouldered automaton (`1.04x`), porcelain-bronze theater-mask face with verdigris cheek marks, copper sun-crown with an amber center jewel, four mechanical pinion wings fanning outward, forearm blades, and a folded pendulum stinger.

### 3. Opaline (Eldritch Crystalline & Prism-Chitin)
- **Form 0 (Prism-Mantis)**: Subtly slender proportions (`0.94x` body, `0.90x` arms), mint-pearl brow over a dark-indigo recessed eye-band with wide-set glowing cyan/lilac eyes, pale cheeks, dark recessed jaw framed by crystal mandibles, asymmetric crystal crown-fin and companion shard, four dorsal prism-spires fanning outward, forearm crystal blades, dark-indigo forearms/shins, and a high-arched scorpion crystal tail.
- **Form 1 (Living-Geode Colossus)**: Bulked silhouette (`1.16x` body, `1.14x` arms), faceted geode helm framing a recessed dark-indigo visor with four glowing eyes and a lilac jaw-guard, asymmetric crystal monolith crown, tiered geode left shoulder, fitted crystal right gauntlet, four diamond prism-wings fanning outward, and a heavy crystal-mace tail.
- **Form 2 (Ethereal Prism-Sovereign)**: Sleek full-width poise (`0.96x` arms), crystal brow with a glowing cyan forehead gem, dark masquerade eye-mask with bright cyan/lilac eyes, smooth pearl lower face with lilac cheek marks and mouth, cohesive diamond crystal halo behind the head, shoulder collars, wrist prism-fins, swept crystalline hip-wings, and a folded crystal-lancet stinger.

## Files
- `kingdoms/tools/gen_bio_forms.py`
- `kingdoms/src/client/java/com/jaymoskingdoms/client/BioForms.java`
- `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/heritage/bioform/`
