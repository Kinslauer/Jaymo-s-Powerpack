package com.jaymospowers.tinkering.ranged;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.Tinkering;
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
 * {@link BoxCrossbowItem} works it. The bolt on the string is where a Tinkers' crossbow keeps its own; the {@link #BOX}
 * component holds the ones waiting behind it.
 */
public final class BoxCrossbow {
	/** Bolts one load takes: one onto the string, the rest into the box. */
	public static final int LOAD = 5;
	/** The lever takes this much of the crossbow's load to drop the next bolt after a shot (8 ticks of a plain one's 50). */
	static final float LEVER = 0.16F;

	/** The crossbow itself: a Tinkers' tool, so its parts and stats are its data (tinkering/tool_definitions/tinker_box_crossbow.json). */
	public static BoxCrossbowItem ITEM;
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
		ITEM = Tinkering.tool("tinker_box_crossbow", BoxCrossbowItem::new);
	}
}
