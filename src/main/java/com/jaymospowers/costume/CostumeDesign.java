package com.jaymospowers.costume;

import com.jaymospowers.core.wet.Charred;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Base64;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.Nullable;

/**
 * (0.11.66) One costume, as designed at the Costume Table: its name, body cut, two dye colours, what covers the head, the
 * cape, and a 16x16 emblem for the chest. It rides on the costume item ({@link Costume#DESIGN}) and, once put on, on the
 * player ({@link Costume#WORN}); everything that draws or reads a costume works from this alone.
 * <p>
 * (0.17.60) The {@link #kit} adds a trim colour and gloves, boots, a belt, a helmet and head fins.
 * <p>
 * The costume's wear ({@link #integrity}, 1 whole down to 0, when it is rags and gone: {@link CostumeWear}) and whether a
 * symbiote has made it its own suit ({@link #organic}: it never wears out) ride on the design too, so a torn costume stays
 * torn wherever it goes (and a {@link #burnt} one burnt, {@link Charred}): taken off, on a stand, on a corpse, worn by a gifted villager.
 * <p>
 * The emblem is packed: each pixel is one of {@link #EMBLEM_COLOURS} palette entries (3 bits), 256 pixels in 96 bytes,
 * kept as Base64 (128 characters), or empty for a blank emblem.
 */
