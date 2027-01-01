package com.jaymospowers.power.web;

import com.jaymospowers.fight.AirFight;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The web's mid-air pulls ({@link WebLead}) on mobs standing, limp in Kitchen's ragdoll, and held. */
public final class WebHaulTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Hangs in the air where it's put (nothing ticks it), looking along +z. */
	private static ServerPlayer slinger(final GameTestHelper helper, final Vec3 at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "web" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 pos = helper.absoluteVec(at);
		player.snapTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.setYHeadRot(0.0F);
		player.setOnGround(false);
		return player;
	}

	private static Zombie zombie(final GameTestHelper helper, final Vec3 at) {
		final Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, at, EntitySpawnReason.MOB_SUMMONED);
		zombie.setBaby(false);
		// (out of the sun: one alight burns any web off it)
		zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
		if (zombie.getVehicle() != null) {
			// (now and then one spawns riding a chicken)
			zombie.getVehicle().discard();
			zombie.stopRiding();
		}
		return zombie;
	}

	@GameTest(maxTicks = 60)
	public void aLimpFoeIsHauledToYouNotPastYou(final GameTestHelper helper) {
		final ServerPlayer player = slinger(helper, new Vec3(4.5, 4.0, 3.5));
		final Zombie target = zombie(helper, new Vec3(4.5, 4.0, 7.5));
		check(helper, KitchenCompat.throwLimp(target, 0.0, 0.1, 0.0), "the foe goes limp");
		final double began = target.getZ() - player.getZ();
		check(helper, WebLead.yankToAir(player, target), "it can be yanked");
		helper.runAfterDelay(14, () -> {
			final double ahead = target.getZ() - player.getZ();
			check(helper, ahead < began - 2.0, "it was hauled in: from %s to %s blocks ahead", began, ahead);
			check(helper, ahead > 0.0, "it stopped in front of you: %s blocks ahead", ahead);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void aStandingFoeIsHauledAllTheWay(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		final ServerPlayer player = slinger(helper, new Vec3(4.5, 2.5, 1.5));
		// (its AI on: without it the game doesn't move a mob the ordinary way, ground friction and all)
		final Zombie target = zombie(helper, new Vec3(4.5, 1.0, 7.0));
		helper.runAfterDelay(5, () -> {
			check(helper, target.onGround(), "it stands on the ground");
			check(helper, WebLead.yankToAir(player, target), "it can be yanked");
		});
		helper.runAfterDelay(17, () -> {
			final double ahead = target.getZ() - player.getZ();
			check(helper, ahead > 0.0 && ahead < 2.1, "it hangs just in front of you: %s blocks ahead", ahead);
			helper.succeed();
		});
	}

	/** The rising drop kick's pull: the web holding a foe still must not hold it back from the web pulling it in. */
	@GameTest(maxTicks = 60)
	public void aWebbedFoeIsHauledInByItsWeb(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		final Zombie target = zombie(helper, new Vec3(4.5, 1.0, 7.0));
		final Vec3 spot = helper.absoluteVec(new Vec3(4.5, 1.2, 2.0));
		helper.runAfterDelay(5, () -> check(helper, Webbed.wrap(target, 200), "it can be webbed"));
		for (int i = 0; i < 9; i++) {
			helper.runAfterDelay(6 + i, () -> WebHaul.steer(target, spot));
		}
		helper.runAfterDelay(16, () -> {
			check(helper, Webbed.held(target), "it is still webbed");
			final double gap = target.position().distanceTo(spot);
			check(helper, gap < 1.5, "the web hauled it in: %s blocks short", gap);
		});
		helper.runAfterDelay(20, () -> {
			final double x = target.getX(), z = target.getZ();
			target.setDeltaMovement(0.5, 0.0, 0.5);
			helper.runAfterDelay(5, () -> {
				check(helper, Math.hypot(target.getX() - x, target.getZ() - z) < 0.3, "let go, the web holds it still again");
				helper.succeed();
			});
		});
	}

	/** The rising drop kick on a foe shot into a cocoon: it's torn off its spot, hauled in, and the kick lands. */
	@GameTest(maxTicks = 60)
	public void aCocoonedFoeIsPulledIntoTheDropKick(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 10; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		final ServerPlayer player = slinger(helper, new Vec3(4.5, 1.0, 1.5));
		final Zombie target = zombie(helper, new Vec3(4.5, 1.0, 8.5));
		final float[] health = new float[1];
		helper.runAfterDelay(5, () -> {
			WebStrength.cocoon(helper.getLevel(), target, 200, null, false);
			check(helper, Webbed.held(target), "it can be cocooned");
		});
		helper.runAfterDelay(8, () -> {
			check(helper, WebRisingKick.applies(player, target), "a tap of Yank is the drop kick");
			health[0] = target.getHealth();
			WebRisingKick.start(player, target);
		});
		// (nothing ticks the slinger here)
		for (int i = 9; i < 24; i++) {
			helper.runAfterDelay(i, () -> WebRisingKick.tick(player));
		}
		helper.runAfterDelay(25, () -> {
			check(helper, !target.isAlive() || target.getHealth() < health[0] - 2.0F, "the kick landed: %s health, from %s", target.getHealth(), health[0]);
			helper.succeed();
		});
	}

	@GameTest
	public void aHeldFoeStaysWithItsHolder(final GameTestHelper helper) {
		final ServerPlayer player = slinger(helper, new Vec3(4.5, 2.0, 1.5));
		final Zombie target = zombie(helper, new Vec3(4.5, 2.0, 5.0));
		final Vec3 hands = target.position().add(0.0, 1.5, 0.0);
		check(helper, KitchenCompat.gripLimp(target, false, hands, hands), "somebody takes hold of it");
		check(helper, KitchenCompat.heldLimp(target), "it counts as held");
		final Vec3 before = target.getDeltaMovement();
		check(helper, !WebLead.yankUp(player, target) && !WebLead.yankToAir(player, target), "no yank takes it");
		AirFight.launchFromHit(player, target);
		check(helper, !Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "a launch leaves it be");
		check(helper, target.getDeltaMovement().equals(before), "nothing moved it: %s, was %s", target.getDeltaMovement(), before);
		KitchenCompat.letGoLimp(target);
		check(helper, !KitchenCompat.heldLimp(target), "let go of, it's free");
		check(helper, WebLead.yankUp(player, target) && target.getDeltaMovement().y > 0.3, "and flies when yanked: %s", target.getDeltaMovement());
		check(helper, Boolean.TRUE.equals(target.getAttached(AirFight.STEPPABLE)), "and can be stepped off");
		helper.succeed();
	}
}
