package com.jaymospowers.combat.tail;

import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.Vulnerable;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's tail fighting picks, 2026-12-14) What a tail does without being swung, and the tailed in the world fighting
 * with theirs.
 * <ul>
 * <li>Tail guard: while you guard, a blow by hand from the side or behind is caught by the tail ({@link #GUARD_TAKES} of
 * it gets through) and its striker is left open ({@code combat.Vulnerable}) and stunned a moment. Anyone tailed who
 * isn't a player catches one from behind now and then.</li>
 * <li>Tail balance: a tailed fighter keeps their feet more often against a sweep or a knock down ({@code Tripped}).</li>
 * <li>Tail spring: a tailed fighter knocked down is up again sooner.</li>
 * <li>Tailed folk and creatures (a Beastfolk guard, a Cogtail villager, a Serpen) follow up their own blows with a tail
 * move now and then ({@link #NPC_CHANCE}): the tail swings up first ({@link #NPC_TELL} ticks), so it can be seen coming
 * and stepped out of.</li>
 * </ul>
 */
public final class TailPassives {
	/** What gets through a tail guard; the striker left open and stunned this long (ticks); the front the guard itself covers (dot of facing). */
	public static final float GUARD_TAKES = 0.4F;
	public static final int GUARD_OPEN = 30, GUARD_STUN = 10;
	static final double GUARD_FRONT = 0.5;
	/** How often one who isn't a player catches a blow from behind with the tail. */
	static final float NPC_GUARD_CHANCE = 0.3F;
	/** Tail balance: the chance to keep your feet against a sweep that would put you down, and against a knock down. */
	public static final float BALANCE_SWEEP = 0.5F, BALANCE_KNOCK = 0.25F;
	/** Tail spring: the share of the time on the ground left, and the least. */
	public static final float SPRING_SHARE = 0.6F;
	public static final int SPRING_LEAST = 18;
	/** Tailed NPCs: the chance a blow of theirs that lands is followed by a tail move, the least time between (ticks), its tell before it lands. */
	static final float NPC_CHANCE = 0.3F;
	static final int NPC_COOLDOWN = 80, NPC_TELL = 6;

	/** Tailed NPCs' tail moves on their way: by attacker. */
	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	/** When each tailed NPC last threw a tail move (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private record Pending(ServerLevel level, UUID target, TailMove move, int bits, long landsAt) {
	}

	private TailPassives() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!blocked && damageTaken > 0.0F && source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof Player)
				&& source.getDirectEntity() == attacker && attacker != entity) {
				npcFollowUp(attacker, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TailPassives::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PENDING.clear();
			LAST.clear();
		});
	}

	// ---- the guard ------------------------------------------------------------------------------------------------------

	/**
	 * What reaches {@code body} of {@code damage} from {@code source}: all of it, or {@link #GUARD_TAKES} of a blow by hand
	 * from the side or behind that its tail caught (its striker left open). From {@code mixin.TailGuardLivingMixin}.
	 */
	public static float guard(LivingEntity body, DamageSource source, float damage) {
		if (!(source.getEntity() instanceof LivingEntity striker) || source.getDirectEntity() != striker || striker == body
			|| !(body.level() instanceof ServerLevel level)) {
			return damage;
		}
		Vec3 to = striker.position().subtract(body.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4 || to.normalize().dot(Vec3.directionFromRotation(0.0F, body.getYRot())) > GUARD_FRONT) {
			// from in front: the guard itself has it
			return damage;
		}
		if (body instanceof Player player) {
			if (!guarding(player)) {
				return damage;
			}
		} else if (body.getRandom().nextFloat() >= NPC_GUARD_CHANCE) {
			return damage;
		}
		int bits = TailFighters.tail(body);
		if (bits == 0 || !TailMoves.knows(body, TailMove.GUARD)) {
			return damage;
		}
		Vulnerable.mark(striker, GUARD_OPEN, body);
		DarktideStatus.stun(striker, GUARD_STUN);
		Vec3 facing = Vec3.directionFromRotation(0.0F, body.getYRot());
		boolean left = facing.x * to.z - facing.z * to.x > 0.0;
		TailStrike.start(body, TailMove.GUARD, 10, left);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.6F,
			TailFighters.heavy(bits) ? 0.8F : 1.3F);
		Vec3 at = body.position().add(to.normalize().scale(0.6)).add(0.0, body.getBbHeight() * 0.4, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.1);
		return damage * GUARD_TAKES;
	}

	/** Whether {@code player} is guarding: a shield or a weapon's guard up, or Combo Clash's block. */
	private static boolean guarding(Player player) {
		return Guard.raised(player) || player instanceof ServerPlayer server && ComboClashCompat.blocking(server);
	}

	// ---- balance and spring ---------------------------------------------------------------------------------------------

	/** Whether {@code target} keeps their feet against a sweep that would put them down ({@code knock}: a knock down instead). */
	public static boolean keepsFeet(LivingEntity target, boolean knock) {
		return TailFighters.has(target) && TailMoves.knows(target, TailMove.BALANCE)
			&& target.getRandom().nextFloat() < (knock ? BALANCE_KNOCK : BALANCE_SWEEP);
	}

	/** How long {@code target} stays down of {@code ticks}: less with the tail spring. */
	public static int downFor(LivingEntity target, int ticks) {
		if (!TailFighters.has(target) || !TailMoves.knows(target, TailMove.SPRING)) {
			return ticks;
		}
		return Math.max(SPRING_LEAST, Math.round(ticks * SPRING_SHARE));
	}

	/** A tail move's trip: {@code chance} of putting {@code target} on their back for {@code ticks} (their own balance still counts). */
	static void trip(LivingEntity target, float chance, int ticks) {
		if (target.getRandom().nextFloat() < chance) {
			Tripped.knockDown(target, ticks);
		}
	}

	// ---- tailed NPCs ----------------------------------------------------------------------------------------------------

	private static void npcFollowUp(LivingEntity attacker, LivingEntity target) {
		if (!(attacker.level() instanceof ServerLevel level) || PENDING.containsKey(attacker.getUUID())) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(attacker.getUUID());
		if (last != null && now - last < NPC_COOLDOWN || attacker.getRandom().nextFloat() >= NPC_CHANCE) {
			return;
		}
		int bits = TailFighters.tail(attacker);
		if (bits == 0) {
			return;
		}
		TailMove move = pick(attacker, target, bits);
		if (move == null) {
			return;
		}
		LAST.put(attacker.getUUID(), now);
		PENDING.put(attacker.getUUID(), new Pending(level, target.getUUID(), move, bits, now + NPC_TELL));
		// the tell: the tail comes up and the swing is heard before it lands
		TailStrike.start(attacker, move, 2 * NPC_TELL, attacker.getRandom().nextBoolean());
		TailClash.whoosh(attacker, bits);
	}

	/** The tail move a tailed NPC follows up with on {@code target}. */
	private static @Nullable TailMove pick(LivingEntity attacker, LivingEntity target, int bits) {
		if (Vulnerable.floored(target)) {
			return TailMove.STAB;
		}
		List<TailMove> moves = new ArrayList<>(List.of(TailMove.SWEEP, TailMove.LASH, TailMove.BRACE, TailMove.COIL));
		if (TailFighters.longTail(bits)) {
			moves.add(TailMove.THROW);
		}
		return moves.get(attacker.getRandom().nextInt(moves.size()));
	}

	private static void tick(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		var it = PENDING.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			Pending pending = entry.getValue();
			if (pending.level.getGameTime() < pending.landsAt) {
				continue;
			}
			it.remove();
			Entity a = pending.level.getEntity(entry.getKey()), t = pending.level.getEntity(pending.target);
			if (!(a instanceof LivingEntity attacker) || !(t instanceof LivingEntity target) || !attacker.isAlive() || !target.isAlive()
				|| attacker.distanceTo(target) > TailFighters.reach(pending.bits) + 0.5 || !attacker.hasLineOfSight(target)) {
				continue;
			}
			if (target.hurtServer(pending.level, attacker.damageSources().mobAttack(attacker), TailClash.hit(pending.move, pending.bits, target))) {
				TailClash.struck(attacker, target, pending.move, pending.bits);
			}
		}
	}
}
