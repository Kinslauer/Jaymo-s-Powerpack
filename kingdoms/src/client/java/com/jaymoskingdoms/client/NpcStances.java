package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FightStances;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Random;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A person's fighting stance on screen ({@link FightStances} decides near or far on the server). Andy (2026-12-08): "it
 * should swap between a few so they dont look so robotic and they should drop the stance to walk or run to close
 * distance". On the pick page: two to four stances per weapon, eased between every few seconds, with weight shifts,
 * re-grips and half steps (c1), from Fiery's clip, the older stance and new ones (c2: {@code tools/gen_npc_stances.py}).
 * <ul>
 * <li>Near and standing: Fiery's own stance first, then one of the {@code npc_<weapon>_stance_N} clips every
 * {@link #SWAP_MIN} to {@link #SWAP_MAX} ticks, never the same one twice running, faded {@link #FADE} ticks.</li>
 * <li>Near and moving: Fiery's moving stance, faded the same.</li>
 * <li>Out of the near band: {@code npc_release} lets the stance go over {@link #RELEASE} ticks, then nothing, so the old carry
 * shows (the blade low at a walk, trailing at a run).</li>
 * <li>Getting its breath ({@link FightStances#BREATHER}): bent over, weapon down, heaving.</li>
 * </ul>
 * Guards fade {@link #GUARD_FADE}; parries, stuns and rolls pass through untouched, and so does anyone who isn't a person.
 */
final class NpcStances {
	static final int FADE = 8, GUARD_FADE = 5, RELEASE = 10;
	static final int SWAP_MIN = 60, SWAP_MAX = 120, FIRST_MIN = 40, FIRST_MAX = 80;
	static final int STANCES = 4;
	/** Forgotten when not looked at for this long (ticks). */
	static final int FORGET = 200;

	private static final class State {
		boolean near;
		int pick = -1;
		long nextSwap, key, releaseUntil, breathKey = -1, seen;
		final Random random;

		State(int id) {
			random = new Random(id * 31L + 7L);
		}
	}

	private static final Int2ObjectOpenHashMap<State> STATES = new Int2ObjectOpenHashMap<>();
	private static long lastPrune;

	private NpcStances() {
	}

	/** Fiery's clip for {@code entity} as a person shows it; the clip itself for anyone else. */
	static FieryMobAnimations.@Nullable Clip adjust(LivingEntity entity, FieryMobAnimations.@Nullable Clip clip) {
		if (!FightStances.person(entity)) {
			return clip;
		}
		long now = entity.level().getGameTime();
		prune(now);
		if (clip == null) {
			STATES.remove(entity.getId());
			return null;
		}
		String group = clip.group();
		if (!group.equals("stance") && !group.equals("guard")) {
			return clip;
		}
		String weapon = weapon(clip.id());
		if (weapon == null) {
			return clip;
		}
		int shown = FightStances.shown(entity);
		State s = STATES.get(entity.getId());
		if (s == null) {
			if (shown == FightStances.FAR) {
				return null;
			}
			s = new State(entity.getId());
			STATES.put(entity.getId(), s);
		}
		s.seen = now;
		if (shown == FightStances.BREATHER) {
			if (s.breathKey < 0) {
				s.breathKey = now;
			}
			s.near = true;
			s.releaseUntil = 0;
			return new FieryMobAnimations.Clip("jaymoskingdoms:npc_" + weapon + "_breather", "stance", s.breathKey, 1.0F, FADE, clip.mirror());
		}
		s.breathKey = -1;
		if (group.equals("guard")) {
			s.near = true;
			s.releaseUntil = 0;
			return new FieryMobAnimations.Clip(clip.id(), group, clip.key(), clip.speed(), GUARD_FADE, clip.mirror());
		}
		if (shown == FightStances.FAR) {
			if (s.near) {
				s.near = false;
				s.pick = -1;
				s.releaseUntil = now + RELEASE;
				s.key = now;
			}
			if (now < s.releaseUntil) {
				return new FieryMobAnimations.Clip("jaymoskingdoms:npc_release", "stance", s.key, 1.0F, FADE, clip.mirror());
			}
			return null;
		}
		if (!s.near) {
			// (taken up: Fiery's own stance first, a turn to another in a while)
			s.near = true;
			s.releaseUntil = 0;
			s.pick = -1;
			s.nextSwap = now + FIRST_MIN + s.random.nextInt(FIRST_MAX - FIRST_MIN + 1);
		}
		if (clip.id().contains("_move_")) {
			return new FieryMobAnimations.Clip(clip.id(), group, clip.key(), clip.speed(), FADE, clip.mirror());
		}
		if (now >= s.nextSwap) {
			int next = s.random.nextInt(STANCES - (s.pick < 0 ? 0 : 1));
			if (s.pick >= 0 && next >= s.pick) {
				next++;
			}
			s.pick = next;
			s.key = now;
			s.nextSwap = now + SWAP_MIN + s.random.nextInt(SWAP_MAX - SWAP_MIN + 1);
		}
		if (s.pick < 0) {
			return new FieryMobAnimations.Clip(clip.id(), group, clip.key(), clip.speed(), FADE, clip.mirror());
		}
		return new FieryMobAnimations.Clip("jaymoskingdoms:npc_" + weapon + "_stance_" + s.pick, "stance", s.key, 1.0F, FADE, clip.mirror());
	}

	/** The weapon in a Fiery stance id ({@code ...fiery_<weapon>_base_pose}), or null. */
	private static @Nullable String weapon(String id) {
		int from = id.indexOf("fiery_");
		if (from < 0) {
			return null;
		}
		from += "fiery_".length();
		int base = id.indexOf("_base_", from), move = id.indexOf("_move_", from);
		int to = base >= 0 ? base : move;
		if (to < 0) {
			return null;
		}
		String weapon = id.substring(from, to);
		return switch (weapon) {
			case "sword", "greatsword", "rapier", "gauntlet" -> weapon;
			default -> null;
		};
	}

	private static void prune(long now) {
		if (now - lastPrune < FORGET && now >= lastPrune) {
			return;
		}
		lastPrune = now;
		STATES.values().removeIf(s -> now - s.seen > FORGET || now < s.seen);
	}
}
