package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.mixin.KeyMappingRawAccess;
import com.jaymospowers.core.Powers;
import com.jaymospowers.rig.Rig;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-18): "Reloading and gun handling should override powers while you have the gun out. for example reload is
 * on R, but it should move to Shift R while you have an ability, so i can still use my guns and powers."
 *
 * <p>With a TaCZ gun in the main hand (our flintlocks and blunderbusses are TaCZ guns too) and a power or a Rig, a power
 * key that shares its key with one of TaCZ's (reload R, fire mode G, melee and zoom V, attachments Z) is the gun's: the
 * power key reads as up. Sneak held as the key goes down makes it the power's again, as the plain key: the power key reads
 * as down for as long as it's held, TaCZ never hears that press, and Sneak is let go of (no crouch, and the server sees
 * the plain key, so a power's own Sneak + key waits until the gun is away). Keys the player rebinds apart share nothing,
 * so nothing changes for them. The key list shows it ({@code PowerControls}).
 *
 * <p>Also here: Andy's "T is unbound from chat and now inspects everywhere. including the held weapon" (the Inspect key,
 * on T: a melee weapon's look-over in the world, a pinned tooltip in a screen; TaCZ's own inspect moves to T for guns,
 * {@code KeyConflicts}), and the ] wheel's Reload.
 */
public final class GunKeys {
	/** TaCZ's key mappings by name, and the key list's word for each ({@code hud.jaymospowers.gun.<word>}). */
	private static final String[] TACZ_NAMES = {"key.tacz.reload.desc", "key.tacz.fire_select.desc", "key.tacz.melee.desc",
		"key.tacz.zoom.desc", "key.tacz.refit.desc", "key.tacz.inspect.desc", "key.tacz.interact.desc", "key.tacz.crawl.desc"};
	private static final String[] TACZ_WORDS = {"reload", "fire_select", "melee", "zoom", "refit", "inspect", "interact", "crawl"};
	/** After the last power key held through Sneak is let go, Sneak stays let go this many ticks (the server hears the release first). */
	private static final int UNSNEAK_AFTER = 3;
	/** How long a Reload picked on the ] wheel waits for the wheel to close. */
	private static final int RELOAD_WAIT = 20;

	private static @Nullable KeyMapping inspectKey;
	private static KeyMapping @Nullable [] tacz;
	private static KeyMapping @Nullable [] power;
	private static boolean[] shared = new boolean[0], latched = new boolean[0], rawWas = new boolean[0];
	private static boolean active;
	private static int unsneak, reloadSoon;
	private static @Nullable Item gunItem;

	private GunKeys() {
	}

	public static void init() {
		inspectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.inspect", InputConstants.KEY_T, JaymosPowersClient.CATEGORY));
		ClientTickEvents.START_CLIENT_TICK.register(GunKeys::start);
		ClientTickEvents.END_CLIENT_TICK.register(GunKeys::end);
	}

	/** The Inspect key (T): a pinned tooltip in screens ({@code TooltipInspect}), the held melee weapon's look-over in the world. */
	public static @Nullable KeyMapping inspectKey() {
		return inspectKey;
	}

	/** A TaCZ gun is in {@code player}'s main hand (TaCZ only fires and reloads from there). */
	public static boolean gunInHand(@Nullable LocalPlayer player) {
		if (player == null) {
			return false;
		}
		if (gunItem == null) {
			gunItem = BuiltInRegistries.ITEM.getValue(Identifier.parse("tacz:modern_kinetic_gun"));
		}
		return gunItem != Items.AIR && player.getMainHandItem().is(gunItem);
	}

	/** The gun has the shared keys right now: a gun in hand, and a power or a Rig whose keys it shares them with. */
	public static boolean active() {
		return active;
	}

	/** {@code mapping} is a power key the gun has taken just now, so a Sneak with it is the power's. */
	public static boolean shifted(KeyMapping mapping) {
		int i = indexOf(mapping);
		return i >= 0 && active && shared[i];
	}

	/**
	 * The power key reads as up: the gun has its key, and Sneak wasn't held as it went down. Called from every
	 * {@link KeyMapping#isDown} ({@code GunKeysMixin}), so it only compares what the tick start worked out.
	 */
	public static boolean heldBack(KeyMapping mapping) {
		if (!active) {
			return false;
		}
		int i = indexOf(mapping);
		return i >= 0 && shared[i] && !latched[i];
	}

	/** Sneak reads as up: a power key is held through it with the gun out, or was let go of a moment ago. */
	public static boolean unsneak() {
		return unsneak > 0;
	}

	/**
	 * TaCZ doesn't hear this key press: Sneak is held and the key is a power key the gun has taken, so the press is the
	 * power's ({@code GunKeysTaczMixin}).
	 */
	public static boolean holdsBackTacz(int key, int scanCode) {
		KeyMapping[] keys = power;
		if (!active || keys == null || !sneakHeld(Minecraft.getInstance())) {
			return false;
		}
		KeyEvent event = new KeyEvent(key, scanCode, 0);
		for (int i = 0; i < keys.length; i++) {
			if (shared[i] && keys[i] != null && keys[i].matches(event)) {
				return true;
			}
		}
		return false;
	}

	/** The gun keys bound now, for the key list: each bound key's name with the words for what it does there. */
	public static List<String[]> gunRows() {
		List<String[]> rows = new ArrayList<>();
		KeyMapping[] keys = taczKeys();
		if (keys == null) {
			return rows;
		}
		for (int i = 0; i < keys.length; i++) {
			KeyMapping key = keys[i];
			if (key == null || key.isUnbound()) {
				continue;
			}
			String word = net.minecraft.network.chat.Component.translatable("hud.jaymospowers.gun." + TACZ_WORDS[i]).getString();
			boolean merged = false;
			for (int j = 0; j < i; j++) {
				if (keys[j] != null && !keys[j].isUnbound() && keys[j].same(key)) {
					for (String[] row : rows) {
						if (row[2].equals(String.valueOf(j))) {
							row[1] = row[1] + " / " + word;
							merged = true;
						}
					}
				}
			}
			if (!merged) {
				rows.add(new String[] {null, word, String.valueOf(i), TACZ_NAMES[i]});
			}
		}
		return rows;
	}

