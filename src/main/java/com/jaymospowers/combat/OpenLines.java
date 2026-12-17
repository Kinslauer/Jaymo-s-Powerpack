package com.jaymospowers.combat;

import com.jaymospowers.boxing.BoxingEvades;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A blow on the open line (Andy, 2026-12-17: "itd be nice if i threw an attack at a low guarding opponent's head or
 * unguarded torso for increased hit chance and benefit"; his picks g4, g6 and g7). Someone holding a guard line
 * ({@link GuardStances#NPC_LINE}, a person in a fight; or a player in the high or low guard) is open on the lines their guard
 * isn't on. Your string's blow there, on the line of what you aim at:
 * <ul>
 * <li>gets past their raised blade, their parry and their passive blocks (a shield still stops it:
 * {@link GuardStances#blocked}, Kingdoms' {@code MobParry} and {@code MobBlocks});</li>
 * <li>lands {@link #HARDER} as hard and staggers them;</li>
 * <li>at the head, dazes them for {@link #DAZE_TICKS} (as a boxer's head shot does a mob; once in {@link #DAZE_AGAIN}), and
 * with a blade a killing blow there takes the head {@link #HEAD_OFF} as often (only a blade: Andy's g6 note).</li>
 * </ul>
 * Against another player the same, but the startup frames of their guard still parry it ({@link GuardStances#parryShift}).
 * The blow on a person's covered line is stopped whole by their raised guard, and their parry is likelier (Kingdoms).
 * <p>
 * More openings, the same way (Andy's picks a1 to a7), for anyone who guards (a person holding a line, or a player):
 * <ul>
 * <li><b>Whiff</b>: one who swings and misses is open on every line for {@link #WHIFF_TICKS} ({@link #whiffed}; Kingdoms
 * tells it of a person's miss).</li>
 * <li><b>Flank and back</b>: a blow from the side is on the open line; from behind, open and {@link #HARDER} again.</li>
 * <li><b>Guard pressure</b>: {@link #PRESSURE_HITS} blows on the line they cover inside {@link #PRESSURE_TICKS} knock the
 * guard off it, every line open for {@link #KNOCKED_TICKS}.</li>
 * <li><b>Feints</b>: your feint shows its line ({@link #feinted}); a trained person bites on it (Kingdoms'
 * {@code NpcGuardLines}), so the real blow on another line is open.</li>
 * <li><b>Winded</b>: a person getting their breath has their guard down, every line open (Kingdoms, {@link #openAll}).</li>
 * <li>Every open-line hit cracks and sparks brighter, so you know it went in.</li>
 * </ul>
 */
public final class OpenLines {
	/** How much harder a blow on the open line lands (g4: "a quarter harder"). */
	public static final float HARDER = 1.25F;
	/** How hard its stagger is (a flinch's strength, {@link Stagger#stagger}). */
	static final float STAGGER = 1.0F;
	/** A head hit on the open line: the daze (ticks; a boss's no longer than the boxer's cap) and how soon it may come again. */
	static final int DAZE_TICKS = 20, DAZE_AGAIN = 60;
	/** A blade's killing blow at the head on the open line takes the head this much more often. */
	public static final float HEAD_OFF = 1.5F;
	/** How long the open-line hit is remembered for its landing and its kill (ticks). */
	static final int REMEMBER = 4;
	/** A miss leaves the swinger open this long (ticks; a1: half a second). */
	public static final int WHIFF_TICKS = 10;
	/** From further round than this off the way they face it's the side (cosine), and from behind past this. */
	static final double SIDE_COS = 0.5, BACK_COS = -0.5;
	/** Guard pressure: this many blows on the covered line inside this long (ticks) knock the guard off, open this long. */
	static final int PRESSURE_HITS = 3, PRESSURE_TICKS = 60, KNOCKED_TICKS = 20;
	/** How far, and how square in front, a feint not locked on finds who it's shown to. */
	private static final double FEINT_REACH = 5.0;
	private static final double FEINT_CONE = 0.9;
	/** How long a feint's line is shown for a trained foe to bite on (ticks; a4: a second). */
	public static final int FEINT_TICKS = 20;

	/** How a blow comes at a guard's gap: not at all, on the open line, from the side, from behind, or with the guard down. */
	public enum Opening {
		NONE, LINE, SIDE, BACK, WIDE
	}

	/** Bodies open on every line until (game time): a whiff, a guard knocked off, a winded person. */
	private static final Map<UUID, Long> WIDE = new HashMap<>();
	/** Blows on each body's covered line lately (game times), for guard pressure. */
	private static final Map<UUID, long[]> PRESSED = new HashMap<>();

	/** A feint's line shown to a foe: which line, by whom, until when (game time). */
	public record Feint(int line, UUID by, long until) {
	}

	private static final Map<UUID, Feint> FEINTS = new HashMap<>();

	private record Hit(UUID target, long at, boolean head) {
	}

	/** Each striker's last blow on an open line: on whom, when (game time) and whether at the head. */
	private static final Map<UUID, Hit> HITS = new HashMap<>();
	/** When each body was last dazed by a head hit (game time). */
	private static final Map<UUID, Long> DAZED = new HashMap<>();

	private OpenLines() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HITS.clear();
			DAZED.clear();
			WIDE.clear();
			PRESSED.clear();
			FEINTS.clear();
		});
		// (a1) a blow of the string that strikes nothing leaves its thrower open
		com.jaymospowers.combat.strings.StringEngine.onBlow(new com.jaymospowers.combat.strings.StringEngine.Listener() {
			@Override
			public void landed(ServerPlayer player, com.jaymospowers.combat.moves.MoveData.@org.jspecify.annotations.Nullable Move move, int struck) {
				if (struck == 0) {
					whiffed(player);
				}
			}
		});
	}

	// ---- openings ---------------------------------------------------------------------------------------------------

	/** Whether {@code body} guards in a way that has gaps: a person holding a line, or a player. */
	static boolean guards(LivingEntity body) {
		return body instanceof net.minecraft.world.entity.player.Player || GuardStances.holdsLine(body);
	}

	/** How {@code attacker}'s blow on {@code line} comes at {@code victim}'s gaps. */
	public static Opening opening(LivingEntity victim, LivingEntity attacker, int line) {
		if (victim == attacker) {
			return Opening.NONE;
		}
		// (a miss or a breather leaves anyone open, guard line or not)
		Long wide = WIDE.get(victim.getUUID());
		if (wide != null && victim.level().getGameTime() < wide) {
			return Opening.WIDE;
		}
		if (!guards(victim)) {
			return Opening.NONE;
		}
		Vec3 to = new Vec3(attacker.getX() - victim.getX(), 0.0, attacker.getZ() - victim.getZ());
		if (to.lengthSqr() > 1.0E-4) {
			double cos = to.normalize().dot(Vec3.directionFromRotation(0.0F, victim.yBodyRot));
			if (cos <= BACK_COS) {
				return Opening.BACK;
			}
			if (cos < SIDE_COS) {
				return Opening.SIDE;
			}
		}
		return GuardStances.openTo(victim, line) ? Opening.LINE : Opening.NONE;
	}

	/** {@code body} is open on every line for {@code ticks} (public for Kingdoms: a person's miss, a winded person). */
	public static void openAll(LivingEntity body, int ticks) {
		long until = body.level().getGameTime() + ticks;
		WIDE.merge(body.getUUID(), until, Math::max);
		if (WIDE.size() > 512) {
			long now = body.level().getGameTime();
			WIDE.values().removeIf(at -> at <= now);
		}
	}

	/** {@code body} swung and missed: open on every line for {@link #WHIFF_TICKS} (public for Kingdoms). */
	public static void whiffed(LivingEntity body) {
		openAll(body, WHIFF_TICKS);
		if (body instanceof ServerPlayer player) {
			Coaching.whiffed(player);
		}
	}

	/** {@code player} feinted ({@code Fighting#feint}): the line it showed, to the one they're at, for {@link #FEINT_TICKS}. */
	public static void feinted(ServerPlayer player) {
		LivingEntity target = com.jaymospowers.core.LockOn.target(player);
		if (target == null) {
			target = facing(player);
		}
		if (target == null) {
			return;
		}
		Coaching.feinted(player, target);
		FEINTS.put(target.getUUID(), new Feint(GuardStances.playerLine(player, target), player.getUUID(),
			player.level().getGameTime() + FEINT_TICKS));
		if (FEINTS.size() > 256) {
			long now = player.level().getGameTime();
			FEINTS.values().removeIf(f -> f.until() <= now);
		}
	}

	/** Not locked on: whoever is close in front of {@code player}'s look ({@link #FEINT_REACH} blocks, the narrowest cone wins). */
	private static @Nullable LivingEntity facing(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		LivingEntity best = null;
		double bestDot = FEINT_CONE;
		for (LivingEntity near : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(FEINT_REACH),
			e -> e != player && e.isAlive())) {
			Vec3 to = near.getBoundingBox().getCenter().subtract(eye);
			double dist = to.length();
			if (dist < 1.0E-4 || dist > FEINT_REACH) {
				continue;
			}
			double dot = to.scale(1.0 / dist).dot(look);
			if (dot > bestDot) {
				bestDot = dot;
				best = near;
			}
		}
		return best;
	}

	/** The line a feint is showing {@code body} just now (public for Kingdoms' {@code NpcGuardLines}), or {@link Integer#MIN_VALUE}. */
	public static int feintLine(LivingEntity body) {
		Feint feint = FEINTS.get(body.getUUID());
		return feint != null && body.level().getGameTime() < feint.until() ? feint.line() : Integer.MIN_VALUE;
	}

	/** Guard pressure: another blow on {@code victim}'s covered line; the third inside the time knocks it off. */
	private static void pressed(ServerLevel level, LivingEntity victim) {
		long now = level.getGameTime();
		long[] times = PRESSED.computeIfAbsent(victim.getUUID(), id -> new long[PRESSURE_HITS]);
		System.arraycopy(times, 1, times, 0, PRESSURE_HITS - 1);
		times[PRESSURE_HITS - 1] = now;
		if (times[0] > 0 && now - times[0] <= PRESSURE_TICKS) {
			PRESSED.remove(victim.getUUID());
			openAll(victim, KNOCKED_TICKS);
			level.playSound(null, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), SoundEvents.SHIELD_BREAK.value(),
				SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		if (PRESSED.size() > 256) {
			PRESSED.values().removeIf(t -> now - t[PRESSURE_HITS - 1] > PRESSURE_TICKS);
		}
	}

	/**
	 * The damage of {@code player}'s blow on {@code target} ({@code Fighting#damage}): {@link #HARDER} if it comes on the
	 * line their guard leaves open, remembered for its landing.
	 */
	public static float damage(ServerPlayer player, LivingEntity target, float damage) {
		if (target == player) {
			return damage;
		}
		int part = Dismember.aimedPart(player, target);
		int line = GuardStances.playerLine(player, target);
		Opening opening = opening(target, player, line);
		if (opening == Opening.NONE) {
			HITS.remove(player.getUUID());
			if (guards(target) && GuardStances.coveredFrom(target, line)) {
				pressed(player.level(), target);
				Coaching.covered(player);
			}
			return damage;
		}
		HITS.put(player.getUUID(), new Hit(target.getUUID(), player.level().getGameTime(), part == Dismember.HEAD));
		if (HITS.size() > 256) {
			long now = player.level().getGameTime();
			HITS.values().removeIf(hit -> now - hit.at() > REMEMBER);
		}
		// (a2) from behind, a quarter harder again
		return damage * (opening == Opening.BACK ? HARDER * HARDER : HARDER);
	}

	/** Whether {@code player}'s blow landing on {@code target} just now came on their open line. */
	public static boolean open(ServerPlayer player, LivingEntity target) {
		Hit hit = HITS.get(player.getUUID());
		return hit != null && hit.target().equals(target.getUUID()) && player.level().getGameTime() - hit.at() <= REMEMBER;
	}

	/** {@code player}'s blow on {@code target}'s open line landed ({@code Fighting#landed}): the stagger, and at the head the daze. */
	public static void landed(ServerPlayer player, LivingEntity target) {
		Hit hit = HITS.get(player.getUUID());
		if (!open(player, target) || hit == null) {
			return;
		}
		ServerLevel level = player.level();
		Stagger.stagger(level, target, player, player.position(), STAGGER, 0);
		Coaching.openLine(player, target);
		// (a7) it went in: a crack, and a brighter spark than a plain blow's
		double y = target.getY() + target.getBbHeight() * (hit.head() ? 0.88 : 0.6);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, target.getX(), y, target.getZ(), 14, 0.15, 0.15, 0.15, 0.35);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, target.getX(), y, target.getZ(), 10, 0.2, 0.2, 0.2, 0.4);
		level.playSound(null, target.getX(), y, target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, 0.75F);
		level.playSound(null, target.getX(), y, target.getZ(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.7F, 1.3F);
		if (hit.head()) {
			daze(level, target);
		}
	}

	/** A head hit on the open line dazes {@code target} for {@link #DAZE_TICKS}, not again for {@link #DAZE_AGAIN}. */
	private static void daze(ServerLevel level, LivingEntity target) {
		long now = level.getGameTime();
		Long last = DAZED.get(target.getUUID());
		if (last != null && now - last < DAZE_AGAIN) {
			return;
		}
		if (target instanceof ServerPlayer victim) {
			DAZED.put(target.getUUID(), now);
			Fighting.daze(victim, DAZE_TICKS);
		} else if (!target.is(EntityTypeTags.UNDEAD)) {
			DAZED.put(target.getUUID(), now);
			DarktideStatus.stun(target, Mortality.boss(target) ? Math.min(BoxingEvades.BOSS_DAZE, DAZE_TICKS) : DAZE_TICKS);
		} else {
			return;
		}
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8F, 0.7F);
		if (DAZED.size() > 512) {
			DAZED.values().removeIf(at -> now - at >= DAZE_AGAIN);
		}
	}

	/**
	 * How much likelier {@code attacker}'s killing blow takes {@code target}'s head ({@code Dismember}): {@link #HEAD_OFF} if it
	 * was a head hit on their open line, else 1. The caller asks only for a blade.
	 */
	public static float headOff(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof ServerPlayer player)) {
			return 1.0F;
		}
		Hit hit = HITS.get(player.getUUID());
		return hit != null && hit.head() && open(player, target) ? HEAD_OFF : 1.0F;
	}
}
