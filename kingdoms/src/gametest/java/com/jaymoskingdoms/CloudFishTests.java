package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Powers' fish that swim in the open sky of the Aether, and a hook that hangs there for them. (Here, as only these tests' server has the Aether.) */
public final class CloudFishTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean clouds(final String name, final Class<?>[] types, final Object... args) {
		try {
			final Method m = Class.forName("com.jaymospowers.fishing.CloudFishing").getMethod(name, types);
			return (Boolean)m.invoke(null, args);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException("CloudFishing." + name, e);
		}
	}

	private static boolean sky(final Level level, final BlockPos at) {
		return clouds("sky", new Class<?>[] {Level.class, BlockPos.class}, level, at);
	}

	private static void force(final ServerLevel level, final BlockPos at, final boolean on) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
			}
		}
	}

	@GameTest(maxTicks = 1800)
	public void aHookHangsInTheSkyAndCloudFishSwimThere(final GameTestHelper helper) {
		final ServerLevel aether = helper.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "aether")));
		check(helper, aether != null, "there is no Aether");
		// high over anything the Aether has there
		final BlockPos at = new BlockPos(5000, aether.getMaxY() - 24, 5000);
		force(aether, at, true);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final Entity[] fish = {null};
		final FishingHook[] hook = {null};
		final Vec3[] from = {null};
		final int[] went = {0};
		helper.succeedWhen(() -> {
			check(helper, aether.isPositionEntityTicking(at), "the sky isn't going yet");
			if (fish[0] == null) {
				check(helper, sky(aether, at) && !sky(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)), "the Aether's air is their sea, the Overworld's isn't");
				for (int x = -1; x <= 1; x++) {
					for (int z = -1; z <= 1; z++) {
						aether.setBlockAndUpdate(at.offset(x, -1, z), Blocks.STONE.defaultBlockState());
					}
				}
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
				player.teleportTo(aether, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 0.0F, 0.0F, false);
				fish[0] = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.fromNamespaceAndPath("jaymospowers", "gale_char")).create(aether, EntitySpawnReason.EVENT);
				from[0] = new Vec3(at.getX() + 10.5, at.getY() - 6.0, at.getZ() + 0.5);
				fish[0].snapTo(from[0].x, from[0].y, from[0].z, 0.0F, 0.0F);
				aether.addFreshEntity(fish[0]);
				hook[0] = new FishingHook(player, aether, 0, 0);
				hook[0].setPos(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 6.5);
				hook[0].setDeltaMovement(Vec3.ZERO);
				aether.addFreshEntity(hook[0]);
			}
			went[0]++;
			check(helper, went[0] > 120, "waiting to see where they go");
			check(helper, fish[0].isAlive() && fish[0].isInWater() && Math.abs(fish[0].getY() - from[0].y) < 4.0, "a cloud fish swims at its height, not %s (from %s)",
				fish[0].position(), from[0]);
			check(helper, fish[0].position().subtract(from[0]).horizontalDistance() > 1.0, "and gets about: %s", fish[0].position());
			final double hangs = player.getY() - hook[0].getY();
			check(helper, !hook[0].isRemoved() && clouds("holds", new Class<?>[] {FishingHook.class}, hook[0]) && Math.abs(hangs - 9.0) < 1.0, "the hook hangs nine blocks under the angler, not %s (gone: %s)", hangs, hook[0].isRemoved());
			fish[0].discard();
			hook[0].discard();
			aether.getServer().getPlayerList().remove(player);
			force(aether, at, false);
		});
	}
}
