package com.jaymospowers.client;

import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * What each key does for a power right now, for the powers screen (H). Lang
 * {@code power.jaymospowers.<p>.key.<slot>} is the plain line; a state's own line, when the power has one, wins:
 * the power's own state first ({@link Power#statusSuffix}, e.g. {@code .symbiote_ascended}, then {@code .symbiote}),
 * then {@code .ascended_corrupted}, {@code .corrupted}, {@code .ascended}. An empty line means the key does nothing in
 * that state. Slots: {@code ability_1}-{@code ability_4} (R G V B), {@code mode} (Z), {@code ultimate} (C, only once
 * it answers), {@code special} (X). Every line gets the bound keys as arguments, so it can name them: %1$s-%4$s are
 * R G V B, %5$s Z, %6$s C and %7$s X. Each line's {@code .name} (e.g. {@code .key.ability_1.corrupted.name}) is its
 * short name, for the screen's rows and the unlock title; a line without one shows its text cut short.
 */
public final class KeyGuide {
	static final int COLOR_TEXT = 0xFFFFFFFF;
	static final int COLOR_DIM = 0xFFA8A8B8;
	static final int COLOR_STARTER = 0xFFE8D8A0;
	static final int COLOR_ULTIMATE = com.jaymospowers.client.UiStyle.GOLD;
	static final int COLOR_SPECIAL = 0xFF9FD8FF;
	/** {@link Line#slot} for a line that isn't one of the power's own keys. */
	static final String OTHER = "other";
	/** The X key is shared: Web's symbiote menu, Wind's Tempest Kick and Cyclone. */
	private static final String SPECIAL_KEY = "key.jaymospowers.web_symbiote";
	/** (0.11.87) The Rig's lines (shown while you wear or have parked a Rig). */
	static final int COLOR_RIG = 0xFF5FE6FF;
	/** The nanites' lines: amethyst. */
	static final int COLOR_NANITES = 0xFFC68BFF;

	/**
	 * The nanites' powers, after the power's and the Rig's, the way the Rig's show (Andy's nanite pick Q11): one line for
	 * each power your nanites have opened, with how you start it (its key, or the nanite wheel on the ] wheel's Powers
	 * ring) and what it does, from the nanites' own guide.
	 */
	private static void nanites(List<Line> lines, Player player) {
		if (!com.jaymospowers.power.nanite.form.NanoAttachments.get(player).absorbed()) {
			return;
		}
		for (com.jaymospowers.client.power.nanite.PowerGuide.Power power : com.jaymospowers.client.power.nanite.PowerGuide.powers()) {
			if (!com.jaymospowers.power.nanite.form.NanoOpening.open(player, power.bit())) {
				continue;
			}
			lines.add(new Line(Component.literal(power.how()), Component.literal(power.name()), Component.literal(power.more()), COLOR_NANITES, false, OTHER));
		}
	}

	/** (0.12.3) The costume's mask key's line (shown while you wear a costume with a head piece). */
	static final int COLOR_COSTUME = 0xFFE89AC4;

	/**
	 * One key's line: the key's name, the ability's short name (null if it has none), what it does, its colour, and
	 * (0.15.147) which key it is: {@code ability_1}-{@code ability_4}, {@code mode}, {@code ultimate}, {@code special},
	 * or {@code other} (the starter while passive, the Rig's and the costume's lines).
	 */
	public record Line(Component key, @Nullable Component name, Component text, int color, boolean locked, String slot, String lang) {
		/** A line with no lang key of its own (the nanites'). */
		Line(Component key, @Nullable Component name, Component text, int color, boolean locked, String slot) {
			this(key, name, text, color, locked, slot, "");
		}

		Component full() {
			return Component.literal("[").append(key).append("] ").append(text);
		}
	}

	/** A resolved line: its text and short name. */
	private record Resolved(Component text, @Nullable Component name, String lang) {
	}

	private KeyGuide() {
	}

