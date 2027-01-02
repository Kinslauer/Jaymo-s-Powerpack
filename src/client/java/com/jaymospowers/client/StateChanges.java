package com.jaymospowers.client;

import net.minecraft.client.renderer.entity.state.EntityRenderState;

/** How often something was put on a render state ({@code StateDataMixin}): what was worked out from that holds until this is another number. */
public interface StateChanges {
	/** Counted from 1; 0 if it isn't counted. */
	int jaymospowers$changes();

	/** What {@link PoseTakeover#mobPosedOtherwise} said, and at which count. */
	int jaymospowers$posedAt();

	boolean jaymospowers$posed();

	void jaymospowers$posed(int at, boolean posed);

	static StateChanges of(EntityRenderState state) {
		return (StateChanges) state;
	}
}
