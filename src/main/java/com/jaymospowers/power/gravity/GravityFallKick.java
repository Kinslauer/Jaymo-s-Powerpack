package com.jaymospowers.power.gravity;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Tripped;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Power parity 4 (Andy's picks, 2026-12-09), "Fall toward the foe": V tapped while locked onto a foe
 * ({@link LockOn#target}) turns your "down" toward it for a moment instead of toggling Weightless. You fall at it feet
 * first, gathering speed the way the sideways falls do ({@link GravitySideFall}), and land a heavy kick on arrival: a
 * person-sized foe is knocked flat ({@link Tripped#knockDown}), anything else staggered. The kick hits harder the
 * further you fell ({@link #damage}). You take no fall damage from it. Not locked on, a V tap is Weightless as before;
 * holding V still rides the earthboard.
 */
public final class GravityFallKick {
	/** How far the foe may be (blocks). */
	static final double RANGE = 16.0;
	/** The fall's first speed, how fast it gathers (blocks/tick²), its top speed, and the most ticks it runs. */
	static final double START_SPEED = 0.4, ACCEL = 0.12, MAX_SPEED = 2.2;
	static final int MOST_TICKS = 30;
	/** The kick lands this close to the foe (blocks between the two boxes). */
	static final double HIT_REACH = 0.8;
	/** The kick's damage: the least, one more for every {@code BLOCKS_PER_POINT} fallen, and the most. */
	static final float LEAST = 5.0F, MOST = 12.0F;
	static final double BLOCKS_PER_POINT = 2.0;
	/** How long a person-sized foe lies flat (ticks), and the wait before another fall-kick. */
	static final int DOWN_TICKS = 40, COOLDOWN = 80;

	/** On a player: falling feet first at a foe right now (everyone sees the kick). */
	public static final AttachmentType<Boolean> KICKING = AttachmentRegistry.create(JaymosPowers.id("gravity_fall_kick"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final class Run {
		final int target;
		final long until;
		double speed = START_SPEED, fallen;

		Run(int target, long until) {
			this.target = target;
			this.until = until;
		}
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	private static final Map<UUID, Long> READY_AT = new HashMap<>();

	private GravityFallKick() {
	}

	/** V tapped: true if a locked-on foe in reach was there to fall at (Weightless stays as it was). */
	static boolean start(ServerPlayer player) {
		LivingEntity foe = LockOn.target(player);
		ServerLevel level = player.level();
		if (foe == null || !foe.isAlive() || foe == player || RUNS.containsKey(player.getUUID())
			|| level.getGameTime() < READY_AT.getOrDefault(player.getUUID(), 0L) || player.isPassenger() || player.isInWater()) {
			return false;
		}
		if (foe instanceof TamableAnimal pet && pet.isOwnedBy(player) || foe instanceof Player other && !player.canHarmPlayer(other)
			|| player.distanceTo(foe) > RANGE || !player.hasLineOfSight(foe)) {
			return false;
		}
		RUNS.put(player.getUUID(), new Run(foe.getId(), level.getGameTime() + MOST_TICKS));
		READY_AT.put(player.getUUID(), level.getGameTime() + COOLDOWN);
		player.setAttached(KICKING, true);
		com.jaymospowers.compat.ComboClashCompat.giveWay(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.3F, 2.0F);
		level.sendParticles(MagicFx.VOID, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.5, 0.3, 0.1);
		return true;
	}

	/** From Gravity's player tick: the fall goes on toward the foe, and the kick lands on arrival. */
	static void tick(ServerPlayer player) {
		Run run = RUNS.get(player.getUUID());
		if (run == null) {
			return;
		}
		ServerLevel level = player.level();
		player.resetFallDistance();
		if (!player.isAlive() || player.isSpectator() || player.isInWater() || level.getGameTime() > run.until
			|| !(level.getEntity(run.target) instanceof LivingEntity foe) || !foe.isAlive()) {
			stop(player);
			return;
		}
		Vec3 me = player.getBoundingBox().getCenter();
		Vec3 to = foe.getBoundingBox().getCenter().subtract(me);
		double gap = to.length() - (player.getBbWidth() + foe.getBbWidth()) * 0.5;
		if (gap <= HIT_REACH) {
			kick(level, player, foe, run, to);
			return;
		}
		if (run.fallen > 2.0 && player.horizontalCollision) {
			// a wall in the way: the fall ends on it
			BlockPos wall = BlockPos.containing(me.add(to.normalize().scale(player.getBbWidth() * 0.5 + 0.4)));
			com.jaymospowers.core.Debris.puff(level, wall, level.getBlockState(wall), 1.0F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.8F, 0.9F);
			stop(player);
			return;
		}
		run.speed = Math.min(MAX_SPEED, run.speed + ACCEL);
		double step = Math.min(run.speed, Math.max(0.1, gap - HIT_REACH * 0.5));
		Vec3 motion = to.normalize().scale(step);
		run.fallen += step;
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
		if (player.tickCount % 2 == 0) {
			level.sendParticles(MagicFx.VOID, player.getX(), player.getY() + 0.9, player.getZ(), 3, 0.25, 0.4, 0.25, 0.02);
		}
	}

	/** The kick's damage after falling {@code fallen} blocks. */
	static float damage(double fallen) {
		return (float)Math.min(MOST, LEAST + Math.floor(fallen / BLOCKS_PER_POINT));
	}

	private static void kick(ServerLevel level, ServerPlayer player, LivingEntity foe, Run run, Vec3 to) {
		stop(player);
		Vec3 stop = to.normalize().scale(-0.2).add(0.0, 0.2, 0.0);
		player.setDeltaMovement(stop);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), stop));
		foe.setInvulnerableTime(0);
		foe.hurtServer(level, player.damageSources().playerAttack(player), damage(run.fallen));
		GravityPower.touch(foe, player);
		if (foe.isAlive() && !Tripped.knockDown(foe, DOWN_TICKS)) {
			com.jaymospowers.combat.Stagger.stagger(level, foe, player, player.position(), 1.0F, 0);
		}
		Vec3 at = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
		level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, run.speed > 1.2 ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND,
			SoundSource.PLAYERS, 0.9F, 0.9F);
		com.jaymospowers.core.Shakes.send(player, 0.5F, at);
	}

	/** Whether {@code player} is falling at a foe just now. */
	static boolean kicking(ServerPlayer player) {
		return RUNS.containsKey(player.getUUID());
	}

	static void stop(ServerPlayer player) {
		RUNS.remove(player.getUUID());
		if (player.getAttached(KICKING) != null) {
			player.removeAttached(KICKING);
		}
	}

	static void forget(ServerPlayer player) {
		stop(player);
		READY_AT.remove(player.getUUID());
	}

	static void clear() {
		RUNS.clear();
		READY_AT.clear();
	}
}
