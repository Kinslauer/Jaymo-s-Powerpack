package com.jaymospowers.gear;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** The last shot: hidden it leaves the pack, it fires once, and a second has to wait for the first. */
public final class LastShotTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void hide(final ServerPlayer player) {
		LastShot.ITEM.use(player.level(), player, InteractionHand.MAIN_HAND);
	}

	@GameTest
	public void hiddenItFiresOnce(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "shot" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 4.5)));
		helper.getLevel().addNewPlayer(player);
		final Mob mob = helper.spawn(EntityTypes.IRON_GOLEM, new Vec3(5.5, 2.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		mob.removeFreeWill();
		player.lookAt(EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());

		check(helper, !LastShot.fire(player), "with none hidden there's nothing to fire");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LastShot.ITEM));
		hide(player);
		check(helper, LastShot.hidden(player), "using it should hide it");
		check(helper, player.getInventory().isEmpty(), "hidden, it should be in no pocket a jailer could look in");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LastShot.ITEM));
		hide(player);
		check(helper, player.getMainHandItem().is(LastShot.ITEM), "a second one should stay in the hand");
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

		final float before = mob.getHealth();
		check(helper, LastShot.fire(player), "it should go off");
		check(helper, mob.getHealth() < before - 5.0F, "it should hit hard: %s to %s", before, mob.getHealth());
		check(helper, !LastShot.hidden(player) && !LastShot.fire(player), "it fires once");
		mob.discard();
		player.discard();
		helper.succeed();
	}
}
