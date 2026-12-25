package com.jaymospowers.test;

import com.jaymospowers.client.fight.FightModeClient;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Test-only photo shoot of the new fight's swings: each weapon named in SWING_SHOTS (commas between; "greatsword" by
 * itself is ours, others by full id) at rest and through two strokes with a zombie in front, seen from the front corner
 * and the side. Runs only with SWING_SHOTS set. Screenshots land in build/clientgametest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class SwingShots implements FabricClientGameTest {
	/** Ticks between two pictures (taking one lets another go by). */
	private static final int STEP = 1;

	@Override
	public void runTest(final ClientGameTestContext context) {
		final String weapons = System.getenv("SWING_SHOTS");
		if (weapons == null) {
			return;
		}
		context.getInput().resizeWindow(854, 480);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			for (String weapon : weapons.split(",")) {
				final String id = weapon.contains(":") ? weapon : "jaymospowers:" + weapon;
				final String tag = "swing-" + weapon.replace(':', '_').toLowerCase(Locale.ROOT);
				for (String view : System.getenv().getOrDefault("SWING_VIEWS", "front,side,eyes,down").split(",")) {
					server.runCommand("clear @a");
					server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().level().getEntitiesOfClass(Entity.class,
						s.getPlayerList().getPlayers().getFirst().getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard));
					server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 " + ("down".equals(view) ? 45 : 10));
					server.runCommand("item replace entity @a weapon.mainhand with " + id);
					server.runCommand("execute at @a run summon minecraft:husk ~ ~ ~" + ("eyes".equals(view) ? 2.6 : 1.8) + " {NoAI:1b,Silent:1b,Health:200f,Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:200.0d}]}");
					context.runOnClient(client -> {
						client.options.fov().set("eyes".equals(view) || "down".equals(view) ? 80 : 50);
						if ("eyes".equals(view) || "down".equals(view)) {
							FixedCamera.active = false;
							client.options.setCameraType(CameraType.FIRST_PERSON);
						} else {
							client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
							look(client, "front".equals(view) ? 3.2 : -4.0, "front".equals(view) ? 3.6 : 0.8);
						}
						if (!FightModeClient.active()) {
							FightModeClient.engage();
						}
					});
					context.waitTicks(40);
					clear(context);
					server.runOnServer(s -> System.out.println("[swing-shots] " + s.getPlayerList().getPlayers().getFirst().getInventory().getSelectedSlot() + " "
						+ s.getPlayerList().getPlayers().getFirst().getMainHandItem()));
					context.takeScreenshot(tag + "-" + view + "-rest");
					clear(context);
					if (System.getenv("SWING_SHOTS_GUARD") != null && !System.getenv("SWING_SHOTS_GUARD").isEmpty()) {
						guards(context, tag + "-" + view);
						continue;
					}
					context.getInput().pressKey(options -> options.keyAttack);
					for (int tick = 0; tick < Integer.getInteger("swing.frames", 40); tick += STEP) {
						if (tick % 5 == 4 && tick < 20) {
							context.getInput().pressKey(options -> options.keyAttack);
						}
						context.waitTicks(STEP);
						clear(context);
						context.takeScreenshot(tag + "-" + view + "-" + String.format(Locale.ROOT, "%02d", tick + STEP));
					}
				}
			}
			FixedCamera.active = false;
			System.out.println("[swing-shots] done");
		}
	}

	/** Each guard held a moment: middle, high, hanging, then low and long, then a bash from the middle. */
	private static void guards(final ClientGameTestContext context, final String tag) {
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(12);
		int shot = 0;
		for (int notch : new int[] {0, 1, 1, -1, -1, -1, -1}) {
			if (notch != 0) {
				context.getInput().scroll(notch);
				context.waitTicks(14);
			}
			clear(context);
			context.takeScreenshot(tag + "-" + String.format(Locale.ROOT, "%02d", ++shot));
		}
		context.getInput().pressKey(options -> options.keyAttack);
		for (int tick = 0; tick < 9; tick++) {
			context.waitTicks(1);
			context.takeScreenshot(tag + "-" + String.format(Locale.ROOT, "%02d", ++shot));
		}
		context.getInput().releaseKey(options -> options.keyUse);
		context.waitTicks(10);
	}

	/** No key-clash cards over the picture (they open as the keys come in). */
	private static void clear(final ClientGameTestContext context) {
		context.runOnClient(client -> {
			try {
				final var skip = Class.forName("com.jaymospowers.client.KeyClashes").getDeclaredMethod("skipAll");
				skip.setAccessible(true);
				skip.invoke(null);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			if (client.gui.screen() != null) {
				client.gui.setScreen(null);
			}
		});
	}

	/** The camera at this offset from the player, looking at the middle of them (they face south, +z). */
	private static void look(final net.minecraft.client.Minecraft client, final double x, final double z) {
		final double flat = Math.sqrt(x * x + z * z);
		FixedCamera.set(client.player.getX() + x, client.player.getY() + 1.6, client.player.getZ() + z, (float) Math.toDegrees(Math.atan2(x, -z)),
			(float) Math.toDegrees(Math.atan2(0.4, flat)));
	}
}
