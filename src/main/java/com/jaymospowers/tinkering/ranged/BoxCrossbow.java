package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStackTemplate;

/**
 * The box-fed crossbow's tuning and data: the {@link #BOX} component holds the bolts waiting in the box (a list of
 * {@link ItemStackTemplate}s, the first the next to feed). The bolt in the string is the vanilla
 * {@code CHARGED_PROJECTILES}; this is the reserve behind it.
 */
public final class BoxCrossbow {
	/** The box contents: up to {@link BoxCrossbowItem#BOX_SIZE} bolts, the first the next to feed. */
	public static DataComponentType<List<ItemStackTemplate>> BOX;

	private BoxCrossbow() {
	}

	public static void init() {
		StreamCodec<RegistryFriendlyByteBuf, List<ItemStackTemplate>> stream = ItemStackTemplate.STREAM_CODEC
			.apply(ByteBufCodecs.list(BoxCrossbowItem.BOX_SIZE));
		BOX = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("box_crossbow_box"),
			DataComponentType.<List<ItemStackTemplate>>builder()
				.persistent(ItemStackTemplate.CODEC.listOf())
				.networkSynchronized(stream)
				.build());
	}
}
