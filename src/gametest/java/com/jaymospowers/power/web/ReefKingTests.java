package com.jaymospowers.power.web;

import com.jaymospowers.baubles.WornTotems;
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

	/** By itself: it fights whatever is near, and so might the other tests' people it. */
	@GameTest(environment = "jaymospowers-test:reef_shadow", maxTicks = 200)
	public void aShadowOfHimIsAThirdOfHim(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.BLACKSTONE);
			}
		}
		final Mob shadow = ShellShadow.rise(level, helper.absolutePos(new BlockPos(3, 2, 3)), ReefKing.SLAM, ShellShadow.STRENGTH);
		check(helper, shadow != null && ReefKing.is(shadow) && ShellShadow.is(shadow), "it should rise");
		check(helper, Math.abs(shadow.getMaxHealth() - ReefKing.HEALTH / 3.0) < 2.0, "with a third of his health: %s", shadow.getMaxHealth());
		helper.runAfterDelay(45, () -> {
			check(helper, shadow.isAlive(), "it should still be up: %s, hurt by %s", shadow.getHealth(), shadow.getLastDamageSource());
			check(helper, !shadow.hasEffect(MobEffects.RESISTANCE), "and no plate: %s at %s health", shadow.getEffect(MobEffects.RESISTANCE), shadow.getHealth());
			shadow.hurtServer(level, level.damageSources().generic(), 10000.0F);
		});
		helper.runAfterDelay(55, () -> {
			check(helper, shadow.isRemoved(), "beaten, it should be gone, and not lie there");
			helper.succeed();
		});
	}

	/** An illager may be carrying a totem, rolled as it comes into the world: a body for him is settled before that, and has none. */
	@GameTest
	public void hisBodyCarriesNoTotem(final GameTestHelper helper) {
		final Mob body = ReefKing.body(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 2.0, 3.5)), 0.0F);
		check(helper, body != null && Boolean.FALSE.equals(body.getAttached(WornTotems.CARRIED)), "no totem, and none to be rolled for");
		helper.succeed();
	}

	@GameTest
	public void backingOffHoldsItAndStandingStillLosesIt(final GameTestHelper helper) {
		check(helper, KingTug.moved(0.5F, 0.0) < 0.5F, "left alone it should slide to him");
		check(helper, KingTug.moved(0.5F, 0.2) > 0.5F, "backing away should pull it your way");
		check(helper, KingTug.moved(0.5F, -0.2) < 0.5F, "and going towards him shouldn't");
		helper.succeed();
	}

	@GameTest
	public void theBladeWakesOnlyAtHalfAHeart(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "blade"));
		player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3))));
		final net.minecraft.world.item.ItemStack blade = new net.minecraft.world.item.ItemStack(ReefWorld.LIVING_BLADE);
		player.setHealth(4.0F);
		LivingBlade.drinks(player, blade);
		check(helper, player.getHealth() < 4.0F && !blade.getOrDefault(LivingBlade.AWAKE, false), "it should drink, and sleep on: %s", player.getHealth());
		for (int i = 0; i < 4; i++) {
			LivingBlade.drinks(player, blade);
		}
		check(helper, player.isAlive() && player.getHealth() >= LivingBlade.LEAVES, "it should never take the last of it: %s", player.getHealth());
		check(helper, blade.getOrDefault(LivingBlade.AWAKE, false), "and then it should be awake");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void lightningBringsADrakeDown(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 20, 3)));
		final ReefDrake drake = ReefWorld.DRAKE.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
		check(helper, drake != null, "there should be a drake");
		drake.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		drake.setPersistenceRequired();
		level.addFreshEntity(drake);
		for (int i = 0; i < ReefDrake.SHOCKS; i++) {
			final int shock = i;
			helper.runAfterDelay(5 + i * 12, () -> {
				check(helper, drake.state() != ReefDrake.CRASH, "it should keep flying till the last of them (%s)", shock);
				drake.damageCooldownTime = 0;
				drake.hurtServer(level, level.damageSources().lightningBolt(), 1.0F);
			});
		}
		helper.runAfterDelay(8 + ReefDrake.SHOCKS * 12, () -> {
			check(helper, drake.state() == ReefDrake.CRASH, "and then its wings should lock");
			drake.discard();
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

	@GameTest
	public void theWhiteOneHeTurnsHealsNobody(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
		final FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "turned"));
		player.setPos(at);
		WebSymbiote.set(player, new WebSymbioteState(true, 100, 0, 0, 0, 0, 50, WebSymbioteStrain.WHITE.id()));
		check(helper, WebSymbioteStrains.mends(player) && WebSymbioteCleanse.available(player), "it should mend and burst to begin with");
		final Mob king = ReefKing.body(level, at.add(2.0, 0.0, 0.0), 0.0F);
		ReefKing.rip(level, king, player);
		check(helper, KingsWhite.is(player) && WebSymbiote.isBonded(player) && !player.hasAttached(ReefKing.HELD), "he should turn it, not tear it off");
		check(helper, !WebSymbioteStrains.mends(player) && !WebSymbioteCleanse.available(player), "turned, it shouldn't mend or burst");
		final Mob hurt = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(5, 2, 5));
		hurt.setHealth(2.0F);
		WebSymbioteStrains.mend(level, player, hurt, 4.0F);
		check(helper, hurt.getHealth() == 2.0F, "nor should a shot already in the air (%s)", hurt.getHealth());
		KingsWhite.loose(player);
		check(helper, !KingsWhite.is(player) && WebSymbioteStrains.mends(player) && WebSymbioteCleanse.available(player), "with him down it should be itself again");
		WebSymbioteStrains.mend(level, player, hurt, 4.0F);
		check(helper, hurt.getHealth() == 6.0F, "and mend again (%s)", hurt.getHealth());
		WebSymbiote.set(player, WebSymbioteState.NONE);
		hurt.discard();
		helper.succeed();
	}

	@GameTest
	public void townsfolkInTheWhiteCanBeTaken(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob one = helper.spawn(net.minecraft.world.entity.EntityTypes.VILLAGER, new BlockPos(3, 2, 3));
		WebInhabit.inhabit(level, one, WebSymbioteStrain.WHITE);
		check(helper, ShellNights.takeable(one) && !KingsWhite.is(one), "somebody a white one is on can be taken");
		Taken.take(level, one, Taken.HOME);
		check(helper, KingsWhite.is(one) && WebInhabit.fierce(one) && !ShellNights.takeable(one), "and it should stay white, and be his");
		final FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "washer"));
		player.setPos(one.position());
		WebSymbiote.set(player, new WebSymbioteState(true, 100, 0, 0, 0, 0, 50, WebSymbioteStrain.WHITE.id()));
		WebSymbioteCleanse.burst(player);
		check(helper, one.isAlive() && !Taken.is(one) && !WebInhabit.isHost(one), "another white one's burst should free them");
		final var loose = level.getEntitiesOfClass(WebSymbioteBlob.class, one.getBoundingBox().inflate(3.0));
		check(helper, !loose.isEmpty() && WebSymbioteStrains.of(loose.getFirst()) == WebSymbioteStrain.WHITE, "and the white one should come away as itself");
		loose.forEach(net.minecraft.world.entity.Entity::discard);
		WebSymbiote.set(player, WebSymbioteState.NONE);
		one.discard();
		helper.succeed();
	}
}
