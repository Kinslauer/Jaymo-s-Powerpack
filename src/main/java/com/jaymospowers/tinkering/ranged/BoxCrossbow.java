package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * The box-fed crossbow's tuning and data (after Mercenaries and Artificers' repeating crossbow, CC0): a long load fills the
 * string and the box from the pack, then each shot works the lever and the box drops the next bolt onto the string.
 * {@link BoxCrossbowItem} works it. The bolt on the string is the vanilla {@code CHARGED_PROJECTILES}; the {@link #BOX}
 * component holds the ones waiting behind it.
 */
public final class BoxCrossbow {
	/** Bolts one load takes: one onto the string, the rest into the box. */
	public static final int LOAD = 5;
	/** Ticks the lever takes to drop the next bolt after a shot, at a draw speed of 1 (the limbs' draw speed shortens it). */
	static final int CYCLE_TICKS = 8;

	/** The bolts waiting in the box, the first the next to drop onto the string. */
	public static DataComponentType<List<ItemStackTemplate>> BOX;

	private BoxCrossbow() {
	}

	public static void init() {
		StreamCodec<RegistryFriendlyByteBuf, List<ItemStackTemplate>> stream = ItemStackTemplate.STREAM_CODEC
			.apply(ByteBufCodecs.list(LOAD - 1));
		BOX = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("box_crossbow_box"),
			DataComponentType.<List<ItemStackTemplate>>builder()
				.persistent(ItemStackTemplate.CODEC.listOf())
				.networkSynchronized(stream)
				.build());
	}
}
