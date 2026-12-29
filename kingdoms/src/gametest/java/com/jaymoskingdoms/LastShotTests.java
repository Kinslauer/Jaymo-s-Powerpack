package com.jaymoskingdoms;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Jaymo's Powers' last shot, fired by somebody in a camp's chains with nobody in its way, breaks the shackle. */
public final class LastShotTests {
	@GameTest
	@SuppressWarnings("unchecked")
	public void itBreaksTheShackle(final GameTestHelper helper) throws ReflectiveOperationException {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "bound" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 2.0, 4.5)));
		// (straight up, where there's nobody)
		player.setXRot(-90.0F);
		helper.getLevel().addNewPlayer(player);
		final Class<?> shot = Class.forName("com.jaymospowers.gear.LastShot");
		StoryHard.shackle(player, player.blockPosition(), -1);
		if (!StoryHard.shackled(player)) {
			throw helper.assertionException("they should be in chains");
		}
		player.setAttached((AttachmentType<Boolean>) shot.getField("HIDDEN").get(null), true);
		if (!(boolean) shot.getMethod("fire", ServerPlayer.class).invoke(null, player)) {
			throw helper.assertionException("the shot should go off");
		}
		if (StoryHard.shackled(player)) {
			throw helper.assertionException("the shackle should be broken");
		}
		player.discard();
		helper.succeed();
	}
}
