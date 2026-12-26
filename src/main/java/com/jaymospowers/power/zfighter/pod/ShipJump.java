package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A ship's jump (Andy's picks, 2026-12-26): point the nose at the course and hold the jump key while the drive winds up
 * ({@link #WIND_UP}) and locks on, then it leaps, and comes out off the world's face ({@link #OUT_ROOM}). A world or a rock on the
 * line stops it, and so does letting go. It burns {@link #FUEL}.
 * <ul>
 * <li><b>Together</b>: with another ship near ({@link #TOGETHER}) already winding up, holding the key goes along with it, wherever
 * your own nose points, and both come out as far apart as they were.</li>
 * <li><b>Snared</b>: a raider band on your way may pull you out halfway ({@link #SNARE}). Keep the nose on the ring that drifts
 * about the view till you break free and leap on, or brake (or lose the ring too long) and drop out among rocks with them
 * round you.</li>
 * </ul>
 * One for each {@link PodSpace}, which hands its tick over while the ship leaps or is held ({@link #tick}).
 */
final class ShipJump {
	/** The wind-up, the leap and the wait before the next wind-up (ticks), and the fuel a jump burns. */
	static final int WIND_UP = 80, LEAP = 34, COOL = 60;
	static final double FUEL = 1.0;
	/** How near the nose must be to the course to lock on (cosine), and how long the lock holds a slip (a wind-up lost a tick, of the whole). */
	static final double LOCK_COS = 0.9925, SLIP = 1.0 / 30.0;
	/** The least way to jump, how far off a world's face it comes out, and how wide a clear line it needs past a rock's edge (blocks). */
	static final double LEAST = 500.0, OUT_ROOM = 170.0, LINE = 6.0;
	/** How near another ship must be to go along with it (blocks). */
	static final double TOGETHER = 160.0;
	/** The odds a band on your way snares a jump (whoever goes along is caught too), and how many are in the least of them. */
	static final float SNARE = 0.4F;
	static final int LEAST_BAND = 2;
	/** Held in a snare: how near the nose must keep to the ring (cosine), how fast you win free or lose (of the whole, a tick), how fast the ring drifts (radians a tick), how far off it is shown (blocks). */
	static final double RING_COS = 0.98, WIN = 1.0 / 150.0, LOSE = 1.0 / 190.0, DRIFT = 0.012, RING_OFF = 150.0;

	private enum Stage {
		IDLE, WINDING, LEAPING, SNARED
	}

	/** Every ship out in deep space now, by its pilot, and the server tick it last flew. */
	private static final Map<UUID, ShipJump> OUT = new HashMap<>();

	private final PodSpace ship;
	private final RandomSource random;
	private Stage stage = Stage.IDLE;
	private int lastTick, ticks, cool, snareAt = -1, nextTold;
	private double charge, hold;
	private Vec3 exit = Vec3.ZERO, ring = Vec3.ZERO, drift = Vec3.ZERO;
	/** The ship gone along with. */
	private @Nullable ShipJump lead;
	/** Where this ship was from the one it goes along with as that one leapt. */
	private Vec3 apart = Vec3.ZERO;

	ShipJump(PodSpace ship, RandomSource random) {
		this.ship = ship;
		this.random = random;
	}

	/** How far wound up it is, 0 to 1. */
	double charge() {
		return this.charge;
	}

	boolean leaping() {
		return this.stage == Stage.LEAPING;
	}

	boolean snared() {
		return this.stage == Stage.SNARED;
	}

	/** In a snare: where the ring to keep the nose on is, and how near you are to winning free (0 to 1). */
	Vec3 ring() {
		return this.ship.shipPos().add(this.ring.scale(RING_OFF));
	}

	double hold() {
		return this.hold;
	}

	/** One tick, the jump key held or not and the brakes on or not: true while the leap or a snare has the ship, and it doesn't fly itself. */
	boolean tick(ServerPlayer player, ServerLevel level, boolean key, boolean brake) {
		int now = level.getServer().getTickCount();
		this.lastTick = now;
		OUT.put(player.getUUID(), this);
		if (now % 100 == 0) {
			OUT.values().removeIf(other -> now - other.lastTick > 100);
		}
		return switch (this.stage) {
			case IDLE, WINDING -> {
				wind(player, level, key, now);
				yield this.stage == Stage.LEAPING;
			}
			case LEAPING -> {
				leap(player, level);
				yield true;
			}
			case SNARED -> {
				held(player, level, brake);
				yield this.stage != Stage.IDLE;
			}
		};
	}

	// ---------------------------------------------------------------- winding up

	private void wind(ServerPlayer player, ServerLevel level, boolean key, int now) {
		if (this.cool > 0) {
			this.cool--;
		}
		ShipJump near = this.lead != null ? this.lead : windingNear(now);
		if (near != null && !key && this.nextTold <= now) {
			this.nextTold = now + 100;
			this.ship.notice(PodSpace.N_TOGETHER, 0);
		}
		if (!key || this.cool > 0) {
			this.stage = Stage.IDLE;
			this.lead = null;
			this.charge = Math.max(0.0, this.charge - SLIP);
			return;
		}
		boolean free = player.isCreative();
		if (!free && this.ship.fuel() < FUEL) {
			tell(now, PodSpace.N_JUMP_FUEL);
			this.charge = 0.0;
			return;
		}
		if (near != null) {
			along(player, level, near, now);
			return;
		}
		Vec3 to = this.ship.ahead().subtract(this.ship.shipPos());
		double far = this.ship.toWorldAhead();
		int why = far < LEAST ? PodSpace.N_JUMP_NEAR : to.normalize().dot(this.ship.forward()) < LOCK_COS ? PodSpace.N_JUMP_AIM
			: this.ship.blocked(to.normalize(), to.length(), LINE) ? PodSpace.N_JUMP_BLOCKED : 0;
		if (why != 0) {
			tell(now, why);
			this.stage = Stage.IDLE;
			this.charge = Math.max(0.0, this.charge - SLIP);
			return;
		}
		this.stage = Stage.WINDING;
		this.charge = Math.min(1.0, this.charge + 1.0 / WIND_UP);
		if (this.charge >= 1.0) {
			Vec3 back = to.normalize().scale(-1.0);
			Vec3 out = this.ship.ahead().add(back.scale(SpaceFlight.size(this.ship.course()) + OUT_ROOM));
			go(player, level, out, this.ship.snareBand() > 0 && this.random.nextFloat() < SNARE);
		}
	}

	/** Goes along with {@code near}: wound up as it is, and away as it goes. */
	private void along(ServerPlayer player, ServerLevel level, ShipJump near, int now) {
		if (near.stage == Stage.WINDING && now - near.lastTick <= 5) {
			this.lead = near;
			this.stage = Stage.WINDING;
			this.charge = near.charge;
			this.apart = this.ship.shipPos().subtract(near.ship.shipPos());
			this.ship.follow(near.ship.course());
		} else if (near.stage == Stage.LEAPING && this.stage == Stage.WINDING) {
			go(player, level, near.exit.add(this.apart), near.snareAt >= 0);
		} else {
			this.lead = null;
			this.stage = Stage.IDLE;
		}
	}

	/** The nearest other ship close by that is winding up a jump of its own, or null. */
	private @Nullable ShipJump windingNear(int now) {
		ShipJump found = null;
		double best = TOGETHER;
		for (ShipJump other : OUT.values()) {
			if (other == this || other.stage != Stage.WINDING || other.lead != null || now - other.lastTick > 5) {
				continue;
			}
			double off = other.ship.shipPos().distanceTo(this.ship.shipPos());
			if (off < best && (this.stage != Stage.WINDING || other.charge > this.charge)) {
				found = other;
				best = off;
			}
		}
		return found;
	}

	private void tell(int now, int what) {
		if (this.nextTold <= now) {
			this.nextTold = now + 50;
			this.ship.notice(what, this.ship.course() + 1);
		}
	}

	// ---------------------------------------------------------------- the leap

	private void go(ServerPlayer player, ServerLevel level, Vec3 out, boolean snare) {
		this.stage = Stage.LEAPING;
		this.ticks = 0;
		this.charge = 1.0;
		this.exit = out;
		this.snareAt = snare ? LEAP / 2 : -1;
		if (!player.isCreative()) {
			this.ship.burn(FUEL);
		}
		ready(level, snare ? middle() : out);
		Vec3 at = this.ship.shipPos();
		level.playSound(null, at.x, at.y, at.z, ShipSounds.LEAP, SoundSource.PLAYERS, 2.4F, 1.0F);
		MagicFx.ring(level, at.add(this.ship.forward().scale(6.0)), this.ship.forward(), 9.0F, PodSpace.CANNON_RGB, 16);
		Shakes.send(player, 1.4F, at.subtract(this.ship.forward().scale(5.0)));
	}

	/** The chunks round {@code at} kept ready for the ship to come out in. */
	private static void ready(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 2);
	}

	/** Halfway there, where a snare holds it. */
	private Vec3 middle() {
		return this.ship.shipPos().lerp(this.exit, 0.5);
	}

	private void leap(ServerPlayer player, ServerLevel level) {
		this.ticks++;
		if (this.ticks == this.snareAt) {
			snare(player, level);
			return;
		}
		if (this.ticks < LEAP) {
			return;
		}
		Vec3 way = this.exit.subtract(this.ship.shipPos()).normalize();
		this.ship.put(this.exit, way.scale(PodFlight.CRUISE));
		this.stage = Stage.IDLE;
		this.charge = 0.0;
		this.cool = COOL;
		this.lead = null;
		this.ship.notice(PodSpace.N_JUMPED, this.ship.course() + 1);
		level.playSound(null, this.exit.x, this.exit.y, this.exit.z, ShipSounds.LIGHT, SoundSource.PLAYERS, 1.6F, 0.6F);
		MagicFx.ring(level, this.exit, way, 7.0F, PodSpace.CANNON_RGB, 14);
		Shakes.send(player, 0.8F, this.exit.add(way.scale(5.0)));
	}

	// ---------------------------------------------------------------- the snare

	private void snare(ServerPlayer player, ServerLevel level) {
		Vec3 at = middle();
		this.ship.put(at, Vec3.ZERO);
		this.ship.byHand();
		this.stage = Stage.SNARED;
		this.snareAt = -1;
		this.hold = 0.4;
		// the ring starts a little off the nose, and wanders
		Vec3 nose = this.ship.forward();
		this.ring = nose.add(stray(0.35)).normalize();
		this.drift = stray(1.0).normalize();
		this.ship.notice(PodSpace.N_SNARED, 0);
		level.playSound(null, at.x, at.y, at.z, ShipSounds.SNARE, SoundSource.HOSTILE, 2.0F, 1.0F);
		Shakes.send(player, 1.6F, 24, at.add(nose.scale(5.0)));
	}

	private Vec3 stray(double much) {
		return new Vec3((this.random.nextDouble() - 0.5) * 2.0 * much, (this.random.nextDouble() - 0.5) * much, (this.random.nextDouble() - 0.5) * 2.0 * much);
	}

	private void held(ServerPlayer player, ServerLevel level, boolean brake) {
		this.ticks++;
		if (this.ticks % 25 == 0) {
			this.drift = stray(1.0).normalize();
		}
		Vec3 wander = this.ring.add(this.drift.scale(DRIFT)).normalize();
		// (never so steep that the nose can't follow)
		this.ring = new Vec3(wander.x, Mth.clamp(wander.y, -0.8, 0.8), wander.z).normalize();
		boolean on = this.ring.dot(this.ship.forward()) >= RING_COS;
		this.hold = Mth.clamp(this.hold + (on ? WIN : -LOSE), 0.0, 1.0);
		if (this.ticks % 12 == 0) {
			Shakes.send(player, 0.35F, this.ship.shipPos().add(this.ring.scale(-6.0)));
		}
		if (this.hold >= 1.0) {
			// torn free: on with the leap
			this.stage = Stage.LEAPING;
			this.ticks = LEAP / 2;
			ready(level, this.exit);
			this.ship.notice(PodSpace.N_FREE, 0);
			Vec3 at = this.ship.shipPos();
			level.playSound(null, at.x, at.y, at.z, ShipSounds.LEAP, SoundSource.PLAYERS, 2.0F, 1.2F);
			return;
		}
		if (brake || this.hold <= 0.0) {
			this.stage = Stage.IDLE;
			this.charge = 0.0;
			this.cool = COOL * 2;
			this.lead = null;
			this.ship.ambush(player, LEAST_BAND, brake);
			Shakes.send(player, brake ? 0.8F : 1.6F, this.ship.shipPos());
		}
	}
}
