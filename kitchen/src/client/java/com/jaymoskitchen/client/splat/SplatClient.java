package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.blood.Splat;
import com.jaymoskitchen.blood.Splatter;
import com.jaymoskitchen.client.corpse.StreamerSafe;
import com.jaymoskitchen.corpse.Gib;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

/**
 * Kitchen's landing blood on the client (for a pack without Jaymo's Powers; see {@link Splatter}): the server's splats
 * thrown as {@link Drops}, the {@link Stains} they leave, what {@link Bodies} do with blood, and
 * {@code /kitchenblood normal|low|off|stats} ({@link BloodSettings}).
 */
public final class SplatClient {
	private static ClientLevel lastLevel;

	private SplatClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Splat.TYPE, (payload, context) -> Drops.splat(payload));
		ClientTickEvents.END_CLIENT_TICK.register(SplatClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(SplatClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		if (Splatter.ON) {
			// a gib's drips, with no Powers flecks to show them
			Gib.noFleck = (color, x, y, z, dx, dy, dz) -> {
				if (BloodSettings.on() && color != com.jaymoskitchen.KitchenBlood.NONE) {
					Drops.add(x, y, z, dx, dy, dz, color, 0.5F);
				}
			};
		}
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("kitchenblood")
			.executes(c -> say(c.getSource()))
			.then(ClientCommands.literal("normal").executes(c -> set(c.getSource(), BloodSettings.Level.NORMAL)))
			.then(ClientCommands.literal("low").executes(c -> set(c.getSource(), BloodSettings.Level.LOW)))
			.then(ClientCommands.literal("off").executes(c -> set(c.getSource(), BloodSettings.Level.OFF)))
			.then(ClientCommands.literal("stats").executes(c -> {
				c.getSource().sendFeedback(Component.translatable("message.jaymoskitchen.blood.stats", Stains.count(), Stains.drawn, Drops.count(),
					StainSheet.pages(), StainSheet.uploads()));
				return 1;
			}))));
	}

	private static int set(FabricClientCommandSource source, BloodSettings.Level level) {
		BloodSettings.set(level);
		if (level == BloodSettings.Level.OFF) {
			clear();
		}
		return say(source);
	}

	private static int say(FabricClientCommandSource source) {
		String key;
		if (!Splatter.ON) {
			key = "message.jaymoskitchen.blood.powers";
		} else if (BloodSettings.level() == BloodSettings.Level.OFF) {
			key = "message.jaymoskitchen.blood.off";
		} else if (StreamerSafe.on()) {
			key = "message.jaymoskitchen.blood.gore_off";
		} else if (BloodSettings.level() == BloodSettings.Level.LOW) {
			key = "message.jaymoskitchen.blood.low";
		} else if (BloodSettings.reduced()) {
			key = "message.jaymoskitchen.blood.auto_low";
		} else {
			key = "message.jaymoskitchen.blood.normal";
		}
		source.sendFeedback(Component.translatable(key));
		return 1;
	}

	private static void clear() {
		Drops.clear();
		Stains.clear();
		Bodies.clear();
		lastLevel = null;
	}

	private static void tick(Minecraft minecraft) {
		BloodSettings.tick();
		ClientLevel level = minecraft.level;
		if (level != lastLevel) {
			// a new world or dimension: what was here is gone
			clear();
			lastLevel = level;
		}
		if (level == null || minecraft.player == null || minecraft.isPaused() || !Splatter.ON) {
			return;
		}
		if (!BloodSettings.on()) {
			if (Stains.count() > 0 || Drops.count() > 0) {
				clear();
				lastLevel = level;
			}
			return;
		}
		Drops.tick(level);
		Stains.tick(level);
		Bodies.tick(level, minecraft.player.position());
	}

	private static void render(LevelRenderContext context) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || !Splatter.ON || !BloodSettings.on() || Stains.count() == 0 && Drops.count() == 0) {
			return;
		}
		StainSheet.upload();
		Stains.render(context, level);
		Drops.render(context, level);
	}
}