	/**
	 * The lines for {@code power}. With a {@code player} (your own power) they follow its state and mastery;
	 * without one (another power's card in creative) they're the plain lines.
	 */
	public static List<Line> lines(Power power, @Nullable Player player) {
		return lines(power, player, null);
	}

	/**
	 * The same, read as if {@code player} had the fate {@code view} (the power guide's fate buttons): its lines follow that
	 * fate instead of theirs, with their own mastery. Null: their own fate.
	 */
	public static List<Line> lines(Power power, @Nullable Player player, Fate.@Nullable State view) {
		String base = "power." + power.id().getNamespace() + "." + power.id().getPath() + ".key.";
		List<String> suffixes = suffixes(power, player, view);
		Object[] args = keyNames();
		List<Line> lines = new ArrayList<>();
		boolean mastering = player != null && !player.isCreative();

		if (mastering && Mastery.starterOnly(player) && Language.getInstance().has(base + "starter")) {
			// a fresh awakening: only the starter, on its key (or always on, if it's passive)
			PowerKey key = power.starterKey();
			lines.add(new Line(key == null ? Component.translatable("screen.jaymospowers.passive") : name(JaymosPowersClient.keyMapping(key)),
				shortName(base + "starter"), Component.translatable(base + "starter", args), COLOR_STARTER, false, key == null ? OTHER : key.id(), base + "starter"));
		}
		for (PowerKey key : PowerKey.values()) {
			Resolved line = resolve(base + key.id(), suffixes, args);
			if (line == null) {
				continue;
			}
			// your own power's locked abilities show greyed out
			boolean locked = mastering && !Mastery.isUnlocked(player, key);
			// (a key that already does something before its ability unlocks, e.g. Web's weblines on B, says what: lang .early)
			Resolved early = locked && power.usableEarly(player, key) ? resolve(base + key.id() + ".early", suffixes, args) : null;
			if (early != null) {
				lines.add(new Line(name(JaymosPowersClient.keyMapping(key)), early.name(), early.text(), COLOR_STARTER, false, key.id(), early.lang()));
				continue;
			}
			lines.add(locked ? locked(name(JaymosPowersClient.keyMapping(key)), key.id(), line.lang())
				: new Line(name(JaymosPowersClient.keyMapping(key)), line.name(), line.text(), COLOR_TEXT, false, key.id(), line.lang()));
		}
		add(lines, power, player, "mode", base, suffixes, args, JaymosPowersClient.modeKey(), COLOR_TEXT, mastering);
		// the C key shows up only once it answers (ascended; some powers' corruption too)
		// (or when the power's own state has its own C line: Darktide's Drown at night)
		String own = player == null ? null : power.statusSuffix(player);
		// (another fate, read in the power guide: C shows when that fate has a C of its own, or is ascended)
		boolean viewed = view != null && (player == null || !sameFate(view, Fate.state(player)));
		Resolved viewUltimate = viewed ? resolve(base + "ultimate", suffixes, args) : null;
		if (viewed ? viewUltimate != null && (view.ascended() || !viewUltimate.lang().equals(base + "ultimate"))
			: player != null && (power.ultimateAnswers(player) || own != null && Language.getInstance().has(base + "ultimate" + own))) {
			// (0.21.37) the C line of a melded Ironpour is the Ultimate's (Foundry Slam), though its R/G/V/B are the shell's
			List<String> ultimateSuffixes = suffixes;
			com.jaymospowers.power.xenoform.XenoForm ultForm = com.jaymospowers.power.xenoform.XenoformState.form(player);
			if (ultForm != null && com.jaymospowers.power.xenoform.XenoformState.ultimate(player) != null && own != null && !own.endsWith("_ultimate")) {
				ultimateSuffixes = new ArrayList<>(suffixes);
				ultimateSuffixes.add(0, "." + ultForm.id + "_ultimate");
			}
			add(lines, power, player, "ultimate", base, ultimateSuffixes, args, JaymosPowersClient.ultimateKey(), COLOR_ULTIMATE, false);
		}
		add(lines, power, player, "special", base, suffixes, args, special(), COLOR_SPECIAL, mastering);
		if (player != null) {
			rig(lines, player);
			nanites(lines, player);
			costume(lines, player);
		}
		return lines;
	}

