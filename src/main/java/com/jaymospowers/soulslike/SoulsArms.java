package com.jaymospowers.soulslike;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import org.jetbrains.annotations.Nullable;

/**
 * The Soulslike weapons (their WeaponRegistry), with the old mod's damage, speed and moves (its config's defaults), and
 * the names Andy gave them. Every magic shot costs mana ({@link SoulsMagic}).
 */
public final class SoulsArms {
	/** Their moonstone-or-verglas blades: 1756 uses, the material's -1 damage, enchantability 10, mended with moonstone or verglas. */
	static final ToolMaterial MOONSTONE_OR_VERGLAS = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1756, 10.0F, -1.0F, 10,
		Soulslike.MOONSTONE_TOOL_MATERIALS);
	/** Vanilla's attack speed, from which a weapon's own is taken off. */
	static final float BASE_SPEED = 4.0F;

	public static Item BLUEMOON_SHORTSWORD, BLUEMOON_GREATSWORD, LUNAR_SHORTSWORD, LUNAR_GREATSWORD, PURE_MOONLIGHT_GREATSWORD;

	private SoulsArms() {
	}

	static void init() {
		Essence.init();
		// the moonlight swords: the Bluemoon pair is made of moonstone, a Sovereign Soul makes them the Lunar pair, and an
		// Essence of Luminescence a Lunar one the Pure Moonlight Greatsword
		BLUEMOON_SHORTSWORD = moonlight("bluemoon_shortsword", Rarity.RARE, false, 7, 1.6F, new MoonlightSword.Swing(3.0F, 1.5F, 120, 4.0F), null);
		BLUEMOON_GREATSWORD = moonlight("bluemoon_greatsword", Rarity.RARE, false, 8, 1.2F, null, new MoonlightSword.Charge(1, 8.0F, 1.5F, 8.0F, 8));
		LUNAR_SHORTSWORD = moonlight("lunar_shortsword", Rarity.EPIC, true, 8, 1.6F, new MoonlightSword.Swing(3.0F, 1.5F, 13, 3.0F), null);
		LUNAR_GREATSWORD = moonlight("lunar_greatsword", Rarity.EPIC, true, 9, 1.2F, null, new MoonlightSword.Charge(1, 8.0F, 1.5F, 10.0F, 0));
		PURE_MOONLIGHT_GREATSWORD = moonlight("pure_moonlight_greatsword", Rarity.EPIC, true, 11, 1.2F, null,
			new MoonlightSword.Charge(3, 9.0F, 1.5F, 20.0F, 0));
	}

	private static Item moonlight(String id, Rarity rarity, boolean fireproof, int damage, float speed, MoonlightSword.@Nullable Swing swing,
		MoonlightSword.@Nullable Charge charge) {
		return Soulslike.item(id, p -> new MoonlightSword(p, swing, charge), p -> {
			Item.Properties q = p.sword(MOONSTONE_OR_VERGLAS, damage, speed - BASE_SPEED).rarity(rarity);
			return fireproof ? q.fireResistant() : q;
		});
	}

	/** A swing with a Soulslike weapon in hand, at something or at the air: its swing move, if it has one. */
	public static void swung(net.minecraft.server.level.ServerPlayer player) {
		if (!player.level().getServer().isSameThread()) {
			return; // the punch is read on the network thread first, then again on the server's
		}
		net.minecraft.world.item.ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof MoonlightSword sword) {
			sword.swung(player, stack);
		}
	}
}
