package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/** The Wroth: what burning does to things, and who goes for whom. (Its dimension isn't on this server.) */
public final class WrothTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theWoodsBurnAndStoneStands(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(4L);
		check(helper, WrothLand.burnt(Blocks.OAK_LEAVES.defaultBlockState(), random, true).isAir(), "no leaf should be left");
		check(helper, WrothLand.burnt(Blocks.OAK_LOG.defaultBlockState(), random, true).is(Blocks.BASALT), "a trunk should be charred");
		check(helper, WrothLand.burnt(Blocks.STONE_BRICKS.defaultBlockState(), random, true).is(Blocks.STONE_BRICKS), "stone walls should stand");
		check(helper, WrothLand.burnt(Blocks.STONE_BRICKS.defaultBlockState(), random, false).isAir(), "far out nothing should stand");
		int gone = 0;
		for (int i = 0; i < 400; i++) {
			gone += WrothLand.burnt(Blocks.OAK_PLANKS.defaultBlockState(), random, true).isAir() ? 1 : 0;
		}
		check(helper, gone > 40 && gone < 160, "about a fifth of a wooden house should be gone, not %s of 400", gone);
		helper.succeed();
	}

	@GameTest
	public void itsGrassBurnsToo(final GameTestHelper helper) {
		check(helper, WrothLand.soil(Blocks.GRASS_BLOCK.defaultBlockState()) && WrothLand.earth(Blocks.GRASS_BLOCK.defaultBlockState()), "grass should burn to ash");
		check(helper, WrothLand.soil(Blocks.DIRT.defaultBlockState()) && WrothLand.soil(Blocks.PODZOL.defaultBlockState()) && !WrothLand.soil(Blocks.STONE.defaultBlockState()), "so should other soil, but not stone");
		check(helper, WrothLand.burnt(Blocks.SHORT_GRASS.defaultBlockState(), RandomSource.create(2L), true).isAir(), "nothing should be left growing");
		helper.succeed();
	}

	@GameTest
	public void itsBeastsAreLeftBe(final GameTestHelper helper) {
		final Cow cow = helper.spawn(EntityTypes.COW, 1, 2, 1);
		final Pig pig = helper.spawn(EntityTypes.PIG, 1, 2, 2);
		final Mob husk = helper.spawn(EntityTypes.HUSK, 2, 2, 1), skeleton = helper.spawn(EntityTypes.SKELETON, 2, 2, 2);
		final Mob villager = helper.spawn(EntityTypes.VILLAGER, 1, 2, 3);
		check(helper, Wroth.beast(cow) && Wroth.beast(pig) && !Wroth.monster(cow), "a cow and a pig there should be beasts");
		check(helper, Wroth.monster(husk) && Wroth.monster(skeleton) && !Wroth.beast(husk), "a husk and a skeleton should be monsters");
		check(helper, !Wroth.goesFor(husk, cow) && !Wroth.goesFor(husk, skeleton), "a husk should leave a cow and a skeleton be");
		check(helper, !Wroth.beast(villager) && Wroth.goesFor(husk, villager), "a husk should go for one of its people");
		helper.succeed();
	}

	@GameTest
	public void nothingThereHoldsWater(final GameTestHelper helper) {
		check(helper, WrothLand.dry(Blocks.WATER.defaultBlockState()).isAir() && WrothLand.dry(Blocks.KELP.defaultBlockState()).isAir(), "water and what grows in it should be gone");
		final var wet = Blocks.OAK_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
		check(helper, WrothLand.dry(wet).is(Blocks.OAK_FENCE) && WrothLand.dry(wet).getFluidState().isEmpty(), "a sunken fence should only be dry");
		helper.succeed();
	}

	@GameTest
	public void aHoldGrowsAsFarAsItCanFeed(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(11L);
		int grew = 0, most = 0, dead = 0;
		for (int i = 0; i < 60; i++) {
			final boolean camp = i % 2 == 0;
			WrothHolds.Life life = WrothHolds.Life.of(WrothSides.Side.HUMAN, camp, 30, random, 0L);
			check(helper, !life.ways().isEmpty(), "every hold should have some way to live");
			final int first = camp ? WrothHolds.BAND : WrothHolds.FULL, step = life.step();
			int people = first;
			for (int day = 0; day < 100 && people > 0; day++) {
				final WrothLife.Day after = WrothLife.day(life, people, random);
				life = after.life();
				people = after.people();
				check(helper, life.drink() >= 0.0F && life.food() >= 0.0F && people <= WrothLife.room(life), "it shouldn't have less than nothing, or more people than room: %s", people);
			}
			grew += life.step() > step ? 1 : 0;
			dead += people == 0 ? 1 : 0;
			most = Math.max(most, people);
		}
		com.jaymospowers.JaymosPowers.LOGGER.info("[wroth-life] of 60 holds in 100 days {} grew, {} stand empty, and the biggest has {}", grew, dead, most);
		check(helper, grew > 15 && dead < 20 && most > 15 && most < 250, "most should last and many should grow: %s grew, %s empty, the most %s", grew, dead, most);
		// and one with nothing coming in dies out
		WrothHolds.Life dry = WrothHolds.Life.NONE;
		int people = 8;
		for (int day = 0; day < 80; day++) {
			final WrothLife.Day after = WrothLife.day(dry, people, random);
			dry = after.life();
			people = after.people();
		}
		check(helper, people < 5, "with no way to live it should shrink away, not be %s", people);
		helper.succeed();
	}

	/** (The wreaths' own tests: {@code wreaths.VillainWreathsTests}.) */
	@GameTest
	public void theStrongestLordHasTheWreath(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(3L);
		final java.util.List<WrothHolds.Hold> holds = new java.util.ArrayList<>();
		check(helper, WrothLord.strongest(holds) == null, "with no holds there's no lord");
		for (int i = 0; i < 3; i++) {
			holds.add(WrothHolds.Hold.founded(new BlockPos(i * 200, 64, 0), random, 0L, WrothSides.Side.HUMAN, false, 40));
		}
		final WrothHolds.Hold middle = holds.get(1);
		final WrothHolds.Life life = middle.life();
		holds.set(1, middle.living(life.day(life.step() + 2, life.drink(), life.food(), life.herd())));
		check(helper, middle.ruler().id().equals(WrothLord.strongest(holds)), "the hold that's grown the furthest has the strongest lord");
		holds.set(1, holds.get(1).with(java.util.List.of(new WrothHolds.Member(UUID.randomUUID().toString(), "somebody", false, new net.minecraft.nbt.CompoundTag(), true, ""))));
		holds.set(2, holds.get(2).living(holds.get(2).life().more(5)));
		check(helper, holds.get(2).ruler().id().equals(WrothLord.strongest(holds)), "a player's hold is never it, and then it's the one with the most in it");
		helper.succeed();
	}

	@GameTest
	public void everythingTheyPutUpIsThere(final GameTestHelper helper) {
		for (final boolean human : new boolean[] {true, false}) {
			for (final String what : new String[] {"fire", "tent", "hut", "tower", "cistern", "basin", "pen", "well", "racks", "nets", "icehouse", "cellar"}) {
				final WrothPlan plan = WrothBuilds.plan(what, human);
				final int[] size = WrothBuilds.size(what);
				check(helper, plan.blocks.size() > 5, "%s should have blocks in it", what);
				check(helper, plan.blocks.keySet().stream().allMatch(b -> Math.abs(b.getX()) <= size[0] && Math.abs(b.getZ()) <= size[1]), "%s should keep inside its bounds", what);
			}
		}
		check(helper, WrothPlan.state("spruce_stairs[facing=east,half=top]").getValue(net.minecraft.world.level.block.StairBlock.FACING) == net.minecraft.core.Direction.EAST, "a state should be read as it's written");
		final RandomSource random = RandomSource.create(8L);
		for (int i = 0; i < 60; i++) {
			check(helper, WrothBuilds.bare(WrothLand.ash(random, true)), "they should be able to build on every kind of ash");
		}
		check(helper, WrothBuilds.wanted(WrothHolds.Life.NONE).size() > 16, "a village's hold should want a palisade");
		helper.succeed();
	}

	@GameTest
	public void theCisternHoldsTheirBlood(final GameTestHelper helper) {
		final WrothPlan plan = WrothBuilds.plan("cistern", true);
		check(helper, plan.blocks.values().stream().filter(s -> s.is(com.jaymoskitchen.butchery.Butchery.BLOOD_GRATE)).count() == 9, "a cistern should have nine grates");
		check(helper, plan.blocks.entrySet().stream().filter(e -> com.jaymoskitchen.butchery.Butchery.isHook(e.getValue()))
			.allMatch(e -> plan.blocks.containsKey(e.getKey().above()) && !plan.blocks.get(e.getKey().above()).isAir()), "its hooks should hang from something");
		for (final String what : new String[] {"cistern", "basin"}) {
			for (final net.minecraft.core.BlockPos post : WrothBlood.posts(new WrothBuilds.Built(what, net.minecraft.core.BlockPos.ZERO, 0))) {
				check(helper, !WrothBuilds.plan(what, false).blocks.containsKey(post), "a captive should have room to stand by a %s", what);
			}
		}
		final net.minecraft.server.level.ServerPlayer visitor = helper.makeMockServerPlayerInLevel();
		visitor.setAttached(Wroth.OF_IT, true);
		visitor.setAttached(com.jaymoskitchen.climate.Thirst.WATER, 5);
		check(helper, WrothBlood.drinks(visitor, 5) && com.jaymoskitchen.climate.Thirst.water(visitor) == 10 && !visitor.hasEffect(net.minecraft.world.effect.MobEffects.NAUSEA),
			"one born there should drink it like water, not %s", com.jaymoskitchen.climate.Thirst.water(visitor));
		visitor.removeAttached(Wroth.OF_IT);
		check(helper, !WrothBlood.drinks(visitor, 5), "at home a stranger to it should still retch");
		visitor.setAttached(WrothBlood.DRUNK, WrothBlood.USED_TO_IT);
		check(helper, WrothBlood.drinks(visitor, 5) && !visitor.hasEffect(net.minecraft.world.effect.MobEffects.NAUSEA), "one used to it should keep it down");
		visitor.discard();
		helper.succeed();
	}

	@GameTest
	public void eachHoldLivesItsOwnWay(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(5L);
		final java.util.Map<String, Integer> seen = new java.util.TreeMap<>();
		int wells = 0;
		for (int i = 0; i < 200; i++) {
			final java.util.List<String> village = WrothLife.ways(false, random), camp = WrothLife.ways(true, random);
			check(helper, village.size() >= 2 && village.size() <= 4 && camp.size() >= 2 && camp.size() <= 3, "a hold should have two to four ways, not %s or %s", village, camp);
			check(helper, camp.contains("nets") && !camp.contains("well"), "a camp should live on its nets");
			village.forEach(w -> seen.merge(w, 1, Integer::sum));
			wells += village.contains("well") ? 1 : 0;
		}
		check(helper, seen.size() == WrothLife.Way.values().length && seen.values().stream().allMatch(n -> n < 160), "no way should be everybody's: %s", seen);
		check(helper, wells > 20 && wells < 60, "one village in five should have a well, not %s in 200", wells);
		for (final String what : new String[] {"well", "nets", "racks", "icehouse", "cellar"}) {
			final WrothPlan plan = WrothBuilds.plan(what, true);
			WrothWays.shelves(what).forEach((at, kind) -> check(helper, plan.blocks.containsKey(at) && !plan.blocks.get(at).isAir() || kind.startsWith("jaymoskingdoms:"),
				"%s should have its %s at %s", what, kind, at));
		}
		helper.succeed();
	}

	@GameTest
	public void aBandWinsSomeAndLosesSome(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(6L);
		int won = 0, small = 0;
		for (int i = 0; i < 400; i++) {
			final WrothRaids.Outcome out = WrothRaids.settle(6, 14, random);
			check(helper, out.lost() >= 0 && out.lost() <= 6 && out.killed() >= 0 && out.killed() <= 14, "nobody can lose more than they have");
			won += out.won() ? 1 : 0;
			small += WrothRaids.settle(4, 40, random).won() ? 1 : 0;
		}
		check(helper, won > 120 && won < 360 && small < won, "a band of six should win about half the time and a small one seldom against many: %s, %s of 400", won, small);
		helper.succeed();
	}

	@GameTest
	public void threeSidesAndNoMore(final GameTestHelper helper) {
		final Mob husk = helper.spawn(EntityTypes.HUSK, 2, 2, 1), pillager = helper.spawn(EntityTypes.PILLAGER, 2, 2, 2);
		final Mob man = helper.spawn(EntityTypes.VILLAGER, 1, 2, 1), orc = helper.spawn(EntityTypes.VILLAGER, 1, 2, 2), stranger = helper.spawn(EntityTypes.VILLAGER, 1, 2, 3);
		final Cow cow = helper.spawn(EntityTypes.COW, 3, 2, 1);
		man.addTag(WrothSides.Side.HUMAN.tag());
		orc.addTag(WrothSides.Side.OTHER.tag());
		check(helper, WrothSides.of(husk) == WrothSides.Side.MONSTER && WrothSides.of(pillager) == WrothSides.Side.OTHER && WrothSides.of(cow) == null, "a husk, a pillager and a cow should be told apart");
		check(helper, Wroth.goesFor(pillager, man) && Wroth.goesFor(pillager, husk) && !Wroth.goesFor(pillager, orc) && !Wroth.goesFor(pillager, cow), "a pillager should go for a man and a husk, and not for an orc or a cow");
		check(helper, WrothSides.foes(WrothSides.Side.HUMAN, orc) && WrothSides.foes(WrothSides.Side.HUMAN, husk) && !WrothSides.foes(WrothSides.Side.HUMAN, man), "a human hold should go for the other two and not its own");
		check(helper, WrothSides.foes(WrothSides.Side.HUMAN, stranger) && WrothSides.foes(WrothSides.Side.OTHER, stranger) && Wroth.goesFor(husk, stranger), "a stranger should be everybody's foe");
		final RandomSource random = RandomSource.create(5L);
		final WrothHolds.Hold hold = WrothHolds.Hold.founded(net.minecraft.core.BlockPos.ZERO, random, 0L, WrothSides.Side.OTHER, false, 40);
		check(helper, hold.life().side() == WrothSides.Side.OTHER && hold.crew().stream().noneMatch(m -> m.blood().isEmpty() || m.blood().equals("heartlander")), "everyone of such a hold should be of another blood");
		final var ops = net.minecraft.nbt.NbtOps.INSTANCE;
		check(helper, WrothHolds.Hold.CODEC.parse(ops, WrothHolds.Hold.CODEC.encodeStart(ops, hold).getOrThrow()).getOrThrow().equals(hold), "a hold should read back as it was saved");
		helper.succeed();
	}

	@GameTest
	public void itIsAKindOfFallingWorld(final GameTestHelper helper) {
		final Incursion.State state = new Incursion.State(0, Incursion.Kind.WROTH.ordinal(), 100.0, 0.0, 0.0F, 0.0F);
		check(helper, state.what() == Incursion.Kind.WROTH, "a falling Wroth should read back as one, not %s", state.what());
		helper.succeed();
	}

	private static WrothHolds.Member member(final String id, final boolean player) {
		return new WrothHolds.Member(id, id, false, new net.minecraft.nbt.CompoundTag(), player, "");
	}

	private static String ladder(final WrothHolds.Hold hold) {
		return String.join(" ", hold.crew().stream().map(WrothHolds.Member::id).toList());
	}

	@GameTest
	public void theLadderIsClimbedOneAtATime(final GameTestHelper helper) {
		final WrothHolds.Member you = member("you", true);
		final WrothHolds.Hold hold = new WrothHolds.Hold(net.minecraft.core.BlockPos.ZERO, java.util.List.of(member("a", false), member("b", false), you), 0L, 0L, 0L, 0L, WrothHolds.Life.NONE);
		final WrothHolds.Hold up = hold.beaten("b", you);
		check(helper, ladder(up).equals("a you"), "you should have b's place, not %s", ladder(up));
		final WrothHolds.Hold ruler = up.beaten("a", you);
		check(helper, ladder(ruler).equals("you") && ruler.ruler().player(), "you should rule it, not %s", ladder(ruler));
		// and somebody who takes it off a player sends them to the bottom
		final WrothHolds.Hold lost = ruler.with(java.util.List.of(you, member("c", false), member("d", false))).beaten("you", member("c", false));
		check(helper, ladder(lost).equals("c d you"), "c should rule and you should be at the bottom, not %s", ladder(lost));
		// a stranger takes a ruler's place from outside
		check(helper, ladder(hold.beaten("a", member("x", true))).equals("x b you"), "a stranger should have the ruler's place");
		check(helper, WrothHolds.up(0, 8) == 1.0F && WrothHolds.up(7, 8) == 0.0F, "the ruler should be at the top");
		helper.succeed();
	}

	@GameTest
	public void theUrgeGrows(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(9L);
		int worst = 0;
		for (int i = 0; i < 200; i++) {
			check(helper, WrothUrge.next(0, random) == WrothUrge.Want.BLOOD, "at first it should only want blood");
			worst += WrothUrge.next(5, random) == WrothUrge.Want.TRUSTS ? 1 : 0;
		}
		check(helper, worst > 100 && worst < 200, "later it should mostly want somebody who trusts you: %s of 200", worst);
		final WrothUrge.Urge fed = new WrothUrge.Urge(-1, 0L, 100L, 0L, 0).wanting(WrothUrge.Want.FIRE, 100L).fed(200L, 90000L);
		check(helper, fed.wants() == null && fed.had() == 1 && fed.strong() > 200L, "done as it asks, you should be stronger");
		final WrothUrge.Urge took = new WrothUrge.Urge(-1, 0L, 100L, 0L, 0).wanting(WrothUrge.Want.FIRE, 100L).took(30000L, 90000L);
		check(helper, took.wants() == null && took.had() == 0 && took.strong() == 0L, "refused, it should give you nothing");
		helper.succeed();
	}

	@GameTest
	public void everyWorldPays(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(3L);
		for (final int world : WrothWorlds.WORLDS) {
			check(helper, WrothWorlds.byKey(WrothWorlds.key(world)) == world, "%s should be found by its own name", WrothWorlds.key(world));
			check(helper, WrothWorlds.tribute(world, random).stream().noneMatch(net.minecraft.world.item.ItemStack::isEmpty), "%s should owe something", WrothWorlds.key(world));
		}
		final WrothWorlds.Kept kept = new WrothWorlds.Kept(1, "me", "Ada", true, new net.minecraft.nbt.CompoundTag(), "cryo", 5L).paid(9L).bereft();
		check(helper, kept.paid() == 9L && kept.champion().isEmpty() && kept.world() == 1, "with its champion dead a world should still be kept");
		helper.succeed();
	}

	@GameTest
	public void yourNameGrows(final GameTestHelper helper) {
		check(helper, WrothHunted.known(0.0F, 0) == WrothHunted.Known.NOBODY, "nobody should know you at first");
		check(helper, WrothHunted.known(WrothHunted.PRICE, 0) == WrothHunted.Known.REALMS, "then the realms should");
		check(helper, WrothHunted.known(WrothHunted.HEROES, 0) == WrothHunted.Known.HEROES, "then the heroes and the Patrol");
		check(helper, WrothHunted.known(0.0F, 1) == WrothHunted.Known.FARWATCH, "a world destroyed should bring the Farwatch, whatever else you've done");
		helper.succeed();
	}

	private static ServerPlayer visitor(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		return FakePlayer.get(helper.getLevel(), new GameProfile(id, "visit" + id.toString().substring(0, 8)));
	}

	private static void sleepsInTheWroth(final ServerPlayer player) {
		player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(Wroth.LEVEL, new BlockPos(0, 64, 0), 0.0F, 0.0F), true), false);
	}

	@GameTest
	public void aVisitorKeepsTheirWayHome(final GameTestHelper helper) {
		check(helper, Wroth.WORMHOLE_HOME.copyOnDeath(), "the way home should last through a death");
		final ServerPlayer player = visitor(helper);
		check(helper, !Wroth.stays(player) || player.isCreative(), "nobody stays without a reason to");
		player.setAttached(Wroth.WORMHOLE_HOME, Vec3.ZERO);
		check(helper, Wroth.stays(player), "a visitor with a way home should stay");
		sleepsInTheWroth(player);
		Wroth.visited(player);
		check(helper, !player.hasAttached(Wroth.WORMHOLE_HOME) && player.getRespawnConfig() == null, "home again, neither the way back nor a bed there should be left");
		// whoever is from there keeps their bed
		player.setAttached(Wroth.OF_IT, true);
		player.setAttached(Wroth.WORMHOLE_HOME, Vec3.ZERO);
		sleepsInTheWroth(player);
		Wroth.visited(player);
		check(helper, !player.hasAttached(Wroth.WORMHOLE_HOME) && player.getRespawnConfig() != null, "one of its own should still wake there");
		helper.succeed();
	}

	@GameTest
	public void theWayHomeIsDry(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos lake = new BlockPos(5000, 100, 5000);
		level.getChunk(lake);
		// a lone lava lake in the air, too wide to step off
		for (final BlockPos at : BlockPos.betweenClosed(lake.offset(-5, 0, -5), lake.offset(5, 0, 5))) {
			level.setBlock(at, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		final Vec3 far = Wroth.homeGround(level, Vec3.atBottomCenterOf(lake.above()));
		level.setBlock(lake.offset(3, 0, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		final Vec3 near = Wroth.homeGround(level, Vec3.atBottomCenterOf(lake.above()));
		for (final BlockPos at : BlockPos.betweenClosed(lake.offset(-5, 0, -5), lake.offset(5, 0, 5))) {
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		check(helper, far.distanceTo(Vec3.atBottomCenterOf(lake)) > 100.0, "with only lava there it should be where the world begins, not %s", far);
		check(helper, near.equals(Vec3.atBottomCenterOf(lake.offset(3, 1, 0))), "the stone in the lake should be the place, not %s", near);
		helper.succeed();
	}
}
