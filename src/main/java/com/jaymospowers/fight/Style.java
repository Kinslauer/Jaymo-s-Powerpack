package com.jaymospowers.fight;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.gear.Greatsword;
import com.jaymospowers.gear.WeaponKind;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How a kind of weapon fights: its clips, how it's held, how long it is and its strokes in order. The greatsword's are
 * Cleave's (DH1120, MIT); the others are ours in the same format, written by {@code tools/gen_fight_clips.py} (Andy's
 * pick c2, 2026-12-25). Each weapon's own length is read off its model ({@code tools/weapon_lengths.py}), so the edge
 * that cuts is the one you see, plus {@link #REACH}.
 */
public enum Style {
	// style(held, length, where the edge starts, how much of your pace it takes, strokes); stroke(duration, peak, recovery, before, after, damage, angle, push)
	GREATSWORD(Grip.HILT, 1.85F, 0.33F, 1.0F, stroke(28, 16, 23, 4, 2, 1.0F, -70.0F, 1.4F), stroke(28, 17, 23, 4, 2, 1.2F, 70.0F, 1.2F)),
	SWORD(Grip.ONE, 0.75F, 0.1F, 0.5F, stroke(14, 8, 11, 2, 1, 1.0F, -45.0F, 0.8F), stroke(14, 8, 11, 2, 1, 1.0F, 45.0F, 0.8F),
		stroke(16, 9, 12, 2, 1, 1.25F, 0.0F, 1.0F)),
	DAGGER(Grip.ONE, 0.45F, 0.05F, 0.25F, stroke(11, 6, 8, 2, 1, 1.0F, -45.0F, 0.5F), stroke(11, 6, 8, 2, 1, 1.0F, 45.0F, 0.5F),
		stroke(12, 6, 9, 2, 2, 1.3F, 0.0F, 0.6F)),
	RAPIER(Grip.ONE, 1.05F, 0.1F, 0.35F, stroke(13, 7, 10, 2, 2, 1.0F, 0.0F, 0.6F), stroke(13, 7, 10, 2, 1, 0.85F, 45.0F, 0.6F),
		stroke(15, 8, 11, 2, 2, 1.3F, 0.0F, 0.9F)),
	AXE(Grip.ONE, 0.6F, 0.1F, 0.7F, stroke(18, 10, 13, 3, 1, 1.0F, -45.0F, 1.0F), stroke(18, 10, 13, 3, 1, 1.0F, 45.0F, 1.0F),
		stroke(20, 11, 14, 3, 1, 1.25F, 0.0F, 1.1F)),
	MACE(Grip.ONE, 0.65F, 0.1F, 0.7F, stroke(18, 10, 13, 3, 1, 1.0F, -45.0F, 1.2F), stroke(18, 10, 13, 3, 1, 1.0F, 45.0F, 1.2F),
		stroke(20, 11, 14, 3, 1, 1.25F, 0.0F, 1.3F)),
	HAMMER(Grip.HILT, 0.8F, 0.1F, 1.0F, stroke(25, 14, 18, 3, 2, 1.0F, -60.0F, 1.6F), stroke(27, 15, 20, 3, 2, 1.3F, 0.0F, 1.6F)),
	STAFF(Grip.HAFT, 1.0F, 0.1F, 0.5F, stroke(14, 8, 11, 2, 1, 1.0F, -45.0F, 1.0F), stroke(14, 8, 11, 2, 1, 1.0F, 45.0F, 1.0F),
		stroke(16, 9, 12, 2, 1, 1.25F, 0.0F, 1.1F)),
	SPEAR(Grip.HAFT, 1.45F, 0.5F, 0.6F, stroke(15, 8, 11, 2, 2, 1.0F, 0.0F, 0.8F), stroke(15, 8, 11, 2, 2, 1.0F, 0.0F, 0.8F),
		stroke(18, 10, 13, 3, 1, 0.9F, -45.0F, 1.2F)),
	POLEARM(Grip.HAFT, 1.45F, 0.4F, 0.9F, stroke(21, 12, 15, 3, 1, 1.0F, -60.0F, 1.2F), stroke(21, 12, 15, 3, 1, 1.0F, 60.0F, 1.2F),
		stroke(23, 13, 16, 3, 1, 1.25F, 0.0F, 1.3F)),
	/**
	 * Bare hands ({@link Fists#punch}): straight, straight, hook, uppercut, uppercut, hook, the off hand's and the main's in turn. Its
	 * ticks are its clips' own; how long a punch really takes is {@link Fists#cycle}'s.
	 */
	FIST(Grip.FISTS, 0.0F, -0.3F, 0.25F, stroke(7, 3, 4, 1, 1, 1.0F, 0.0F, 0.25F), stroke(7, 3, 4, 1, 1, 1.0F, 0.0F, 0.25F),
		stroke(7, 3, 4, 1, 1, 1.0F, 45.0F, 0.25F), stroke(7, 3, 4, 1, 1, 1.0F, 0.0F, 0.6F),
		stroke(7, 3, 4, 1, 1, 1.0F, 0.0F, 0.6F), stroke(7, 3, 4, 1, 1, 1.0F, -45.0F, 0.25F),
		// then what a style or a power's art throws besides ({@link Fists}, in its order): the kicks, off the lead (off) leg or the rear one
		kick(Motion.ROUNDHOUSE, true, 45.0F, 0.4F), kick(Motion.REAR_ROUNDHOUSE, false, -45.0F, 0.4F), kick(Motion.BACK_KICK, false, 0.0F, 0.9F),
		kick(Motion.TORNADO_KICK, false, -45.0F, 0.8F), kick(Motion.FRONT_KICK, false, 0.0F, 0.6F), kick(Motion.SIDE_KICK, true, 0.0F, 0.8F),
		kick(Motion.AXE_KICK, false, 0.0F, 0.2F), kick(Motion.HOOK_KICK, false, 45.0F, 0.5F), kick(Motion.FLYING_SIDE_KICK, true, 0.0F, 0.9F),
		kick(Motion.KNEE, false, 0.0F, 0.2F), kick(Motion.LEG_SWEEP, false, -45.0F, 0.0F), kick(Motion.CRESCENT_KICK, false, -45.0F, 0.2F),
		kick(Motion.FLYING_DOUBLE_KICK, false, 0.0F, 1.0F),
		// and a power's hand strokes
		art(Motion.ELBOW, -45.0F, 0.3F), art(Motion.PALM, 0.0F, 0.6F), art(Motion.DOUBLE_PALM, 0.0F, 0.9F), art(Motion.DRAGON_FIST, 0.0F, 0.6F),
		// and a Solmeri's ({@link KinStrings})
		kin(Motion.LEAD_ELBOW, true, 35.0F, 0.45F, KinStrings.ELBOW_DAMAGE), kin(Motion.REAR_ELBOW, false, -35.0F, 0.45F, KinStrings.ELBOW_DAMAGE),
		kin(Motion.BACKFIST, true, -45.0F, 0.35F, KinStrings.BACKFIST_DAMAGE));

	/** How far past the drawn tip a blow still lands (blocks), for the step nobody takes: the trail is drawn out to it. */
	public static final float REACH = 0.4F;
	/** How much further a spear's thrust or a punch carries (a rapier's and a quarterstaff's half as far), for the lunge behind it. */
	public static final float LUNGE = 0.5F;
	/** Every kind but the bare hand: those with a weapon to them. */
	public static final java.util.List<Style> WEAPONS = java.util.Arrays.stream(values()).filter(style -> style != FIST).toList();
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");

	public final Grip grip;
	/** How long it is past the grip when the item's own length isn't known, and where its edge starts (blocks). */
	public final float length, edgeFrom;
	/** How much a swing of it holds you back: 1 for a greatsword's full weight. */
	public final float drag;
	final String stringId = "fight/" + name().toLowerCase(Locale.ROOT);
	public final Move[] moves;
	public final Move rising, aerial, aerialCombo, plunge;
	public final Map<Motion, Clip> clips;

	Style(Grip grip, float length, float edgeFrom, float drag, Stroke... strokes) {
		this.grip = grip;
		this.length = length;
		this.edgeFrom = edgeFrom;
		this.drag = drag;
		this.moves = new Move[strokes.length];
		boolean fists = grip == Grip.FISTS;
		for (int i = 0; i < strokes.length; i++) {
			Stroke s = strokes[i];
			this.moves[i] = s.clip != null ? new Move(i, s.clip, Motion.BARE_RECOVERY, s.duration, s.peak, s.recovery, s.before, s.after, s.damage, s.angle, s.push, s.off)
				: new Move(i, i == 0 ? Motion.ATTACK_01 : i == 1 ? Motion.ATTACK_02 : i == 2 ? Motion.ATTACK_03 : i == 3 ? Motion.ATTACK_04 : i == 4 ? Motion.ATTACK_05 : Motion.ATTACK_06,
				i == 0 ? Motion.RECOVERY_01 : i == 1 ? Motion.RECOVERY_02 : i == 2 ? Motion.RECOVERY_03 : i == 3 ? Motion.RECOVERY_04 : i == 4 ? Motion.RECOVERY_05 : Motion.RECOVERY_06, s.duration, s.peak, s.recovery,
				s.before, s.after, s.damage, s.angle, s.push, fists && i % 2 == 0);
		}
		int n = strokes.length;
		// (a launch, an air blow and a plunge are thrown at a weapon's pace, a dagger's: only the string is a flurry)
		Stroke base = fists ? stroke(12, 6, 8, 2, 2, 1.0F, 0.0F, 0.5F) : strokes[0];
		boolean great = grip == Grip.HILT && base.duration == 28;
		int rDur = great ? 26 : base.duration;
		int rPeak = great ? 12 : base.peak;
		int rRec = great ? 16 : base.recovery;
		int aDur = great ? 30 : base.duration + 2;
		int aPeak = great ? 14 : base.peak + 1;
		int a2Peak = great ? 15 : base.peak + 1;
		int aRec = great ? 16 : base.recovery;
		this.rising = new Move(n, Motion.RISING_ATTACK, Motion.RECOVERY_01, rDur, rPeak, rRec, base.before, base.after, 1.0F, 0.0F, 0.0F, false);
		this.aerial = new Move(n + 1, Motion.AERIAL_ATTACK, Motion.RECOVERY_01, aDur, aPeak, aRec, base.before, base.after, 1.0F, -70.0F, 0.8F, false);
		this.aerialCombo = new Move(n + 2, Motion.AERIAL_ATTACK_COMBO, Motion.RECOVERY_02, aDur, a2Peak, aRec, base.before, base.after, 1.15F, 70.0F, 0.8F, fists);
		this.plunge = new Move(n + 3, Motion.PLUNGE, Motion.PLUNGE_RECOVERY, 17, 11, 32, 0, 6, 1.2F, 0.0F, 0.9F, false);
		this.clips = BodyClips.load(name().toLowerCase(Locale.ROOT));
	}

	private record Stroke(int duration, int peak, int recovery, int before, int after, float damage, float angle, float push, @Nullable Motion clip, boolean off) {
	}

	/** A bare fighter's stroke with a clip named for it. */
	private static Stroke kick(Motion clip, boolean off, float angle, float push) {
		return new Stroke(10, 5, 5, 1, 1, Fists.KICK_DAMAGE, angle, push, clip, off);
	}

	private static Stroke art(Motion clip, float angle, float push) {
		return new Stroke(10, 5, 5, 1, 1, 1.0F, angle, push, clip, false);
	}

	/** As quick a clip as a punch's: how long it really takes is {@link KinStrings#slowness}'s. */
	private static Stroke kin(Motion clip, boolean off, float angle, float push, float damage) {
		return new Stroke(7, 3, 5, 1, 1, damage, angle, push, clip, off);
	}

	private static Stroke stroke(int duration, int peak, int recovery, int before, int after, float damage, float angle, float push) {
		return new Stroke(duration, peak, recovery, before, after, damage, angle, push, null, false);
	}

	/** The stroke that follows {@code move} in the string, or null after the last. */
	public @Nullable Move after(Move move) {
		return move.index() + 1 < (this == FIST ? Fists.PUNCHES : this.moves.length) ? this.moves[move.index() + 1] : null;
	}

	/** Any move of this style by index (0..moves.length-1 ground, then rising, aerial, aerialCombo, plunge). */
	public @Nullable Move move(int index) {
		if (index >= 0 && index < this.moves.length) {
			return this.moves[index];
		}
		return switch (index - this.moves.length) {
			case 0 -> this.rising;
			case 1 -> this.aerial;
			case 2 -> this.aerialCombo;
			case 3 -> this.plunge;
			default -> null;
		};
	}

	/** Whether {@code move} is an aerial slash of this style. */
	public boolean isAerial(@Nullable Move move) {
		return move == this.aerial || move == this.aerialCombo;
	}

	/** The style {@code stack} fights in, or null if it isn't a weapon of the new core's (bare hands and fist gear: {@link Fists#style}; tools). */
	public static @Nullable Style of(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		if (Greatsword.is(stack)) {
			return GREATSWORD;
		}
		if (!FightModules.WEAPONS || WeaponKind.carry(stack) == null) {
			return null;
		}
		WeaponKind kind = WeaponKind.of(stack);
		return kind == null ? null : switch (kind) {
			case DAGGER, CLAW -> DAGGER;
			case FIST -> null;
			case SWORD -> SWORD;
			case RAPIER -> RAPIER;
			case GREATSWORD -> GREATSWORD;
			case AXE -> AXE;
			case MACE -> MACE;
			case HAMMER -> HAMMER;
			case STAFF -> STAFF;
			case POLEARM, POLEHAMMER -> POLEARM;
			case SPEAR -> SPEAR;
		};
	}

	/** How far from the grip {@code stack}'s tip is drawn (blocks at a player's size). */
	public float drawnLength(ItemStack stack) {
		if (Greatsword.is(stack)) {
			return this.length;
		}
		Float known = Lengths.BY_ID.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		return known == null ? this.length : known;
	}

	/** How far from the grip a blow of {@code stack} lands (blocks at a player's size). */
	public float edgeTo(ItemStack stack) {
		return drawnLength(stack) + REACH + (this == SPEAR || this == FIST ? LUNGE : this == RAPIER || this == STAFF ? LUNGE / 2 : 0.0F);
	}

	/** Each weapon's length as its model draws it in the hand (tools/weapon_lengths.py). */
	private static final class Lengths {
		static final Map<String, Float> BY_ID = read();

		private static Map<String, Float> read() {
			Map<String, Float> all = new HashMap<>();
			try (InputStream in = Style.class.getResourceAsStream("/assets/jaymospowers/fight/weapon_lengths.json")) {
				if (in != null) {
					JsonObject data = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
					data.entrySet().forEach(e -> all.put(e.getKey(), e.getValue().getAsFloat()));
				}
			} catch (Exception e) {
				LOG.error("Couldn't read the weapons' lengths", e);
			}
			return all;
		}
	}
}
