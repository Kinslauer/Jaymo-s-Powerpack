# Immersive Armors fit the body they're worn on
- **MCA looks**: every Immersive Armors piece now takes its pose from MCA's armour model for the wearer, as MCA's own chestplates do, so it follows MCA's pose instead of the bare player model's.
- **Helmets**: scaled about the neck with the wearer's head size, so they no longer float on a small head or sink into a big one.
- **Breasts**: on a woman MCA draws, each chest layer gets a cover where MCA puts its own (the same patch of the chest texture), over her clothes, so her clothes no longer show through the plate.
- **Clear of the skin**: his lightest body and leg layers (0.125 and 0.25 out) sat inside a skin's outer layer (and under MCA clothes' outer layer), so light sets flickered or vanished. On players and MCA's people his layers are drawn a quarter pixel further out, keeping their order; mobs keep his sizes.
- Kingdoms client: `ArmourFit`, `McaArmourFit`, `mixin/armors` (`ArmourPieceMixin`, `LayerPieceMixin`, optional). Box renders of before and after in project files (immersive-mods/armour-fit).
- Built; not played.
