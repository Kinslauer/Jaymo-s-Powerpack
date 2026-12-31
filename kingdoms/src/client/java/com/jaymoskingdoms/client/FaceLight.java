package com.jaymoskingdoms.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * A soft light on whoever's speaking (Andy's pick "A soft light on whoever's talking", 2026-12-30, after Vis's mod Lampblack): in the
 * dark, someone with words of theirs up is drawn as if a small lamp stood by them, so a scene can be dark and you can still read
 * a face. It eases in and out, never makes anyone darker, and is only how they're drawn: the world round them stays dark.
 */
public final class FaceLight {
	/** The lamplight they're drawn in (block light, 0 to 15), and how long it takes to come or go (ms). */
	static final int LEVEL = 8;
	static final float EASE_MS = 500.0F;

	/** Entity id to {how lit they are now (0 to 1), when that was (ms)}: only those lit at all. */
	private static final Map<Integer, float[]> LIT = new HashMap<>();
	private static final Map<Integer, Long> SEEN = new HashMap<>();

	private FaceLight() {
	}

	/** Called for every entity drawn, after {@link SpeechBubbles#extract}. */
	public static void extract(Entity entity, EntityRenderState state) {
		boolean speaks = entity instanceof LivingEntity && (state.getData(SpeechBubbles.KEY) != null || SpeechBubbles.inTalk(entity));
		if (!speaks && LIT.isEmpty()) {
			return;
		}
		int id = entity.getId();
		float[] lit = LIT.get(id);
		if (lit == null && !speaks) {
			return;
		}
		long now = Util.getMillis();
		if (lit == null) {
			lit = new float[] {0.0F};
			LIT.put(id, lit);
		}
		Long last = SEEN.put(id, now);
		float step = last == null ? 0.0F : Math.min(1.0F, (now - last) / EASE_MS);
		lit[0] = Math.clamp(lit[0] + (speaks ? step : -step), 0.0F, 1.0F);
		if (lit[0] <= 0.0F && !speaks) {
			forget(id);
			return;
		}
		int block = LightCoordsUtil.block(state.lightCoords), up = Math.round(LEVEL * lit[0]);
		if (up > block) {
			state.lightCoords = LightCoordsUtil.pack(up, LightCoordsUtil.sky(state.lightCoords));
		}
		if (LIT.size() > 64) {
			// (those who went out of sight while they spoke)
			SEEN.entrySet().removeIf(e -> now - e.getValue() > 5000L);
			LIT.keySet().retainAll(SEEN.keySet());
		}
	}

	private static void forget(int id) {
		LIT.remove(id);
		SEEN.remove(id);
	}
}
