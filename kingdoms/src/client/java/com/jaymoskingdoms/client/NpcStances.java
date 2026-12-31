package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.FightStances;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Random;
import java.util.Set;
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
 * <p>
 * (2026-12-12, {@link FightSkill}) Andy: "the stances should show prowess with the weapon and should require skill to
 * perform effectively". From his picks: every weapon's stance turns this way, a green fighter keeps the old loose carry
 * (no stance, its guard still goes up), and from trained up the eleven stances of our own show the windup over the first
 * blow of a string ({@link #windup}) and the recovery after each ({@code _enter}, {@code _recover}, as a player's).
 */
final class NpcStances {
	static final int FADE = 8, GUARD_FADE = 5, RELEASE = 10;
	static final int SWAP_MIN = 60, SWAP_MAX = 120, FIRST_MIN = 40, FIRST_MAX = 80;
	static final int STANCES = 4;
	/** Every stance with NPC clips of its own ({@code npc_<stance>_stance_N}, {@code _breather}). */
	static final Set<String> ALL = Set.of("sword", "greatsword", "rapier", "gauntlet", "dagger", "claw", "axe", "mace", "haft",
		"staff", "halberd", "poleaxe", "spear", "pole_one", "dual", "longsword", "longsword_one", "greatblade");
	/** The stances with a windup and a recovery (Powers' {@code StanceMotion#OURS}). */
	static final Set<String> OURS = Set.of("dagger", "claw", "axe", "mace", "haft", "staff", "halberd", "poleaxe", "spear",
		"pole_one", "dual", "longsword", "longsword_one", "greatblade");
	/** Powers' {@code StanceMotion}: the windup's ticks, the recovery's, and the gap after which a blow starts a new string. */
	static final int WINDUP = 3, RECOVER = 8, STRING_GAP = 12;
	/** Forgotten when not looked at for this long (ticks). */
	static final int FORGET = 200;

	/** A person's blows on this client, for the windup and the recovery. */
	private static final class Blows {
		boolean swinging, first;
		long started = Long.MIN_VALUE / 2, ended = Long.MIN_VALUE / 2;
		@Nullable String stance;
	}

	private static final Int2ObjectOpenHashMap<Blows> BLOWS = new Int2ObjectOpenHashMap<>();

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
		if (clip.id().contains("_shield_")) {
			// (2026-12-12) a shield stance: a green fighter carries it loose and anyone far from the foe lets it down; the
			// guard (the shield raised) always shows. The stance turns below are for an open off hand.
			if (group.equals("stance") && (!FightSkill.atLeast(entity, FightSkill.TRAINED) || FightStances.shown(entity) == FightStances.FAR)) {
				STATES.remove(entity.getId());
				return null;
			}
			return clip;
		}
		String weapon = weapon(clip.id());
		if (weapon == null) {
			return clip;
		}
		boolean green = !FightSkill.atLeast(entity, FightSkill.TRAINED);
		int shown = FightStances.shown(entity);
		if (green && group.equals("stance")) {
			// (a green fighter: the old loose carry, its guard still raised when it guards)
			STATES.remove(entity.getId());
			return null;
		}
		Blows blows = BLOWS.get(entity.getId());
		if (!green && group.equals("stance") && blows != null && !blows.swinging && OURS.contains(weapon) && weapon.equals(blows.stance)
			&& now - blows.ended >= 0 && now - blows.ended < RECOVER && shown != FightStances.BREATHER) {
			// out of the blow: from its follow-through back into the stance
			return new FieryMobAnimations.Clip("jaymoskingdoms:fiery_" + weapon + "_recover", "recover", blows.ended, 1.0F, 0, clip.mirror());
		}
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

	/**
	 * (MobAnimations, each frame) whether {@code entity}'s swing is playing, and its stance clip ({@code clip}, Fiery's,
	 * null for none): a blow's start and end, for {@link #windup} and the recovery.
	 */
	static void swinging(LivingEntity entity, boolean now, FieryMobAnimations.@Nullable Clip clip) {
		Blows blows = BLOWS.get(entity.getId());
		if (blows == null) {
			if (!now) {
				return;
			}
			blows = new Blows();
			BLOWS.put(entity.getId(), blows);
		}
		long time = entity.level().getGameTime();
		if (now && !blows.swinging) {
			blows.swinging = true;
			blows.first = time - blows.ended > STRING_GAP;
			blows.started = time;
			String weapon = clip == null ? null : weapon(clip.id());
			blows.stance = weapon != null && OURS.contains(weapon) ? weapon : null;
		} else if (!now && blows.swinging) {
			blows.swinging = false;
			blows.ended = time;
		}
	}

	/** The windup drawn over the first {@link #WINDUP} ticks of a string's first blow, from trained up, or null. */
	static FieryMobAnimations.@Nullable Clip windup(LivingEntity entity) {
		Blows blows = BLOWS.get(entity.getId());
		if (blows == null || !blows.swinging || !blows.first || blows.stance == null || !FightSkill.atLeast(entity, FightSkill.TRAINED)
			|| !FightStances.person(entity)) {
			return null;
		}
		long age = entity.level().getGameTime() - blows.started;
		return age >= 0 && age < WINDUP ? new FieryMobAnimations.Clip("jaymoskingdoms:fiery_" + blows.stance + "_enter", "windup",
			blows.started, 1.0F, 0, entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) : null;
	}

	/** The stance in a Fiery stance id ({@code ...fiery_<stance>_base_pose}, {@code _move_guard}, {@code _idle}), or null. */
	private static @Nullable String weapon(String id) {
		int from = id.indexOf("fiery_");
		if (from < 0) {
			return null;
		}
		from += "fiery_".length();
		int to = -1;
		for (String end : new String[] {"_base_", "_move_", "_idle", "_recover"}) {
			int at = id.indexOf(end, from);
			if (at >= 0 && (to < 0 || at < to)) {
				to = at;
			}
		}
		if (to < 0) {
			return null;
		}
		String weapon = id.substring(from, to);
		return ALL.contains(weapon) ? weapon : null;
	}

	private static void prune(long now) {
		if (now - lastPrune < FORGET && now >= lastPrune) {
			return;
		}
		lastPrune = now;
		STATES.values().removeIf(s -> now - s.seen > FORGET || now < s.seen);
		BLOWS.values().removeIf(b -> !b.swinging && (now - b.ended > FORGET || now < b.ended));
	}
}
