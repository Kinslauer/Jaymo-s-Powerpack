package com.jaymospowers.client.power.nanite;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.power.nanite.mixin.HudAccessor;
import com.jaymospowers.power.nanite.compat.SkinDeep;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.WorldPowers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Our side of the game with Skin Deep installed too (see compat.SkinDeep for the rules):
 * <ul>
 * <li>While Skin Deep is drawing a player (its swarm, or one of its forms), our cubes step aside; and while it takes
 *     the picture of a body it builds its swarm from, it sees the plain body, not our cubes (so its swarm works).</li>
 * <li>While its swarm is on, our keys and gestures wait (said once, if one's pressed).</li>
 * <li>Our keys that would share a letter with Skin Deep's (V, J, B and H) move to K, U, Y and M.</li>
 * <li>When Skin Deep says one of its powers isn't available, and it's nanites that are missing, we say so.</li>
 * </ul>
 * Skin Deep is reached by name only; if anything isn't found, everything here just stays out of the way.
 */
public final class SkinDeepLook {
	private SkinDeepLook() {
	}

	private static @Nullable MethodHandle capturing;
	private static @Nullable MethodHandle hidesModel;
	private static @Nullable KeyMapping toggleKey;
	private static boolean ready;
	private static long lastHint;

	private static void find() {
		ready = true;
		if (!SkinDeep.LOADED) {
			return;
		}
		final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			capturing = lookup.findStatic(Class.forName("fr.skindeep.client.swarm.BodyCapture"), "isCapturing", MethodType.methodType(boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			NaniteBody.LOG.warn("[nanotech] Skin Deep's body capture wasn't found (another version?): {}", e.toString());
		}
		try {
			hidesModel = lookup.findStatic(Class.forName("fr.skindeep.client.form.Forms"), "hidesModel", MethodType.methodType(boolean.class, Player.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			NaniteBody.LOG.warn("[nanotech] Skin Deep's forms weren't found (another version?): {}", e.toString());
		}
		try {
			toggleKey = (KeyMapping) Class.forName("fr.skindeep.client.KeyBindings").getField("TOGGLE_FORM").get(null);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			toggleKey = null;
		}
	}

	/** Is Skin Deep taking the picture of a body right now (it has to see the plain body, not our cubes)? */
	public static boolean capturing() {
		if (!ready) {
			find();
		}
		final MethodHandle handle = capturing;
		if (handle == null) {
			return false;
		}
		try {
			return (boolean) handle.invokeExact();
		} catch (Throwable e) {
			capturing = null;
			return false;
		}
	}

	/** Is Skin Deep in charge of this player's body (its swarm on, or one of its forms showing)? Our keys and gestures wait. */
	public static boolean takesOver(final Player player) {
		return SkinDeep.LOADED && (SkinDeep.swarmOn(player) || drawsBody(player));
	}

	/**
	 * Is Skin Deep drawing this player's body right now (its swarm, one of its forms, or the change into or out of
	 * one)? Then our cubes step aside. (Just switched on, the swarm only shows once it has its picture of the body:
	 * until then our cubes stay, rather than the plain body showing for a moment.)
	 */
	public static boolean drawsBody(final Player player) {
		if (!SkinDeep.LOADED) {
			return false;
		}
		if (!ready) {
			find();
		}
		final MethodHandle handle = hidesModel;
		if (handle == null) {
			return false;
		}
		try {
			return (boolean) handle.invokeExact(player);
		} catch (Throwable e) {
			hidesModel = null;
			return false;
		}
	}

	/** Our keys whose letter Skin Deep uses too, with the letter each had before (they move when Skin Deep is installed). */
	private static KeyMapping[] moved() {
		return new KeyMapping[] {NanoInput.SCAN_KEY, NanoInput.SIZE_KEY, NanoInput.EMOTE_KEY, NanoInput.DECOY_KEY};
	}

	/** The letters they had before (as the game saves them). */
	private static final String[] BEFORE = {"key.keyboard.v", "key.keyboard.j", "key.keyboard.b", "key.keyboard.h"};

	/** The default letter for one of our keys: away from Skin Deep's when it's installed. */
	public static int key(final int usual, final int withSkinDeep) {
		return SkinDeep.LOADED ? withSkinDeep : usual;
	}

	/**
	 * On joining a world: a key of ours still on the letter it had before Skin Deep was installed (never changed by the
	 * player), that Skin Deep now uses too, moves to its new letter, and the player is told once.
	 */
	public static void settleKeys(final Minecraft minecraft) {
		if (!SkinDeep.LOADED || minecraft.player == null) {
			return;
		}
		final KeyMapping[] ours = moved();
		final List<String> said = new ArrayList<>();
		for (int i = 0; i < ours.length; i++) {
			final KeyMapping key = ours[i];
			final String old = BEFORE[i];
			if (!key.saveString().equals(old) || key.isDefault()) {
				continue;
			}
			boolean shared = false;
			for (KeyMapping other : minecraft.options.keyMappings) {
				if (other.getName().startsWith("key.skindeep") && other.saveString().equals(old)) {
					shared = true;
				}
			}
			if (shared) {
				key.setKey(key.getDefaultKey());
				said.add(Component.translatable(key.getName()).getString() + ": " + key.getTranslatedKeyMessage().getString());
			}
		}
		if (said.isEmpty()) {
			return;
		}
		KeyMapping.resetMapping();
		minecraft.options.save();
		NaniteBody.LOG.info("[nanotech] moved keys away from Skin Deep's: {}", said);
		minecraft.gui.hud.getChat().addClientSystemMessage(Txt.t("skindeep.keys_moved",
			"Nanites moved some keys so they don't share Skin Deep's: %s", String.join(", ", said)).withStyle(ChatFormatting.AQUA));
	}

	/**
	 * While Skin Deep's swarm is on: our key presses are let go of (so they don't all happen at once when the swarm
	 * ends), and if there were any, the player is told how to get back to the nanite body.
	 */
	public static void letKeysGo(final Minecraft minecraft, final LocalPlayer player) {
		boolean pressed = false;
		for (KeyMapping key : NanoInput.ALL_KEYS) {
			if (key == NanoInput.MENU_KEY) {
				continue; // the powers screen still opens
			}
			while (key.consumeClick()) {
				pressed = true;
			}
		}
		if (pressed && player.tickCount - lastHint > 40) {
			lastHint = player.tickCount;
			final KeyMapping toggle = toggleKey;
			minecraft.gui.hud.setOverlayMessage(Txt.t("skindeep.wait_for_swarm", "Nanotech powers wait while Skin Deep's swarm is on (%s to leave it)",
				toggle != null ? toggle.getTranslatedKeyMessage() : Component.literal("V")), false);
		}
	}

	/**
	 * Each tick: if Skin Deep has just said one of its powers isn't available to you, and the reason is missing nanites,
	 * say that instead.
	 */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (!SkinDeep.LOADED || player == null || !NanoInput.worldHasMod()) {
			return;
		}
		final Component message = ((HudAccessor) minecraft.gui.hud).nanotech$getOverlayMessage();
		if (message == null || !(message.getContents() instanceof TranslatableContents said) || !said.getKey().equals("skindeep.msg.ability_unavailable")
			|| said.getArgs().length == 0) {
			return;
		}
		final Object what = said.getArgs()[0];
		final Component power = what instanceof Component c ? c : Component.literal(String.valueOf(what));
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		if (state.absorbed() && SkinDeep.deliberate(state.form())) {
			// the swarm waits while you're in one of our forms
			minecraft.gui.hud.setOverlayMessage(Txt.t("skindeep.wait_for_form", "%s waits until you're back in your normal shape", power), false);
		} else if (!state.absorbed() && !WorldPowers.skinDeepOpen && !player.isCreative() && !player.isSpectator()) {
			minecraft.gui.hud.setOverlayMessage(Txt.t("skindeep.needs_nanites", "%s needs nanites: take some in to unlock Skin Deep's big powers", power), false);
		}
	}
}
