package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hearthstead's villages, settled and worked by Kingdoms (Andy's picks, 2026-12-02; "can we integrate the MCA npcs into
 * these variants?"). Hearthstead (CobraCanaria8, linked unchanged) lays out furnished, walkable villages in twenty
 * styles, but its templates hold nobody: its own village life drove vanilla villagers and paid in emeralds, and is
 * switched off (Powers' {@code HearthsteadPreset}). Its villages are added beside Epic's, never in their place, so they
 * are villages allied to a kingdom, or (walled towns) a kingdom's fief, never a kingdom's seat.
 * <ul>
 * <li><b>Settling</b> ({@link #settle}): each of its pieces, once loaded and out of everyone's sight, gets its people,
 * MCA's villagers with MCA: a household for each house (its beds counted, close beds being one house's), a couple and
 * their children in MCA's family tree, or one on their own; and a worker for each trade lot ({@link #JOBS}), its trade's
 * profession kept for good. The town hall's worker is its headman, and becomes the village's elder.</li>
 * <li><b>Job halls</b> ({@link #found}): when the village is founded its lots are entered as the buildings Kingdoms knows
 * ({@link #BUILT}): the bakery a cookhouse (its cook), the inn and tavern a tavern, the smithy, butcher's, market, stable,
 * graveyard (its sexton), watchtower, training yard; its granary is taken as its storehouse; and the pieces are kept
 * from our builders. Its crafts become trades of their own: potter, glassblower, dyer, weaver, cooper, cider maker, dairy
 * hand ({@link Professions}), each working at their lot's furniture ({@link HearthWork}).</li>
 * <li><b>Walled towns</b> become a fief of the nearest kingdom (its lord on a throne, guards), as a Grim hold does
 * ({@link GrimSites#foundFief}); with no kingdom near, or it has its fiefs, a village.</li>
 * </ul>
 */
public final class HearthVillages {
	/** Tags on the people settled here: everyone, and the headman. */
	static final String FOLK_TAG = "jaymoskingdoms.hearth_folk", HEADMAN_TAG = "jaymoskingdoms.hearth_headman";
	/** Tag prefix naming the lot a worker works ({@code jaymoskingdoms.hearth_lot.pottery}). */
	static final String LOT_TAG = "jaymoskingdoms.hearth_lot.";
	/** Beds this near each other (blocks) are one household's. */
	static final int HOUSEHOLD_REACH = 6;
	/** At most this many in one household. */
	static final int HOUSEHOLD_MOST = 6;
	/** Nobody is settled while a player stands this near the piece, or looks its way from this near. */
	static final double TOO_NEAR = 16.0, IN_SIGHT = 64.0;
	/** A player looking within this of the piece sees it (cosine of the angle). */
	static final double SIGHT_COS = 0.5;

	private static final Pattern LOT = Pattern.compile("hearthstead:([a-z_]+)/([a-z_]+)/([a-z_0-9]+)");

	/** Each lot's worker's trade; null: a guard; absent: no worker of its own. */
	static final Map<String, Supplier<@Nullable VillagerProfession>> JOBS = Map.ofEntries(
		Map.entry("bakery", () -> Professions.COOK), Map.entry("bakery_oven", () -> Professions.COOK),
		Map.entry("inn", () -> Professions.COOK), Map.entry("tavern", () -> Professions.COOK),
		Map.entry("butcher", () -> vanilla(VillagerProfession.BUTCHER)), Map.entry("smokehouse", () -> vanilla(VillagerProfession.BUTCHER)),
		Map.entry("smithy", () -> vanilla(VillagerProfession.TOOLSMITH)),
		Map.entry("graveyard", () -> Professions.SEXTON), Map.entry("stable", () -> Professions.STABLEHAND),
		Map.entry("watchtower", () -> null), Map.entry("training_yard", () -> null),
		Map.entry("town_hall", () -> vanilla(VillagerProfession.NONE)),
		Map.entry("library", () -> vanilla(VillagerProfession.LIBRARIAN)), Map.entry("school", () -> vanilla(VillagerProfession.LIBRARIAN)),
		Map.entry("observatory", () -> vanilla(VillagerProfession.CARTOGRAPHER)), Map.entry("chapel", () -> vanilla(VillagerProfession.CLERIC)),
		Map.entry("pottery", () -> Professions.POTTER), Map.entry("glassworks", () -> Professions.GLASSBLOWER),
		Map.entry("dye_works", () -> Professions.DYER), Map.entry("weaver_yard", () -> Professions.WEAVER),
		Map.entry("cooperage", () -> Professions.COOPER), Map.entry("cider_press", () -> Professions.CIDER_MAKER),
		Map.entry("dairy_barn", () -> Professions.DAIRY_HAND),
		Map.entry("farm_small", () -> Professions.FARMER), Map.entry("farm_large", () -> Professions.FARMER),
		Map.entry("lumber_yard", () -> Professions.WOODCUTTER), Map.entry("mason_yard", () -> vanilla(VillagerProfession.MASON)),
		Map.entry("fishing_pond", () -> vanilla(VillagerProfession.FISHERMAN)), Map.entry("sheep_shed", () -> vanilla(VillagerProfession.SHEPHERD)));

	/** Each lot as one of Kingdoms' buildings ({@link Works.Built}; homes are houses). */
	static final Map<String, String> BUILT = Map.ofEntries(
		Map.entry("bakery", "cookhouse"), Map.entry("bakery_oven", "cookhouse"), Map.entry("inn", Planner.TAVERN), Map.entry("tavern", Planner.TAVERN),
		Map.entry("butcher", "butcher"), Map.entry("smokehouse", "butcher"), Map.entry("smithy", "smithy"), Map.entry("market", "market"),
		Map.entry("market_square", "market"), Map.entry("flower_stall", "stall"), Map.entry("graveyard", "graveyard"), Map.entry("stable", "stable"),
		Map.entry("watchtower", "tower"), Map.entry("training_yard", "training_hall"), Map.entry("archery_range", "training_hall"),
		Map.entry("apiary", "apiary"), Map.entry("animal_pen", "pen"), Map.entry("chicken_coop", "pen"), Map.entry("sheep_shed", "pen"),
		Map.entry("farm_small", "farm"), Map.entry("farm_large", "farm"), Map.entry("orchard", "farm"), Map.entry("vineyard", "farm"),
		Map.entry("pumpkin_patch", "farm"), Map.entry("berry_farm", "farm"), Map.entry("kitchen_garden", "farm"), Map.entry("well", "well"),
		Map.entry("wishing_well", "well"), Map.entry("campfire_circle", "fire_pit"), Map.entry("lumber_yard", "sawmill"),
		Map.entry("mason_yard", "mason"), Map.entry("small_home", "house"), Map.entry("cottage", "house"), Map.entry("twin_home", "house"),
		Map.entry("medium_home", "house"), Map.entry("large_home", "house"), Map.entry("longhouse", "house"), Map.entry("igloo", "house"));

	private HearthVillages() {
	}

	private static VillagerProfession vanilla(ResourceKey<VillagerProfession> key) {
		return BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(key).value();
	}

	/** One of Hearthstead's structures. */
	static boolean is(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> is(k.identifier().toString())).orElse(false);
	}

	static boolean is(String id) {
		return id.startsWith(Hearthstead.MOD + ":");
	}

	/** Its walled town ({@code hearthstead:walled_<style>}). */
	static boolean walled(String id) {
		return id.startsWith(Hearthstead.MOD + ":walled_");
	}

	/** A piece's lot ({@code bakery}, {@code small_home}, {@code town_0}) from its template, or "". */
	static String lot(String pieceName) {
		Matcher m = LOT.matcher(pieceName.toLowerCase(Locale.ROOT));
		return m.find() ? m.group(3) : "";
	}

	// ---- settling ------------------------------------------------------------------------------------------------

	/**
	 * Settles the piece in {@code box} (its template {@code name}) of the Hearthstead structure {@code id}: its households
	 * and its worker. False (try again later) while someone is too near or looking its way; true once done, or if there's
	 * nobody to settle (a street, a garden, a ruin).
	 */
	static boolean settle(ServerLevel level, StructureStart start, String id, BoundingBox box, String name) {
		if (id.contains(":ruins_")) {
			return true;
		}
		String lot = lot(name);
		List<List<BlockPos>> households = households(level, box);
		boolean worker = JOBS.containsKey(lot);
		if (households.isEmpty() && !worker) {
			return true;
		}
		if (seen(level, box)) {
			return false;
		}
		List<Villager> grown = new ArrayList<>();
		for (List<BlockPos> beds : households) {
			grown.addAll(household(level, beds));
		}
		if (worker) {
			Supplier<@Nullable VillagerProfession> job = JOBS.get(lot);
			VillagerProfession trade = job.get();
			Villager v = null;
			if (trade == null) {
				v = McaCompat.spawnGuard(level, Vec3.atBottomCenterOf(Construction.standable(level, box.getCenter(), 6)));
			} else {
				// a grown one of the house takes the trade if the lot has a household; otherwise a worker of its own
				for (Villager g : grown) {
					if (!g.isBaby()) {
						v = g;
						break;
					}
				}
				if (v == null) {
					v = McaCompat.visitor(level, Vec3.atBottomCenterOf(Construction.standable(level, box.getCenter(), 6)), null, false);
				}
				if (v != null && trade != vanilla(VillagerProfession.NONE)) {
					keepTrade(v, BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(trade));
				}
			}
			if (v != null) {
				v.setPersistenceRequired();
				v.addTag(FOLK_TAG);
				v.addTag(LOT_TAG + lot);
				if (lot.equals("town_hall")) {
					v.addTag(HEADMAN_TAG);
				}
			}
		}
		return true;
	}

	/** {@code v} takes up {@code trade} for good (a trade with no job block of its own is kept by having learnt a little of it). */
	static void keepTrade(Villager v, Holder<VillagerProfession> trade) {
		v.setVillagerData(v.getVillagerData().withProfession(trade));
		v.setVillagerXp(Math.max(1, v.getVillagerXp()));
	}

	/** The beds (their head halves) in {@code box}, grouped into households: beds within {@link #HOUSEHOLD_REACH} of each other are one. */
	static List<List<BlockPos>> households(ServerLevel level, BoundingBox box) {
		List<BlockPos> beds = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState st = level.getBlockState(p);
			if (st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == BedPart.HEAD) {
				beds.add(p.immutable());
			}
		}
		List<List<BlockPos>> out = new ArrayList<>();
		boolean[] taken = new boolean[beds.size()];
		for (int i = 0; i < beds.size(); i++) {
			if (taken[i]) {
				continue;
			}
			List<BlockPos> group = new ArrayList<>();
			group.add(beds.get(i));
			taken[i] = true;
			for (int g = 0; g < group.size(); g++) {
				for (int j = 0; j < beds.size(); j++) {
					if (!taken[j] && group.get(g).closerThan(beds.get(j), HOUSEHOLD_REACH)) {
						taken[j] = true;
						group.add(beds.get(j));
					}
				}
			}
			out.add(group);
		}
		return out;
	}

	/**
	 * A household for {@code beds}: one bed, someone on their own; two or more, a married couple and (for each bed past
	 * two, up to {@link #HOUSEHOLD_MOST}) a child of theirs. Each stands by a bed. Returns the grown ones.
	 */
	static List<Villager> household(ServerLevel level, List<BlockPos> beds) {
		List<Villager> grown = new ArrayList<>();
		int size = Math.min(beds.size(), HOUSEHOLD_MOST);
		if (size == 1) {
			Villager one = McaCompat.visitor(level, by(level, beds.getFirst()), null, false);
			if (one != null) {
				settled(one);
				grown.add(one);
			}
			return grown;
		}
		Villager mother = McaCompat.talePerson(level, by(level, beds.get(0)), null, true, "", false);
		Villager father = McaCompat.talePerson(level, by(level, beds.get(1)), null, false, "", false);
		if (mother != null) {
			settled(mother);
			grown.add(mother);
		}
		if (father != null) {
			settled(father);
			grown.add(father);
		}
		if (mother != null && father != null) {
			McaCompat.marry(mother, father);
		}
		for (int i = 2; i < size; i++) {
			Villager child = McaCompat.visitor(level, by(level, beds.get(i)), null, true);
			if (child == null) {
				continue;
			}
			settled(child);
			if (mother != null && father != null) {
				McaCompat.parents(level, child, mother, father);
			}
		}
		return grown;
	}

	private static void settled(Villager v) {
		v.setPersistenceRequired();
		v.addTag(FOLK_TAG);
	}

	/** Where to stand someone beside the bed at {@code bed}. */
	private static Vec3 by(ServerLevel level, BlockPos bed) {
		return Vec3.atBottomCenterOf(Construction.standable(level, bed, 3));
	}

	/** Someone would see people appear in {@code box}: a player stands near it, or looks its way from not far off. */
	static boolean seen(ServerLevel level, BoundingBox box) {
		Vec3 middle = Vec3.atCenterOf(box.getCenter());
		AABB area = AABB.of(box);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			if (area.inflate(TOO_NEAR).contains(p.position())) {
				return true;
			}
			Vec3 to = middle.subtract(p.getEyePosition());
			if (to.lengthSqr() < IN_SIGHT * IN_SIGHT && to.normalize().dot(p.getLookAngle()) > SIGHT_COS) {
				return true;
			}
		}
		return false;
	}

	// ---- founding -------------------------------------------------------------------------------------------------

	/**
	 * The Hearthstead village {@code start} (structure {@code id}) whose bell is at {@code bell} is founded: a walled town
	 * a fief of the nearest kingdom if it can be one, else a village allied to the nearest kingdom (on a small island always a free village: {@link Isles}); its lots entered as
	 * buildings, its granary its storehouse, its headman its elder, its pieces kept from our builders.
	 */
	static @Nullable Faction found(ServerLevel level, BlockPos bell, StructureStart start, String id) {
		MinecraftServer server = level.getServer();
		Faction founded = null;
		if (walled(id) && !Isles.small(level, bell)) {
			Faction lord = nearestKingdom(server, bell);
			if (lord != null && GrimSites.count(server, lord, true) < GrimSites.FIEFS_PER_KINGDOM) {
				founded = GrimSites.foundFief(level, start, "hearthstead_walled", lord, "message.jaymoskingdoms.hearth.fiefdom");
			}
		}
		if (founded == null) {
			founded = village(level, bell, start);
			Villages.ally(server, founded);
		}
		if (founded == null) {
			return null;
		}
		enter(server, founded, start);
		JaymosKingdoms.LOGGER.info("The Hearthstead {} by {} is {} ({})", id, bell, founded.name(), founded.type());
		return Factions.get(server, founded.id());
	}

	/** A village at {@code bell}: its elder the headman if there is one, its storehouse its granary if it has one. */
	private static Faction village(ServerLevel level, BlockPos bell, StructureStart start) {
		MinecraftServer server = level.getServer();
		var random = level.getRandom();
		DyeColor color = DyeColor.values()[random.nextInt(DyeColor.values().length)];
		Faction village = Faction.create(Factions.nextId(server), FactionType.VILLAGE, Names.village(random), color, bell,
			KingdomEvents.claim(server, bell, Villages.CLAIM_RADIUS));
		Factions.put(server, village);
		Villager headman = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, AABB.of(start.getBoundingBox()), v -> v.isAlive() && v.entityTags().contains(HEADMAN_TAG))) {
			headman = v;
			break;
		}
		if (headman != null) {
			Villager elder = headman;
			if (!McaCompat.keepsOwnName(elder)) {
				elder.setCustomName(Component.translatable("entity.jaymoskingdoms.elder_of", village.name()));
			}
			Factions.update(server, village.id(), f -> f.withLeader(Optional.of(elder.getUUID())));
		} else {
			Villages.chooseElder(level, Factions.get(server, village.id()));
		}
		BlockPos depot = null;
		for (StructurePiece piece : start.getPieces()) {
			if (lot(Seats.name(piece)).equals("granary")) {
				Seats.Room room = Seats.room(level, new Seats.Building(piece.getBoundingBox(), Seats.name(piece)), bell);
				if (room != null) {
					depot = Storehouse.adopt(level, Factions.get(server, village.id()), room, null);
				}
				break;
			}
		}
		if (depot == null) {
			Storehouse.build(level, Factions.get(server, village.id()));
		}
		JaymosKingdoms.LOGGER.info("The village of {} at {}", village.name(), bell);
		return Factions.get(server, village.id());
	}

	/** Its lots entered as {@code f}'s buildings ({@link #BUILT}), never rebuilt to a design of ours; every piece kept from the builders. */
	private static void enter(MinecraftServer server, Faction f, StructureStart start) {
		List<Works.Built> built = new ArrayList<>();
		for (StructurePiece piece : start.getPieces()) {
			BoundingBox b = piece.getBoundingBox();
			Holds.guard(server, f.id(), b);
			String entry = BUILT.get(lot(Seats.name(piece)));
			if (entry != null) {
				built.add(new Works.Built(entry, new BlockPos(b.minX(), b.minY(), b.minZ()), new BlockPos(b.maxX(), b.maxY(), b.maxZ())));
			}
		}
		if (!built.isEmpty()) {
			Works.update(server, f.id(), w -> {
				List<Works.Built> all = new ArrayList<>(w.built());
				all.addAll(built);
				return w.withBuilt(all);
			});
		}
	}

	/** The kingdom whose seat is nearest {@code at}, within a fief's reach ({@link GrimSites#RANGE}). */
	private static @Nullable Faction nearestKingdom(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = GrimSites.RANGE * GrimSites.RANGE;
		for (Faction k : Factions.all(server, FactionType.KINGDOM)) {
			double d = k.seat().distSqr(at);
			if (!k.fallen() && d <= bestD) {
				best = k;
				bestD = d;
			}
		}
		return best;
	}
}
