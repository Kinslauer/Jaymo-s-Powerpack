package com.jaymoskingdoms.client;

import com.jaymoskingdoms.SiegeEngine;
import com.jaymoskingdoms.SiegeEngines;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A player sitting at a siege engine ({@link SiegeEngine}): the attack key looses it ({@link SiegeEngines.Loose}) rather
 * than swinging, and while it's built a thin pale line shows the arc its shot will fly, the way it's turned and laid
 * now, with a ring where it will come down as wide as its burst. Only the gunner sees them. Costs: the arc is worked out
 * once a frame for the gunner alone, at most {@link #MOST_STEPS} steps, with a block trace each step.
 */
public final class SiegeEngineClient {
	private static final Identifier LINE = Identifier.withDefaultNamespace("textures/block/white_wool.png");
	/** The most steps the arc is followed for (ticks of flight), and how many of them go into each point of the line. */
	private static final int MOST_STEPS = 240, PER_POINT = 2;
	/** Drawn at full brightness, so it reads at night. */
	private static final int BRIGHT = 0xF000F0;

	private SiegeEngineClient() {
	}

	static void register() {
		// ahead of the keys' handling, so a click sitting at an engine is spent on it and swings nothing
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player == null || !(minecraft.player.getVehicle() instanceof SiegeEngine) || minecraft.gui.screen() != null) {
				return;
			}
			boolean loose = false;
			while (minecraft.options.keyAttack.consumeClick()) {
				loose = true;
			}
			if (loose && ClientPlayNetworking.canSend(SiegeEngines.Loose.TYPE)) {
				ClientPlayNetworking.send(new SiegeEngines.Loose());
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(SiegeEngineClient::arc);
	}

	private static void arc(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || !(minecraft.player.getVehicle() instanceof SiegeEngine engine) || !engine.finished()
			|| !engine.aimed()) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float yaw = engine.getYRot(partialTick);
		// the lay follows your pitch at once (the server's follows a moment later)
		float lay = Mth.clamp(-minecraft.player.getXRot(), engine.minLay(), engine.maxLay());
		Vec3 pos = engine.muzzle(yaw, lay);
		Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
		double cos = Math.cos(lay * Mth.DEG_TO_RAD), sin = Math.sin(lay * Mth.DEG_TO_RAD);
		Vec3 velocity = new Vec3(forward.x * cos, sin, forward.z * cos).scale(engine.shotSpeed());
		List<Vec3> points = new ArrayList<>();
		points.add(pos);
		Vec3 landing = null;
		for (int i = 1; i <= MOST_STEPS && landing == null; i++) {
			Vec3 next = pos.add(velocity);
			HitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, minecraft.player));
			if (hit.getType() != HitResult.Type.MISS) {
				landing = hit.getLocation();
				next = landing;
			}
			pos = next;
			velocity = velocity.add(0.0, -engine.shotGravity(), 0.0);
			if (i % PER_POINT == 0 || landing != null) {
				points.add(pos);
			}
		}
		if (points.size() < 2) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3[] line = points.stream().map(p -> p.subtract(camera)).toArray(Vec3[]::new);
		Vec3 ring = landing == null ? null : landing.subtract(camera).add(0.0, 0.05, 0.0);
		double burst = engine.burst();
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(LINE), (pose, buffer) -> {
			ShackleTether.rope(buffer, pose, line, BRIGHT);
			if (ring != null) {
				ShackleTether.collar(buffer, pose, ring, burst, 0.04, BRIGHT);
			}
		});
	}
}
