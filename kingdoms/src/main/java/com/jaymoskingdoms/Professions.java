package com.jaymoskingdoms;

import com.google.common.collect.ImmutableSet;
import com.jaymoskingdoms.world.hunters.Herbalists;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.21) The villager professions of a settlement's workers (builder, farmer, miner, woodcutter), so an MCA
 * villager promoted to the work shows it: in their name tag, their clothes, MCA's family tree. No job site takes
 * anyone on as one; only the settlement (or a player, through MCA's Professions menu) does.
 */
public final class Professions {
	/** The jobs, by name (MCA's Professions menu sends "profession.&lt;name&gt;"). */
	public static final List<String> JOBS = List.of("builder", "farmer", "miner", "woodcutter", "puller", "stablehand", "farrier");

	public static VillagerProfession BUILDER, FARMER, MINER, WOODCUTTER, PULLER, STABLEHAND, FARRIER;
	/** (0.5.54) A kingdom's court wizard: one of its elders, never a player's pick ({@link CourtWizards}). */
	public static VillagerProfession WIZARD;
	/** (0.7.291) A court's necromancer, a camp's shaman and blood witch: villagers in the office ({@link Casters}), never a player's pick. */
	public static VillagerProfession NECROMANCER, SHAMAN, BLOOD_WITCH;
	/** (0.7.299) A town's cook, at its cookhouse or tavern ({@link Meals}): taken on by the town, never a player's pick. Trades meals. */
	public static VillagerProfession COOK;
	/** A town's healer, at the infirmary cot and the mortar ({@link TownTrades}, {@link Healing}): taken on by the town, never a player's pick. */
	public static VillagerProfession HEALER;
	/** (0.7.490) A town's money-changer ({@link Currencies}): taken on by the town, never a player's pick. Trades coin for coin. */
	public static VillagerProfession CHANGER;
	/** A sky village's trader, in sky goods ({@link SkyTrades}): taken on by the village, never a player's pick. */
	public static VillagerProfession CLOUDWRIGHT;
	/** The sky folk's whaler and orchard keeper ({@link SkyTrades}): taken on by the village, never a player's pick. */
	public static VillagerProfession SKY_WHALER, AMBROSIA_FARMER;
	/** A steam town's tinker, engineer and airship captain ({@link SteamTrades}): taken on by the town, never a player's pick. */
	public static VillagerProfession TINKER, ENGINEER, AERONAUT;
	/** (medieval picks) An old age's descendant keeping the ruin's stall ({@code oldage/RuinFolk}): never a player's pick. Trades old goods. */
	public static VillagerProfession RUIN_KEEPER;
	/** A town's sexton, at the lych lantern ({@link Sextons}): a real job site, so anyone without a trade may take it up; the town takes one on too. */
	public static VillagerProfession SEXTON;
	/** A town's herbalist, at the herbalist's table ({@link Herbalists}): a real job site, so anyone without a trade may take it up; the town takes one on too. */
	public static VillagerProfession HERBALIST;
	/** A realm's dragon tamer ({@code dragons.RealmDragons}). */
	public static VillagerProfession DRAGON_TAMER;
	/**
	 * A realm's powder maker, at its powder garrison ({@link PowderMakers}): taken on by the town once it has a garrison,
	 * never a player's pick. Grinds black powder into the garrison and sells gunpowder (the data pack's trades).
	 */
	public static VillagerProfession POWDER_MAKER;
	/** A rich court's fool, in the belled hood and motley ({@link CourtLife}): one of its idle villagers, never a player's pick. */
	public static VillagerProfession JESTER;
	/** A village schoolhouse's teacher and a ranch's livestock keeper ({@link CivicHalls}): taken on by the town, never a player's pick. */
	public static VillagerProfession TEACHER, RANCHER;
	/** The workshop trades of Hearthstead's villages ({@link HearthVillages}): pottery, glassworks, dye works, weaver's yard, cooperage, cider press, dairy. */
	public static VillagerProfession POTTER, GLASSBLOWER, DYER, WEAVER, COOPER, CIDER_MAKER, DAIRY_HAND;
	/** A town's miller, at its windmill and horse mill ({@link Millers}): taken on by the town once it has a mill, never a player's pick. */
	public static VillagerProfession MILLER;
	/** A town's baker, at its oven ({@link Bakers}): taken on by a town with a mill, never a player's pick. */
	public static VillagerProfession BAKER;
	/** A rich town's painter, at its studio ({@link Painters}): taken on by the town once it has a studio, never a player's pick. */
	public static VillagerProfession PAINTER;
	/** A bigger town's sculptor, at its yard ({@link Sculptors}): taken on by the town once it has a yard, never a player's pick. */
	public static VillagerProfession SCULPTOR;

	private Professions() {
	}

	static void register() {
		BUILDER = register("builder", SoundEvents.VILLAGER_WORK_MASON);
		FARMER = register("farmer", SoundEvents.VILLAGER_WORK_FARMER);
		MINER = register("miner", SoundEvents.VILLAGER_WORK_TOOLSMITH);
		WOODCUTTER = register("woodcutter", SoundEvents.VILLAGER_WORK_FLETCHER);
		// (0.5.26)
		PULLER = register("puller", SoundEvents.VILLAGER_WORK_LEATHERWORKER);
		// (0.5.47)
		STABLEHAND = register("stablehand", SoundEvents.VILLAGER_WORK_SHEPHERD);
		FARRIER = register("farrier", SoundEvents.VILLAGER_WORK_ARMORER);
		// (0.5.54)
		WIZARD = register("wizard", SoundEvents.VILLAGER_WORK_CLERIC);
		// (0.7.291)
		NECROMANCER = register("necromancer", SoundEvents.VILLAGER_WORK_CLERIC);
		SHAMAN = register("shaman", SoundEvents.VILLAGER_WORK_LEATHERWORKER);
		BLOOD_WITCH = register("blood_witch", SoundEvents.VILLAGER_WORK_CLERIC);
		// (0.7.299)
		COOK = register("cook", SoundEvents.VILLAGER_WORK_BUTCHER);
		HEALER = register("healer", SoundEvents.VILLAGER_WORK_CLERIC);
		// (0.7.490)
		CHANGER = register("changer", SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
		CLOUDWRIGHT = register("cloudwright", SoundEvents.VILLAGER_WORK_SHEPHERD);
		SKY_WHALER = register("sky_whaler", SoundEvents.VILLAGER_WORK_FISHERMAN);
		AMBROSIA_FARMER = register("ambrosia_farmer", SoundEvents.VILLAGER_WORK_FARMER);
		TINKER = register("tinker", SoundEvents.VILLAGER_WORK_TOOLSMITH);
		ENGINEER = register("engineer", SoundEvents.VILLAGER_WORK_ARMORER);
		AERONAUT = register("aeronaut", SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
		RUIN_KEEPER = register("ruin_keeper", SoundEvents.VILLAGER_WORK_MASON);
		SEXTON = Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, JaymosKingdoms.id("sexton"), Sextons.profession());
		HERBALIST = Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, JaymosKingdoms.id("herbalist"), Herbalists.profession());
		DRAGON_TAMER = register("dragon_tamer", SoundEvents.VILLAGER_WORK_LEATHERWORKER);
		POWDER_MAKER = Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, JaymosKingdoms.id("powder_maker"), PowderMakers.profession());
		POTTER = register("potter", SoundEvents.VILLAGER_WORK_MASON);
		GLASSBLOWER = register("glassblower", SoundEvents.VILLAGER_WORK_ARMORER);
		DYER = register("dyer", SoundEvents.VILLAGER_WORK_LEATHERWORKER);
		WEAVER = register("weaver", SoundEvents.VILLAGER_WORK_SHEPHERD);
		COOPER = register("cooper", SoundEvents.VILLAGER_WORK_FLETCHER);
		CIDER_MAKER = register("cider_maker", SoundEvents.VILLAGER_WORK_FARMER);
		DAIRY_HAND = register("dairy_hand", SoundEvents.VILLAGER_WORK_BUTCHER);
		JESTER = register("jester", SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
		TEACHER = register("teacher", SoundEvents.VILLAGER_WORK_LIBRARIAN);
		RANCHER = register("rancher", SoundEvents.VILLAGER_WORK_SHEPHERD);
		MILLER = Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, JaymosKingdoms.id("miller"), Millers.profession());
		BAKER = Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, JaymosKingdoms.id("baker"), Bakers.profession());
		PAINTER = register("painter", SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
		SCULPTOR = register("sculptor", SoundEvents.VILLAGER_WORK_MASON);
		// the keepers of a town's eight storefronts
		Storefronts.professions(Professions::register);
		// the trade cities' relic dealer, titansmith and market steward
		TradeCities.professions();
	}

	private static VillagerProfession register(String name, SoundEvent sound) {
		Identifier id = JaymosKingdoms.id(name);
		VillagerProfession profession = new VillagerProfession(Component.translatable("entity.minecraft.villager." + id.getNamespace() + "." + name),
			PoiType.NONE, PoiType.NONE, ImmutableSet.of(), ImmutableSet.of(), sound, Int2ObjectMap.ofEntries());
		return Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, id, profession);
	}

	/** The profession for {@code role} (a builder's for the foreman too), or null if it isn't a worker's. */
	public static @Nullable VillagerProfession of(int role) {
		if (Folk.isBuilder(role)) {
			return BUILDER;
		}
		return role == Folk.FARMER ? FARMER : role == Folk.MINER ? MINER : role == Folk.WOODCUTTER ? WOODCUTTER : role == Folk.PULLER ? PULLER
			: role == Folk.STABLEHAND ? STABLEHAND : role == Folk.FARRIER ? FARRIER : role == Sorcery.WIZARD ? WIZARD
			: role == Sorcery.NECROMANCER ? NECROMANCER : role == Sorcery.SHAMAN || role == Orcs.SHAMAN ? SHAMAN : role == Sorcery.BLOOD_WITCH ? BLOOD_WITCH : null;
	}

	/** The role {@code profession} is (a builder's is {@link Folk#WORKER}), or -1 if it isn't one of these. */
	public static int role(Holder<VillagerProfession> profession) {
		return role(profession.value());
	}

	public static int role(VillagerProfession profession) {
		if (profession == BUILDER) {
			return Folk.WORKER;
		}
		return profession == FARMER ? Folk.FARMER : profession == MINER ? Folk.MINER : profession == WOODCUTTER ? Folk.WOODCUTTER
			: profession == PULLER ? Folk.PULLER : profession == STABLEHAND ? Folk.STABLEHAND : profession == FARRIER ? Folk.FARRIER
			: profession == WIZARD ? Sorcery.WIZARD : profession == NECROMANCER ? Sorcery.NECROMANCER : profession == SHAMAN ? Sorcery.SHAMAN
			: profession == BLOOD_WITCH ? Sorcery.BLOOD_WITCH : -1;
	}

	/** The role a job's name (one of {@link #JOBS}) is, or -1. */
	public static int role(String job) {
		return switch (job) {
			case "builder" -> Folk.WORKER;
			case "farmer" -> Folk.FARMER;
			case "miner" -> Folk.MINER;
			case "woodcutter" -> Folk.WOODCUTTER;
			case "puller" -> Folk.PULLER;
			case "stablehand" -> Folk.STABLEHAND;
			case "farrier" -> Folk.FARRIER;
			default -> -1;
		};
	}

	/** The look MCA dresses one of these in (the nearest of its own and vanilla's), or null if {@code profession} isn't one. */
	public static @Nullable String clothes(String profession) {
		return switch (profession) {
			case "jaymoskingdoms:builder" -> "minecraft:mason";
			case "jaymoskingdoms:farmer" -> "minecraft:farmer";
			case "jaymoskingdoms:miner" -> "mca:miner";
			case "jaymoskingdoms:woodcutter" -> "mca:lumberjack";
			case "jaymoskingdoms:puller" -> "minecraft:leatherworker";
			case "jaymoskingdoms:stablehand" -> "minecraft:shepherd";
			case "jaymoskingdoms:farrier" -> "minecraft:armorer";
			case "jaymoskingdoms:wizard" -> "minecraft:cleric";
			case "jaymoskingdoms:cook" -> "minecraft:butcher";
			case "jaymoskingdoms:healer" -> "minecraft:cleric";
			case "jaymoskingdoms:powder_maker" -> "minecraft:weaponsmith";
			case "jaymoskingdoms:tinker" -> "minecraft:toolsmith";
			case "jaymoskingdoms:engineer" -> "minecraft:armorer";
			case "jaymoskingdoms:aeronaut" -> "minecraft:cartographer";
			case "jaymoskingdoms:sexton" -> "minecraft:leatherworker";
			case "jaymoskingdoms:herbalist" -> "minecraft:cleric";
			case "jaymoskingdoms:dragon_tamer" -> "minecraft:leatherworker";
			case "jaymoskingdoms:potter" -> "minecraft:mason";
			case "jaymoskingdoms:glassblower" -> "minecraft:toolsmith";
			case "jaymoskingdoms:dyer", "jaymoskingdoms:weaver" -> "minecraft:shepherd";
			case "jaymoskingdoms:cooper" -> "minecraft:fletcher";
			case "jaymoskingdoms:cider_maker", "jaymoskingdoms:dairy_hand" -> "minecraft:farmer";
			case "jaymoskingdoms:relic_dealer" -> "minecraft:cleric";
			case "jaymoskingdoms:titansmith" -> "minecraft:armorer";
			case "jaymoskingdoms:market_steward" -> "minecraft:cartographer";
			case "jaymoskingdoms:teacher" -> "minecraft:librarian";
			case "jaymoskingdoms:rancher" -> "minecraft:shepherd";
			// (the flour-dusted apron)
			case "jaymoskingdoms:miller", "jaymoskingdoms:baker", "jaymoskingdoms:shop_baker" -> "mca:baker";
			case "jaymoskingdoms:shop_tailor" -> "minecraft:shepherd";
			case "jaymoskingdoms:shop_apothecary" -> "minecraft:cleric";
			case "jaymoskingdoms:shop_arms" -> "minecraft:armorer";
			case "jaymoskingdoms:shop_books" -> "minecraft:librarian";
			case "jaymoskingdoms:shop_general" -> "minecraft:leatherworker";
			case "jaymoskingdoms:shop_jewels", "jaymoskingdoms:shop_pawn" -> "minecraft:cartographer";
			default -> null;
		};
	}
}
