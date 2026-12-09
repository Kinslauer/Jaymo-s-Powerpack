package com.jaymospowers.client.power.nanite.seed;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.power.nanite.seed.NaniteMass;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Every lifted mass in view, as a swarm of nanites ({@link MassSwarm}). The swarms live here, not in the masses: a mass
 * that turns back into blocks (or pours out as water) is gone from the world at once, but its grains still have to
 * settle onto the new blocks, or fall into the hole and splash.
 */
public final class MassSwarms {
	private MassSwarms() {
	}

	private static final Map<Integer, MassSwarm> SWARMS = new HashMap<>();
	private static ClientLevel swarmLevel;

	/** Game time in seconds, with the part of a tick (stops while paused). */
	private static float now(final ClientLevel level) {
		final float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		return (float) ((level.getGameTime() % 1_000_000L) + partial) / 20.0F;
	}

	/** Moves every swarm on and draws it (in the world, with everything else). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null) {
			SWARMS.clear();
			return;
		}
		if (level != swarmLevel) {
			SWARMS.clear();
			swarmLevel = level;
		}
		final float now = now(level);
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		// the masses in the world right now: start a swarm for a new one, keep up with the rest
		final java.util.Set<Integer> present = new java.util.HashSet<>();
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof NaniteMass mass) || mass.blocks().count() == 0) {
				continue;
			}
			present.add(mass.getId());
			final Vec3 at = mass.getPosition(partial);
			MassSwarm swarm = SWARMS.get(mass.getId());
			if (swarm == null) {
				swarm = MassSwarm.of(mass, at.x, at.y, at.z, mass.tickCount < 4 && mass.mode() == NaniteMass.CARRIED, now);
				SWARMS.put(mass.getId(), swarm);
			}
			swarm.follow(at.x, at.y, at.z, mass.getYRot(partial), mass.mode());
		}
		final List<MassSwarm> drawn = new ArrayList<>();
		final Iterator<MassSwarm> it = SWARMS.values().iterator();
		while (it.hasNext()) {
			final MassSwarm swarm = it.next();
			if (!present.contains(swarm.entityId)) {
				swarm.lose(now);
			}
			swarm.update(now);
			if (swarm.finished()) {
				it.remove();
			} else {
				drawn.add(swarm);
			}
		}
		if (drawn.isEmpty()) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		for (MassSwarm swarm : drawn) {
			final int light = brightestAround(level, swarm.where());
			context.submitNodeCollector().submitCustomGeometry(poseStack,
				swarm.water ? RenderTypes.entityTranslucent(CloudDraw.WHITE) : RenderTypes.entityCutout(CloudDraw.WHITE),
				(pose, buffer) -> swarm.draw(new CubeBatch(pose), buffer, eye.x, eye.y, eye.z, light));
		}
		if (!com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (int j = 0; j < 3; j++) {
				m.transformDirection(j == 0 ? 0.034F : 0.0F, j == 1 ? 0.034F : 0.0F, j == 2 ? 0.034F : 0.0F, axis);
				axes[j * 3] = axis.x;
				axes[j * 3 + 1] = axis.y;
				axes[j * 3 + 2] = axis.z;
			}
			final Vector3f at = new Vector3f();
			for (MassSwarm swarm : drawn) {
				swarm.drawGlow(buffer, m, eye.x, eye.y, eye.z, axes, at);
			}
		});
	}

	/**
	 * The light for a swarm around here: the brightest of the spot and the spots next to it (its middle is often inside
	 * the blocks it's just turned into, where it's dark).
	 */
	static int brightestAround(final ClientLevel level, final net.minecraft.core.BlockPos at) {
		int block = 0;
		int sky = 0;
		for (net.minecraft.core.BlockPos pos : new net.minecraft.core.BlockPos[] {at, at.above(), at.north(), at.south(), at.east(), at.west(), at.above(2)}) {
			final int light = LightCoordsUtil.getLightCoords(level, pos);
			block = Math.max(block, light & 0xFFFF);
			sky = Math.max(sky, light >>> 16);
		}
		return block | (sky << 16);
	}

	/** For the tests: what each swarm is doing. */
	public static String describe() {
		if (SWARMS.isEmpty()) {
			return "no swarms";
		}
		final StringBuilder out = new StringBuilder();
		for (MassSwarm swarm : SWARMS.values()) {
			out.append(out.length() == 0 ? "" : "; ").append(swarm.describe());
		}
		return out.toString();
	}

	public static void clear() {
		SWARMS.clear();
		Grains.clear();
	}
}