	/**
	 * (0.11.87) The Rig's keys, after the power's, while a piece is worn or the suit is parked: lang
	 * {@code rig.jaymospowers.key.<line>} (and {@code .name}), with the same key arguments plus the Rig key (%8$s).
	 * A line only shows once the Mind's level has reached it (Andy: nothing shows until you find it).
	 */
	static void rig(List<Line> lines, Player player) {
		if (!com.jaymospowers.rig.Rig.wearsAny(player) && !com.jaymospowers.rig.RigCall.parked(player)) {
			return;
		}
		Object[] names = keyNames();
		Object[] args = java.util.Arrays.copyOf(names, 8);
		Component rigKey = name(com.jaymospowers.client.rig.RigClient.rigKey());
		args[7] = rigKey;
		int level = com.jaymospowers.rig.Rig.level(player);
		boolean powerless = com.jaymospowers.core.Powers.of(player) == null;
		boolean full = com.jaymospowers.rig.Rig.fullSet(player);
		boolean helm = com.jaymospowers.rig.Rig.wears(player, com.jaymospowers.rig.Rig.Piece.HELM);
		if (powerless) {
			if (full) {
				rigLine(lines, "hover", (Component)names[0], args, 1, level);
				rigLine(lines, "palm", (Component)names[1], args, 1, level);
				rigLine(lines, "launcher", (Component)names[2], args, 1, level);
				rigLine(lines, "unibeam", Component.translatable("rig.jaymospowers.key.sneak", names[1]), args, com.jaymospowers.rig.Rig.UNIBEAM_LEVEL, level);
			}
			rigLine(lines, "report", (Component)names[3], args, 1, level);
			if (helm) {
				rigLine(lines, "scan_hold", Component.translatable("rig.jaymospowers.key.hold", names[3]), args, com.jaymospowers.rig.Rig.SCAN_LEVEL, level);
			}
			rigLine(lines, "call", (Component)names[5], args, com.jaymospowers.rig.Rig.CALL_LEVEL, level);
		} else {
			rigLine(lines, "rig", rigKey, args, 1, level);
		}
		// (0.11.110) the radial menu, for everyone
		rigLine(lines, "rig_next", Component.translatable("rig.jaymospowers.key.sneak", rigKey), args, 1, level);
		if (helm) {
			rigLine(lines, "lock", Component.translatable("rig.jaymospowers.key.hold", rigKey), args, com.jaymospowers.rig.Rig.LOCK_LEVEL, level);
		}
		if (full) {
			rigLine(lines, "flight", Component.translatable("rig.jaymospowers.key.double", name(Minecraft.getInstance().options.keyJump)), args,
				com.jaymospowers.rig.Rig.FLIGHT_LEVEL, level);
		}
	}

	/** (0.12.3) The costume's mask key, while you wear a costume with a head piece: lang {@code costume.jaymospowers.key.mask(.off)}. */
	private static void costume(List<Line> lines, Player player) {
		com.jaymospowers.costume.CostumeDesign worn = com.jaymospowers.costume.Costume.worn(player);
		if (worn == null || worn.mask() == com.jaymospowers.costume.CostumeDesign.Mask.NONE) {
			return;
		}
		String base = com.jaymospowers.costume.Costume.unmasked(player) ? "costume.jaymospowers.key.mask.off" : "costume.jaymospowers.key.mask";
		Component piece = Component.translatable("costume.jaymospowers.mask." + worn.mask().getSerializedName());
		lines.add(new Line(name(com.jaymospowers.client.costume.CostumeClient.maskKey()), shortName(base), Component.translatable(base, piece),
			COLOR_COSTUME, false, OTHER, base));
	}

