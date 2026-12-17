package com.jaymospowers.client.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (2026-12-12) A weapon stance's idle, and its way into and out of a blow ({@code tools/gen_weapon_stances.py}, the
 * {@code _idle}, {@code _enter} and {@code _recover} clips). Andy: "idle and transition animations into and out of
 * attacks for each stance"; from the previews he picked a windup before the first blow of a string only, a breathing
 * idle, and the eleven stances of our own (Fiery's sword, rapier, greatsword and gauntlet keep theirs).
 *
 * <p>Better Combat keeps its own windup. Other strings use the first few ticks of their first swing
 * ({@link FieryAnimations}'s top layer), when it begins, so the hit lands when it always did; the recovery plays on the
 * stance's own layer once the swing is over, from the follow-through back into the stance; and once the stance has
 * stepped in and stands still, its breathing loop takes over.
 */
final class StanceMotion {
	/** The stances with an idle, a windup and a recovery of their own. */
	static final Set<String> OURS = Set.of("dagger", "claw", "axe", "mace", "haft", "staff", "halberd", "poleaxe", "spear",
		"pole_one", "dual", "iai", "iai_drawn", "kendo_chudan", "kendo_jodan", "kendo_gedan", "kendo_hasso", "kendo_waki", "longsword", "longsword_one", "greatblade");
	/** Ticks a stance's feet take to step in ({@code STEP_IN}); its breathing starts after them. */
	static final int SETTLE = 5;
	/** Ticks of the windup ({@code ENTER}, 0.15 s). */
	static final int WINDUP = 3;
	/** Ticks of the recovery ({@code RECOVER}, 0.4 s). */
	static final int RECOVER = 8;
	/** Ticks without a blow after which the next one starts a new string, and so gets the windup. */
	static final int STRING_GAP = 12;

	private static final class Track {
		boolean attacking;
		long started = Long.MIN_VALUE / 2, ended = Long.MIN_VALUE / 2;
		@Nullable String windup, recover, base;
		long since;
	}

	private static final Map<Integer, Track> TRACKS = new HashMap<>();

	private StanceMotion() {
	}

	private static Track track(LivingEntity entity) {
		if (TRACKS.size() > 512) {
			TRACKS.clear();
		}
		return TRACKS.computeIfAbsent(entity.getId(), id -> new Track());
	}

	/**
	 * Whether {@code entity} is swinging this tick, and in which stance (null: none of ours). Safe to call more than once
	 * a tick: only a change is kept.
	 */
	static void attacking(LivingEntity entity, boolean now, @Nullable String stance) {
		attacking(entity, now, stance, null);
	}

	/**
	 * {@link #attacking(LivingEntity, boolean, String)}, with {@code from} the clip of a long or hanging guard held lowered
	 * the blow starts from (2026-12-15, Andy: "throw attacks from there"): the string's first ticks hold that pose instead
	 * of the stance's windup, so the blade leaves from where it was.
	 */
	static void attacking(LivingEntity entity, boolean now, @Nullable String stance, @Nullable String from) {
		Track track = track(entity);
		long time = entity.level().getGameTime();
		if (now && !track.attacking) {
			track.attacking = true;
			boolean first = time - track.ended > STRING_GAP;
			track.started = time;
			track.windup = from != null ? from : first && stance != null && OURS.contains(stance) ? "fiery_" + stance + "_enter" : null;
		} else if (!now && track.attacking) {
			track.attacking = false;
			track.ended = time;
			track.recover = stance != null && OURS.contains(stance) ? stance : null;
		}
	}

	/** The windup clip to draw over the first blow of a string, while it lasts; null otherwise. */
	static @Nullable String windup(LivingEntity entity) {
		Track track = TRACKS.get(entity.getId());
		if (track == null || track.windup == null || !track.attacking) {
			return null;
		}
		long age = entity.level().getGameTime() - track.started;
		return age >= 0 && age < WINDUP ? track.windup : null;
	}

	/** The tick the windup under way began (its clip's key). */
	static long windupAt(LivingEntity entity) {
		Track track = TRACKS.get(entity.getId());
		return track == null ? 0L : track.started;
	}

	/** The stance recovering from a blow just ended ({@code stance} still held), or null. */
	static @Nullable String recovering(LivingEntity entity, String stance) {
		Track track = TRACKS.get(entity.getId());
		if (track == null || track.attacking || !stance.equals(track.recover)) {
			return null;
		}
		long age = entity.level().getGameTime() - track.ended;
		return age >= 0 && age < RECOVER ? stance : null;
	}

	/** The tick the last blow ended (the recovery's key). */
	static long ended(LivingEntity entity) {
		Track track = TRACKS.get(entity.getId());
		return track == null ? 0L : track.ended;
	}

	/**
	 * The clip to play for a stance standing still at rest ({@code base}, its {@code _base_pose}): once its feet have
	 * stepped in, or straight after a recovery (they're planted already), the breathing loop instead.
	 */
	static String settled(LivingEntity entity, String stance, String base) {
		if (!OURS.contains(stance)) {
			return base;
		}
		Track track = track(entity);
		long time = entity.level().getGameTime();
		if (!base.equals(track.base)) {
			track.base = base;
			track.since = time - track.ended <= RECOVER + 1 ? time - SETTLE : time;
		}
		return time - track.since >= SETTLE ? "fiery_" + stance + "_idle" : base;
	}

	/** Anything else shown: the next rest starts its step in afresh. */
	static void moved(LivingEntity entity) {
		Track track = TRACKS.get(entity.getId());
		if (track != null) {
			track.base = null;
		}
	}
}
