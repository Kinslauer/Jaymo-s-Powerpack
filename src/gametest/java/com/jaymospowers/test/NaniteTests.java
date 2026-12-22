package com.jaymospowers.test;

import com.jaymospowers.core.LedgePull;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.HeldRules;
import com.jaymospowers.power.nanite.form.Minerals;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.PunchRules;
import com.jaymospowers.power.nanite.form.RubberRules;
import com.jaymospowers.power.nanite.form.SlipRules;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.GlowNanitesBlock;
import com.jaymospowers.power.nanite.gadget.Trackers;
import com.jaymospowers.power.nanite.server.BackLegsServer;
import com.jaymospowers.power.nanite.server.NanoNpcs;
import com.jaymospowers.power.nanite.server.NanoPunch;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.SuitSeal;
import com.jaymospowers.power.nanite.server.SuitSkin;
import com.jaymospowers.power.nanite.form.SuitRules;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Game tests for the nanite body and what grew out of it (Andy's pick Z4 from Nanotech Body). They run on a bare server
 * with Powers and only the mods it needs ({@code gradlew runGametest}), so Kingdoms' side (heritages, jails, locks) is
 * tested only as it is without Kingdoms. Each checks a rule the powers stand on, so a later change that breaks one fails
 * the build.
 */
public final class NaniteTests {
	@GameTest
	public void skinRepairsTheStruckPiece(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(true));
		NanoAttachments.setEnergy(player, 10);
		double intact = SuitRules.armor(player, true);
		check(helper, SuitSkin.hit(player, player.damageSources().generic(), 8) == 8, "armor-bypassing hits leave plates alone");
		float taken = SuitSkin.hit(player, player.damageSources().cactus(), 8);
		check(helper, taken == 6 && NanoAttachments.energy(player) == 9, "skin stiffens for one quarter of the hit");
		check(helper, SuitRules.armor(player, true) == intact - 2, "the struck plate dents");
		for (int i = 0; i < 59; i++) SuitSkin.tick(player);
		check(helper, SuitRules.armor(player, true) < intact, "the dent lasts three seconds");
		NanoAttachments.setEnergy(player, 0);
		SuitSkin.tick(player);
		check(helper, SuitRules.armor(player, true) < intact, "no repair on an empty pool");
		NanoAttachments.setEnergy(player, 2);
		SuitSkin.tick(player);
		check(helper, SuitRules.armor(player, true) == intact && NanoAttachments.energy(player) == 0, "refilling pays for the repair");
		helper.succeed();
	}

	@GameTest
	public void tornSkinReturnsAndAnEmptySuitBorrowsTheHelmet(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(true));
		NanoAttachments.setEnergy(player, 0);
		SuitSkin.grab(player);
		check(helper, SuitRules.built(player) == 14, "remaining plates spread out and give up the helmet");
		check(helper, player.getAttached(NanoAttachments.LOOSE) != null, "everyone is told where the torn plate's cubes tumble back from");
		for (int tick = 0; tick < 200; tick++) SuitSkin.tick(player);
		check(helper, SuitRules.built(player) == 15, "loose swarm rejoins within ten seconds");
		check(helper, player.getAttached(NanoAttachments.LOOSE) == null, "and they're back");
		NanoAttachments.setEnergy(player, 10);
		SuitSkin.grab(player);
		check(helper, SuitRules.built(player) == 13, "the grip takes one torso plate");
		helper.succeed();
	}

	@GameTest
	public void wristDartChecksHandsAndEnergyOnTheServer(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(true));
		NanoAttachments.setEnergy(player, 10);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK));
		NanoServer.act(player, com.jaymospowers.power.nanite.net.NanoPayloads.Action.DART);
		check(helper, NanoAttachments.energy(player) == 10 && !SuitSkin.canGuard(player), "a held item leaves the wrist idle");
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
		NanoServer.act(player, com.jaymospowers.power.nanite.net.NanoPayloads.Action.DART);
		check(helper, NanoAttachments.energy(player) == 5, "one shot costs five energy");
		NanoServer.act(player, com.jaymospowers.power.nanite.net.NanoPayloads.Action.DART);
		check(helper, NanoAttachments.energy(player) == 5, "repeated packets cannot fire again immediately");
		helper.succeed();
	}

	@GameTest
	public void missingSkinFollowsTheCalledPieces(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.setSuitPieces(player, 15);
		player.setAttached(NanoAttachments.SKIN, 1);
		check(helper, SuitRules.built(player) == 14, "a missing helmet cannot seal the collar");
		check(helper, SuitSkin.location(0.9) == 1 && SuitSkin.location(0.6) == 2
			&& SuitSkin.location(0.3) == 4 && SuitSkin.location(0.1) == 8, "hit regions match the pieces");
		helper.succeed();
	}

	@GameTest
	@SuppressWarnings("removal")
	public void sealRequiresHelmetAndChestAndBlocksPoisonClouds(final GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos.ZERO)));
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN).withSuited(true));
		try {
			NanoAttachments.setSuitPieces(player, 1); // helmet only
			check(helper, !SuitSeal.sealed(player), "helmet alone does not seal the suit");
			NanoAttachments.setSuitPieces(player, 2); // chest only
			check(helper, !SuitSeal.sealed(player), "chest alone does not seal the suit");
			NanoAttachments.setSuitPieces(player, 3); // helmet + chest
			check(helper, SuitSeal.sealed(player) && SuitSeal.protectsAir(player), "helmet and chest together seal the suit");
			var cloud = new net.minecraft.world.entity.AreaEffectCloud(helper.getLevel(), player.getX(), player.getY(), player.getZ());
			boolean applied = player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 60), cloud);
			check(helper, !applied && !player.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "sealed suit blocks lingering poison clouds");
			SuitSeal.setAir(player, 0);
			check(helper, !SuitSeal.protectsAir(player), "empty air store stops protecting");
			boolean appliedDry = player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 60), cloud);
			check(helper, appliedDry && player.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "poison cloud gets through once the air store is empty");
		} finally {
			NanoAttachments.set(player, NanoState.DEFAULT);
		}
		helper.succeed();
	}

	@GameTest
	public void airStoreDrainsInHazardAndRefillsInOpenAirAndChamber(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(true));
		NanoAttachments.setSuitPieces(player, 3);
		SuitSeal.setAir(player, SuitSeal.AIR_MAX);
		SuitSeal.markHazard(player);
		for (int i = 0; i < 20; i++) {
			SuitSeal.tick(player);
		}
		check(helper, SuitSeal.air(player) == SuitSeal.AIR_MAX - 20 && SuitSeal.isDraining(player), "air store drains 1 tick per tick in a hazard");
		// Near a Nanite Chamber refills even while marked in a hazard.
		var prev = SuitSeal.chamberNear;
		try {
			SuitSeal.chamberNear = p -> p == player;
			SuitSeal.tick(player);
			check(helper, SuitSeal.air(player) == SuitSeal.AIR_MAX - 20 + SuitSeal.REFILL_CHAMBER && !SuitSeal.isDraining(player),
				"Nanite Chamber refills the air store");
		} finally {
			SuitSeal.chamberNear = prev;
		}
		// Open air refills when not in a hazard.
		SuitSeal.forget(player.getUUID());
		SuitSeal.setAir(player, 100);
		SuitSeal.tick(player);
		check(helper, SuitSeal.air(player) == 100 + SuitSeal.REFILL_OPEN && !SuitSeal.isDraining(player), "open air refills the air store");
		helper.succeed();
	}

	@GameTest
	public void reentryTakesFullSealedSuitAndTwoEnergyPerSecond(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(true));
		NanoAttachments.setEnergy(player, 10.0F);
		NanoAttachments.setSuitPieces(player, 3); // helmet + chest only, not full suit
		check(helper, !SuitSeal.takeReentry(player), "partial suit cannot absorb reentry burn");
		NanoAttachments.setSuitPieces(player, NanoAttachments.SUIT_ALL);
		player.setRemainingFireTicks(80);
		check(helper, SuitSeal.takeReentry(player), "full sealed suit absorbs reentry burn");
		check(helper, NanoAttachments.energy(player) == 8.0F, "reentry burn spends 2 energy a second");
		check(helper, player.getRemainingFireTicks() == 0, "reentry burn leaves no flames on the wearer");
		check(helper, SuitSeal.reentryGlow(player) > 0.0F, "reentry burn makes the suit plates glow");
		NanoAttachments.setEnergy(player, 1.0F);
		check(helper, !SuitSeal.takeReentry(player), "reentry fails with less than 2 energy");
		helper.succeed();
	}

	@GameTest
	public void airBlackoutPoursHelmetAndChestWithTenMinuteCooldown(final GameTestHelper helper) {
		ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(false));
		NanoAttachments.setSuitPieces(player, 0);
		player.setHealth(1.0F);
		check(helper, SuitSeal.emergencyRevive(player, true), "air blackout with nanites triggers emergency seal");
		check(helper, SuitSeal.sealed(player), "helmet and chest pour on by themselves");
		check(helper, player.getHealth() >= 4.0F, "emergency rescue saves from lethal suffocation");
		long since = com.jaymospowers.core.wounds.Fainting.since(player);
		long remaining = (com.jaymospowers.core.wounds.Fainting.SWOON + com.jaymospowers.core.wounds.Fainting.OUT) - since;
		check(helper, com.jaymospowers.core.wounds.Fainting.out(player) && remaining == SuitSeal.REVIVE_OUT_TICKS,
			"wearer comes to after 3 seconds instead of the full faint");
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(false));
		check(helper, !SuitSeal.emergencyRevive(player, true), "emergency rescue is limited to once per 10 minutes");
		helper.succeed();
	}

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A player in survival (the game's mock player, not joined: nothing is sent to it). */
	private static ServerPlayer survivor(final GameTestHelper helper) {
		return (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
	}

	/** A player with nanites in them, every power on, in their own shape. */
	private static ServerPlayer host(final GameTestHelper helper) {
		final ServerPlayer player = survivor(helper);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		return player;
	}

	// ---------------------------------------------------------------- powers open bit by bit (NanoOpening)

	@GameTest
	public void openingStartsWithTheStarterPowers(final GameTestHelper helper) {
		final ServerPlayer player = survivor(helper);
		NanoOpening.fresh(player, NanoState.DEFAULT.withAbsorbed(true));
		check(helper, NanoOpening.open(player, NanoFeatures.GLIDER), "a new host has the glider");
		check(helper, NanoOpening.open(player, NanoFeatures.SUIT), "a new host has the suit");
		check(helper, NanoOpening.open(player, NanoFeatures.SWARM), "a new host has the scout swarm (the first form)");
		check(helper, !NanoOpening.open(player, NanoFeatures.BARRAGE), "a new host doesn't have the barrage yet");
		check(helper, !NanoOpening.mastered(player), "a new host hasn't mastered them all");
		helper.succeed();
	}

	@GameTest
	public void openingOpensTheNextInOrder(final GameTestHelper helper) {
		// (joined, as opening one tells the player's game)
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		NanoAttachments.set(player, NanoOpening.fresh(player, NanoState.DEFAULT.withAbsorbed(true)));
		check(helper, NanoOpening.openNext(player), "there's a next power to open");
		check(helper, (player.getAttached(NanoOpening.OPENED) & NanoOpening.ORDER[0]) != 0, "the first in order is open now");
		check(helper, (NanoAttachments.get(player).features() & NanoOpening.ORDER[0]) != 0, "and switched on");
		helper.succeed();
	}

	@GameTest
	public void maxCommandOpensEverything(final GameTestHelper helper) {
		// (/nanites max) every power open and on, energy and minerals full: mastered
		final ServerPlayer player = survivor(helper);
		final NanoState state = NanoOpening.openAll(player, NanoOpening.fresh(player, NanoState.DEFAULT.withAbsorbed(true)));
		NanoAttachments.set(player, state);
		check(helper, NanoOpening.mastered(player), "every power is open");
		check(helper, (NanoAttachments.get(player).features() & NanoFeatures.ALL) == NanoFeatures.ALL, "and switched on");
		check(helper, Minerals.store(player) >= Minerals.MOST, "the mineral store is full");
		helper.succeed();
	}

	@GameTest
	public void creativeHasEveryPower(final GameTestHelper helper) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
		check(helper, NanoOpening.open(player, NanoFeatures.BARRAGE | NanoFeatures.SWARM | NanoFeatures.SLIP), "creative has every power");
		helper.succeed();
	}

	// ---------------------------------------------------------------- the nanite glider

	/**
	 * Gliding on nanites with no elytra, the game's wear step every second (fallFlyTicks 19 to 20) used to pick a glider to
	 * wear down from an empty list, and with Trinkets in the server crashed ("Bound must be positive").
	 */
	@GameTest
	public void naniteGlidingWearsNothingAndDoesntCrash(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withForm(NanoForm.GLIDER));
		final BlockPos air = helper.absolutePos(new BlockPos(1, 20, 1));
		player.setPos(air.getX() + 0.5, air.getY(), air.getZ() + 0.5);
		player.setOnGround(false);
		player.startFallFlying();
		final java.lang.reflect.Field ticks = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("fallFlyTicks");
		ticks.setAccessible(true);
		final java.lang.reflect.Method update = net.minecraft.world.entity.LivingEntity.class.getDeclaredMethod("updateFallFlying");
		update.setAccessible(true);
		for (int tick = 0; tick < 40; tick++) {
			ticks.setInt(player, tick);
			update.invoke(player);
		}
		check(helper, player.isFallFlying(), "still gliding on nanites after 40 wear steps");
		helper.succeed();
	}

	// ---------------------------------------------------------------- energy and the mineral store

	@GameTest
	public void mineralsDrawFromTheStore(final GameTestHelper helper) {
		final ServerPlayer player = survivor(helper);
		NanoOpening.fresh(player, NanoState.DEFAULT.withAbsorbed(true));
		check(helper, Minerals.store(player) == Minerals.START, "a new host starts with %s in store, has %s", Minerals.START, Minerals.store(player));
		check(helper, Minerals.draw(player, 30.0F) == 30.0F, "30 drawn");
		check(helper, Minerals.store(player) == Minerals.START - 30.0F, "and gone from the store");
		final float rest = Minerals.store(player);
		check(helper, Minerals.draw(player, 10_000.0F) == rest, "no more than the store holds");
		check(helper, Minerals.store(player) == 0.0F, "the store is empty");
		helper.succeed();
	}

	@GameTest
	public void energyIsSpentAndRefused(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		NanoAttachments.setEnergy(player, 10.0F);
		check(helper, NanoServer.spend(player, 8.0F), "8 of 10 can be spent");
		check(helper, Math.abs(NanoAttachments.energy(player) - 2.0F) < 1.0E-3F, "2 left, has %s", NanoAttachments.energy(player));
		check(helper, !EnergyRules.affords(player, 8.0F), "8 of 2 can't be afforded");
		check(helper, EnergyRules.affords(player, 2.0F), "2 of 2 can");
		helper.succeed();
	}

	@GameTest
	public void creativePaysNoEnergy(final GameTestHelper helper) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
		NanoAttachments.setEnergy(player, 0.0F);
		check(helper, EnergyRules.affords(player, 1000.0F), "creative affords anything");
		check(helper, EnergyRules.energy(player) == EnergyRules.MAX, "and is always full");
		helper.succeed();
	}

	// ---------------------------------------------------------------- trackers and the hunter's private mark

	@GameTest
	public void aTagShowsOnlyToItsTagger(final GameTestHelper helper) {
		final ServerPlayer tagger = survivor(helper);
		final ServerPlayer other = survivor(helper);
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(1, 1, 1));
		Trackers.tag(helper.getLevel(), pig, tagger, Trackers.TIMED);
		final long now = helper.getLevel().getGameTime();
		check(helper, Trackers.taggedBy(pig, tagger.getUUID(), now), "tagged for the tagger");
		check(helper, !Trackers.taggedBy(pig, other.getUUID(), now), "not for anyone else");
		Trackers.untag(pig, tagger.getUUID());
		check(helper, !Trackers.taggedBy(pig, tagger.getUUID(), now), "untagged");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void aQuarryMarkIsPrivateAndRunsOut(final GameTestHelper helper) {
		final ServerPlayer hunter = survivor(helper);
		final ServerPlayer other = survivor(helper);
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(1, 1, 1));
		Trackers.quarry(pig, hunter, 20L);
		final long now = helper.getLevel().getGameTime();
		check(helper, Trackers.quarryOf(pig, hunter.getUUID(), now), "the hunter's quarry");
		check(helper, !Trackers.quarryOf(pig, other.getUUID(), now), "nobody else's");
		helper.runAtTickTime(30, () -> {
			check(helper, !Trackers.quarryOf(pig, hunter.getUUID(), helper.getLevel().getGameTime()), "the mark ran out");
			helper.succeed();
		});
	}

	// ---------------------------------------------------------------- nanite folk land soft

	@GameTest
	public void naniteFolkTakeNoFallDamage(final GameTestHelper helper) {
		final Zombie swarm = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 1, 1));
		swarm.addTag(NanoNpcs.SWARM_TAG);
		final Zombie plain = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		check(helper, NanoNpcs.nanite(swarm), "a swarm-tagged body is nanite folk");
		check(helper, !NanoNpcs.nanite(plain), "a plain zombie isn't");
		swarm.fallDistance = 12.0;
		check(helper, NanoNpcs.landed(swarm, 10) == 0, "a big fall lands on one knee, unhurt");
		swarm.fallDistance = 4.0;
		check(helper, NanoNpcs.landed(swarm, 2) == 0, "a small one lands soft, unhurt");
		helper.succeed();
	}

	// ---------------------------------------------------------------- streaming through, and what still holds you

	private static VoxelShape shapeFor(final GameTestHelper helper, final ServerPlayer player, final BlockPos at) {
		final BlockPos pos = helper.absolutePos(at);
		final BlockState state = helper.getLevel().getBlockState(pos);
		final VoxelShape original = state.getShape(helper.getLevel(), pos);
		return SlipRules.shape(state, pos, CollisionContext.of(player), player, original);
	}

	@GameTest
	public void barsHoldAnOrdinaryBody(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), Blocks.IRON_BARS);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 1.5)));
		check(helper, !SlipRules.canSlip(player), "an ordinary player doesn't stream through");
		check(helper, !shapeFor(helper, player, new BlockPos(2, 1, 2)).isEmpty(), "the bars stay solid to them");
		check(helper, !RubberRules.rubber(player), "nobody is Rubber-folk without Kingdoms");
		helper.succeed();
	}

	@GameTest
	public void aNaniteBodyStreamsThroughBars(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), Blocks.IRON_BARS);
		final ServerPlayer player = host(helper);
		player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 1.5)));
		check(helper, SlipRules.canSlip(player), "a nanite body streams through");
		check(helper, shapeFor(helper, player, new BlockPos(2, 1, 2)).isEmpty(), "the world lets it through the bars");
		helper.succeed();
	}

	@GameTest
	public void leavesLetANaniteBodyThrough(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), Blocks.OAK_LEAVES);
		final ServerPlayer player = host(helper);
		player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 1.5)));
		check(helper, shapeFor(helper, player, new BlockPos(2, 1, 2)).isEmpty(), "a nanite body pushes through leaves");
		final ServerPlayer plain = survivor(helper);
		plain.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 1.5)));
		check(helper, !shapeFor(helper, plain, new BlockPos(2, 1, 2)).isEmpty(), "an ordinary body doesn't");
		helper.succeed();
	}

	@GameTest
	public void aCellDoesntHoldANaniteBody(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), Blocks.IRON_BARS);
		final ServerPlayer player = host(helper);
		player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1.0, 1.5)));
		player.setAttached(HeldRules.HELD, HeldRules.JAILED);
		check(helper, HeldRules.holdsBody(player, Blocks.IRON_BARS.defaultBlockState(), helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 2))),
			"a cell's bars hold a jailed Rubber-folk body");
		check(helper, shapeFor(helper, player, new BlockPos(2, 1, 2)).isEmpty(), "but a nanite body slips out, cell or no cell");
		NanoAttachments.set(player, NanoAttachments.get(player).withForm(NanoForm.SWARM));
		check(helper, shapeFor(helper, player, new BlockPos(2, 1, 2)).isEmpty(), "and so does the scout swarm");
		helper.succeed();
	}

	// ---------------------------------------------------------------- dead neons

	@GameTest
	public void aFaultyPanelIsMadeAsAsked(final GameTestHelper helper) {
		final BlockState neon = Gadgets.GLOW_NANITES_BLOCK.faulty(Direction.UP, helper.absolutePos(new BlockPos(1, 1, 1)));
		check(helper, neon.getValue(GlowNanitesBlock.FAULTY), "it's faulty");
		check(helper, neon.getValue(net.minecraft.world.level.block.MultifaceBlock.getFaceProperty(Direction.UP)), "on the ceiling");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aDeadNeonFlickers(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
		final BlockPos at = new BlockPos(1, 1, 1);
		final BlockState neon = Gadgets.GLOW_NANITES_BLOCK.faulty(Direction.UP, helper.absolutePos(at));
		helper.setBlock(at, neon);
		final int start = neon.getValue(GlowNanitesBlock.LEVEL);
		helper.succeedWhen(() -> check(helper, helper.getBlockState(at).getValue(GlowNanitesBlock.LEVEL) != start, "still at %s", start));
	}

	@GameTest(maxTicks = 100)
	public void anOrdinaryPanelStaysPut(final GameTestHelper helper) {
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
		final BlockPos at = new BlockPos(1, 1, 1);
		helper.setBlock(at, Gadgets.GLOW_NANITES_BLOCK.defaultBlockState().setValue(net.minecraft.world.level.block.MultifaceBlock.getFaceProperty(Direction.UP), true));
		helper.runAtTickTime(80, () -> {
			check(helper, helper.getBlockState(at).getValue(GlowNanitesBlock.LEVEL) == 3, "a sound panel stays bright");
			helper.succeed();
		});
	}

	// ---------------------------------------------------------------- the long punch and the barrage

	@GameTest
	public void theLongPunchGoesWithFreeArms(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		check(helper, PunchRules.canPunch(player), "a host in their own shape can long punch");
		check(helper, PunchRules.canBarrage(player), "and barrage, with it open");
		check(helper, (NanoOpening.STARTER & NanoFeatures.PUNCH) != 0, "the long punch is there from the start");
		check(helper, (NanoOpening.STARTER & NanoFeatures.BARRAGE) == 0, "the barrage opens later");
		for (NanoForm form : new NanoForm[] {NanoForm.LEGS, NanoForm.RISEN, NanoForm.THRUST, NanoForm.GLIDER}) {
			check(helper, PunchRules.armsFree(form), "arms are arms in %s", form);
		}
		for (NanoForm form : new NanoForm[] {NanoForm.SWARM, NanoForm.BLOCK, NanoForm.BOAT, NanoForm.SQUEEZE}) {
			check(helper, !PunchRules.armsFree(form), "no fist to throw as %s", form);
		}
		check(helper, !PunchRules.canPunch(survivor(helper)), "nobody without nanites");
		helper.succeed();
	}

	@GameTest
	public void naniteFolkLongPunchAFoeAtRange(final GameTestHelper helper) {
		floor(helper);
		final Zombie swarm = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 1, 3));
		swarm.addTag(NanoNpcs.SWARM_TAG);
		swarm.setNoAi(true);
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(6, 1, 3));
		pig.setNoAi(true);
		final float before = pig.getHealth();
		check(helper, NanoPunch.punch(swarm, pig), "a pig five blocks off is struck");
		check(helper, pig.getHealth() < before, "and hurt");
		final PunchRules.Punch punch = swarm.getAttached(PunchRules.PUNCH);
		check(helper, punch != null && punch.landed() && punch.reach() > 3.0F, "the strand reached out and landed");
		check(helper, !NanoPunch.punch(swarm, pig), "not again before the wait is over");
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void aBarragePoundsWhatsAheadAndRests(final GameTestHelper helper) {
		floor(helper);
		final Zombie swarm = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 1, 3));
		swarm.addTag(NanoNpcs.SWARM_TAG);
		swarm.setNoAi(true);
		final Zombie foe = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		foe.setNoAi(true);
		swarm.setTarget(foe);
		final float before = foe.getHealth();
		check(helper, NanoPunch.startBarrage(swarm), "the barrage starts");
		check(helper, PunchRules.barraging(swarm), "and runs");
		helper.runAfterDelay(PunchRules.BARRAGE_TICKS + 4, () -> {
			check(helper, !PunchRules.barraging(swarm), "it ends after its time");
			check(helper, !foe.isAlive() || foe.getHealth() <= before - 8.0F, "the foe ahead took a pounding (%s of %s left)", foe.getHealth(), before);
			check(helper, !NanoPunch.startBarrage(swarm), "and it has to rest before the next");
			helper.succeed();
		});
	}

	// ---------------------------------------------------------------- ledges the arm takes hold of

	@GameTest
	public void theArmTakesHoldOfALedge(final GameTestHelper helper) {
		floor(helper);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 2, 3), Blocks.STONE);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(1.5, 1.0, 3.5)));
		final Vec3 eye = helper.absoluteVec(new Vec3(1.5, 2.6, 3.5));
		final LedgePull.Pull pull = LedgePull.find(player, eye, new Vec3(1.0, 0.0, 0.0), 6.0);
		check(helper, pull != null, "a wall two blocks high with room on top is a ledge");
		final Vec3 top = helper.relativeVec(pull.to());
		check(helper, Math.abs(top.y - 3.02) < 0.01 && top.x > 4.0 && top.x < 5.0, "it pulls you onto the top (%s)", top);
		helper.setBlock(new BlockPos(4, 3, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 4, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 5, 3), Blocks.STONE);
		helper.setBlock(new BlockPos(4, 6, 3), Blocks.STONE);
		check(helper, LedgePull.find(player, eye, new Vec3(1.0, 0.0, 0.0), 6.0) == null, "a tall bare wall isn't");
		check(helper, LedgePull.find(player, eye, new Vec3(0.0, 0.0, 1.0), 6.0) == null, "nor is open air");
		helper.succeed();
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	// ---------------------------------------------------------------- the four back legs (nanite suit picks, 2026-12-16)

	/**
	 * A host on two legs in the legs form, every power but the legs a crisis opens. In survival, so not joined (the game's
	 * joined mock player is always in creative, where every power is open and nothing costs).
	 */
	private static ServerPlayer legsHost(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		NanoAttachments.set(player, NanoOpening.fresh(player, NanoState.DEFAULT.withAbsorbed(true)));
		player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL & ~NanoOpening.CRISIS);
		NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL & ~NanoOpening.CRISIS).withForm(NanoForm.LEGS));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	@GameTest
	public void theBackLegsOpenOnlyInACrisis(final GameTestHelper helper) {
		for (long bit : NanoOpening.ORDER) {
			check(helper, (bit & NanoOpening.CRISIS) == 0, "no crisis leg opens by days of use");
		}
		check(helper, (NanoOpening.STARTER & NanoOpening.CRISIS) == 0, "nor from the start");
		final ServerPlayer player = legsHost(helper);
		check(helper, !NanoOpening.open(player, NanoFeatures.FOUR_LEGS), "a host doesn't have the four yet");
		check(helper, !NanoServer.canRise(player, NanoAttachments.get(player)), "nor can rise on six");
		check(helper, !BackLegs.four(player), "so none are out");
		helper.succeed();
	}

	@GameTest
	public void aCrisisOpensTheFourAndABiggerOneTheSixADayLater(final GameTestHelper helper) {
		final ServerPlayer player = legsHost(helper);
		check(helper, BackLegsServer.crisis(player, NanoFeatures.FOUR_LEGS, BackLegsServer.Rescue.HOLD), "the first crisis bursts the four out");
		check(helper, NanoOpening.open(player, NanoFeatures.FOUR_LEGS), "the four are yours now");
		check(helper, BackLegs.four(player) && BackLegs.count(player) == 4, "and out of your back");
		check(helper, !BackLegsServer.crisis(player, NanoFeatures.FOUR_LEGS, BackLegsServer.Rescue.HOLD), "it happens once");
		check(helper, !BackLegsServer.crisis(player, NanoFeatures.SIX_LEGS, BackLegsServer.Rescue.HOLD), "the six wait for a bigger crisis later");
		player.setAttached(BackLegsServer.FIRST_CRISIS, player.level().getGameTime() - 24001L);
		check(helper, BackLegsServer.crisis(player, NanoFeatures.SIX_LEGS, BackLegsServer.Rescue.HOLD), "a day on, the second crisis opens the six");
		check(helper, NanoServer.canRise(player, NanoAttachments.get(player)), "and you can rise on them");
		helper.succeed();
	}

	@GameTest
	public void theLegsHoldAgainstAShoveForEnergy(final GameTestHelper helper) {
		final ServerPlayer player = legsHost(helper);
		BackLegsServer.crisis(player, NanoFeatures.FOUR_LEGS, BackLegsServer.Rescue.HOLD);
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		player.setDeltaMovement(Vec3.ZERO);
		player.knockback(1.0, 1.0, 0.0, player.damageSources().generic(), 1.0F);
		check(helper, player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6, "the knockback is held (%s)", player.getDeltaMovement());
		check(helper, NanoAttachments.energy(player) <= EnergyRules.MAX - BackLegs.BRACE_COST + 1.0E-3F, "the hold cost energy");
		player.removeAttached(BackLegs.OUT);
		player.knockback(1.0, 1.0, 0.0, player.damageSources().generic(), 1.0F);
		check(helper, player.getDeltaMovement().horizontalDistanceSqr() > 1.0E-3, "with the legs in, it takes you");
		helper.succeed();
	}

	@GameTest
	public void theLegsStrikeFoesNeverVillagers(final GameTestHelper helper) {
		final ServerPlayer player = legsHost(helper);
		final Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(5, 1, 3));
		zombie.setNoAi(true);
		final net.minecraft.world.entity.npc.villager.Villager villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(1, 1, 3));
		villager.setNoAi(true);
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(3, 1, 5));
		pig.setNoAi(true);
		check(helper, BackLegsServer.mayStrike(player, zombie), "a monster is fair game");
		check(helper, !BackLegsServer.mayStrike(player, villager), "a villager never is");
		check(helper, !BackLegsServer.mayStrike(player, pig), "nor a pig you aren't fighting");
		check(helper, !BackLegsServer.mayStrike(player, player), "nor you");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void burstLegsCrawlBackForEnergy(final GameTestHelper helper) {
		final ServerPlayer player = legsHost(helper);
		BackLegsServer.crisis(player, NanoFeatures.FOUR_LEGS, BackLegsServer.Rescue.HOLD);
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		BackLegsServer.scatter(player);
		check(helper, BackLegs.scattered(player) && !BackLegs.out(player), "burst apart, they're not out");
		// (the cubes are back almost at once here, so the test needn't wait the twenty seconds; the player isn't online, so
		// its legs are ticked here)
		player.setAttached(BackLegs.SCATTERED, player.level().getGameTime() + 1L);
		helper.succeedWhen(() -> {
			BackLegsServer.tickPlayer(player);
			check(helper, !BackLegs.scattered(player), "they crawled back");
			check(helper, NanoAttachments.energy(player) <= EnergyRules.MAX - BackLegs.RETURN_COST + 1.0E-3F, "pouring them back in cost energy");
		});
	}

	// ---------------------------------------------------------------- the Octo Core's arms as legs, and their wear (pick f2, f4)

	/** A survivor wearing a charged Octo Core with its arms out. */
	private static ServerPlayer octoWearer(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		final net.minecraft.world.item.ItemStack core = com.jaymospowers.rig.RigOcto.stack();
		core.set(com.jaymospowers.rig.Rig.CHARGE, com.jaymospowers.rig.Rig.MAX_CHARGE);
		player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, core);
		player.setAttached(com.jaymospowers.rig.RigOcto.STATE, com.jaymospowers.rig.RigOcto.OUT);
		return player;
	}

	@GameTest
	public void octoArmsBreakAndMend(final GameTestHelper helper) {
		final ServerPlayer player = octoWearer(helper);
		check(helper, com.jaymospowers.rig.RigOcto.out(player), "the arms are out");
		check(helper, com.jaymospowers.rig.RigOctoArms.working(player) == 4, "all four work");
		com.jaymospowers.rig.RigOctoArms.wearArm(player, 0, com.jaymospowers.rig.RigOctoArms.TOUGHNESS - 1);
		check(helper, !com.jaymospowers.rig.RigOctoArms.broken(player, 0), "worn, not broken yet");
		com.jaymospowers.rig.RigOctoArms.wearArm(player, 0, 1.0F);
		check(helper, com.jaymospowers.rig.RigOctoArms.broken(player, 0), "past its toughness it breaks");
		check(helper, com.jaymospowers.rig.RigOctoArms.working(player) == 3 && com.jaymospowers.rig.RigOctoArms.upperWorks(player), "three still work, one upper among them");
		com.jaymospowers.rig.RigOctoArms.wearArm(player, 1, 99.0F);
		check(helper, !com.jaymospowers.rig.RigOctoArms.upperWorks(player), "both upper claws broken: nothing to grab with");
		check(helper, !com.jaymospowers.power.web.WebTendrils.machine(player), "so the R and G grips are off");
		final net.minecraft.world.item.ItemStack core = com.jaymospowers.rig.Rig.core(player);
		check(helper, com.jaymospowers.rig.RigOctoArms.mendWorst(core, com.jaymospowers.rig.RigOctoArms.IRON_MENDS), "iron mends a little");
		check(helper, com.jaymospowers.rig.RigOctoArms.wear(core, 0) + com.jaymospowers.rig.RigOctoArms.wear(core, 1)
			== 2 * com.jaymospowers.rig.RigOctoArms.TOUGHNESS - com.jaymospowers.rig.RigOctoArms.IRON_MENDS, "off the worst arm");
		check(helper, com.jaymospowers.rig.RigOctoArms.mendAll(player), "a Tinkerer (or the Forge) mends them all");
		check(helper, com.jaymospowers.rig.RigOctoArms.working(player) == 4 && !com.jaymospowers.rig.RigOctoArms.anyWorn(player), "whole again");
		helper.succeed();
	}

	@GameTest
	public void octoArmsHoldAgainstAShoveForCharge(final GameTestHelper helper) {
		final ServerPlayer player = octoWearer(helper);
		final int before = com.jaymospowers.rig.Rig.charge(player);
		player.setDeltaMovement(Vec3.ZERO);
		player.knockback(1.0, 1.0, 0.0, player.damageSources().generic(), 1.0F);
		check(helper, player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6, "the knockback is held (%s)", player.getDeltaMovement());
		check(helper, com.jaymospowers.rig.Rig.charge(player) == before - com.jaymospowers.rig.RigOctoArms.BRACE_COST, "for the Core's charge");
		for (int i = 0; i < 3; i++) {
			com.jaymospowers.rig.RigOctoArms.wearArm(player, i, 99.0F);
		}
		player.knockback(1.0, 1.0, 0.0, player.damageSources().generic(), 1.0F);
		check(helper, player.getDeltaMovement().horizontalDistanceSqr() > 1.0E-3, "one arm left can't hold you");
		helper.succeed();
	}

	@GameTest
	public void octoArmsCatchAFall(final GameTestHelper helper) {
		final ServerPlayer player = octoWearer(helper);
		player.fallDistance = 12.0;
		// (asked as the game asks before a hit lands: the player isn't joined, so it can't take a real one here)
		check(helper, !com.jaymospowers.rig.RigOctoArms.allowDamage(player, player.damageSources().fall(), 9.0F), "the arms reach the ground first");
		check(helper, com.jaymospowers.rig.Rig.charge(player) < com.jaymospowers.rig.Rig.MAX_CHARGE, "paid from the charge");
		helper.succeed();
	}

	// ---------------------------------------------------------------- the suit's colours

	@GameTest
	public void suitColoursPackAndUnpack(final GameTestHelper helper) {
		final int packed = SuitColors.pack(3, 5);
		check(helper, SuitColors.plates(packed) == 3, "plates come back");
		check(helper, SuitColors.lights(packed) == 5, "lights come back");
		check(helper, SuitColors.lightColor(0) == SuitColors.OWN_LIGHTS, "0 is the suit's own amethyst");
		helper.succeed();
	}

	@GameTest
	public void tockSpeaksItsLinesAloudAndTellsOnceItGuidesTheLegs(final GameTestHelper helper) {
		for (String line : new String[] {"wake", "warn.explosion", "energy.low", "hint.wall", "talk.scan", "talk.all_out", "talk.stand_down", "legs.guide"}) {
			check(helper, com.jaymospowers.rig.RigVoice.voiced("tock", line), "Tock's line has a clip: " + line);
		}
		check(helper, !com.jaymospowers.rig.RigVoice.voiced("tock", "talk.report"), "a line with a number stays text");
		check(helper, com.jaymospowers.rig.RigVoice.voiced("rig", "dry.ambush"), "the Rig's Mind keeps its voice");
		for (String line : new String[] {"wake", "warn.explosion", "talk.all_out", "legs.guide"}) {
			check(helper, com.jaymospowers.rig.RigVoice.voiced("tock_combat", line), "Tock's combat voice has the line: " + line);
		}
		final ServerPlayer player = legsHost(helper);
		check(helper, com.jaymospowers.power.nanite.tock.TockMind.in(player), "Tock lives in the host");
		com.jaymospowers.power.nanite.tock.TockMind.guidingLegs(player);
		check(helper, player.getAttachedOrElse(com.jaymospowers.power.nanite.tock.TockMind.GUIDED_LEGS, false), "it has said it guides the legs");
		helper.succeed();
	}

	@GameTest
	public void octoChipCracklesRarelyThenBurnsUntilRefit(final GameTestHelper helper) {
		final ServerPlayer player = octoWearer(helper);
		com.jaymospowers.rig.RigOctoChip.forget(player.getUUID());
		final var bolt = player.damageSources().lightningBolt();
		check(helper, com.jaymospowers.rig.RigOctoChip.electric(bolt), "lightning is electric");
		check(helper, !com.jaymospowers.rig.RigOctoChip.electric(player.damageSources().generic()), "a plain hit isn't");
		check(helper, !com.jaymospowers.rig.RigOctoChip.struck(player, player.damageSources().generic(), 20.0F, 0.0F), "a plain hit never burns it");
		check(helper, !com.jaymospowers.rig.RigOctoChip.struck(player, bolt, 5.0F, 0.9F), "most strikes leave it alone (rare)");
		check(helper, com.jaymospowers.rig.RigOctoChip.struck(player, bolt, 5.0F, 0.0F), "an unlucky strike starts it crackling");
		check(helper, com.jaymospowers.rig.RigOctoChip.crackling(player), "crackling first");
		check(helper, !com.jaymospowers.rig.RigOctoChip.disobeys(player), "the arms still answer while it crackles");
		com.jaymospowers.rig.RigOctoChip.burn(player);
		check(helper, com.jaymospowers.rig.RigOctoChip.burnt(player), "then it burns");
		check(helper, com.jaymospowers.rig.RigOctoChip.disobeys(player), "and the arms won't answer");
		com.jaymospowers.rig.RigOctoChip.fit(com.jaymospowers.rig.Rig.core(player));
		check(helper, !com.jaymospowers.rig.RigOctoChip.disobeys(player), "a new chip from the Forge and they answer again");
		com.jaymospowers.rig.RigOctoChip.forget(player.getUUID());
		helper.succeed();
	}

	@GameTest
	public void nanitesPairARigAndShutAGolemDown(final GameTestHelper helper) {
		final ServerPlayer wearer = octoWearer(helper);
		final ServerPlayer owner = host(helper);
		final ServerPlayer bare = survivor(helper);
		com.jaymospowers.rig.RigOctoChip.forget(wearer.getUUID());
		check(helper, !com.jaymospowers.rig.RigOctoChip.pair(bare, owner), "no Rig, nothing to pair");
		check(helper, com.jaymospowers.rig.RigOctoChip.pair(wearer, owner), "nanites onto Octo arms pair them");
		check(helper, com.jaymospowers.rig.RigOctoChip.paired(wearer) && com.jaymospowers.rig.RigOctoChip.disobeys(wearer),
			"for a while they won't answer their wearer");
		check(helper, !com.jaymospowers.rig.RigOctoChip.pair(owner, owner), "never your own");
		com.jaymospowers.rig.RigOctoChip.forget(wearer.getUUID());
		final net.minecraft.world.entity.animal.golem.IronGolem golem = helper.spawn(net.minecraft.world.entity.EntityTypes.IRON_GOLEM, 1, 1, 1);
		check(helper, com.jaymospowers.power.nanite.server.NanitePairing.golem(golem), "an iron golem shuts down");
		check(helper, com.jaymospowers.power.nanite.server.NanitePairing.shutDown(golem), "and stays shut down");
		check(helper, golem.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "standing still");
		final var snow = helper.spawn(net.minecraft.world.entity.EntityTypes.SNOW_GOLEM, 2, 1, 1);
		check(helper, !com.jaymospowers.power.nanite.server.NanitePairing.golem(snow), "a snow golem isn't a machine");
		helper.succeed();
	}

	// ---------------------------------------------------------------- the Nanite Chamber and the pod (Andy's nanite suit picks)

	/** A joined player (the chamber tells them things) with nanites in them, every power on, in their own shape. */
	private static ServerPlayer joinedHost(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		return player;
	}

	@GameTest
	public void chamberKeepsTheSwarmThroughANewLife(final GameTestHelper helper) {
		final ServerPlayer player = joinedHost(helper);
		player.setAttached(NanoOpening.OPENED, NanoOpening.STARTER | NanoFeatures.BARRAGE);
		helper.setBlock(1, 1, 1, com.jaymospowers.power.nanite.chamber.Chambers.CHAMBER_BLOCK);
		final BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		player.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 1.5)));
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.pourIn(player, level, pos), "the swarm pours in");
		check(helper, !NanoAttachments.get(player).absorbed(), "it's out of them");
		check(helper, level.getBlockState(pos).getValue(com.jaymospowers.power.nanite.chamber.NaniteChamberBlock.FULL), "the chamber shows it");
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) == com.jaymospowers.power.nanite.chamber.NaniteChamber.HOME,
			"their game knows it's home");
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.near(player), "near() sees the chamber beside them");
		check(helper, com.jaymospowers.power.nanite.server.SuitSeal.chamberNear.test(player), "a sealed suit's air refills here");
		// a new life: every nanite mark on them gone
		player.removeAttached(NanoOpening.OPENED);
		player.removeAttached(NanoAttachments.STATE);
		player.removeAttached(Minerals.STORE);
		final net.minecraft.world.item.ItemStack redstone = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE, 2);
		com.jaymospowers.power.nanite.chamber.NaniteChamber.feed(player, level, pos, redstone);
		final var home = com.jaymospowers.power.nanite.chamber.NaniteChamber.home(level.getServer(), player.getUUID());
		check(helper, home != null && home.charge() == 30.0F, "redstone charges it: %s", home == null ? -1 : home.charge());
		final float before = Minerals.START;
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.takeBack(player, home, Vec3.atCenterOf(pos), false), "taken back by hand");
		check(helper, NanoAttachments.get(player).absorbed(), "in them again");
		check(helper, (player.getAttachedOrElse(NanoOpening.OPENED, 0L) & NanoFeatures.BARRAGE) != 0, "the powers it had opened came back with it");
		check(helper, Minerals.store(player) >= before + 30.0F - 0.01F || Minerals.store(player) >= Minerals.MOST - 0.01F,
			"the charge went into the store: %s", Minerals.store(player));
		check(helper, !level.getBlockState(pos).getValue(com.jaymospowers.power.nanite.chamber.NaniteChamberBlock.FULL), "the chamber is empty");
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.home(level.getServer(), player.getUUID()) == null, "nothing left resting");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void podFliesOutOfTheChamberAndDocks(final GameTestHelper helper) {
		final ServerPlayer player = joinedHost(helper);
		helper.setBlock(6, 1, 6, com.jaymospowers.power.nanite.chamber.Chambers.CHAMBER_BLOCK);
		final BlockPos pos = helper.absolutePos(new BlockPos(6, 1, 6));
		player.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)));
		check(helper, com.jaymospowers.power.nanite.chamber.NaniteChamber.pourIn(player, helper.getLevel(), pos), "the swarm pours in");
		check(helper, com.jaymospowers.power.nanite.chamber.NanitePod.call(player), "the pod launches");
		check(helper, !helper.getLevel().getBlockState(pos).getValue(com.jaymospowers.power.nanite.chamber.NaniteChamberBlock.FULL),
			"the chamber empties as it goes");
		helper.succeedWhen(() -> check(helper, NanoAttachments.get(player).absorbed()
			&& com.jaymospowers.power.nanite.chamber.NaniteChamber.home(helper.getLevel().getServer(), player.getUUID()) == null, "not docked yet"));
	}

	@GameTest
	public void lentSuitSealsAndCatchesFallsUntilCalledBack(final GameTestHelper helper) {
		final ServerPlayer owner = joinedHost(helper);
		final ServerPlayer friend = helper.makeMockServerPlayerInLevel();
		friend.setGameMode(GameType.SURVIVAL);
		final net.minecraft.world.item.ItemStack cap = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET);
		friend.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, cap);
		check(helper, com.jaymospowers.power.nanite.chamber.LentSuit.lend(friend, owner.getUUID()), "the pod's suit pours on");
		check(helper, friend.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(com.jaymospowers.power.nanite.chamber.Chambers.LENT_HELMET)
			&& friend.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(com.jaymospowers.power.nanite.chamber.Chambers.LENT_CHEST), "helmet and chest on");
		final float health = friend.getHealth();
		friend.hurtServer(helper.getLevel(), friend.damageSources().fall(), 6.0F);
		check(helper, friend.getHealth() == health, "a fall doesn't hurt them");
		friend.hurtServer(helper.getLevel(), friend.damageSources().drown(), 2.0F);
		check(helper, friend.getHealth() == health, "sealed: they don't drown");
		com.jaymospowers.power.nanite.chamber.LentSuit.strip(friend);
		check(helper, !com.jaymospowers.power.nanite.chamber.LentSuit.wearing(friend), "called back: off them");
		check(helper, friend.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(net.minecraft.world.item.Items.LEATHER_HELMET),
			"what they wore is back on");
		check(helper, friend.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty(), "the chest piece is gone");
		helper.succeed();
	}

	@GameTest
	public void tockSealsItsHostInWhenTheyBlackOut(final GameTestHelper helper) {
		final ServerPlayer player = joinedHost(helper);
		player.setAirSupply(0);
		com.jaymospowers.power.nanite.tock.TockRescue.wentDown(player, player.damageSources().generic());
		check(helper, !NanoAttachments.get(player).suited(), "an ordinary blow: nothing");
		com.jaymospowers.power.nanite.tock.TockRescue.wentDown(player, player.damageSources().drown());
		final int bits = SuitRules.bit(net.minecraft.world.entity.EquipmentSlot.HEAD) | SuitRules.bit(net.minecraft.world.entity.EquipmentSlot.CHEST);
		check(helper, NanoAttachments.get(player).suited() && (NanoAttachments.suitPieces(player) & bits) == bits, "no air: helmet and chest poured on");
		check(helper, player.getAirSupply() == player.getMaxAirSupply(), "and their air filled");
		helper.succeed();
	}

	@GameTest(maxTicks = 220)
	public void turnedDownTockComesBackByItself(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, com.jaymospowers.power.nanite.TockGift.offers(player), "the first ask is an offer");
		com.jaymospowers.power.nanite.TockGift.decline(player);
		check(helper, !com.jaymospowers.power.nanite.TockGift.offers(player), "it's offered once");
		check(helper, com.jaymospowers.power.nanite.TockGift.ask(player).endsWith("keeping"), "he's keeping it for them");
		check(helper, !NanoAttachments.get(player).absorbed(), "nothing given yet");
		player.setAttached(com.jaymospowers.power.nanite.TockGift.DECLINED,
			player.level().getGameTime() - com.jaymospowers.power.nanite.TockGift.RETURN_DAYS * com.jaymospowers.power.nanite.TockGift.DAY - 1);
		helper.succeedWhen(() -> check(helper, NanoAttachments.get(player).absorbed() && com.jaymospowers.power.nanite.tock.TockMind.in(player),
			"the gift hasn't come back yet"));
	}
}
