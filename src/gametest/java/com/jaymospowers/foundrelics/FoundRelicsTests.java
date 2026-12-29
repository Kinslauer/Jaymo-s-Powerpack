package com.jaymospowers.foundrelics;

import com.jaymospowers.alchemy.bomb.BombStatus;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The four found relics: what each does, what it refuses to do, and the wait after. */
public final class FoundRelicsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	/** A floor of stone under the plot, and somebody standing on it at (1, 4), looking along it (+x). */
	private static ServerPlayer someone(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
				for (int y = 2; y < 6; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "relic" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 4.5)));
		helper.getLevel().addNewPlayer(player);
		look(helper, player, new Vec3(6.5, 2.0, 4.5));
		return player;
	}

	private static void look(final GameTestHelper helper, final ServerPlayer player, final Vec3 at) {
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(at));
	}

	private static void done(final GameTestHelper helper, final ServerPlayer player) {
		player.discard();
		helper.succeed();
	}

	private static ItemStack hold(final ServerPlayer player, final ItemStack stack) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player.getMainHandItem();
	}

	private static Mob still(final GameTestHelper helper, final Vec3 at) {
		final Mob mob = helper.spawn(EntityTypes.IRON_GOLEM, at, EntitySpawnReason.MOB_SUMMONED);
		mob.removeFreeWill();
		return mob;
	}

	// ---- the void-rift shard ---------------------------------------------------------------------------------------------

	@GameTest
	public void shardStepsToTheFloorLookedAt(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		final ItemStack shard = hold(player, new ItemStack(FoundRelics.RIFT_SHARD));
		final Vec3 from = player.position();
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().distanceTo(from) > 3.0, "it should step to the floor looked at, not stay at " + player.position());
		check(helper, Math.abs(player.getY() - from.y) < 0.01, "it should stand on the floor, not at " + player.getY());
		check(helper, shard.getDamageValue() == 1, "a step should wear the shard once, not " + shard.getDamageValue());
		check(helper, FoundRelics.left(player, FoundRelics.RIFT_SHARD) > 0, "a wait should follow");
		final Vec3 after = player.position();
		look(helper, player, new Vec3(1.5, 2.0, 4.5));
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().equals(after), "it shouldn't step again before the wait is over");
		done(helper, player);
	}

	/** Carpet and slabs are floors as good as any, and a snuffed holder goes nowhere. */
	@GameTest
	public void shardStandsOnCarpetAndIsSnuffed(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		for (int z = 0; z < 8; z++) {
			for (int x = 5; x < 8; x++) {
				helper.setBlock(new BlockPos(x, 2, z), Blocks.MOSS_CARPET);
			}
		}
		final ItemStack shard = hold(player, new ItemStack(FoundRelics.RIFT_SHARD));
		final Vec3 from = player.position();
		look(helper, player, new Vec3(6.5, 2.0625, 4.5));
		player.addEffect(new MobEffectInstance(BombStatus.SNUFFED, 200));
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().equals(from) && shard.getDamageValue() == 0, "snuffed, it should go nowhere and cost nothing");
		player.removeEffect(BombStatus.SNUFFED);
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().distanceTo(helper.absoluteVec(new Vec3(6.5, 2.0625, 4.5))) < 0.5, "it should stand on the carpet looked at, not at " + player.position());
		player.removeAttached(FoundRelics.READY);
		player.setPos(from);
		for (int z = 0; z < 8; z++) {
			for (int x = 3; x < 6; x++) {
				helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE_SLAB);
			}
		}
		look(helper, player, new Vec3(4.5, 2.5, 4.5));
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().distanceTo(helper.absoluteVec(new Vec3(4.5, 2.5, 4.5))) < 0.5, "it should stand on the slab looked at, not at " + player.position());
		done(helper, player);
	}

	/** A passage two blocks high, looked along level: its floor is found though there's no room to reach over it. */
	@GameTest
	public void shardGoesDownALowPassage(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
			}
		}
		look(helper, player, new Vec3(7.5, 2.0 + player.getEyeHeight(), 4.5));
		final ItemStack shard = hold(player, new ItemStack(FoundRelics.RIFT_SHARD));
		final Vec3 from = player.position();
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().distanceTo(from) > 3.0, "it should step along the passage, not stay at " + player.position());
		check(helper, Math.abs(player.getY() - from.y) < 0.01 && helper.getLevel().noCollision(player), "it should stand on the passage's floor");
		done(helper, player);
	}

	@GameTest
	public void shardStopsShortOfAWallAndNeverInIt(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		for (int z = 0; z < 8; z++) {
			for (int y = 2; y < 6; y++) {
				helper.setBlock(new BlockPos(5, y, z), Blocks.STONE);
			}
		}
		look(helper, player, new Vec3(5.0, 3.6, 4.5));
		final ItemStack shard = hold(player, new ItemStack(FoundRelics.RIFT_SHARD));
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, shard.getDamageValue() == 1, "there is room before the wall");
		check(helper, player.getX() < helper.absoluteVec(new Vec3(5.0, 0.0, 0.0)).x, "it should stay this side of the wall");
		check(helper, helper.getLevel().noCollision(player), "it should never stand in a block");
		done(helper, player);
	}

	/** Everything that isn't a safe floor: the shard stays put, unworn and ready. */
	@GameTest
	public void shardRefusesWhatBurnsAndCostsNothing(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		final ItemStack shard = hold(player, new ItemStack(FoundRelics.RIFT_SHARD));
		final Vec3 from = player.position();
		for (final Block floor : new Block[] {Blocks.MAGMA_BLOCK, Blocks.POWDER_SNOW, Blocks.CACTUS}) {
			for (int x = 2; x < 8; x++) {
				for (int z = 0; z < 8; z++) {
					helper.setBlock(new BlockPos(x, 1, z), floor);
				}
			}
			for (int x = 2; x < 7; x++) {
				final Vec3 spot = helper.absoluteVec(new Vec3(x + 0.5, 2.0, 4.5));
				check(helper, !RiftShard.safe(helper.getLevel(), player, spot), floor + " is no safe floor");
			}
		}
		look(helper, player, new Vec3(1.5, 9.0, 4.6));
		shard.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		check(helper, player.position().equals(from), "looking at the sky there is nowhere to step to");
		check(helper, shard.getDamageValue() == 0 && FoundRelics.left(player, FoundRelics.RIFT_SHARD) == 0, "no step should cost nothing");
		done(helper, player);
	}

	// ---- the storm compass -----------------------------------------------------------------------------------------------

	private static LightningBolt bolt(final GameTestHelper helper, final Vec3 at) {
		final LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		bolt.snapTo(helper.absoluteVec(at));
		return bolt;
	}

	@GameTest
	public void compassDrinksOneBoltAndThrowsIt(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = someone(helper);
		final ItemStack compass = hold(player, new ItemStack(FoundRelics.STORM_COMPASS));
		final Mob foe = still(helper, new Vec3(6.5, 2.0, 4.5));
		final float before = foe.getHealth();
		compass.use(level, player, InteractionHand.MAIN_HAND);
		check(helper, foe.getHealth() == before && FoundRelics.left(player, FoundRelics.STORM_COMPASS) == 0, "an empty compass should do nothing");
		final LightningBolt show = bolt(helper, new Vec3(4.5, 2.0, 1.5));
		show.setVisualOnly(true);
		level.addFreshEntity(show);
		check(helper, !StormCompass.full(compass), "a bolt that is only for show shouldn't fill it");
		show.discard();
		final LightningBolt sky = bolt(helper, new Vec3(4.5, 2.0, 1.5));
		level.addFreshEntity(sky);
		check(helper, StormCompass.full(compass), "lightning striking near should fill it");
		check(helper, !((com.jaymospowers.mixin.LightningBoltAccess)sky).jaymospowers$isVisualOnly(), "the bolt should still strike as any does");
		sky.discard();
		look(helper, player, new Vec3(6.5, 3.4, 4.5));
		compass.use(level, player, InteractionHand.MAIN_HAND);
		check(helper, foe.getHealth() < before, "the strike should hurt whoever is looked at");
		check(helper, foe.getLastHurtByPlayer() == player, "its harm should be laid to the one who threw it");
		check(helper, !StormCompass.full(compass), "the strike should empty it, and its own bolt shouldn't fill it again");
		check(helper, FoundRelics.left(player, FoundRelics.STORM_COMPASS) > 0, "a wait should follow");
		// (its own fire and second blow would reach the tests beside this one)
		level.getEntitiesOfClass(LightningBolt.class, foe.getBoundingBox().inflate(4.0)).forEach(LightningBolt::discard);
		foe.discard();
		done(helper, player);
	}

	/** A pig the strike kills is dead: it doesn't get up as a zombified piglin too. */
	@GameTest
	public void compassKillsOnlyOnce(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = someone(helper);
		final ItemStack compass = hold(player, new ItemStack(FoundRelics.STORM_COMPASS));
		StormCompass.fill(compass, true);
		final Mob pig = helper.spawn(EntityTypes.PIG, new Vec3(6.5, 2.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		pig.removeFreeWill();
		pig.setHealth(4.0F);
		look(helper, player, new Vec3(6.5, 2.4, 4.5));
		compass.use(level, player, InteractionHand.MAIN_HAND);
		check(helper, !pig.isAlive(), "the strike should kill a pig that near death");
		check(helper, level.getEntitiesOfClass(ZombifiedPiglin.class, pig.getBoundingBox().inflate(3.0)).isEmpty(), "and it should stay dead");
		level.getEntitiesOfClass(LightningBolt.class, pig.getBoundingBox().inflate(4.0)).forEach(LightningBolt::discard);
		pig.discard();
		done(helper, player);
	}

	// ---- the guardian's gaze lens ----------------------------------------------------------------------------------------

	@GameTest(maxTicks = 200)
	public void lensBuildsThenBurnsAndBreaksOutOfSight(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = someone(helper);
		final GazeLens lens = (GazeLens)FoundRelics.GAZE_LENS;
		hold(player, new ItemStack(lens));
		final Mob foe = still(helper, new Vec3(6.5, 2.0, 4.5));
		final float before = foe.getHealth();
		look(helper, player, new Vec3(6.5, 3.4, 4.5));
		lens.look(level, player);
		check(helper, GazeLens.on(player) == foe, "the beam should take hold of the foe looked at");
		// a wall between them breaks it
		for (int y = 2; y < 6; y++) {
			for (int z = 2; z < 7; z++) {
				helper.setBlock(new BlockPos(4, y, z), Blocks.STONE);
			}
		}
		lens.look(level, player);
		check(helper, GazeLens.on(player) == null && foe.getHealth() == before, "a wall between them should break the beam");
		for (int y = 2; y < 6; y++) {
			for (int z = 2; z < 7; z++) {
				helper.setBlock(new BlockPos(4, y, z), Blocks.AIR);
			}
		}
		lens.look(level, player);
		check(helper, GazeLens.on(player) == foe, "it should take hold again");
		helper.runAfterDelay(GazeLens.BUILD / 2, () -> {
			lens.look(level, player);
			check(helper, foe.getHealth() == before && GazeLens.on(player) == foe, "half built, it shouldn't burn yet");
		});
		helper.runAfterDelay(GazeLens.BUILD + 2, () -> {
			lens.look(level, player);
			check(helper, foe.getHealth() < before, "built, it should burn the foe");
			check(helper, FoundRelics.left(player, lens) > GazeLens.BROKEN_WAIT, "a long wait should follow");
			foe.discard();
			done(helper, player);
		});
	}

	// ---- the tide-caller's diadem ----------------------------------------------------------------------------------------

	@GameTest
	public void diademMendsFriendsAndNeverFoes(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		int slot = 0;
		while (Baubles.SLOTS[slot] != Baubles.Kind.HEAD) {
			slot++;
		}
		worn.set(slot, new ItemStack(FoundRelics.TIDE_DIADEM));
		Baubles.setWorn(player, worn);
		final Mob foe = still(helper, new Vec3(4.5, 2.0, 6.5));
		foe.setHealth(10.0F);
		final Wolf wolf = helper.spawn(EntityTypes.WOLF, new Vec3(4.5, 2.0, 2.5), EntitySpawnReason.MOB_SUMMONED);
		wolf.removeFreeWill();
		wolf.tame(player);
		check(helper, !TideDiadem.look(player), "it does nothing before it is bonded");
		check(helper, Bonds.rest(player) == 1, "a rest should bond it");
		check(helper, !TideDiadem.look(player), "a friend in good health calls no tide");
		wolf.setHealth(wolf.getMaxHealth() * 0.3F);
		final float hurt = wolf.getHealth();
		check(helper, TideDiadem.look(player), "a badly hurt friend should call the tide");
		final float dry = wolf.getHealth() - hurt;
		check(helper, dry > TideDiadem.DRY * 0.9F, "the tide should mend them by " + TideDiadem.DRY + ", not " + dry);
		check(helper, foe.getHealth() == 10.0F, "the tide should pass by whoever isn't a friend");
		wolf.setHealth(hurt);
		check(helper, !TideDiadem.look(player), "a long wait should follow");
		player.removeAttached(FoundRelics.READY);
		helper.setBlock(new BlockPos(1, 2, 4), Blocks.WATER);
		player.baseTick();
		check(helper, player.isInWater(), "the wearer should be standing in water");
		check(helper, TideDiadem.look(player), "the wait over, the tide should come again");
		check(helper, wolf.getHealth() - hurt > dry * 1.5F, "from water it should mend more, not " + (wolf.getHealth() - hurt));
		check(helper, foe.getHealth() == 10.0F, "and still pass by whoever isn't a friend");
		wolf.discard();
		foe.discard();
		done(helper, player);
	}
}
