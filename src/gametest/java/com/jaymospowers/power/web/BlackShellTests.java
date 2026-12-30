package com.jaymospowers.power.web;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The black over our own sky: how it shuts and opens, his champion, and his drakes going home. */
public final class BlackShellTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}

	/** (All in one tick, and put back: the other tests run under the same sky.) */
	@GameTest
	public void theSkyShutsInThreeDays(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerLevel home = server.overworld();
		try {
			check(helper, BlackShell.over(server) == 0.0F && !BlackShell.stunts(home) && "shut".equals(BlackShell.stands(server)), "there should be nothing over it to begin with");
			BlackShell.open(server, BlackShell.AFTER);
			check(helper, "open".equals(BlackShell.stands(server)) && !BlackShell.here(server), "with the cage open he should be on his way");
			BlackShell.comes(server);
			check(helper, BlackShell.here(server) && BlackShell.over(server) < 0.1F && !BlackShell.stunts(home), "it should only be beginning");
			home.setAttached(BlackShell.SINCE, home.getGameTime() - BlackShell.CLOSES);
			check(helper, BlackShell.over(server) == 1.0F && BlackShell.stunts(home), "in three days it should all be shut, and nothing grow");
			BlackShell.beaten(home);
			check(helper, !BlackShell.here(server) && BlackShell.over(server) == 0.0F && "back".equals(BlackShell.stands(server)), "beating him out here should tear it open");
		} finally {
			home.removeAttached(BlackShell.SINCE);
			home.removeAttached(BlackShell.COMES);
			home.removeAttached(BlackShell.OPENED);
		}
		helper.succeed();
	}

	@GameTest
	public void hisChampionIsBeatenFree(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob one = helper.spawn(EntityTypes.VILLAGER, new BlockPos(3, 2, 3));
		final double before = one.getMaxHealth();
		check(helper, ShellNights.takeable(one), "a villager can be taken");
		ShellNights.crown(level, one);
		check(helper, Taken.is(one) && one.getMaxHealth() > before + 30.0 && ShellNights.championNow(level.getServer()) == one, "and made his champion, a good deal stronger (%s)", one.getMaxHealth());
		check(helper, !ShellNights.takeable(one), "nobody's taken twice");
		one.hurtServer(level, level.damageSources().generic(), 10000.0F);
		check(helper, one.isAlive() && !Taken.is(one) && one.getMaxHealth() < before + 30.0, "beaten down, they should be themselves again (%s)", one.getMaxHealth());
		check(helper, ShellNights.championNow(level.getServer()) == null, "and nobody's champion");
		one.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void thePaleBurstFreesWhomHeTook(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob one = helper.spawn(EntityTypes.VILLAGER, new BlockPos(5, 2, 3));
		Taken.take(level, one, Taken.HOME);
		check(helper, Taken.is(one) && WebInhabit.isHost(one), "he should have them to begin with");
		final float health = one.getHealth();
		final UUID id = UUID.randomUUID();
		final ServerPlayer white = FakePlayer.get(level, new GameProfile(id, "pale" + id.toString().substring(0, 8)));
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
		white.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		WebSymbiote.set(white, new WebSymbioteState(true, 100, 0, 0, 0, 0, 50, WebSymbioteStrain.WHITE.id()));
		WebSymbioteCleanse.burst(white);
		check(helper, one.isAlive() && !Taken.is(one) && !WebInhabit.isHost(one), "the burst should take the black off them and his hold with it");
		check(helper, one.getHealth() >= Math.min(health, one.getMaxHealth()), "and not hurt them (from %s to %s)", health, one.getHealth());
		helper.runAfterDelay(40, () -> {
			check(helper, one.isAlive() && !Taken.is(one) && !WebInhabit.isHost(one) && one.getTarget() == null, "and they should stay free, fighting nobody");
			one.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void aRaiderGoesHome(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 30, 3)));
		final ReefDrake drake = ReefWorld.DRAKE.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
		check(helper, drake != null, "there should be a drake");
		drake.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		// (another test's player far off would have it despawn)
		drake.setPersistenceRequired();
		drake.setAttached(ShellNights.GOES, level.getGameTime());
		level.addFreshEntity(drake);
		helper.runAfterDelay(40, () -> check(helper, drake.getY() > at.y + 5.0, "its night over, it should be climbing (%s)", drake.getY() - at.y));
		helper.runAfterDelay(150, () -> {
			check(helper, drake.isRemoved(), "and gone");
			helper.succeed();
		});
	}
}
