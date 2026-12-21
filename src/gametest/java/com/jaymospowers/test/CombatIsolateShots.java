package com.jaymospowers.test;

import com.jaymospowers.armory.Toolbelt;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.HeavyHold;
import com.jaymospowers.combat.Sides;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Test-only filmed run of the combat changes of 2026-12-20 (Andy: "lets remove a few features for now, to isolate
 * problems"), in first person and then in third person from the side: a swing of bare fists putting combat mode on, a
 * fist heavy held and let go, a tap of Tab drawing an axe from the belt (combat mode on), the axe's light blow and held
 * heavy, a sword's held heavy, the guard key's middle guard (a notch of the wheel to high, then raised again: middle), and
 * a lock-on with the mouse flicked up (no side, no high guard, no arrows round the dot). Runs only with COMBAT_SHOTS set,
 * in the client game test run: {@code COMBAT_SHOTS=1 gradlew runClientGametest}. A screenshot every tick lands in
 * build/clientgametest/screenshots as combat-[camera]-[part]-[tick], for stitching into clips at 20 frames a second, and
 * a "[combat-shots]" line in the log says what the client knows at each step.
 */
@SuppressWarnings("UnstableApiUsage")
public class CombatIsolateShots implements FabricClientGameTest {
	private static final int TAB = 258;
	private static int frame;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("COMBAT_SHOTS") == null) {
			return;
		}
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("effect give @a minecraft:saturation infinite 10 true");
			server.runCommand("effect give @a minecraft:resistance infinite 10 true");
			FixedCamera.holdAttack = true;
			context.runOnClient(client -> {
				client.options.fov().set(70);
				client.options.bobView().set(false);
			});
			for (String camera : new String[] {"fp", "tp"}) {
				run(context, server, camera);
			}
			FixedCamera.active = false;
			FixedCamera.holdAttack = false;
		}
	}

	private static void run(ClientGameTestContext context, TestServerContext server, String camera) {
		boolean third = camera.equals("tp");
		// a fresh start: combat mode off, bare hands, an empty belt, one still villager ahead in reach (not a monster, so the
		// sight of it doesn't put combat mode on by itself)
		context.runOnClient(client -> {
			if (com.jaymospowers.client.combat.FightingClient.active()) {
				com.jaymospowers.client.combat.FightingClient.toggle();
			}
			client.options.setCameraType(third ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
		});
		FixedCamera.active = false;
		server.runCommand("kill @e[type=minecraft:villager]");
		server.runCommand("clear @a");
		server.runOnServer(s -> {
			ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			player.removeAttached(Toolbelt.SLOTS);
			player.removeAttached(Toolbelt.LAST);
		});
		server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
		server.runCommand("execute as @a at @s run summon minecraft:villager 0.5 ~ 2.9 "
			+ "{NoAI:1b,Silent:1b,Rotation:[180f,0f],PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:1000d}],Health:1000f}");
		context.waitTicks(30);
		frame = 0;

		log(context, camera + " start (combat mode should be off)");
		context.getInput().pressKey(options -> options.keyAttack);
		film(context, camera, "1-fists-strike", 3);
		log(context, camera + " after one fist swing (combat mode should be on)");
		film(context, camera, "1-fists-strike", 14);

		heavy(context, camera, "2-fists-heavy");

		// combat mode off again, then a tap of Tab draws the axe from the belt
		context.runOnClient(client -> {
			if (com.jaymospowers.client.combat.FightingClient.active()) {
				com.jaymospowers.client.combat.FightingClient.toggle();
			}
		});
		server.runOnServer(s -> {
			ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			player.setAttached(Toolbelt.SLOTS, List.of(new ItemStack(Items.IRON_AXE), ItemStack.EMPTY));
			player.setAttached(Toolbelt.LAST, 0);
		});
		context.waitTicks(20);
		log(context, camera + " before Tab (combat mode should be off)");
		context.getInput().pressKey(TAB);
		film(context, camera, "3-tab-axe", 20);
		log(context, camera + " after Tab drew the axe (combat mode should be on)");

		context.getInput().pressKey(options -> options.keyAttack);
		film(context, camera, "4-axe-light", 22);
		heavy(context, camera, "5-axe-heavy");

		server.runCommand("item replace entity @a weapon.mainhand with minecraft:iron_sword");
		context.waitTicks(15);
		heavy(context, camera, "6-sword-heavy");

		guard(context, camera);
		lock(context, camera, server);
	}

	/** The attack key held 30 ticks, then let go: a frame a tick throughout. */
	private static void heavy(ClientGameTestContext context, String camera, String part) {
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyAttack);
		for (int t = 0; t < 30; t++) {
			film(context, camera, part, 1);
			if (t == 12 || t == 29) {
				log(context, camera + " " + part + " held " + (t + 1) + " ticks");
			}
		}
		context.getInput().releaseKey(options -> options.keyAttack);
		film(context, camera, part, 3);
		log(context, camera + " " + part + " let go 3 ticks ago");
		film(context, camera, part, 20);
	}

	/** The guard key raised (middle), a notch of the wheel up with it held (high), let down, and raised again (middle). */
	private static void guard(ClientGameTestContext context, String camera) {
		var guardKey = Objects.requireNonNull(com.jaymospowers.client.combat.GuardKeyClient.key());
		context.waitTicks(15);
		context.getInput().holdKey(guardKey);
		film(context, camera, "7-guard", 15);
		log(context, camera + " F raised (line should be middle)");
		context.getInput().scroll(1.0);
		film(context, camera, "7-guard", 12);
		log(context, camera + " F held, one notch up (line should be high)");
		context.getInput().releaseKey(guardKey);
		film(context, camera, "7-guard", 10);
		context.getInput().holdKey(guardKey);
		film(context, camera, "7-guard", 15);
		log(context, camera + " F raised again (line should be middle)");
		context.getInput().releaseKey(guardKey);
		film(context, camera, "7-guard", 8);
	}

	/** Locked onto the villager, the mouse moved up hard: no side is picked, the guard's line stays, nothing round the dot. */
	private static void lock(ClientGameTestContext context, String camera, TestServerContext server) {
		context.runOnClient(client -> {
			LocalPlayer player = player(client);
			LivingEntity villager = client.level == null ? null : client.level.getEntitiesOfClass(LivingEntity.class,
				player.getBoundingBox().inflate(6.0), e -> e instanceof net.minecraft.world.entity.npc.villager.Villager).stream().findFirst().orElse(null);
			if (villager != null) {
				com.jaymospowers.client.LockOnClient.lockOnto(villager);
			}
		});
		film(context, camera, "8-lock-flick", 12);
		log(context, camera + " locked on");
		for (int t = 0; t < 6; t++) {
			context.getInput().moveCursor(0.0, -40.0);
			film(context, camera, "8-lock-flick", 1);
		}
		film(context, camera, "8-lock-flick", 4);
		log(context, camera + " after flicking the mouse up (side should be none, line unchanged)");
		context.getInput().pressKey(options -> options.keyAttack);
		film(context, camera, "8-lock-flick", 20);
	}

	/** {@code ticks} ticks, a screenshot each; in third person the camera off the player's left side. */
	private static void film(ClientGameTestContext context, String camera, String part, int ticks) {
		for (int i = 0; i < ticks; i++) {
			if (camera.equals("tp")) {
				context.runOnClient(client -> {
					LocalPlayer player = player(client);
					FixedCamera.set(player.getX() + 3.2, player.getY() + 1.1, player.getZ() + 1.0, 90.0F, 6.0F);
				});
			}
			context.waitTick();
			context.takeScreenshot(String.format("combat-%s-%s-%04d", camera, part, frame++));
		}
	}

	private static void log(ClientGameTestContext context, String what) {
		context.runOnClient(client -> {
			LocalPlayer player = player(client);
			HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
			Float at = HeavyHold.at(player);
			System.out.println("[combat-shots] " + what + ": combatMode " + com.jaymospowers.client.combat.FightingClient.active()
				+ " serverMode " + CombatStance.on(player) + " main " + player.getMainHandItem().getItem()
				+ " line " + GuardStances.form(player) + " (high " + GuardStances.HIGH + ", mid " + GuardStances.MID + ")"
				+ " side " + Sides.of(player) + " flicking " + com.jaymospowers.client.combat.FlickStanceClient.flicking()
				+ " locked " + (com.jaymospowers.client.LockOnClient.locked() != null)
				+ " hold " + (hold == null ? "none" : "impact " + hold.impact() + " wound " + hold.wound() + " released " + hold.released()
					+ " left " + hold.left()) + " at " + at + " using " + player.isUsingItem());
		});
	}

	private static LocalPlayer player(Minecraft client) {
		return Objects.requireNonNull(client.player);
	}
}
