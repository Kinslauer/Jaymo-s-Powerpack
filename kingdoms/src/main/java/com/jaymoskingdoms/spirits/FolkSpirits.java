package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.ManaFolk;
import com.jaymoskingdoms.Sorcery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.245) The spirits of the folk. Andy answered "Yes" to "Do attuned villagers (court wizards, hermits) have spirits of
 * their own you can see and fight?" A court wizard or hermit carries a spirit ({@link ManaFolk#giveSpirit}: Grimsby or Varro
 * by their id, their power as its level, bond 50); so does a keeper met on the road ({@link com.jaymoskingdoms.RoadKeepers}).
 * While they have a living target within {@link #SHOW_RANGE} the spirit is out, so everyone sees its arms; with none for
 * {@link #LOSE_TICKS} it is put away, and so it is when they die. With the target within {@link #CAST_RANGE} and their own
 * cooldown ({@link #FOLK_EVERY}) ready, a Grimsby keeper lays a flurry on it (or a riposte for a player in melee) and a Varro
 * keeper throws a javelin, or a volley when {@link #VOLLEY_FOES} foes are about. A Grimsby keeper also parries one blow in
 * {@link #PARRY_ONE_IN} from a player in melee. Every cast ripples their aura and shows its pose. The moves are the spirits'
 * own, cast through {@link Move#castFrom}: no mana, no key. A blow is told as a keeper's is ({@link Poses#tells}): shown at
 * once, wound up, and cast only when the hand lands ({@link #WINDING}), so it can be seen coming and stepped out of.
 * <p>
 * Spirit-stands pick f5 (Andy, 2026-12-08: "Their spirits step out, guard, barrage and clash by these same rules, and a group
 * of them takes turns at you rather than all at once"):
 * <ul>
 * <li>In a fight the figure steps out ({@link SpiritStance#FIGHT}, drawn as a player's is).</li>
 * <li>Struck from the front, the guard comes up ({@link #GUARD_CHANCE}) and takes the front's blows for {@link #GUARD_TICKS};
 * {@link #GUARD_BLOWS} break it for {@link SpiritStance#BROKEN_TICKS} (no guard, no parry). A blow that can strike a spirit
 * ({@link SpiritStance#strikesSpirit}) passes, as on a player.</li>
 * <li>A strong strike may be answered with a barrage ({@link SpiritPunch#meets}), a grab with a clash ({@link SpiritClash}).</li>
 * <li>Turns: only one keeper's spirit at a time goes at a target ({@link #TURN_TICKS} from its last cast); the others wait.</li>
 * </ul>
 * Court wizards, hermits and road keepers who are MCA villagers get this tick from {@code CourtWizards.step}; the folk from
 * {@link Sorcery#tick}.
 */
public final class FolkSpirits {
	/** How far a target brings the spirit out, how far a cast reaches, and how near a blow must be to be parried. */
	static final double SHOW_RANGE = 16.0, CAST_RANGE = 12.0, MELEE = 3.5;
	/** Ticks without a target before the spirit is put away. */
	static final int LOSE_TICKS = 100;
	/** Ticks between one folk's casts, how many foes make a volley, and how often a player's blow is parried (one in this many). */
	static final int FOLK_EVERY = 120, VOLLEY_FOES = 3, PARRY_ONE_IN = 3;
	/** f5: the guard: the chance a front blow raises it, how long it stays up, how many blows break it. */
	static final float GUARD_CHANCE = 0.5F;
	static final int GUARD_TICKS = 40, GUARD_BLOWS = 5;
	/** f5: how long a keeper's turn at a target lasts after its cast (ticks). */
	static final int TURN_TICKS = 100;

	/** Game time each folk may cast again, and when each last had a target. */
	private static final Map<UUID, Long> READY = new HashMap<>();
	private static final Map<UUID, Long> LAST_TARGET = new HashMap<>();
	/** f5: each keeper's guard: up until, blows taken, broken until. */
	private static final Map<UUID, long[]> GUARD = new HashMap<>();
	/** f5: whose turn it is at each target, and until when. */
	private record Turn(UUID keeper, long until) {
	}

	private static final Map<UUID, Turn> TURNS = new HashMap<>();

	/** A folk's told blow being wound up: who throws it, at whom, the move, and when it was shown. */
	private record Winding(LivingEntity folk, UUID target, Move move, long shownAt) {
	}

	/** (Andy, 2026-12-11, "Every spirit, mine too") each folk's blow waiting for its wind-up, by the folk. */
	private static final Map<UUID, Winding> WINDING = new HashMap<>();

	private FolkSpirits() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			READY.clear();
			LAST_TARGET.clear();
			GUARD.clear();
			TURNS.clear();
			WINDING.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!WINDING.isEmpty()) {
				windUp();
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !keeperBlocks(entity, source, amount));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (keeper(entity)) {
				SpiritState state = Spirits.state(entity);
				if (state != null && state.out()) {
					entity.setAttached(Spirits.SPIRIT, state.withOut(false));
				}
				forget(entity);
			}
		});
	}

	private static void forget(LivingEntity e) {
		READY.remove(e.getUUID());
		LAST_TARGET.remove(e.getUUID());
		GUARD.remove(e.getUUID());
		TURNS.values().removeIf(t -> t.keeper().equals(e.getUUID()));
		WINDING.remove(e.getUUID());
	}

	/** Every tick: each folk's told blow whose wind-up is done is cast now, if its keeper can still throw it and its foe is there. */
	private static void windUp() {
		// (taken off the map before any is cast: a blow can kill a keeper, whose death forgets its own wind-up)
		List<Winding> due = new java.util.ArrayList<>();
		WINDING.values().removeIf(w -> {
			if (w.folk().isRemoved() || !w.folk().isAlive() || !(w.folk().level() instanceof ServerLevel level)) {
				return true;
			}
			if (level.getGameTime() < w.shownAt() + Poses.TELL_HIT) {
				return false;
			}
			due.add(w);
			return true;
		});
		for (Winding w : due) {
			LivingEntity folk = w.folk();
			ServerLevel level = (ServerLevel)folk.level();
			SpiritState state = Spirits.state(folk);
			if (!folk.isAlive() || state == null || !state.out() || com.jaymoskingdoms.Downed.isDowned(folk) || SpiritBarrage.busy(folk)
				|| SpiritClash.inClash(folk) || !(level.getEntity(w.target()) instanceof LivingEntity target) || !target.isAlive()) {
				continue;
			}
			if (w.move().castFrom(folk, target, state)) {
				Mana.ripple(folk, Mana.HARM);
			}
			// (the pose keeps the time it was shown at, so the arms go on from their wind-up rather than start over)
			SpiritState after = Spirits.state(folk);
			if (after != null && after.out()) {
				set(folk, after.withShow(w.shownAt(), w.move().pose(), 0.0, true));
			}
		}
	}

	/** Whether {@code e} is one of the folk with a spirit (not a player). */
	public static boolean keeper(@Nullable LivingEntity e) {
		return e != null && !(e instanceof Player) && e.getAttached(Spirits.SPIRIT) != null;
	}

	/** Whether {@code e} is a folk keeper with its spirit out now. */
	static boolean keeperOut(@Nullable LivingEntity e) {
		if (!keeper(e)) {
			return false;
		}
		SpiritState state = Spirits.state(e);
		return state != null && state.out();
	}

	/** A blow on a keeper: its spirit may parry it (Grimsby) or guard it (f5). True when it did (the blow is gone). */
	private static boolean keeperBlocks(LivingEntity entity, DamageSource source, float amount) {
		if (amount <= 0.0F || !keeperOut(entity) || !entity.isAlive() || !(entity.level() instanceof ServerLevel level)
			|| !(source.getEntity() instanceof LivingEntity by) || by == entity || SpiritStance.strikesSpirit(source)) {
			return false;
		}
		SpiritState state = Spirits.state(entity);
		long now = level.getGameTime();
		long[] g = GUARD.computeIfAbsent(entity.getUUID(), k -> new long[3]);
		if (now < g[2]) {
			// (broken: no guard, no parry)
			return false;
		}
		if (state.kind() == Spirits.GRIMSBY && by instanceof ServerPlayer player && source.getDirectEntity() == player
			&& entity.distanceTo(player) <= MELEE && entity.getRandom().nextInt(PARRY_ONE_IN) == 0) {
			parry(entity, state, player);
			return true;
		}
		Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition() : by.position();
		if (SpiritStance.facing(entity, from) < SpiritStance.FRONT_COS) {
			return false;
		}
		if (now >= g[0]) {
			if (entity.getRandom().nextFloat() >= GUARD_CHANCE) {
				return false;
			}
			g[0] = now + GUARD_TICKS;
			g[1] = 0;
		}
		g[1]++;
		set(entity, state.withShow(now, Poses.WARD));
		bits(entity, true, now, false);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 0.9F, 0.9F);
		Mana.ripple(entity, Mana.WARD);
		if (g[1] >= GUARD_BLOWS) {
			g[0] = 0L;
			g[1] = 0;
			g[2] = now + SpiritStance.BROKEN_TICKS;
			bits(entity, false, now, true);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.HOSTILE, 1.0F, 0.8F);
		}
		entity.setInvulnerableTime(10);
		return true;
	}

	/** A blow turned aside: the pose, a clang, the aura ripples, and the attacker is shoved back. */
	private static void parry(LivingEntity folk, SpiritState state, ServerPlayer attacker) {
		set(folk, state.withShow(folk.level().getGameTime(), Poses.PARRY));
		folk.level().playSound(null, folk.getX(), folk.getY(), folk.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 1.0F, 1.1F);
		Mana.ripple(folk, Mana.WARD);
		Vec3 away = attacker.position().subtract(folk.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.5);
		attacker.push(away.x, 0.2, away.z);
		attacker.syncVelocity = true;
	}

	/** The bits the client draws the keeper's figure by: stepped out in a fight, the guard up, the guard broken. */
	private static void bits(LivingEntity keeper, boolean fight, long now, boolean broken) {
		long[] g = GUARD.get(keeper.getUUID());
		boolean guard = g != null && now < g[0];
		boolean down = broken || g != null && now < g[2];
		int b = (fight ? SpiritStance.FIGHT : 0) | (guard ? SpiritStance.GUARDING : 0) | (down ? SpiritStance.BROKEN : 0);
		Integer old = keeper.getAttached(SpiritStance.STANCE);
		if (old == null || old != b) {
			keeper.setAttached(SpiritStance.STANCE, b);
		}
	}

	/**
	 * The folk's spirit tick, every 10 ticks ({@link Sorcery#tick} for the folk, {@code CourtWizards.step} for MCA's): out
	 * while there's a target, a cast when it is near and its turn.
	 */
	public static void tick(ServerLevel level, LivingEntity folk, @Nullable LivingEntity target) {
		SpiritState state = Spirits.state(folk);
		if (state == null) {
			ManaFolk.giveSpirit(folk, Mana.power(folk));
			state = Spirits.state(folk);
			if (state == null) {
				return;
			}
		}
		long now = level.getGameTime();
		UUID id = folk.getUUID();
		if (SpiritBarrage.busy(folk) || SpiritClash.inClash(folk)) {
			// (0.7.467) locked in a barrage (or a clash): its fists are busy
			LAST_TARGET.put(id, now);
			return;
		}
		boolean has = target != null && target.isAlive() && folk.distanceTo(target) <= SHOW_RANGE;
		if (has) {
			LAST_TARGET.put(id, now);
			if (!state.out()) {
				state = state.withOut(true).withShow(now, Poses.IDLE);
				set(folk, state);
			}
			bits(folk, true, now, false);
		} else {
			if (state.out()) {
				Long seen = LAST_TARGET.get(id);
				if (seen == null || now - seen >= LOSE_TICKS) {
					set(folk, state.withOut(false));
					LAST_TARGET.remove(id);
					folk.removeAttached(SpiritStance.STANCE);
				}
			}
			return;
		}
		if (folk.distanceTo(target) > CAST_RANGE || now < READY.getOrDefault(id, 0L) || !myTurn(folk, target, now) || WINDING.containsKey(id)) {
			return;
		}
		Move move = pick(level, folk, target, state);
		if (move == null) {
			return;
		}
		if (Poses.tells(move.pose())) {
			// shown now and wound up; it lands (windUp) when the hand does
			WINDING.put(id, new Winding(folk, target.getUUID(), move, now));
			READY.put(id, now + FOLK_EVERY);
			TURNS.put(target.getUUID(), new Turn(id, now + TURN_TICKS));
			set(folk, state.withShow(now, move.pose(), 0.0, true));
			return;
		}
		if (!move.castFrom(folk, target, state)) {
			return;
		}
		READY.put(id, now + FOLK_EVERY);
		TURNS.put(target.getUUID(), new Turn(id, now + TURN_TICKS));
		Mana.ripple(folk, Mana.HARM);
		set(folk, state.withShow(now, move.pose()));
	}

	/** f5: whether {@code folk} may go at {@code target} now: nobody else's turn, or theirs is over (or they're gone). */
	private static boolean myTurn(LivingEntity folk, LivingEntity target, long now) {
		Turn turn = TURNS.get(target.getUUID());
		if (turn == null || turn.keeper().equals(folk.getUUID()) || now >= turn.until()) {
			return true;
		}
		if (!(((ServerLevel)folk.level()).getEntity(turn.keeper()) instanceof LivingEntity other) || !other.isAlive()
			|| other.distanceTo(target) > SHOW_RANGE || com.jaymoskingdoms.Downed.isDowned(other)) {
			TURNS.remove(target.getUUID());
			return true;
		}
		return false;
	}

	/** Which move this folk's spirit casts now, or null. */
	private static @Nullable Move pick(ServerLevel level, LivingEntity folk, LivingEntity target, SpiritState state) {
		if (state.kind() == Spirits.GRIMSBY) {
			boolean riposte = target instanceof ServerPlayer && folk.distanceTo(target) <= MELEE && folk.getRandom().nextBoolean();
			return Moves.of(riposte ? "riposte" : "flurry");
		}
		List<LivingEntity> foes = level.getEntitiesOfClass(LivingEntity.class, folk.getBoundingBox().inflate(CAST_RANGE),
			e -> folk instanceof Folk f ? Sorcery.foe(f, e) : e != folk && e.isAlive() && (e == target || e instanceof Mob m && (m instanceof Enemy || m.getTarget() == folk)));
		return Moves.of(foes.size() >= VOLLEY_FOES ? "volley" : "javelin");
	}

	/** f6: a keeper met on the road shows its spirit at its back ({@code out}), stepped out, or puts it away. */
	public static void standOut(LivingEntity keeper, boolean out) {
		SpiritState state = Spirits.state(keeper);
		if (state == null || state.out() == out) {
			return;
		}
		long now = keeper.level().getGameTime();
		set(keeper, state.withOut(out).withShow(now, Poses.IDLE));
		if (out) {
			bits(keeper, true, now, false);
		} else {
			keeper.removeAttached(SpiritStance.STANCE);
		}
	}

	private static void set(LivingEntity folk, SpiritState state) {
		folk.setAttached(Spirits.SPIRIT, state);
	}
}
