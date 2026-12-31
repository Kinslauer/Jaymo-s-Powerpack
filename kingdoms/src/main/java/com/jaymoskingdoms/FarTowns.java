package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Three of Silveran666's towns, each a village of its own ({@link Villages}), by Andy's picks of 2026-12-24.
 * <ul>
 * <li><b>The red town</b>: "a town of vampires". Its shops open at dusk and are shut by day ({@link #shuts}); its people are all
 * vampires, who know each other for what they are ({@link #red}). Inside its inn they leave everyone alone, and whoever they are
 * selling to; anyone else living who is about the place after dark is fair game ({@link #fair}).</li>
 * <li><b>The dark spires</b>, in swamps and dark forests: mages and alchemists, selling what ours already make (potions, tomes and
 * scrolls, staffs and wands, reagents) and everything they sell a little cheaper ({@link #OFF}).</li>
 * <li><b>The stilt village</b>: fishing folk out on the water.</li>
 * </ul>
 */
public final class FarTowns {
	static final String RED = "red_town", SPIRES = "dark_spires", STILTS = "stilt_village";
	private static final String TOWNSMAN = "red_townsman", INN = "inn";
	/** The most people each is founded with. */
	private static final int RED_FOLK = 16, SPIRE_FOLK = 14, STILT_FOLK = 12;
	/** Beds this near each other are one house, and what the inn reaches past them (blocks). */
	private static final int HOUSE = 9, INN_REACH = 6;
	/** The shops are open from here till the vampires' night is over (time of day). */
	static final long DUSK = 12000L;
	/** What the spires take off everyone else's price. */
	static final double OFF = 0.15;
	private static final int LINES = 3;

	private static final List<ResourceKey<VillagerProfession>> RED_TRADES = List.of(VillagerProfession.BUTCHER, VillagerProfession.CLERIC, VillagerProfession.LEATHERWORKER,
		VillagerProfession.WEAPONSMITH, VillagerProfession.LIBRARIAN, VillagerProfession.ARMORER, VillagerProfession.MASON, VillagerProfession.CARTOGRAPHER);
	private static final List<ResourceKey<VillagerProfession>> SPIRE_TRADES = List.of(VillagerProfession.CLERIC, VillagerProfession.LIBRARIAN, VillagerProfession.TOOLSMITH,
		VillagerProfession.LEATHERWORKER);
	private static final List<ResourceKey<VillagerProfession>> STILT_TRADES = List.of(VillagerProfession.FISHERMAN, VillagerProfession.FISHERMAN, VillagerProfession.FISHERMAN,
		VillagerProfession.FLETCHER, VillagerProfession.FISHERMAN, VillagerProfession.BUTCHER);

	private FarTowns() {
	}

	static void register() {
		FarSites.keep(RED, new FarSites.Keeper() {
			@Override
			public FarSites.Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
				return red(level, site);
			}

			@Override
			public void live(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here, long now) {
				redNight(level, site, now);
			}
		});
		FarSites.keep(SPIRES, (level, start, key, site) -> town(level, site, SPIRE_FOLK, SPIRE_TRADES));
		FarSites.keep(STILTS, (level, start, key, site) -> town(level, site, STILT_FOLK, STILT_TRADES));
	}

	/** An ordinary village moves in: one to a bed, and never fewer than half of {@code most}. */
	private static FarSites.Site town(ServerLevel level, FarSites.Site site, int most, List<ResourceKey<VillagerProfession>> trades) {
		List<BlockPos> beds = FarSites.beds(level, site, site.middle());
		int people = Math.clamp(beds.size(), most / 2, most);
		for (int i = 0; i < people; i++) {
			FarSites.lodge(level, beds, i, site.middle(), "", trades.get(i % trades.size()), i % 2 == 0);
		}
		return site.held(Villages.found(level, seat(level, site)).id());
	}

	private static BlockPos seat(ServerLevel level, FarSites.Site site) {
		Vec3 at = FarFolk.stand(level, site.middle(), 16);
		return at == null ? site.middle() : BlockPos.containing(at);
	}

	// ---- the red town --------------------------------------------------------------------------------------------------

	private static FarSites.Site red(ServerLevel level, FarSites.Site site) {
		List<BlockPos> beds = FarSites.beds(level, site, site.middle());
		// the inn: the house with the most beds under one roof
		BlockPos inn = beds.stream().max(Comparator.comparingInt((BlockPos b) -> (int)beds.stream().filter(o -> house(b, o)).count())
			.thenComparingInt(b -> -(int)b.distSqr(site.middle()))).orElse(site.middle());
		List<BlockPos> rooms = beds.stream().filter(b -> house(inn, b)).toList();
		AABB walls = new AABB(inn);
		for (BlockPos b : rooms) {
			walls = walls.minmax(new AABB(b));
		}
		walls = walls.inflate(INN_REACH, INN_REACH, INN_REACH);
		// (its people sleep in the other houses: the inn's beds are for guests)
		List<BlockPos> homes = new ArrayList<>(beds);
		homes.removeAll(rooms);
		for (int i = 0; i < RED_FOLK; i++) {
			Villager v = i == 0 ? FarFolk.person(level, inn, 5, TOWNSMAN, VillagerProfession.BUTCHER, true)
				: FarSites.lodge(level, homes, i - 1, site.middle(), TOWNSMAN, RED_TRADES.get(i % RED_TRADES.size()), i % 2 == 0);
			if (v != null) {
				if (i == 0) {
					v.addTag(WaysideInns.TAG);
				}
				Vampires.turn(level, v, Vampires.Kind.FEEDER);
			}
		}
		FarSites.Site held = site.held(Villages.found(level, seat(level, site)).id());
		double[] box = {walls.minX, walls.minY, walls.minZ, walls.maxX, walls.maxY, walls.maxZ};
		for (int i = 0; i < box.length; i++) {
			held = held.noted(INN + i, (long)Math.floor(box[i]));
		}
		return held;
	}

	private static boolean house(BlockPos a, BlockPos b) {
		return Math.abs(a.getX() - b.getX()) <= HOUSE && Math.abs(a.getZ() - b.getZ()) <= HOUSE && Math.abs(a.getY() - b.getY()) <= HOUSE;
	}

	static boolean inInn(FarSites.Site site, Entity e) {
		return site.notes().containsKey(INN + 0) && new AABB(site.note(INN + 0, 0), site.note(INN + 1, 0), site.note(INN + 2, 0), site.note(INN + 3, 0),
			site.note(INN + 4, 0), site.note(INN + 5, 0)).contains(e.position());
	}

	/** Its shops are open: from dusk till dawn. */
	static boolean open(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= DUSK && t < Vampires.NIGHT_TO;
	}

	/** After dark its people are up and about; by day they are in their houses, out of the sun. */
	private static void redNight(ServerLevel level, FarSites.Site site, long now) {
		boolean open = open(level);
		RandomSource random = level.getRandom();
		for (Villager v : level.getEntitiesOfClass(Villager.class, site.around(), v -> v.isAlive() && TOWNSMAN.equals(FarFolk.roleOf(v)))) {
			if (Downed.isDowned(v) || McaCompat.busy(v)) {
				continue;
			}
			if (!open) {
				if (level.canSeeSky(v.blockPosition())) {
					McaCompat.home(v).ifPresent(home -> walk(v, home.pos()));
				}
			} else if (v.isSleeping()) {
				v.stopSleeping();
			} else if (random.nextInt(8) == 0 && Vampires.prey(v) == null) {
				BlockPos to = v.blockPosition().offset(random.nextInt(33) - 16, 0, random.nextInt(33) - 16);
				if (Loaded.made(level, to) && FarFolk.stand(level, to, 3) instanceof Vec3 at && site.around().contains(at)) {
					walk(v, BlockPos.containing(at));
				}
			}
		}
	}

	private static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(to), 0.5F, 1);
	}

	/** {@code e} is one of the red town's, in their own town: nobody there cries out at what everyone there is. */
	static boolean red(Entity e) {
		return TOWNSMAN.equals(FarFolk.roleOf(e)) && e.level() instanceof ServerLevel level && level == level.getServer().overworld() && FarSites.at(level.getServer(), e, RED) != null;
	}

	/** {@code e} is alive, about the red town after dark, and neither in its inn nor at one of its counters. */
	static boolean fair(ServerLevel level, PathfinderMob mob, LivingEntity e) {
		Map.Entry<String, FarSites.Site> town = FarSites.at(level.getServer(), mob, RED);
		if (town == null || !town.getValue().inside(e) || inInn(town.getValue(), e) || Downed.isDowned(e) || Captives.bound(e) || Vampires.isVampire(e)) {
			return false;
		}
		return e instanceof ServerPlayer p ? Vampires.mortal(p) && !(p.containerMenu instanceof MerchantMenu) : Vampires.person(e);
	}

	/** {@code v} keeps a shop in the red town, and it is day: they won't have a word with {@code p}. */
	static boolean shuts(Villager v) {
		return v.level() instanceof ServerLevel level && !open(level) && red(v);
	}

	static void shut(ServerPlayer p, Villager v) {
		McaCompat.endTalk(p, v);
		FarFolk.say(p.level(), v, p, "red_town.shut", LINES);
	}

	// ---- the dark spires -----------------------------------------------------------------------------------------------

	/** (from {@code VillagerPriceMixin}, as {@code player} opens a trade) what the spires' mages and alchemists make, and their prices. */
	public static void offers(AbstractVillager villager, Player player) {
		if (!(villager instanceof Villager v) || v.isBaby() || !(v.level() instanceof ServerLevel level) || level != level.getServer().overworld()
			|| FarSites.at(level.getServer(), v, SPIRES) == null) {
			return;
		}
		FarFolk.stock(v, wares(v));
		for (MerchantOffer o : v.getOffers()) {
			o.addToSpecialPriceDiff(-(int)Math.floor(o.getBaseCostA().getCount() * OFF));
		}
	}

	/** What {@code v} makes, by their trade: the same things each time. */
	static List<MerchantOffer> wares(Villager v) {
		List<MerchantOffer> out = new ArrayList<>();
		Random own = new Random(v.getUUID().getLeastSignificantBits());
		var job = v.getVillagerData().profession();
		if (job.is(VillagerProfession.CLERIC)) {
			for (net.minecraft.core.Holder<Potion> p : List.of(Potions.STRONG_HEALING, Potions.REGENERATION, Potions.SWIFTNESS, Potions.FIRE_RESISTANCE, Potions.STRENGTH, Potions.NIGHT_VISION,
				Potions.INVISIBILITY)) {
				out.add(FarFolk.sale(p == Potions.INVISIBILITY ? 12 : 8, PotionContents.createItemStack(Items.POTION, p)));
			}
		} else if (job.is(VillagerProfession.LIBRARIAN)) {
			for (String element : some(own, 3, "fire", "ice", "lightning", "earth", "air", "water", "restoration")) {
				add(out, "jaymoskingdoms", element + "_tome", 24, 1);
			}
			for (String spell : some(own, 5, "arcane_bolt", "warding", "mending", "misty_step", "feather_fall", "identify", "find_familiar", "water_walk", "stone_skin", "dispel", "hut",
				"locate_object", "purify_food", "spider_climb")) {
				add(out, "jaymoskingdoms", "scroll_of_" + spell, 14, 1);
			}
		} else if (job.is(VillagerProfession.TOOLSMITH)) {
			for (String element : some(own, 3, "fire", "ice", "lightning", "earth", "air", "water", "restoration")) {
				add(out, "jaymoskingdoms", "wooden_" + element + "_staff", 16, 1);
				add(out, "jaymoskingdoms", "iron_" + element + "_wand", 30, 1);
			}
			add(out, "jaymoskingdoms", "wizard_staff", 24, 1);
			add(out, "jaymoskingdoms", "amethyst_wand", 20, 1);
		} else if (job.is(VillagerProfession.LEATHERWORKER)) {
			add(out, "jaymospowers", "quicksilver", 5, 2);
			add(out, "jaymospowers", "alchemical_salt", 4, 4);
			add(out, "jaymospowers", "purifying_salts", 6, 2);
			add(out, "jaymospowers", "saltpetre", 3, 6);
			add(out, "jaymospowers", "stardust", 14, 1);
			add(out, "jaymospowers", "ichor", 26, 1);
			add(out, "jaymospowers", "mandrake_root", 6, 3);
		}
		return out;
	}

	private static List<String> some(Random own, int n, String... of) {
		List<String> all = new ArrayList<>(List.of(of));
		java.util.Collections.shuffle(all, own);
		return all.subList(0, n);
	}

	private static void add(List<MerchantOffer> out, String mod, String path, int emeralds, int count) {
		Item item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(mod, path)).orElse(null);
		if (item != null) {
			out.add(FarFolk.sale(emeralds, new ItemStack(item, count)));
		}
	}
}
