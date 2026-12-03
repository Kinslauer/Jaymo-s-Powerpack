package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.GpuFormat;
import java.util.ArrayDeque;
import java.util.Deque;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.Identifier;

/**
 * The warm-up on the title screen (Andy's AAA polish tips, 2026-12-02: "move shader compilation ... to the title screen
 * and warm them up across frames, eliminating the first-skill-use stutter"). Our screen effects (the post effects: the
 * hurt grey, Chrono's slow and warp, the wind sense, the lensing, Kingdoms' and Kitchen's) are built the first time
 * they're needed, which is a hitch in the middle of a fight. While the title screen is up, each one is loaded and run
 * once on a small target off screen, {@link #PER_TICK} a tick, so the first real use finds it ready. The sounds a fight
 * plays first (the blade's, the hit layers) are loaded with the game instead ({@code "preload"} in sounds.json).
 * Done once a session. A failure only stops the warm-up: the effect is built when it's first needed, as before.
 */
public final class Warmup {
	/** Effects warmed each client tick. */
	static final int PER_TICK = 1;
	/** The off-screen target's size (pixels). */
	static final int SIZE = 16;

	private static Deque<Identifier> queue;
	private static TextureTarget target;
	private static boolean done;

	private Warmup() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(Warmup::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (done || minecraft.level != null || !(minecraft.gui.screen() instanceof TitleScreen)) {
			return;
		}
		try {
			if (queue == null) {
				queue = new ArrayDeque<>();
				minecraft.getShaderManager().getAvailablePostEffects()
					.filter(id -> id.getNamespace().startsWith("jaymos"))
					.forEach(queue::add);
				target = new TextureTarget("jaymospowers warm-up", SIZE, SIZE, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
			}
			for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
				Identifier id = queue.poll();
				PostChain chain = minecraft.getShaderManager().getPostChain(id, LevelTargetBundle.MAIN_TARGETS);
				if (chain != null) {
					chain.process(target, GraphicsResourceAllocator.UNPOOLED);
				}
			}
			if (queue.isEmpty()) {
				finish();
			}
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Title screen warm-up stopped; the screen effects left will be built on first use", e);
			finish();
		}
	}

	private static void finish() {
		done = true;
		queue = null;
		if (target != null) {
			target.destroyBuffers();
			target = null;
		}
	}
}
