package com.jaymospowers.client.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.power.gravity.mixin.LensPostChainAccessor;
import com.jaymospowers.client.power.gravity.mixin.LensPostPassAccessor;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneEye;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

/**
 * The ground giving under you on Longbone, on the screen: one ripple runs out from the middle of the picture and is gone (the
 * {@code longbone_ripple} post effect, after the screen warp of Vis's The End Update). Its strength and clock are written into the effect's
 * settings block each frame, as the time skip's are ({@code ChronoSkipClient}). Not in low-end mode, nor with Reduced motion on; if it goes
 * wrong on a machine it's off for the session.
 */
public final class LongboneRipple {
	private static final Identifier EFFECT = JaymosPowers.id("longbone_ripple");
	private static final String BLOCK = "RippleConfig";
	/** How long it lasts (ticks), and from how far off it's seen (blocks). */
	private static final int LASTS = 34;
	private static final double REACHES = 110.0;

	/** How far into it we are (ticks), or -1. */
	private static int age = -1;
	private static @Nullable GpuBuffer block;
	private static boolean broken;

	private LongboneRipple() {
	}

	static void init() {
		LongboneEye.ripples = eye -> {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.player != null && minecraft.player.distanceTo(eye) < REACHES && !MotionSettings.reduced() && !LowEndMode.on()) {
				age = 0;
			}
		};
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (age >= 0 && !minecraft.isPaused() && (++age >= LASTS || minecraft.level == null)) {
				age = -1;
			}
		});
	}

	/** The effect wanted this frame, or null. */
	public static @Nullable Identifier effect() {
		return age >= 0 && !broken ? EFFECT : null;
	}

	/** Just before the frame's post effects are drawn: how strong it is now, and how far out it has run. */
	public static void write(List<PostChain> applied) {
		if (broken || age < 0) {
			return;
		}
		float at = age + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false), left = Math.max(0.0F, 1.0F - at / LASTS);
		float strength = Math.min(1.0F, at / 3.0F) * left * left;
		try {
			for (PostChain chain : applied) {
				if (!EFFECT.equals(chain.id())) {
					continue;
				}
				for (PostPass pass : ((LensPostChainAccessor) chain).jaymospowers$passes()) {
					Map<String, GpuBuffer> uniforms = ((LensPostPassAccessor) pass).jaymospowers$customUniforms();
					GpuBuffer had = uniforms.get(BLOCK);
					if (had == null) {
						continue;
					}
					if (had != block || had.isClosed()) {
						// the effect was (re)loaded: its block is made once and never written again, so ours takes its place
						block = RenderSystem.getDevice().createBuffer(() -> "Longbone's ripple", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, had.size());
						uniforms.put(BLOCK, block);
						had.close();
					}
					try (MemoryStack stack = MemoryStack.stackPush()) {
						ByteBuffer bytes = Std140Builder.onStack(stack, (int) block.size()).putFloat(strength).putFloat(at / 20.0F).get();
						RenderSystem.getDevice().createCommandEncoder().writeToBuffer(block.slice(0, bytes.remaining()), bytes);
					}
				}
			}
		} catch (Throwable e) {
			broken = true;
			JaymosPowers.LOGGER.warn("Longbone's ripple is off for this session", e);
		}
	}
}
