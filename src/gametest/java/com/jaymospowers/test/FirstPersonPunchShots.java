package com.jaymospowers.test;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.combat.CombatStance;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Test-only photo shoot of bare-fisted punches from your own eyes (Andy, 2026-12-19: "unarmed attacks are not visible in
 * first person"), for a PR's before and after. Runs only with FIRST_PERSON_SHOTS set in the environment, in the client
 * game test run: {@code FIRST_PERSON_SHOTS=1 gradlew runClientGametest}. Screenshots land in
 * build/clientgametest/screenshots, named fp-[fov]-[style]-[what]. A still husk stands ahead, out of reach, to punch at; fists with no
 * style, then each style of the three: the stance, then the string's four blows a frame a tick. Taken with First-person
 * Model (Andy's pack draws your body in first person with it) and Better Combat added to gametestMods for the run only
 * ({@code maven.modrinth:first-person-model:Z05WZTy2}, {@code maven.modrinth:better-combat:8Vyq1h9a}); without
 * First-person Model the vanilla hands are shot instead. FIRST_PERSON_SHOTS_FOV (comma separated) picks the fields of
 * view (default 70 and 110, Andy's).
 */
@SuppressWarnings("UnstableApiUsage")
public class FirstPersonPunchShots implements FabricClientGameTest {
	private static final String[] STYLES = {"none", "ARROW_SLIT", "LONG_GUARD", "BASTION"};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("FIRST_PERSON_SHOTS") == null) {
			return;
		}
		String fovs = System.getenv("FIRST_PERSON_SHOTS_FOV");
		String picked = System.getenv("FIRST_PERSON_SHOTS_STYLES");
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("effect give @a minecraft:saturation infinite 10 true");
			server.runCommand("effect give @a minecraft:resistance infinite 10 true");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				player.setAttached(CombatStance.MODE, true);
				Boxing.grantAll(player);
			});
			// one still husk ahead to punch at, out of reach so it never goes down (a body would lie in the shots)
			server.runCommand("execute as @a at @s run summon minecraft:husk 0.5 ~ 3.4 {NoAI:1b,Invulnerable:1b,Silent:1b,Rotation:[180f,0f],PersistenceRequired:1b}");
			context.runOnClient(client -> com.jaymospowers.client.combat.FightingClient.toggle());
			context.waitTicks(5);
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.setCameraType(CameraType.FIRST_PERSON);
				client.options.bobView().set(false);
			});
			for (String fovName : (fovs == null ? "70,110" : fovs).split(",")) {
				int fov = Integer.parseInt(fovName.trim());
				context.runOnClient(client -> client.options.fov().set(fov));
				for (String name : STYLES) {
					if (picked != null && !java.util.Arrays.asList(picked.split(",")).contains(name)) {
						continue;
					}
					Boxing.@Nullable Style style = name.equals("none") ? null : Boxing.Style.valueOf(name);
					String tag = "fp-" + fov + "-" + name.toLowerCase(java.util.Locale.ROOT);
					server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
					server.runCommand("execute as @a at @s run tp @e[type=minecraft:husk] 0.5 ~ 3.4 180 0");
					server.runOnServer(s -> Boxing.use(s.getPlayerList().getPlayers().get(0), style));
					context.waitTicks(25);
					debug(context, tag + " ready");
					context.takeScreenshot(tag + "-stance");
					for (int blow = 1; blow <= 4; blow++) {
						context.getInput().pressKey(options -> options.keyAttack);
						for (int tick = 1; tick <= 8; tick++) {
							context.waitTick();
							if (tick == 2) {
								debug(context, tag + " blow" + blow);
							}
							context.takeScreenshot(tag + "-blow" + blow + "-t" + tick);
						}
						context.waitTicks(4);
					}
					context.waitTicks(10);
				}
			}
		}
	}

	/** A line in the log: what the client knows of the boxer, and of the first-person drawing, now. */
	private static void debug(ClientGameTestContext context, String what) {
		context.runOnClient(client -> {
			var player = java.util.Objects.requireNonNull(client.player);
			System.out.println("[fp-shots] " + what + ": mode " + CombatStance.on(player) + " style " + Boxing.style(player) + " fists "
				+ Boxing.fists(player) + " look " + player.getAttached(Boxing.LOOK) + " bc " + com.jaymospowers.client.power.wind.CombatAnimCompat.attack(player)
				+ " body " + com.jaymospowers.client.power.web.FirstPersonCompat.bodyShown() + " vanillaHands "
				+ com.jaymospowers.client.power.web.FirstPersonCompat.vanillaHandsShown() + " bodyMelee "
				+ com.jaymospowers.client.combat.FirstPersonCombatStance.bodyMelee(player) + " swinging " + player.isSwinging()
				+ " push " + com.jaymospowers.client.combat.HitWeightClient.push(0.0F) + " swingSlow " + com.jaymospowers.combat.Grounded.swingSlow(player));
		});
	}
}
