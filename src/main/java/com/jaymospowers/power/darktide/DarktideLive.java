package com.jaymospowers.power.darktide;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** One Darktide user's running state on the server (not saved, but for Flow: cooldowns start fresh after a restart). */
final class DarktideLive {
	float flow;
	final long[] until = new long[DarktideState.SLOTS];
	final int[] length = new int[DarktideState.SLOTS];

	// guard and parry
	boolean guarding;
	long guardStart = -1L;
	long parryReadyAt;
	long guardLockedUntil;
	long empoweredUntil;
	/** Recent hits blocked on this game tick (so a multi-hit attack doesn't count twice). */
	long lastBlockTick = -1L;

	// Strong attack (hold LMB): Dark Strike charge start (-1: not charging) and whether strong attack is held
	long strikeStart = -1L;
	boolean strongDown;

	/** The tide last synced ({@link DarktideFlow#tide}). */
	int tide;

	// the blade of dark water: until when it lasts without being used (0: none out)
	long bladeUntil;

	// X: since when it's held, not yet told from a tap (-1: not)
	long skillDown = -1L;

	// C: since when it's held (-1: not), and the Maelstrom running
	long ultimateDown = -1L;
	DarktideMaelstrom.@Nullable Dome maelstrom;

	// Z: Veil (ascended, cured)
	boolean veil;

	// Z: shadow harvest (corrupted)
	/** The corpse whose shadow is being taken and since when (-1: none); whether Z is held. */
	int harvesting = -1;
	long harvestStart;
	boolean modeDown;

	// Tide Weapons / Necromancy
	int arms;
	/** Last active weapon form, for Tab quick-swap between two forms. */
	int lastArms = DarktideState.ARMS_DAGGERS;
	/** Maelstrom mode (after the Maelstrom): until when (game time), or -1. */
	long tideMode = -1L;
	long armsSwapAt;
	final List<Integer> risen = new ArrayList<>();
	/** When the risen were last called to heel (sneak + Z at nothing), so a second call sinks them. */
	long heelAt = DarktideTide.NEVER;
	/** The keys of the shadows the open soul menu lists, in its order (null: no menu open). */
	@Nullable List<String> menuKeys;

	// the cure: ticks of Conduit Power in a row
	int conduitTicks;
	/** Whether the cure held last tick (to whisper when it changes). */
	boolean wasCured;
	/** Whether the cure's state has been looked at since joining (no whisper for the state you log in with). */
	boolean cureSeen;
	/** The shade has been warned that dawn is near. */
	boolean dawnWarned;
	/** A shade taking its shadows in: when it's done (game time, -1: not), and where they come from. */
	long absorbAt = -1L;
	java.util.List<net.minecraft.world.phys.Vec3> absorbFrom = java.util.List.of();
	/** Ticks the shade has stood in sunlight. */
	int sunTicks;

	// the dodge (DarktideDodges)
	long rollStart = -1L;
	boolean rollEvaded;
	boolean rollHit;

	// V held (DarktideUnder): since when it's down and not yet told from a tap (-1: not), under the water, in someone's bucket
	long undertowDown = -1L;
	DarktideUnder.@Nullable Under under;
	DarktideUnder.@Nullable Bucket bucket;

	// G with a katana: the blade drawn back (DarktideCrescent)
	DarktideCrescent.@Nullable Windup crescent;

	// R/G/V/B in progress
	@Nullable Undertow undertow;
	@Nullable Pounce pounce;
	@Nullable Barrage barrage;
	@Nullable Dash dash;
	@Nullable Gedan gedan;

	// last HUD sent
	DarktideState.@Nullable Hud sent;

	static final class Undertow {
		final Vec3 to;
		final long at;
		/** Spring tide: who was dragged under with you (entity ids). */
		final List<Integer> dragged = new ArrayList<>();
		/** A risen shadow you trade places with (entity id), or -1: it surfaces where you went under. */
		int swap = -1;
		/** Where you went under. */
		@Nullable Vec3 from;
		/** Stepping to a foe (entity id), or -1: you come up facing it. */
		int foe = -1;

		Undertow(Vec3 to, long at) {
			this.to = to;
			this.at = at;
		}
	}

	static final class Pounce {
		final long start;
		long launched = -1L;
		boolean empowered;

		Pounce(long start) {
			this.start = start;
		}
	}

	static final class Barrage {
		final long start;
		final Set<Integer> held = new HashSet<>();

		Barrage(long start) {
			this.start = start;
		}
	}

	static final class Dash {
		final long start;
		final Vec3 from;
		final Vec3 dir;
		final Set<Integer> hit = new HashSet<>();
		/** The flurry's target (-1: a plain dash), its hits so far. */
		int target = -1;
		int hits;

		Dash(long start, Vec3 from, Vec3 dir) {
			this.start = start;
			this.from = from;
			this.dir = dir;
		}
	}

	static final class Gedan {
		final long start;
		final Vec3 origin;
		final float yaw;
		int stance;
		int parries;
		/** Released: the slashes being dealt (-1: still holding). */
		long released = -1L;
		int seconds;
		final List<Integer> targets = new ArrayList<>();
		int next;

		Gedan(long start, Vec3 origin, float yaw) {
			this.start = start;
			this.origin = origin;
			this.yaw = yaw;
		}
	}
}
