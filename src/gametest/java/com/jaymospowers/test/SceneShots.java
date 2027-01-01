package com.jaymospowers.test;

import com.jaymospowers.client.finisher.ExecutionCamera;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.fight.Style;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Test-only photo shoot of the two-body finishers, side on: each named in SCENE_SHOTS (commas between, or "all") done to a
 * husk with its guard broken (or whatever SCENE_FOE names), those in SCENE_SPARE to a vindicator and spared, a picture every
 * SCENE_STEP ticks, then the Executions page's Web tab. SCENE_VIEW "film" leaves the execution camera to it. Runs only with SCENE_SHOTS set. Screenshots land in build/clientgametest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class SceneShots implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		final String wanted = System.getenv("SCENE_SHOTS");
		if (wanted == null) {
			return;
		}
		final int step = Integer.parseInt(System.getenv().getOrDefault("SCENE_STEP", "3"));
		final String foe = System.getenv().getOrDefault("SCENE_FOE", "minecraft:husk");
		final boolean film = "film".equals(System.getenv("SCENE_VIEW"));
		final List<String> spared = List.of(System.getenv().getOrDefault("SCENE_SPARE", "").split(","));
		context.getInput().resizeWindow(480, 360);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
				Powers.set(player, WebPower.INSTANCE);
				Mastery.unlockAll(player);
				player.setAttached(Mastery.RANK_POINTS, 1_000_000);
			});
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(60);
				if (ExecutionCamera.enabled() != film) {
					ExecutionCamera.toggle();
				}
			});
			for (Finishers.Kind kind : WebFinishers.all()) {
				final boolean spare = spared.contains(kind.name());
				if (!spare && !"all".equals(wanted) && !List.of(wanted.split(",")).contains(kind.name())) {
					continue;
				}
				server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().level().getEntitiesOfClass(Entity.class,
					s.getPlayerList().getPlayers().getFirst().getBoundingBox().inflate(40.0), e -> !(e instanceof Player)).forEach(Entity::discard));
				// (open ground, but for what the move wants: a wall behind, a beam over it)
				server.runCommand("execute as @a run tp @s 0.5 ~ 0.5 0 0");
				context.waitTicks(3);
				final boolean wall = kind == Finishers.Kind.W_WALL_FLIP, beam = kind == Finishers.Kind.W_SWING_KICK, air = kind == Finishers.Kind.W_AIR_CATCH;
				server.runCommand("execute at @a run fill -3 ~ -2 3 ~6 -2 " + (wall ? "minecraft:bricks" : "minecraft:air"));
				server.runCommand("execute at @a run fill -3 ~5 -1 3 ~5 1 " + (beam ? "minecraft:oak_planks" : "minecraft:air"));
				if (air) {
					server.runCommand("execute at @a run tp @a ~ ~2.2 ~");
				}
				server.runCommand("execute at @a run summon " + (spare ? "minecraft:vindicator" : foe) + " ~ ~ ~1.6 {NoAI:1b,Silent:1b,IsBaby:0b,PersistenceRequired:1b,Rotation:[180f,0f]}");
				context.waitTicks(air ? 1 : 12);
				SwingShots.clear(context);
				server.runOnServer(s -> {
					ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(),
						ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB), ExecutionPicks.THESE, List.of(kind.ordinal())));
					LivingEntity body = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(6.0)).getFirst();
					if (spare) {
						Opening.offer(body, true);
					}
					boolean began = WebFinishers.begin(player.level(), player, body, spare);
					System.out.println("[scene-shots] " + kind + " began " + began + " on " + Stage.of(player));
				});
				context.runOnClient(client -> {
					client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
					FixedCamera.active = false;
					if (!film) {
						FixedCamera.set(-4.6, client.player.getY() - (air ? 2.0 : 0.0) + 1.9, 1.9, -90.0F, 9.0F);
					}
				});
				for (int tick = 0; tick < 58; tick += step) {
					SwingShots.clear(context);
					context.takeScreenshot(kind.name().toLowerCase(Locale.ROOT) + "-" + String.format(Locale.ROOT, "%02d", tick));
					context.waitTicks(step);
				}
				server.runOnServer(s -> {
					ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
					System.out.println("[scene-shots] " + kind + " over: " + (Finishers.of(player) == null) + ", you at " + player.position());
				});
			}
			FixedCamera.active = false;
			page(context, server, step);
			System.out.println("[scene-shots] done");
		}
	}

	/** The Executions page's Web tab, through the first move it shows. */
	private static void page(final ClientGameTestContext context, final TestServerContext server, final int step) {
		server.runOnServer(s -> {
			ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
			WithinExecutions.set(player, ItemStack.EMPTY, new WithinExecutions.Ask(Style.FIST.ordinal(),
				ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB), ExecutionPicks.USUAL, List.of()));
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, WithinExecutions.page(player, Style.FIST, ItemStack.EMPTY));
		});
		context.runOnClient(client -> {
			try {
				final var tab = Class.forName("com.jaymospowers.client.fight.ExecutionsScreen").getDeclaredField("tab");
				tab.setAccessible(true);
				tab.setInt(null, ExecutionPicks.WHATS.indexOf(ExecutionPicks.WEB));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		});
		context.waitTicks(3);
		context.getInput().resizeWindow(854, 480);
		for (int tick = 0; tick < 40; tick += step) {
			context.waitTicks(step);
			context.takeScreenshot("page-" + String.format(Locale.ROOT, "%02d", tick));
		}
	}
}
