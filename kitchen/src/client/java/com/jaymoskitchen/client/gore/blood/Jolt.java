/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/TearEffects.java (TearEffects#jolt, the damped
 * swing) and mixin/client/mc26/gore/LivingEntityRendererMixin.java (the jolt turned about the hips).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: worked out once a frame as the body's render state is filled and carried on it (a RenderStateDataKey) instead
 * of looked up by id while posing; the hips' height from the body's own height; at most a few bodies at once.
 */
package com.jaymoskitchen.client.gore.blood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import java.util.Iterator;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * The body jolting away from the wound as a part comes off (Andy's pick, 2026-12-21: "The body jolts away from the wound,
 * with a cry and a crack"): it leans away from a torn arm, towards a lost leg (the body loses its footing there), back from
 * a lost head, then sways back once or twice, about the hips, in {@link TearTuning#JOLT_TICKS}. The whole model turns,
 * its layers with it. Nothing for a body not jolting.
 */
public final class Jolt {
	/** On a jolting body's render state: its roll and pitch now (degrees) and the hips' height (blocks), or none. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:tear_jolt");

	/** A jolt under way: when it started (the body's own ticks), which way it leans (1: to its left), and its numbers now. */
	private static final class Swing {
		final int start;
		final float lean;
		final float[] now = new float[3];

		Swing(int start, float lean) {
			this.start = start;
			this.lean = lean;
		}
	}

	private static final Int2ObjectMap<Swing> SWINGS = new Int2ObjectLinkedOpenHashMap<>();

	private Jolt() {
	}

	static void clear() {
		SWINGS.clear();
	}

	/** {@code body} jolts now, leaning {@code lean} (-1 to 1; positive to its left). */
	static void start(LivingEntity body, float lean) {
		if (SWINGS.size() >= TearTuning.MOST_JOLTS && !SWINGS.containsKey(body.getId())) {
			// (a crowd of them at once: the first ones are nearly done)
			Iterator<Int2ObjectMap.Entry<Swing>> it = SWINGS.int2ObjectEntrySet().iterator();
			it.next();
			it.remove();
		}
		SWINGS.put(body.getId(), new Swing(body.tickCount, Mth.clamp(lean, -1.0F, 1.0F)));
	}

	/** From every living renderer's extractRenderState: the jolt it shows now, if any. */
	public static void extract(LivingEntity body, LivingEntityRenderState state, float partial) {
		if (SWINGS.isEmpty()) {
			state.setData(KEY, null);
			return;
		}
		Swing swing = SWINGS.get(body.getId());
		if (swing == null) {
			state.setData(KEY, null);
			return;
		}
		float t = body.tickCount + partial - swing.start;
		if (t < 0.0F || t > TearTuning.JOLT_TICKS) {
			SWINGS.remove(body.getId());
			state.setData(KEY, null);
			return;
		}
		// a damped swing: kicked away at once, swaying back once or twice
		float s = (float) Math.exp(-t / TearTuning.JOLT_DAMPING_TICKS) * Mth.sin(Mth.TWO_PI * t / TearTuning.JOLT_PERIOD_TICKS);
		swing.now[0] = TearTuning.JOLT_ROLL_DEGREES * swing.lean * s;
		swing.now[1] = TearTuning.JOLT_PITCH_DEGREES * Math.abs(s);
		swing.now[2] = body.getBbHeight() * TearTuning.JOLT_PIVOT_SHARE / Math.max(0.05F, body.getScale());
		state.setData(KEY, swing.now);
	}

	/** At the end of a living renderer's setupRotations: the jolt, turned about the hips (x to the body's right, z to its back). */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		float[] jolt = state.getData(KEY);
		if (jolt == null) {
			return;
		}
		poseStack.translate(0.0F, jolt[2], 0.0F);
		poseStack.rotateDegrees(Axis.ZP, jolt[0]);
		poseStack.rotateDegrees(Axis.XP, jolt[1]);
		poseStack.translate(0.0F, -jolt[2], 0.0F);
	}
}
