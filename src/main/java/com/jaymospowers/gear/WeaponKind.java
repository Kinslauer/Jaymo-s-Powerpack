package com.jaymospowers.gear;

import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fractures;
import com.jaymospowers.core.reader.GoreOverrides;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What kind of weapon an item is, read from what the rest of the mod already says of it: a bone-breaker by
 * {@link Fractures#blunt}, a blade by {@link Dismember#blade}, a polearm by its name, and its name for the rest. Tools you
 * dig with and bare hands have no kind. Each kind keeps how its blow meets armour ({@link Blow}): a cut, a thrust or a
 * blunt blow, or two of them at once (an axe cuts and crushes, a halberd cuts and thrusts), each meeting padding, mail
 * and plate its own way, and the distance it hits hardest at ({@link #near} to {@link #far}, as shares of its reach).
 * <p>
 * Kept as plain item knowledge when the old fight came out (Andy, 2026-12-25: "can we rebuild it ground up?"): gore,
 * forging, costumes and procs still ask it. The rebuilt fight reads it too.
 */
public enum WeaponKind {
	// ===== the knobs: each kind's best distance (shares of its reach), and its blow =================================
	DAGGER(0.0F, 0.6F, Blow.THRUST),
	CLAW(0.0F, 0.6F, Blow.CUT),
	FIST(0.0F, 0.6F, Blow.BLUNT),
	SWORD(0.35F, 0.85F, Blow.CUT),
	RAPIER(0.4F, 0.9F, Blow.THRUST),
	GREATSWORD(0.45F, 0.9F, Blow.CUT),
	AXE(0.3F, 0.8F, Blow.CUT, Blow.BLUNT),
	MACE(0.3F, 0.8F, Blow.BLUNT),
	HAMMER(0.4F, 0.88F, Blow.BLUNT),
	STAFF(0.5F, 0.92F, Blow.BLUNT),
	POLEARM(0.55F, 0.95F, Blow.CUT, Blow.THRUST),
	/** A hammer face and a beak on a pole (the bec de corbin): it crushes and it finds the gaps. */
	POLEHAMMER(0.55F, 0.95F, Blow.BLUNT, Blow.THRUST),
	SPEAR(0.6F, 0.97F, Blow.THRUST);
	// ================================================================================================================

	/** How a blow lands, and what each armour makes of it: the damage it does through padding, mail and plate. */
	public enum Blow {
		// ===== the knobs: against padding, mail, plate ==============================================================
		/** Mail turns it, plate mostly does, padding parts for it. */
		CUT(1.15F, 0.6F, 0.7F),
		/** Finds the gaps: best against mail, some against plate. */
		THRUST(1.0F, 1.25F, 1.1F),
		/** Crushes plate, bruises through mail, and is soaked up by padding. */
		BLUNT(0.75F, 1.1F, 1.35F);
		// ============================================================================================================

		private final float cloth, mail, plate;

		Blow(float cloth, float mail, float plate) {
			this.cloth = cloth;
			this.mail = mail;
			this.plate = plate;
		}

		/** A cut's share against studded padding, in place of padding's own. */
		static final float STUDDED_CUT = 0.95F;

		/**
		 * The share of its damage this blow does against {@code piece}, a worn piece of {@code armour} kind: mail over padding
		 * takes the better of the two, studs turn a cut a little.
		 */
		public float against(ArmourKind armour, ItemStack piece) {
			if (armour == ArmourKind.MAIL && ArmourKind.padded(piece)) {
				return Math.min(mail, cloth);
			}
			return this == CUT && armour == ArmourKind.CLOTH && piece.is(ArmourKind.STUDDED_TAG) ? STUDDED_CUT : against(armour);
		}

		/** The share of its damage this blow does against {@code armour} (1 against none). */
		public float against(ArmourKind armour) {
			return switch (armour) {
				case CLOTH -> cloth;
				case MAIL -> mail;
				case PLATE -> plate;
				case NONE -> 1.0F;
			};
		}
	}

	/** Words in an item's id for the kinds the other classifiers don't tell apart. */
	private static final String[] DAGGER_WORDS = {"dagger", "knife", "kunai", "tanto", "stiletto", "dirk", "scalpel"},
		CLAW_WORDS = {"claw", "fang_gauntlets", "talon", "sickle", "kama"},
		FIST_WORDS = {"cestus", "knuckle", "gauntlet"},
		RAPIER_WORDS = {"rapier", "estoc", "skewer", "foil", "armour_piercing"},
		GREAT_WORDS = {"claymore", "greatsword", "great_sword", "zweihander", "longsword", "bastardsword", "flamebladedsword", "odachi"},
		SPEAR_WORDS = {"spear", "lance", "javelin", "trident", "harpoon", "pitchfork", "yari"},
		HAMMER_WORDS = {"hammer", "maul", "sledge", "anchor"},
		AXE_WORDS = {"axe", "hatchet", "cleaver"},
		POLEHAMMER_WORDS = {"bec_de_corbin", "polehammer", "pole_hammer", "lucern"};

	/** The band it hits hardest in: from this share of its reach to this one. */
	public final float near, far;
	private final Blow[] blows;

	WeaponKind(float near, float far, Blow... blows) {
		this.near = near;
		this.far = far;
		this.blows = blows;
	}

	/** The share of its damage this kind's blow does against {@code armour}: its blows' shares, evened out. */
	public float against(ArmourKind armour) {
		float sum = 0.0F;
		for (Blow blow : blows) {
			sum += blow.against(armour);
		}
		return sum / blows.length;
	}

	/** As {@link #against(ArmourKind)}, for the particular worn {@code piece} (empty: a plain one of its kind). */
	public float against(ArmourKind armour, ItemStack piece) {
		float sum = 0.0F;
		for (Blow blow : blows) {
			sum += blow.against(armour, piece);
		}
		return sum / blows.length;
	}

	/** The blows of this kind: a cut, a thrust, a blunt blow, or two of them. */
	public Blow[] blows() {
		return blows.clone();
	}

	/**
	 * The blows {@code stack} strikes, by name ("cut", "thrust", "blunt"), empty when it is no weapon we know: for Jaymo's
	 * Kingdoms' creatures that take one kind of blow better than another ({@code DamageKinds}), asked by reflection.
	 */
	public static String[] blowNames(ItemStack stack) {
		WeaponKind kind = stack.isEmpty() ? null : of(stack);
		if (kind == null) {
			return new String[0];
		}
		String[] names = new String[kind.blows.length];
		for (int i = 0; i < names.length; i++) {
			names[i] = kind.blows[i].name().toLowerCase(java.util.Locale.ROOT);
		}
		return names;
	}

	/** The share of this kind's blow {@code piece}'s own material lets through ({@link ArmourDeflect}), its blows evened out. */
	public float deflect(ItemStack piece) {
		float sum = 0.0F;
		for (Blow blow : blows) {
			sum += ArmourDeflect.share(piece, blow);
		}
		return sum / blows.length;
	}

	/**
	 * How heavy this kind's blow falls on a guard, a sword's 1 (Andy, 2026-12-08, after Deepwoken: a blocked blow costs by
	 * the weight of the weapon, so heavies crush guards).
	 */
	public float weight() {
		return switch (this) {
			case FIST -> 0.5F;
			case DAGGER, CLAW -> 0.6F;
			case RAPIER -> 0.75F;
			case SWORD, STAFF -> 1.0F;
			case SPEAR -> 1.1F;
			case AXE -> 1.15F;
			case MACE, POLEARM -> 1.25F;
			case GREATSWORD, POLEHAMMER -> 1.5F;
			case HAMMER -> 1.6F;
		};
	}

	/** {@code weapon_kind.jaymospowers.<name>}: its blow and where it wants to be, on a weapon's tooltip. */
	public String key() {
		return "weapon_kind.jaymospowers." + name().toLowerCase(Locale.ROOT);
	}

	/** The kind of weapon {@code stack} is, or null if it isn't one. The same answer on both sides. */
	public static @Nullable WeaponKind of(ItemStack stack) {
		if (!stack.isEmpty()) {
			Optional<WeaponKind> set = GoreOverrides.weapon(stack.getItem());
			if (set != null) {
				return set.orElse(null);
			}
		}
		return guess(stack);
	}

	/** {@link #of} as the mod reads it, with no op's override: the one the reader screen shows as the guess. */
	public static @Nullable WeaponKind guess(ItemStack stack) {
		if (stack.isEmpty() || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		if (path.contains("pickaxe")) {
			return null;
		}
		if (has(path, POLEHAMMER_WORDS)) {
			return POLEHAMMER;
		}
		if (!stack.has(DataComponents.WEAPON) && !stack.has(DataComponents.PIERCING_WEAPON) && !stack.is(ItemTags.SWORDS) && !stack.is(ItemTags.AXES)) {
			return null;
		}
		if (has(path, DAGGER_WORDS)) {
			return DAGGER;
		}
		if (has(path, CLAW_WORDS)) {
			return CLAW;
		}
		if (has(path, FIST_WORDS)) {
			return FIST;
		}
		if (has(path, SPEAR_WORDS)) {
			return SPEAR;
		}
		boolean blunt = Fractures.blunt(stack);
		if (pole(path)) {
			return blunt ? STAFF : POLEARM;
		}
		if (blunt) {
			return has(path, HAMMER_WORDS) ? HAMMER : MACE;
		}
		if (has(path, RAPIER_WORDS)) {
			return RAPIER;
		}
		if (stack.is(ItemTags.AXES) || has(path, AXE_WORDS)) {
			return AXE;
		}
		if (Dismember.blade(stack)) {
			return has(path, GREAT_WORDS) ? GREATSWORD : SWORD;
		}
		return null;
	}

	/** How a weapon is carried: in one hand, in two, or as a polearm. */
	public enum Carry {
		ONE_HAND, TWO_HAND, POLE
	}

	/**
	 * How {@code stack} is carried as a weapon, or null if it isn't one (a digging tool, fist gear). A polearm by its name;
	 * two hands for a greatsword or a polehammer; one hand for the rest. The same answer on both sides.
	 */
	public static @Nullable Carry carry(ItemStack stack) {
		if (stack.isEmpty() || !stack.has(DataComponents.WEAPON) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return null;
		}
		if (com.jaymospowers.armory.Armory.FANG_GAUNTLETS != null && stack.is(com.jaymospowers.armory.Armory.FANG_GAUNTLETS)
			|| com.jaymospowers.boxing.BoxingGear.wornIndex(stack) >= 0) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		if (pole(path)) {
			return Carry.POLE;
		}
		WeaponKind kind = of(stack);
		return kind == GREATSWORD || kind == POLEHAMMER ? Carry.TWO_HAND : Carry.ONE_HAND;
	}

	/** Words in an item's id that make it a polearm. */
	private static final Set<String> POLE_WORDS = Set.of("spear", "halberd", "glaive", "twinblade", "pike", "lance", "staff", "quarterstaff", "javelin",
		"trident", "naginata", "yari", "scythe", "poleaxe", "partisan", "bardiche", "corbin", "polehammer", "pitchfork",
		// (Epic Knights write theirs as one word)
		"concavehalberd", "ranseur", "guisarme", "ahlspiess", "lochaberaxe", "chivalrylance");

	private static boolean pole(String path) {
		for (String word : path.split("[_./]")) {
			if (POLE_WORDS.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private static boolean has(String path, String[] words) {
		for (String word : words) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}
}
