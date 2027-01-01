package com.jaymospowers.power.web.reef;

import com.jaymospowers.power.web.GreatDrake;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.web.Taken;
import com.jaymospowers.power.web.WebInhabit;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Who and what lives on the Black Reef: the lost, who can be beaten free and never killed, and the great drake that comes for lamps. */
public final class ReefLifeTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.BLACKSTONE);
			}
		}
	}

	/** By themselves: anything fighting in the next test over could beat them free first. */
	@GameTest(environment = "jaymospowers-test:the_lost", maxTicks = 100)
	public void theLostAreBeatenFreeAndNeverKilled(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob lost = ReefWorld.spawnLost(level, helper.absolutePos(new BlockPos(3, 2, 3)));
		check(helper, lost != null && Taken.is(lost) && WebInhabit.isHost(lost), "somebody lost should be wearing the black");
		check(helper, ReefWorld.lives(lost) && ReefWorld.belongs(lost), "and be the Reef's");
		final List<Mob> freed = new ArrayList<>();
		Taken.FREED.add((mob, by) -> freed.add(mob));
		helper.runAfterDelay(25, () -> {
			check(helper, lost.isAlive() && WebInhabit.isHost(lost), "the black shouldn't waste them (health %s, at %s, removed %s, hurt by %s)", lost.getHealth(), lost.position(), lost.getRemovalReason(), lost.getLastDamageSource());
			lost.hurtServer(level, level.damageSources().generic(), 1000.0F);
			check(helper, lost.isAlive() && !Taken.is(lost) && !WebInhabit.isHost(lost) && lost.getHealth() > 1.0F, "beaten down, they should stand up free, not die (health %s)", lost.getHealth());
			check(helper, freed.contains(lost) && lost.hasAttached(Taken.GOES), "and be waiting to go home");
			lost.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void takenAtHomeStayWhenFreed(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob one = ReefWorld.spawnLost(level, helper.absolutePos(new BlockPos(3, 2, 3)));
		one.setAttached(Taken.TAKEN, Taken.HOME);
		Taken.free(level, one, null);
		check(helper, !Taken.is(one) && !one.hasAttached(Taken.GOES) && one.isAlive(), "somebody freed at home stays where they are");
		one.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void theGreatDrakeFliesAndCarries(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 60, 3)));
		final GreatDrake drake = ReefWorld.spawnGreat(level, at);
		check(helper, drake != null, "it should come");
		// (another test's player far off would have it despawn)
		drake.setPersistenceRequired();
		helper.runAfterDelay(30, () -> {
			check(helper, drake.isAlive() && drake.getY() > at.y - 20.0, "it should fly, not fall (from %s to %s, %s)", at.y, drake.getY(), drake.getRemovalReason());
			drake.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void lampsMakeAGlare(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
		level.setBlockAndUpdate(at, Blocks.GLOWSTONE.defaultBlockState());
		final var chunk = level.getChunkAt(at);
		chunk.setAttached(ReefHunger.LAID, List.of(new ReefHunger.Morsel(at, Long.MAX_VALUE)));
		check(helper, ReefHunger.laidAt(level, at) && ReefHunger.glare(level, at.above(3)) == 15, "one lamp should make its own light: %s", ReefHunger.glare(level, at.above(3)));
		chunk.removeAttached(ReefHunger.LAID);
		check(helper, ReefHunger.glare(level, at.above(3)) == 0, "and light nobody laid shouldn't count");
		level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		helper.succeed();
	}
}
