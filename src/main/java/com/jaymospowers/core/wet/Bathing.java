package com.jaymospowers.core.wet;

import com.jaymospowers.core.blood.Bloodied;
import com.jaymospowers.stamina.Feathers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * A bath at a bathhouse (Andy's Kingdom Come pick w2, as written: "a town building where you pay to wash off grime, blood
 * and stench, have clothes mended and rest your feathers"). Kingdoms' {@code Bathhouses} keeps the building and takes the
 * fee; the washing is here, by reflection ({@link #bathe}):
 * <ul>
 * <li>all blood off your skin, what you wear and what you hold, rotten blood too (a scrub, {@link Bloodied#scourCoat});</li>
 * <li>all grime off your clothes and armour ({@link ArmourGrime#washAll});</li>
 * <li>your own stink gone ({@link Smell});</li>
 * <li>each worn piece mended by {@link #MEND} of its wear;</li>
 * <li>your feathers rested, the whole row back ({@link Feathers#fill}).</li>
 * </ul>
 */
public final class Bathing {
	/** The share of a worn piece's wear the attendant mends. */
	static final float MEND = 0.5F;

	private static final EquipmentSlot[] HANDS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

	private Bathing() {
	}

	/** {@code player} bathes: clean, mended and rested. */
	public static void bathe(ServerPlayer player) {
		ArmourGrime.washAll(player, ArmourGrime.MAX);
		Bloodied.scourCoat(player, Bloodied.MAX);
		for (EquipmentSlot slot : ArmourGrime.SLOTS) {
			ItemStack piece = player.getItemBySlot(slot);
			Bloodied.scour(piece, Bloodied.MAX);
			ArmourGrime.clean(piece, ArmourGrime.MAX);
			if (piece.isDamageableItem() && piece.isDamaged()) {
				piece.setDamageValue(Math.round(piece.getDamageValue() * (1.0F - MEND)));
			}
		}
		for (EquipmentSlot slot : HANDS) {
			ItemStack held = player.getItemBySlot(slot);
			Bloodied.scour(held, Bloodied.MAX);
			ArmourGrime.clean(held, ArmourGrime.MAX);
		}
		Smell.set(player, 0.0F);
		Feathers.fill(player);
	}
}
