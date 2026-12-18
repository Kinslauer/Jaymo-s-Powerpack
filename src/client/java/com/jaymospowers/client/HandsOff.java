package com.jaymospowers.client;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.finisher.ExecutionLock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17, after a click to skip a camp's film swung his sword): "the left click fires swing often when unintended
 * can you stop it from firing within cutscenes and when you dont have direct control?" His picks: while one of this
 * mod's scenes has the camera, or something else has your body, attack and use read as up and their presses are spent
 * ({@code mixin.HandsOffKeysMixin}), and nothing swings, digs, uses, eats or places ({@code mixin.HandsOffActionsMixin}).
 * <ul>
 * <li>Your own ultimate's film ({@link UltimateCinematic#filming}): the click that skips it only skips it.</li>
 * <li>A beam battle's film ({@link BeamCinematic}): right click stays the clash's timing press ({@code BeamClashTimingClient})
 * but uses nothing.</li>
 * <li>The execution camera, while you carry one out ({@link com.jaymospowers.client.finisher.ExecutionCamera}).</li>
 * <li>The eyes opening on a wake ({@link com.jaymospowers.client.wounds.WakeEyes}).</li>
 * <li>The idle camera (Ji AFK Cinematic) in its normal mode, not while fishing: the click that brings you back.</li>
 * <li>Carried, dragged, netted or tied ({@link Carry}): struggling stays on Jump.</li>
 * <li>Held under someone's execution of you ({@link ExecutionLock}): breaking free stays on Sneak.</li>
 * </ul>
 * When it ends, a button still held stays dead until it's let go, and (his note on the page: "and for a few seconds after
 * so buffered clicks are swallowed") every click is swallowed for {@link #GRACE_MS} more. Downed and limp have their own
 * locks ({@code DownedKeysMixin}, Kitchen's); Jaymo's Kingdoms gates its own films the same way.
 */
public final class HandsOff {
	/** How long clicks stay swallowed after a scene ends (ms, wall clock: films run on real time). */
	public static final long GRACE_MS = 2000L;

	private static boolean on, latched, peeking;
	private static long graceUntil;

	private static boolean afkLooked;
	private static @Nullable Method afkState, afkFishing, afkConfig;
	private static @Nullable Field afkMode;

	private HandsOff() {
	}

	public static void register() {
		// once a tick, ahead of the keys' handling (the keys are read many times a tick; this is read once)
		ClientTickEvents.START_CLIENT_TICK.register(HandsOff::tick);
	}

	private static void tick(Minecraft minecraft) {
		boolean now = scene(minecraft);
		if (on && !now) {
			graceUntil = System.currentTimeMillis() + GRACE_MS;
			latched = true;
		}
		on = now;
	}

	/** Whether a scene or someone else has the hands just now, or one has only just let them go. */
	public static boolean off() {
		if (peeking) {
			return false;
		}
		if (on) {
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (latched) {
			if (raw(minecraft.options.keyAttack) || raw(minecraft.options.keyUse)) {
				return true;
			}
			latched = false;
		}
		return System.currentTimeMillis() < graceUntil;
	}

	/**
	 * Whether {@code key} is live through a scene: the use key in a beam clash of your own, whose timing press it is (the
	 * press still uses nothing: {@code HandsOffActionsMixin}).
	 */
	public static boolean keeps(KeyMapping key) {
		Minecraft minecraft = Minecraft.getInstance();
		return key == minecraft.options.keyUse && BeamClashClient.isClashing(minecraft.player);
	}

	/** {@code key} as it really is, for whatever reads it through a scene (a film's skip, the latch above). */
	public static boolean raw(KeyMapping key) {
		boolean before = peeking;
		peeking = true;
		try {
			return key.isDown();
		} finally {
			peeking = before;
		}
	}

	private static boolean scene(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		if (self == null) {
			return false;
		}
		return UltimateCinematic.filming() || BeamCinematic.running() || com.jaymospowers.client.finisher.ExecutionCamera.running()
			|| com.jaymospowers.client.wounds.WakeEyes.active() || com.jaymospowers.client.wounds.CarriedEyes.active() || afk()
			|| Carry.isCarried(self) || Carry.netted(self) || Carry.bound(self) || ExecutionLock.locked(self);
	}

	/** Whether Ji AFK Cinematic's idle camera is on in its normal mode (not while fishing, not set to stay on in play). */
	private static boolean afk() {
		if (!afkLooked) {
			afkLooked = true;
			if (FabricLoader.getInstance().isModLoaded("ji-afk-cinematic")) {
				try {
					Class<?> manager = Class.forName("com.ji.afkcinematic.cinematic.CinematicManager");
					afkState = manager.getMethod("getState");
					afkFishing = manager.getMethod("isFishingCinematic");
					afkConfig = Class.forName("com.ji.afkcinematic.config.ConfigManager").getMethod("getConfig");
					afkMode = Class.forName("com.ji.afkcinematic.config.ModConfig").getField("persistentMode");
				} catch (ReflectiveOperationException | LinkageError e) {
					com.jaymospowers.JaymosPowers.LOGGER.warn("Ji AFK Cinematic changed: a click leaving its idle camera may swing ({})", e.toString());
					afkState = null;
				}
			}
		}
		if (afkState == null || afkFishing == null || afkConfig == null || afkMode == null) {
			return false;
		}
		try {
			Object state = afkState.invoke(null);
			if (!(state instanceof Enum<?> on) || !on.name().equals("CINEMATIC_ACTIVE") || Boolean.TRUE.equals(afkFishing.invoke(null))) {
				return false;
			}
			Object config = afkConfig.invoke(null);
			Object mode = config == null ? null : afkMode.get(config);
			return mode == null || mode instanceof Enum<?> m && m.name().equals("NORMAL");
		} catch (ReflectiveOperationException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Ji AFK Cinematic: couldn't read its idle camera ({})", e.toString());
			afkState = null;
			return false;
		}
	}
}
