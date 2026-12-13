package com.jaymospowers.client.guide;

import com.jaymospowers.api.Power;
import com.jaymospowers.client.KeyGuide;
import com.jaymospowers.core.Fate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * What the power guide shows: one entry for each line of the power's keys ({@link KeyGuide}), read for a fate, each with
 * a written paragraph (lang {@code <line>.guide}), the line itself as its exact controls, and its picture's name.
 * <p>
 * A line's paragraph is its own {@code .guide} (a fate's or a state's: {@code power.jaymospowers.gravity.key.ultimate.corrupted.guide}),
 * else the plain line's when the two share a name (the same ability, read for another fate); with neither, the line's own
 * words stand as the paragraph. A paragraph gets more keys than a line can name: %1$s-%7$s as a line's (R G V B Z C X), then
 * %8$s guard, %9$s attack, %10$s use, %11$s sneak, %12$s sprint, %13$s jump and %14$s the toolbelt, each as you have it bound.
 */
public final class GuideBook {
	/** Red on the journal's paper, and its ink, faint ink and the dim of a locked line. */
	public static final int RED = 0xFFB3241B, INK = 0xFF2A1E10, FAINT = 0xFF6E5A42;

	/** The four fates a power can be read in (the guide's fate buttons). */
	public enum View {
		MORTAL(false, false), ASCENDED(true, false), CORRUPTED(false, true), BOTH(true, true);

		final Fate.State state;

		View(boolean ascended, boolean corrupted) {
			this.state = new Fate.State(ascended, corrupted, false, 0);
		}

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** The view that is {@code player}'s own fate. */
		public static View of(@Nullable Player player) {
			if (player == null) {
				return MORTAL;
			}
			Fate.State fate = Fate.state(player);
			return fate.ascended() ? fate.corrupted() ? BOTH : ASCENDED : fate.corrupted() ? CORRUPTED : MORTAL;
		}
	}

	/**
	 * One ability's page: its key, its name, the paragraph (null: locked) and its exact controls (null when the controls are
	 * the paragraph), its colour in the list, whether it's locked, the picture's name and its plain line's picture (to fall
	 * back on), and the name it's remembered by once written ({@link GuideWritten}).
	 */
	public record Entry(String slot, Component key, Component title, @Nullable Component paragraph, @Nullable Component controls, int color,
			boolean locked, String picture, String basePicture, String written) {
	}

	private GuideBook() {
	}

	/** The guide's entries for {@code power} read as {@code view}, with {@code player}'s mastery (null: another power, nothing locked). */
	public static List<Entry> entries(Power power, @Nullable Player player, View view) {
		String prefix = "power." + power.id().getNamespace() + "." + power.id().getPath() + ".key.";
		Language language = Language.getInstance();
		Object[] lineArgs = KeyGuide.keyNames();
		Object[] guideArgs = guideArgs(lineArgs);
		List<Entry> out = new ArrayList<>();
		int nanite = 0;
		for (KeyGuide.Line line : KeyGuide.lines(power, player, view.state)) {
			String lang = line.lang();
			String base = !lang.startsWith(prefix) ? lang : lang.equals(prefix + "starter") ? lang : prefix + line.slot();
			String own = lang.isEmpty() ? "nanite_" + nanite++ : lang.startsWith(prefix) ? lang.substring(prefix.length()) : lang.replace("jaymospowers.key.", "");
			String picture = own.replace('.', '_');
			String basePicture = base.startsWith(prefix) ? base.substring(prefix.length()).replace('.', '_') : picture;
			Component title = line.name() != null ? line.name() : line.key();
			if (line.locked()) {
				out.add(new Entry(line.slot(), line.key(), title, null, null, line.color(), true, picture, basePicture, ""));
				continue;
			}
			String guide = guideKey(language, lang, base);
			Style hand = GuideText.hand(INK);
			Component controls = controls(language, line, lineArgs);
			Component paragraph;
			if (guide != null) {
				paragraph = GuideText.marked(language.getOrDefault(guide), guideArgs, hand, RED);
			} else {
				// no paragraph written: the line's own words, in the hand
				paragraph = !lang.isEmpty() && lang.startsWith(prefix) ? GuideText.marked(language.getOrDefault(lang), lineArgs, hand, RED)
					: GuideText.marked(line.text().getString().replace("%", "%%"), new Object[0], hand, RED);
				controls = null;
			}
			String written = power.id().getPath() + "/" + (lang.isEmpty() ? picture : lang);
			out.add(new Entry(line.slot(), line.key(), title, paragraph, controls, line.color(), false, picture, basePicture, written));
		}
		return out;
	}

	/** The paragraph's lang key for a line, or null: its own, else the plain line's when they name the same ability. */
	private static @Nullable String guideKey(Language language, String lang, String base) {
		if (lang.isEmpty()) {
			return null;
		}
		if (language.has(lang + ".guide")) {
			return lang + ".guide";
		}
		if (!base.equals(lang) && language.has(base + ".guide")
			&& language.getOrDefault(lang + ".name", lang).equals(language.getOrDefault(base + ".name", base))) {
			return base + ".guide";
		}
		return null;
	}

	/** The line's exact words, small under the paragraph, its keys and actions in red. */
	private static Component controls(Language language, KeyGuide.Line line, Object[] lineArgs) {
		Style plain = Style.EMPTY.withColor(FAINT & 0xFFFFFF);
		if (line.lang().startsWith("power.") && language.has(line.lang())) {
			return GuideText.marked(language.getOrDefault(line.lang()), lineArgs, plain, RED);
		}
		return GuideText.marked(line.text().getString().replace("%", "%%"), new Object[0], plain, RED);
	}

	/** A paragraph's keys: a line's seven, then guard, attack, use, sneak, sprint, jump and the toolbelt. */
	static Object[] guideArgs(Object[] lineArgs) {
		Minecraft minecraft = Minecraft.getInstance();
		Object[] args = new Object[14];
		System.arraycopy(lineArgs, 0, args, 0, Math.min(7, lineArgs.length));
		args[7] = named("key.jaymospowers.guard", "F");
		args[8] = minecraft.options.keyAttack.getTranslatedKeyMessage();
		args[9] = minecraft.options.keyUse.getTranslatedKeyMessage();
		args[10] = minecraft.options.keyShift.getTranslatedKeyMessage();
		args[11] = minecraft.options.keySprint.getTranslatedKeyMessage();
		args[12] = minecraft.options.keyJump.getTranslatedKeyMessage();
		args[13] = named("key.jaymospowers.toolbelt", "Tab");
		return args;
	}

	private static Component named(String name, String fallback) {
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (name.equals(mapping.getName())) {
				return mapping.getTranslatedKeyMessage();
			}
		}
		return Component.literal(fallback);
	}

	/** {@code text} as one run of the hand, for a title. */
	public static MutableComponent handed(Component text, int color) {
		return Component.empty().append(text).withStyle(GuideText.hand(color));
	}
}
