package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.conczin.mca.entity.VillagerFactory;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** Game tests for Honor City: its guard's arms, its siege, the way from squire to knight, the hints that lead there and its start. */
public final class HonorCityTests {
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
		v.setPersistenceRequired();
		helper.getLevel().addFreshEntity(v);
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return v;
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat) {
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.BLUE, seat, List.of()).withTreasury(500L);
		Factions.put(server, f);
		return f;
	}

	private static Faction city(final MinecraftServer server, final BlockPos seat) {
		final Faction f = realm(server, "Honor", seat);
		final BoundingBox w = new BoundingBox(seat).inflatedBy(4);
		final Map<String, CastleCourts.Court> next = new HashMap<>(CastleCourts.all(server));
		next.put(Integer.toString(f.id()), new CastleCourts.Court(FarRealms.HONOR, List.of(w.minX(), w.minY(), w.minZ(), w.maxX(), w.maxY(), w.maxZ()),
			Production.day(server), false, List.of(), Map.of()));
		server.overworld().setAttached(CastleCourts.COURTS, Map.copyOf(next));
		return f;
	}

	private static void gone(final MinecraftServer server, final Faction... realms) {
		final Map<String, CastleCourts.Court> next = new HashMap<>(CastleCourts.all(server));
		for (final Faction f : realms) {
			next.remove(Integer.toString(f.id()));
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
		server.overworld().setAttached(CastleCourts.COURTS, Map.copyOf(next));
		server.overworld().removeAttached(HonorCity.STATE);
	}

	/** Every part of the city is known to the game, and its road can be told, opens to a deed, and is told in books. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void theCityAndItsRoadAreKnown(final GameTestHelper helper) {
		final var sets = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
		for (int i = 0; i < 25; i++) {
			final String part = "honor_city_" + i / 5 + "_" + i % 5;
			check(helper, sets.containsKey(JaymosKingdoms.id(part)), "no set %s", part);
			check(helper, HighCitadels.KINDS.stream().anyMatch(k -> k.structure().equals(JaymosKingdoms.id(part)) && k.court()), "%s is nobody's", part);
		}
		final LifeStory.Start road = LifeStory.Start.HONOR_SQUIRE;
		check(helper, RoadLocks.LOCKS.get(road).deeds().equals(List.of(HonorCity.FOUND_DEED)) && !RoadLocks.OPEN.contains(road), "its road isn't its deed's");
		check(helper, LifeStory.TERMS.containsKey(road) && LifeAims.AIMS.containsKey(road), "its road has no terms or aim");
		check(helper, helper.getLevel().getServer().getAdvancements().get(JaymosKingdoms.id(RoadLocks.ADVANCEMENT + "honor_squire")) != null, "no advancement");
		for (final String book : HonorHints.BOOKS) {
			check(helper, !LoreBooks.book(book).isEmpty(), "no book %s", book);
		}
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The guard goes in steel and the order in the old world's plate, whatever the stores hold. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void theGuardIsInSteel(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction city = city(server, helper.absolutePos(new BlockPos(3, 1, 3)));
		final Villager guard = villager(helper, new Vec3(5.5, 1.0, 5.5));
		check(helper, FarRealms.issued(level, city, guard, 1).is(Armory.STEEL_PLATE_PIECES.get(ArmorType.CHESTPLATE))
			&& SteelRealms.steelBlade(FarRealms.issued(level, city, guard, GuardKit.MAINHAND)) && SteelRealms.steel(server, city), "a guard without steel");
		final float health = guard.getMaxHealth();
		HonorCity.raise(guard);
		HonorCity.raise(guard);
		check(helper, FarRealms.issued(level, city, guard, 1).is(Items.NETHERITE_CHESTPLATE) && FarRealms.issued(level, city, guard, GuardKit.MAINHAND).is(Items.NETHERITE_SWORD)
			&& FarPlacesTests.gained(guard, health, 40.0), "a knight like any other");
		int harness = 0;
		for (final Harness.Slot slot : Harness.Slot.values()) {
			final ItemStack part = FarRealms.issued(level, city, guard, GuardKit.HARNESS + slot.ordinal());
			if (part != null) {
				check(helper, Harness.slotOf(part) == slot, "%s isn't worn there", part);
				harness++;
			}
		}
		check(helper, harness == 5, "%s harness parts", harness);
		check(helper, HonorCity.armour(level, city).size() == 6 && HonorCity.armour(level, city).stream().noneMatch(ItemStack::isEmpty), "a new knight's arms");
		gone(server, city);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Only a host with engines may raise a banner there; nobody else ever wears its crown; and a war on points costs it no freedom. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void onlyAGreatSiegeTakesIt(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
		final Faction city = city(server, seat);
		final Faction foe = realm(server, "Foemark", seat.offset(900, 0, 900));
		check(helper, Wars.declare(server, foe, city, true) == null, "no war");
		final WarData.War war = Wars.between(server, foe.id(), city.id());
		final BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
		final UUID lord = UUID.randomUUID();
		check(helper, "message.jaymoskingdoms.honor.land".equals(Banners.plant(level, war, foe, city, false, at, Optional.of(lord))), "taken a field at a time");
		check(helper, "message.jaymoskingdoms.honor.host".equals(Banners.plant(level, war, foe, city, true, at, Optional.of(lord))), "taken by a handful");
		Factions.update(server, foe.id(), f -> f.withHoldings(f.holdings().adjust(Folk.GUARD, HonorCity.HOST)));
		check(helper, "message.jaymoskingdoms.honor.engines".equals(Banners.plant(level, war, foe, city, true, at, Optional.of(lord))), "taken without engines");
		for (int i = 0; i < HonorCity.ENGINES; i++) {
			final SiegeEngine engine = Trebuchet.TYPE.create(level, EntitySpawnReason.COMMAND);
			engine.snapTo(seat.getX() + 1.0 + i * 3, seat.getY(), seat.getZ() + 1.0, 0.0F, 0.0F);
			engine.forWar();
			level.addFreshEntity(engine);
		}
		check(helper, Banners.plant(level, war, foe, city, true, at, Optional.of(lord)) == null, "a host with engines turned back");
		check(helper, HonorCity.besieged(server, war) && HonorCity.hold(server, city, 10L) == 72000L && HonorCity.hold(server, foe, 10L) == 10L, "not three days");
		check(helper, Wars.terms(server, war, foe.id(), 1000, false) == Wars.Terms.TRIBUTE && Wars.terms(server, war, foe.id(), 0, true) == Wars.Terms.VASSAL, "its freedom sold on points");
		check(helper, CastleCourts.crownless(server, city, lord) && !CastleCourts.barred(server, city, lord) && !CastleCourts.crownless(server, foe, lord), "its crown for the asking");
		HonorCity.taken(server, city, lord);
		check(helper, !CastleCourts.crownless(server, city, lord) && CastleCourts.crownless(server, city, UUID.randomUUID()), "the victor kept from the crown");
		Banners.dropWar(server, war.id());
		gone(server, city, foe);
		level.getEntitiesOfClass(SiegeEngine.class, new net.minecraft.world.phys.AABB(seat).inflate(12.0)).forEach(net.minecraft.world.entity.Entity::discard);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** A guard who gets to the banner tears it down. */
	@GameTest(environment = "jaymoskingdoms-test:court", maxTicks = 100)
	public void itsGuardsGoForTheBanner(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
		final Faction city = city(server, seat);
		final var guard = McaCompat.enlist(level, city, Folk.GUARD, seat, seat, 4);
		check(helper, guard != null, "nobody would serve");
		// (a newcomer comes in on open ground, which may be a way off)
		guard.mob().snapTo(seat.getX() + 1.5, seat.getY(), seat.getZ() + 0.5, 0.0F, 0.0F);
		final boolean[] torn = {false};
		check(helper, HonorCity.defend(level, city, seat, 48.0, 16.0, 2.5, by -> torn[0] = true) && torn[0], "a guard stood by it and did nothing");
		torn[0] = false;
		check(helper, HonorCity.defend(level, city, seat.offset(8, 0, 0), 48.0, 16.0, 2.5, by -> torn[0] = true) && !torn[0], "a guard near by doesn't trouble the siege");
		guard.mob().discard();
		gone(server, city);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** Vigil, foes and bout, in that order, make a knight; and to have stood in the city is to know it. */
	@GameTest(environment = "jaymoskingdoms-test:court")
	public void squireToKnight(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction city = city(server, helper.absolutePos(new BlockPos(3, 1, 3)));
		final Villager master = villager(helper, new Vec3(4.5, 1.0, 4.5));
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		HonorCity.watched(player, HonorCity.VIGIL);
		check(helper, !player.hasAttached(HonorCity.SQUIRE), "a vigil kept by nobody's squire");
		HonorCity.enrol(player);
		HonorCity.watched(player, HonorCity.VIGIL - 20);
		check(helper, !player.getAttached(HonorCity.SQUIRE).ready(), "a short night's watch was enough");
		HonorCity.watched(player, 20);
		check(helper, player.getAttached(HonorCity.SQUIRE).ready(), "a whole night's watch wasn't");
		final int before = Reputation.get(player, city.id());
		HonorCity.passed(level, player, master, city);
		check(helper, HonorCity.steps(player) == 1 && !player.getAttached(HonorCity.SQUIRE).ready(), "the first step");
		player.setAttached(HonorCity.SQUIRE, new HonorCity.Squire(1, HonorCity.VIGIL, HonorCity.FOES, -1L));
		check(helper, player.getAttached(HonorCity.SQUIRE).ready(), "the second step");
		HonorCity.passed(level, player, master, city);
		HonorCity.passed(level, player, master, city);
		check(helper, player.getAttached(HonorCity.SQUIRE).knight() && Reputation.get(player, city.id()) > before, "no knight after three steps");
		check(helper, player.getInventory().contains(s -> s.is(Armory.STEEL_PLATE_PIECES.get(ArmorType.CHESTPLATE))), "a knight without steel");
		HonorCity.found(player);
		check(helper, FarPlaces.known(player, FarRealms.HONOR) && RoadDeeds.has(player, HonorCity.FOUND_DEED), "the city unfound");
		server.getPlayerList().remove(player);
		gone(server, city);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The same tale twice is one hint; three different ones are enough. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void threeTalesMakeAHeading(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, HonorHints.hear(player, "tale_0") && !HonorHints.hear(player, "tale_0"), "heard twice over");
		HonorHints.read(player, "jaymoskingdoms:a_squires_song");
		HonorHints.read(player, "jaymoskingdoms:a_market_list");
		check(helper, player.getAttached(HonorHints.HEARD).size() == 2, "%s hints", player.getAttached(HonorHints.HEARD));
		HonorHints.read(player, "jaymoskingdoms:a_muster_roll");
		check(helper, player.getAttached(HonorHints.HEARD).size() == HonorHints.NEEDED, "%s hints", player.getAttached(HonorHints.HEARD));
		helper.getLevel().getServer().getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}
}
