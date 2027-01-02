package com.jaymospowers.power.darktide;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A shade is hard to notice, a blow gives it away, and out of sight it's lost. */
public final class UnseenTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... with) {
		helper.assertTrue(ok, String.format(what, with));
	}

	@GameTest(maxTicks = 160)
	public void aShadeSlipsBy(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "darktide", ItemStack.EMPTY);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 1.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		Zombie man = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 6.5));
		man.setNoAi(true);
		man.setBaby(false);
		double follow = man.getAttributeValue(Attributes.FOLLOW_RANGE), plain = player.getVisibilityPercent(helper.getLevel(), man);
		DarktideShade.setShade(player, DarktidePower.nextNightfall(player.level().getOverworldClockTime()));
		boolean night = DarktideFlow.night(player.level()) || DarktideFlow.dark(player.level(), player.blockPosition().above());
		double reach = (night ? DarktideUnseen.DARK_RANGE : follow * DarktideUnseen.LIGHT_SHARE) / follow;
		check(helper, Math.abs(player.getVisibilityPercent(helper.getLevel(), man) - plain * reach) < 1.0E-3, "a shade's seen from less far: %s, plain %s, reach %s, night %s, follow %s", player.getVisibilityPercent(helper.getLevel(), man), plain, reach, night, follow + " veil " + DarktidePower.veilRange(player, follow) + " shade " + DarktideShade.shade(player) + " shown " + DarktideUnseen.shown(player));
		DarktideMoves.hit(player, man, 1.0F);
		check(helper, DarktideUnseen.shown(player) && player.getVisibilityPercent(helper.getLevel(), man) >= plain - 1.0E-3, "a blow gives it away");
		man.setTarget(player);
		for (int x = 0; x < 8; x++) {
			for (int y = 1; y < 5; y++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		helper.runAfterDelay(20, () -> {
			DarktideUnseen.tick(player);
			check(helper, man.getTarget() == player, "a second behind a wall, it's still after them");
		});
		helper.onEachTick(() -> {
			player.tickCount = 0;
			if (player.getAttached(DarktideState.SHADE) != null) {
				DarktideUnseen.tick(player);
			}
		});
		helper.runAfterDelay(60, () -> {
			check(helper, man.getTarget() == null, "three, and it's lost them: a shade %s, seen %s", DarktideShade.shade(player), man.hasLineOfSight(player));
			check(helper, !DarktideUnseen.shown(player), "so they're unseen again");
			DarktideShade.setShade(player, 0L);
			man.discard();
			helper.succeed();
		});
	}
}
