package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.KMth;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * What a shadowboxer throws, and when (shared by the server's swishes and every client's pose, MeditatePose). He runs
 * through combos one after another with a breath between. The basic one is a step-in jab, a reverse punch, a jab and a
 * kick that alternates: a high kick tipped at the hip, then a side kick. Six more unlock as he unlocks abilities
 * ({@link #COMBOS_AT}), drawn from the Z Fighter's martial-arts set ({@link ShadowArts}), so practice looks like the
 * fight: those blows ({@link Step#art}) are drawn by ShadowArtsPose over MeditatePose.
 */
public final class Shadowbox {
	/** Ticks a beat: a punch takes one, a kick two. */
	public static final int BEAT = 9;
	/** How far into a move its blow lands (0-1): the swish plays then. */
	public static final float STRIKE = 0.42F;

	/** Lead = left (left foot forward), rear = right. */
	public enum Move {
		JAB(false), CROSS(false), LEAD_HOOK(false), REAR_HOOK(false), LEAD_UPPERCUT(false), REAR_UPPERCUT(false), REAR_ELBOW(false),
		REAR_KNEE(true), TEEP(true), HIP_KICK(true), LEAD_HIP_KICK(true), SIDE_KICK(true), LEAD_SIDE_KICK(true), LOW_KICK(true),
		SPIN_BACK_KICK(true), AXE_KICK(true);

		public final boolean kick;

		Move(boolean kick) {
			this.kick = kick;
		}

		public int ticks() {
			return kick ? BEAT * 2 : BEAT;
		}
	}

	/**
	 * One blow of a combo: a shadowboxing move of its own ({@code art} -1), or a move of the martial-arts set
	 * ({@code art}, a {@link ShadowArts} move) with a plain stand-in {@code move} for the swish and MeditatePose's
	 * underlay (a jab for a hand, a knee for a leg: neither turns or tips the body).
	 */
	private record Beat(Move move, int art) {
		int ticks() {
			return art < 0 ? move.ticks() : artTicks(art);
		}
	}

	private static Beat own(Move move) {
		return new Beat(move, -1);
	}

	private static Beat art(int art) {
		return new Beat(ShadowArts.kick(art) ? Move.REAR_KNEE : Move.JAB, art);
	}

	/** A martial-arts move's beats: kicks and the two heavy hand moves take two. */
	private static int artTicks(int art) {
		return ShadowArts.kick(art) || art == ShadowArts.DOUBLE_PALM || art == ShadowArts.DRAGON_FIST ? BEAT * 2 : BEAT;
	}

	/** The two basics: the kick alternates between them. */
	private static final Beat[] BASIC_HIP = {art(ShadowArts.JAB), art(ShadowArts.REVERSE_PUNCH), art(ShadowArts.JAB), own(Move.HIP_KICK)};
	private static final Beat[] BASIC_SIDE = {art(ShadowArts.JAB), art(ShadowArts.REVERSE_PUNCH), art(ShadowArts.JAB), own(Move.SIDE_KICK)};
	/** The six that unlock, in order: the hold combo's strings in pieces. */
	private static final Beat[][] UNLOCKS = {
		{art(ShadowArts.JAB), art(ShadowArts.REVERSE_PUNCH), art(ShadowArts.ELBOW), art(ShadowArts.CHI_PALM)},
		{art(ShadowArts.JAB), art(ShadowArts.REVERSE_PUNCH), art(ShadowArts.FRONT_KICK), art(ShadowArts.ROUNDHOUSE)},
		{art(ShadowArts.RISING_KNEE), art(ShadowArts.LEG_SWEEP), art(ShadowArts.AXE_KICK)},
		{art(ShadowArts.REVERSE_PUNCH), art(ShadowArts.ELBOW), art(ShadowArts.SPIN_BACK_KICK)},
		{art(ShadowArts.CRESCENT_KICK), art(ShadowArts.SPIN_HOOK_KICK), art(ShadowArts.DOUBLE_PALM)},
		{art(ShadowArts.JAB), art(ShadowArts.FLYING_KNEE), art(ShadowArts.FLYING_DOUBLE_KICK), art(ShadowArts.DRAGON_FIST)},
	};

	/** Playlists by combos unlocked (0-6): the hip-kick basic, half the unlocked, the side-kick basic, the rest. */
	private static final Beat[][][] PLAYLISTS = new Beat[UNLOCKS.length + 1][][];
	private static final int[] LENGTHS = new int[UNLOCKS.length + 1];

	static {
		for (int n = 0; n <= UNLOCKS.length; n++) {
			int half = (n + 1) / 2;
			Beat[][] list = new Beat[n + 2][];
			int i = 0;
			list[i++] = BASIC_HIP;
			for (int c = 0; c < half; c++) {
				list[i++] = UNLOCKS[c];
			}
			list[i++] = BASIC_SIDE;
			for (int c = half; c < n; c++) {
				list[i++] = UNLOCKS[c];
			}
			PLAYLISTS[n] = list;
			int length = 0;
			for (Beat[] combo : list) {
				length += BEAT;
				for (Beat beat : combo) {
					length += beat.ticks();
				}
			}
			LENGTHS[n] = length;
		}
	}

	/**
	 * The move being thrown, {@code into} ticks in out of {@code length}; a null move is the breath between combos.
	 * {@code art} is the martial-arts move it really is ({@link ShadowArts}'s numbering), or -1 for a move of its own.
	 */
	public record Step(@Nullable Move move, int into, int length, int art) {
		public float progress(float partialTicks) {
			return KMth.clamp((into + partialTicks) / (float)length, 0.0F, 1.0F);
		}
	}

	private Shadowbox() {
	}

	/** Every combo past the basic ones: what everyone shadowboxes in Kitchen. */
	public static final int ALL = 6;

	/** Where he is {@code ticks} into shadowboxing with {@code combos} combos unlocked. */
	public static Step step(long ticks, int combos) {
		int n = KMth.clamp(combos, 0, UNLOCKS.length);
		int t = (int)Math.floorMod(ticks, (long)LENGTHS[n]);
		for (Beat[] combo : PLAYLISTS[n]) {
			if (t < BEAT) {
				return new Step(null, t, BEAT, -1);
			}
			t -= BEAT;
			for (Beat beat : combo) {
				if (t < beat.ticks()) {
					return new Step(beat.move(), t, beat.ticks(), beat.art());
				}
				t -= beat.ticks();
			}
		}
		return new Step(null, 0, BEAT, -1);
	}
}
