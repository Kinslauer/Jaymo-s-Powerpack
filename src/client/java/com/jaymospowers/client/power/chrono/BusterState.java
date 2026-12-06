package com.jaymospowers.client.power.chrono;

import com.jaymospowers.power.chrono.future.BusterKind;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** What a Kaiju Buster is drawn from: its form, its phase, how far its hologram has filled in and how far into its move it is. */
public final class BusterState extends LivingEntityRenderState {
	public BusterKind kind = BusterKind.TEMPEST;
	public int phase;
	public float formed = 1.0F, moving;
}
