package com.jaymospowers.client.power.smoke;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.smoke.mixin.ParticleAccess;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.AttackSweepParticle;
import net.minecraft.client.particle.BaseAshSmokeParticle;
import net.minecraft.client.particle.BlockMarker;
import net.minecraft.client.particle.BreakingItemParticle;
import net.minecraft.client.particle.DripParticle;
import net.minecraft.client.particle.ElderGuardianParticle;
import net.minecraft.client.particle.FlyStraightTowardsParticle;
import net.minecraft.client.particle.FlyTowardsPositionParticle;
import net.minecraft.client.particle.HugeExplosionParticle;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.NoRenderParticle;
import net.minecraft.client.particle.NoteParticle;
import net.minecraft.client.particle.SculkChargeParticle;
import net.minecraft.client.particle.ShriekParticle;
import net.minecraft.client.particle.SonicBoomParticle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.particle.TrailParticle;
import net.minecraft.client.particle.VibrationSignalParticle;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.NoxiousGasCloudParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.PlayerCloudParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Every particle gets out of the way (Andy's pick, 2026-12-02, the Ripple idea done our way): campfire smoke, flames,
 * splashes, falling leaves, dust, fire plumes and embers near a moving body, an arrow in flight or a swung arm are pushed
 * aside and dragged a little along with it, so walking through a campfire's smoke or a smoke bomb's burst swirls it.
 * Smoke and cloud move most, heavy crumbs of blocks and items least; particles that must stay put or fly to a target
 * (pick-ups, emitters, markers, signals, sweeps, enchanting glyphs, hanging drips) are left alone. Movers are gathered once a tick within {@link #RANGE} blocks of
 * the camera; off in low-end mode.
 */
public final class SmokeParticlePush {
	static final double RANGE = 16.0;
	static final int MOST = 24;
	/** How near a particle must be to a body (blocks past its edge), how hard it's pushed aside and how much it's dragged along. */
	static final double NEAR = 1.2, ASIDE = 0.3, ALONG = 0.35, FASTEST = 0.5;
	/** How much of a push moves the particle at once; the rest is added to its speed. */
	static final double SHOVE = 0.5;

	/** Each mover: its box (min x, y, z, max x, y, z), then its motion (x, y, z) and speed. */
	private static final int STRIDE = 10;
	private static double[] movers = new double[MOST * STRIDE];
	private static int count;

	private SmokeParticlePush() {
	}

	static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(SmokeParticlePush::gather);
	}

	private static void gather(Minecraft minecraft) {
		count = 0;
		if (minecraft.level == null || minecraft.player == null || minecraft.isPaused() || LowEndMode.on()) {
			return;
		}
		Vec3 camera = minecraft.player.position();
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (count >= MOST) {
				break;
			}
			if (entity.isSpectator() || entity.distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			double mx = entity.getX() - entity.xo;
			double my = entity.getY() - entity.yo;
			double mz = entity.getZ() - entity.zo;
			double speed = Math.sqrt(mx * mx + my * my + mz * mz);
			AABB box = entity.getBoundingBox();
			if (entity instanceof LivingEntity living && living.isSwinging() && speed < 0.1) {
				// a swung arm sweeps the air in front of it
				Vec3 look = entity.getLookAngle();
				Vec3 reach = entity.getEyePosition().add(look.scale(1.4));
				box = new AABB(reach, reach).inflate(0.5);
				mx = look.x * 0.3;
				my = look.y * 0.3;
				mz = look.z * 0.3;
				speed = 0.3;
			}
			if (speed < 0.05) {
				continue;
			}
			int o = count++ * STRIDE;
			movers[o] = box.minX;
			movers[o + 1] = box.minY;
			movers[o + 2] = box.minZ;
			movers[o + 3] = box.maxX;
			movers[o + 4] = box.maxY;
			movers[o + 5] = box.maxZ;
			movers[o + 6] = mx;
			movers[o + 7] = my;
			movers[o + 8] = mz;
			movers[o + 9] = Math.min(speed, 1.5);
		}
	}

	/** How much {@code particle} is pushed: smoke and cloud fully, most others less, crumbs least, some not at all. */
	private static double give(Particle particle) {
		if (particle instanceof BaseAshSmokeParticle || particle instanceof CampfireSmokeParticle || particle instanceof PlayerCloudParticle
			|| particle instanceof NoxiousGasCloudParticle || particle instanceof SmokeWisp || particle instanceof SmokeSteam) {
			return 1.0;
		}
		if (particle instanceof NoRenderParticle || particle instanceof ItemPickupParticle || particle instanceof BlockMarker
			|| particle instanceof VibrationSignalParticle || particle instanceof FlyTowardsPositionParticle || particle instanceof FlyStraightTowardsParticle
			|| particle instanceof TrailParticle || particle instanceof AttackSweepParticle || particle instanceof SonicBoomParticle
			|| particle instanceof ShriekParticle || particle instanceof HugeExplosionParticle || particle instanceof DripParticle
			|| particle instanceof ElderGuardianParticle || particle instanceof SculkChargeParticle || particle instanceof NoteParticle) {
			return 0.0;
		}
		if (particle instanceof TerrainParticle || particle instanceof BreakingItemParticle) {
			return 0.3;
		}
		return 0.6;
	}

	/** After each particle's tick (the particle group's mixin): pushed aside by any mover it's near. */
	public static void push(Particle particle) {
		if (count == 0) {
			return;
		}
		double give = give(particle);
		if (give <= 0.0) {
			return;
		}
		ParticleAccess access = (ParticleAccess)particle;
		double x = access.jaymospowers$x(), y = access.jaymospowers$y(), z = access.jaymospowers$z();
		double vx = 0.0, vy = 0.0, vz = 0.0;
		for (int i = 0; i < count; i++) {
			int o = i * STRIDE;
			double cx = Mth.clamp(x, movers[o], movers[o + 3]);
			double cy = Mth.clamp(y, movers[o + 1], movers[o + 4]);
			double cz = Mth.clamp(z, movers[o + 2], movers[o + 5]);
			double dx = x - cx, dy = y - cy, dz = z - cz;
			double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (distance > NEAR) {
				continue;
			}
			double weight = 1.0 - distance / NEAR;
			double speed = movers[o + 9];
			if (distance < 1.0E-3) {
				// inside the body: out the way it's facing from the middle
				dx = x - (movers[o] + movers[o + 3]) * 0.5;
				dz = z - (movers[o + 2] + movers[o + 5]) * 0.5;
				dy = 0.0;
				distance = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
			}
			vx += (dx / distance * speed * ASIDE + movers[o + 6] * ALONG) * weight;
			vy += (dy / distance * speed * ASIDE + movers[o + 7] * ALONG) * weight;
			vz += (dz / distance * speed * ASIDE + movers[o + 8] * ALONG) * weight;
		}
		if (vx == 0.0 && vy == 0.0 && vz == 0.0) {
			return;
		}
		vx *= give;
		vy *= give;
		vz *= give;
		// shoved aside at once (particles that set their own speed each tick, like Kingdoms' fire plumes, still move),
		// and left drifting on with part of it
		particle.move(vx * SHOVE, vy * SHOVE, vz * SHOVE);
		double nx = access.jaymospowers$xd() + vx * (1.0 - SHOVE), ny = access.jaymospowers$yd() + vy * (1.0 - SHOVE), nz = access.jaymospowers$zd() + vz * (1.0 - SHOVE);
		double fast = Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (fast > FASTEST) {
			nx *= FASTEST / fast;
			ny *= FASTEST / fast;
			nz *= FASTEST / fast;
		}
		particle.setParticleSpeed(nx, ny, nz);
	}
}
