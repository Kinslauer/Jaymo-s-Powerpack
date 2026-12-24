package com.jaymoskingdoms;

import java.lang.reflect.Method;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Kitchen's snow play (Andy's split, 2026-12-24): anyone's ball stops at 2 blocks across, anyone's snow coats but never
 * freezes solid, and a big ball hurts and floors but never kills. Kitchen is reached by reflection, as Kingdoms does.
 */
public final class SnowPlayTests {
	private static final String SNOW = "com.jaymoskitchen.snow.";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Class<?> kitchen(final String name) throws ReflectiveOperationException {
		return Class.forName(SNOW + name);
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest
	public void anyonesBallStopsAtTwoBlocks(final GameTestHelper helper) throws ReflectiveOperationException {
		final Class<?> kind = kitchen("entity.BigSnowballEntity");
		final Object ball = kind.getConstructor(Level.class, double.class, double.class, double.class).newInstance(helper.getLevel(), 0.0, 0.0, 0.0);
		final Method set = kind.getMethod("setSize", float.class), get = kind.getMethod("getSize");
		set.invoke(ball, 5.0F);
		check(helper, (float) get.invoke(ball) == 2.0F, "anyone's ball stops at 2 blocks (got %s)", get.invoke(ball));
		kind.getMethod("raiseSizeCap", float.class).invoke(ball, 5.0F);
		set.invoke(ball, 5.0F);
		check(helper, (float) get.invoke(ball) == 5.0F, "a Cryo's grows past it (got %s)", get.invoke(ball));
		helper.succeed();
	}

	@GameTest
	public void anyonesSnowCoatsButNeverFreezes(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		final Class<?> frost = kitchen("util.SnowFrost");
		final Method hit = frost.getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
		for (int i = 0; i < 40; i++) {
			hit.invoke(null, helper.getLevel(), husk, 2.0F, false, null);
		}
		final float points = (float) frost.getMethod("points", LivingEntity.class).invoke(null, husk);
		check(helper, points > 0.0F && points < 6.0F, "the snow builds up but stops short of ice (got %s)", points);
		check(helper, !(boolean) frost.getMethod("isFrozen", LivingEntity.class).invoke(null, husk), "never frozen solid");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aBigBallHurtsButNeverKills(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(4, 1, 6));
		husk.setHealth(6.0F);
		final Player thrower = helper.makeMockPlayer(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 2.0));
		thrower.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		thrower.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, husk.position().add(0.0, 1.0, 0.0));
		kitchen("entity.BigSnowballEntity").getMethod("spawnThrown", ServerLevel.class, Player.class, float.class, float.class, boolean.class)
			.invoke(null, helper.getLevel(), thrower, 2.0F, 1.0F, true);
		helper.succeedWhen(() -> {
			check(helper, husk.isAlive(), "a snowball killed it");
			check(helper, husk.getHealth() < 6.0F, "the ball hurts (still %s)", husk.getHealth());
			check(helper, husk.getHealth() >= 1.0F, "and leaves half a heart (got %s)", husk.getHealth());
		});
	}
}
