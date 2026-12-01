package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.StarMetals;
import com.jaymospowers.tinkering.Tinkering;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Rig Forge's tiers (Black Panther port, row E1; idea from the Black Panther Mod's hero forge, Riley, CC0 1.0,
 * {@code licenses/black-panther-mod/}; the ladder and numbers are ours). A Forge starts at tier 1 and is raised one tier at a
 * time from its screen ({@link RigForgeBlock#raise}), each paid in harder metal on the pack's ladder:
 * <ol start="2">
 * <li>glimmer (the great craters' spires) and diamonds;</li>
 * <li>steel and glimmer;</li>
 * <li>null iron (the great craters' hearts) and netherite;</li>
 * <li>a nether star and null iron.</li>
 * </ol>
 * Every piece the Forge builds is stamped with its tier ({@link #TIER}); a piece of a lower tier brought back is refitted up
 * to the Forge's. The frame still decides how a suit fights; the tier only makes it better at it. Each tier past the first,
 * on each piece worn, adds a quarter of: {@link #ARMOR} armour, {@link #TOUGHNESS} toughness, {@link #HEALTH} health,
 * {@link #SHOTS} more shot damage, {@link #AIR} more air speed and {@link #DRAIN} less hover drain (so a whole suit of tier 5
 * is four times each).
 */
public final class RigTiers {
	public static final int MAX_TIER = 5;
	/** Per tier past the first, for a whole suit (a quarter for each piece worn). */
	public static final double ARMOR = 1.0, TOUGHNESS = 0.5, HEALTH = 2.0;
	public static final float SHOTS = 0.08F, AIR = 0.05F, DRAIN = 0.06F;
	/** What raising the Forge takes in salvage points, on top of its metals. */
	public static final int RAISE_POINTS = 12;

	/** On every Rig piece the Forge built: its tier (1..{@link #MAX_TIER}); none is tier 1. */
	public static DataComponentType<Integer> TIER;

	/** What it takes to raise a Forge to {@code tier} (2..{@link #MAX_TIER}): two metals and their counts. */
	public record Raise(Item first, int firstCount, Item second, int secondCount) {
	}

	private RigTiers() {
	}

	static void init() {
		TIER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_tier"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
	}

	/** The metals that raise a Forge to {@code tier}. */
	public static Raise raise(int tier) {
		return switch (tier) {
			case 2 -> new Raise(StarMetals.GLIMMER_INGOT, 8, Items.DIAMOND, 2);
			case 3 -> new Raise(Tinkering.STEEL_INGOT, 6, StarMetals.GLIMMER_INGOT, 4);
			case 4 -> new Raise(StarMetals.NULL_IRON_INGOT, 4, Items.NETHERITE_INGOT, 2);
			default -> new Raise(Items.NETHER_STAR, 1, StarMetals.NULL_IRON_INGOT, 4);
		};
	}

	/** A piece's tier (1 if it has none). */
	public static int of(ItemStack stack) {
		return stack.isEmpty() || TIER == null ? 1 : Math.max(1, Math.min(MAX_TIER, stack.getOrDefault(TIER, 1)));
	}

	public static void stamp(ItemStack stack, int tier) {
		if (tier <= 1) {
			stack.remove(TIER);
		} else {
			stack.set(TIER, Math.min(MAX_TIER, tier));
		}
	}

	/** The worn suit's tiers past the first, a quarter per piece worn: 0 for a tier-1 suit, 4 for a whole tier-5 one. */
	public static double steps(Player player) {
		int steps = 0;
		for (Rig.Piece piece : Rig.Piece.values()) {
			if (Rig.wears(player, piece)) {
				steps += of(player.getItemBySlot(piece.slot)) - 1;
			}
		}
		return steps / (double)Rig.Piece.values().length;
	}

	/** The suit's shot damage share: the frame's, raised by its tier. */
	public static float shotDamage(Player player) {
		return Rig.frame(player).shotDamage * (1.0F + SHOTS * (float)steps(player));
	}

	/** The suit's air speed share: the frame's, raised by its tier. */
	public static float airSpeed(Player player) {
		return Rig.frame(player).airSpeed * (1.0F + AIR * (float)steps(player));
	}

	/** The suit's hover drain share: the frame's, lowered by its tier. */
	public static float hoverDrain(Player player) {
		return Rig.frame(player).hoverDrain * Math.max(0.1F, 1.0F - DRAIN * (float)steps(player));
	}
}
