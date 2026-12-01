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

	private SkillBar() {
	}

	static void reset() {
		SEEN.clear();
		now = List.of();
	}

	/** Spell Engine's skills as the player arranged them (its bar is filled from this). */
	public static List<SpellCast.Option> arrange(LocalPlayer player, List<SpellCast.Option> options) {
		now = options.stream().map(o -> o.id().toString()).toList();
		SEEN.addAll(now);
		return BarLoadout.of(player).shown(options, o -> o.id().toString());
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
			boolean hidden = loadout.hidden().contains(id), on = !hidden && now.contains(id);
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

	/** Whether the first skill takes the use key when the held item leaves it free. */
	static boolean useKey() {
		return SpellEngineClient.config.spellHotbarUseKey;
	}

	static void useKey(boolean on) {
		SpellEngineClient.config.spellHotbarUseKey = on;
		try {
			// (AutoConfig is Cloth Config's: by name, so it is never compiled against)
			Object holder = Class.forName("me.shedaniel.autoconfig.AutoConfig").getMethod("getConfigHolder", Class.class)
				.invoke(null, Class.forName("net.spell_engine.config.ClientConfigWrapper"));
			Class.forName("me.shedaniel.autoconfig.ConfigHolder").getMethod("save").invoke(holder);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Spell Engine's use-key setting couldn't be saved; it holds until the game closes", e);
		}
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
