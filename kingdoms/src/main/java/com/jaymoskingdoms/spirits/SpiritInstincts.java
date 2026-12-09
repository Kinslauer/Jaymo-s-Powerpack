package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Mana;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * The spirits' fighting instincts (Andy, 2026-12-08, spirit-stands picks p1 to p7), each for the spirits he named; the
 * Reaper's ({@link ReaperStand}, from its Reach) are close-in force, the turn-aside, unshaken and the guard-breaker.
 * <ul>
 * <li><b>Close-in force</b> (p1, Grimsby, Varro and the Reaper): the next blow within {@link #CLOSE_NEAR} blocks deals {@link #CLOSE_TIMES},
 * fading to plain by {@link #CLOSE_FAR}; it charges again over {@link #CLOSE_CHARGE} ticks.</li>
 * <li><b>Last-ditch turn-aside</b> (p2, every spirit): at {@link #LAST_DITCH} of your health or less it turns one blow a mob
 * throws from within {@link #LAST_DITCH_RANGE}; it recovers over {@link #TURN_REST} ticks, faster as it grows, Ambrose
 * fastest ({@link SpiritStance#defend}).</li>
 * <li><b>Unshaken</b> (p3): Varro, the Reaper, and Ambrose's steady hands, let half the knockback through, and only a tenth below half
 * health ({@link #knockKeep}).</li>
 * <li><b>A desperate guard feeds you</b> (p4, Ambrose): at {@link #FED_BELOW} health or less each blow his guard soaks gives
 * {@link #FED_SHARE} of your mana back.</li>
 * <li><b>Guard-breaker</b> (p5, Varro, the Reaper and the Grue): below {@link #BREAKER_BELOW} health its blows on a guard deal
 * {@link #BREAKER_TIMES} and knock a raised shield down.</li>
 * <li><b>Parry as the guard comes up</b> (p6, Grimsby): the first {@link #PARRY_TICKS} ticks of the spirit guard turn blows and
 * shots whole.</li>
 * <li><b>Opportunist and long shot</b> (p7, Varro's javelin, Thessaly's flick and throws): {@link #OPPORTUNIST} on anything
 * busy fighting someone else, and harder the farther it flew: nothing inside {@link #LONG_FROM} blocks, up to
 * {@link #LONG_TIMES} at {@link #LONG_TO}.</li>
 * </ul>
 */
public final class SpiritInstincts {
	static final float CLOSE_TIMES = 1.3F;
	static final double CLOSE_NEAR = 2.0, CLOSE_FAR = 9.0;
	static final int CLOSE_CHARGE = 80;
	static final float LAST_DITCH = 0.4F;
	static final double LAST_DITCH_RANGE = 4.0;
	static final int TURN_REST = 70, TURN_REST_MIN = 35;
	/** Each level takes this share off the turn-aside's rest; Ambrose's is this share of the rest. */
	static final float TURN_PER_LEVEL = 0.02F, AMBROSE_TURN = 0.6F;
	static final double STEADY_KEEP = HandExtras.STEADY_KNOCK, UNSHAKEN_KEEP = 0.1;
	static final float FED_BELOW = 0.2F, FED_SHARE = 0.1F;
	static final float BREAKER_BELOW = 0.25F, BREAKER_TIMES = 1.25F, BREAKER_SHIELD_SECONDS = 1.5F;
	static final int PARRY_TICKS = 4;
	static final float OPPORTUNIST = 1.2F, LONG_TIMES = 1.25F;
	static final double LONG_FROM = 8.0, LONG_TO = 24.0;

	/** Game time each keeper's close-in force was last spent. */
	private static final Map<UUID, Long> CLOSE = new HashMap<>();

	private SpiritInstincts() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CLOSE.clear());
	}

	static void forget(UUID id) {
		CLOSE.remove(id);
	}

	private static float health(LivingEntity e) {
		return e.getHealth() / Math.max(1.0F, e.getMaxHealth());
	}

	/** Whether {@code state}'s spirit is the Grue's now (its form, taken, or born to it). */
	private static boolean grue(ServerPlayer player, SpiritState state) {
		return state.toggled(SpiritState.GRUE_FORM) || Grue.taken(player) || Grue.born(state);
	}

	/**
	 * A blow of {@code caster}'s spirit on {@code target} ({@link SpiritFoes#strike}): close-in force, the guard-breaker, and the
	 * growth of its striking. The hurt it deals.
	 */
	static float dealt(ServerLevel level, LivingEntity caster, LivingEntity target, float damage) {
		if (!(caster instanceof ServerPlayer player)) {
			return damage;
		}
		SpiritState state = Spirits.state(player);
		boolean reaper = state == null && ReaperStand.out(player);
		if (state == null && !reaper) {
			return damage;
		}
		float out = damage * SpiritGrowth.strikeTimes(player);
		int kind = reaper ? -1 : state.kind();
		if (reaper || !Grue.born(state) && (kind == Spirits.GRIMSBY || kind == Spirits.VARRO)) {
			long now = level.getGameTime();
			float charge = Math.min(1.0F, (now - CLOSE.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2)) / (float)CLOSE_CHARGE);
			double d = player.distanceTo(target);
			double reach = d <= CLOSE_NEAR ? 1.0 : Math.max(0.0, 1.0 - (d - CLOSE_NEAR) / (CLOSE_FAR - CLOSE_NEAR));
			if (charge > 0.0F && reach > 0.0) {
				out *= 1.0F + (CLOSE_TIMES - 1.0F) * charge * (float)reach;
				CLOSE.put(player.getUUID(), now);
			}
		}
		if ((reaper || kind == Spirits.VARRO && !Grue.born(state) || grue(player, state)) && health(player) < BREAKER_BELOW
			&& (target.isBlocking() || target instanceof Mob)) {
			if (SpiritFoes.breakShield(level, target, BREAKER_SHIELD_SECONDS) || target.isBlocking()) {
				out *= BREAKER_TIMES;
			}
		}
		return out;
	}

	/** p7: a far blow of {@code caster}'s spirit (Varro's javelin, Thessaly's flick and throws) on {@code target}. */
	public static float far(LivingEntity caster, LivingEntity target, float damage) {
		if (!(caster instanceof ServerPlayer player)) {
			return damage;
		}
		SpiritState state = Spirits.state(player);
		if (state == null || Grue.born(state) || state.kind() != Spirits.VARRO && state.kind() != Spirits.THESSALY) {
			return damage;
		}
		float out = damage;
		if (target instanceof Mob mob && mob.getTarget() != null && mob.getTarget() != caster && mob.getTarget().isAlive()) {
			out *= OPPORTUNIST;
		}
		double d = caster.distanceTo(target);
		if (d > LONG_FROM) {
			out *= 1.0F + (LONG_TIMES - 1.0F) * (float)Math.min(1.0, (d - LONG_FROM) / (LONG_TO - LONG_FROM));
		}
		return out;
	}

	/** p2: whether the last-ditch turn-aside turns {@code mob}'s blow on {@code player} now. */
	static boolean lastDitch(ServerPlayer player, Mob mob) {
		return health(player) <= LAST_DITCH && mob.distanceTo(player) <= LAST_DITCH_RANGE;
	}

	/** p2: how long the turn-aside rests after a turn (ticks). */
	static int turnRest(@org.jspecify.annotations.Nullable SpiritState state) {
		if (state == null) {
			// (the Reaper: the plain rest, no level to shorten it)
			return TURN_REST;
		}
		float rest = TURN_REST * (1.0F - TURN_PER_LEVEL * (Math.clamp(state.level(), 1, Spirits.MAX_LEVEL) - 1));
		if (state.kind() == Spirits.AMBROSE) {
			rest *= AMBROSE_TURN;
		}
		return Math.max(TURN_REST_MIN / (state.kind() == Spirits.AMBROSE ? 2 : 1), Math.round(rest));
	}

	/** p3: the share of knockback that gets through to {@code player} (1 for all of it). */
	static double knockKeep(ServerPlayer player) {
		SpiritState state = Spirits.state(player);
		if (state == null && ReaperStand.out(player)) {
			return health(player) < 0.5F ? UNSHAKEN_KEEP : STEADY_KEEP;
		}
		if (state == null || !state.out() || Grue.born(state)) {
			return 1.0;
		}
		boolean steadied = state.kind() == Spirits.VARRO || state.kind() == Spirits.AMBROSE && Ambrose.steady(player);
		if (!steadied) {
			return 1.0;
		}
		return health(player) < 0.5F ? UNSHAKEN_KEEP : STEADY_KEEP;
	}

	/** p4: Ambrose's guard soaked a blow: below {@link #FED_BELOW} health it feeds you. */
	static void guardFed(ServerPlayer player, SpiritState state) {
		if (state.kind() == Spirits.AMBROSE && !Grue.born(state) && health(player) <= FED_BELOW) {
			SpiritStance.refill(player, Mana.max(player) * FED_SHARE);
		}
	}

	/** p6: whether Grimsby's parry is still open {@code since} ticks after the guard came up. */
	static boolean parryOpen(ServerPlayer player, SpiritState state, long since) {
		return state.kind() == Spirits.GRIMSBY && !Grue.born(state) && since >= 0 && since < PARRY_TICKS;
	}
}
