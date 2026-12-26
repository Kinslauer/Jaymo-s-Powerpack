package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.core.Powers;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.locale.Language;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The controls readout for every power (Andy 2026-12-13: "every power should get a controls readout in the top left like
 * swarm does"): a box on the top-left rail, under the power badge, listing what each key does right now, the way the
 * nanites' own hints do ({@code ControlHints}). The rows come from {@link KeyGuide#lines}, so they follow the power's
 * state, fate and mastery (locked keys are left out) and name the keys as they're bound now, rebinds included.
 *
 * <p>Each key line can say what its modified presses do with a {@code .hud} line beside it in lang (e.g.
 * {@code power.jaymospowers.web.key.mode.hud}): entries split by {@code \n}, each {@code keys|does}. In the keys,
 * {@code %1$s}-{@code %14$s} are R G V B, Z, C, X, guard, attack, use, sneak, sprint, jump and the toolbelt key, and
 * {@code {key.jaymospowers.name}} is any other key by its name. An entry whose key isn't bound is left out. A state's
 * own line ({@code .key.ability_3.corrupted}) uses its own {@code .hud}, or the plain line's when both have the same
 * {@code .name}. A line with no {@code .hud} shows one row: its key and short name.
 *
 * <p>Some powers have keys of their own beyond the shared ones (Web's suit arts, the Speedster's, the storm's, the
 * stances): {@link #EXTRAS} adds their rows while they work, from {@code power.jaymospowers.<p>.hud.<id>}.
 *
 * <p>The "Power controls" setting (HUD section): {@code full} (the default: every row, modifiers too), {@code keys} (one
 * row a key) or {@code off}. Saved in {@code config/jaymospowers-controls.properties}.
 */
public final class PowerControls {
	/** The rail row: under the power badge (10) and the swallowed badge (11), over the nanites' hints (13). */
	private static final int ROW = 12;
	private static final int TEXT = 0xFFB8C4CC;
	/** The gun's rows' keys: gunmetal brass. */
	private static final int GUN = 0xFFD8BC84;
	private static final int MAX_DOES = 34;
	private static final String FILE = "jaymospowers-controls.properties", KEY_MODE = "mode";
	private static final Pattern ARG = Pattern.compile("%(\\d+)\\$s");
	private static final Pattern NAMED = Pattern.compile("\\{(key\\.[a-z0-9_.]+)}");

	/** How much the readout shows. */
	public enum Mode {
		FULL, KEYS, OFF;

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** A key of a power's own, beyond R G V B Z C X: shown while {@code works}, from lang {@code power.jaymospowers.<power>.hud.<id>}. */
	private record Extra(String power, String id, Predicate<Player> works) {
	}

	private static final List<Extra> EXTRAS = List.of(
		new Extra("web", "arm", p -> com.jaymospowers.power.web.WebSymbiote.isBonded(p) && com.jaymospowers.power.web.WebSymbioteBody.armUnlocked(p)),
		new Extra("web", "goo", com.jaymospowers.power.web.WebSymbiote::isBonded),
		new Extra("web", "tendrils", com.jaymospowers.power.web.WebSymbiote::isBonded),
		new Extra("web", "brute", com.jaymospowers.power.web.WebSymbiote::bulked),
		new Extra("chrono", "speedster", com.jaymospowers.power.chrono.ChronoSpeed::overclocked),
		new Extra("chrono", "catch", p -> p.getAttached(com.jaymospowers.power.chrono.ChronoMomentum.BLUR) != null),
		new Extra("wind", "storm", com.jaymospowers.power.wind.WindModes::storm),
		new Extra("arsenal", "stances", p -> true),
		new Extra("zfighter", "wheel", p -> true),
		new Extra("zfighter", "scouter", com.jaymospowers.power.zfighter.ZFighterScouter::wearing));

	/** One row: the keys and what they do. */
	private record Row(String keys, String does, int color) {
	}

	private static Mode mode = Mode.FULL;
	private static Mode lastVisible = Mode.FULL;
	private static boolean loaded;
	/** The rows, worked out once a tick (not every frame). */
	private static List<Row> cached = List.of();
	private static int cachedTick = -1;
	private static @Nullable Mode cachedMode;

	private PowerControls() {
	}

	static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, JaymosPowers.id("power_controls"), PowerControls::draw);
	}

	public static Mode mode() {
		if (!loaded) {
			loaded = true;
			load();
		}
		return mode;
	}

	public static void toggle() {
		setMode(mode() == Mode.OFF ? lastVisible : Mode.OFF);
	}

	public static void setMode(Mode to) {
		if (mode() != Mode.OFF) {
			lastVisible = mode;
		}
		loaded = true;
		mode = to;
		Properties props = new Properties();
		props.setProperty(KEY_MODE, to.id());
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: the power controls readout, top left (full / keys / off)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the power controls setting", e);
		}
	}

	private static void load() {
		if (!Files.isRegularFile(file())) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(file())) {
			props.load(in);
			String id = props.getProperty(KEY_MODE, "full").trim();
			for (Mode m : Mode.values()) {
				if (m.id().equals(id)) {
					mode = m;
				}
			}
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the power controls setting; it stays on", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator() || mode() == Mode.OFF || minecraft.debugEntries.isOverlayVisible()) {
			return;
		}
		if (cachedTick != player.tickCount || cachedMode != mode()) {
			cachedTick = player.tickCount;
			cachedMode = mode();
			cached = rows(player, mode() == Mode.FULL);
		}
		List<Row> rows = cached;
		if (rows.isEmpty()) {
			return;
		}
		Font font = minecraft.font;
		int keysWidth = 0;
		int doesWidth = 0;
		for (Row row : rows) {
			keysWidth = Math.max(keysWidth, font.width(row.keys()));
			doesWidth = Math.max(doesWidth, font.width(row.does()));
		}
		int width = keysWidth + 6 + doesWidth + 6;
		int height = rows.size() * 10 + 4;
		int[] at = HudZones.place(HudZones.RAIL, "jaymospowers:power_controls", ROW, width, height);
		if (at == null) {
			return;
		}
		graphics.fill(at[0], at[1], at[0] + width, at[1] + height, HudStyle.PLATE_SOFT);
		int y = at[1] + 3;
		for (Row row : rows) {
			graphics.text(font, row.keys(), at[0] + 3, y, row.color(), true);
			graphics.text(font, row.does(), at[0] + 3 + keysWidth + 6, y, TEXT, true);
			y += 10;
		}
	}

	/** The rows for {@code player} right now: their power's (or, with none, the Rig's), then the power's own extra keys. */
	private static List<Row> rows(Player player, boolean full) {
		List<Row> rows = new ArrayList<>();
		Power power = Powers.of(player);
		List<KeyGuide.Line> lines = new ArrayList<>();
		if (power != null) {
			lines.addAll(KeyGuide.lines(power, player));
		} else {
			KeyGuide.rig(lines, player);
		}
		KeyMapping[] keys = keys();
		// (Andy's gun keys pick, 2026-12-18) with a gun out, a power key the gun has taken is Sneak + that key
		boolean gun = com.jaymospowers.client.armory.GunKeys.active();
		for (KeyGuide.Line line : lines) {
			// (the nanites have their own hints, and a locked key does nothing yet)
			if (line.locked() || line.lang().isEmpty() || line.lang().startsWith("costume.")) {
				continue;
			}
			String hud = full ? hud(line) : null;
			if (hud != null && add(rows, hud, keys, line.color())) {
				continue;
			}
			String name = line.key().getString();
			KeyMapping taken = gun ? taken(name, keys) : null;
			rows.add(new Row(taken == null ? name : name(Minecraft.getInstance().options.keyShift) + " + " + name, does(line), line.color()));
		}
		if (full && power != null) {
			String prefix = "power." + power.id().getNamespace() + "." + power.id().getPath() + ".hud.";
			for (Extra extra : EXTRAS) {
				if (extra.power().equals(power.id().getPath()) && Language.getInstance().has(prefix + extra.id()) && extra.works().test(player)) {
					add(rows, Language.getInstance().getOrDefault(prefix + extra.id()), keys, KeyGuide.COLOR_SPECIAL);
				}
			}
		}
		// (Andy's pick) the gun's own keys under the power's while it's out
		if (gun && !rows.isEmpty()) {
			for (String[] row : com.jaymospowers.client.armory.GunKeys.gunRows()) {
				KeyMapping mapping = KeyMapping.get(row[3]);
				if (mapping != null) {
					rows.add(new Row(name(mapping), cut(row[1]), GUN));
				}
			}
		}
		return rows;
	}

	/** The power key of {@code keys} with this bound name that the gun has taken just now, if any. */
	private static @Nullable KeyMapping taken(String name, KeyMapping[] keys) {
		for (int i = 0; i < 6; i++) {
			KeyMapping mapping = keys[i];
			if (mapping != null && com.jaymospowers.client.armory.GunKeys.shifted(mapping) && name(mapping).equals(name)) {
				return mapping;
			}
		}
		return null;
	}

	/** A one-row line's action: its short name, else its text cut short. */
	private static String does(KeyGuide.Line line) {
		return cut(line.name() != null ? line.name().getString() : line.text().getString());
	}

	private static String cut(String text) {
		return text.length() <= MAX_DOES ? text : text.substring(0, MAX_DOES - 1).stripTrailing() + "…";
	}

	/** The line's {@code .hud}: its own, or the plain line's when that is the same ability (the same short name). */
	private static @Nullable String hud(KeyGuide.Line line) {
		Language language = Language.getInstance();
		if (language.has(line.lang() + ".hud")) {
			return language.getOrDefault(line.lang() + ".hud");
		}
		int key = line.lang().indexOf(".key.");
		if (key < 0) {
			return null;
		}
		int dot = line.lang().indexOf('.', key + 5);
		if (dot < 0) {
			return null;
		}
		String plain = line.lang().substring(0, dot);
		if (!language.has(plain + ".hud")) {
			return null;
		}
		String ownName = language.has(line.lang() + ".name") ? language.getOrDefault(line.lang() + ".name") : null;
		String plainName = language.has(plain + ".name") ? language.getOrDefault(plain + ".name") : null;
		return ownName != null && ownName.equals(plainName) ? language.getOrDefault(plain + ".hud") : null;
	}

	/** The moves on a key line (its {@code .hud}), each {keys as bound now, what it does}; none for a line without one. */
	public static List<String[]> moves(KeyGuide.Line line) {
		String hud = line.lang().isEmpty() ? null : hud(line);
		List<String[]> moves = new ArrayList<>();
		if (hud != null) {
			KeyMapping[] keys = keys();
			for (String entry : hud.split("\n")) {
				int bar = entry.indexOf('|');
				String names = bar < 0 ? null : names(entry.substring(0, bar).trim(), keys, false);
				if (names != null) {
					moves.add(new String[] {names, entry.substring(bar + 1).trim().replace("%%", "%")});
				}
			}
		}
		return moves;
	}

	/** Adds a {@code .hud}'s entries as rows; whether any was added (none: all their keys are unbound). */
	private static boolean add(List<Row> rows, String hud, KeyMapping[] keys, int color) {
		boolean any = false;
		for (String entry : hud.split("\n")) {
			int bar = entry.indexOf('|');
			if (bar < 0) {
				continue;
			}
			String names = names(entry.substring(0, bar).trim(), keys, true);
			if (names != null) {
				rows.add(new Row(names, cut(entry.substring(bar + 1).trim().replace("%%", "%")), color));
				any = true;
			}
		}
		return any;
	}

	/** The entry's keys with their bound names ({@code guns}: as a gun in hand has them now), or null if one of them isn't bound. */
	private static @Nullable String names(String spec, KeyMapping[] keys, boolean guns) {
		StringBuilder out = new StringBuilder();
		Matcher matcher = ARG.matcher(spec);
		int from = 0;
		boolean taken = false, sneak = false;
		while (matcher.find()) {
			int n = Integer.parseInt(matcher.group(1)) - 1;
			KeyMapping mapping = n >= 0 && n < keys.length ? keys[n] : null;
			if (mapping == null || mapping.isUnbound()) {
				return null;
			}
			taken |= guns && n < 6 && com.jaymospowers.client.armory.GunKeys.shifted(mapping);
			sneak |= n == 10;
			out.append(spec, from, matcher.start()).append(name(mapping));
			from = matcher.end();
		}
		out.append(spec.substring(from));
		if (taken) {
			// with the gun out a power's own Sneak + key waits till it's put away; the plain key is Sneak + it now
			if (sneak) {
				return null;
			}
			out.insert(0, name(Minecraft.getInstance().options.keyShift) + " + ");
		}
		String text = out.toString();
		Matcher named = NAMED.matcher(text);
		StringBuilder resolved = new StringBuilder();
		from = 0;
		while (named.find()) {
			KeyMapping mapping = mapping(named.group(1));
			if (mapping == null || mapping.isUnbound()) {
				return null;
			}
			resolved.append(text, from, named.start()).append(name(mapping));
			from = named.end();
		}
		resolved.append(text.substring(from));
		return resolved.toString();
	}

	/** A key's name as bound now, the mouse buttons short. */
	static String name(KeyMapping mapping) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
		if (bound.getType() == InputConstants.Type.MOUSE) {
			switch (bound.getValue()) {
				// (the game numbers mouse buttons as SDL does: 1 the left, 2 the middle, 3 the right)
				case InputConstants.MOUSE_BUTTON_LEFT -> {
					return "LMB";
				}
				case InputConstants.MOUSE_BUTTON_RIGHT -> {
					return "RMB";
				}
				case InputConstants.MOUSE_BUTTON_MIDDLE -> {
					return "MMB";
				}
				default -> {
				}
			}
		}
		return mapping.getTranslatedKeyMessage().getString();
	}

	/** R G V B, Z, C, X, guard, attack, use, sneak, sprint, jump, toolbelt: the keys a {@code .hud} names by number. */
	private static KeyMapping[] keys() {
		Minecraft minecraft = Minecraft.getInstance();
		KeyMapping[] keys = new KeyMapping[14];
		for (PowerKey key : PowerKey.values()) {
			keys[key.ordinal()] = JaymosPowersClient.keyMapping(key);
		}
		keys[4] = JaymosPowersClient.modeKey();
		keys[5] = JaymosPowersClient.ultimateKey();
		keys[6] = KeyGuide.special();
		keys[7] = mapping("key.jaymospowers.guard");
		keys[8] = minecraft.options.keyAttack;
		keys[9] = minecraft.options.keyUse;
		keys[10] = minecraft.options.keyShift;
		keys[11] = minecraft.options.keySprint;
		keys[12] = minecraft.options.keyJump;
		keys[13] = mapping("key.jaymospowers.toolbelt");
		return keys;
	}

	private static @Nullable KeyMapping mapping(String name) {
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (name.equals(mapping.getName())) {
				return mapping;
			}
		}
		return null;
	}
}
