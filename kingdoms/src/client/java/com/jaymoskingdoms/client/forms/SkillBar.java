package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.forms.BarLoadout;
import com.jaymoskingdoms.forms.FormSkills;
import com.jaymoskingdoms.forms.Forms;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.spell_engine.client.SpellEngineClient;
import net.spell_engine.client.gui.SpellTooltip;
import net.spell_engine.client.input.Keybindings;
import net.spell_engine.client.input.SpellHotbar;
import net.spell_engine.client.input.WrappedKeybinding;
import net.spell_engine.internals.casting.SpellCast;
import org.jspecify.annotations.Nullable;

/**
 * Spell Engine's skill bar for the Skill Bar page ({@link BeltScreen}): what is on it and what else could be, which key each
 * skill is on, and changing those. Only touched when {@link SpellList#LOADED}.
 */
public final class SkillBar {
	/**
	 * One skill. {@code slot} is its place on the bar (counted from 0), -1 when it isn't there now (hidden, or not with what
	 * is in hand). {@code key} is what fires it, null for none; {@code use}: that is the use key, taken by the first skill.
	 */
	record Row(String id, Component name, boolean hidden, int slot, @Nullable KeyMapping key, boolean use) {
	}

	/** Every skill the bar has offered since joining, so one that needs a lock-on or another weapon can still be arranged. */
	private static final Set<String> SEEN = new LinkedHashSet<>();
	/** What Spell Engine offers right now, before it is arranged. */
	private static List<String> now = List.of();
	/** The bar as it shows now, arranged: its skills in their places. */
	private static List<String> bar = List.of();

	private SkillBar() {
	}

	static void reset() {
		SEEN.clear();
		now = List.of();
		bar = List.of();
	}

	/** Spell Engine's skills as the player arranged them (its bar is filled from this). */
	public static List<SpellCast.Option> arrange(LocalPlayer player, List<SpellCast.Option> options) {
		// (a key on the bar that isn't the player's yet, such as a power move not unlocked, isn't offered)
		List<SpellCast.Option> offered = options.stream().filter(o -> BarKeyDrive.offered(player, Identifier.tryParse(o.id().toString()))).toList();
		now = offered.stream().map(o -> o.id().toString()).toList();
		SEEN.addAll(now);
		List<SpellCast.Option> shown = BarLoadout.of(player).shown(offered, o -> o.id().toString());
		bar = shown.stream().map(o -> o.id().toString()).toList();
		return shown;
	}

	/** The bar as it shows now (skill ids, in their places). */
	public static List<String> bar() {
		return bar;
	}

	/** What Spell Engine offers right now, before it is arranged (a key on the bar only once it is the player's). */
	static List<String> offered() {
		return now;
	}

	/** What fires the bar's place {@code slot} (counted from 0), as the Skill Bar page shows it, or null for none. */
	static @Nullable KeyMapping keyAt(LocalPlayer player, int slot) {
		List<WrappedKeybinding> keys = Keybindings.Wrapped.all();
		if (slot < 0 || slot >= keys.size()) {
			return null;
		}
		Options options = Minecraft.getInstance().options;
		if (slot == 0 && useKey() && SpellHotbar.expectedUseStack(player) == null) {
			return options.keyUse;
		}
		WrappedKeybinding.Unwrapped bound = keys.get(slot).get(options);
		return bound == null ? null : bound.keyBinding();
	}

	/** Every skill to arrange, in the player's order: the bar's, the belt's forms, and what it has offered or they arranged. */
	static List<Row> rows(LocalPlayer player) {
		BarLoadout loadout = BarLoadout.of(player);
		Forms.Book book = Forms.book(player);
		Set<String> ids = new LinkedHashSet<>(now);
		for (String form : book.belt()) {
			if (book.knows(form)) {
				ids.add(FormSkills.spellId(form));
			}
		}
		ids.addAll(SEEN);
		ids.addAll(loadout.order());
		ids.addAll(loadout.hidden());
		// a form off the belt is not the bar's (unless it is on it now, with nothing on the belt fitting the weapon)
		ids.removeIf(id -> {
			String form = FormSkills.formOf(Identifier.tryParse(id));
			return form != null && !now.contains(id) && !book.belt().contains(form);
		});
		Options options = Minecraft.getInstance().options;
		boolean useTaken = SpellHotbar.expectedUseStack(player) != null;
		List<WrappedKeybinding> keys = Keybindings.Wrapped.all();
		List<Row> out = new ArrayList<>();
		int slot = 0;
		for (String id : loadout.sorted(new ArrayList<>(ids), s -> s)) {
			Identifier spell = Identifier.tryParse(id);
			if (spell == null) {
				continue;
			}
			boolean hidden = loadout.hides(id), on = !hidden && now.contains(id);
			KeyMapping key = null;
			boolean use = false;
			if (on && slot < keys.size()) {
				use = slot == 0 && useKey() && !useTaken;
				WrappedKeybinding.Unwrapped bound = use ? null : keys.get(slot).get(options);
				key = use ? options.keyUse : bound == null ? null : bound.keyBinding();
			}
			out.add(new Row(id, Component.translatable(SpellTooltip.spellTranslationKey(spell)), hidden, on ? slot++ : -1, key, use));
		}
		return out;
	}

	/** Spell Engine's own key for a place on the bar (unbound, it falls back to that number key), or null past its last. */
	static @Nullable KeyMapping slotKey(int slot) {
		List<WrappedKeybinding> keys = Keybindings.Wrapped.all();
		return slot < 0 || slot >= keys.size() ? null : keys.get(slot).original;
	}

	/** Whether the first skill takes the use key now, when the held item leaves it free (never in combat mode, {@link CombatBar}). */
	static boolean useKey() {
		return SpellEngineClient.config.spellHotbarUseKey;
	}

	/** Whether the player has the first skill on the use key (out of combat mode), as the Skill Bar page shows it. */
	static boolean useKeyChosen() {
		return CombatBar.useKeyChosen();
	}

	static void useKey(boolean on) {
		CombatBar.chooseUseKey(on, SkillBar::save);
	}

	/** Spell Engine's settings to its file, as they stand. */
	private static void save() {
		try {
			// (AutoConfig is Cloth Config's: by name, so it is never compiled against)
			Object holder = Class.forName("me.shedaniel.autoconfig.AutoConfig").getMethod("getConfigHolder", Class.class)
				.invoke(null, Class.forName("net.spell_engine.config.ClientConfigWrapper"));
			Class.forName("me.shedaniel.autoconfig.ConfigHolder").getMethod("save").invoke(holder);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Spell Engine's use-key setting couldn't be saved; it holds until the game closes", e);
		}
	}

	/** Skill {@code id}'s icon (Spell Engine's), or null. */
	static @Nullable Identifier icon(String id) {
		Identifier spell = Identifier.tryParse(id);
		return spell == null ? null : net.spell_engine.client.util.SpellRender.iconTexture(spell);
	}

	static List<Component> describe(Row row, LocalPlayer player) {
		List<Component> out = new ArrayList<>();
		out.add(row.name());
		try {
			out.addAll(SpellTooltip.spellDescriptionWithDetails(Identifier.parse(row.id()), player, player.getMainHandItem(), 0));
		} catch (RuntimeException | LinkageError e) {
			// the name alone
		}
		return out;
	}
}
