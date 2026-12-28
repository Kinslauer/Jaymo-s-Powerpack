package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import org.jspecify.annotations.Nullable;

/** The Gatekeeper's render state: the usual armed state, and the Gatekeeper himself for his animation states and his cloak. */
final class GatekeeperState extends ArmedEntityRenderState {
	@Nullable TheGatekeeper entity;
}
