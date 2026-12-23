package com.jaymospowers.test;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.nest.CubeCacheBlockEntity;
import com.jaymospowers.power.nanite.nest.Glimmer;
import com.jaymospowers.power.nanite.nest.GlimmerJarBlock;
import com.jaymospowers.power.nanite.nest.LatticeBlock;
import com.jaymospowers.power.nanite.nest.LatticeStorms;
import com.jaymospowers.power.nanite.nest.MossTrapBlock;
import com.jaymospowers.power.nanite.nest.NaniteNest;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import com.jaymospowers.power.nanite.nest.NestMobs;
import com.jaymospowers.power.nanite.nest.SentryEyeBlock;
import com.jaymospowers.power.nanite.nest.Shard;
import com.jaymospowers.power.nanite.nest.ShardArrow;
import com.jaymospowers.power.nanite.nest.Tumbler;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Game tests for what's made from a nanite nest's leavings, lightning on Lattice, and the tree a seedling grows into. */
public final class NaniteNestItemTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper, final Block block) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), block);
			}
		}
	}

	private static ServerPlayer survivor(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "nest" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		return player;
	}

	@GameTest(maxTicks = 100)
	public void aMossTrapBitesWhoeverDoesntSneak(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		final ServerLevel level = helper.getLevel();
		final BlockPos at = new BlockPos(2, 0, 2), kept = new BlockPos(5, 0, 5);
		final BlockState moss = NestBlocks.MOSS_TRAP.defaultBlockState();
		helper.setBlock(at, moss);
		helper.setBlock(kept, moss.setValue(MossTrapBlock.KEPT, true));
		final ServerPlayer player = survivor(helper, at.above());
		player.setShiftKeyDown(true);
		moss.getBlock().stepOn(level, helper.absolutePos(at), helper.getBlockState(at), player);
		check(helper, !helper.getBlockState(at).getValue(MossTrapBlock.OPEN), "sneaking, you cross it");
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, kept.above());
		moss.getBlock().stepOn(level, helper.absolutePos(kept), helper.getBlockState(kept), pig);
		player.setShiftKeyDown(false);
		moss.getBlock().stepOn(level, helper.absolutePos(kept), helper.getBlockState(kept), player);
		check(helper, !helper.getBlockState(kept).getValue(MossTrapBlock.OPEN), "one kept in a home's floor lets everyone by who isn't a thief there");
		final float health = pig.getHealth();
		moss.getBlock().stepOn(level, helper.absolutePos(at), helper.getBlockState(at), pig);
		final BlockState open = helper.getBlockState(at);
		check(helper, open.getValue(MossTrapBlock.OPEN) && open.getSignal(level, helper.absolutePos(at), Direction.NORTH) == 15, "it snaps, and gives a signal");
		check(helper, pig.getHealth() < health && pig.hasEffect(MobEffects.SLOWNESS), "it bites and holds");
		helper.runAfterDelay(MossTrapBlock.OPEN_FOR + 5, () -> {
			check(helper, !helper.getBlockState(at).getValue(MossTrapBlock.OPEN), "and settles again");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void aSentryEyeSeesTheWayItFaces(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		final ServerLevel level = helper.getLevel();
		final BlockPos eye = new BlockPos(3, 1, 0);
		helper.setBlock(eye, NestBlocks.SENTRY_EYE.defaultBlockState().setValue(SentryEyeBlock.FACING, Direction.SOUTH));
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 5));
		final BlockPos at = helper.absolutePos(eye);
		check(helper, SentryEyeBlock.sees(level, at, Direction.SOUTH, SentryEyeBlock.Watch.MONSTERS), "a zombie in front");
		check(helper, !SentryEyeBlock.sees(level, at, Direction.SOUTH, SentryEyeBlock.Watch.PLAYERS), "no player it was told to watch for");
		check(helper, !SentryEyeBlock.sees(level, at, Direction.NORTH, SentryEyeBlock.Watch.MONSTERS), "nothing behind it");
		helper.runAfterDelay(10, () -> {
			check(helper, helper.getBlockState(eye).getValue(SentryEyeBlock.POWERED), "it lights up");
			for (int y = 1; y < 4; y++) {
				for (int x = 0; x < 8; x++) {
					helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
				}
			}
			helper.runAfterDelay(10, () -> {
				check(helper, !helper.getBlockState(eye).getValue(SentryEyeBlock.POWERED), "not through a wall");
				zombie.discard();
				helper.succeed();
			});
		});
	}

	@GameTest
	public void lightningChargesLatticeAndNanitesDrinkFromIt(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		final ServerLevel level = helper.getLevel();
		for (int y = 1; y < 5; y++) {
			helper.setBlock(new BlockPos(2, y, 2), NestBlocks.LATTICE);
		}
		final BlockPos foot = helper.absolutePos(new BlockPos(2, 1, 2));
		final ServerPlayer player = survivor(helper, new BlockPos(3, 1, 3));
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		check(helper, !LatticeStorms.chargedNear(player), "plain lattice feeds nobody");
		check(helper, LatticeStorms.struck(level, foot.above(4)) >= 4, "a strike charges it all");
		final BlockState charged = level.getBlockState(foot);
		check(helper, charged.getValue(LatticeBlock.CHARGED) && charged.getLightEmission() == 12, "it blazes");
		check(helper, charged.getSignal(level, foot, Direction.NORTH) == 15, "and gives a signal");
		check(helper, LatticeStorms.chargedNear(player), "you're beside it");
		NanoAttachments.setEnergy(player, 20.0F);
		player.tickCount = 9;
		for (int i = 0; i < 20; i++) {
			player.tickCount++;
			NanoServer.tickPlayer(player);
		}
		check(helper, NanoAttachments.energy(player) > 25.0F && NanoAttachments.energy(player) < EnergyRules.max(player), "your nanites drink from it: %s", NanoAttachments.energy(player));
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aSeedlingGrowsALatticeTreeAndNothingSpreads(final GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
		final BlockState seedling = NestBlocks.LATTICE_SEEDLING.defaultBlockState();
		check(helper, seedling.canSurvive(level, at), "it can be planted on grass");
		level.setBlock(at, seedling, Block.UPDATE_ALL);
		for (int i = 0; i < 12 && level.getBlockState(at).is(NestBlocks.LATTICE_SEEDLING); i++) {
			((SaplingBlock) NestBlocks.LATTICE_SEEDLING).advanceTree(level, at, level.getBlockState(at), level.getRandom());
		}
		check(helper, level.getBlockState(at).is(NestBlocks.LATTICE) && level.getBlockState(at.above(4)).is(NestBlocks.LATTICE), "a trunk of Lattice");
		int leaves = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -1, -8), at.offset(8, 14, 8))) {
			final BlockState state = level.getBlockState(p);
			check(helper, !state.is(NestBlocks.BLOOM_MOSS), "no moss comes with it");
			leaves += state.is(NestBlocks.GLIMLEAF) ? 1 : 0;
		}
		check(helper, leaves > 10, "a crown of glimleaf");
		check(helper, level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK) || level.getBlockState(at.below()).is(Blocks.DIRT), "its ground as it was");
		helper.succeed();
	}

	@GameTest
	public void aShardArrowBurstsIntoFive(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		final ServerLevel level = helper.getLevel();
		final Vec3 from = helper.absoluteVec(new Vec3(4.5, 3.0, 4.5));
		final ShardArrow arrow = new ShardArrow(level, from.x, from.y, from.z, new ItemStack(NestBlocks.SHARD_ARROW), null);
		arrow.shoot(0.0, -1.0, 0.0, 1.5F, 0.0F);
		level.addFreshEntity(arrow);
		for (int i = 0; i < 10 && !arrow.isRemoved(); i++) {
			arrow.tick();
		}
		check(helper, arrow.isRemoved(), "the arrow's gone");
		check(helper, level.getEntitiesOfClass(Shard.class, new AABB(from, from).inflate(5.0)).size() == ShardArrow.SHARDS, "five shards off the floor");
		helper.succeed();
	}

	@GameTest
	public void everyNestCraftIsThere(final GameTestHelper helper) {
		for (String name : new String[] {"shard_glass", "shard_glass_pane", "shard_arrow", "moss_trap", "sentry_eye"}) {
			check(helper, helper.getLevel().getServer().getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name)))
				.isPresent(), "the craft for %s", name);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 100, skyAccess = true)
	public void onlyAnOldNestBringsOutGentleCreatures(final GameTestHelper helper) {
		floor(helper, NestBlocks.BLOOM_MOSS);
		final ServerLevel level = helper.getLevel();
		final BlockPos heart = helper.absolutePos(new BlockPos(4, 1, 4));
		final AABB here = new AABB(heart).inflate(5.0);
		final java.util.function.IntSupplier gentle = () -> level.getEntitiesOfClass(Tumbler.class, here).size() + level.getEntitiesOfClass(Glimmer.class, here).size();
		final NaniteNest.Nest young = new NaniteNest.Nest(heart, 30, 3, 3, 0, -1), old = new NaniteNest.Nest(heart, 120, 3, 3, 0, -1);
		for (int i = 0; i < 60; i++) {
			NaniteNest.gentle(level, young);
		}
		check(helper, gentle.getAsInt() == 0, "a young nest brings out nothing gentle");
		for (int i = 0; i < 200; i++) {
			NaniteNest.gentle(level, old);
		}
		final int out = gentle.getAsInt();
		check(helper, out > 0, "an old one does");
		check(helper, out <= (level.isDarkOutside() ? 6 : 2), "and never too many (%s)", out);
		check(helper, NaniteNest.creatures(level, old).isEmpty(), "they're no part of the nest");
		helper.succeed();
	}

	@GameTest
	public void aGlimmerGoesInAJarAndOutAgain(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		final ServerLevel level = helper.getLevel();
		final BlockPos at = new BlockPos(4, 1, 4);
		final ServerPlayer player = survivor(helper, new BlockPos(2, 1, 2));
		final Glimmer glimmer = helper.spawn(NestMobs.GLIMMER, at);
		glimmer.setVariant(GlimmerJarBlock.Color.ROSE.ordinal());
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
		glimmer.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
		check(helper, glimmer.isRemoved(), "the glimmer's in the jar");
		ItemStack jar = ItemStack.EMPTY;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(NestBlocks.GLIMMER_JAR_ITEM)) {
				jar = stack;
			}
		}
		check(helper, ItemStack.isSameItemSameComponents(jar, GlimmerJarBlock.jar(GlimmerJarBlock.Color.ROSE)), "a jar of its own color: %s", jar);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.setBlock(at, NestBlocks.GLIMMER_JAR.defaultBlockState().setValue(GlimmerJarBlock.GLIMMER, GlimmerJarBlock.Color.GOLD));
		helper.useBlock(at, player);
		helper.assertBlockPresent(Blocks.AIR, at);
		final var out = level.getEntitiesOfClass(Glimmer.class, new AABB(helper.absolutePos(at)).inflate(1.0));
		check(helper, out.size() == 1 && out.getFirst().variant() == GlimmerJarBlock.Color.GOLD.ordinal(), "the gold one's out again");
		out.getFirst().discard();
		helper.succeed();
	}

	/** A tame Tumbler with a Cube Cache takes its owner's own litter home, and leaves what someone else dropped where it lies. */
	@GameTest(maxTicks = 400)
	public void aTumblerFetchesHomeButTakesNothingOfAnyoneElses(final GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		for (int i = 0; i < 8; i++) {
			for (int y = 1; y < 3; y++) {
				for (BlockPos wall : new BlockPos[] {new BlockPos(i, y, 0), new BlockPos(i, y, 7), new BlockPos(0, y, i), new BlockPos(7, y, i)}) {
					helper.setBlock(wall, Blocks.GLASS);
				}
			}
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos box = new BlockPos(2, 1, 2);
		helper.setBlock(box, NestBlocks.CUBE_CACHE);
		final ServerPlayer owner = survivor(helper, new BlockPos(1, 1, 5)), other = survivor(helper, new BlockPos(5, 1, 1));
		final Tumbler tumbler = helper.spawn(NestMobs.TUMBLER, new BlockPos(4, 1, 4));
		tumbler.tame(owner);
		tumbler.callHome(helper.absolutePos(box));
		final ItemEntity loose = drop(helper, new ItemStack(Items.COPPER_INGOT, 3), 5.5, 5.5), own = drop(helper, new ItemStack(Items.IRON_INGOT), 2.5, 5.5),
			theirs = drop(helper, new ItemStack(Items.DIAMOND), 4.5, 4.5);
		own.setThrower(owner);
		theirs.setThrower(other);
		helper.succeedWhen(() -> {
			final CubeCacheBlockEntity cache = (CubeCacheBlockEntity) level.getBlockEntity(helper.absolutePos(box));
			check(helper, cache.countItem(Items.COPPER_INGOT) == 3 && cache.countItem(Items.IRON_INGOT) == 1, "what was lying about is in the cache");
			check(helper, theirs.isAlive() && cache.countItem(Items.DIAMOND) == 0 && tumbler.getInventory().countItem(Items.DIAMOND) == 0,
				"what someone else threw down still lies there");
		});
	}

	private static ItemEntity drop(final GameTestHelper helper, final ItemStack stack, final double x, final double z) {
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.1, z));
		final ItemEntity item = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, stack, 0.0, 0.0, 0.0);
		helper.getLevel().addFreshEntity(item);
		return item;
	}
}
