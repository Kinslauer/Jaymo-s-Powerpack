package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.smithing.Grades;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Weapon upgrade levels (their ItemUpgradeLevel): at a smithing table, a Netherite Upgrade template and a Starforge Shard
 * raise a Soulslike weapon one level, up to five ({@code data/jaymospowers/recipe/soulslike/upgrade/*.json} for each, and
 * {@code SoulsSmithingMixin} for the level). Each level adds damage and speed to a blade, and makes its moves stronger
 * (each move's own "per level").
 */
public final class SoulsLevel {
	public static final int MAX = 5;
	/** A blade's gain per level, as the old mod's: one damage and a twentieth of speed. */
	static final double MELEE_DAMAGE = 1.0, MELEE_SPEED = 0.05;
	static final Identifier DAMAGE_ID = JaymosPowers.id("souls_upgrade_damage"), SPEED_ID = JaymosPowers.id("souls_upgrade_speed");

	public static DataComponentType<Integer> UPGRADE;

	/** What each upgradable weapon gains a level: damage, speed. */
	record Gain(double damage, double speed) {
	}

	private static final Map<Item, Gain> GAINS = new HashMap<>();

	private SoulsLevel() {
	}

	static void init() {
		UPGRADE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("souls_upgrade"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(0, MAX)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		Grades.ATTRIBUTE_PASSES.add((stack, attributes) -> {
			Gain gain = GAINS.get(stack.getItem());
			int level = of(stack);
			if (gain == null || level <= 0) {
				return attributes;
			}
			if (gain.damage() != 0) {
				attributes = attributes.withModifierAdded(Attributes.ATTACK_DAMAGE, new AttributeModifier(DAMAGE_ID, gain.damage() * level,
					AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
			}
			if (gain.speed() != 0) {
				attributes = attributes.withModifierAdded(Attributes.ATTACK_SPEED, new AttributeModifier(SPEED_ID, gain.speed() * level,
					AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
			}
			return attributes;
		});
	}

	/** {@code item} upgrades as a blade (its damage and speed grow). */
	static Item melee(Item item) {
		GAINS.put(item, new Gain(MELEE_DAMAGE, MELEE_SPEED));
		return item;
	}

	/** {@code item} upgrades with no stat gain of its own (a bow's or gun's damage grows in its own shot). */
	static Item shooter(Item item) {
		GAINS.put(item, new Gain(0, 0));
		return item;
	}

	public static boolean upgradable(ItemStack stack) {
		return GAINS.containsKey(stack.getItem());
	}

	public static int of(ItemStack stack) {
		return UPGRADE == null ? 0 : stack.getOrDefault(UPGRADE, 0);
	}

	/**
	 * The smithing table's result for {@code result} (a copy of the base) with a Starforge Shard: one level up, its stats
	 * baked again; empty if it's at the top already or isn't a Soulslike weapon.
	 */
	public static ItemStack upgraded(ItemStack result) {
		if (!upgradable(result) || of(result) >= MAX) {
			return ItemStack.EMPTY;
		}
		ItemStack out = result.copy();
		out.set(UPGRADE, of(result) + 1);
		Grades.bake(out);
		return out;
	}

	/** {@code base * (1 + per * level)}: a move's strength with its weapon's level. */
	static float scaled(ItemStack stack, float base, float perLevel) {
		return base + perLevel * of(stack);
	}
}