	/** The ] wheel's Reload: once the wheel is shut, as if the reload key were pressed. */
	public static void reloadFromWheel() {
		reloadSoon = RELOAD_WAIT;
	}

	private static void start(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		KeyMapping[] keys = powerKeys();
		boolean ability = player != null && (Powers.of(player) != null || Rig.wearsAny(player));
		active = ability && gunInHand(player) && taczKeys() != null;
		boolean sneak = active && sneakHeld(minecraft);
		boolean any = false;
		for (int i = 0; i < keys.length; i++) {
			KeyMapping key = keys[i];
			shared[i] = active && key != null && sharesGunKey(key);
			boolean raw = key != null && ((KeyMappingRawAccess)key).jaymospowers$rawDown();
			if (raw && !rawWas[i]) {
				latched[i] = sneak;
			} else if (!raw) {
				latched[i] = false;
			}
			rawWas[i] = raw;
			any |= shared[i] && latched[i];
		}
		unsneak = any ? UNSNEAK_AFTER : Math.max(0, unsneak - 1);
		if (reloadSoon > 0) {
			if (minecraft.gui.screen() == null) {
				reloadSoon = 0;
				pressReload(player);
			} else {
				reloadSoon--;
			}
		}
	}

	private static void end(Minecraft minecraft) {
		KeyMapping key = inspectKey;
		if (key == null) {
			return;
		}
		LocalPlayer player = minecraft.player;
		while (key.consumeClick()) {
			// a gun's look-over is TaCZ's own, on the same key
			if (player != null && minecraft.gui.screen() == null && !gunInHand(player)
				&& com.jaymospowers.combat.WeaponShow.inspectable(player) && !com.jaymospowers.combat.CombatStance.fighting(player)) {
				ClientPlayNetworking.send(new com.jaymospowers.combat.WeaponShow.Inspect());
			}
		}
	}

	/** Sneak's key is held down on the keyboard itself (not toggled on), or its mapping is when it's a mouse button. */
	private static boolean sneakHeld(Minecraft minecraft) {
		KeyMapping sneak = minecraft.options.keyShift;
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(sneak);
		if (bound.getType() == InputConstants.Type.KEYBOARD) {
			return bound.getValue() > 0 && InputConstants.isKeyDown(bound.getValue());
		}
		return ((KeyMappingRawAccess)sneak).jaymospowers$rawDown();
	}

	private static boolean sharesGunKey(KeyMapping key) {
		KeyMapping[] keys = taczKeys();
		if (keys == null || key.isUnbound()) {
			return false;
		}
		for (KeyMapping gun : keys) {
			if (gun != null && !gun.isUnbound() && gun.same(key)) {
				return true;
			}
		}
		return false;
	}

	private static int indexOf(KeyMapping mapping) {
		KeyMapping[] keys = power;
		if (keys == null) {
			return -1;
		}
		for (int i = 0; i < keys.length; i++) {
			if (keys[i] == mapping) {
				return i;
			}
		}
		return -1;
	}

	/** The four ability keys, Power Mode and the ascended ability. */
	private static KeyMapping[] powerKeys() {
		KeyMapping[] keys = power;
		if (keys == null || keys[0] == null || keys[4] == null) {
			keys = new KeyMapping[6];
			for (PowerKey key : PowerKey.values()) {
				keys[key.ordinal()] = JaymosPowersClient.keyMapping(key);
			}
			keys[4] = JaymosPowersClient.modeKey();
			keys[5] = JaymosPowersClient.ultimateKey();
			if (shared.length != keys.length) {
				shared = new boolean[keys.length];
				latched = new boolean[keys.length];
				rawWas = new boolean[keys.length];
			}
			power = keys;
		}
		return keys;
	}

	/** TaCZ's key mappings, or null without TaCZ. */
	private static KeyMapping @Nullable [] taczKeys() {
		if (tacz == null) {
			KeyMapping[] keys = new KeyMapping[TACZ_NAMES.length];
			boolean any = false;
			for (int i = 0; i < keys.length; i++) {
				keys[i] = KeyMapping.get(TACZ_NAMES[i]);
				any |= keys[i] != null;
			}
			if (!any) {
				return null;
			}
			tacz = keys;
		}
		return tacz;
	}

	/** TaCZ's reload, as its key press does it (Overhaul's magazine picker and reload queue included). */
	private static void pressReload(@Nullable LocalPlayer player) {
		if (!gunInHand(player)) {
			return;
		}
		try {
			Class<?> reloadKey = Class.forName("com.tacz.guns.client.input.ReloadKey");
			KeyMapping reload = (KeyMapping)reloadKey.getField("RELOAD_KEY").get(null);
			InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(reload);
			if (bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0) {
				Class<?> keyEvent = Class.forName("cn.sh1rocu.tacz.api.event.InputEvent$Key");
				Object event = keyEvent.getConstructor(int.class, int.class, int.class, int.class).newInstance(bound.getValue(), 0, 1, 0);
				reloadKey.getMethod("onReloadPress", keyEvent).invoke(null, event);
			} else {
				reloadKey.getMethod("onReloadControllerPress", boolean.class).invoke(null, true);
			}
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Couldn't reload from the wheel", e);
		}
	}
}
