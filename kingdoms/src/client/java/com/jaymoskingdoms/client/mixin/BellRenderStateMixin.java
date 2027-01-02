package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.BigBell;
import net.minecraft.client.renderer.blockentity.state.BellRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A drawn bell knows whether it's a ringer's bell. */
@Mixin(BellRenderState.class)
abstract class BellRenderStateMixin implements BigBell {
	@Unique
	private boolean jaymoskingdoms$big;

	@Override
	public boolean jaymoskingdoms$big() {
		return this.jaymoskingdoms$big;
	}

	@Override
	public void jaymoskingdoms$big(boolean big) {
		this.jaymoskingdoms$big = big;
	}
}
