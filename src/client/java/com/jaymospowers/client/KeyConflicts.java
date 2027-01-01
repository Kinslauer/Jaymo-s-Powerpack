package com.jaymospowers.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The power keys (R, G, V, B, C, Z, X, H) belong to the powers. Once per install, anything else in the pack still on
 * one of them (at its default) is moved to a free key, or unbound. After that, players' own rebinds are never touched.
 * JEI's hover keys are the exception: R over an item shows its recipe and A bookmarks it, set once per install whatever
 * they were on. They only act over an item in an open screen, so they never clash with R the power key. YDM's Weapon
 * Master's settings key (Y, now the technique wheel) is unbound once per install for everyone. The narrator's Ctrl+B hotkey
 * (B is the fourth ability key) is switched off ({@link #narratorHotkeyOff}) and the F3 debug keys are mended
 * ({@link #mendDebugKeys}) at every start.
 */
final class KeyConflicts {
	/**
	 * Bump to run the move again (for a new clash in a later pack version). v2 (0.9.23): Camera Utils' zoom, on Z (the
	 * pack zooms with OK Zoomer). v3 (0.10.65): Traveler Tool Belt on R; Shoulder Surfing's free look on Left Alt (OK
	 * Zoomer's zoom) and swap shoulder on U (Kingdoms' werewolf shift). v4 (0.11.74): Kingdoms' night gifts take O and
	 * P, so swap shoulder goes on to the full stop (from U or O) and the social interactions screen comes off P. v5 (0.17.46):
	 * Y holds the Z Fighter technique wheel, so Kingdoms' Combat Art key goes on mouse side button 1. v6 (RPG Series):
	 * Spell Engine's "use the item, not the spell" key starts on Left Alt (OK Zoomer's zoom), so it goes on mouse side
	 * button 2. v7 (0.20.65): OK Zoomer's zoom comes off Left Alt (Andy: "alt should be roll"); double-tap-and-hold Sneak
	 * zooms instead ({@code SneakZoom}). v8: Simple Voice Chat's menu sat on V (it opens a screen, which ate every power's V:
	 * Resonance's Echolocation never fired), so it goes on F7 (no vanilla key, not even an F3 combo, uses it); its group
	 * screen (G) and hide-icons (H) keys are unbound, both being buttons in that menu. v9: Andy wants the front camera on F7,
	 * so it moves there from F6 and the voice chat menu takes F6. v10: Take a Seat's sit key comes off X (Andy: "move those
	 * to our sit button"; our Sit key plays its poses, {@code TakeASeatPoses}). v11: Auto HUD's "Toggle dynamic HUD" sat on H,
	 * so opening the character menu also switched Auto HUD on or off; it comes off H (unbound, Controls can set it again).
	 * v12: TACZ's "Open TAC Config" sat on T, so T opened the gun config screen instead of chat (the Deck's first start,
	 * 2026-11-24); it comes off T (unbound, its settings are in Mod Menu).
	 * v13: Dibs! (a CC0 pick) locates a bound villager's bed or workstation on V, the third ability key; it comes off V
	 * (unbound, Controls can set it again).
	 * v14: Combo Clash (shipped unchanged) puts its combat mode on G, the second ability key, so it goes on the grave key
	 * (`, left of 1); its dash and evasive go from Q (drop) on to Left Alt, our dodge key, which steps aside in its combat
	 * mode ({@code FightingClient}); its "Move HUD" key comes off H, the character menu (unbound, Controls can set it).
	 * v15: Andy (2026-11-28): "move blocking to f as well". F is the guard key now ({@code GuardKeyClient}, with Combo
	 * Clash's block on it too), so vanilla's swap-hands comes off F (unbound, Controls can set it again).
	 * v16: everyone's toolbelt menu ({@code ToolbeltScreen}) takes Caps Lock and shows a worn Traveler Tool Belt's slots
	 * too, so the belt mod's own menu key comes off Caps Lock (or R) (unbound, Controls can set it again).
	 * v17: Andy (2026-12-02): "FPV is broken again". First-person Model's "Toggle Firstperson" sat on F5, the game's own
	 * camera key, so every press of F5 also switched your first-person body on or off: back in first person after an odd
	 * number of presses it was off, and you saw the game's plain arm instead of your body. It comes off F5 (unbound,
	 * Controls can set it again). Andy then asked what F6 was on: four things at once (the game's debug options, Kingdoms'
	 * formation shape, Thunderclap and Scholar's import book), and said "Unbind them all"; each comes off F6 (unbound). A
	 * hint naming one of them now asks for a key ({@code UnboundKeyAsk}).
	 * v18: Andy (2026-12-04) put the toolbelt on Tab and took the player list off it: a tap swaps with the belt's last thing,
	 * held it opens the menu ({@code ToolbeltScreen}). The toolbelt moves from Caps Lock to Tab, and the game's player list
	 * comes off Tab (unbound, Controls can set it again).
	 * v19: Field Guide joins the pack and opens from the H menu's World plates (Andy, 2026-12-08); its own open key comes
	 * off B, where our keys already sit (unbound, Controls can set it again).
	 * v20: Andy (2026-12-11): "F outside combat mode should always swap hands". Vanilla's swap-hands, unbound by v15, goes
	 * back on F beside the guard key; {@code GuardKeyClient} spends its presses in combat mode, where F is the guard's.
	 * v21: Andy (2026-12-16) put the new Wheel pick key ({@code MeditateClient}) on Left Ctrl and chose that the moves
	 * reading the sprint key work while you're running instead ({@code Running}). The game's sprint comes off Left Ctrl
	 * on to Right Ctrl, so toggle sprint still has a key; a double tap of W sprints as ever.
	 * v22: Andy (2026-12-18): "/ should be the default way to open chat, T is unbound from chat and now inspects
	 * everywhere. including the held weapon." Chat goes on /, the command key that sat there comes off (/ opens chat,
	 * where a / starts a command anyway), and TaCZ's gun inspect comes off H (the character menu) on to T beside our
	 * Inspect key ({@code GunKeys}). TaCZ's crawl comes off C, the ascended ability (his pick: the gun keeps R, G, V and Z
	 * from the powers while it's out, not C).
	 * v23: Andy (2026-12-21): "we still need a combat mode toggle". Combat mode's switch comes back on Caps Lock
	 * ({@code FightingClient}), from the grave key it had before (the backpack's now) or wherever it was left, so Kingdoms'
	 * walk slowly comes off Caps Lock (unbound, Controls can set it again).
	 * v24: Andy's UI overhaul picks (2026-12-30): Caps Lock holds Glance ({@code client.hud.Glance}), and "Combat mode can
	 * stay on tab" (a tap of Tab toggles it), so combat mode's own key comes off Caps Lock (unbound, Controls can set it).
	 * v25: Simple Voice Chat mutes the microphone on M, the journal, and switches itself off on N, Xaero's new waypoint. Until
	 * its first-run questions are answered any of its keys opens them instead, so a new player's first M showed those and
	 * not the journal. Both come off (unbound, Controls can set them again), being buttons in its own menu (F6).
	 * v26: the belt's throw and the quiver's next arrowhead were given the mouse's side buttons by the numbers the game used
	 * before it counted buttons anew: the throw sat on right click, so every right click with a belt on threw something, and the
	 * quiver on the first side button. Each goes on to the button it was meant for.
	 */
	private static final String MARKER = "jaymospowers-keys-v26";

	/** Key mapping name → where it goes (unknown = unbound), applied only while it's still on {@code from} (or one of several, split by |). */
	private record Move(String from, String to) {
	}

	private static final Map<String, Move> MOVES = Map.ofEntries(
		Map.entry("gui.xaero_new_waypoint", new Move("key.keyboard.b", "key.keyboard.n")),
		Map.entry("gui.xaero_enlarge_map", new Move("key.keyboard.z", "key.keyboard.m")),
		Map.entry("key.pantryforblockheads.your_key", new Move("key.keyboard.b", "key.keyboard.k")),
		Map.entry("key.fieldguide.open", new Move("key.keyboard.b", "key.keyboard.unknown")),
		Map.entry("key.ok_zoomer.zoom", new Move("key.keyboard.c|key.keyboard.left.alt", "key.keyboard.unknown")),
		Map.entry("key.quickActions", new Move("key.keyboard.g", "key.keyboard.j")),
		Map.entry("key.saveToolbarActivator", new Move("key.keyboard.c", "key.keyboard.unknown")),
		Map.entry("key.loadToolbarActivator", new Move("key.keyboard.x", "key.keyboard.unknown")),
		Map.entry("key.camerautils.zoom", new Move("key.keyboard.z", "key.keyboard.unknown")),
		Map.entry("key.travelertoolbelt.open_toolbelt", new Move("key.keyboard.r|key.keyboard.caps.lock", "key.keyboard.unknown")),
		Map.entry("key.shouldersurfing.free_look", new Move("key.keyboard.left.alt", "key.keyboard.right.alt")),
		Map.entry("key.shouldersurfing.swap_shoulder", new Move("key.keyboard.u|key.keyboard.o", "key.keyboard.period")),
		Map.entry("key.socialInteractions", new Move("key.keyboard.p", "key.keyboard.unknown")),
		Map.entry("key.jaymoskingdoms.combat_art", new Move("key.keyboard.y", "key.mouse.4")),
		Map.entry("key.jaymospowers.belt_throw", new Move("key.mouse.right", "key.mouse.4")),
		Map.entry("key.jaymospowers.quiver_next", new Move("key.mouse.4", "key.mouse.5")),
		Map.entry("keybindings.spell_engine.bypass_spell_hotbar", new Move("key.keyboard.left.alt", "key.mouse.5")),
		Map.entry("key.voice_chat", new Move("key.keyboard.v|key.keyboard.f7", "key.keyboard.f6")),
		Map.entry("key.jaymospowers.front_camera", new Move("key.keyboard.f6", "key.keyboard.f7")),
		Map.entry("key.voice_chat_group", new Move("key.keyboard.g", "key.keyboard.unknown")),
		Map.entry("key.hide_icons", new Move("key.keyboard.h", "key.keyboard.unknown")),
		Map.entry("key.mute_microphone", new Move("key.keyboard.m", "key.keyboard.unknown")),
		Map.entry("key.disable_voice_chat", new Move("key.keyboard.n", "key.keyboard.unknown")),
		Map.entry("key.takeaseat.sit", new Move("key.keyboard.x", "key.keyboard.unknown")),
		Map.entry("key.autohud.toggle-hud", new Move("key.keyboard.h", "key.keyboard.unknown")),
		Map.entry("key.tacz.open_config.desc", new Move("key.keyboard.t", "key.keyboard.unknown")),
		Map.entry("key.dibs.locate_owner", new Move("key.keyboard.v", "key.keyboard.unknown")),
		Map.entry("key.swapOffhand", new Move("key.keyboard.unknown", "key.keyboard.f")),
		Map.entry("key.firstperson.toggle", new Move("key.keyboard.f5", "key.keyboard.unknown")),
		Map.entry("key.debug.debugOptions", new Move("key.keyboard.f6", "key.keyboard.unknown")),
		Map.entry("key.jaymoskingdoms.formation_shape", new Move("key.keyboard.f6", "key.keyboard.unknown")),
		Map.entry("key.jaymospowers.web_clap", new Move("key.keyboard.f6", "key.keyboard.unknown")),
		Map.entry("key.scholar.import_book", new Move("key.keyboard.f6", "key.keyboard.unknown")),
		Map.entry("key.jaymospowers.toolbelt", new Move("key.keyboard.caps.lock", "key.keyboard.tab")),
		Map.entry("key.playerlist", new Move("key.keyboard.tab", "key.keyboard.unknown")),
		Map.entry("key.sprint", new Move("key.keyboard.left.control", "key.keyboard.right.control")),
		Map.entry("key.chat", new Move("key.keyboard.t", "key.keyboard.slash")),
		Map.entry("key.command", new Move("key.keyboard.slash", "key.keyboard.unknown")),
		Map.entry("key.tacz.inspect.desc", new Move("key.keyboard.h", "key.keyboard.t")),
		Map.entry("key.tacz.crawl.desc", new Move("key.keyboard.c", "key.keyboard.unknown")),
		Map.entry("key.jaymospowers.combat_mode", new Move("key.keyboard.caps.lock", "key.keyboard.unknown")),
		Map.entry("key.jaymoskingdoms.slow_pace", new Move("key.keyboard.caps.lock", "key.keyboard.unknown")));

	/**
	 * Bump to set JEI's hover keys again. v1 (0.11.15): showRecipe had come unbound in Andy's profile. v2 (0.11.31):
	 * a left click shows an item's recipe and a right click its uses, wherever JEI's mouse keys had got to.
	 */
	private static final String JEI_MARKER = "jaymospowers-jei-keys-v2";

	/** JEI key mapping name → its key, set once per install whatever it was. */
	private static final Map<String, String> JEI_KEYS = Map.of(
		"key.jei.showRecipe", "key.keyboard.r",
		"key.jei.showRecipe2", "key.mouse.left",
		"key.jei.showUses2", "key.mouse.right",
		"key.jei.bookmark", "key.keyboard.a");

	/**
	 * Bump to unbind Hold My Items' keys again. v1: its Inspect sat on C, the ascended ability; it only draws the plain
	 * fishing rod here (client/fishing/HoldMyItems) and T inspects everything, so it starts unbound, as do its animation
	 * editor (F8) and debug tables (F9). Controls can set them again.
	 */
	private static final String HOLD_MY_ITEMS_MARKER = "jaymospowers-holdmyitems-keys-v1";

	/** Hold My Items' key mappings, unbound once per install whatever they were on. */
	private static final Map<String, String> HOLD_MY_ITEMS_KEYS = Map.of(
		"key.holdmyitems.inspect", "key.keyboard.unknown",
		"key.hmi_animation_editor.open", "key.keyboard.unknown",
		"key.holdmyitems.debug_tables", "key.keyboard.unknown");

	/** Bump to unbind YDM's Weapon Master again. v1 (0.11.22): its Open Settings key sat on Y. */
	private static final String WEAPON_MASTER_MARKER = "jaymospowers-weaponmaster-keys-v1";

	/** YDM's Weapon Master key mappings, unbound once per install whatever they were on. */
	private static final Map<String, String> WEAPON_MASTER_KEYS = Map.of(
		"key.weaponmaster_ydm.opengui", "key.keyboard.unknown");

	/**
	 * Bump to move Ember's Atlas's keys again. v1 (Andy, 2026-12-23, "Build it"): its world map comes off M (the journal)
	 * on to N, and its new marker (B, the fourth ability key), enlarge minimap (Z, mode), marker list (U, the werewolf shift)
	 * and ping (middle mouse, lock-on) keys start unbound; Controls can set them again.
	 */
	private static final String EMBERS_ATLAS_MARKER = "jaymospowers-embersatlas-keys-v1";

	/** Where an Ember's Atlas key goes when it's still on one of ours: its key now → where it goes (unknown = unbound). */
	private static final Map<String, String> EMBERS_ATLAS_MOVES = Map.of(
		"key.keyboard.m", "key.keyboard.n",
		"key.keyboard.b", "key.keyboard.unknown",
		"key.keyboard.z", "key.keyboard.unknown",
		"key.keyboard.u", "key.keyboard.unknown",
		"key.mouse.middle", "key.keyboard.unknown");

	private KeyConflicts() {
	}

	static void resolveOnce(Minecraft minecraft) {
		mendDebugKeys(minecraft);
		setKeysOnce(minecraft, "jei", JEI_MARKER, JEI_KEYS, "put JEI's Show Recipe on R and left click, Show Uses on right click and Bookmark on A");
		setKeysOnce(minecraft, "weaponmaster_ydm", WEAPON_MASTER_MARKER, WEAPON_MASTER_KEYS, "unbound YDM's Weapon Master keys");
		setKeysOnce(minecraft, "hmi_animations", HOLD_MY_ITEMS_MARKER, HOLD_MY_ITEMS_KEYS, "unbound Hold My Items' keys");
		narratorHotkeyOff(minecraft);
		embersAtlasKeysOnce(minecraft);
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		int moved = 0;
		for (KeyMapping mapping : minecraft.options.keyMappings) {
			Move move = MOVES.get(mapping.getName());
			if (move != null && java.util.Arrays.asList(move.from().split("\\|")).contains(mapping.saveString())) {
				mapping.setKey(InputConstants.getKey(move.to()));
				moved++;
			}
		}
		if (moved > 0) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		try {
			Files.writeString(marker, "Jaymo's Powers moved " + moved + " clashing key binding(s) off the power keys. Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't write {}", marker, e);
		}
	}

	/**
	 * Andy (2026-12-11): "my f3+f4 mode switcher doesnt work". Every F3 combo (F3+F4 game modes, F3+B, F3+G, F3+T...)
	 * needs the debug modifier held, and his had no key, so none of them did anything; what unbound it is unknown. And
	 * Debug Options sat on F4 with the game mode switcher (v17 had unbound it; most likely {@link UnboundKeyAsk} then asked
	 * for a key for it, as the F3 screen names it, and got F4): F3+F4 opened the switcher and Debug Options at once,
	 * the second closing the first. Checked at every start, as neither is ever wanted: a debug modifier with no key goes
	 * back on its own key (F3), and Debug Options sharing the game mode switcher's key comes off it (unbound).
	 */
	private static void mendDebugKeys(Minecraft minecraft) {
		KeyMapping modifier = minecraft.options.keyDebugModifier;
		KeyMapping debugOptions = minecraft.options.keyDebugDebugOptions;
		boolean changed = false;
		if (modifier.isUnbound()) {
			modifier.setKey(modifier.getDefaultKey());
			changed = true;
			com.jaymospowers.JaymosPowers.LOGGER.info("The debug modifier had no key, so F3 combos did nothing; it's back on {}", modifier.saveString());
		}
		if (!debugOptions.isUnbound() && debugOptions.same(minecraft.options.keyDebugSwitchGameMode)) {
			debugOptions.setKey(InputConstants.UNKNOWN);
			changed = true;
			com.jaymospowers.JaymosPowers.LOGGER.info("Debug Options shared the game mode switcher's key; it's unbound now");
		}
		if (changed) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
	}

	/**
	 * Switches off the narrator's Ctrl+B hotkey, which goes off by accident with B an ability key. Checked at every start: done once
	 * per install, it came back on with a reset options file. The narrator itself is still there in Accessibility Settings.
	 */
	private static void narratorHotkeyOff(Minecraft minecraft) {
		if (minecraft.options.narratorHotkey().get()) {
			minecraft.options.narratorHotkey().set(false);
			minecraft.options.save();
		}
	}

	/**
	 * Moves Ember's Atlas's keys off ours once per install ({@link #EMBERS_ATLAS_MOVES}). Its key names weren't known when
	 * this was written, so its keys are found by name ("embersatlas" in it) or by their Controls heading ("Ember's
	 * Atlas"), and each one found is logged, so a later version can name them.
	 */
	private static void embersAtlasKeysOnce(Minecraft minecraft) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(EMBERS_ATLAS_MARKER);
		if (!FabricLoader.getInstance().isModLoaded("embersatlas") || Files.exists(marker)) {
			return;
		}
		int moved = 0;
		for (KeyMapping mapping : minecraft.options.keyMappings) {
			boolean ours = mapping.getName().toLowerCase(java.util.Locale.ROOT).contains("embersatlas")
				|| mapping.getCategory().label().getString().replace("'", "").contains("Embers Atlas");
			if (!ours) {
				continue;
			}
			com.jaymospowers.JaymosPowers.LOGGER.info("Ember's Atlas key {} on {}", mapping.getName(), mapping.saveString());
			String to = EMBERS_ATLAS_MOVES.get(mapping.saveString());
			if (to != null) {
				mapping.setKey(InputConstants.getKey(to));
				moved++;
			}
		}
		if (moved > 0) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		try {
			Files.writeString(marker, "Jaymo's Powers moved " + moved + " of Ember's Atlas's keys off the pack's (world map to N, the rest unbound). Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't write {}", marker, e);
		}
	}

	/** Sets each of {@code keys} once per install (marker file), whatever it was on, if {@code modId} is loaded. */
	private static void setKeysOnce(Minecraft minecraft, String modId, String markerName, Map<String, String> keys, String what) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(markerName);
		if (!FabricLoader.getInstance().isModLoaded(modId) || Files.exists(marker)) {
			return;
		}
		int set = 0;
		for (KeyMapping mapping : minecraft.options.keyMappings) {
			String key = keys.get(mapping.getName());
			if (key != null && !mapping.saveString().equals(key)) {
				mapping.setKey(InputConstants.getKey(key));
				set++;
			}
		}
		if (set > 0) {
			KeyMapping.resetMapping();
			minecraft.options.save();
		}
		try {
			Files.writeString(marker, "Jaymo's Powers " + what + " (" + set + " changed). Delete this file to do it again.\n");
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't write {}", marker, e);
		}
	}
}
