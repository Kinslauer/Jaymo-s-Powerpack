package com.jaymospowers.boxing;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;
import net.minecraft.world.phys.Vec3;

/**
 * What stays of boxing while the fight is rebuilt (Andy, 2026-12-25: "can we rebuild it ground up?"; the old punches,
 * styles and evades came out with the rest of the fight): the fist gear itself ({@link BoxingGear}, strapped on with
 * {@link Wrists}) and the Crushing enchantment's effect, which the enchantment's data names. Fists are the new fight core's
 * ({@code fight/Fists}); the styles are {@link Boxing}'s and taught by {@link BoxingTraining}.
 */
public final class BoxingKit {
	private BoxingKit() {
	}

	public static void init() {
		BoxingGear.init();
		Wrists.init();
		Boxing.init();
		BoxingTraining.init();
		BoxingDebug.register();
		Registry.register(BuiltInRegistries.ENCHANTMENT_ENTITY_EFFECT_TYPE, JaymosPowers.id("crush_armour"), CrushArmour.CODEC);
	}

	/** Crushing ({@code data/jaymospowers/enchantment/crushing.json}): a blow wears every piece of armour the one hit has on. */
	public record CrushArmour(LevelBasedValue amount) implements EnchantmentEntityEffect {
		public static final MapCodec<CrushArmour> CODEC = RecordCodecBuilder.mapCodec(
			i -> i.group(LevelBasedValue.CODEC.fieldOf("amount").forGetter(CrushArmour::amount)).apply(i, CrushArmour::new));

		@Override
		public void apply(ServerLevel level, int enchantmentLevel, EnchantedItemInUse item, Entity entity, Vec3 position) {
			if (!(entity instanceof LivingEntity victim)) {
				return;
			}
			int damage = Math.round(this.amount.calculate(enchantmentLevel));
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack worn = victim.getItemBySlot(slot);
				if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && worn.isDamageableItem()) {
					worn.hurtAndBreak(damage, victim, slot);
				}
			}
		}

		@Override
		public MapCodec<CrushArmour> codec() {
			return CODEC;
		}
	}

	private static final String[] KNUCKLE_METALS = {"wooden", "stone", "iron", "steel", "netherite"};

	/**
	 * Whether {@code stack} is a fist weapon worn over the hand while held: Fang Gauntlets, a weapon worn over the fist
	 * ({@link #overFist}), or boxing's gear (a player straps that on instead, {@link BoxingGear#strapsOn}).
	 */
	public static boolean wornHeld(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
		return com.jaymospowers.armory.Armory.FANG_GAUNTLETS != null && stack.is(com.jaymospowers.armory.Armory.FANG_GAUNTLETS) || overFist(stack)
			|| BoxingGear.isGear(stack) && !(holder instanceof net.minecraft.world.entity.player.Player && BoxingGear.strapsOn(stack));
	}

	/** A fist weapon that covers its own hand only (the Rimeclaw, the Glass Gauntlet). */
	public static boolean oneHand(ItemStack stack) {
		return com.jaymospowers.power.arsenal.GlassGauntlet.is(stack) || com.jaymospowers.power.arsenal.GlassGauntlet.clawed(stack);
	}

	/** Which of Kingdoms' fighting knuckles {@code stack} is (0 wood to 4 netherite), or -1 (both sides; Kingdoms may be away). */
	public static int knuckles(ItemStack stack) {
		if (stack.isEmpty()) {
			return -1;
		}
		net.minecraft.resources.Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		String path = id.getPath();
		if (!"jaymoskingdoms".equals(id.getNamespace()) || !path.endsWith("_knuckles")) {
			return -1;
		}
		String metal = path.substring(0, path.length() - "_knuckles".length());
		for (int i = 0; i < KNUCKLE_METALS.length; i++) {
			if (KNUCKLE_METALS[i].equals(metal)) {
				return i;
			}
		}
		return -1;
	}

	/** Boxing's gear or Fang Gauntlets. */
	public static boolean isGauntlet(ItemStack stack) {
		return BoxingGear.isGear(stack) || com.jaymospowers.armory.Armory.FANG_GAUNTLETS != null && stack.is(com.jaymospowers.armory.Armory.FANG_GAUNTLETS);
	}

	/** A weapon worn over the fist: fighting knuckles, the Glass Gauntlet, the Rimeclaw. */
	public static boolean overFist(ItemStack stack) {
		return knuckles(stack) >= 0 || com.jaymospowers.power.arsenal.GlassGauntlet.is(stack)
			|| com.jaymospowers.power.arsenal.GlassGauntlet.clawed(stack);
	}
}
