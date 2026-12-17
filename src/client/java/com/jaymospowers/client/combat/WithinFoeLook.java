package com.jaymospowers.client.combat;

import com.jaymospowers.core.within.WithinFoes;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;

/**
 * The Within's opponents are drawn grey (Andy's picks, 2026-12-16: "the creature itself stands up, grey"): whatever stands up
 * to fight you there, its body is tinted {@link #TINT} ({@code WithinFoeTintMixin}). What it wears and holds keeps its colours.
 */
public final class WithinFoeLook {
	static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymospowers:within_foe");
	/** The grey (ARGB, laid over the skin). */
	public static final int TINT = 0xFF8E9096;

	private WithinFoeLook() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, Boolean.TRUE.equals(entity.getAttached(WithinFoes.FOE)) ? Boolean.TRUE : null);
	}

	public static int tint(LivingEntityRenderState state, int tint) {
		return state.getData(KEY) != null ? TINT : tint;
	}
}
