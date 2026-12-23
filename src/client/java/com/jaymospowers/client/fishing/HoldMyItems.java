package com.jaymospowers.client.fishing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.FirstPersonArms;
import com.jaymospowers.client.armory.TaczFirstPerson;
import com.jaymospowers.client.combat.GuardHold;
import com.jaymospowers.fishing.HookBait;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Hold My Items (all rights reserved; shipped unchanged, as its licence allows) with Actually 3D Stuff (MIT, by
 * Arch1vways), "on for the plain rod only" (Andy, 2026-12-23): Hold My Items draws both first-person hands its own way,
 * past our guards, carries, casts and the rest, so its own switch is on only while you stand there with the game's
 * fishing rod in hand, its line in, and nothing of ours wants the hands. From the moment you draw back to cast until the
 * line is in again the hands are ours, so the cast, the bend, the run and the line of a fight stay as they are.
 * <p>
 * Only its public config is touched, by reflection ({@code HmiConfig.get().enabled}), and never saved by us. Its settings
 * screens save it, so while one of them is open it reads as the player set it; switched off there, it stays off.
 */
public final class HoldMyItems {
	private static final String SCREENS = "com.holdmylua.";
	/** Actually 3D Stuff's file: its models are the ones Hold My Items' line and float move on. */
	private static final String MODELS = "file/Actually 3D Stuff";
	private static final int LOOK_EVERY = 20;

	private static final List<BooleanSupplier> YIELDS = new ArrayList<>();

	private static Method config;
	private static Field enabled;
	private static boolean there;
	/** The player's own choice in its settings. */
	private static boolean wanted;
	private static boolean settingsOpen;
	private static boolean models;
	private static boolean vanillaHands;
	private static int ticks;

	private HoldMyItems() {
	}

	/** Hold My Items leaves the hands alone while {@code busy} is true (a pose of ours is on them). */
	public static void yieldWhile(BooleanSupplier busy) {
		YIELDS.add(busy);
	}

	static void init() {
		if (!FabricLoader.getInstance().isModLoaded("hmi_animations")) {
			return;
		}
		try {
			Class<?> type = Class.forName("com.holdmylua.source.config.HmiConfig");
			config = type.getMethod("get");
			enabled = type.getField("enabled");
			wanted = enabled.getBoolean(config.invoke(null));
			there = true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't reach Hold My Items' settings; it draws every held item its own way", e);
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(HoldMyItems::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (ticks++ % LOOK_EVERY == 0) {
			models = minecraft.getResourcePackRepository().getSelectedIds().stream().anyMatch(id -> id.startsWith(MODELS));
		}
		boolean open = minecraft.gui.screen() != null && minecraft.gui.screen().getClass().getName().startsWith(SCREENS);
		if (settingsOpen && !open) {
			wanted = read();
		}
		if (open && !settingsOpen) {
			write(wanted);
		}
		settingsOpen = open;
		if (!vanillaHands && usable()) {
			// First-person Model hides the first-person hands and shows your body's; with this rod it leaves the hands be
			vanillaHands = true;
			TaczFirstPerson.addToVanillaHands("minecraft:fishing_rod");
		}
		frame();
	}

	/** The hands are about to be drawn: settles who draws them. */
	public static void frame() {
		if (there && !settingsOpen) {
			write(drawing());
		}
	}

	private static boolean usable() {
		return there && wanted && models;
	}

	/** Hold My Items has your first-person hands now. */
	public static boolean drawing() {
		if (!usable()) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.getCameraType().isFirstPerson()) {
			return false;
		}
		ItemStack rod = player.getMainHandItem(), other = player.getOffhandItem();
		if (!rod.is(Items.FISHING_ROD) || !other.isEmpty() && !other.is(HookBait.BAITS)
			|| player.fishing != null || player.isUsingItem() || FishingRealClient.fighting(player)) {
			return false;
		}
		if (FirstPersonArms.carrySink() > 0.0F || GuardHold.holds(player, InteractionHand.MAIN_HAND, rod)) {
			return false;
		}
		for (BooleanSupplier busy : YIELDS) {
			if (busy.getAsBoolean()) {
				return false;
			}
		}
		return true;
	}

	private static boolean read() {
		try {
			return enabled.getBoolean(config.invoke(null));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return failed(e);
		}
	}

	private static void write(boolean on) {
		try {
			enabled.setBoolean(config.invoke(null), on);
		} catch (ReflectiveOperationException | RuntimeException e) {
			failed(e);
		}
	}

	private static boolean failed(Exception e) {
		there = false;
		JaymosPowers.LOGGER.warn("Couldn't read or set Hold My Items' switch; leaving it as it is", e);
		return false;
	}
}
