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

	/** (All in one tick, and put back; and on its own, since breaking the sky lets go of everybody the other tests have had him take.) */
	@GameTest(environment = "jaymospowers-test:black_shell")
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

	@GameTest
	public void aNewThingComesBeforeAnOldOne(final GameTestHelper helper) {
		final java.util.List<String> can = java.util.List.of("a", "b", "c", "d");
		for (int seed = 0; seed < 20; seed++) {
			final java.util.List<String> order = ShellThings.order(can, java.util.List.of("c", "gone", "a"), new java.util.Random(seed));
			check(helper, order.size() == 4 && java.util.Set.of("b", "d").equals(java.util.Set.copyOf(order.subList(0, 2))), "what hasn't come yet should go first (%s)", order);
			check(helper, "c".equals(order.get(2)) && "a".equals(order.get(3)), "then whatever was longest ago (%s)", order);
		}
		check(helper, ShellThings.ids().contains("beasts"), "his beasts should be one of them");
		helper.succeed();
	}

	@GameTest
	public void aTakenPetIsStillYours(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final net.minecraft.world.entity.animal.wolf.Wolf dog = helper.spawn(EntityTypes.WOLF, new BlockPos(3, 2, 3));
		final UUID id = UUID.randomUUID();
		final ServerPlayer owner = FakePlayer.get(level, new GameProfile(id, "dog" + id.toString().substring(0, 8)));
		dog.tame(owner);
		dog.setOrderedToSit(true);
		final double before = dog.getMaxHealth();
		check(helper, ShellBeasts.takeable(dog) && !ShellNights.takeable(dog), "he takes a dog for an animal, not for a person");
		Taken.take(level, dog, Taken.HOME);
		check(helper, Taken.is(dog) && WebInhabit.isHost(dog) && !dog.isOrderedToSit(), "it should be his, and on its feet");
		check(helper, !ShellBeasts.takeable(dog), "and not taken twice");
		dog.hurtServer(level, level.damageSources().generic(), 10000.0F);
		check(helper, dog.isAlive() && !Taken.is(dog) && !WebInhabit.isHost(dog), "beaten down it should be free, not dead");
		check(helper, dog.isTame() && dog.isOwnedBy(owner), "and still its owner's");
		check(helper, Math.abs(dog.getMaxHealth() - before) < 0.01, "with none of his strength left in it (%s, was %s)", dog.getMaxHealth(), before);
		dog.discard();
		helper.succeed();
	}

	@GameTest
	public void theHoleIsOpenInItsMiddleAndShutsAtNight(final GameTestHelper helper) {
		final ShellHoles.Hole hole = new ShellHoles.Hole(100, -40, ShellHoles.REACH, 1000L, 9000L);
		check(helper, hole.open(100.0, -40.0, 1000.0) == 0.0F && hole.open(100.0, -40.0, 1500.0) == 1.0F, "it should open, and not all at once");
		check(helper, hole.open(100.0 + ShellHoles.REACH - 2.0, -40.0, 1500.0) == 1.0F && hole.open(100.0 + ShellHoles.REACH + 40.0, -40.0, 1500.0) == 0.0F, "over the town and no farther");
		check(helper, hole.open(100.0, -40.0, 8950.0) < 1.0F && hole.open(100.0, -40.0, 9000.0) == 0.0F, "and be shut at night");
		helper.succeed();
	}

	@GameTest
	public void aBellAndLightningFreeWhomHeTook(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final Mob one = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 2, 2)), other = helper.spawn(EntityTypes.VILLAGER, new BlockPos(5, 2, 5));
		Taken.take(level, one, Taken.HOME);
		check(helper, Taken.rung(level, one.position()) == 1 && one.isAlive() && !Taken.is(one), "a bell by them should free them");
		Taken.take(level, other, Taken.HOME);
		final float health = other.getHealth();
		other.hurtServer(level, level.damageSources().lightningBolt(), 5.0F);
		check(helper, other.isAlive() && !Taken.is(other) && !WebInhabit.isHost(other), "and so should lightning");
		check(helper, other.getHealth() >= Math.min(health, other.getMaxHealth()) - 0.01F, "without hurting them (%s, was %s)", other.getHealth(), health);
		check(helper, Taken.weakens(level.getServer()) > 0.0 && Taken.weakens(level.getServer()) <= 0.3, "and he should be the weaker for it (%s)", Taken.weakens(level.getServer()));
		one.discard();
		other.discard();
		helper.succeed();
	}

	@GameTest
	public void aBigFireDrawsHisDrakes(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
		final net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkAt(at);
		final int before = ShellLight.light(level, chunk);
		for (int x = 1; x < 5; x++) {
			for (int z = 1; z < 5; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.NETHERRACK);
				helper.setBlock(new BlockPos(x, 2, z), Blocks.CAMPFIRE);
			}
		}
		int after = 0;
		for (int x = 0; x < 2; x++) {
			for (int z = 0; z < 2; z++) {
				after = Math.max(after, ShellLight.light(level, level.getChunkAt(helper.absolutePos(new BlockPos(1 + x * 3, 2, 1 + z * 3)))));
			}
		}
		check(helper, after >= ShellLight.WORTH && after > before, "a big fire should be worth coming down for (%s, was %s)", after, before);
		check(helper, ShellLight.brightest(level, Vec3.atCenterOf(at), 16) != null, "and be found");
		helper.succeed();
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

	/** Somebody in a cocoon stays there, and is free the moment it's cut open. */
	@GameTest(maxTicks = 60)
	public void aCocoonHoldsUntilItsCut(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos foot = helper.absolutePos(new BlockPos(3, 2, 3));
		final net.minecraft.world.entity.Mob body = net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
		check(helper, body != null, "there should be a villager");
		body.snapTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(body);
		ShellNest.hold(level, body, foot, net.minecraft.core.Direction.SOUTH);
		helper.runAfterDelay(20, () -> {
			check(helper, Taken.is(body) && body.hasAttached(ShellNest.HELD) && body.isNoAi(), "they should still be held");
			level.destroyBlock(foot, false);
		});
		helper.runAfterDelay(30, () -> {
			check(helper, body.isAlive() && !Taken.is(body) && !body.isNoAi() && !body.hasAttached(ShellNest.HELD), "and then they should be free");
			check(helper, !level.getBlockState(foot.above()).is(ReefCocoon.COCOON), "with none of it left standing");
			body.discard();
			helper.succeed();
		});
	}
}