	private static void rigLine(List<Line> lines, String id, Component key, Object[] args, int needs, int level) {
		String base = "rig.jaymospowers.key." + id;
		Component name = shortName(base);
		if (level >= needs) {
			lines.add(new Line(key, name, Component.translatable(base, args), COLOR_RIG, false, OTHER, base));
		}
	}

	private static void add(List<Line> lines, Power power, @Nullable Player player, String slot, String base, List<String> suffixes,
			Object[] args, @Nullable KeyMapping mapping, int color, boolean mastering) {
		Resolved line = resolve(base + slot, suffixes, args);
		if (line == null || mapping == null) {
			return;
		}
		boolean locked = mastering && !power.slotUnlocked(player, slot);
		lines.add(locked ? locked(name(mapping), slot, line.lang()) : new Line(name(mapping), line.name(), line.text(), color, false, slot, line.lang()));
	}

	/** The lang suffixes to try for {@code player}'s state, most specific first, ending with the plain line. */
	private static List<String> suffixes(Power power, @Nullable Player player, Fate.@Nullable State view) {
		List<String> suffixes = new ArrayList<>();
		if (player != null || view != null) {
			// (the power's own state, e.g. Web's symbiote, belongs to the fate it's in; another fate read from the guide goes without it)
			String own = player != null && (view == null || sameFate(view, Fate.state(player))) ? power.statusSuffix(player) : null;
			if (own != null) {
				suffixes.add(own);
				// ".symbiote_ascended" falls back to ".symbiote"
				int cut = own.lastIndexOf('_');
				if (cut > 0) {
					suffixes.add(own.substring(0, cut));
				}
			}
			Fate.State fate = view != null ? view : Fate.state(player);
			if (fate.ascended() && fate.corrupted()) {
				suffixes.add(".ascended_corrupted");
			}
			if (fate.corrupted()) {
				suffixes.add(".corrupted");
			}
			if (fate.ascended()) {
				suffixes.add(".ascended");
			}
		}
		suffixes.add("");
		return suffixes;
	}

	/** Whether two fates read the same: ascended or not, corrupted or not. */
	public static boolean sameFate(Fate.State a, Fate.State b) {
		return a.ascended() == b.ascended() && a.corrupted() == b.corrupted();
	}

	private static Line locked(Component key, String slot, String lang) {
		return new Line(key, Component.translatable("screen.jaymospowers.locked_name"), Component.translatable("message.jaymospowers.locked"), COLOR_DIM, true,
			slot, lang);
	}

	/** The short name for the line {@code key}, or null if it has none. */
	private static @Nullable Component shortName(String key) {
		return Language.getInstance().has(key + ".name") ? Component.translatable(key + ".name") : null;
	}

	/** The most specific line for {@code key}, or null if there's none or it's empty (nothing in this state). */
	private static @Nullable Resolved resolve(String key, List<String> suffixes, Object[] args) {
		Language language = Language.getInstance();
		for (String suffix : suffixes) {
			if (language.has(key + suffix)) {
				return language.getOrDefault(key + suffix).isEmpty() ? null
					: new Resolved(Component.translatable(key + suffix, args), shortName(key + suffix), key + suffix);
			}
		}
		return null;
	}

	/** The bound keys, as arguments for key lines: R G V B, Z, C, X. */
	public static Object[] keyNames() {
		Object[] names = new Object[7];
		for (PowerKey key : PowerKey.values()) {
			names[key.ordinal()] = name(JaymosPowersClient.keyMapping(key));
		}
		names[4] = name(JaymosPowersClient.modeKey());
		names[5] = name(JaymosPowersClient.ultimateKey());
		KeyMapping special = special();
		names[6] = special == null ? Component.literal("X") : name(special);
		return names;
	}

	static Component name(KeyMapping mapping) {
		return mapping.getTranslatedKeyMessage();
	}

	static @Nullable KeyMapping special() {
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (SPECIAL_KEY.equals(mapping.getName())) {
				return mapping;
			}
		}
		return null;
	}
}
