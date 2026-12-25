package com.jaymospowers.test;

import com.jaymospowers.client.power.nanite.PowerWheel;
import com.jaymospowers.client.power.nanite.look.LavaShellLook;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Test-only run of cold, arrows and lava on a real player in survival: a snowball chilling them (from outside, and the frost
 * at the screen's edges), a swarm knocked out of its shape, an arrow flying through them and one stopped by the suit, and a
 * fall into lava. Runs only with COLD_SHOTS set in the environment (any value), in the client game test run. What happens is
 * printed with [cold-shots] in front; pictures land in build/clientgametest/screenshots, named cold-[what].
 */
@SuppressWarnings("UnstableApiUsage")
public class NaniteColdShots implements FabricClientGameTest {
	private TestServerContext server;
	private ClientGameTestContext context;

	@Override
	public void runTest(final ClientGameTestContext game) {
		if (System.getenv("COLD_SHOTS") == null) {
			return;
		}
		this.context = game;
		game.getInput().resizeWindow(960, 720);
		try (TestSingleplayerContext singleplayer = game.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			this.server = singleplayer.getServer();
			for (String command : List.of("time set noon", "weather clear", "difficulty easy", "gamemode survival @a", "clear @a",
				"execute as @a at @s run tp @s 0.5 ~ 0.5 0 0")) {
				this.server.runCommand(command);
			}
			game.runOnClient(client -> {
				client.options.fov().set(50);
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
			});
			game.waitTicks(80); // (no one can be hurt right after joining)
			this.fresh();
			this.look(2.0, 2.6);
			game.waitTicks(80); // (the nanites pour in)

			// a snowball: chilled, frosty, snowflakes
			this.snowball();
			game.waitTicks(12);
			this.say("after a snowball", p -> "chilled " + NanoAttachments.get(p).chilled());
			this.shot("cold-frosted-1");
			game.waitTicks(4);
			this.shot("cold-frosted-2");
			game.waitTicks(60);
			this.say("a while on", p -> "chilled " + NanoAttachments.get(p).chilled());
			this.shot("cold-thawed");
			FixedCamera.active = false;
			game.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			game.waitTicks(220);
			this.snowball();
			game.waitTicks(8);
			this.shot("cold-first-person");
			game.runOnClient(client -> PowerWheel.open(client, client.player));
			game.waitTicks(4);
			game.takeScreenshot("cold-wheel");
			game.setScreen(() -> null);

			// hit as a swarm: back in your own shape
			game.waitTicks(240);
			this.fresh();
			this.server.runOnServer(s -> NanoServer.setForm(me(s), NanoAttachments.get(me(s)).withForm(NanoForm.SWARM)));
			game.waitTicks(20);
			this.say("before", p -> "form " + NanoAttachments.get(p).form());
			this.snowball();
			game.waitTicks(12);
			this.say("hit as a swarm", p -> "form " + NanoAttachments.get(p).form() + ", chilled " + NanoAttachments.get(p).chilled());

			// an arrow through, seen from in front and to the side
			game.waitTicks(100);
			this.server.runCommand("execute as @a at @s run tp @s 0.5 ~ 0.5 0 0");
			this.fresh();
			this.look(1.0, 2.6);
			game.waitTicks(80);
			this.arrow();
			for (int frame = 0; frame < 8; frame++) {
				game.waitTicks(1);
				this.shot("cold-arrow-" + frame);
			}
			game.waitTicks(10);
			this.say("an arrow, no suit", p -> p.getHealth() + " of " + p.getMaxHealth() + " health, energy " + NanoAttachments.energy(p) + ", the arrow at z "
				+ p.level().getEntitiesOfClass(Arrow.class, p.getBoundingBox().inflate(60.0)).stream().map(a -> String.format("%.1f", a.getZ() - p.getZ())).toList());
			this.server.runCommand("kill @e[type=arrow]");
			this.server.runOnServer(s -> NanoServer.setForm(me(s), NanoAttachments.get(me(s)).withSuited(true)));
			game.waitTicks(60);
			this.arrow();
			game.waitTicks(20);
			this.say("an arrow, suited", p -> p.getHealth() + " of " + p.getMaxHealth() + " health, energy " + NanoAttachments.energy(p));

			// a fall into lava, seen from outside and then from inside
			for (boolean inside : new boolean[] {false, true}) {
				game.runOnClient(client -> {
					client.options.setCameraType(inside ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
					FixedCamera.set(5.0, -58.2, 8.5, 135.0F, 14.0F);
					FixedCamera.active = !inside;
				});
				this.server.runCommand("tp @a 0.5 -60 0.5 0 0");
				this.server.runCommand("fill -2 -62 3 2 -61 7 minecraft:lava");
				this.server.runCommand("effect give @a minecraft:instant_health 1 4");
				game.waitTicks(20);
				this.fresh();
				game.waitTicks(inside ? 620 : 80); // (the shell takes half a minute to come back)
				this.server.runCommand("tp @a 0.5 -58 5.5 0 30");
				for (int frame = 0; frame < 16; frame++) {
					game.waitTicks(2);
					final boolean up = game.computeOnClient(client -> LavaShellLook.up(client.player.getId()));
					this.say("lava, tick " + frame * 2, p -> String.format("health %.1f, energy %.1f, at %.1f %.1f %.1f, in lava %s, burning %s, shell shown %s",
						p.getHealth(), NanoAttachments.energy(p), p.getX(), p.getY(), p.getZ(), p.isInLava(), p.isOnFire(), up));
					this.shot("cold-lava-" + (inside ? "in-" : "out-") + String.format("%02d", frame));
				}
			}
			FixedCamera.active = false;
		}
	}

	private static ServerPlayer me(final net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	/** Every power open, warm, whole, out of the suit and full of energy. */
	private void fresh() {
		this.server.runOnServer(s -> {
			final ServerPlayer player = me(s);
			player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL);
			NanoServer.setForm(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
			NanoAttachments.setEnergy(player, EnergyRules.MAX);
			player.setHealth(player.getMaxHealth());
			player.clearFire();
		});
	}

	private void snowball() {
		this.server.runOnServer(s -> {
			final ServerPlayer player = me(s);
			final Snowball ball = new Snowball(player.level(), player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ() + 2.5, new ItemStack(Items.SNOWBALL));
			ball.setDeltaMovement(0.0, 0.05, -1.2);
			player.level().addFreshEntity(ball);
		});
	}

	private void arrow() {
		this.server.runOnServer(s -> {
			final ServerPlayer player = me(s);
			final Arrow arrow = new Arrow(EntityTypes.ARROW, player.level());
			arrow.setPos(player.getX() + 0.05, player.getY() + 1.15, player.getZ() + 6.0);
			arrow.shoot(0.0, 0.03, -1.0, 1.6F, 0.0F);
			player.level().addFreshEntity(arrow);
		});
	}

	private void say(final String when, final java.util.function.Function<ServerPlayer, String> what) {
		this.server.runOnServer(s -> System.out.println("[cold-shots] " + when + ": " + what.apply(me(s))));
	}

	private void shot(final String name) {
		this.context.setScreen(() -> null); // (the key-clash card opens, and opens again, as new powers come in)
		this.context.takeScreenshot(name);
	}

	/** The camera at this offset from the player, looking at the middle of them (they face south, +z). */
	private void look(final double x, final double z) {
		this.context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			final double flat = Math.sqrt(x * x + z * z);
			FixedCamera.set(client.player.getX() + x, client.player.getY() + 1.35, client.player.getZ() + z, (float) Math.toDegrees(Math.atan2(x, -z)),
				(float) Math.toDegrees(Math.atan2(0.4, flat)));
		});
	}
}
