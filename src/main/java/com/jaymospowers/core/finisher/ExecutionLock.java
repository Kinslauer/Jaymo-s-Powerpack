package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Wrestle;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.web.KitchenCompat;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-02): "Executions should lock in the same way grabs do, if they manage to move you hit the ground and they
 * are spared, but the input is definite enough that it doesnt need the buffer loading bar anymore. We will experiment
 * with it. Same for stealth kills and takedowns."
 * <p>
 * Every execution (a player's finisher, a stealth kill, Quiet Word's choke, a hit streak's quick kill, a drop attack, the
 * symbiote's and a Z Fighter's, and a mob's execution of a downed player) begins at once on the press and locks both
 * sides in, as the grapple ({@code combat.Seize}) does: the executioner is committed (letting go of attack no longer calls
 * it off) and the one being executed can't get up or roll over out of it. Until the killing blow the lock can break:
 * <ul>
 * <li>The executioner is <b>moved</b>: shoved more than {@link #MOVED} blocks (flat) from where it began, by a blow, a
 * blast, anything.</li>
 * <li>A player being executed <b>struggles</b> free: mashing Sneak, as out of a grapple, {@link #STRUGGLE_PRESSES} presses
 * (and {@link #STRUGGLE_PER_BULK} more for each brawn the executioner has over theirs, at most {@link #STRUGGLE_MOST}).</li>
 * <li>A mob taken on its feet (a stealth kill, a quick kill) <b>heaves</b>: every {@link #HEAVE_EVERY} ticks a chance
 * ({@link #HEAVE_BASE}, and {@link #HEAVE_PER_BULK} for each brawn its bulk has over yours) that it throws you off.
 * Kingdoms' Quick Work cuts it for stealth kills ({@link #QUICK_WORK_HEAVE}). A downed mob doesn't.</li>
 * </ul>
 * Broken, the executioner hits the ground (a player knocked limp into Kitchen's ragdoll, a mob floored) and the one
 * being executed is spared. Every number here is a first guess for Andy to play with.
 */
public final class ExecutionLock {
	// ---- tuning (Andy: "we will experiment with it") ----
	/** How far (blocks, flat) the executioner may be pushed from where it began before the lock breaks. */
	public static final double MOVED = 0.6;
	/** A player's struggle: presses to break free, more for each brawn the executioner has over theirs, and the most it asks. */
	public static final int STRUGGLE_PRESSES = 8, STRUGGLE_PER_BULK = 3, STRUGGLE_MOST = 20;
	/** Presses closer than this (ticks) count once; one is lost for every {@code STRUGGLE_FADE} ticks without one. */
	public static final int STRUGGLE_GAP = 3, STRUGGLE_FADE = 20;
	/** A mob taken on its feet heaves this often (ticks), with this chance, and this much more for each brawn over yours. */
	public static final int HEAVE_EVERY = 10;
	public static final float HEAVE_BASE = 0.04F, HEAVE_PER_BULK = 0.15F;
	/** The heave's share at each rank of Kingdoms' Quick Work, for a stealth kill: none, one, two. */
	public static final float[] QUICK_WORK_HEAVE = {1.0F, 0.5F, 0.0F};
	/** Thrown off: how hard the executioner is flung back from the body (blocks a tick), and up. */
	public static final double FALL_PUSH = 0.35, FALL_LIFT = 0.2;
	/** A floored mob executioner lies stunned this long (ticks), with or without Kitchen's ragdoll. */
	public static final int MOB_FLOORED_STUN = 40;

	// ---- the throw-off (Andy, 2026-12-17: "there should be a readable animation when players or npcs throw off an
	// execution"; his picks: a kick from a person, a shove from anything else, the executioner staggering back a step or
	// two before it falls, the film holding on it, and the one who threw it off up to a knee and on their feet if they can)
	/** The executioner staggers back this long (ticks) before it goes down, at this pace (blocks a tick). */
	public static final int STAGGER_TICKS = 8;
	public static final double STAGGER_PUSH = 0.22;
	/** The kick lands at this tick of the throw-off ({@code ThrowOffPose}: drawn in, then the snap); the knee comes after it. */
	public static final int KICK_LANDS = 6, KNEEL_AFTER = 18;
	/** A player being executed who throws it off: their film holds on the kick this long (ticks). */
	public static final int THROW_FILM_TICKS = 34;

	/** On the one who threw an execution off: the game time they did. Synced to everyone (who draw the kick or shove); not saved. */
	public static final AttachmentType<Long> THREW_OFF = AttachmentRegistry.create(JaymosPowers.id("threw_off_execution"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** What follows a throw-off a few ticks on: the executioner going down, the one who threw it off getting up. */
	private record Later(ServerLevel level, long at, Runnable what) {
	}

	private static final java.util.List<Later> LATER = new java.util.ArrayList<>();

	/** On the one being executed, synced (their client turns Sneak into struggling): the executioner's entity id. */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(JaymosPowers.id("execution_held"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client to server: a player being executed pressed Sneak, a heave against the lock. */
	public record Struggle() implements CustomPacketPayload {
		public static final Type<Struggle> TYPE = new Type<>(JaymosPowers.id("execution_struggle"));
		public static final StreamCodec<ByteBuf, Struggle> CODEC = StreamCodec.unit(new Struggle());

		@Override
		public Type<Struggle> type() {
			return TYPE;
		}
	}

	/** One lock: who holds whom, where the executioner began, its heave share, and the struggle so far. */
	private static final class Lock {
		final LivingEntity executioner;
		final LivingEntity victim;
		final Vec3 anchor;
		final float heave;
		final long since;
		final int need;
		int presses;
		long lastPress;

		Lock(LivingEntity executioner, LivingEntity victim, float heave, long since) {
			this.executioner = executioner;
			this.victim = victim;
			this.anchor = executioner.position();
			this.heave = heave;
			this.since = since;
			this.lastPress = since;
			this.need = Math.min(STRUGGLE_MOST, STRUGGLE_PRESSES + STRUGGLE_PER_BULK * Math.max(0, strength(executioner) - strength(victim)));
		}
	}

	/** Victim UUID to its lock. */
	private static final Map<UUID, Lock> LOCKS = new HashMap<>();

	private ExecutionLock() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Struggle.TYPE, Struggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Struggle.TYPE, (payload, ctx) -> struggled(ctx.player()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOCKS.clear();
			LATER.clear();
		});
		// a victim who logs out mid-execution: the executioner can't find them to release them, so the lock (holding both
		// entities) would sit here until the server stops
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
			LOCKS.remove(handler.player.getUUID()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (LATER.isEmpty()) {
				return;
			}
			for (java.util.Iterator<Later> it = new java.util.ArrayList<>(LATER).iterator(); it.hasNext();) {
				Later later = it.next();
				if (later.level.getGameTime() >= later.at) {
					LATER.remove(later);
					later.what.run();
				}
			}
		});
	}

	/**
	 * {@code executioner} has begun on {@code victim}: both are locked in from here. {@code heave}: the share of a standing
	 * mob's chance to throw the executioner off (0: it never does, as while questioned).
	 */
	public static void lock(LivingEntity executioner, LivingEntity victim, float heave) {
		LOCKS.put(victim.getUUID(), new Lock(executioner, victim, heave, victim.level().getGameTime()));
		victim.setAttached(HELD, executioner.getId());
	}

	/** It's over (the kill, or spared): {@code victim} is free of the lock. */
	public static void release(LivingEntity victim) {
		LOCKS.remove(victim.getUUID());
		victim.removeAttached(HELD);
	}

	/** Either side: whether {@code victim} is locked under an execution just now (no getting up, no rolling over). */
	public static boolean locked(Entity victim) {
		return victim.hasAttached(HELD);
	}

	/**
	 * Asked each tick before the killing blow by whoever plays the execution: whether the lock on {@code victim} has
	 * broken (the executioner moved, a player struggled free, a mob heaved). Draws a player's struggle bar while it holds.
	 * When it breaks, the owner ends the execution (sparing them) and then calls {@link #throwOff}.
	 */
	public static boolean broken(ServerLevel level, LivingEntity victim) {
		return broken(level, victim, false);
	}

	/** As above; {@code roams}: the move carries the executioner about, so being off its spot breaks nothing. */
	public static boolean broken(ServerLevel level, LivingEntity victim, boolean roams) {
		Lock lock = LOCKS.get(victim.getUUID());
		if (lock == null) {
			return false;
		}
		LivingEntity executioner = lock.executioner;
		double dx = executioner.getX() - lock.anchor.x, dz = executioner.getZ() - lock.anchor.z;
		if (!roams && dx * dx + dz * dz > MOVED * MOVED) {
			return true;
		}
		long now = level.getGameTime();
		if (victim instanceof ServerPlayer held) {
			if (lock.presses >= lock.need) {
				return true;
			}
			if (lock.presses > 0 && now - lock.lastPress > STRUGGLE_FADE && (now - lock.lastPress) % STRUGGLE_FADE == 0) {
				lock.presses--;
			}
			// (Andy, 2026-12-08: "no more progress bars": the body shows it, no bar)
			return false;
		}
		if (lock.heave > 0.0F && victim instanceof Mob mob && executioner instanceof Player && !Downed.isDowned(mob)
			&& now > lock.since && (now - lock.since) % HEAVE_EVERY == 0) {
			float chance = (HEAVE_BASE + HEAVE_PER_BULK * Math.max(0, strength(mob) - strength(executioner))) * lock.heave;
			return level.getRandom().nextFloat() < chance;
		}
		return false;
	}

	/**
	 * The lock broke: {@code executioner} hits the ground, flung back off {@code victim} (a player limp in Kitchen's
	 * ragdoll, a mob floored and stunned), and both hear it. {@code victim} is spared (the owner has already ended it).
	 */
	public static void throwOff(ServerLevel level, LivingEntity executioner, LivingEntity victim) {
		release(victim);
		long now = level.getGameTime();
		Vec3 away = executioner.position().subtract(victim.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? executioner.getLookAngle().horizontal().scale(-1.0) : away.normalize();
		final Vec3 back = away;
		// the one underneath kicks or shoves it off (drawn by everyone: ThrowOffPose)
		victim.setAttached(THREW_OFF, now);
		if (executioner instanceof Mob mob) {
			// (nothing more from it till it's been down and up again)
			Wrestle.stun(mob, KICK_LANDS + STAGGER_TICKS + MOB_FLOORED_STUN);
		}
		if (executioner instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.execution.thrown_off", victim.getDisplayName())
				.withStyle(ChatFormatting.GRAY));
		}
		if (victim instanceof ServerPlayer held) {
			held.sendOverlayMessage(Component.translatable("message.jaymospowers.execution.broke_free", executioner.getDisplayName())
				.withStyle(ChatFormatting.GOLD));
			if (held != executioner) {
				// (Andy's pick) the film holds on the two of them to show the kick, then ends
				com.jaymospowers.core.UltimateFilm.play(held, com.jaymospowers.core.UltimateFilm.PROFILE, THROW_FILM_TICKS,
					executioner.position().add(victim.position()).scale(0.5), executioner, 0.0);
			}
		}
		LATER.add(new Later(level, now + KICK_LANDS, () -> landed(level, executioner, victim, back)));
		LATER.add(new Later(level, now + KICK_LANDS + STAGGER_TICKS, () -> fall(level, executioner, back)));
		LATER.add(new Later(level, now + KNEEL_AFTER, () -> up(level, victim)));
	}

	/** The kick (or shove) lands: a thud, and the executioner staggered back off them, still on its feet. */
	private static void landed(ServerLevel level, LivingEntity executioner, LivingEntity victim, Vec3 away) {
		if (executioner.isRemoved() || !executioner.isAlive()) {
			return;
		}
		level.playSound(null, executioner.getX(), executioner.getY(), executioner.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, executioner.getX(), executioner.getY(), executioner.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.6F);
		executioner.setDeltaMovement(away.x * STAGGER_PUSH, Math.max(0.0, executioner.getDeltaMovement().y), away.z * STAGGER_PUSH);
		executioner.needsSync = true;
		if (executioner instanceof ServerPlayer player) {
			player.syncVelocity = true;
			com.jaymospowers.core.Shakes.send(player, 0.5F);
		}
		if (victim instanceof ServerPlayer held) {
			com.jaymospowers.core.Shakes.send(held, 0.3F);
		}
	}

	/** After the stagger: down on its back (a player who doesn't keep their feet limp in Kitchen's ragdoll, a mob floored and stunned). */
	private static void fall(ServerLevel level, LivingEntity executioner, Vec3 away) {
		if (executioner.isRemoved() || !executioner.isAlive()) {
			return;
		}
		if (executioner instanceof ServerPlayer player) {
			if (com.jaymospowers.fight.Footing.falls(player)) {
				KitchenCompat.knockLimp(player, away.x * FALL_PUSH, FALL_LIFT, away.z * FALL_PUSH);
			}
			player.setDeltaMovement(away.x * FALL_PUSH, FALL_LIFT, away.z * FALL_PUSH);
			player.needsSync = true;
			player.syncVelocity = true;
		} else if (executioner instanceof Mob mob) {
			KitchenCompat.floorMob(mob, mob.position().subtract(away));
			Wrestle.stun(mob, MOB_FLOORED_STUN);
		}
		level.playSound(null, executioner.getX(), executioner.getY(), executioner.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 0.8F, 0.9F);
		BlockState ground = level.getBlockState(executioner.blockPosition().below());
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), executioner.getX(), executioner.getY() + 0.1, executioner.getZ(),
				16, 0.4, 0.05, 0.4, 0.12);
		}
	}

	/**
	 * After the kick: one who threw it off from the ground gets up (through a knee, Kitchen's get-up) if their body lets
	 * them: a player whose head, body and arms aren't red and who has legs to stand on ({@link Downed#tooHurt},
	 * {@link Downed#standless}), a mob with no bleeding-out clock. The rest stay down, spared.
	 */
	private static void up(ServerLevel level, LivingEntity victim) {
		if (victim.isRemoved() || !victim.isAlive() || !Downed.isDowned(victim) || locked(victim) || Downed.standless(victim)) {
			return;
		}
		if (victim instanceof Player ? Downed.tooHurt(victim) : victim.hasAttached(Downed.WOUNDS)) {
			return;
		}
		Downed.getUp(level, victim);
	}

	/** {@code held} kicks (their leg is ready: {@code DownKick}): the lock gives at once, and whoever plays the execution throws it off next tick. */
	public static void heave(ServerPlayer held) {
		Lock lock = LOCKS.get(held.getUUID());
		if (lock != null) {
			lock.presses = lock.need;
			lock.lastPress = held.level().getGameTime();
		}
	}

	/** A player being executed heaved against the lock (Sneak). */
	private static void struggled(ServerPlayer held) {
		Lock lock = LOCKS.get(held.getUUID());
		if (lock == null) {
			return;
		}
		ServerLevel level = held.level();
		long now = level.getGameTime();
		if (now - lock.lastPress < STRUGGLE_GAP && lock.presses > 0) {
			return;
		}
		lock.lastPress = now;
		lock.presses++;
		level.playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F,
			0.8F + 0.4F * Mth.clamp(lock.presses / (float) lock.need, 0.0F, 1.0F));
		com.jaymospowers.core.Shakes.send(held, 0.15F);
	}

	/** Brawn to wrestle with: a player's ({@link Wrestle#brawn}), a mob's bulk ({@link Wrestle#need}). */
	static int strength(@Nullable LivingEntity entity) {
		if (entity instanceof Player player) {
			return Wrestle.brawn(player);
		}
		return entity instanceof Mob mob ? Wrestle.need(mob) : Wrestle.BASE_BRAWN;
	}
}
