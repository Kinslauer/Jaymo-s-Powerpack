package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Shakes;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-01, with a clip): "z fighters should be able to throw and catch the enemy mid air with a slam like shown".
 * A Z Fighter off the ground who grabs a foe that is off the ground too (the grapple's sneak and right click, bare-handed,
 * {@link ZFighterGrab#airCatch}: most often one he has just thrown up and leapt or flown after) doesn't hold it out: he catches
 * it and drives it straight down under him. The two plummet together until it meets the ground, where it is slammed in:
 * hurt by his fists and how far it was driven, a crater's worth of debris, dust and cracks ({@code Spectacle.impact}),
 * its blood thrown out, everyone close knocked back, and a mob floored limp (Kitchen). He lands on it unhurt.
 */
public final class ZFighterAirSlam {
	/** The dive: straight down this fast (blocks a tick), with this much of his look's lean carried forward. */
	static final double DIVE_SPEED = 1.5, DIVE_LEAN = 0.25;
	/** Longest a dive lasts (ticks) before it lands where it is. */
	static final int MAX_TICKS = 40;
	/** The foe is held this far under his feet (blocks) and this far ahead (plus half its width). */
	static final double HOLD_BELOW = 0.2, HOLD_AHEAD = 0.35;
	/** The slam's damage: his fists times this, plus this much per block it was driven down, up to this many times his fists. */
	static final float SLAM_SHARE = 1.2F, PER_BLOCK = 0.12F, MOST_SHARE = 3.0F;
	/** Everyone else this close to where it lands is thrown back this hard and hurt this share of the slam. */
	static final double SPLASH_RADIUS = 3.5, SPLASH_PUSH = 0.9;
	static final float SPLASH_SHARE = 0.25F;
	/** How big the crater's spectacle is (0 to 1), and the shake felt this far. */
	static final float SLAM_POWER = 1.0F;
	static final double SHAKE_RANGE = 24.0;
	/** The catch reaches this much further than a grab on the ground (he's lunging for it). */
	static final double CATCH_EXTRA = 1.5;

	private static final class Dive {
		final UUID foe;
		final long since;
		final double fromY;
		final boolean chaseFinisher;
		final int chases;

		Dive(UUID foe, long since, double fromY, boolean chaseFinisher, int chases) {
			this.foe = foe;
			this.since = since;
			this.fromY = fromY;
			this.chaseFinisher = chaseFinisher;
			this.chases = chases;
		}
	}

	private static final Map<UUID, Dive> DIVES = new HashMap<>();

	private ZFighterAirSlam() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterAirSlam::tick);
	}

	/** Whether a grab by {@code player} on {@code foe} is a catch in the air: both of them off the ground. */
	static boolean airborne(ServerPlayer player, LivingEntity foe) {
		return !player.onGround() && !foe.onGround() && !player.isInWater() && !foe.isInWater() && !player.onClimbable();
	}

	/** How far a catch in the air reaches: a grapple's, and a lunge more. */
	static double reach(LivingEntity foe) {
		return com.jaymospowers.combat.Seize.RANGE + CATCH_EXTRA + foe.getBbWidth() * 0.5;
	}

	public static boolean diving(ServerPlayer player) {
		return DIVES.containsKey(player.getUUID());
	}

	/** He catches {@code foe} in the air and dives with it. */
	static void start(ServerPlayer player, LivingEntity foe) {
		start(player, foe, false, 0);
	}

	/** He catches {@code foe} in the air and dives with it; when caught out of a combo chase, it finishes the combo harder. */
	static void start(ServerPlayer player, LivingEntity foe, boolean chaseFinisher, int chases) {
		ServerLevel level = player.level();
		ZFighterPower.Live live = ZFighterPower.live(player);
		if (live.flying) {
			ZFighterPower.endFlight(player, live);
		}
		DIVES.put(player.getUUID(), new Dive(foe.getUUID(), level.getGameTime(), foe.getY(), chaseFinisher, chases));
		ZFighterGrab.hold(foe, true);
		ZFighterGrab.lock(foe);
		ZFighterCombo.stop(player);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 at = foe.getBoundingBox().getCenter();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, chaseFinisher ? 0.55F : 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.9F, chaseFinisher ? 1.1F : 0.7F);
		level.sendParticles(ParticleTypes.CLOUD, true, false, at.x, at.y, at.z, 10, 0.4, 0.4, 0.4, 0.15);
		if (chaseFinisher) {
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y, at.z, 16, 0.35, 0.35, 0.35, 0.15);
		}
		Shakes.send(player, chaseFinisher ? 0.45F : 0.35F, at);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Dive>> it = DIVES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Dive> entry = it.next();
			Dive dive = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			LivingEntity foe = player != null && player.level().getEntity(dive.foe) instanceof LivingEntity living ? living : null;
			if (player == null || foe == null || !player.isAlive() || !foe.isAlive() || foe.level() != player.level() || player.isSpectator()) {
				it.remove();
				if (foe != null) {
					ZFighterGrab.hold(foe, false);
				}
				continue;
			}
			ServerLevel level = player.level();
			long ticks = level.getGameTime() - dive.since;
			boolean down = ticks > 1 && (foe.onGround() || player.onGround() || foe.verticalCollision && foe.getDeltaMovement().y <= 0.0
				|| solidBelow(level, foe));
			if (down || ticks > MAX_TICKS) {
				it.remove();
				ZFighterGrab.hold(foe, false);
				slam(level, player, foe, (float) Math.max(0.0, dive.fromY - foe.getY()), dive.chaseFinisher, dive.chases);
				continue;
			}
			Vec3 look = player.getLookAngle();
			Vec3 flat = new Vec3(look.x, 0.0, look.z);
			flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
			double diveSpeed = dive.chaseFinisher ? DIVE_SPEED * 1.2 : DIVE_SPEED;
			// he drives down; the foe goes first, under his feet
			player.setDeltaMovement(flat.x * DIVE_LEAN, -diveSpeed, flat.z * DIVE_LEAN);
			player.syncVelocity = true;
			player.resetFallDistance();
			Vec3 under = player.position().add(flat.scale(HOLD_AHEAD + foe.getBbWidth() * 0.5)).add(0.0, -HOLD_BELOW - foe.getBbHeight(), 0.0);
			if (foe instanceof ServerPlayer) {
				Vec3 v = under.subtract(foe.position());
				foe.setDeltaMovement(v.x, Math.min(v.y, -diveSpeed), v.z);
				foe.syncVelocity = true;
			} else {
				foe.setPos(under.x, under.y, under.z);
				foe.setDeltaMovement(0.0, -diveSpeed, 0.0);
			}
			foe.syncVelocity = true;
			foe.needsSync = true;
			foe.resetFallDistance();
			if (foe instanceof Mob mob) {
				mob.getNavigation().stop();
				mob.setTarget(null);
			}
			// a streak of wind behind them both
			level.sendParticles(ParticleTypes.CLOUD, true, false, player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.2, 0.4, 0.2, 0.0);
			if (dive.chaseFinisher) {
				level.sendParticles(ZFighterPower.dust(ZFighterPower.live(player)), true, false, player.getX(), player.getY() + 0.8, player.getZ(), 3, 0.25, 0.35, 0.25, 0.04);
			}
			com.jaymospowers.core.brawl.Spectacle.trail(level, foe);
		}
	}

	/** Whether the ground is within this tick's fall under {@code foe}. */
	private static boolean solidBelow(ServerLevel level, LivingEntity foe) {
		AABB box = foe.getBoundingBox();
		return !level.noCollision(foe, box.move(0.0, -DIVE_SPEED, 0.0));
	}

	/** It hits the ground under him, driven {@code blocks} down. */
	private static void slam(ServerLevel level, ServerPlayer player, LivingEntity foe, float blocks, boolean chaseFinisher, int chases) {
		com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.slam", 1);
		Vec3 at = foe.position();
		float fists = (float) ZFighterTraining.strikeFists(player);
		float share = SLAM_SHARE + blocks * PER_BLOCK;
		if (chaseFinisher) {
			share *= 1.25F + 0.15F * chases;
		}
		float damage = fists * Math.min(chaseFinisher ? MOST_SHARE * 1.35F : MOST_SHARE, share);
		BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), true, false, at.x, at.y, at.z, 70, 0.9, 0.4, 0.9, 0.25);
			level.playSound(null, at.x, at.y, at.z, ground.getSoundType().getBreakSound(), SoundSource.PLAYERS, 1.5F, 0.5F);
		}
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.x, at.y + 0.3, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		if (chaseFinisher) {
			ZFighterPower.Live live = ZFighterPower.live(player);
			level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y + 0.4, at.z, 24, 0.6, 0.4, 0.6, 0.25);
			ZFighterSenses.impactFrame(level, at);
			com.jaymospowers.combat.Flourish.add(player, 18 + chases * 6);
			live.ki = Math.min(ZFighterPower.maxKi(player), live.ki + 8.0F);
			com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.finisher", 1);
		}
		for (int i = 0; i < ZFighterImpact.RING_PUFFS * 2; i++) {
			double angle = Math.PI * i / ZFighterImpact.RING_PUFFS;
			level.sendParticles(ParticleTypes.CLOUD, true, false, at.x + Math.cos(angle) * 0.6, at.y + 0.15, at.z + Math.sin(angle) * 0.6, 0,
				Math.cos(angle), 0.02, Math.sin(angle), ZFighterImpact.RING_SPEED * 1.6);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.2F, 0.8F);
		Shakes.around(level, at, SHAKE_RANGE, 1.0F);
		com.jaymospowers.core.brawl.Spectacle.impact(level, at, SLAM_POWER);
		com.jaymospowers.core.brawl.SoftBreak.plow(level, foe.getBoundingBox().inflate(1.2, 0.2, 1.2).move(0.0, -0.6, 0.0), player);
		DamageSource source = level.damageSources().playerAttack(player);
		foe.setInvulnerableTime(0);
		foe.hurtServer(level, source, damage);
		// its blood bursts out round it
		BladeBlood.blunt(foe, Math.max(damage, 8.0F));
		ZFighterPoise.wear(foe, ZFighterGrab.THROW_POISE * 2.0F);
		if (foe instanceof Mob mob && mob.isAlive()) {
			com.jaymospowers.power.web.KitchenCompat.floorMob(mob, player.position());
		}
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SPLASH_RADIUS, 1.5, SPLASH_RADIUS),
			e -> e != player && e != foe && e.isAlive() && !e.isSpectator())) {
			Vec3 away = near.position().subtract(at);
			double d = away.length();
			away = d < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : away.scale(1.0 / d);
			double push = SPLASH_PUSH * (1.0 - d / (SPLASH_RADIUS + 1.0));
			near.push(away.x * push, 0.35 + push * 0.3, away.z * push);
			near.syncVelocity = true;
			near.hurtServer(level, source, damage * SPLASH_SHARE);
		}
		// he lands on it, unhurt, with a small bounce
		player.resetFallDistance();
		player.setDeltaMovement(0.0, 0.25, 0.0);
		player.syncVelocity = true;
	}
}
