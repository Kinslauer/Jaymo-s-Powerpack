package com.jaymospowers.power.web;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Reef King's plate, his ride, and what he tears off you coming back. */
public final class ReefKingTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Mob king(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.BLACKSTONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
		check(helper, ReefKing.rise(level, at), "he should rise");
		return level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at).inflate(4.0), ReefKing::is).getFirst();
	}

	@GameTest(maxTicks = 200)
	public void aLoudNoiseCracksHisPlate(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob king = king(helper);
		helper.runAfterDelay(45, () -> {
			check(helper, king.isAlive() && king.hasEffect(MobEffects.RESISTANCE), "he should be plated");
			final float whole = king.getHealth();
			king.hurtServer(level, level.damageSources().generic(), 20.0F);
			final float slid = whole - king.getHealth();
			WebSymbiote.noise(level, king.position().add(3.0, 0.0, 0.0), 12.0);
			check(helper, !king.hasEffect(MobEffects.RESISTANCE), "a loud noise near him should crack it");
			king.damageCooldownTime = 0;
			final float then = king.getHealth();
			king.hurtServer(level, level.damageSources().generic(), 20.0F);
			check(helper, then - king.getHealth() > slid * 2.0F, "and the same blow should do far more: %s, then %s", slid, then - king.getHealth());
			king.discard();
			helper.succeed();
		});
	}

	/** (By itself: he takes whichever great drake is about, and there's another in ReefLifeTests.) */
	@GameTest(environment = "jaymospowers-test:one_great_drake", maxTicks = 200)
	public void heRidesTheGreatDrakeAndComesOffIt(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob king = king(helper);
		final KingRide ride = new KingRide();
		final Vec3 throne = king.position();
		check(helper, ride.mount(level, king, throne) && king.getVehicle() instanceof GreatDrake, "he should be up on it");
		final GreatDrake drake = (GreatDrake) king.getVehicle();
		check(helper, ride.tick(level, king, throne) && drake.state() == GreatDrake.RIDDEN, "and it should be doing as he says");
		ride.hurt = 1000.0F;
		check(helper, !ride.tick(level, king, throne) && king.getVehicle() == null && king.position().distanceTo(throne) < 14.0, "hurt enough, he should come off near his throne");
		drake.discard();
		king.discard();
		helper.succeed();
	}

	@GameTest
	public void whatHeTearsOffComesBack(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "torn"));
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3))));
		WebSymbiote.bond(player, player.position(), WebSymbioteStrain.RED);
		final WebSymbioteState had = WebSymbiote.state(player);
		final WebSymbioteState deep = new WebSymbioteState(true, had.satiety(), 0, 0, had.flags(), had.hints(), 77, had.strain());
		player.setAttached(ReefKing.HELD, deep);
		WebSymbiote.set(player, WebSymbioteState.NONE);
		ReefKing.giveBack(player);
		check(helper, WebSymbiote.isBonded(player) && WebSymbiote.state(player).bond() == 77 && WebSymbioteStrains.of(player) == WebSymbioteStrain.RED && !player.hasAttached(ReefKing.HELD),
			"it should be the same one, as close as it was: %s", WebSymbiote.state(player));
		WebSymbiote.set(player, WebSymbioteState.NONE);
		helper.succeed();
	}
}
