package com.jaymoskingdoms.client.creatures;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;

/** What a creature's renderer reads off it: its pose number, how full it is, and what floats inside a clear cube. */
class CreatureState extends LivingEntityRenderState {
	int look;
	float full;
	/** Its coat's sheet ("": the plain one) and how big it is drawn (x its shape file's scale), from {@link com.jaymoskingdoms.creatures.Looks}. */
	String coat = "";
	float size = 1.0F;
	boolean lie, flaps;
	final ItemStackRenderState[] inside = {new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()};
	int insideCount;
}
