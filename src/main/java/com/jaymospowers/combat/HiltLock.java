package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kinslauer (2026-12-12, second katana page): hilt to hilt, tsubazeriai (not {@link BladeLock}, two players' blows meeting). When a sword blow is blocked by a sword while
 * either fighter walks into the other, the blades lock, hilt to hilt ({@code blade_lock}). Any two swords can lock (katanas,
 * longswords, arming swords, rapiers), a player with a player or an NPC ("Npcs should be able to lock with you too").
 *
 * <p>Locked, neither can strike: both press their keys to push (a fresh press of jump, Sneak, a walk key or attack; an NPC
 * pushes every {@link #NPC_PUSH} ticks or so). The first to {@link #PRESSES} pushes wins: the other is shoved back and
 * stunned, and the winner cuts as they back off, hiki-men stepping straight back, or hiki-do stepping to the side (a player
 * strafing; an NPC picks), {@link #CUT_SHARE} of their attack {@link #CUT_AFTER} ticks later. With no winner after
 * {@link #MAX_TICKS} the two part with no cut; walking out past {@link #BREAK_REACH} ends it the same way.
 */
public final class HiltLock {
	public static final int PRESSES = 6, MAX_TICKS = 80, COOLDOWN = 40, NPC_PUSH = 7, CUT_AFTER = 4, STUN = 18, PUSH_SHOWN = 5;
	static final double REACH = 2.5, BREAK_REACH = 2.8, HOLD = 0.9, SHOVE = 0.9, BACK = 0.55;
	/** Of the blows an NPC throws that a sword blocks, this share locks (a player's lock whenever they press in). */
	static final float NPC_LOCKS = 0.35F;
	static final float CUT_SHARE = 1.25F;
	/** Walking this fast toward the other (blocks a tick) presses in. */
	static final double PRESS_IN = 0.02;

	/** On a locked body: the entity id of the one it's locked with. Synced to everyone (the client drops its clicks, shows the clip). */
	public static final AttachmentType<Integer> LOCKED = AttachmentRegistry.create(JaymosPowers.id("hilt_lock"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** A press against the lock, from the client. */
	public record Push() implements CustomPacketPayload {
		public static final Type<Push> TYPE = new Type<>(JaymosPowers.id("hilt_lock_push"));
		public static final StreamCodec<ByteBuf, Push> CODEC = StreamCodec.unit(new Push());

		@Override
		public Type<Push> type() {
			return TYPE;
		}
	}

	private static final class Pair {
		final LivingEntity a, b;
		final long since;
		int pushesA, pushesB;
		long nextA, nextB, shownA = -1, shownB = -1;

		Pair(LivingEntity a, LivingEntity b, long since) {
			this.a = a;
			this.b = b;
			this.since = since;
		}

		LivingEntity other(LivingEntity body) {
			return body == a ? b : a;
		}
	}

	/** A winner's cut on its way: who, at whom, and when. */
	private record Cut(LivingEntity by, LivingEntity at, long when) {
	}

	private static final Map<UUID, Pair> PAIRS = new HashMap<>();
	private static final Map<UUID, Long> RESTED = new HashMap<>();
	private static final java.util.List<Cut> CUTS = new java.util.ArrayList<>();
	private static boolean cutting;

	private HiltLock() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Push.TYPE, Push.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Push.TYPE, (payload, ctx) -> push(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(HiltLock::tick);
		// locked, the two can't strike each other (the winner's cut aside)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> cutting
			|| !(source.getEntity() instanceof LivingEntity by) || source.getDirectEntity() != by || !lockedTogether(by, victim));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PAIRS.clear();
			RESTED.clear();
			CUTS.clear();
		});
	}

	/** Whether {@code body} is in a blade lock now. */
	public static boolean locked(LivingEntity body) {
		return body.hasAttached(LOCKED);
	}

	private static boolean lockedTogether(LivingEntity one, LivingEntity two) {
		Pair pair = PAIRS.get(one.getUUID());
		return pair != null && pair.other(one) == two;
	}

	/** Whether {@code stack} is a blade that can lock: any sword, katanas, longswords and rapiers among them. */
	static boolean blade(LivingEntity body) {
		WeaponKind kind = WeaponKind.of(body.getMainHandItem());
		return kind == WeaponKind.SWORD || kind == WeaponKind.GREATSWORD || kind == WeaponKind.RAPIER;
	}

	/**
	 * {@code attacker}'s blow was blocked by {@code defender} (server side, from FieryCombat). True if the blades locked
	 * (instead of the blow rebounding: {@link Bind}).
	 */
	public static boolean met(LivingEntity attacker, LivingEntity defender) {
		if (!(attacker.level() instanceof ServerLevel level) || !blade(attacker) || !blade(defender)
			|| !(attacker instanceof Player) && !(defender instanceof Player)
			|| locked(attacker) || locked(defender) || attacker.distanceTo(defender) > REACH) {
			return false;
		}
		long now = level.getGameTime();
		if (RESTED.getOrDefault(attacker.getUUID(), Long.MIN_VALUE) > now || RESTED.getOrDefault(defender.getUUID(), Long.MIN_VALUE) > now) {
			return false;
		}
		if (!pressingIn(attacker, defender) && !pressingIn(defender, attacker)) {
			return false;
		}
		if (!(attacker instanceof Player) && level.getRandom().nextFloat() >= NPC_LOCKS) {
			return false;
		}
		Pair pair = new Pair(attacker, defender, now);
		pair.nextA = now + npcGap(attacker);
		pair.nextB = now + npcGap(defender);
		PAIRS.put(attacker.getUUID(), pair);
		PAIRS.put(defender.getUUID(), pair);
		for (LivingEntity body : new LivingEntity[] {attacker, defender}) {
			body.setAttached(LOCKED, pair.other(body).getId());
			FieryCombat.event(body, "blade_lock", MAX_TICKS);
			if (body instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
		level.playSound(null, defender.getX(), defender.getEyeY(), defender.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.8F);
		return true;
	}

	/** Whether {@code body} walks into {@code other}: a player's walk keys toward them, an NPC moving their way. */
	private static boolean pressingIn(LivingEntity body, LivingEntity other) {
		Vec3 to = other.position().subtract(body.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return false;
		}
		flat = flat.normalize();
		if (body instanceof ServerPlayer player) {
			Input input = player.getLastClientInput();
			Vec3 facing = Vec3.directionFromRotation(0, player.getYRot());
			return input.forward() && facing.x * flat.x + facing.z * flat.z > 0.5;
		}
		Vec3 motion = body.getKnownMovement();
		return motion.x * flat.x + motion.z * flat.z > PRESS_IN;
	}

	private static int npcGap(LivingEntity body) {
		return NPC_PUSH - 2 + body.getRandom().nextInt(5);
	}

	/** A press from {@code body} against its lock. */
	static void push(LivingEntity body) {
		Pair pair = PAIRS.get(body.getUUID());
		if (pair == null || !(body.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		int pushes;
		if (body == pair.a) {
			pushes = ++pair.pushesA;
			pair.shownA = now + PUSH_SHOWN;
		} else {
			pushes = ++pair.pushesB;
			pair.shownB = now + PUSH_SHOWN;
		}
		FieryCombat.event(body, "lock_push", PUSH_SHOWN);
		level.playSound(null, body.getX(), body.getEyeY(), body.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6F,
			0.8F + 0.1F * pushes);
		if (pushes == 1 || pushes == PRESSES) {
			Kiai.cry(body, Kiai.PUSH);
		}
		if (pushes >= PRESSES) {
			win(pair, body, now);
		}
	}

	private static void win(Pair pair, LivingEntity winner, long now) {
		LivingEntity loser = pair.other(winner);
		end(pair, now);
		Vec3 away = loser.position().subtract(winner.position());
		Vec3 flat = new Vec3(away.x, 0.0, away.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, winner.getYRot()) : flat.normalize();
		shove(loser, flat.scale(SHOVE));
		FieryCombat.stun(loser, STUN);
		Input input = winner instanceof ServerPlayer player ? player.getLastClientInput() : null;
		// hiki-do to the side a player strafes (an NPC picks), else hiki-men straight back
		boolean side = input != null ? input.left() || input.right() : winner.getRandom().nextBoolean();
		Vec3 right = new Vec3(-flat.z, 0.0, flat.x);
		boolean toRight = input != null ? input.right() : winner.getRandom().nextBoolean();
		Vec3 back = side ? right.scale(toRight ? BACK : -BACK).add(flat.scale(-BACK * 0.5)) : flat.scale(-BACK);
		shove(winner, back);
		FieryCombat.event(winner, side ? "hiki_do" : "hiki_men", 10);
		Kiai.cry(winner, side ? Kiai.DO : Kiai.MEN);
		CUTS.add(new Cut(winner, loser, now + CUT_AFTER));
	}

	private static void shove(LivingEntity body, Vec3 push) {
		double resist = 1.0 - body.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		Vec3 motion = new Vec3(push.x * resist, Math.max(body.getDeltaMovement().y, 0.1), push.z * resist);
		body.setDeltaMovement(motion);
		body.needsSync = true;
		if (body instanceof ServerPlayer player) {
			player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
		}
	}

	private static void end(Pair pair, long now) {
		for (LivingEntity body : new LivingEntity[] {pair.a, pair.b}) {
			PAIRS.remove(body.getUUID());
			RESTED.put(body.getUUID(), now + COOLDOWN);
			if (body.hasAttached(LOCKED)) {
				body.removeAttached(LOCKED);
			}
		}
	}

	/** Two who part with no winner: each eased back a step. */
	private static void part(Pair pair, long now) {
		end(pair, now);
		Vec3 away = pair.b.position().subtract(pair.a.position());
		Vec3 flat = new Vec3(away.x, 0.0, away.z);
		if (flat.lengthSqr() > 1.0E-4) {
			flat = flat.normalize();
			shove(pair.a, flat.scale(-BACK));
			shove(pair.b, flat.scale(BACK));
		}
		FieryCombat.event(pair.a, "rebound", Bind.REBOUND_TICKS);
		FieryCombat.event(pair.b, "rebound", Bind.REBOUND_TICKS);
	}

	private static void tick(MinecraftServer server) {
		if (!CUTS.isEmpty()) {
			cuts();
		}
		if (PAIRS.isEmpty()) {
			if (RESTED.size() > 256) {
				RESTED.clear();
			}
			return;
		}
		for (Pair pair : new java.util.HashSet<>(PAIRS.values())) {
			long now = pair.a.level().getGameTime();
			if (!pair.a.isAlive() || !pair.b.isAlive() || pair.a.level() != pair.b.level() || pair.a.isRemoved() || pair.b.isRemoved()
				|| !blade(pair.a) || !blade(pair.b)) {
				end(pair, now);
				continue;
			}
			if (pair.a.distanceTo(pair.b) > BREAK_REACH || now - pair.since >= MAX_TICKS) {
				part(pair, now);
				continue;
			}
			npc(pair, pair.a, now);
			if (PAIRS.containsKey(pair.b.getUUID())) {
				npc(pair, pair.b, now);
			}
			if (!PAIRS.containsKey(pair.a.getUUID())) {
				continue;
			}
			// a push shown, then back to the lock's hold
			if (pair.shownA >= 0 && now >= pair.shownA) {
				pair.shownA = -1;
				FieryCombat.event(pair.a, "blade_lock", (int) (MAX_TICKS - (now - pair.since)));
			}
			if (pair.shownB >= 0 && now >= pair.shownB) {
				pair.shownB = -1;
				FieryCombat.event(pair.b, "blade_lock", (int) (MAX_TICKS - (now - pair.since)));
			}
		}
	}

	/** An NPC in the lock: held hilt to hilt, facing its foe, pushing on its own beat. */
	private static void npc(Pair pair, LivingEntity body, long now) {
		if (body instanceof Player) {
			return;
		}
		LivingEntity other = pair.other(body);
		if (body instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(other, 30.0F, 30.0F);
		}
		Vec3 to = other.position().subtract(body.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		double gap = flat.length();
		if (gap > 1.0E-3 && Math.abs(gap - HOLD) > 0.1) {
			Vec3 step = flat.normalize().scale((gap - HOLD) * 0.3);
			body.setDeltaMovement(step.x, body.getDeltaMovement().y, step.z);
			body.needsSync = true;
		}
		long next = body == pair.a ? pair.nextA : pair.nextB;
		if (now >= next) {
			if (body == pair.a) {
				pair.nextA = now + npcGap(body);
			} else {
				pair.nextB = now + npcGap(body);
			}
			push(body);
		}
	}

	private static void cuts() {
		java.util.Iterator<Cut> it = CUTS.iterator();
		while (it.hasNext()) {
			Cut cut = it.next();
			long now = cut.by().level().getGameTime();
			if (now < cut.when()) {
				continue;
			}
			it.remove();
			if (!cut.by().isAlive() || !cut.at().isAlive() || cut.by().distanceTo(cut.at()) > REACH + 1.5
				|| !(cut.by().level() instanceof ServerLevel level)) {
				continue;
			}
			DamageSource source = cut.by() instanceof Player player ? cut.by().damageSources().playerAttack(player)
				: cut.by().damageSources().mobAttack(cut.by());
			float damage = (float) (cut.by().getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
				? cut.by().getAttributeValue(Attributes.ATTACK_DAMAGE) : 4.0) * CUT_SHARE;
			cutting = true;
			try {
				cut.at().setInvulnerableTime(0);
				cut.at().hurtServer(level, source, damage);
			} finally {
				cutting = false;
			}
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, cut.at().getX(), cut.at().getY(0.6),
				cut.at().getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, cut.by().getX(), cut.by().getY(), cut.by().getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 1.0F, 1.2F);
		}
	}

	/** Who {@code body} is locked with (either side), or null. */
	public static @Nullable LivingEntity partner(LivingEntity body) {
		Integer id = body.getAttached(LOCKED);
		return id == null ? null : body.level().getEntity(id) instanceof LivingEntity e ? e : null;
	}
}
