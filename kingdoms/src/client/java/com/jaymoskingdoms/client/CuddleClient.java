package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SharedBeds;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The client's side of a shared bed ({@link SharedBeds}): who lies with whom (for {@link CuddlePose} and the close shot in
 * {@link NightCam}), hearts rising off the two every {@link #HEART_EVERY} ticks, the "Let them in" and "Not tonight"
 * buttons over Leave Bed while someone asks, and the player's own switches for the close shot and the hearts, kept in
 * {@code config/jaymoskingdoms-cuddle.txt} ({@code /cuddle shot on|off}, {@code /cuddle hearts on|off}).
 */
public final class CuddleClient {
	/** Ticks before the first hearts, and between them after (Cuddle Together's timing). */
	static final int HEART_FIRST = 52, HEART_EVERY = 50;

	/** One of a pair as this client knows it: the other's entity id, whether this one lay down first, back to back, the tick they were paired. */
	record Mate(int other, boolean first, boolean apart, BlockPos bed, long since) {
	}

	/** Entity id → their place in a pair. */
	private static final Map<Integer, Mate> MATES = new HashMap<>();
	/** Who's asking to lie down beside you now (entity id, -1: nobody), and their name. */
	private static int asker = -1;
	private static String askerName = "";
	private static @Nullable WeakReference<Button> letIn, notTonight;
	private static boolean loaded, shot = true, hearts = true;

	private CuddleClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SharedBeds.PairSync.TYPE, (p, context) -> {
			long now = context.client().level == null ? 0L : context.client().level.getGameTime();
			if (p.on()) {
				MATES.put(p.first(), new Mate(p.second(), true, p.apart(), p.bed(), now));
				MATES.put(p.second(), new Mate(p.first(), false, p.apart(), p.bed(), now));
			} else {
				MATES.remove(p.first());
				MATES.remove(p.second());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(SharedBeds.Ask.TYPE, (p, context) -> {
			if (p.open()) {
				asker = p.asker();
				askerName = p.name();
			} else if (asker == p.asker()) {
				asker = -1;
			}
			refresh();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			MATES.clear();
			asker = -1;
		});
		ClientTickEvents.END_CLIENT_TICK.register(CuddleClient::tick);
		// (Jaymo's Powers' ] wheel: Lie down, on the floor, FloorSleep)
		FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:floor_wheel_lie", (Runnable) () -> {
			if (ClientPlayNetworking.canSend(com.jaymoskingdoms.FloorSleep.LieDown.TYPE)) {
				ClientPlayNetworking.send(new com.jaymoskingdoms.FloorSleep.LieDown());
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("cuddle")
			.then(ClientCommands.literal("shot").then(ClientCommands.argument("on", StringArgumentType.word()).executes(c -> {
				shot = !"off".equals(StringArgumentType.getString(c, "on"));
				save();
				c.getSource().sendFeedback(Component.translatable(shot ? "cuddle.jaymoskingdoms.shot.on" : "cuddle.jaymoskingdoms.shot.off"));
				return 1;
			})))
			.then(ClientCommands.literal("hearts").then(ClientCommands.argument("on", StringArgumentType.word()).executes(c -> {
				hearts = !"off".equals(StringArgumentType.getString(c, "on"));
				save();
				c.getSource().sendFeedback(Component.translatable(hearts ? "cuddle.jaymoskingdoms.hearts.on" : "cuddle.jaymoskingdoms.hearts.off"));
				return 1;
			})))));
	}

	/** Where {@code entity} lies in a pair, if it does and is asleep. */
	static @Nullable Mate mate(Entity entity) {
		Mate m = MATES.get(entity.getId());
		return m != null && entity instanceof LivingEntity l && l.isSleeping() ? m : null;
	}

	/** The one {@code entity} lies with, if both are here and asleep. */
	static @Nullable LivingEntity partner(Entity entity) {
		Mate m = mate(entity);
		return m != null && entity.level().getEntity(m.other) instanceof LivingEntity o && o.isSleeping() ? o : null;
	}

	/** Whether the close shot is wanted for the player now: lying with someone asleep, and the shot switched on. */
	static boolean closeShot(Minecraft minecraft) {
		return shotOn() && minecraft.player != null && partner(minecraft.player) != null;
	}

	static boolean shotOn() {
		load();
		return shot;
	}

	static boolean heartsOn() {
		load();
		return hearts;
	}

	/** The close shot switched on or off and kept, as {@code /cuddle shot} does (Powers' Settings page). */
	static void setShot(boolean on) {
		load();
		shot = on;
		save();
	}

	/** The hearts switched on or off and kept, as {@code /cuddle hearts} does (Powers' Settings page). */
	static void setHearts(boolean on) {
		load();
		hearts = on;
		save();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskingdoms-cuddle.txt");
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			Path file = file();
			if (Files.exists(file)) {
				for (String line : Files.readAllLines(file)) {
					String[] kv = line.trim().split("=", 2);
					if (kv.length == 2 && kv[0].equals("shot")) {
						shot = !kv[1].trim().equals("off");
					} else if (kv.length == 2 && kv[0].equals("hearts")) {
						hearts = !kv[1].trim().equals("off");
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read the cuddle settings", e);
		}
	}

	private static void save() {
		try {
			Files.writeString(file(), "shot=" + (shot ? "on" : "off") + "\nhearts=" + (hearts ? "on" : "off") + "\n");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the cuddle settings", e);
		}
	}

	// ---- the ask -------------------------------------------------------------------------------------------------------

	/** The two buttons the bed screen just made. */
	public static void buttons(Button yes, Button no) {
		letIn = new WeakReference<>(yes);
		notTonight = new WeakReference<>(no);
		refresh();
	}

	/** The label of the yes button. */
	public static Component letInLabel() {
		return Component.translatable("gui.jaymoskingdoms.cuddle.let_in", askerName);
	}

	public static void press(boolean yes) {
		if (asker >= 0 && ClientPlayNetworking.canSend(SharedBeds.Answer.TYPE)) {
			ClientPlayNetworking.send(new SharedBeds.Answer(asker, yes));
		}
		asker = -1;
		refresh();
	}

	private static void refresh() {
		Button yes = letIn == null ? null : letIn.get(), no = notTonight == null ? null : notTonight.get();
		boolean open = asker >= 0;
		if (yes != null) {
			yes.visible = open;
			yes.setMessage(letInLabel());
		}
		if (no != null) {
			no.visible = open;
		}
	}

	// ---- hearts --------------------------------------------------------------------------------------------------------

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused() || MATES.isEmpty() || !heartsOn()) {
			return;
		}
		long now = minecraft.level.getGameTime();
		for (Map.Entry<Integer, Mate> e : MATES.entrySet()) {
			Mate m = e.getValue();
			if (!m.first) {
				continue;
			}
			long age = now - m.since;
			if (age < HEART_FIRST || (age - HEART_FIRST) % HEART_EVERY != 0) {
				continue;
			}
			Entity a = minecraft.level.getEntity(e.getKey());
			LivingEntity b = a == null ? null : partner(a);
			if (b == null) {
				continue;
			}
			double x = (a.getX() + b.getX()) * 0.5, y = Math.max(a.getY(), b.getY()) + 0.6, z = (a.getZ() + b.getZ()) * 0.5;
			minecraft.level.addParticle(ParticleTypes.HEART, x + (minecraft.level.getRandom().nextDouble() - 0.5) * 0.4, y,
				z + (minecraft.level.getRandom().nextDouble() - 0.5) * 0.4, 0.0, 0.02, 0.0);
		}
	}
}
