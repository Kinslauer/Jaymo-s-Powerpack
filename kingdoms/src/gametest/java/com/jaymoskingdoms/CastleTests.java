package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Stakes;
import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.conczin.mca.entity.VillagerFactory;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** Game tests for TryzzMC's castles: their files, who holds court in them, the pink castle's fairies and the hollow it stands in. */
public final class CastleTests {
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

	private static Villager villager(final GameTestHelper helper, final Vec3 at, final Heritage.Kind blood) {
		final Vec3 to = helper.absoluteVec(at);
		final var v = VillagerFactory.newVillager(helper.getLevel()).withPosition(to).withAge(0).build(EntitySpawnReason.EVENT);
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		v.setPersistenceRequired();
		helper.getLevel().addFreshEntity(v);
		if (blood != null) {
			VillagerHeritage.born(v, blood, null);
		}
		return v;
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat, final PathfinderMob ruler, final String castle, final BoundingBox walls) {
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.RED, seat, List.of()).withTreasury(500L)
			.withLeader(Optional.of(ruler.getUUID()));
		Factions.put(server, f);
		((Enlisted)ruler).enlist(Folk.KING, f.id());
		final Map<String, CastleCourts.Court> next = new HashMap<>(server.overworld().getAttachedOrElse(CastleCourts.COURTS, Map.of()));
		next.put(Integer.toString(f.id()), new CastleCourts.Court(castle, List.of(walls.minX(), walls.minY(), walls.minZ(), walls.maxX(), walls.maxY(), walls.maxZ()),
			Production.day(server), false, List.of(), Map.of()));
		server.overworld().setAttached(CastleCourts.COURTS, Map.copyOf(next));
		return f;
	}

	/** How far a tile {@code d} from its build's middle is from the start of the structure that places it (a quarter's or a grid cell's own; 0 for another's tile). */
	private static int reach(final MapBuilds.Site site, final int d, final boolean x) {
		final int cell;
		if (!site.quarter.isEmpty()) {
			final int side = site.quarter.get(x ? 0 : 1);
			if ((d < 0 ? 0 : 1) != side) {
				return 0;
			}
			cell = (side == 0 ? -1 : 1) * MapBuilds.QUARTER_CHUNKS * 16;
		} else if (!site.grid.isEmpty()) {
			final int n = site.grid.get(2), i = site.grid.get(x ? 0 : 1), across = MapBuilds.GRID_CHUNKS * 16;
			if (Math.clamp(Math.floorDiv(d + n * across / 2, across), 0, n - 1) != i) {
				return 0;
			}
			cell = (i * 2 - (n - 1)) * across / 2;
		} else {
			cell = 0;
		}
		return Math.abs(d - cell);
	}

	/** Every build's tiles are there, and none reaches further from its start than a structure may. */
	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void everyCastleHasItsTiles(final GameTestHelper helper) {
		final var manager = helper.getLevel().getServer().getStructureTemplateManager();
		int builds = 0;
		for (final var e : helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE).entrySet()) {
			if (!(e.getValue() instanceof MapBuilds.Site site)) {
				continue;
			}
			builds++;
			for (final MapBuilds.Part part : site.parts) {
				final StructureTemplate t = manager.get(part.template()).orElse(null);
				check(helper, t != null && t.getSize().getX() > 0, "%s lacks %s", e.getKey().identifier(), part.template());
				check(helper, reach(site, part.dx(), true) + t.getSize().getX() / 2 + 1 <= MapBuilds.REACH && reach(site, part.dz(), false) + t.getSize().getZ() / 2 + 1 <= MapBuilds.REACH, "%s reaches too far", part.template());
				// (the game keeps every template it has read, and all of them at once are more than the tests' memory)
				manager.remove(part.template());
			}
		}
		check(helper, builds >= 25, "only %s builds", builds);
		final var sets = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
		for (final String set : List.of("pink_castles", "pink_castle_caves", "old_fallens", "castle_ruinss", "haunted_castles_nw", "fantasy_castles_se", "ice_castles_ne", "stonehills_sw")) {
			check(helper, sets.containsKey(JaymosKingdoms.id(set)), "no set %s", set);
		}
		Leftovers.clear(helper);
		helper.succeed();
	}

	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void everyRoomsChestHasSomething(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (final String room : List.of("armory", "kitchen", "library", "treasury", "ruin")) {
			final LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/castle_" + room)));
			int items = 0;
			for (int i = 0; i < 20; i++) {
				items += table.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(Vec3.ZERO))
					.create(LootContextParamSets.CHEST), i + 1L).size();
			}
			check(helper, items >= 20, "%s gave %s things in twenty chests", room, items);
		}
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** The hollow: open over its floor, rock left under the land, water in its walls gone. */
	@GameTest(skyAccess = true, environment = "jaymoskingdoms-test:castles")
	public void theHollowIsDugUnderTheLand(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 24; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		final BlockPos middle = helper.absolutePos(new BlockPos(3, 3, 3)), a = helper.absolutePos(BlockPos.ZERO), b = helper.absolutePos(new BlockPos(7, 23, 7));
		final BoundingBox box = BoundingBox.fromCorners(a, b);
		new CaveHollow(middle.getX(), middle.getY(), middle.getZ()).postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(1L), box,
			ChunkPos.containing(middle), middle);
		check(helper, !level.getBlockState(middle).isAir() && level.getBlockState(middle.above()).isAir() && level.getBlockState(middle.above(10)).isAir(), "it isn't open over its floor");
		check(helper, !level.getBlockState(b.offset(-3, -2, -3)).isAir(), "it breaks through the land");
		final CaveHollow hollow = new CaveHollow(0, MapBuilds.CAVE_GROUND, 0);
		check(helper, hollow.floor(0.0) == MapBuilds.CAVE_GROUND && hollow.floor(121.0) > MapBuilds.CAVE_GROUND + 8 && hollow.top(0.0) >= MapBuilds.CAVE_GROUND + 118, "its shape is wrong");
		Leftovers.clear(helper);
		helper.succeed();
	}

	/** A fairy person: Faerie, half as tall; sells sweets; a caught small one shuts them and the Rubber-folk up; letting her go mends it with the first. */
	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:castles")
	public void theFairiesRememberABottle(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final String key = "test:" + helper.absolutePos(BlockPos.ZERO).asLong();
		final BlockPos a = helper.absolutePos(BlockPos.ZERO), b = helper.absolutePos(new BlockPos(7, 7, 7));
		final BoundingBox box = BoundingBox.fromCorners(a, b);
		final Map<String, PinkCastle.Home> homes = new HashMap<>(PinkCastle.all(server));
		homes.put(key, new PinkCastle.Home(List.of(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()), a.getY(), false, PinkCastle.SMALL, 0L, List.of(),
			List.of(), List.of(), Map.of(), Map.of()));
		server.overworld().setAttached(PinkCastle.HOMES, Map.copyOf(homes));
		final Villager person = villager(helper, new Vec3(2.5, 1.0, 2.5), null);
		final float tall = person.getBbHeight();
		PinkCastle.fairy(person, key);
		check(helper, HeritageVariants.of(person) == HeritageVariants.Variant.FAERIE, "not of the Faerie look");
		check(helper, person.getBbHeight() < tall * 0.75F, "%s tall, from %s", person.getBbHeight(), tall);
		final Villager rubber = villager(helper, new Vec3(5.5, 1.0, 5.5), Heritage.Kind.RUBBERFOLK);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 2.5));
		PinkCastle.offers(person, player);
		check(helper, person.getOffers().stream().anyMatch(o -> o.getResult().is(Items.PEONY)), "no flowers for sale");
		check(helper, !PinkCastle.shuns(player, person) && !PinkCastle.shuns(player, rubber), "shunned for nothing");
		final String who = player.getStringUUID();
		for (int day = 1; day <= PinkCastle.FRIEND_DAYS; day++) {
			final long d = day;
			PinkCastle.put(server, key, h -> h.visited(who, d));
		}
		check(helper, PinkCastle.all(server).get(key).friend(who), "no friend after three days");
		final Entity small = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.fromNamespaceAndPath("jaymospowers", "pink_fairy")).create(level, EntitySpawnReason.EVENT);
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 2.0, 3.5));
		small.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		small.addTag("jaymoskingdoms.castle_fairy." + key);
		level.addFreshEntity(small);
		helper.runAfterDelay(2, () -> {
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
			player.setShiftKeyDown(true);
			small.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
			check(helper, small.isRemoved(), "she wasn't caught");
		});
		helper.runAfterDelay(6, () -> {
			final PinkCastle.Home h = PinkCastle.all(server).get(key);
			check(helper, h.small() == PinkCastle.SMALL - 1, "%s small ones left", h.small());
			check(helper, !h.friend(who) && PinkCastle.shuns(player, person), "the fairy people don't mind");
			check(helper, PinkCastle.shuns(player, rubber), "the Rubber-folk don't mind");
			final ItemStack bottle = player.getInventory().getNonEquipmentItems().stream().filter(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals("bottled_fairy"))
				.findFirst().orElse(ItemStack.EMPTY);
			check(helper, !bottle.isEmpty(), "no bottled fairy");
			player.setItemInHand(InteractionHand.MAIN_HAND, bottle.copy());
			player.setShiftKeyDown(true);
			player.getMainHandItem().use(level, player, InteractionHand.MAIN_HAND);
		});
		helper.runAfterDelay(12, () -> {
			final PinkCastle.Home h = PinkCastle.all(server).get(key);
			check(helper, !PinkCastle.shuns(player, person) && h.cool().contains(who) && h.small() == PinkCastle.SMALL, "not forgiven: %s", h);
			check(helper, PinkCastle.shuns(player, rubber), "the Rubber-folk forgot at once");
			server.getPlayerList().remove(player);
			final Map<String, PinkCastle.Home> rest = new HashMap<>(PinkCastle.all(server));
			rest.remove(key);
			server.overworld().setAttached(PinkCastle.HOMES, Map.copyOf(rest));
			Leftovers.clear(helper);
			helper.succeed();
		});
	}

	/** The haunted castle's ruler and guards turn, its townsfolk don't; a living stranger is fair game inside its walls alone; freeing it empties the court. */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:court")
	public void theVampireCourt(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
		final Villager ruler = villager(helper, new Vec3(3.5, 1.0, 3.5), Heritage.Kind.HEARTLANDER), guard = villager(helper, new Vec3(1.5, 1.0, 1.5), Heritage.Kind.HEARTLANDER),
			towns = villager(helper, new Vec3(6.5, 1.0, 1.5), Heritage.Kind.HEARTLANDER);
		final Faction f = realm(server, "Darkhold", seat, ruler, CastleCourts.HAUNTED, new BoundingBox(seat).inflatedBy(20));
		((Enlisted)guard).enlist(Folk.GUARD, f.id());
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 6.5));
		player.setPermanentlyInvulnerable(true);
		helper.succeedWhen(() -> {
			check(helper, CastleCourts.vampires(server, f), "no vampire court");
			if (((Worker)guard).role() != Folk.GUARD && !Vampires.isVampire(guard)) {
				// (a realm short of a foreman makes one of whoever is by)
				((Enlisted)guard).enlist(Folk.GUARD, f.id());
			}
			check(helper, Vampires.isVampire(ruler) && Vampires.isVampire(guard), "ruler %s, guard %s (role %s of %s, gone %s)", Vampires.isVampire(ruler), Vampires.isVampire(guard),
				((Worker)guard).role(), ((Worker)guard).factionId(), guard.getRemovalReason());
			check(helper, !Vampires.isVampire(towns), "a townsman was turned");
			check(helper, CastleCourts.home(guard), "the guard isn't at home");
			final LivingEntity prey = CastleCourts.quarry(level, guard, 16.0, -7L);
			check(helper, prey == player, "they'd go for %s (role %s of %s; the court is %s)", prey, prey instanceof Worker w ? w.role() : null, prey instanceof Worker w ? w.factionId() : null, f.id());
			check(helper, !CastleCourts.still(level, guard, towns), "they'd go for their own town");
			CastleCourts.end(server, f, null);
			check(helper, guard.isRemoved() && !CastleCourts.vampires(server, Factions.get(server, f.id())), "the court stayed");
			server.getPlayerList().remove(player);
			Leftovers.clear(helper);
		});
	}

	/**
	 * The blood witch at the haunted castle's court: one of her, with Ochre Avarice on, on no roster; killed by a player it's theirs and nobody
	 * comes after her, killed by anybody else another does.
	 */
	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:court")
	public void theCourtsBloodWitch(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!McaCompat.LOADED || !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		floor(helper);
		final ServerLevel level = helper.getLevel(), home = level.getServer().overworld();
		final MinecraftServer server = level.getServer();
		final String wreaths = "com.jaymospowers.wreaths.";
		final var wears = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) Class.forName(wreaths + "WreathKeepers").getField("WEARS").get(null);
		home.removeAttached((net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) Class.forName(wreaths + "SigilWreaths").getField("OUT").get(null));
		home.removeAttached((net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) Class.forName(wreaths + "WreathKeepers").getField("PARTED").get(null));
		home.removeAttached(CourtWitch.HERE);
		final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
		final Villager ruler = villager(helper, new Vec3(3.5, 1.0, 3.5), Heritage.Kind.HEARTLANDER);
		final Faction f = realm(server, "Grimhold", seat, ruler, CastleCourts.HAUNTED, new BoundingBox(seat).inflatedBy(20));
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(6.5, 1.0, 6.5));
		player.setPermanentlyInvulnerable(true);
		final java.util.function.Supplier<List<Villager>> about = () -> level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(seat).inflate(16.0),
			v -> v.isAlive() && CourtWitch.is(v));
		try {
			check(helper, PowersCompat.wreathKept(server, "AVARICE"), "Avarice should be hers still");
			CourtWitch.tend(level, f);
			CourtWitch.tend(level, f);
			check(helper, about.get().size() == 1, "one witch should be there, not %s", about.get().size());
			final Villager first = about.get().getFirst();
			check(helper, ((Worker)first).role() == Sorcery.BLOOD_WITCH && ((Worker)first).factionId() == f.id(), "she should be a blood witch of the court's: %s of %s", ((Worker)first).role(), ((Worker)first).factionId());
			check(helper, first.hasAttached(wears) && first.getMaxHealth() >= 200.0F, "with the wreath on: %s, %s", first.hasAttached(wears), first.getMaxHealth());
			check(helper, first.getY() < seat.getY() + 2.0, "on the floor by the throne, not at %s, the seat being %s", first.position(), seat);
			first.hurtServer(level, level.damageSources().generic(), 100000.0F);
			first.discard();
			check(helper, PowersCompat.wreathKept(server, "AVARICE"), "it's still theirs to have");
			for (int i = 0; i < 6; i++) {
				CourtWitch.tend(level, f);
			}
			check(helper, about.get().size() == 1 && about.get().getFirst() != first, "another should come: %s", about.get().size());
			final Villager next = about.get().getFirst();
			check(helper, next.hasAttached(wears), "and she has it on");
			next.kill(level);
			check(helper, PowersCompat.wreathKept(server, "AVARICE"), "nobody has won it yet");
			for (int i = 0; i < 6; i++) {
				CourtWitch.tend(level, f);
			}
			final Villager last = about.get().getFirst();
			KingdomEvents.workerDied(level, (Worker)last, level.damageSources().playerAttack(player));
			final var holdings = Factions.get(server, f.id()).holdings();
			check(helper, holdings.count(Sorcery.BLOOD_WITCH) == 0 && holdings.vacancies().getOrDefault(Folk.roleName(Sorcery.BLOOD_WITCH), 0) == 0, "nobody should be hired in her place");
			net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(last, level.damageSources().playerAttack(player));
			last.discard();
			check(helper, !PowersCompat.wreathKept(server, "AVARICE"), "a player beat her: it's out in the world");
			final var lies = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(seat).inflate(16.0),
				i -> BuiltInRegistries.ITEM.getKey(i.getItem().getItem()).getPath().equals("ochre_avarice"));
			check(helper, lies.size() == 1, "and lies where she stood: %s", lies.size());
			lies.forEach(Entity::discard);
			for (int i = 0; i < 6; i++) {
				CourtWitch.tend(level, f);
			}
			check(helper, about.get().isEmpty(), "nobody comes after her");
		} finally {
			about.get().forEach(Entity::discard);
			home.removeAttached(CourtWitch.HERE);
			server.getPlayerList().remove(player);
			Leftovers.clear(helper);
		}
		helper.succeed();
	}

	/** The high elves: five times the price, no work or crown for an outsider; three deeds bring the price down, the crown stays theirs. */
	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:castles")
	public void theHighElves(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos seat = helper.absolutePos(new BlockPos(3, 1, 3));
		final Villager ruler = villager(helper, new Vec3(3.5, 1.0, 3.5), Heritage.Kind.ELVEN);
		final Faction f = realm(server, "Whitehall", seat, ruler, CastleCourts.FANTASY, new BoundingBox(seat).inflatedBy(3));
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 1.5));
		check(helper, CastleCourts.elves(f) && Purists.is(f) && Purists.blood(f) == Heritage.Kind.ELVEN, "not proud of their blood");
		check(helper, CastleCourts.barred(f, player), "an outsider may serve");
		check(helper, CastleCourts.markup(f, player) == CastleCourts.OUTSIDER_PRICE - 1.0, "priced at %s over", CastleCourts.markup(f, player));
		for (int i = 0; i < CastleCourts.DEEDS; i++) {
			check(helper, !CastleCourts.thanked(f, player), "thanked after %s", i);
			CastleCourts.deed(level, player, f, "raid");
		}
		check(helper, CastleCourts.thanked(f, player) && CastleCourts.markup(f, player) == CastleCourts.THANKED_PRICE - 1.0, "three deeds changed nothing");
		check(helper, CastleCourts.barred(f, player), "the thanked may rule");
		Heritage.set(player, Heritage.Kind.SYLVAN, true);
		check(helper, CastleCourts.barred(f, player), "woodland folk passed as elves");
		Heritage.set(player, Heritage.Kind.ELVEN, true);
		check(helper, !CastleCourts.barred(f, player), "elves barred from their own court");
		check(helper, Peoples.of(Heritage.Kind.ELVEN) == Peoples.People.ELVEN && Peoples.of(Heritage.Kind.SYLVAN) == Peoples.People.SYLVAN, "shared people");
		check(helper, HomeLands.home(Heritage.Kind.ELVEN) != HomeLands.home(Heritage.Kind.SYLVAN), "shared homeland");
		for (final Heritage.Kind kind : List.of(Heritage.Kind.ELVEN, Heritage.Kind.SYLVAN)) {
			final boolean elven = kind == Heritage.Kind.ELVEN;
			check(helper, LifeStory.Question.BORN.answers().stream().anyMatch(a -> a.heritage() == kind && a.key().equals(elven ? "archive" : "forest")),
				"missing birthplace for %s", kind);
			for (final String family : List.of("archivists", "grovekeepers")) {
				final LifeStory.Answer answer = LifeStory.Question.RAISED.answers().stream().filter(a -> a.key().equals(family)).findFirst().orElseThrow();
				check(helper, answer.fits(kind) == (elven == family.equals("archivists")), "wrong upbringing %s for %s", family, kind);
			}
		}
		for (final HeritageVariants.Variant elf : List.of(HeritageVariants.Variant.HIGHELF, HeritageVariants.Variant.MOONELF, HeritageVariants.Variant.BLOODELF)) {
			check(helper, HeritageVariants.at(Heritage.Kind.ELVEN, elf.index()) == elf, "lost look %s", elf);
			check(helper, !HeritageVariants.of(Heritage.Kind.SYLVAN).contains(elf), "shared look %s", elf);
			ruler.setAttached(Heritage.HERITAGE, Heritage.Kind.SYLVAN.key());
			ruler.setAttached(HeritageVariants.VARIANT, elf.key());
			check(helper, HeritageVariants.legacyElf(ruler), "missed old elf %s", elf);
			VillagerHeritage.born(ruler, Heritage.Kind.ELVEN, null);
			check(helper, HeritageVariants.of(ruler) == elf, "changed saved look %s", elf);
		}
		server.getPlayerList().remove(player);
		Leftovers.clear(helper);
		helper.succeed();
	}

	/**
	 * A thrown stick stays in a vampire and burns it, and lights it again if something puts it out (as going down does). It
	 * lands on the chest: in the head it would put them down, which puts them out for a moment.
	 */
	@GameTest(maxTicks = 100, environment = "jaymoskingdoms-test:castles")
	public void aThrownStickStakes(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Villager vampire = villager(helper, new Vec3(3.5, 1.0, 3.5), Heritage.Kind.HEARTLANDER);
		Vampires.turn(level, vampire, Vampires.Kind.FEEDER);
		check(helper, Vampires.isVampire(vampire), "not turned");
		final Villager thrower = villager(helper, new Vec3(1.5, 1.0, 1.5), Heritage.Kind.HEARTLANDER);
		final ItemStack stick = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(Vampires.STICK_ITEM)));
		check(helper, !stick.isEmpty(), "no %s", Vampires.STICK_ITEM);
		final var thrown = new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(level, thrower, stick);
		thrown.setPos(vampire.getX(), vampire.getY(0.6), vampire.getZ() - 0.5);
		level.addFreshEntity(thrown);
		vampire.hurtServer(level, level.damageSources().thrown(thrown, thrower), 2.0F);
		check(helper, Stakes.count(vampire) == 1, "%s in it", Stakes.count(vampire));
		check(helper, vampire.isOnFire() && thrown.isRemoved(), "burning %s, the stick gone %s", vampire.isOnFire(), thrown.isRemoved());
		vampire.clearFire();
		helper.runAfterDelay(Stakes.CHECK_EVERY + 1, () -> {
			check(helper, vampire.isOnFire(), "put out, and not alight again with %s in it", Stakes.count(vampire));
			vampire.discard();
			Leftovers.clear(helper);
			helper.succeed();
		});
	}

	/** Heritage physiology impact ratings, card entries, diet checks and heritage-specific upbringings stay wired. */
	@GameTest(maxTicks = 40, environment = "jaymoskingdoms-test:castles")
	public void heritagePhysiologyAndStories(final GameTestHelper helper) {
		for (final Heritage.Kind kind : Heritage.Kind.playable()) {
			final HeritagePhysiology.Impact imp = HeritagePhysiology.impact(kind);
			check(helper, imp != null && imp.dots.length() == 3, "missing impact for %s", kind);
		}
		check(helper, HeritagePhysiology.impact(Heritage.Kind.HEARTLANDER) == HeritagePhysiology.Impact.NONE, "heartlander impact");
		check(helper, HeritagePhysiology.impact(Heritage.Kind.TIDEBORN) == HeritagePhysiology.Impact.HIGH, "tideborn impact");
		check(helper, !HeritagePhysiology.card(Heritage.Kind.SYLVAN, null).isEmpty(), "sylvan physiology card");
		check(helper, !HeritagePhysiology.card(Heritage.Kind.ELVEN, HeritageVariants.Variant.HIGHELF).isEmpty(), "elven physiology card");
		check(helper, !HeritagePhysiology.card(Heritage.Kind.BEASTFOLK, HeritageVariants.Variant.FELINE).isEmpty(), "feline physiology card");
		check(helper, !HeritagePhysiology.card(Heritage.Kind.BEASTFOLK, HeritageVariants.Variant.AVIAN).isEmpty(), "avian physiology card");
		check(helper, !HeritagePhysiology.card(Heritage.Kind.HOLLOW, HeritageVariants.Variant.ZOMBIE).isEmpty(), "hollow physiology card");
		check(helper, HeritagePhysiology.plantFood(new ItemStack(Items.APPLE)), "apple plantFood");
		check(helper, HeritagePhysiology.hotMeal(new ItemStack(Items.COOKED_BEEF)), "cooked beef hotMeal");
		check(helper, HeritagePhysiology.rawMeat(new ItemStack(Items.BEEF)), "raw beef rawMeat");

		final Map<String, Heritage.Kind> expected = Map.ofEntries(
			Map.entry("sentinels", Heritage.Kind.ELVEN),
			Map.entry("exiledhouse", Heritage.Kind.ELVEN),
			Map.entry("humanward", Heritage.Kind.ELVEN),
			Map.entry("twilightborn", Heritage.Kind.SYLVAN),
			Map.entry("wanderingfae", Heritage.Kind.SYLVAN),
			Map.entry("allaykin", Heritage.Kind.SYLVAN),
			Map.entry("remembered", Heritage.Kind.HOLLOW),
			Map.entry("gravewatch", Heritage.Kind.HOLLOW),
			Map.entry("delvers", Heritage.Kind.STONEBORN),
			Map.entry("runesmiths", Heritage.Kind.STONEBORN),
			Map.entry("reefdivers", Heritage.Kind.TIDEBORN),
			Map.entry("canopyroost", Heritage.Kind.BEASTFOLK),
			Map.entry("burrowkin", Heritage.Kind.BEASTFOLK)
		);
		for (final var entry : expected.entrySet()) {
			final LifeStory.Answer answer = LifeStory.Question.RAISED.answers().stream()
				.filter(a -> a.key().equals(entry.getKey())).findFirst().orElse(null);
			check(helper, answer != null, "missing raised answer %s", entry.getKey());
			check(helper, answer.fits(entry.getValue()), "%s should fit %s", entry.getKey(), entry.getValue());
			check(helper, !answer.fits(Heritage.Kind.HEARTLANDER), "%s should not fit heartlander", entry.getKey());
		}
		helper.succeed();
	}
}
