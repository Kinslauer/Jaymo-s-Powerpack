package com.jaymospowers.test;

import com.jaymospowers.client.power.nanite.PowerWheel;
import com.jaymospowers.client.power.nanite.look.ScanPulse;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.server.CocoonServer;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.SwarmShotServer;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.phys.AABB;

/**
 * Test-only run of the swarm shot and the cocoon on a real player in survival: the wheel with the shot on it, a shot out at a cow
 * with things lying round it and home again, a death that leaves a cocoon, its beam and the mark a scan shows it by near and far,
 * and opening it. Runs only with COCOON_SHOTS set in the environment (any value), in the client game test run. What happens is
 * printed with [cocoon-shots] in front; pictures land in build/clientgametest/screenshots, named cocoon-[what].
 */
@SuppressWarnings("UnstableApiUsage")
public class NaniteCocoonShots implements FabricClientGameTest {
	private TestServerContext server;
	private ClientGameTestContext context;

	@Override
	public void runTest(final ClientGameTestContext game) {
		if (System.getenv("COCOON_SHOTS") == null) {
			return;
		}
		this.context = game;
		game.getInput().resizeWindow(960, 720);
		try (TestSingleplayerContext singleplayer = game.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			this.server = singleplayer.getServer();
			for (String command : List.of("time set noon", "weather clear", "difficulty easy", "gamerule immediate_respawn true", "gamemode survival @a", "clear @a",
				"setworldspawn 0 -60 0", "execute as @a at @s run tp @s 0.5 -60 0.5 0 5")) {
				this.server.runCommand(command);
			}
			game.runOnClient(client -> {
				client.options.fov().set(60);
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
			});
			game.waitTicks(80); // (no one can be hurt right after joining)
			this.fresh();
			game.waitTicks(80); // (the nanites pour in)
			game.runOnClient(client -> PowerWheel.open(client, client.player));
			game.waitTicks(4);
			game.takeScreenshot("cocoon-wheel");
			game.setScreen(() -> null);

			// a swarm shot at a cow, with things lying round it
			this.server.runCommand("summon minecraft:cow 0.5 -60 8.5 {NoAI:1b,PersistenceRequired:1b}");
			this.server.runCommand("summon minecraft:item 1.8 -60 8.0 {Item:{id:\"minecraft:diamond\",count:3},PickupDelay:0s}");
			this.server.runCommand("summon minecraft:item -0.8 -60 7.6 {Item:{id:\"minecraft:bread\",count:2},PickupDelay:0s}");
			game.waitTicks(10);
			this.fresh();
			game.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				FixedCamera.set(6.0, -57.6, 5.0, 90.0F, 14.0F);
				FixedCamera.active = true;
			});
			game.waitTicks(4);
			this.say("before the shot", p -> cow(p) + ", energy " + NanoAttachments.energy(p));
			this.server.runOnServer(s -> {
				final ServerPlayer player = me(s);
				SwarmShotServer.throwAt(player, cows(player).getFirst().getId());
			});
			for (int frame = 0; frame < 20; frame++) {
				game.waitTicks(2);
				this.shot("cocoon-swarm-" + String.format("%02d", frame));
			}
			game.waitTicks(80);
			this.say("after the shot", p -> cow(p) + ", energy " + NanoAttachments.energy(p) + ", carrying " + p.getInventory().getNonEquipmentItems().stream()
				.filter(i -> !i.isEmpty()).toList() + ", swarms out " + SwarmShotServer.out(p));

			// dying: the cocoon, and the bare body
			this.server.runCommand("kill @e[type=cow]");
			this.server.runCommand("give @a minecraft:iron_sword");
			this.server.runCommand("item replace entity @a armor.chest with minecraft:iron_chestplate");
			this.server.runCommand("tp @a 0.5 -60 5.5 0 0");
			game.waitTicks(20);
			this.server.runOnServer(s -> {
				final ServerPlayer player = me(s);
				player.setHealth(0.0F);
				player.die(player.damageSources().generic());
			});
			for (int frame = 0; frame < 4; frame++) {
				game.waitTicks(8);
				this.shot("cocoon-death-" + frame);
			}
			game.waitTicks(60);
			this.say("back", p -> "health " + p.getHealth() + ", at " + p.blockPosition() + ", carrying " + p.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).count()
				+ " stacks, most energy " + EnergyRules.max(p) + ", cocoons " + mine(p));

			// the beam and the scan's mark: by it, and a long way off
			this.server.runOnServer(s -> {
				final ServerPlayer player = me(s);
				if (!mine(player).isEmpty()) {
					final var pos = mine(player).getFirst().pos();
					player.teleportTo(pos.getX() + 0.5, -60.0, pos.getZ() - 5.5);
				}
			});
			game.runOnClient(client -> {
				FixedCamera.active = false;
				client.options.setCameraType(CameraType.FIRST_PERSON);
			});
			game.waitTicks(30);
			this.facing(5.0F);
			this.shot("cocoon-beam");
			game.runOnClient(client -> ScanPulse.start(client));
			game.waitTicks(20);
			this.shot("cocoon-scan-near");
			this.server.runCommand("execute as @a at @s run tp @s ~ ~ ~-90");
			game.waitTicks(400);
			this.facing(0.0F);
			game.runOnClient(client -> ScanPulse.start(client));
			game.waitTicks(20);
			this.shot("cocoon-scan-far");

			// and one touch gives it all back
			this.server.runOnServer(s -> {
				final ServerPlayer player = me(s);
				if (!mine(player).isEmpty()) {
					final var pos = mine(player).getFirst().pos();
					player.teleportTo(pos.getX() + 0.5, -60.0, pos.getZ() - 1.5);
					CocoonServer.use(player.level(), pos, player);
				}
			});
			game.waitTicks(10);
			this.say("opened", p -> "carrying " + p.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).toList() + ", most energy " + EnergyRules.max(p)
				+ ", cocoons " + mine(p));
		}
	}

	private static ServerPlayer me(final MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static List<GlobalPos> mine(final ServerPlayer player) {
		return CocoonServer.of(player.level().getServer(), player.getUUID());
	}

	private static List<? extends Entity> cows(final ServerPlayer player) {
		return player.level().getEntitiesOfClass(Cow.class, new AABB(player.blockPosition()).inflate(20.0));
	}

	private static String cow(final ServerPlayer player) {
		return cows(player).stream().map(c -> "cow at " + ((Cow) c).getHealth() + " health").toList().toString();
	}

	/** Every power open, warm, whole, out of the suit and full of energy. */
	private void fresh() {
		this.server.runOnServer(s -> {
			final ServerPlayer player = me(s);
			player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL);
			NanoServer.setForm(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
			NanoAttachments.setEnergy(player, EnergyRules.MAX);
			player.setHealth(player.getMaxHealth());
		});
	}

	/** The player's own view, south toward the cocoon. */
	private void facing(final float down) {
		this.context.runOnClient(client -> {
			client.player.setYRot(0.0F);
			client.player.setXRot(down);
		});
		this.context.waitTicks(4);
	}

	private void say(final String when, final Function<ServerPlayer, String> what) {
		this.server.runOnServer(s -> System.out.println("[cocoon-shots] " + when + ": " + what.apply(me(s))));
	}

	private void shot(final String name) {
		this.context.setScreen(() -> null); // (the key-clash card opens, and opens again, as new powers come in)
		this.context.takeScreenshot(name);
	}
}
