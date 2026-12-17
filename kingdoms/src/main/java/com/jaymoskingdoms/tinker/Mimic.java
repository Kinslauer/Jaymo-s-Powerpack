package com.jaymoskingdoms.tinker;

import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The abilities a Tinkerer can study and copy in brass and spring ({@link MimicStudy}), each with the gadget that mimics it
 * ({@link MimicGadgets}). An ability is seen in the players whose power it belongs to (Jaymo's Powers marks a player using
 * their power, {@code jaymospowers_odd:power/<id>}) and in the creatures that have it ({@link #mobs}, entity id paths).
 *
 * <p>Every gadget that shoots or throws spends something real ({@link #fuel}): the knowledge is copied, the stuff is not.
 * The guard and the claws wear out instead ({@link #durability}).
 */
public enum Mimic {
	// ---- the powers ----
	LIFT("lift_rig", List.of("gravity"), List.of("shulker"), cost(Items.IRON_INGOT, 3, Items.REDSTONE, 4, Items.COMPASS, 1),
		fuel(1, Items.REDSTONE), 0, 0, 1),
	GUST("gust_bellows", List.of("wind"), List.of("breeze"), cost(Items.LEATHER, 4, Items.IRON_INGOT, 1, Items.GUNPOWDER, 2),
		fuel(1, Items.GUNPOWDER), 20, 0, 1),
	ZIP("grapple_spinner", List.of("web"), List.of(), cost(Items.IRON_INGOT, 2, Items.STRING, 8, Items.TRIPWIRE_HOOK, 1),
		fuel(2, Items.STRING), 30, 0, 1),
	REWIND("rewind_watch", List.of("chrono"), List.of(), cost(Items.GOLD_INGOT, 4, Items.CLOCK, 1, Items.REDSTONE, 2),
		fuel(3, Items.GOLD_NUGGET), 400, 0, 1),
	FROST("frost_projector", List.of("cryo"), List.of(), cost(Items.IRON_INGOT, 3, Items.PACKED_ICE, 2, Items.COPPER_INGOT, 2),
		fuel(1, Items.SNOWBALL), 0, 0, 1),
	SMOTHER("smother_pump", List.of("smoke"), List.of(), cost(Items.LEATHER, 2, Items.IRON_INGOT, 2, Items.CHARCOAL, 4),
		fuel(1, Items.CHARCOAL, Items.COAL), 60, 0, 1),
	SONIC("sonic_horn", List.of("resonance"), List.of("warden"), cost(Items.COPPER_INGOT, 4, Items.AMETHYST_SHARD, 4, Items.LEATHER, 1),
		fuel(1, Items.AMETHYST_SHARD), 60, 0, 1),
	PARRY("parry_gauntlet", List.of("darktide"), List.of(), cost(Items.IRON_INGOT, 4, Items.LEATHER, 2, Items.INK_SAC, 2),
		null, 0, 250, 1),
	CHAIN("chain_hook", List.of("arsenal"), List.of(), cost(Items.IRON_CHAIN, 2, Items.IRON_INGOT, 2, Items.TRIPWIRE_HOOK, 1),
		fuel(1, Items.IRON_NUGGET), 30, 0, 1),
	/** (Avatar Addon pick) the wrist cable, seen in a Gravity user's scrap cable ({@link WristCable}). */
	WIRE("wrist_cable", List.of("gravity"), List.of(), cost(Items.IRON_INGOT, 3, Items.IRON_CHAIN, 2, Items.TRIPWIRE_HOOK, 1, Items.LEATHER, 1),
		fuel(1, Items.IRON_NUGGET), 40, 0, 1),
	GROWTH("growth_band", List.of("xenoform"), List.of(), cost(Items.GOLD_INGOT, 2, Items.GLOWSTONE_DUST, 4, Items.SLIME_BALL, 2),
		fuel(2, Items.GLOWSTONE_DUST), 1200, 0, 1),
	KI("ki_blaster", List.of("zfighter"), List.of(), cost(Items.COPPER_INGOT, 3, Items.REDSTONE, 6, Items.GOLD_INGOT, 1),
		fuel(1, Items.REDSTONE), 20, 0, 1),
	// ---- the creatures ----
	BLINK("blink_coil", List.of(), List.of("enderman"), cost(Items.COPPER_INGOT, 3, Items.ENDER_PEARL, 2, Items.CHORUS_FRUIT, 4),
		fuel(1, Items.CHORUS_FRUIT, Items.POPPED_CHORUS_FRUIT), 40, 0, 1),
	CLIMB("climbing_claws", List.of(), List.of("spider", "cave_spider"), cost(Items.IRON_INGOT, 3, Items.LEATHER, 2, Items.STRING, 4),
		null, 0, 300, 1),
	FIREBURST("flame_spitter", List.of(), List.of("blaze"), cost(Items.IRON_INGOT, 3, Items.BLAZE_ROD, 1, Items.COPPER_INGOT, 2),
		fuel(1, Items.BLAZE_POWDER), 20, 0, 1),
	FIREBALL("bellows_cannon", List.of(), List.of("ghast"), cost(Items.IRON_INGOT, 5, Items.LEATHER, 2, Items.BLAZE_POWDER, 2),
		fuel(1, Items.FIRE_CHARGE), 40, 0, 1),
	BEAM("beam_lens", List.of(), List.of("guardian", "elder_guardian"), cost(Items.PRISMARINE_CRYSTALS, 4, Items.COPPER_INGOT, 2, Items.GLASS, 2),
		fuel(1, Items.PRISMARINE_CRYSTALS), 20, 0, 1),
	FANGS("jaw_rake", List.of(), List.of("evoker"), cost(Items.IRON_INGOT, 3, Items.BONE, 6),
		fuel(2, Items.BONE), 40, 0, 1),
	BLAST("hissing_charge", List.of(), List.of("creeper"), cost(Items.GUNPOWDER, 3, Items.PAPER, 1, Items.STRING, 1),
		null, 10, 0, 2),
	POTION("potion_sling", List.of(), List.of("witch"), cost(Items.LEATHER, 2, Items.STRING, 4, Items.STICK, 2),
		null, 20, 0, 1),
	// ---- the Rig ----
	/**
	 * Andy (2026-12-07): the Reactor Implant (Jaymo's Powers' item, {@code jaymospowers:reactor_implant}) is "crafted like
	 * those": studied by seeing an Octo Core's arms at work (another's, or your own), then built at a bench. Only with Powers.
	 */
	REACTOR("reactor_implant", List.of(), List.of(), cost(Items.IRON_INGOT, 6, Items.PISTON, 2, Items.COPPER_INGOT, 4, Items.REDSTONE_BLOCK, 1),
		null, 0, 0, 1, "jaymospowers:reactor_implant"),
	// ---- the brass implants ----
	/*
	 * Dege's implant picks (2026-12-13, "get: both"): Jaymo's Powers' five brass implants are sold in the steam towns and
	 * built at a Tinkerer's bench. Studied by seeing one worn (on anyone, or in your own body: {@link #ofImplant}). Only
	 * with Powers. A fitter puts them in.
	 */
	IMPLANT_BLADES("spring_blades", List.of(), List.of(), cost(Items.IRON_INGOT, 4, Items.PISTON, 1, Items.COPPER_INGOT, 2),
		null, 0, 0, 1, "jaymospowers:spring_blades"),
	IMPLANT_EYEPIECE("brass_eyepiece", List.of(), List.of(), cost(Items.SPYGLASS, 1, Items.GOLD_INGOT, 1, Items.COPPER_INGOT, 2, Items.GLASS_PANE, 1),
		null, 0, 0, 1, "jaymospowers:brass_eyepiece"),
	IMPLANT_MORTAR("wrist_mortar", List.of(), List.of(), cost(Items.IRON_INGOT, 4, Items.DISPENSER, 1, Items.COPPER_INGOT, 2, Items.GUNPOWDER, 2),
		null, 0, 0, 1, "jaymospowers:wrist_mortar"),
	IMPLANT_ESCAPEMENT("escapement", List.of(), List.of(), cost(Items.GOLD_INGOT, 4, Items.CLOCK, 2, Items.REDSTONE, 4, Items.COPPER_INGOT, 2),
		null, 0, 0, 1, "jaymospowers:escapement"),
	IMPLANT_KEY("tuning_key", List.of(), List.of(), cost(Items.IRON_INGOT, 2, Items.COPPER_INGOT, 3, Items.REDSTONE, 2, Items.TRIPWIRE_HOOK, 1),
		null, 0, 0, 1, "jaymospowers:tuning_key"),
	// ---- the nanites ----
	/*
	 * Andy's nanite picks (H13, 2026-12-09): Seed Nanites and every nanite gadget (Jaymo's Powers' nanite body, ported from Adam's
	 * Nanotech Body) are learned and built at a Tinkerer's bench, never in a crafting grid. Studied by watching nanites at work:
	 * someone's forms, tools or suit, or your own swarm (PowersCompat.nanitesAtWork). Only with Powers.
	 */
	SEED("seed_nanites", List.of(), List.of(), cost(Items.IRON_NUGGET, 4, Items.REDSTONE, 4, Items.COPPER_INGOT, 1),
		null, 0, 0, 8, "jaymosnanites:seed_nanites"),
	TRACKER("tracker_arrow", List.of(), List.of(), cost(Items.ARROW, 4, Items.REDSTONE, 1, Items.IRON_NUGGET, 1),
		null, 0, 0, 4, "jaymosnanites:tracker_arrow"),
	DART("tracker_dart", List.of(), List.of(), cost(Items.FEATHER, 1, Items.IRON_NUGGET, 2, Items.REDSTONE, 1),
		null, 0, 0, 4, "jaymosnanites:tracker_dart"),
	MAGNET("nanite_magnet", List.of(), List.of(), cost(Items.IRON_INGOT, 5, Items.REDSTONE, 2),
		null, 0, 0, 1, "jaymosnanites:nanite_magnet"),
	DIGGER("nanite_digger", List.of(), List.of(), cost(Items.IRON_INGOT, 6, Items.IRON_PICKAXE, 1, Items.REDSTONE, 2, Items.COPPER_INGOT, 1),
		null, 0, 0, 1, "jaymosnanites:nanite_digger"),
	BRUSH("nanite_brush", List.of(), List.of(), cost(Items.BRUSH, 1, Items.REDSTONE, 1, Items.COPPER_INGOT, 1),
		null, 0, 0, 1, "jaymosnanites:nanite_brush"),
	FOAM("nanite_foam", List.of(), List.of(), cost(Items.SLIME_BALL, 1, Items.GUNPOWDER, 1, Items.REDSTONE, 1),
		null, 0, 0, 3, "jaymosnanites:nanite_foam"),
	TAG("nanite_tag", List.of(), List.of(), cost(Items.LEAD, 1, Items.COPPER_INGOT, 2, Items.REDSTONE, 1),
		null, 0, 0, 1, "jaymosnanites:nanite_tag"),
	MEDICAL("medical_nanites", List.of(), List.of(), cost(Items.GLISTERING_MELON_SLICE, 1, Items.SUGAR, 1, Items.REDSTONE, 1),
		null, 0, 0, 2, "jaymosnanites:medical_nanites"),
	MENDING("mending_nanites", List.of(), List.of(), cost(Items.DIAMOND, 1, Items.AMETHYST_SHARD, 1, Items.GLASS_BOTTLE, 1, Items.REDSTONE, 1),
		null, 0, 0, 1, "jaymosnanites:mending_nanites"),
	/** (Andy's nanite suit pick v1) the Nanite Chamber, where a host leaves their swarm at home, built at a Tinkerer's bench. */
	CHAMBER("nanite_chamber", List.of(), List.of(), cost(Items.IRON_INGOT, 6, Items.GLASS, 3, Items.AMETHYST_SHARD, 4, Items.REDSTONE_BLOCK, 1),
		null, 0, 0, 1, "jaymosnanites:nanite_chamber");

	/** What it costs to build, item by item. */
	public record Part(Item item, int count) {
	}

	/** What one use spends: {@code count} of any one of {@code items}. */
	public record Fuel(int count, List<Item> items) {
	}

	/** The gadget's item id path (in {@code jaymoskingdoms}), and its lang key part. */
	public final String gadget;
	/** The Jaymo's Powers powers (id paths) it is seen in. */
	public final List<String> powers;
	/** The creatures (entity id paths) it is seen in. */
	public final List<String> mobs;
	/** What building one takes, at a bench. */
	public final List<Part> cost;
	/** What a use spends (null: nothing but the gadget's own wear, or the charge itself, or the potion it slings). */
	public final @Nullable Fuel fuel;
	/** The pause after a use (ticks), its durability (0: none), and how many one building makes. */
	public final int cooldown, durability, makes;

	/** Another mod's item that is this one's gadget (Jaymo's Powers' Reactor Implant and nanite gadgets), or null: ours. */
	public final net.minecraft.resources.@Nullable Identifier foreignItem;

	Mimic(String gadget, List<String> powers, List<String> mobs, List<Part> cost, @Nullable Fuel fuel, int cooldown, int durability, int makes) {
		this(gadget, powers, mobs, cost, fuel, cooldown, durability, makes, null);
	}

	Mimic(String gadget, List<String> powers, List<String> mobs, List<Part> cost, @Nullable Fuel fuel, int cooldown, int durability, int makes,
		@Nullable String foreignItem) {
		this.foreignItem = foreignItem != null ? net.minecraft.resources.Identifier.parse(foreignItem) : null;
		this.gadget = gadget;
		this.powers = powers;
		this.mobs = mobs;
		this.cost = cost;
		this.fuel = fuel;
		this.cooldown = cooldown;
		this.durability = durability;
		this.makes = makes;
	}

	/** The Reactor Implant's item, which Jaymo's Powers makes (this mod makes every other gadget). */
	public static final net.minecraft.resources.Identifier REACTOR_ITEM = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "reactor_implant");

	/** Whether this one's gadget is made by another mod ({@link #REACTOR} and the nanites, Jaymo's Powers), not registered here. */
	public boolean foreign() {
		return this.foreignItem != null;
	}

	/** The nanite gadgets: studied by watching nanites at work. */
	public boolean nanite() {
		return this.foreignItem != null && this.foreignItem.getNamespace().equals("jaymosnanites");
	}

	/** The abilities the notebook and the Mad Tinkerer list: all, but the Reactor Implant and the nanites only with Jaymo's Powers. */
	public static Mimic[] listed() {
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return values();
		}
		return java.util.Arrays.stream(values()).filter(m -> !m.foreign()).toArray(Mimic[]::new);
	}

	/** The notebook entry for a Jaymo's Powers implant kind ({@code Implants.kinds}' keys: "blades", "eyepiece"...), or null. */
	public static @Nullable Mimic ofImplant(String kind) {
		return byKey("implant_" + kind);
	}

	/** Its save key. */
	public String key() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

	public static @Nullable Mimic byKey(String key) {
		for (Mimic m : values()) {
			if (m.key().equals(key)) {
				return m;
			}
		}
		return null;
	}

	/** Every ability whose use marks a player of power {@code power} (an id path): Gravity shows both the lift and the cable. */
	public static List<Mimic> allOfPower(String power) {
		java.util.ArrayList<Mimic> out = new java.util.ArrayList<>();
		for (Mimic m : values()) {
			if (m.powers.contains(power)) {
				out.add(m);
			}
		}
		return out;
	}

	/** The ability whose use marks a player of power {@code power} (an id path), or null. */
	public static @Nullable Mimic ofPower(String power) {
		for (Mimic m : values()) {
			if (m.powers.contains(power)) {
				return m;
			}
		}
		return null;
	}

	private static List<Part> cost(Object... pairs) {
		java.util.ArrayList<Part> out = new java.util.ArrayList<>();
		for (int i = 0; i + 1 < pairs.length; i += 2) {
			out.add(new Part((Item)pairs[i], (Integer)pairs[i + 1]));
		}
		return List.copyOf(out);
	}

	private static Fuel fuel(int count, Item... items) {
		return new Fuel(count, List.of(items));
	}
}
