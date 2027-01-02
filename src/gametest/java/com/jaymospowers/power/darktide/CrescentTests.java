package com.jaymospowers.power.darktide;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Crescent's windup and its wave ({@link DarktideCrescent}). */
public final class CrescentTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** At one end of a floor, looking down it, the blade of dark water in hand. */
	private static ServerPlayer user(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "darktide", ItemStack.EMPTY);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 0.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		DarktideBlade.draw(player, DarktidePower.live(player));
		check(helper, DarktideWeapons.kit(player) == DarktideWeapons.Kit.KATANA, "the blade's in hand: %s", player.getMainHandItem());
		DarktidePower.live(player).flow = 80.0F;
		return player;
	}

	private static Zombie man(GameTestHelper helper, double z) {
		// (a husk: the sun does nothing to it)
		Zombie man = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, z));
		man.setBaby(false);
		man.setNoAi(true);
		return man;
	}

	/** A tap waits its half second and reaches four blocks; held, the same cut reaches past it. */
	@GameTest(maxTicks = 120)
	public void heldItReachesFurther(GameTestHelper helper) {
		ServerPlayer player = user(helper);
		Zombie near = man(helper, 3.0), far = man(helper, 7.5);
		float whole = near.getHealth();
		DarktideCrescent.key(player, true);
		DarktideCrescent.key(player, false);
		helper.runAfterDelay(5, () -> check(helper, near.getHealth() == whole && DarktidePower.live(player).crescent != null, "still drawing back"));
		helper.runAfterDelay(20, () -> {
			check(helper, near.getHealth() < whole, "a tap cuts what's near: %s", near.getHealth());
			check(helper, far.getHealth() == whole, "and not what's seven off: %s", far.getHealth());
			near.discard();
			DarktidePower.clearCooldowns(player);
			DarktidePower.live(player).flow = 80.0F;
			DarktideCrescent.key(player, true);
			helper.runAfterDelay(45, () -> {
				check(helper, DarktidePower.live(player).crescent == null, "full, it goes by itself");
				check(helper, far.getHealth() < whole, "and reaches them: %s", far.getHealth());
				PowerFightTests.gone(helper, player);
				helper.succeed();
			});
		});
	}

	/** A scratch doesn't stop it, a heavy blow does: each a share of the health they have, since an unfed player has less (Kitchen). */
	@GameTest(maxTicks = 60)
	public void onlyAHeavyBlowStopsIt(GameTestHelper helper) {
		ServerPlayer player = user(helper);
		DarktideCrescent.key(player, true);
		helper.runAfterDelay(4, () -> {
			var source = helper.getLevel().damageSources().generic();
			float scratch = player.getMaxHealth() * DarktideCrescent.HEAVY_SHARE * 0.5F, heavy = player.getMaxHealth() * DarktideCrescent.HEAVY_SHARE * 1.5F;
			DarktideGuard.afterDamage(player, source, scratch, scratch, false);
			check(helper, DarktidePower.live(player).crescent != null, "a scratch doesn't stop it");
			DarktideGuard.afterDamage(player, source, heavy, heavy, false);
			check(helper, DarktidePower.live(player).crescent == null, "a heavy blow does");
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}
}
