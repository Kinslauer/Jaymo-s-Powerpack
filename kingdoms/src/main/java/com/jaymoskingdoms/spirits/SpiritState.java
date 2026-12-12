package com.jaymoskingdoms.spirits;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * (0.7.245) A mana spirit's bond with its keeper. Andy: "the ones with personalities can kick in on their own to assist you
 * ... all can be upgraded and leveled". Saved, kept through death and synced to everyone (the viewers draw the arms).
 * {@code kind} is {@link Spirits#GRIMSBY}...{@link Spirits#QUIET}; {@code level} 1-{@link Spirits#MAX_LEVEL} with its
 * {@code xp}; {@code bond} 0-{@link Spirits#MAX_BOND}; {@code out} whether it is conjured; {@code move} the selected move
 * (an index into the player's move list); {@code show} packs the game time, whether the blow is told ({@link #told()}), how
 * far the arm reaches out (whole blocks, 0-31, {@link #reach()}) and a {@link Poses} id, the pose the arms hold
 * now; {@code arms} is 1, or 2 from bond {@link Spirits#TWO_ARMS_BOND}; {@code scale} is the size of the arms times 100
 * (100 is the spirit's own size; the Quiet One is conjured at a new size each time: 50 to 300, see {@link Spirit#size(SpiritState)});
 * {@code toggles} is a bitmask of the toggle moves that are on ({@link #STEADY}, {@link #ECHO}, {@link #ARMOUR}), so the HUD can say so.
 */
public record SpiritState(int kind, int level, int xp, int bond, boolean out, int move, long show, int arms, int scale, int toggles) {
	public static final Codec<SpiritState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("kind", 0).forGetter(SpiritState::kind),
			Codec.INT.optionalFieldOf("level", 1).forGetter(SpiritState::level),
			Codec.INT.optionalFieldOf("xp", 0).forGetter(SpiritState::xp),
			Codec.INT.optionalFieldOf("bond", 0).forGetter(SpiritState::bond),
			Codec.BOOL.optionalFieldOf("out", false).forGetter(SpiritState::out),
			Codec.INT.optionalFieldOf("move", 0).forGetter(SpiritState::move),
			Codec.LONG.optionalFieldOf("show", 0L).forGetter(SpiritState::show),
			Codec.INT.optionalFieldOf("arms", 1).forGetter(SpiritState::arms),
			Codec.INT.optionalFieldOf("scale", 100).forGetter(SpiritState::scale),
			Codec.INT.optionalFieldOf("toggles", 0).forGetter(SpiritState::toggles))
		.apply(i, SpiritState::new));

	public static final StreamCodec<ByteBuf, SpiritState> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, SpiritState::kind,
		ByteBufCodecs.VAR_INT, SpiritState::level,
		ByteBufCodecs.VAR_INT, SpiritState::xp,
		ByteBufCodecs.VAR_INT, SpiritState::bond,
		ByteBufCodecs.BOOL, SpiritState::out,
		ByteBufCodecs.VAR_INT, SpiritState::move,
		ByteBufCodecs.VAR_LONG, SpiritState::show,
		ByteBufCodecs.VAR_INT, SpiritState::arms,
		ByteBufCodecs.VAR_INT, SpiritState::scale,
		ByteBufCodecs.VAR_INT, SpiritState::toggles,
		SpiritState::new);

	/** {@link #toggles} bits: Ambrose's steady hands, the Quiet One's echo strike, the shared spirit armour. */
	public static final int STEADY = 1, ECHO = 2, ARMOUR = 4;
	/** (0.7.468) Grue Form on (a toggle like the others); and, kept through every summon, that the keeper subjugated the Grue ({@link GrueTrial}). */
	public static final int GRUE_FORM = 8, MASTERED = 256;
	/** (Andy, 2026-11-01) Thessaly's mana wings spread ({@link ThessalyWings}): the keeper can hover. */
	public static final int WINGS = 16;
	/** Two as One is on ({@link AsOne}): the spirit fights through its keeper, and its figure stands full over them. */
	public static final int AS_ONE = 32;
	/** (spirit-stands f1) Grimsby has shed his cloak ({@link GrimsbyDuel}): faster, and every blow on his keeper lands harder. */
	public static final int CLOAK = 64;
	/**
	 * Kept through every summon, like {@link #MASTERED}: the spirit is the Grue itself, come to a vampire who had no spirit of
	 * their own when they turned ({@link Grue#born}, Andy 2026-12-02: the Grue is "the primary spirit for vampires who have not
	 * encountered the spirits before turning").
	 */
	public static final int GRUE_BORN = 512;

	/** A fresh spirit of {@code kind}: level 1, {@code bond} to start. */
	public static SpiritState fresh(int kind, int bond) {
		return new SpiritState(kind, 1, 0, bond, false, 0, 0L, bond >= Spirits.TWO_ARMS_BOND ? 2 : 1, 100, 0);
	}

	public SpiritState withLevel(int value, int xpLeft) {
		return new SpiritState(kind, value, xpLeft, bond, out, move, show, arms, scale, toggles);
	}

	public SpiritState withXp(int value) {
		return new SpiritState(kind, level, value, bond, out, move, show, arms, scale, toggles);
	}

	/** Bond set (clamped), the arms following it. */
	public SpiritState withBond(int value) {
		int b = Math.clamp(value, 0, Spirits.MAX_BOND);
		return new SpiritState(kind, level, xp, b, out, move, show, b >= Spirits.TWO_ARMS_BOND ? 2 : 1, scale, toggles);
	}

	public SpiritState withOut(boolean value) {
		return new SpiritState(kind, level, xp, bond, value, move, show, arms, scale, toggles);
	}

	public SpiritState withMove(int value) {
		return new SpiritState(kind, level, xp, bond, out, value, show, arms, scale, toggles);
	}

	/** The arms hold {@code pose} from game time {@code now}. */
	public SpiritState withShow(long now, int pose) {
		return withShow(now, pose, 0.0);
	}

	/** The arms hold {@code pose} from game time {@code now}, the hand reaching out {@code blocks} (0 for not at all; at most 31). */
	public SpiritState withShow(long now, int pose, double blocks) {
		return withShow(now, pose, blocks, false);
	}

	/**
	 * As {@link #withShow(long, int, double)}, and {@code told}: the blow waits for its long wind-up before it lands
	 * ({@link Poses#TELL_HIT}), so the arms wind it up for that long.
	 */
	public SpiritState withShow(long now, int pose, double blocks, boolean told) {
		long reach = Math.clamp(Math.round(blocks), 0L, (long)MAX_REACH);
		return new SpiritState(kind, level, xp, bond, out, move, (now << 12) | (told ? 1L << 11 : 0L) | (reach << 6) | pose, arms, scale, toggles);
	}

	/** Whether the blow {@link #show} holds is told: wound up for {@link Poses#TELL_WIND} ticks, landing at {@link Poses#TELL_HIT}. */
	public boolean told() {
		return (show >> 11 & 1L) != 0L;
	}

	/** The most whole blocks {@link #reach()} holds. */
	public static final int MAX_REACH = 31;

	/** How far the hand reaches out for the pose {@link #show} holds (whole blocks; 0 for a pose that stays by its keeper). */
	public int reach() {
		return (int)((show >> 6) & 31L);
	}

	/** The size of the arms set to {@code value} (times 100). */
	public SpiritState withScale(int value) {
		return new SpiritState(kind, level, xp, bond, out, move, show, arms, value, toggles);
	}

	/** Toggle {@code bit} ({@link #STEADY}, {@link #ECHO}, {@link #ARMOUR}) set {@code on}, or every toggle off with {@code bit} 0. */
	public SpiritState withToggle(int bit, boolean on) {
		// (0.7.468) clearing the toggles never clears MASTERED (nor GRUE_BORN)
		int t = bit == 0 ? toggles & (MASTERED | GRUE_BORN) : on ? toggles | bit : toggles & ~bit;
		return new SpiritState(kind, level, xp, bond, out, move, show, arms, scale, t);
	}

	/** Whether toggle {@code bit} is on. */
	public boolean toggled(int bit) {
		return (toggles & bit) != 0;
	}

	/** The pose {@link #show} holds. */
	public int pose() {
		return (int)(show & 63L);
	}

	/** The game time {@link #show} was stamped. */
	public long shownAt() {
		return show >> 12;
	}
}
