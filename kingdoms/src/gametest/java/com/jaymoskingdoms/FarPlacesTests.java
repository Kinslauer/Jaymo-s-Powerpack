package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.conczin.mca.entity.VillagerFactory;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the places cut from Silveran666's and VarunaLLC's maps: who lives in them and what they do for you, or to you.
 * (In a batch of their own, as all the castles' tests: they fill whole houses, which would crowd the townsfolk of the tests
 * beside them.)
 */
public final class FarPlacesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static Villager villager(final GameTestHelper helper, final Vec3 at) {
		final Vec3 to = helper.absoluteVec(at);
		final var v = VillagerFactory.newVillager(helper.getLevel()).withPosition(to).withAge(0).build(EntitySpawnReason.EVENT);
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		v.setPersistenceRequired();
		helper.getLevel().addFreshEntity(v);
		// (newcomers are helped down off roofs as they come in, and the box a test stands in counts as one)
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return v;
	}

	private static void job(final Villager v, final ResourceKey<VillagerProfession> job) {
		v.setVillagerData(v.getVillagerData().withProfession(v.registryAccess(), job).withLevel(2));
	}

	/** {@code e} has about {@code by} more health than {@code before}: a villager's own make takes a little off it or adds to it. */
	static boolean gained(final net.minecraft.world.entity.LivingEntity e, final float before, final double by) {
		final double more = e.getMaxHealth() - before;
		return more >= by * 0.7 && more <= by * 1.3;
	}

	/** A settled place {@code name} over the whole of this test. */
	private static String site(final GameTestHelper helper, final String name, final Map<String, Long> notes) {
		final BlockPos a = helper.absolutePos(BlockPos.ZERO), b = helper.absolutePos(new BlockPos(7, 7, 7));
		final BoundingBox box = BoundingBox.fromCorners(a, b);
		final String key = name + ":test" + a.asLong();
		FarSites.put(helper.getLevel().getServer(), key, new FarSites.Site(name, List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()), a.getY(), -1,
			Production.day(helper.getLevel().getServer()), notes));
		return key;
	}

	private static void unsite(final MinecraftServer server, final String key) {
		final Map<String, FarSites.Site> next = new HashMap<>(FarSites.all(server));
		next.remove(key);
		server.overworld().setAttached(FarSites.SITES, Map.copyOf(next));
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat, final String castle, final int reach) {
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.RED, seat, List.of()).withTreasury(500L);
		Factions.put(server, f);
		final BoundingBox walls = new BoundingBox(seat).inflatedBy(reach);
		final Map<String, CastleCourts.Court> next = new HashMap<>(server.overworld().getAttachedOrElse(CastleCourts.COURTS, Map.of()));
		next.put(Integer.toString(f.id()), new CastleCourts.Court(castle, List.of(walls.minX(), walls.minY(), walls.minZ(), walls.maxX(), walls.maxY(), walls.maxZ()),
			Production.day(server), false, List.of(), Map.of()));
		server.overworld().setAttached(CastleCourts.COURTS, Map.copyOf(next));
		return f;
	}

	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theFarPlacesHaveTheirSets(final GameTestHelper helper) {
		final var sets = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
		for (final String set : List.of("great_castle_nw", "sword_school", "great_tree", "bathhouse", "grey_town", "dark_spires", "stilt_village", "island_cathedral_1_1", "hill_palace_se",
			"quartz_palace", "mage_city", "hanging_town", "star_isle", "red_town", "ernmore", "nomport_nw", "agnoia_nw", "rust_factory")) {
			check(helper, sets.containsKey(JaymosKingdoms.id(set)), "no set %s", set);
		}
		final ServerLevel level = helper.getLevel();
		final LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/rust_factory")));
		int items = 0;
		for (int i = 0; i < 20; i++) {
			items += table.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO)).create(LootContextParamSets.CHEST), i + 1L).size();
		}
		check(helper, items >= 60, "the factory's chests gave %s things in twenty", items);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The Judge's palace's great hall stands where Powers wakes the dead: its floor under their feet, open air to walk in, a roof over all. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void thePalaceStandsWhereTheDeadWake(final GameTestHelper helper) {
		final var site = (MapBuilds.Site)helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(JaymosKingdoms.id("quartz_palace"));
		final int mx = 1248 * 16 + 8, mz = 1249 * 16 + 8;
		final Map<BlockPos, BlockState> hall = new HashMap<>();
		for (final MapBuilds.Part part : site.parts) {
			final StructureTemplate t = helper.getLevel().getServer().getStructureTemplateManager().get(part.template()).orElseThrow();
			final BlockPos corner = new BlockPos(mx + part.dx() - t.getSize().getX() / 2, site.overSea - part.ground(), mz + part.dz() - t.getSize().getZ() / 2);
			for (final var block : BuiltInBlocks.of(t)) {
				hall.put(block.pos().offset(corner), block.state());
			}
			helper.getLevel().getServer().getStructureTemplateManager().remove(part.template());
		}
		// the Judge, where they wake, the master, the fortune teller, the ring's middle and rim, and the hall's ends
		for (final double[] at : new double[][] {{0.5, -3.5}, {0.5, 5.5}, {-16.5, 33.5}, {2.5, 67.5}, {2.5, 49.5}, {14.5, 49.5}, {-9.5, 49.5}, {2.5, -28.5}, {-15.5, -27.5}, {20.5, 62.5}}) {
			final BlockPos feet = BlockPos.containing(20000 + at[0], 200, 20000 + at[1]);
			check(helper, solid(hall.get(feet.below())), "no floor at %s %s: %s", at[0], at[1], hall.get(feet.below()));
			check(helper, !solid(hall.get(feet)) && !solid(hall.get(feet.above())), "no room at %s %s", at[0], at[1]);
			boolean roof = false;
			for (int y = 3; y < 60; y++) {
				roof |= solid(hall.get(feet.above(y)));
			}
			check(helper, roof, "no roof over %s %s", at[0], at[1]);
		}
		Leftovers.clear(helper);
		helper.succeed();
	}

	private static boolean solid(final BlockState state) {
		return state != null && !state.isAir();
	}

	/** A template's blocks, read the way it places them. */
	private static final class BuiltInBlocks {
		static List<StructureTemplate.StructureBlockInfo> of(final StructureTemplate t) {
			final List<StructureTemplate.StructureBlockInfo> out = new java.util.ArrayList<>();
			for (final var block : BuiltInRegistries.BLOCK) {
				out.addAll(t.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), block));
			}
			return out;
		}
	}

	/** Three masters in turn: each only after the one before, a loss changes nothing, and the last gives their blade once. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theSwordSchool(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager master = villager(helper, new Vec3(4.5, 1.0, 4.5));
		for (int rank = 0; rank < SwordSchool.MASTERS; rank++) {
			SwordSchool.arm(master, rank);
			check(helper, master.getMaxHealth() >= SwordSchool.HEALTH[rank] && !master.getMainHandItem().isEmpty(), "master %s is unarmed or weak (%s)", rank, master.getMaxHealth());
			SwordSchool.ended(level, player, master, rank, "test", Duels.Outcome.LOST);
			check(helper, SwordSchool.bested(player, "test") == rank, "a loss counted");
			SwordSchool.ended(level, player, master, rank + 1, "test", Duels.Outcome.WON);
			check(helper, SwordSchool.bested(player, "test") == rank, "one was passed over");
			SwordSchool.ended(level, player, master, rank, "test", Duels.Outcome.WON);
			check(helper, SwordSchool.bested(player, "test") == rank + 1, "a win didn't count");
		}
		final var blade = SwordSchool.blade(level, master).getItem();
		check(helper, player.getInventory().countItem(blade) == 1, "%s blades given", player.getInventory().countItem(blade));
		SwordSchool.ended(level, player, master, 2, "test", Duels.Outcome.WON);
		check(helper, player.getInventory().countItem(blade) == 1, "a second blade");
		level.getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The hermit counts one visit a day and gives on the fourth; the bath costs its price, washes harm off and lifts for a day. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theHermitAndTheBath(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final Villager who = villager(helper, new Vec3(4.5, 1.0, 4.5));
		check(helper, QuietPlaces.visit(player, "t", 5L) == 1 && QuietPlaces.visit(player, "t", 5L) == 1 && QuietPlaces.visit(player, "t", 6L) == 2
			&& QuietPlaces.visit(player, "t", 7L) == 3 && QuietPlaces.visit(player, "t", 8L) == QuietPlaces.VISITS, "visits are counted wrong");
		check(helper, !QuietPlaces.gift(level, who).isEmpty(), "no gift");
		check(helper, !QuietPlaces.stay(level, player, who), "a free bath");
		// (twice over: the land may take silver only at a cut)
		Money.give(player, Money.stacks(Money.worth(2L * QuietPlaces.BATH)));
		final float before = player.getMaxHealth();
		check(helper, QuietPlaces.stay(level, player, who), "turned away with coin in hand");
		check(helper, player.getMaxHealth() == before + (float)QuietPlaces.LIFT && player.getHealth() == player.getMaxHealth(), "health %s of %s, from %s", player.getHealth(), player.getMaxHealth(), before);
		server.getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The red town after dark: strangers are fair game on the street, not in the inn, and never by day over a shut counter. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theRedTown(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final BlockPos in = helper.absolutePos(new BlockPos(5, 0, 5));
		final Map<String, Long> inn = Map.of("inn0", (long)in.getX(), "inn1", (long)in.getY(), "inn2", (long)in.getZ(), "inn3", in.getX() + 3L, "inn4", in.getY() + 5L, "inn5", in.getZ() + 3L);
		final String key = site(helper, FarTowns.RED, inn);
		final Villager towns = villager(helper, new Vec3(3.5, 1.0, 3.5));
		towns.setAttached(FarFolk.ROLE, "red_townsman");
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, FarTowns.red(towns), "not of the town");
		check(helper, FarTowns.fair(level, towns, player), "safe on the street");
		final Vec3 inside = helper.absoluteVec(new Vec3(6.5, 1.0, 6.5));
		player.snapTo(inside.x, inside.y, inside.z, 0.0F, 0.0F);
		check(helper, !FarTowns.fair(level, towns, player), "hunted in the inn");
		check(helper, FarTowns.shuts(towns) != FarTowns.open(level), "its doors keep the wrong hours");
		unsite(level.getServer(), key);
		level.getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The spires sell what our mages make, a little under the asking price. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theSpiresSellMagic(final GameTestHelper helper) {
		floor(helper);
		final String key = site(helper, FarTowns.SPIRES, Map.of());
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		for (final ResourceKey<VillagerProfession> job : List.of(VillagerProfession.CLERIC, VillagerProfession.LIBRARIAN, VillagerProfession.TOOLSMITH, VillagerProfession.LEATHERWORKER)) {
			final Villager v = villager(helper, new Vec3(3.5, 1.0, 3.5));
			job(v, job);
			final int wares = FarTowns.wares(v).size();
			// (the elements' staffs and wands come with Spell Engine, which isn't here)
			check(helper, wares >= (job == VillagerProfession.TOOLSMITH ? 2 : 6), "%s sells %s things", job.identifier(), wares);
			FarTowns.offers(v, player);
			check(helper, v.getOffers().stream().anyMatch(o -> o.getCostA().getCount() < o.getBaseCostA().getCount()), "%s sells nothing cheaper", job.identifier());
			v.discard();
		}
		unsite(helper.getLevel().getServer(), key);
		helper.getLevel().getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Settlers over ten days; the pirates' captain in his harness, harder than his men. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theHoldsThatAreWon(final GameTestHelper helper) {
		floor(helper);
		check(helper, WonHolds.due(0) == 0 && WonHolds.due(1) >= 1 && WonHolds.due(5) < WonHolds.SETTLERS && WonHolds.due(10) == WonHolds.SETTLERS && WonHolds.due(400) == WonHolds.SETTLERS,
			"settlers on days 1, 5, 10: %s, %s, %s", WonHolds.due(1), WonHolds.due(5), WonHolds.due(10));
		final Villager captain = villager(helper, new Vec3(2.5, 1.0, 2.5)), hand = villager(helper, new Vec3(5.5, 1.0, 5.5));
		final float before = captain.getMaxHealth();
		WonHolds.arm(captain, true);
		WonHolds.arm(captain, true);
		WonHolds.arm(hand, false);
		check(helper, gained(captain, before, WonHolds.CAPTAIN_HEALTH), "the captain has %s, from %s", captain.getMaxHealth(), before);
		check(helper, hand.getMaxHealth() < captain.getMaxHealth() && !hand.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && !hand.getMainHandItem().isEmpty(), "a hand without harness or blade");
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The school of magic: nothing before enrolling, one lesson a day, a test after every five, and a full mage after three. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void theSchoolOfMagic(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Villager teacher = villager(helper, new Vec3(4.5, 1.0, 4.5));
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, Academy.power(player) == 1.0F && !Academy.lesson(level, player, teacher), "taught a stranger");
		player.setAttached(Academy.STUDY, Academy.Study.NEW);
		int lessons = 0;
		for (int test = 1; test <= Academy.TESTS; test++) {
			for (int i = 0; i < Academy.PER_TEST; i++) {
				final Academy.Study s = Academy.study(player);
				player.setAttached(Academy.STUDY, new Academy.Study(s.lessons(), -5L, s.tests(), s.failed(), s.shown()));
				check(helper, Academy.lesson(level, player, teacher) && !Academy.lesson(level, player, teacher), "lesson %s, or a second the same day", lessons + 1);
				lessons++;
			}
			final Academy.Study s = Academy.study(player);
			player.setAttached(Academy.STUDY, new Academy.Study(s.lessons(), -5L, s.tests(), s.failed(), s.shown()));
			check(helper, !Academy.lesson(level, player, teacher), "a lesson with test %s due", test);
			Academy.passed(level, player, teacher);
			check(helper, Academy.study(player).tests() == test, "test %s didn't count", test);
		}
		check(helper, Academy.study(player).mage() && Math.abs(Academy.power(player) - (1.0F + Academy.LESSON * Academy.LESSONS + Academy.MAGE)) < 1.0E-4F, "a full mage at %s", Academy.power(player));
		server.getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Harm on Agnoia shuts it for ten days. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theDruidsPutYouOut(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, !Agnoia.shut(player), "shut out for nothing");
		Agnoia.harmed(level, player);
		check(helper, Agnoia.shut(player) && player.getAttachedOrElse(Agnoia.SHUT, 0L) == Production.day(level.getServer()) + Agnoia.DAYS, "not shut out for ten days");
		level.getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Steel drawn in the cathedral turns every realm of the Truth, and the cathedral most; its guards are the best there are. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void theCathedralsPeace(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction holy = realm(server, "Highchurch", helper.absolutePos(new BlockPos(3, 1, 3)), FarRealms.CATHEDRAL, 4);
		check(helper, FarRealms.sacred(server, holy) && FarRealms.truth(server, holy), "not the Truth's own");
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final int before = Reputation.get(player, holy.id());
		FarRealms.offence(level, holy, player, level.getGameTime());
		check(helper, Reputation.get(player, holy.id()) < before, "it doesn't mind");
		final Villager guard = villager(helper, new Vec3(5.5, 1.0, 5.5));
		final float health = guard.getMaxHealth();
		FarRealms.elite(guard, true);
		FarRealms.elite(guard, true);
		check(helper, gained(guard, health, 60.0) && guard.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE)
			&& guard.getAttributeValue(Attributes.ARMOR_TOUGHNESS) >= 8.0, "a guard like any other");
		server.getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The hill palace looks like any rich kingdom until one of its court is burned by your hand: then the realm turns on you alone. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void theCourtThatHides(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction f = realm(server, "Fairhill", helper.absolutePos(new BlockPos(3, 1, 3)), FarRealms.HILL, 4);
		final Villager courtier = villager(helper, new Vec3(4.5, 1.0, 4.5));
		courtier.setAttached(CastleCourts.COURTIER, f.id());
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, !HiddenCourt.proven(CastleCourts.of(server, f), player.getUUID()), "found out before anything was");
		HiddenCourt.burned(courtier, player);
		check(helper, HiddenCourt.proven(CastleCourts.of(server, f), player.getUUID()) && Reputation.get(player, f.id()) <= Reputation.MIN, "not found out: %s", Reputation.get(player, f.id()));
		server.getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The rulers' floor: a name well thought of carries further, and nobody's word is certain. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void aRulersWord(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final float word = Council.word(player, -77, -78);
		check(helper, word > 0.0F && word < 1.0F, "a stranger's word is worth %s", word);
		check(helper, FarPlaces.way(BlockPos.ZERO, new BlockPos(0, 0, -500)).getString().length() > 0, "no way to point");
		FarPlaces.learn(player, "agnoia");
		FarPlaces.learn(player, "agnoia");
		check(helper, FarPlaces.known(player, "agnoia") && !FarPlaces.known(player, "ernmore") && player.getAttached(FarPlaces.KNOWN).size() == 1, "what they know is wrong");
		helper.getLevel().getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The hanging town's four windmills, whichever way the town is turned: sails clear of every wall, and a shaft that reaches its stone. */
	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:castles")
	public void theHangingTownsWindmillsReachTheirStones(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerLevel level = helper.getLevel();
		final var site = (MapBuilds.Site)level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(JaymosKingdoms.id("hanging_town"));
		final Class<?> rotor = Class.forName("com.jaymoskitchen.mill.power.Rotor"), shafts = Class.forName("com.jaymoskitchen.mill.power.Shafts");
		final Object windmill = rotor.getField("WINDMILL").get(null);
		final Method clear = rotor.getMethod("sweepClear", net.minecraft.world.level.Level.class, BlockPos.class, Direction.class);
		int at = 0;
		for (final Rotation turn : List.of(Rotation.NONE, Rotation.CLOCKWISE_90)) {
			final BlockPos middle = new BlockPos(6000 + 400 * at++, 120, 6000);
			for (final MapBuilds.Part part : site.parts) {
				final StructureTemplate t = level.getServer().getStructureTemplateManager().get(part.template()).orElseThrow();
				final int x = part.dx() - t.getSize().getX() / 2, z = part.dz() - t.getSize().getZ() / 2;
				// (the mill hall's end of it is enough)
				if (x + t.getSize().getX() < -60 || x > -16 || z + t.getSize().getZ() < 0 || z > 36) {
					continue;
				}
				final BlockPos corner = middle.offset(new BlockPos(x, -part.ground(), z).rotate(turn));
				t.placeInWorld(level, corner, corner, new StructurePlaceSettings().setRotation(turn), level.getRandom(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
			}
			site.parts.forEach(p -> level.getServer().getStructureTemplateManager().remove(p.template()));
			for (final int[] hub : new int[][] {{-50, 26, 1}, {-50, 12, 1}, {-28, 26, -1}, {-28, 12, -1}}) {
				final BlockPos pos = middle.offset(new BlockPos(hub[0], 10, hub[1]).rotate(turn)), stone = middle.offset(new BlockPos(hub[0] + hub[2] * 4, 4, hub[1]).rotate(turn));
				final Direction in = turn.rotate(hub[2] > 0 ? Direction.EAST : Direction.WEST);
				check(helper, level.getBlockState(pos).getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(null) == in, "at %s, %s: %s", hub[0], hub[1], level.getBlockState(pos));
				check(helper, (boolean)clear.invoke(windmill, level, pos, in), "the sails at %s, %s strike something", hub[0], hub[1]);
				check(helper, BuiltInRegistries.BLOCK.getKey(level.getBlockState(stone).getBlock()).toString().equals("jaymoskitchen:grindstone"), "no stone at %s, %s: %s", hub[0], hub[1],
					level.getBlockState(stone));
				Object end = null;
				for (final Method m : shafts.getDeclaredMethods()) {
					if (m.getName().equals("follow") && m.getParameterCount() == 4) {
						m.setAccessible(true);
						end = m.invoke(null, level, pos, in, new java.util.ArrayList<BlockPos>());
					}
				}
				check(helper, end != null && end == level.getBlockEntity(stone), "the shaft at %s, %s ends at %s, not %s", hub[0], hub[1], end, stone);
			}
		}
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Rustfall's factory posts its foreman, with a name, a bar and more to it than a war mech, and none of its machines leaves. */
	@GameTest(skyAccess = true, environment = "jaymoskingdoms-test:castles")
	public void theFactoryHasItsForeman(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Class<?> factory = Class.forName("com.jaymospowers.power.zfighter.RustFactory");
		final BoundingBox box = BoundingBox.fromCorners(helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(7, 7, 7)));
		check(helper, (boolean)factory.getMethod("man", ServerLevel.class, BoundingBox.class).invoke(null, level, box), "nothing manned");
		final List<net.minecraft.world.entity.Mob> machines = level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, net.minecraft.world.phys.AABB.of(box).inflate(2.0),
			m -> m.entityTags().contains("jaymospowers.factory_foreman"));
		check(helper, machines.size() == 1, "%s foremen", machines.size());
		final var foreman = machines.getFirst();
		check(helper, foreman.getMaxHealth() == 440.0F && foreman.isPersistenceRequired() && foreman.hasCustomName(), "a foreman of %s", foreman.getMaxHealth());
		foreman.discard();
		Leftovers.clear(helper);
		helper.succeed();
	}
}
