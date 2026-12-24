package com.jaymoskingdoms;

import java.lang.reflect.Method;

import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * freezes solid, and a big ball hurts and floors but never kills. Cryokinesis' snow freezes solid and packs a Flash Freeze
 * shell thicker, never hurting. Kitchen is reached by reflection, as Kingdoms does.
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

	/** Someone with Cryokinesis, whose snow freezes people solid. */
	private static ServerPlayer cryo(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		player.teleportTo(at.x, at.y, at.z);
		@SuppressWarnings("unchecked")
		final AttachmentType<Identifier> power = (AttachmentType<Identifier>) Class.forName("com.jaymospowers.core.Powers").getField("POWER").get(null);
		player.setAttached(power, Identifier.fromNamespaceAndPath("jaymospowers", "cryo"));
		return player;
	}

	@GameTest(maxTicks = 320)
	public void cryosSnowFreezesSolidAndNeverHurts(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		final float whole = husk.getHealth();
		final Player thrower = cryo(helper);
		final Class<?> frost = kitchen("util.SnowFrost"), hooks = kitchen("SnowHooks");
		final Method hit = hooks.getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
		final Method solid = hooks.getMethod("frozen", LivingEntity.class);
		for (int i = 0; i < 40 && !(boolean) solid.invoke(null, husk); i++) {
			hit.invoke(null, helper.getLevel(), husk, 0.4F, false, thrower);
		}
		check(helper, (boolean) solid.invoke(null, husk), "Cryo's snow freezes solid (points %s)",
			frost.getMethod("points", LivingEntity.class).invoke(null, husk));
		// it breaks out by itself (ten cracks, one every 15 ticks), unharmed, and stays out
		helper.runAfterDelay(100, () -> check(helper, husk.getHealth() == whole, "the ice hurt it: %s of %s", husk.getHealth(), whole));
		helper.runAfterDelay(300, () -> {
			try {
				check(helper, !(boolean) solid.invoke(null, husk), "it got out");
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException(e.toString());
			}
			check(helper, husk.getHealth() == whole, "the cold hurt it: %s of %s", husk.getHealth(), whole);
			thrower.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 160)
	public void snowPacksACryosShell(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
		final ServerPlayer caster = cryo(helper);
		final Class<?> freeze = Class.forName("com.jaymospowers.power.cryo.CryoFlashFreeze");
		final Method encase = freeze.getDeclaredMethod("encase", ServerPlayer.class, LivingEntity.class, int.class);
		encase.setAccessible(true);
		encase.invoke(null, caster, husk, 40);
		// Frostbite shows on it as ice
		@SuppressWarnings("unchecked")
		final AttachmentType<Integer> ice = (AttachmentType<Integer>) kitchen("SnowHooks").getField("ICE").get(null);
		check(helper, husk.getAttachedOrElse(ice, 0) == 2, "two stacks show as ice (got %s)", husk.getAttachedOrElse(ice, 0));
		final Method burst = kitchen("util.SnowFrost").getMethod("impactAt", ServerLevel.class, Vec3.class, int.class, LivingEntity.class);
		final Method jailed = freeze.getMethod("jailed", LivingEntity.class);
		for (int i = 0; i < 20; i++) {
			burst.invoke(null, helper.getLevel(), husk.position().add(0.0, 1.0, 1.2), 1, null);
		}
		helper.runAfterDelay(65, () -> check(helper, jail(helper, jailed, husk), "packed, the shell outlasts its two seconds"));
		helper.runAfterDelay(110, () -> {
			check(helper, !jail(helper, jailed, husk), "but holds no more than twice as long");
			caster.discard();
			helper.succeed();
		});
	}

	private static boolean jail(final GameTestHelper helper, final Method jailed, final LivingEntity who) {
		try {
			return (boolean) jailed.invoke(null, who);
		} catch (final ReflectiveOperationException e) {
			throw helper.assertionException(e.toString());
		}
	}
}
