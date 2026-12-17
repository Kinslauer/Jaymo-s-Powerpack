package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.blood.Splat;
import com.jaymoskitchen.blood.Splatter;
import com.jaymoskitchen.client.corpse.StreamerSafe;
import com.jaymoskitchen.corpse.Gib;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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
 * Kitchen's landing blood on the client: the server's splats thrown as {@link Drops} (without Jaymo's Powers; see
 * {@link Splatter}), the {@link Stains} they leave, blood in {@link Water}, what {@link Bodies} do with blood, writing in
 * blood ({@link Writing}), and {@code /kitchenblood normal|low|off|amount|opacity|stats} ({@link BloodSettings}). With
 * Powers its blood is painted into the same stains ({@link StainApi}), so the stains, drops and water run there too.
 */
public final class SplatClient {
	private static ClientLevel lastLevel;

	private SplatClient() {
	}

	/** Whether the stains run here: Kitchen's own blood, or Powers' painted in. */
	static boolean engine() {
		return Splatter.ON || StainApi.claimed();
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
			.then(ClientCommands.literal("amount").then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, BloodSettings.AMOUNT_MOST))
				.executes(c -> {
					BloodSettings.setAmount(IntegerArgumentType.getInteger(c, "percent"));
					c.getSource().sendFeedback(Component.translatable("message.jaymoskitchen.blood.amount", BloodSettings.amountPercent()));
					return 1;
				})))
			.then(ClientCommands.literal("opacity").then(ClientCommands.argument("percent",
				IntegerArgumentType.integer(BloodSettings.OPACITY_LEAST, BloodSettings.OPACITY_MOST)).executes(c -> {
					BloodSettings.setOpacity(IntegerArgumentType.getInteger(c, "percent"));
					c.getSource().sendFeedback(Component.translatable("message.jaymoskitchen.blood.opacity", BloodSettings.opacityPercent()));
					return 1;
				})))
			.then(ClientCommands.literal("stats").executes(c -> {
				c.getSource().sendFeedback(Component.translatable("message.jaymoskitchen.blood.stats", Stains.count(), Stains.drawn, Drops.count(),
					StainSheet.pages(), StainSheet.uploads()));
				return 1;
			}))));
		Writing.register();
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
		if (BloodSettings.powers() || !Splatter.ON) {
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
		Water.clear();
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
		if (level == null || minecraft.player == null || minecraft.isPaused() || !engine()) {
			return;
		}
		if (!BloodSettings.on()) {
			if (Stains.count() > 0 || Drops.count() > 0 || Water.count() > 0) {
				clear();
				lastLevel = level;
			}
			return;
		}
		Drops.tick(level);
		Stains.tick(level, minecraft.player.position());
		Water.tick(level);
		if (Splatter.ON) {
			Bodies.tick(level, minecraft.player.position());
		}
		Writing.tick(minecraft, level);
	}

	private static void render(LevelRenderContext context) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || !engine() || !BloodSettings.on() || Stains.count() == 0 && !Drops.any() && Water.count() == 0) {
			return;
		}
		StainSheet.upload();
		Stains.render(context, level);
		Drops.render(context, level);
		Water.render(context, level);
	}
}