public record CostumeDesign(String name, Cut cut, DyeColor primary, DyeColor secondary, Mask mask, Cape cape, String emblem, CostumeKit kit,
	float integrity, boolean organic, int burnt) {
	/** The longest name a costume can have. */
	public static final int MAX_NAME = 24;
	/** The emblem's size, in pixels each way. */
	public static final int EMBLEM_SIZE = 16;
	public static final int EMBLEM_PIXELS = EMBLEM_SIZE * EMBLEM_SIZE;
	/** Palette entries a pixel can take: empty, primary, secondary, black, white, gold. */
	public static final int EMPTY = 0, PRIMARY = 1, SECONDARY = 2, BLACK = 3, WHITE = 4, GOLD = 5, EMBLEM_COLOURS = 6;
	/** The fixed palette entries' colours (ARGB); primary and secondary are the dyes'. */
	public static final int BLACK_RGB = 0xFF1A1A1E, WHITE_RGB = 0xFFF2F2F2, GOLD_RGB = 0xFFE8B830;
	private static final int PACKED_BYTES = EMBLEM_PIXELS * 3 / 8;

	/** A fresh design: a plain blue and white bodysuit. */
	public static final CostumeDesign DEFAULT = new CostumeDesign("", Cut.BODYSUIT, DyeColor.BLUE, DyeColor.WHITE, Mask.NONE, Cape.NONE, "", CostumeKit.NONE, 1.0F, false, 0);

	/**
	 * How the body is cut: each is a pair of mask textures (where the primary goes, where the secondary goes).
	 * (0.11.78) The cuts after {@link #RAGGED} are power sets ({@link CostumeSets}): {@link #power} names the power
	 * (its id's path) that adds it to the table. New ones only ever go at the end (saved designs keep their names, and
	 * the network sends the ordinal).
	 */
	public enum Cut implements CostumeSets.Piece {
		BODYSUIT, ARMOURED, ROBES, COAT, RAGGED,
		WEBBED("web"), WINDSWEPT("wind"), DENSE("gravity"), CLOCKWORK("chrono"), BANDOLIER("arsenal"), RESONANT("resonance"),
		TIDAL("darktide"), ASH_WRAPS("smoke"), GI("zfighter"), CARAPACE("xenoform"),
		// (0.14.3) anyone's: the assassin's robe
		ASSASSIN,
		// (0.17.60) Z Fighter's gi and armour patterns
		WRAP_GI("zfighter"), SLEEVELESS_GI("zfighter"), WEIGHTED_GI("zfighter"), BATTLE_ARMOUR("zfighter"), PADDED_SUIT("zfighter"),
		// (0.17.169) anyone's: eanncrod's Thief Armor (its own model, CostumeModels.thief); looks only, no bonus
		THIEF,
		// pattern pieces: locked until the player has used a Costume Pattern for them (CostumePatterns)
		STRIPED(true), HARLEQUIN(true), SCALED(true),
		// anyone's: the uniforms (Andy, 2026-11-29: "real uniforms with depth and detail"), each its own model on its own
		// sheet (client CostumeMesh, tools/gen_costume_models.py): the Order's field robe, the vigilante's field
		// uniform and the man-at-arms' gambeson, mail and tabard
		ORDER_ROBE, FIELD_UNIFORM, MAN_AT_ARMS,
		// anyone's: a coat to the ankles worn open, its skirts swinging as cloth (client LongCoatCloth)
		LONG_COAT,
		// anyone's: the ready-made suits (Andy, 2026-12-29; tools/costume_gen/slingers.py), each put with its mask, dyes and
		// cape by CostumeSuits
		TURNCOAT, NIGHTWORK, MANTLED, ROAD_JACKET, COURT_DOUBLET, SCRAP_ARM, RIBBED, PALE_VIGIL, JUMP_RIG, EMBERLINE, TORN_VEST,
		GILT_BANDED;

		public static final Codec<Cut> CODEC = StringRepresentable.fromEnum(Cut::values);
		public static final StreamCodec<ByteBuf, Cut> STREAM_CODEC = CostumeDesign.byOrdinal(values());

		/** The power whose set this is (its id's path), or null for anyone's. */
		public final @Nullable String power;
		/** Whether it is a pattern piece: locked until the player has learned it from a Costume Pattern. */
		public final boolean pattern;

		Cut() {
			this(null);
		}

		Cut(@Nullable String power) {
			this.power = power;
			this.pattern = false;
		}

		Cut(boolean pattern) {
			this.power = null;
			this.pattern = pattern;
		}

		@Override
		public String kind() {
			return "cut";
		}

		@Override
		public boolean pattern() {
			return this.pattern;
		}

		@Override
		public @Nullable String power() {
			return this.power;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** What covers the head. {@link #hidesFace} is what a later "masked" (secret identity) check reads. */
	public enum Mask implements CostumeSets.Piece {
		NONE(false), HALF_MASK(false), FULL_MASK(true), HOOD(false), HELMET(true), GOGGLES(false),
		// (0.11.78) power sets
		WEB_MASK(true, "web"), ASH_VEIL(true, "smoke"), HEADBAND(false, "zfighter"),
		// (0.14.3) anyone's: a deep hood with a peak over the brow; like the plain hood it leaves the face showing
		PEAKED_HOOD(false),
		// (0.17.169) anyone's: the Thief Armor's deep hood, falling to the neck; a hood like the peaked one (no bonus)
		THIEF_HOOD(false),
		// pattern pieces: locked until the player has used a Costume Pattern for them (CostumePatterns). The cowl is a hood.
		DOMINO(false, null, true), MASQUERADE(false, null, true), SCARF(false, null, true), COWL(false, null, true), SKULL(true, null, true),
		VISORED(true, null, true),
		// anyone's, the uniforms' head pieces (CostumeMesh): the Order's deep hood (a hood: the face shows), the
		// field cowl over the head and eyes (only the mouth and jaw bare) and a steel kettle hat over a mail coif
		ORDER_HOOD(false), FIELD_COWL(true), KETTLE_HAT(false),
		// anyone's: a felt hat with a wide brim; the face shows
		WIDE_BRIM(false),
		// anyone's, the ready-made suits' masks (CostumeSuits): the vigil hood has a whole mask under it, so it hides the face
		LINED_MASK(true), WIDE_EYED_MASK(true), NIGHT_MASK(true), SPECTACLED_MASK(true), PATCHED_MASK(true), VIGIL_HOOD(true),
		FRAMED_MASK(true);

		public static final Codec<Mask> CODEC = StringRepresentable.fromEnum(Mask::values);
		public static final StreamCodec<ByteBuf, Mask> STREAM_CODEC = CostumeDesign.byOrdinal(values());

		/**
		 * (0.14.3) Whether it is a hood ({@link #HOOD}, {@link #PEAKED_HOOD}, (0.17.169) {@link #THIEF_HOOD}): the face
		 * shows, but a hooded player is harder to pick out at a distance ({@code SecretIdentity#HOODED}, the name tag's
		 * range) and Kingdoms' stealth reads it.
		 */
		public boolean isHood() {
			return this == HOOD || this == PEAKED_HOOD || this == THIEF_HOOD || this == COWL || this == ORDER_HOOD;
		}

		/** Whether it hides who you are (the whole face is covered). */
		public final boolean hidesFace;
		/** The power whose set this is (its id's path), or null for anyone's. */
		public final @Nullable String power;
		/** Whether it is a pattern piece: locked until the player has learned it from a Costume Pattern. */
		public final boolean pattern;

		Mask(boolean hidesFace) {
			this(hidesFace, null, false);
		}

		Mask(boolean hidesFace, @Nullable String power) {
			this(hidesFace, power, false);
		}

		Mask(boolean hidesFace, @Nullable String power, boolean pattern) {
			this.hidesFace = hidesFace;
			this.power = power;
			this.pattern = pattern;
		}

		@Override
		public String kind() {
			return "mask";
		}

		@Override
		public boolean pattern() {
			return this.pattern;
		}

		@Override
		public @Nullable String power() {
			return this.power;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** The cape, if any. */
	public enum Cape implements CostumeSets.Piece {
		NONE, SHORT, LONG, TATTERED,
		// (0.11.78) power sets
		GALE("wind"), TIDE("darktide"),
		// pattern pieces: locked until the player has used a Costume Pattern for them (CostumePatterns)
		SCALLOPED(true), TRAILING(true);

		public static final Codec<Cape> CODEC = StringRepresentable.fromEnum(Cape::values);
		public static final StreamCodec<ByteBuf, Cape> STREAM_CODEC = CostumeDesign.byOrdinal(values());

		/** The power whose set this is (its id's path), or null for anyone's. */
		public final @Nullable String power;
		/** Whether it is a pattern piece: locked until the player has learned it from a Costume Pattern. */
		public final boolean pattern;

		Cape() {
			this(null);
		}

		Cape(@Nullable String power) {
			this.power = power;
			this.pattern = false;
		}

		Cape(boolean pattern) {
			this.power = null;
			this.pattern = pattern;
		}

		@Override
		public String kind() {
			return "cape";
		}

		@Override
		public boolean pattern() {
			return this.pattern;
		}

		@Override
		public @Nullable String power() {
			return this.power;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static <E extends Enum<E>> StreamCodec<ByteBuf, E> byOrdinal(E[] values) {
		return ByteBufCodecs.VAR_INT.map(i -> values[Math.floorMod(i, values.length)], Enum::ordinal);
	}

	public static final Codec<CostumeDesign> CODEC = RecordCodecBuilder.<CostumeDesign>create(i -> i.group(
		Codec.STRING.optionalFieldOf("name", "").forGetter(CostumeDesign::name),
		Cut.CODEC.optionalFieldOf("cut", Cut.BODYSUIT).forGetter(CostumeDesign::cut),
		DyeColor.CODEC.optionalFieldOf("primary", DyeColor.BLUE).forGetter(CostumeDesign::primary),
		DyeColor.CODEC.optionalFieldOf("secondary", DyeColor.WHITE).forGetter(CostumeDesign::secondary),
		Mask.CODEC.optionalFieldOf("mask", Mask.NONE).forGetter(CostumeDesign::mask),
		Cape.CODEC.optionalFieldOf("cape", Cape.NONE).forGetter(CostumeDesign::cape),
		Codec.STRING.optionalFieldOf("emblem", "").forGetter(CostumeDesign::emblem),
		// (0.17.60) the suit editor's extras; a design saved before them has none
		CostumeKit.CODEC.optionalFieldOf("kit", CostumeKit.NONE).forGetter(CostumeDesign::kit),
		// its wear and whether a symbiote has made it its suit; a design saved before them is whole cloth
		Codec.FLOAT.optionalFieldOf("integrity", 1.0F).forGetter(CostumeDesign::integrity),
		Codec.BOOL.optionalFieldOf("organic", false).forGetter(CostumeDesign::organic),
		// how burnt by speed it is (Charred)
		Codec.INT.optionalFieldOf("burnt", 0).forGetter(CostumeDesign::burnt)
	).apply(i, CostumeDesign::new)).xmap(CostumeDesign::sanitized, d -> d);

	public static final StreamCodec<ByteBuf, CostumeDesign> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.stringUtf8(MAX_NAME * 4), CostumeDesign::name,
		Cut.STREAM_CODEC, CostumeDesign::cut,
		DyeColor.STREAM_CODEC, CostumeDesign::primary,
		DyeColor.STREAM_CODEC, CostumeDesign::secondary,
		Mask.STREAM_CODEC, CostumeDesign::mask,
		Cape.STREAM_CODEC, CostumeDesign::cape,
		ByteBufCodecs.stringUtf8(256), CostumeDesign::emblem,
		CostumeKit.STREAM_CODEC, CostumeDesign::kit,
		ByteBufCodecs.FLOAT, CostumeDesign::integrity,
		ByteBufCodecs.BOOL, CostumeDesign::organic,
		ByteBufCodecs.VAR_INT, CostumeDesign::burnt,
		CostumeDesign::new).map(CostumeDesign::sanitized, d -> d);

	/**
	 * The same design with its name cleaned (no control characters, at most {@link #MAX_NAME}), a valid emblem and its wear
	 * between 0 and 1.
	 */
	public CostumeDesign sanitized() {
		String clean = cleanName(this.name);
		String packed = pack(unpack(this.emblem));
		float wear = Float.isNaN(this.integrity) ? 1.0F : Math.max(0.0F, Math.min(1.0F, this.integrity));
		int burnt = Math.max(0, Math.min(Charred.MAX, this.burnt));
		return clean.equals(this.name) && packed.equals(this.emblem) && wear == this.integrity && burnt == this.burnt ? this
			: new CostumeDesign(clean, this.cut, this.primary, this.secondary, this.mask, this.cape, packed, this.kit, wear, this.organic, burnt);
	}

	/** The same design as new cloth: whole, and no symbiote's (a costume just sewn). */
	public CostumeDesign fresh() {
		return integrity == 1.0F && !organic && burnt == 0 ? this : new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, 1.0F, false, 0);
	}

	/** The same design worn to {@code integrity} (1 whole, 0 gone). */
	public CostumeDesign withIntegrity(float integrity) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, Math.max(0.0F, Math.min(1.0F, integrity)), organic, burnt);
	}

	/** The same design burnt so much by speed (0 not at all, to {@link Charred#MAX}). */
	public CostumeDesign withBurnt(int burnt) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, Math.max(0, Math.min(Charred.MAX, burnt)));
	}

	/** The same design made a symbiote's own suit, or cloth again. */
	public CostumeDesign withOrganic(boolean organic) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	/** How torn it looks: {@link CostumeWear#stage}. */
	public int tear() {
		return CostumeWear.stage(this.integrity);
	}

	public static String cleanName(String name) {
		StringBuilder out = new StringBuilder();
		name.codePoints().filter(c -> c >= 0x20 && c != 0x7F && c != '§').forEach(out::appendCodePoint);
		String s = out.toString().strip();
		return s.length() > MAX_NAME ? s.substring(0, MAX_NAME).strip() : s;
	}

	public CostumeDesign withName(String name) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withCut(Cut cut) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withPrimary(DyeColor primary) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withSecondary(DyeColor secondary) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withMask(Mask mask) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withCape(Cape cape) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	public CostumeDesign withEmblem(byte[] pixels) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, pack(pixels), kit, integrity, organic, burnt);
	}

	public CostumeDesign withKit(CostumeKit kit) {
		return new CostumeDesign(name, cut, primary, secondary, mask, cape, emblem, kit, integrity, organic, burnt);
	}

	/** (0.17.60) The trim's dye: the kit's own, or the secondary colour when it follows it. */
	public DyeColor trim() {
		return this.kit.trimColour(this.secondary);
	}

	/** The emblem's pixels (palette entries, row by row from the top left). */
	public byte[] pixels() {
		return unpack(this.emblem);
	}

	public boolean hasEmblem() {
		return !this.emblem.isEmpty();
	}

	/** The colour (ARGB) of a palette entry in this design, or 0 (clear) for an empty pixel. */
	public int colour(int entry) {
		return switch (entry) {
			case PRIMARY -> 0xFF000000 | this.primary.getTextureDiffuseColor();
			case SECONDARY -> 0xFF000000 | this.secondary.getTextureDiffuseColor();
			case BLACK -> BLACK_RGB;
			case WHITE -> WHITE_RGB;
			case GOLD -> GOLD_RGB;
			default -> 0;
		};
	}

	/** 256 palette entries packed 3 bits each into Base64; a blank emblem packs to "". */
	public static String pack(byte[] pixels) {
		byte[] out = new byte[PACKED_BYTES];
		boolean any = false;
		for (int i = 0; i < EMBLEM_PIXELS && i < pixels.length; i++) {
			int v = pixels[i] >= 0 && pixels[i] < EMBLEM_COLOURS ? pixels[i] : EMPTY;
			if (v == EMPTY) {
				continue;
			}
			any = true;
			for (int b = 0; b < 3; b++) {
				if ((v >> b & 1) != 0) {
					int bit = i * 3 + b;
					out[bit >> 3] |= (byte)(1 << (bit & 7));
				}
			}
		}
		return any ? Base64.getEncoder().withoutPadding().encodeToString(out) : "";
	}

	/** The reverse of {@link #pack}: anything malformed reads as blank, entries out of range as empty. */
	public static byte[] unpack(String packed) {
		byte[] pixels = new byte[EMBLEM_PIXELS];
		if (packed.isEmpty()) {
			return pixels;
		}
		byte[] in;
		try {
			in = Base64.getDecoder().decode(packed);
		} catch (IllegalArgumentException e) {
			return pixels;
		}
		if (in.length != PACKED_BYTES) {
			return pixels;
		}
		for (int i = 0; i < EMBLEM_PIXELS; i++) {
			int v = 0;
			for (int b = 0; b < 3; b++) {
				int bit = i * 3 + b;
				if ((in[bit >> 3] >> (bit & 7) & 1) != 0) {
					v |= 1 << b;
				}
			}
			pixels[i] = (byte)(v < EMBLEM_COLOURS ? v : EMPTY);
		}
		return pixels;
	}
}
