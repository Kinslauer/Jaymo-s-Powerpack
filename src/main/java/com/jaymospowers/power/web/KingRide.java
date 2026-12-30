package com.jaymospowers.power.web;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.reef.ReefLand;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reef King on the great drake's back (Andy's pick, 2026-12-29): once in a fight, when he's down to {@link #AT} of his health, he
 * calls it, and it carries him round the star. From up there he throws spears of the black, each where it's marked first, and now and
 * then the drake sweeps down over whoever's nearest. Hurt either of them enough ({@link #BREAKS}) and he's thrown off, and lies open.
 */
final class KingRide {
	// ---- tuning ----
	static final float AT = 0.66F;
	/** How much the two of them take before he comes off, and how long he rides at the most (ticks). */
	private static final float BREAKS = 110.0F;
	private static final int MOST = 760;
	/** Round the star: how far out, how high up from its middle; anywhere else, round his throne. How fast (blocks a tick). */
	private static final double ROUND = 54.0, UP = 10.0, ROUND_ELSEWHERE = 26.0, UP_ELSEWHERE = 17.0, SPEED = 0.9, SWEEP = 1.35;
	/** What he does up there: every so often (ticks) spears, this many, marked this long before they land; every third time, a sweep. */
	private static final int EVERY = 74, SPEARS = 4, MARKED = 26, SWEEPS = 46;
	private static final double SPEAR_WIDE = 2.4;
	private static final float SPEAR_DAMAGE = 12.0F, SWEEP_DAMAGE = 14.0F;

	@Nullable GreatDrake drake;
	float hurt;
	private int ticks, sweep;
	private final List<Vec3> marks = new ArrayList<>();

