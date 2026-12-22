package com.jaymospowers.test;

import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.NaniteEating;
import com.jaymospowers.power.nanite.gadget.NaniteballRules;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mob.NaniteEggs;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.mob.Swarms;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.nest.Lurker;
import com.jaymospowers.power.nanite.nest.NaniteNest;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import com.jaymospowers.power.nanite.nest.NestHeartBlock;
import com.jaymospowers.power.nanite.nest.NestMobs;
import com.jaymospowers.power.nanite.nest.Sentry;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildRivals;
import com.jaymospowers.power.nanite.wild.WildStrain;
import com.jaymospowers.power.web.WebSymbioteBlob;
import com.jaymospowers.power.web.WebSymbioteStrains;
import com.jaymospowers.power.xenoform.FallenStarBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Game tests for nanite mobs (Nanotech Body's, Andy's nanite mob picks 2026-12-22): nanites jumping mob to mob when one
 * dies, which mobs can never take them, nanite spawn eggs, a nanite trader's wares and a Naniteball's coat; and wild
 * nanites (out of falling stars): their strains, taking a player, starving out, keeping their strain mob to mob, rivals;
 * the nest they raise where they fell, its creatures, and the cold that freezes them.
 */
public final class NaniteMobTests {
	@GameTest(maxTicks = 100)
	public void nanitesJumpToTheNearestMobWhenOneDies(final GameTestHelper helper) {
		floor(helper);
		final Mob dying = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		final Mob next = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 1, 3));
		NaniteMobs.set(dying, true);
		NaniteMobs.set(next, false);
		check(helper, NaniteMobs.is(dying) && !NaniteMobs.is(next), "one nanite zombie, one plain pig");
		final double usual = NaniteMobs.JUMP_CHANCE;
		NaniteMobs.JUMP_CHANCE = 1.0; // (always, for the test: the death is worked out right here)
		try {
			// (straight to its death: the pack's downing would otherwise keep a struck mob down, not dead)
			dying.setHealth(0.0F);
			dying.die(helper.getLevel().damageSources().generic());
		} finally {
			NaniteMobs.JUMP_CHANCE = usual;
		}
		check(helper, dying.isDeadOrDying(), "the nanite zombie died");
		helper.succeedWhen(() -> check(helper, NaniteMobs.is(next), "the pig took the zombie's nanites"));
	}

	@GameTest
	public void bossesTheWardenAndSwarmsNeverTakeNanites(final GameTestHelper helper) {
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.ENDER_DRAGON), "no nanite ender dragon");
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.WITHER), "no nanite wither");
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.WARDEN), "no nanite warden");
		check(helper, !NaniteEggs.canHatchNanite(Swarms.NANITE_SWARM), "a swarm is nanites already");
		check(helper, NaniteEggs.canHatchNanite(EntityTypes.ZOMBIE) && NaniteEggs.canHatchNanite(EntityTypes.VILLAGER), "zombies and villagers can");
		final Mob swarm = helper.spawnWithNoFreeWill(Swarms.NANITE_SWARM, new BlockPos(2, 2, 2));
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 2, 5));
		check(helper, !NaniteMobs.canBe(swarm) && !NaniteSwarm.hostFor(swarm), "a swarm never becomes a nanite mob");
		check(helper, NaniteMobs.canBe(pig) && NaniteSwarm.hostFor(pig), "a plain pig can");
		NaniteMobs.set(pig, true);
		check(helper, !NaniteSwarm.hostFor(pig), "a nanite pig isn't taken twice");
		helper.succeed();
	}

	@GameTest
	public void naniteSpawnEggsAreMarked(final GameTestHelper helper) {
		final ItemStack plain = new ItemStack(Items.PIG_SPAWN_EGG);
		final ItemStack nanite = NaniteEggs.of(plain);
		check(helper, !NaniteEggs.isNanite(plain), "the game's own egg stays plain");
		check(helper, NaniteEggs.isNanite(nanite) && nanite.is(Items.PIG_SPAWN_EGG), "its nanite copy is marked");
		check(helper, NaniteEggs.all().stream().noneMatch(egg -> egg.is(Swarms.NANITE_SWARM_SPAWN_EGG)), "the swarm's egg has no nanite copy");
		helper.succeed();
	}

	@GameTest
	public void aNaniteTraderSellsNaniteThings(final GameTestHelper helper) {
		floor(helper);
		final Set<Item> wares = Set.of(NanoItems.SEED_NANITES, Gadgets.NANITEBALL, Gadgets.NANITE_ARROW, Gadgets.TRACKER_DART, NanoItems.NANITES);
		final WanderingTrader plain = (WanderingTrader) helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, new BlockPos(2, 1, 2));
		final WanderingTrader nanite = (WanderingTrader) helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, new BlockPos(5, 1, 5));
		NaniteMobs.set(plain, false);
		NaniteMobs.set(nanite, true);
		final long plainNanite = plain.getOffers().stream().map(MerchantOffer::getResult).filter(stack -> wares.contains(stack.getItem())).count();
		final long naniteNanite = nanite.getOffers().stream().map(MerchantOffer::getResult).filter(stack -> wares.contains(stack.getItem())).count();
		check(helper, plainNanite == 0, "a plain trader sells no nanite things (%s)", plainNanite);
		check(helper, naniteNanite == 2, "a nanite trader sells two nanite things (%s)", naniteNanite);
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void aNaniteballsCoatBitesThenFallsAway(final GameTestHelper helper) {
		floor(helper);
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
		final float whole = pig.getHealth();
		NaniteEating.coatFrom(helper.getLevel(), pig, null, pig.position().add(0.0, 0.5, 0.0), false);
		check(helper, NaniteEating.coatAge(pig) >= 0, "the pig is coated");
		helper.succeedWhen(() -> {
			check(helper, NaniteEating.coatAge(pig) < 0, "the coat lasts %s ticks", NaniteballRules.COAT_TICKS);
			check(helper, pig.getHealth() < whole, "the coat took bites");
		});
	}

	// ---------------------------------------------------------------- wild nanites

	@GameTest
	public void wildStrainsFallSevenTwoOne(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(42L);
		final int[] counts = new int[WildStrain.values().length];
		for (int i = 0; i < 10000; i++) {
			counts[WildStrain.roll(random).ordinal()]++;
		}
		check(helper, Math.abs(counts[0] - 7000) < 300 && Math.abs(counts[1] - 2000) < 300 && Math.abs(counts[2] - 1000) < 300,
			"seven in ten amethyst, two crimson, one silver (%s, %s, %s)", counts[0], counts[1], counts[2]);
		helper.succeed();
	}

	@GameTest
	public void aWildSwarmTakesAPlayerAndCantBeShrugged(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 2.0, 3.5)), WildStrain.AMETHYST);
		check(helper, swarm != null && WildNanites.strain(swarm) == WildStrain.AMETHYST, "an amethyst swarm climbs out");
		player.setPos(swarm.position());
		check(helper, WildNanites.takeable(player), "a player without nanites can be taken");
		// (who it hunts is read from the level's players; the game's mock player isn't one of them, so that's left to play)
		WildNanites.take(helper.getLevel(), swarm, player);
		check(helper, NanoAttachments.get(player).absorbed() && WildNanites.strain(player) == WildStrain.AMETHYST, "the player has amethyst wild nanites in them");
		check(helper, swarm.isRemoved(), "the swarm went into them");
		check(helper, !WildNanites.takeable(player), "someone with nanites isn't taken again");
		check(helper, NanoAttachments.get(player).suited(), "their suit pours over the player at once");
		helper.succeed();
	}

	@GameTest
	public void starvedADayTheWildNanitesLeaveForGood(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true));
		WildNanites.setStrain(player, WildStrain.CRIMSON);
		NanoAttachments.setEnergy(player, 0);
		WildNanites.look(player);
		check(helper, player.getAttached(WildNanites.STARVED) != null && NanoAttachments.get(player).absorbed(), "empty energy starts the count; they stay for now");
		player.setAttached(WildNanites.STARVED, helper.getLevel().getGameTime() - WildNanites.STARVE_TICKS);
		WildNanites.look(player);
		check(helper, !NanoAttachments.get(player).absorbed() && !WildNanites.wild(player), "after a whole day starved they leave");
		check(helper, Boolean.TRUE.equals(player.getAttached(WildNanites.SPARED)) && !WildNanites.takeable(player), "and never take them again");
		final java.util.List<NaniteSwarm> left = helper.getLevel().getEntitiesOfClass(NaniteSwarm.class, new AABB(player.blockPosition()).inflate(4.0),
			s -> WildNanites.strain(s) == WildStrain.CRIMSON);
		check(helper, left.size() == 1, "they leave as a crimson swarm (%s)", left.size());
		left.forEach(Entity::discard);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void wildNanitesKeepTheirStrainMobToMob(final GameTestHelper helper) {
		floor(helper);
		final Mob dying = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		final Mob next = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(5, 1, 3));
		NaniteMobs.set(dying, true);
		WildNanites.setStrain(dying, WildStrain.SILVER);
		NaniteMobs.set(next, false);
		final double usual = NaniteMobs.JUMP_CHANCE;
		NaniteMobs.JUMP_CHANCE = 1.0;
		try {
			dying.setHealth(0.0F);
			dying.die(helper.getLevel().damageSources().generic());
		} finally {
			NaniteMobs.JUMP_CHANCE = usual;
		}
		helper.succeedWhen(() -> check(helper, NaniteMobs.is(next) && WildNanites.strain(next) == WildStrain.SILVER, "the cow took the silver nanites"));
	}

	@GameTest
	public void wildNanitesAndSymbiotesAreRivals(final GameTestHelper helper) {
		floor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)), WildStrain.AMETHYST);
		final WebSymbioteBlob blob = (WebSymbioteBlob) helper.spawnWithNoFreeWill(WebSymbioteBlob.TYPE, new BlockPos(5, 1, 5));
		final Mob plain = helper.spawnWithNoFreeWill(Swarms.NANITE_SWARM, new BlockPos(6, 2, 2));
		check(helper, WildRivals.rivals(swarm, blob) && WebSymbioteStrains.rivals(blob, swarm), "a wild swarm and a symbiote are rivals, both ways");
		check(helper, !WildRivals.rivals(plain, blob), "a plain swarm isn't");
		check(helper, WildRivals.rival(helper.getLevel(), swarm) == blob, "the wild swarm goes for the symbiote");
		WildNanites.setStrain(swarm, WildStrain.SILVER);
		check(helper, WildRivals.rival(helper.getLevel(), swarm) == null, "a silver one never goes first");
		helper.succeed();
	}

	@GameTest
	public void aSwarmSinkingIntoAMobPassesItsStrain(final GameTestHelper helper) {
		floor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)), WildStrain.CRIMSON);
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 1, 5));
		check(helper, WildNanites.prey(helper.getLevel(), swarm) == pig, "with no player about, a crimson swarm goes for anything living");
		swarm.sinkInto(helper.getLevel(), pig);
		check(helper, NaniteMobs.is(pig) && WildNanites.strain(pig) == WildStrain.CRIMSON, "the pig is a crimson nanite mob");
		helper.succeed();
	}

	@GameTest
	public void whereAWildSwarmWentInIsReadFromTheSideItCameFrom(final GameTestHelper helper) {
		final ServerPlayer player = survivor(helper);
		final Vec3 feet = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		player.setPos(feet);
		player.yBodyRot = 0.0F; // (facing south: the right hand is to the west)
		check(helper, WildNanites.partFacing(player, feet.add(0.0, 1.7, 0.0)) == WildNanites.HEAD, "from above, the head");
		check(helper, WildNanites.partFacing(player, feet.add(0.0, 1.0, 1.0)) == WildNanites.BODY, "from in front, the body");
		check(helper, WildNanites.partFacing(player, feet.add(-1.0, 1.0, 0.0)) == WildNanites.RIGHT_ARM, "from the west, the right arm");
		check(helper, WildNanites.partFacing(player, feet.add(1.0, 1.0, 0.0)) == WildNanites.LEFT_ARM, "from the east, the left arm");
		check(helper, WildNanites.partFacing(player, feet.add(-0.5, 0.2, 0.0)) == WildNanites.RIGHT_LEG, "low from the west, the right leg");
		player.yBodyRot = 90.0F; // (facing west: the right hand is to the north)
		check(helper, WildNanites.partFacing(player, feet.add(0.0, 1.0, -1.0)) == WildNanites.RIGHT_ARM, "turned west, the north side is the right arm");
		helper.succeed();
	}

	@GameTest
	public void theMadTinkererSettlesWildNanites(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		final BlockPos chamber = helper.absolutePos(new BlockPos(5, 1, 3));
		check(helper, !WildNanites.settle(player, chamber), "nothing wild in them: nothing to settle");
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true));
		WildNanites.setStrain(player, WildStrain.CRIMSON);
		check(helper, com.jaymospowers.power.nanite.NaniteBody.wild(player), "wild nanites open the Swarm way");
		check(helper, !WildNanites.tinkererTrusts(player, null), "a stranger isn't trusted");
		com.jaymospowers.power.nanite.TockGift.decline(player);
		check(helper, WildNanites.tinkererTrusts(player, null), "someone who turned his Tock down is");
		player.removeAttached(com.jaymospowers.power.nanite.TockGift.DECLINED);
		check(helper, WildNanites.tinkererTrusts(player, null), "and still is once the gift has come back");
		final long opened = com.jaymospowers.power.nanite.form.NanoOpening.opened(player);
		check(helper, WildNanites.settle(player, chamber), "they settle");
		check(helper, !WildNanites.wild(player) && NanoAttachments.get(player).absorbed(), "tame now, and still in the player");
		check(helper, com.jaymospowers.power.nanite.form.NanoOpening.opened(player) == opened, "every power they'd opened stays");
		check(helper, com.jaymospowers.power.nanite.NaniteBody.wild(player), "and so does the Swarm way");
		WildNanites.look(player);
		check(helper, com.jaymospowers.power.nanite.NaniteBody.wild(player), "it lasts");
		NanoAttachments.set(player, NanoAttachments.get(player).withAbsorbed(false));
		WildNanites.look(player);
		check(helper, !WildNanites.cameWild(player), "let out, they're plain nanites from then on");
		helper.succeed();
	}

	@GameTest
	public void suitFootstepsTravelWithTheColours(final GameTestHelper helper) {
		final int packed = SuitColors.pack(3, 5, SuitColors.STEPS_RIPPLES);
		check(helper, SuitColors.plates(packed) == 3 && SuitColors.lights(packed) == 5, "the colours come back");
		check(helper, SuitColors.steps(SuitColors.clean(packed)) == SuitColors.STEPS_RIPPLES, "and so do the footsteps");
		check(helper, SuitColors.steps(SuitColors.pack(3, 5)) == SuitColors.STEPS_NONE, "none unless picked");
		check(helper, SuitColors.steps(SuitColors.clean(9 << 16)) == SuitColors.STEPS_NONE, "a number that names none is none");
		helper.succeed();
	}

	@GameTest(maxTicks = 100, skyAccess = true) // (the moss reads the ground from the sky down, and the spire stands out of the top)
	public void aNestGrowsFreezesAndGivesTheGroundBack(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 2; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
			}
		}
		final BlockPos star = helper.absolutePos(new BlockPos(4, 1, 4)), heart = star.above();
		level.setBlock(star, FallenStarBlock.FALLEN_STAR.defaultBlockState(), Block.UPDATE_ALL);
		check(helper, NaniteNest.seed(level, star), "a nest takes root on the star");
		check(helper, level.getBlockState(heart).is(NestBlocks.HEART), "its heart on the star");
		NaniteNest.Nest nest = NaniteNest.at(level, heart);
		final int mass = nest.mass();
		check(helper, mass > 0 && moss(level, heart) == mass, "the crater floor its own, and counted");
		for (int i = 0; i < 60; i++) {
			nest = NaniteNest.grow(level, nest);
		}
		check(helper, nest.height() == nest.tall() && level.getBlockState(heart.above(nest.tall())).is(NestBlocks.LATTICE), "the spire up, Lattice at its tip");
		check(helper, nest.mass() > mass, "the moss spread");
		check(helper, moss(level, heart) == nest.mass(), "and was counted");

		// one bucket of powder snow isn't enough, and it thaws once it's taken away
		level.setBlock(heart.north(), Blocks.POWDER_SNOW.defaultBlockState(), Block.UPDATE_ALL);
		check(helper, NaniteNest.feel(level, nest).frost() == 0, "one side of powder snow isn't cold enough");
		level.setBlock(heart.south(), Blocks.POWDER_SNOW.defaultBlockState(), Block.UPDATE_ALL);
		nest = NaniteNest.feel(level, nest);
		check(helper, nest.frost() == 1 && level.getBlockState(heart).getValue(NestHeartBlock.FROST) == 1, "two sides freeze it, and it shows");
		level.removeBlock(heart.north(), false);
		nest = NaniteNest.feel(level, nest);
		check(helper, nest.frost() == 0 && level.getBlockState(heart).getValue(NestHeartBlock.FROST) == 0, "it thaws");

		// ice on every side, kept there
		for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			level.setBlock(heart.relative(side), Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_ALL);
		}
		for (int i = 0; i < 20 && nest.dying() < 0; i++) {
			nest = NaniteNest.feel(level, nest);
		}
		check(helper, nest.dying() == 0 && level.getBlockState(heart).isAir(), "frozen through, the heart breaks");
		check(helper, level.getBlockState(star).is(FallenStarBlock.FALLEN_STAR), "the star's still there");
		check(helper, !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(heart).inflate(3.0),
			item -> item.getItem().is(NanoItems.SEED_NANITES)).isEmpty(), "it leaves Seed Nanites");
		check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(heart).inflate(3.0),
			item -> item.getItem().is(NanoItems.SWARM_HEART)).size() == 1, "and one Swarm Heart");
		for (int i = 0; i < 200 && (nest = NaniteNest.at(level, heart)) != null; i++) {
			NaniteNest.die(level, nest);
		}
		check(helper, NaniteNest.at(level, heart) == null, "the nest's gone");
		check(helper, moss(level, heart) == 0, "no moss left");
		for (BlockPos p : BlockPos.betweenClosed(heart.offset(-1, 0, -1), heart.offset(1, 16, 1))) {
			check(helper, !level.getBlockState(p).is(NestBlocks.LATTICE) && !level.getBlockState(p).is(Blocks.DEEPSLATE_TILES), "nor any of the spire");
		}
		helper.assertBlockPresent(Blocks.STONE, new BlockPos(4, 1, 6));
		helper.succeed();
	}

	/** Bloom Moss in a wide box round {@code heart}. */
	private static int moss(final ServerLevel level, final BlockPos heart) {
		int count = 0;
		for (BlockPos p : BlockPos.betweenClosed(heart.offset(-10, -4, -10), heart.offset(10, 4, 10))) {
			if (level.getBlockState(p).is(NestBlocks.BLOOM_MOSS)) {
				count++;
			}
		}
		return count;
	}

	@GameTest(maxTicks = 140)
	public void coldStunsNanitesForAMomentAndLessEachTime(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		final Mob plain = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(6, 1, 6));
		NaniteMobs.set(zombie, true);
		NaniteMobs.set(plain, false);
		check(helper, !NaniteCold.chill(level, plain), "a plain pig doesn't mind");
		check(helper, NaniteCold.chill(level, zombie) && NaniteCold.frozen(zombie), "a nanite zombie freezes");
		final int first = zombie.getTicksFrozen();
		zombie.setTicksFrozen(0);
		NaniteCold.chill(level, zombie);
		check(helper, NaniteCold.frozen(zombie) && zombie.getTicksFrozen() < first, "the next, right after, is shorter");
		final ServerPlayer player = survivor(helper);
		check(helper, !NaniteCold.nanites(player), "a player's own nanites are left alone");
		helper.runAfterDelay(110, () -> {
			check(helper, !NaniteCold.frozen(zombie), "it wears off");
			helper.succeed();
		});
	}

	@GameTest
	public void aSentryCallsShardlingsAndALurkerWakes(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob sentry = helper.spawn(NestMobs.SENTRY, new BlockPos(2, 2, 2));
		final Mob shardling = helper.spawn(NestMobs.SHARDLING, new BlockPos(5, 2, 5));
		final Mob thief = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(2, 1, 6));
		shardling.setTarget(null);
		check(helper, sentry.hurtServer(level, level.damageSources().mobAttack(thief), 1.0F), "the Sentry's struck");
		check(helper, ((Sentry) sentry).alarmed() > 0, "it raises the alarm");
		check(helper, shardling.getTarget() == thief, "the Shardling comes for whoever struck it");
		final Lurker lurker = (Lurker) helper.spawn(NestMobs.LURKER, new BlockPos(6, 1, 2));
		lurker.setHidden(true);
		check(helper, Lurker.disguised(lurker), "shut, a Lurker's a block of moss");
		lurker.hurtServer(level, level.damageSources().mobAttack(thief), 1.0F);
		check(helper, !Lurker.disguised(lurker) && lurker.getTarget() == thief, "struck, it wakes and goes for them");
		helper.succeed();
	}

	@GameTest
	public void nestCreaturesNeverSpawnOnTheirOwn(final GameTestHelper helper) {
		helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).listElements().forEach(biome -> {
			final var spawns = biome.value().getAttributes().applyModifier(net.minecraft.world.attribute.EnvironmentAttributes.NATURAL_MOB_SPAWNS,
				net.minecraft.world.level.biome.MobSpawnSettings.EMPTY);
			for (net.minecraft.world.entity.MobCategory category : spawns.definedCategories()) {
				spawns.getMobsInCategory(category).unwrap().forEach(spawner -> check(helper,
					spawner.value().type() != NestMobs.SHARDLING && spawner.value().type() != NestMobs.SENTRY && spawner.value().type() != NestMobs.LURKER,
					"no nest creature in " + biome.key().identifier()));
			}
		});
		helper.succeed();
	}

	private static ServerPlayer survivor(final GameTestHelper helper) {
		return (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
	}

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
}
