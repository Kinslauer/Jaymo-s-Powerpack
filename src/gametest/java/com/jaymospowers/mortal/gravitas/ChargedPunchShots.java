package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.test.SwingShots;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * Test-only photo shoot of the charged punch: a husk throwing each of the three at another, from the side, and the same seen from
 * your own eyes. Runs only with PUNCH_SHOTS set. Screenshots land in build/clientgametest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class ChargedPunchShots implements FabricClientGameTest {
	private static final String[] TAKES = {"coil", "overhand", "rising"};
	private static Mob user, foe;

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (System.getenv("PUNCH_SHOTS") == null) {
			return;
		}
		context.getInput().resizeWindow(480, 360);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(75);
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				final double x = client.player.getX() + 8.0, z = client.player.getZ() + 1.0;
				final double dx = -4.2, dz = 0.6;
				FixedCamera.set(x + dx, client.player.getY() + 1.6, z + dz, (float)Math.toDegrees(Math.atan2(dx, -dz)), 6.0F);
			});
			for (int take = 0; take < 3; take++) {
				final int way = take;
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					user = husk(player, 0.0, 0.0F);
					foe = husk(player, 2.0, 180.0F);
					user.setShiftKeyDown(way == ChargedPunch.RISING);
					if (way == ChargedPunch.OVERHAND) {
						user.setNoGravity(true);
						user.setPos(user.getX(), user.getY() + 0.8, user.getZ());
						user.setOnGround(false);
					}
				});
				context.waitTicks(20);
				server.runOnServer(s -> ChargedPunch.start((ServerLevel)user.level(), user, 1.0F));
				film(context, "side-" + TAKES[take] + "-a", 36, 4);
				server.runOnServer(s -> ChargedPunch.release((ServerLevel)user.level(), user));
				film(context, "side-" + TAKES[take] + "-b", 26, 1);
				server.runOnServer(s -> {
					user.discard();
					foe.discard();
				});
				context.waitTicks(20);
			}
			FixedCamera.active = false;
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.FIRST_PERSON);
				client.player.setXRot(0.0F);
			});
			context.waitTicks(10);
			for (int take = 0; take < 3; take++) {
				final int way = take;
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					final long now = player.level().getGameTime();
					player.setAttached(ChargedPunch.WIND, new ChargedPunch.Wind(now, way, way, now, -1L, 0));
				});
				film(context, "own-" + TAKES[take] + "-a", 36, 4);
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					final ChargedPunch.Wind wind = player.getAttached(ChargedPunch.WIND);
					player.setAttached(ChargedPunch.WIND, new ChargedPunch.Wind(wind.start(), way, way, wind.turned(), player.level().getGameTime(), 1));
				});
				film(context, "own-" + TAKES[take] + "-b", 22, 1);
				server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().removeAttached(ChargedPunch.WIND));
				context.waitTicks(10);
			}
			System.out.println("[punch-shots] done");
		}
	}

	private static void film(final ClientGameTestContext context, final String name, final int ticks, final int every) {
		for (int tick = 0; tick < ticks; tick += every) {
			context.waitTicks(every);
			SwingShots.clear(context);
			context.takeScreenshot(name + String.format(Locale.ROOT, "%02d", tick));
		}
	}

	private static Mob husk(final ServerPlayer player, final double ahead, final float yaw) {
		final ServerLevel level = player.level();
		final Mob husk = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
		husk.snapTo(player.getX() + 8.0, player.getY(), player.getZ() + ahead, yaw, 0.0F);
		husk.setYHeadRot(yaw);
		husk.yBodyRot = yaw;
		husk.setBaby(false);
		husk.removeFreeWill();
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500.0);
		husk.setHealth(500.0F);
		for (final EquipmentSlot slot : EquipmentSlot.values()) {
			husk.setItemSlot(slot, ItemStack.EMPTY);
		}
		level.addFreshEntity(husk);
		return husk;
	}
}
