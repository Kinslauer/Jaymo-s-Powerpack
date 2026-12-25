package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildStrain;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only photo shoot of the wild nanites: each strain's swarm, and its suit on a host from the front, the back and
 * walking, plus the suit pouring on. Runs only with WILD_SHOTS set in the environment (any value), in the client game test
 * run. Screenshots land in build/clientgametest/screenshots, named wild-[strain]-[what]-[frame], a frame every two ticks.
 */
@SuppressWarnings("UnstableApiUsage")
public class WildNaniteShots implements FabricClientGameTest {
	private static final int FRAMES = 20;

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (System.getenv("WILD_SHOTS") == null) {
			return;
		}
		context.getInput().resizeWindow(720, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");
			server.runCommand("clear @a");
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(50);
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			for (WildStrain strain : WildStrain.values()) {
				final String tag = "wild-" + strain.name().toLowerCase(Locale.ROOT);
				server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
				// the swarm, well off from the player, hanging still
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
					final NaniteSwarm swarm = WildNanites.release(player.level(), new Vec3(12.5, player.getY() + 0.6, 0.5), strain);
					swarm.setNoAi(true);
					swarm.setNoGravity(true);
				});
				context.runOnClient(client -> FixedCamera.set(12.5, client.player.getY() + 1.3, 3.3, 180.0F, 8.0F));
				context.waitTicks(40); // (the burst it came out of clears)
				film(context, tag + "-swarm");
				server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).level()
					.getEntitiesOfClass(NaniteSwarm.class, s.getPlayerList().getPlayers().get(0).getBoundingBox().inflate(40.0)).forEach(NaniteSwarm::discard));
				// the suit: taken as a swarm takes someone, each strain from another part
				look(context, 2.0, 2.4);
				context.waitTicks(10);
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
					player.setAttached(WildNanites.ENTRY, switch (strain) {
						case AMETHYST -> WildNanites.RIGHT_ARM;
						case CRIMSON -> WildNanites.HEAD;
						case SILVER -> WildNanites.LEFT_LEG;
					});
					WildNanites.setStrain(player, strain);
					NanoServer.setForm(player, NanoOpening.fresh(player, NanoAttachments.get(player).withAbsorbed(true)).withSuited(true));
				});
				film(context, tag + "-pour");
				context.waitTicks(40);
				film(context, tag + "-front");
				look(context, -1.6, -2.8);
				context.waitTicks(2);
				film(context, tag + "-back");
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
					NanoServer.setForm(player, NanoAttachments.get(player).withSuited(false).withAbsorbed(false));
					WildNanites.setStrain(player, null);
				});
				context.waitTicks(40);
			}
			FixedCamera.active = false;
		}
	}

	private static void film(final ClientGameTestContext context, final String tag) {
		for (int frame = 0; frame < FRAMES; frame++) {
			context.setScreen(() -> null); // (the key-clash card opens, and opens again, as new powers come in)
			context.takeScreenshot(tag + "-" + frame);
			context.waitTicks(2);
		}
	}

	/** The camera at this offset from the player, looking at the middle of them (they face south, +z). */
	private static void look(final ClientGameTestContext context, final double x, final double z) {
		context.runOnClient(client -> {
			final double flat = Math.sqrt(x * x + z * z);
			final float yaw = (float) Math.toDegrees(Math.atan2(x, -z));
			FixedCamera.set(client.player.getX() + x, client.player.getY() + 1.35, client.player.getZ() + z, yaw,
				(float) Math.toDegrees(Math.atan2(0.4, flat)));
		});
	}
}
