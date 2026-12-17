package com.jaymoskingdoms;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * What each weapon asks of its wielder and how it grows with them, Elden Ring's way (Andy, 2026-12-17, with the Farron
 * Greatsword's equipment screen: "weapons should stat requirements like eldenring, to weild, dual wield, two hand etc."). The
 * numbers are his table (the "Weapon requirement table" page, db {@code table/andy}, saved 2026-12-17): every kind of weapon asks
 * for Might, Finesse and Agility ({@link Kind}, an iron one's), the metal it is made of shifts every need it has
 * ({@link Metal}), and each kind adds damage from each attribute by a letter grade ({@link Grade}). The rules that use them are
 * {@link GearDemands}'.
 * <ul>
 * <li>Every melee, thrown, bow and gun in the pack, ours and other mods', by what Jaymo's Powers says the weapon is
 * ({@code WeaponKind}) and its id ({@link #kind}).</li>
 * <li>A Tinkers-built weapon asks by its kind, its head's material setting its metal ({@link #metal}).</li>
 * <li>Relics, named finds and boss spoils ask nothing: they choose their bearer ({@link #relic}). They still grow with you by
 * their kind's grades.</li>
 * <li>Guns only ask; they never grow with you (Andy's answer q-guns).</li>
 * <li>A javelin asks as a spear does, not as the thrown row: Andy's note that armoured guards carry javelins (and no daggers)
 * can only hold if a javelin doesn't ask a dagger's Agility.</li>
 * </ul>
 */
public final class WeaponNeeds {
	/** An attribute's letter: the share of damage it adds at 100 of that attribute (Andy's table: S 100%, A 80% ... E 12%). */
	public enum Grade {
		S(1.0F), A(0.8F), B(0.6F), C(0.4F), D(0.25F), E(0.12F), NONE(0.0F);

		public final float atFull;

		Grade(float atFull) {
			this.atFull = atFull;
		}

		/** The letter shown, a dash for none. */
		public String letter() {
			return this == NONE ? "-" : name();
		}
	}

	/** How a weapon is held, as the two-handed and dual rules read it. */
	enum Hold {
		/** One hand unless gripped both (a sword, an axe): Powers' grip decides. */
		MELEE,
		/** Too light for both hands: daggers, claws, fist weapons. They pair without the dual Finesse need. */
		LIGHT,
		/** Always both hands: bows, crossbows, long and heavy guns. Might counts half again, as two-handed. */
		BOTH,
		/** One hand: pistols and thrown weapons. */
		ONE
	}

	/** Andy's table, an iron one of each kind: Might, Finesse, Agility needed, then the three grades. */
	public enum Kind {
		// ===== the knobs: Might, Finesse, Agility, then their grades (Andy's saved table) ===========================
		DAGGER(4, 12, 10, Grade.E, Grade.C, Grade.C, Hold.LIGHT),
		CLAW(6, 10, 12, Grade.E, Grade.C, Grade.B, Hold.LIGHT),
		FIST(8, 8, 6, Grade.D, Grade.D, Grade.D, Hold.LIGHT),
		SWORD(12, 12, 0, Grade.C, Grade.C, Grade.NONE, Hold.MELEE),
		RAPIER(6, 18, 6, Grade.E, Grade.B, Grade.E, Hold.MELEE),
		KATANA(10, 16, 4, Grade.D, Grade.B, Grade.E, Hold.MELEE),
		GREATSWORD(26, 12, 0, Grade.B, Grade.D, Grade.NONE, Hold.MELEE),
		AXE(14, 8, 0, Grade.C, Grade.E, Grade.NONE, Hold.MELEE),
		GREATAXE(32, 8, 0, Grade.A, Grade.E, Grade.NONE, Hold.MELEE),
		MACE(16, 6, 0, Grade.B, Grade.E, Grade.NONE, Hold.MELEE),
		HAMMER(36, 0, 0, Grade.S, Grade.NONE, Grade.NONE, Hold.MELEE),
		STAFF(10, 12, 8, Grade.D, Grade.C, Grade.D, Hold.MELEE),
		POLEARM(22, 14, 0, Grade.C, Grade.C, Grade.NONE, Hold.MELEE),
		POLEHAMMER(28, 10, 0, Grade.B, Grade.D, Grade.NONE, Hold.MELEE),
		SPEAR(12, 14, 0, Grade.C, Grade.C, Grade.NONE, Hold.MELEE),
		LANCE(24, 8, 0, Grade.B, Grade.E, Grade.NONE, Hold.MELEE),
		THROWN(8, 12, 10, Grade.D, Grade.C, Grade.C, Hold.ONE),
		SHORTBOW(4, 10, 10, Grade.E, Grade.C, Grade.C, Hold.BOTH),
		LONGBOW(14, 10, 20, Grade.D, Grade.C, Grade.B, Hold.BOTH),
		CROSSBOW(12, 8, 0, Grade.NONE, Grade.NONE, Grade.NONE, Hold.BOTH),
		HEAVY_CROSSBOW(22, 8, 0, Grade.NONE, Grade.NONE, Grade.NONE, Hold.BOTH),
		PISTOL(6, 12, 0, Grade.NONE, Grade.D, Grade.NONE, Hold.ONE),
		LONG_GUN(14, 14, 0, Grade.NONE, Grade.D, Grade.NONE, Hold.BOTH),
		HEAVY_GUN(24, 8, 0, Grade.NONE, Grade.NONE, Grade.NONE, Hold.BOTH);
		// ============================================================================================================

		final int might, finesse, agility;
		final Grade mightGrade, finesseGrade, agilityGrade;
		final Hold hold;

		Kind(int might, int finesse, int agility, Grade mightGrade, Grade finesseGrade, Grade agilityGrade, Hold hold) {
			this.might = might;
			this.finesse = finesse;
			this.agility = agility;
			this.mightGrade = mightGrade;
			this.finesseGrade = finesseGrade;
			this.agilityGrade = agilityGrade;
			this.hold = hold;
		}

		/** A gun: it asks, but never grows with you (q-guns). */
		public boolean gun() {
			return this == PISTOL || this == LONG_GUN || this == HEAVY_GUN;
		}

		/** Fired or thrown from range: its blow is a projectile's. */
		public boolean ranged() {
			return gun() || this == SHORTBOW || this == LONGBOW || this == CROSSBOW || this == HEAVY_CROSSBOW;
		}

		/** Its grade in {@code stat} (Might, Finesse, Agility; none for any other), none at all for a gun. */
		public Grade grade(Stats.Stat stat) {
			if (gun()) {
				return Grade.NONE;
			}
			return switch (stat) {
				case MIGHT -> mightGrade;
				case FINESSE -> finesseGrade;
				case AGILITY -> agilityGrade;
				default -> Grade.NONE;
			};
		}

		/** {@code weapon_need.jaymoskingdoms.<name>}: the kind's name on the tooltip. */
		public String key() {
			return "weapon_need.jaymoskingdoms." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** What a weapon is made of, and what it adds to every need it has (Andy's table: better metal asks a little more). */
	public enum Metal {
		// ===== the knobs ==============================================================================================
		WOOD(-4), FLINT(-3), STONE(-3), COPPER(-2), GOLD(-1), IRON(0), STEEL(3), DIAMOND(4), NETHERITE(6);
		// ============================================================================================================

		final int shift;

		Metal(int shift) {
			this.shift = shift;
		}
	}

	/** The three attributes a weapon asks for, in the order every array here keeps them. */
	public static final Stats.Stat[] ASKED = {Stats.Stat.MIGHT, Stats.Stat.FINESSE, Stats.Stat.AGILITY};

	// ===== the knobs: Andy's rules (the table's Rules card) =============================================================
	/** Short of any need: blows land at this share, and swings, draws and reloads take this many times as long. */
	public static final float SHORT_DAMAGE = 0.6F, SHORT_PACE = 1.25F;
	/** Two-handed: Might counts this many times, toward the need and the grade, never past {@link Stats#MAX}. */
	public static final float TWO_HAND_MIGHT = 1.5F;
	/** One-handing a great weapon or polearm: this many times its Might need. */
	public static final int ONE_HAND_MIGHT = 2;
	/** Two weapons that aren't both light, one in each hand: the Finesse they ask on top of both their needs. */
	public static final int DUAL_FINESSE = 30;
	// ================================================================================================================

	/** Words in an item's id for each kind the weapon kinds don't tell apart. */
	private static final String[] KATANA_WORDS = {"katana", "ninjato", "tachi", "uchigatana", "wakizashi", "nodachi", "odachi"},
		GREATAXE_WORDS = {"battleaxe", "battle_axe", "great_axe", "greataxe", "double_axe", "broad_axe"},
		THROWN_WORDS = {"throwing", "boomerang", "bolas", "shuriken", "chakram", "tomahawk", "kunai", "war_dart", "throwing_stick"},
		PISTOL_WORDS = {"flintlock", "pistol", "revolver", "handgun", "derringer", "glock", "deagle", "1911", "p320", "cz75", "usp",
			"beretta", "makarov"},
		HEAVY_GUN_WORDS = {"blunderbuss", "cannon", "mortar", "minigun", "gatling", "launcher", "rpg", "m249", "rpk", "m134", "lmg",
			"machine", "handgonne"},
		GUN_WORDS = {"musket", "rifle", "arquebus", "carbine", "shotgun", "_gun", "gun_"},
		NOT_GUN_WORDS = {"bullet", "ammo", "cannonball", "shell", "round", "cartridge", "powder", "stock", "ironpart"},
		LONGBOW_WORDS = {"longbow", "long_bow", "greatbow", "great_bow", "warbow", "war_bow", "yumi"},
		HEAVY_CROSSBOW_WORDS = {"heavy", "arbalest", "siege", "ballista"};

	private WeaponNeeds() {
	}

	// ---- what a weapon is ------------------------------------------------------------------------------------------

	/** The kind of weapon {@code stack} is, for its needs, or null if it isn't one (a tool, a bare hand, a whip). Either side. */
	public static @Nullable Kind kind(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
		String path = key.getPath().toLowerCase(Locale.ROOT);
		String ns = key.getNamespace();
		Kind ranged = ranged(stack, ns, path);
		if (ranged != null) {
			return ranged;
		}
		if (has(path, THROWN_WORDS) && !(ns.equals("weaponmod") && path.startsWith("dart"))) {
			return Kind.THROWN;
		}
		String weapon = PowersCompat.weaponKind(stack);
		if (weapon == null) {
			return null;
		}
		String category = BetterCombatBridge.category(stack);
		return switch (weapon) {
			case "DAGGER" -> Kind.DAGGER;
			case "CLAW" -> Kind.CLAW;
			case "FIST" -> Kind.FIST;
			case "SWORD" -> "katana".equals(category) || has(path, KATANA_WORDS) ? Kind.KATANA : Kind.SWORD;
			case "RAPIER" -> Kind.RAPIER;
			case "GREATSWORD" -> Kind.GREATSWORD;
			case "AXE" -> "heavy_axe".equals(category) || "double_axe".equals(category) || has(path, GREATAXE_WORDS) ? Kind.GREATAXE : Kind.AXE;
			case "MACE" -> Kind.MACE;
			case "HAMMER" -> Kind.HAMMER;
			case "STAFF" -> Kind.STAFF;
			case "POLEARM" -> Kind.POLEARM;
			case "POLEHAMMER" -> Kind.POLEHAMMER;
			// (a javelin is a spear here: see the class note)
			case "SPEAR" -> path.contains("lance") ? Kind.LANCE : Kind.SPEAR;
			default -> null;
		};
	}

	/** A bow, crossbow or gun's kind, or null for anything else. */
	private static @Nullable Kind ranged(ItemStack stack, String ns, String path) {
		if (gun(stack, ns, path)) {
			String name = ns.equals("tacz") ? taczGun(stack) + " " + path : path;
			return has(name, PISTOL_WORDS) ? Kind.PISTOL : has(name, HEAVY_GUN_WORDS) ? Kind.HEAVY_GUN : Kind.LONG_GUN;
		}
		if (stack.getItem() instanceof CrossbowItem || path.contains("crossbow") || path.contains("arbalest")) {
			return has(path, HEAVY_CROSSBOW_WORDS) ? Kind.HEAVY_CROSSBOW : Kind.CROSSBOW;
		}
		if (stack.getItem() instanceof BowItem || path.endsWith("bow") && !path.endsWith("elbow") || path.contains("_bow_") || path.contains("blowgun")) {
			return has(path, LONGBOW_WORDS) ? Kind.LONGBOW : Kind.SHORTBOW;
		}
		return null;
	}

	/** Whether {@code stack} is a gun: the pack's gun tag, a TaCZ gun, or a gun's name (never its ammunition or parts). */
	private static boolean gun(ItemStack stack, String ns, String path) {
		if (stack.is(ClassPerks.GUNS) || !taczGun(stack).isEmpty()) {
			return true;
		}
		if (has(path, NOT_GUN_WORDS)) {
			return false;
		}
		return has(path, GUN_WORDS) || has(path, PISTOL_WORDS) || ns.equals("weaponmod") && (path.startsWith("blunderbuss") || path.startsWith("mortar")
			|| path.startsWith("cannon") && !path.startsWith("cannonball"));
	}

	/** A TaCZ gun's own id (its custom data's {@code GunId}), "" for anything else. */
	private static String taczGun(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return "";
		}
		CompoundTag tag = data.copyTag();
		return tag.getStringOr("GunId", "").toLowerCase(Locale.ROOT);
	}

	/** Whether {@code stack} asks nothing: a relic, a named find or a boss's spoil chooses its bearer (Andy's answer q-relic). */
	public static boolean relic(ItemStack stack) {
		return Arsenal.barred(stack) || Arsenal.namedFind(stack);
	}

	// ---- what it's made of -----------------------------------------------------------------------------------------

	private static @Nullable DataComponentType<?> toolMaterials;
	private static boolean lookedForToolMaterials;

	/**
	 * What {@code stack} is made of: a Tinkers-built weapon's head (its first part), the catalogue's metal ({@link Arsenal}), a
	 * steel blade's mark, else the metal in its id; iron when nothing says.
	 */
	public static Metal metal(ItemStack stack) {
		String head = tinkersHead(stack);
		if (head != null) {
			return ofMaterial(head);
		}
		if (SteelRealms.steelBlade(stack)) {
			return Metal.STEEL;
		}
		Arsenal.Metal catalogue = Arsenal.metalOf(stack);
		if (catalogue != null) {
			return switch (catalogue) {
				case WOOD -> Metal.WOOD;
				case FLINT -> Metal.FLINT;
				case STONE -> Metal.STONE;
				case COPPER, BRONZE -> Metal.COPPER;
				case IRON -> Metal.IRON;
				case STEEL -> Metal.STEEL;
				case NETHERITE -> Metal.NETHERITE;
			};
		}
		return ofWords(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT));
	}

	/** The metal named in an item's id (or a Tinkers material's), iron for none. */
	static Metal ofWords(String path) {
		if (path.contains("netherite")) {
			return Metal.NETHERITE;
		}
		if (path.contains("diamond")) {
			return Metal.DIAMOND;
		}
		if (path.contains("steel")) {
			return Metal.STEEL;
		}
		if (path.contains("gold")) {
			return Metal.GOLD;
		}
		if (path.contains("iron")) {
			return Metal.IRON;
		}
		if (path.contains("copper") || path.contains("bronze")) {
			return Metal.COPPER;
		}
		if (path.contains("stone") || path.contains("rock")) {
			return Metal.STONE;
		}
		if (path.contains("flint") || path.contains("bone")) {
			return Metal.FLINT;
		}
		if (path.contains("wood")) {
			return Metal.WOOD;
		}
		return Metal.IRON;
	}

	/** A Tinkers head material as a metal: the late alloys ask as diamond, the last ones as netherite. */
	static Metal ofMaterial(String material) {
		return switch (material) {
			case "cobalt", "slimesteel", "silver_steel", "pale_alloy", "glimmer", "star_metal" -> Metal.DIAMOND;
			case "manyullyn", "hepatizon", "queen_slime", "void_shard", "null_iron", "ember_dragon_bone", "rime_dragon_bone",
				"venom_dragon_bone", "storm_dragon_bone", "deep_tooth" -> Metal.NETHERITE;
			case "rose_gold" -> Metal.GOLD;
			default -> ofWords(material);
		};
	}

	/** A Tinkers-built weapon's head material (Powers' {@code jaymospowers:tool_materials}, its first part), or null. */
	private static @Nullable String tinkersHead(ItemStack stack) {
		if (!lookedForToolMaterials) {
			lookedForToolMaterials = true;
			toolMaterials = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "tool_materials")).orElse(null);
		}
		if (toolMaterials == null) {
			return null;
		}
		Object materials = stack.get(toolMaterials);
		return materials instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof String head ? head : null;
	}

	// ---- its needs -------------------------------------------------------------------------------------------------

	/**
	 * What {@code stack} (of {@code kind}) asks: Might, Finesse, Agility, its metal's shift on every need it has (none goes below
	 * 0, and a need of 0 stays 0). All zero for a relic.
	 */
	public static int[] needs(ItemStack stack, Kind kind) {
		if (relic(stack)) {
			return new int[3];
		}
		int shift = metal(stack).shift;
		return new int[] {shifted(kind.might, shift), shifted(kind.finesse, shift), shifted(kind.agility, shift)};
	}

	private static int shifted(int need, int shift) {
		return need <= 0 ? 0 : Math.max(0, need + shift);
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