	/** He calls it and is up on it; false if it couldn't come. */
	boolean mount(ServerLevel level, Mob king, Vec3 throne) {
		Vec3 from = king.position().add(0.0, 16.0, 0.0);
		GreatDrake come = null;
		for (GreatDrake near : level.getEntities(ReefWorld.GREAT, near -> near.isAlive())) {
			come = near;
		}
		if (come == null) {
			come = ReefWorld.spawnGreat(level, from);
		} else {
			come.snapTo(from.x, from.y, from.z, come.getYRot(), 0.0F);
		}
		if (come == null || !king.startRiding(come, true, true)) {
			return false;
		}
		this.drake = come;
		this.ticks = 0;
		this.hurt = 0.0F;
		this.sweep = 0;
		come.bid(this.round(level, throne), SPEED);
		MagicFx.blast(level, from, 9.0F, ReefKing.BLACK);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0F, 0.5F);
		com.jaymospowers.core.Shakes.around(level, king.position(), 70.0, 1.2F);
		return true;
	}

	private Vec3 round(ServerLevel level, Vec3 throne) {
		boolean belly = ReefWorld.is(level) && ReefLand.belly(throne);
		double out = belly ? ROUND : ROUND_ELSEWHERE, turn = this.ticks * SPEED / out + 1.2;
		Vec3 middle = belly ? ReefLand.STAR.add(0.0, UP, 0.0) : throne.add(0.0, UP_ELSEWHERE, 0.0);
		return middle.add(Math.cos(turn) * out, 5.0 * Math.sin(this.ticks / 40.0), Math.sin(turn) * out);
	}

	/** One tick of it; false when he's off. */
	boolean tick(ServerLevel level, Mob king, Vec3 throne) {
		GreatDrake under = this.drake;
		this.ticks++;
		if (under == null || !under.isAlive() || king.getVehicle() != under || this.hurt >= BREAKS || this.ticks > MOST) {
			this.end(king);
			this.land(level, king, throne);
			return false;
		}
		ServerPlayer near = nearest(level, king);
		if (this.sweep > 0) {
			this.sweep--;
			under.strike(level, 7.5, SWEEP_DAMAGE);
			if (this.sweep == 0) {
				under.bid(this.round(level, throne), SPEED);
			}
		} else {
			under.bid(this.round(level, throne), SPEED);
		}
		int step = this.ticks % EVERY;
		if (near != null && step == 0) {
			if (this.ticks / EVERY % 3 == 0) {
				this.sweep = SWEEPS;
				under.again();
				under.bid(near.position().add(0.0, 2.5, 0.0), SWEEP);
				MagicFx.sigil(level, near.position().add(0.0, 0.1, 0.0), 6.0F, ReefKing.BONE_WHITE, 34);
				level.playSound(null, near.getX(), near.getY() + 8.0, near.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0F, 0.8F);
			} else {
				this.mark(level, near);
			}
		} else if (step == MARKED && !this.marks.isEmpty()) {
			this.throwSpears(level, king);
		}
		return true;
	}

	private void mark(ServerLevel level, ServerPlayer near) {
		this.marks.clear();
		for (int i = 0; i < SPEARS; i++) {
			// (one where they are, one where they're going, the rest about them)
			Vec3 lead = i == 0 ? Vec3.ZERO : i == 1 ? near.getDeltaMovement().multiply(20.0, 0.0, 20.0) : new Vec3(level.getRandom().nextDouble() * 14.0 - 7.0, 0.0, level.getRandom().nextDouble() * 14.0 - 7.0);
			Vec3 at = near.position().add(lead);
			this.marks.add(at);
			MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), (float) SPEAR_WIDE, ReefKing.BONE_WHITE, MARKED);
		}
		level.playSound(null, near.getX(), near.getY(), near.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.4F, 1.1F);
	}

	private void throwSpears(ServerLevel level, Mob king) {
		Vec3 hand = king.position().add(0.0, king.getBbHeight() * 0.7, 0.0);
		for (Vec3 at : this.marks) {
			MagicFx.shard(level, hand, at, 1.6F, ReefKing.BLACK, 10);
			MagicFx.beam(level, hand, at, 0.12F, ReefKing.BLACK, 6);
			MagicFx.blast(level, at.add(0.0, 0.3, 0.0), (float) SPEAR_WIDE, ReefKing.BLACK);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SPEAR_WIDE), e -> e.isAlive() && !ReefWorld.lives(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
				e.hurtServer(level, level.damageSources().mobAttack(king), SPEAR_DAMAGE);
			}
		}
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.HOSTILE, 3.0F, 0.5F);
		this.marks.clear();
	}

	private static @Nullable ServerPlayer nearest(ServerLevel level, Mob king) {
		ServerPlayer best = null;
		double bestD = 110.0 * 110.0;
		for (ServerPlayer player : level.players()) {
			double d = player.distanceToSqr(king);
			if (d < bestD && player.isAlive() && !player.isCreative() && !player.isSpectator() && !com.jaymospowers.core.wounds.Downed.isDowned(player)) {
				best = player;
				bestD = d;
			}
		}
		return best;
	}

	/** He's off it, and it's let go. */
	void end(Mob king) {
		if (this.drake != null) {
			if (king.getVehicle() == this.drake) {
				king.stopRiding();
			}
			this.drake.bid(null, 0.0);
			this.drake = null;
		}
		this.marks.clear();
	}

	/** Down he comes, near his throne: hard enough to split the ground. */
	private void land(ServerLevel level, Mob king, Vec3 throne) {
		Vec3 at = throne.add(0.0, 0.2, 9.0);
		king.teleportTo(at.x, at.y, at.z);
		king.setDeltaMovement(Vec3.ZERO);
		king.fallDistance = 0.0;
		MagicFx.blast(level, at, 7.0F, ReefKing.BLACK);
		MagicFx.shardBurst(level, at, 10, 5.0F, 1.0F, ReefKing.BLACK, 30);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 3.0F, 0.5F);
		com.jaymospowers.core.Shakes.around(level, at, 60.0, 1.4F);
	}
}
