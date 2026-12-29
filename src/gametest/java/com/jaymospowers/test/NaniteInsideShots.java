package com.jaymospowers.test;

import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.client.power.nanite.PowerWheel;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.InsideHand;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.test.nanite.FixedCamera;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Test-only run of taking things into your nanites on a real player in survival: a sword going in and printing out by crouch and the
 * suit key, everything inside showing on the body (with and without the suit), a mace and shield formed, the wheel's two pages, and
 * a trident thrown and streaming home. Runs only with INSIDE_SHOTS set in the environment (any value), in the client game test
 * run. What happens is printed with [inside-shots] in front; pictures land in build/clientgametest/screenshots, named inside-[what].
 */
@SuppressWarnings("UnstableApiUsage")
public class NaniteInsideShots implements FabricClientGameTest {
	private TestServerContext server;
	private ClientGameTestContext context;

	@Override
	public void runTest(final ClientGameTestContext game) {
		if (System.getenv("INSIDE_SHOTS") == null) {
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
			game.runOnClient(client -> {
				// (every nanite key comes unbound)
				NanoInput.SUIT_KEY.setKey(InputConstants.getKey("key.keyboard.k"));
				KeyMapping.resetMapping();
			});
			this.outside();

			// crouch and the suit key, a sword in hand: it breaks into cubes and goes in
			this.server.runCommand("item replace entity @a weapon.mainhand with minecraft:netherite_sword[enchantments={sharpness:5}]");
			game.waitTicks(20);
			this.shot("inside-0-holding");
			this.key();
			for (int frame = 0; frame < 8; frame++) {
				game.waitTicks(3);
				this.shot("inside-1-in-" + frame);
			}
			this.say("sword in", NaniteInsideShots::things);
			// and again, empty handed: it prints
			this.key();
			for (int frame = 0; frame < 8; frame++) {
				game.waitTicks(3);
				this.shot("inside-2-out-" + frame);
			}
			this.say("sword formed", NaniteInsideShots::things);
			this.key();
			game.waitTicks(30);

			// everything else goes in too, and shows on the back and forearms
			for (String thing : List.of("iron_pickaxe", "netherite_axe", "golden_shovel", "mace", "trident", "bow", "crossbow", "shield", "cyan_shulker_box")) {
				this.server.runCommand("clear @a");
				this.server.runCommand("item replace entity @a weapon.mainhand with minecraft:" + thing);
				game.waitTicks(4);
				this.key();
				game.waitTicks(24);
			}
			this.say("all in", NaniteInsideShots::things);
			this.view(3.0, -57.9, 3.0, 135.0F, 22.0F, "inside-3-front");
			this.view(-1.6, -58.2, -2.4, -35.0F, 14.0F, "inside-3-back");
			this.view(3.1, -58.4, -0.6, 70.0F, 12.0F, "inside-3-side");
			this.view(-3.0, -58.3, 0.2, -95.0F, 14.0F, "inside-3-right");
			this.server.runCommand("item replace entity @a hotbar.3 with minecraft:iron_sword");
			this.server.runCommand("item replace entity @a hotbar.4 with minecraft:crossbow");
			game.waitTicks(20);
			this.view(-1.6, -58.2, -2.4, -35.0F, 14.0F, "inside-3-back-carrying");
			this.view(3.1, -58.4, -0.6, 70.0F, 12.0F, "inside-3-side-carrying");
			this.server.runCommand("clear @a");
			game.waitTicks(20);
			this.server.runOnServer(s -> NanoServer.act(me(s), NanoPayloads.Action.SUIT));
			game.waitTicks(60);
			this.view(-1.6, -58.2, -2.4, -35.0F, 14.0F, "inside-3-back-suit");
			this.server.runOnServer(s -> {
				InsideHand.form(me(s), InsideKind.MACE);
				InsideHand.form(me(s), InsideKind.SHIELD);
			});
			game.waitTicks(40);
			this.view(2.4, -58.2, 3.2, 145.0F, 14.0F, "inside-4-mace-and-shield");
			this.view(-1.6, -58.2, -2.4, -35.0F, 14.0F, "inside-4-back");
			this.say("mace and shield", NaniteInsideShots::things);
			this.server.runOnServer(s -> InsideHand.recallAll(me(s)));
			game.waitTicks(30);

			// your own view: the wheel's pages, one printing, and a trident thrown and home again
			game.runOnClient(client -> {
				FixedCamera.active = false;
				client.options.setCameraType(CameraType.FIRST_PERSON);
			});
			for (String page : List.of("Inside", "Take out")) {
				game.runOnClient(client -> {
					PowerWheel.open(client, client.player);
					((PowerWheel) client.gui.screen()).show(page);
				});
				game.waitTicks(4);
				game.takeScreenshot("inside-5-wheel-" + page.replace(' ', '-').toLowerCase(java.util.Locale.ROOT));
				game.setScreen(() -> null);
			}
			this.server.runOnServer(s -> InsideHand.form(me(s), InsideKind.TRIDENT));
			for (int frame = 0; frame < 6; frame++) {
				game.waitTicks(4);
				this.shot("inside-6-first-person-" + frame);
			}
			game.setScreen(() -> null);
			game.getInput().holdKeyFor(options -> options.keyUse, 20);
			game.waitTicks(6);
			this.say("trident thrown", NaniteInsideShots::things);
			this.shot("inside-7-thrown");
			game.waitTicks(80);
			this.say("trident home", NaniteInsideShots::things);
			this.shot("inside-7-home");
		}
	}

	private static ServerPlayer me(final MinecraftServer s) {
		return s.getPlayerList().getPlayers().getFirst();
	}

	private static String things(final ServerPlayer player) {
		return "holding " + player.getMainHandItem() + " / " + player.getOffhandItem() + ", out " + Integer.toBinaryString(InsideHand.out(player)) + ", inside "
			+ Inside.of(player).nonEmpty();
	}

	/** Watched from ahead and a little to the side. */
	private void outside() {
		this.context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FixedCamera.set(1.6, -58.3, 3.0, 150.0F, 12.0F);
			FixedCamera.active = true;
		});
		this.context.waitTicks(4);
	}

	private void view(final double x, final double y, final double z, final float yaw, final float pitch, final String name) {
		this.context.runOnClient(client -> FixedCamera.set(x, y, z, yaw, pitch));
		this.context.waitTicks(6);
		this.shot(name);
	}

	/** Crouch and the suit key, on the keyboard. */
	private void key() {
		this.context.setScreen(() -> null);
		this.context.getInput().holdKey(options -> options.keyShift);
		this.context.waitTicks(3);
		this.context.getInput().pressKey(NanoInput.SUIT_KEY);
		this.context.waitTicks(1);
		this.context.getInput().releaseKey(options -> options.keyShift);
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

	private void say(final String when, final Function<ServerPlayer, String> what) {
		this.server.runOnServer(s -> System.out.println("[inside-shots] " + when + ": " + what.apply(me(s))));
	}

	private void shot(final String name) {
		this.context.setScreen(() -> null); // (the key-clash card opens, and opens again, as new powers come in)
		this.context.takeScreenshot(name);
	}
}
