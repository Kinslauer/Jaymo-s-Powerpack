package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.forms.BarLoadout;
import com.jaymoskingdoms.forms.FormSkills;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.spell_engine.client.SpellEngineClient;
import net.spell_engine.client.input.WrappedKeybinding.VanillaAlternative;
import net.spell_engine.config.ClientConfig;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17): "when you enter combat mode your previous skills now go on your 1-9". The skill bar's first nine places
 * go on the number keys while combat mode is on, and only then (Jaymo's Powers' {@code FightingClient}, however it came on;
 * its {@code CombatHotbarKeysMixin} keeps the hotbar's slot still there). Out of combat mode 1-9 are the hotbar's alone.
 * <ul>
 * <li>Spell Engine's bar keys fall back to a number key when unbound ({@code spell_hotbar_N_defer}); combat mode sets those
 * to the numbers and out of it takes them away.</li>
 * <li>The first skill on right click (Spell Engine's setting): off in combat mode, so right click stays the guard, the use
 * and the bash, and the first skill is on 1; out of it, as the player set it ({@link #useKeyChosen}).</li>
 * <li>Andy (2026-12-23): "skills should not be accessible outside combat mode". Out of it nothing casts from the bar at all
 * ({@link #shut}, {@code SkillBarShutMixin}): not right click, whatever that setting says, and not a key bound of its own.</li>
 * <li>The first time combat mode is on with a power key unlocked (R G V B Z C X), that key is added to the bar after what
 * the player arranged ({@link BarLoadout#auto}): they can still move or hide it.</li>
 * </ul>
 * Only touched when {@link SpellList#LOADED}. Cost: a few field writes a tick; the bar's arrangement is looked at only while
 * combat mode is on, against seven ids.
 */
public final class CombatBar {
	/** Jaymo's Powers' combat mode, shared by {@code LockOnClient}. */
	static final String SHARE_COMBAT = "jaymospowers:interact_combat_mode";
	/** The power keys combat mode puts on the bar, in this order. */
	static final List<String> POWER_KEYS = List.of("power_r", "power_g", "power_v", "power_b", "power_z", "power_c", "power_x");
	/** Ticks to wait for the bar's arrangement to come back from the server before asking again. */
	static final int RESEND_TICKS = 40;

	/** The player's own settings, as the game started (or they set them on the Skill Bar page), lent to combat mode. */
	private static @Nullable Boolean useKeyChosen;
	private static VanillaAlternative @Nullable [] defersChosen;
	private static boolean combat;
	private static int waitTicks;

	private CombatBar() {
	}

	static void register() {
		// (before the keys are read: Spell Engine reads its keys as the tick handles them)
		ClientTickEvents.START_CLIENT_TICK.register(CombatBar::tick);
	}

	/** Whether combat mode is on: Jaymo's Powers', else never. */
	public static boolean combat() {
		Object share = FabricLoader.getInstance().getObjectShare().get(SHARE_COMBAT);
		return share instanceof BooleanSupplier on && on.getAsBoolean();
	}

	/**
	 * Whether the skill bar is shut: Jaymo's Powers is here and combat mode is off (Andy, 2026-12-23: "skills should not be
	 * accessible outside combat mode"). Without Powers there's no combat mode, and the bar is never shut.
	 */
	public static boolean shut() {
		Object share = FabricLoader.getInstance().getObjectShare().get(SHARE_COMBAT);
		return share instanceof BooleanSupplier on && !on.getAsBoolean();
	}

	/** Combat mode as last applied to the keys (the HUD's skill row reads it). */
	public static boolean applied() {
		return combat;
	}

	private static void tick(Minecraft minecraft) {
		ClientConfig config = SpellEngineClient.config;
		if (config == null) {
			return;
		}
		LocalPlayer player = minecraft.player;
		combat = player != null && combat();
		remember(config);
		apply(config, combat);
		if (waitTicks > 0) {
			waitTicks--;
		}
		if (combat && waitTicks == 0) {
			addPowerKeys(player);
		}
	}

	/** Reads the player's own settings the first time round. */
	private static void remember(ClientConfig config) {
		if (useKeyChosen == null) {
			useKeyChosen = config.spellHotbarUseKey;
		}
		if (defersChosen == null) {
			defersChosen = defers(config);
		}
	}

	/** Spell Engine's settings as combat mode wants them ({@code on}), or as the player set them, but 1-9 only the hotbar's. */
	private static void apply(ClientConfig config, boolean on) {
		VanillaAlternative[] chosen = defersChosen;
		VanillaAlternative[] want = new VanillaAlternative[9];
		for (int i = 0; i < 9; i++) {
			VanillaAlternative own = chosen == null ? VanillaAlternative.NONE : chosen[i];
			want[i] = on ? number(i) : own != null && own.name().startsWith("HOTBAR_KEY_") ? VanillaAlternative.NONE : own;
		}
		setDefers(config, want);
		config.spellHotbarUseKey = !on && useKeyChosen != null && useKeyChosen;
	}

	/** The number key {@code i + 1} as Spell Engine names it. */
	private static VanillaAlternative number(int i) {
		return VanillaAlternative.valueOf("HOTBAR_KEY_" + (i + 1));
	}

	/** The first skill on right click, as the player set it (combat mode lends it out). */
	static boolean useKeyChosen() {
		ClientConfig config = SpellEngineClient.config;
		return useKeyChosen != null ? useKeyChosen : config != null && config.spellHotbarUseKey;
	}

	/**
	 * Sets the player's own right-click setting and saves Spell Engine's settings as the player has them ({@code save}),
	 * then puts back what combat mode wants.
	 */
	static void chooseUseKey(boolean on, Runnable save) {
		ClientConfig config = SpellEngineClient.config;
		if (config == null) {
			return;
		}
		remember(config);
		useKeyChosen = on;
		config.spellHotbarUseKey = on;
		if (defersChosen != null) {
			setDefers(config, defersChosen);
		}
		try {
			save.run();
		} finally {
			apply(config, combat);
		}
	}

	private static VanillaAlternative[] defers(ClientConfig c) {
		return new VanillaAlternative[] {c.spell_hotbar_1_defer, c.spell_hotbar_2_defer, c.spell_hotbar_3_defer, c.spell_hotbar_4_defer,
			c.spell_hotbar_5_defer, c.spell_hotbar_6_defer, c.spell_hotbar_7_defer, c.spell_hotbar_8_defer, c.spell_hotbar_9_defer};
	}

	private static void setDefers(ClientConfig c, VanillaAlternative[] d) {
		c.spell_hotbar_1_defer = d[0];
		c.spell_hotbar_2_defer = d[1];
		c.spell_hotbar_3_defer = d[2];
		c.spell_hotbar_4_defer = d[3];
		c.spell_hotbar_5_defer = d[4];
		c.spell_hotbar_6_defer = d[5];
		c.spell_hotbar_7_defer = d[6];
		c.spell_hotbar_8_defer = d[7];
		c.spell_hotbar_9_defer = d[8];
	}

	/**
	 * The power keys unlocked now and never put on before go on the bar, after what it shows and what the player arranged,
	 * in R G V B Z C X order. One the player hides later stays hidden ({@link BarLoadout#auto}).
	 */
	private static void addPowerKeys(LocalPlayer player) {
		BarLoadout loadout = BarLoadout.of(player);
		List<String> offered = SkillBar.offered();
		List<String> fresh = new ArrayList<>();
		for (String key : POWER_KEYS) {
			String id = JaymosKingdoms.MOD_ID + ":" + FormSkills.KEY_PREFIX + key;
			if (offered.contains(id) && !loadout.auto().contains(id)) {
				fresh.add(id);
			}
		}
		if (fresh.isEmpty() || !ClientPlayNetworking.canSend(BarLoadout.Save.TYPE)) {
			return;
		}
		Set<String> order = new LinkedHashSet<>(SkillBar.bar());
		order.addAll(loadout.order());
		fresh.forEach(order::remove);
		order.addAll(fresh);
		List<String> hidden = new ArrayList<>(loadout.hidden());
		for (String id : fresh) {
			// (a key is hidden till listed: listing it adds it, BarLoadout#hides)
			if (!loadout.hides(id)) {
				continue;
			}
			if (BarLoadout.addedOnly(id)) {
				hidden.add(id);
			} else {
				hidden.remove(id);
			}
		}
		List<String> auto = new ArrayList<>(loadout.auto());
		auto.addAll(fresh);
		ClientPlayNetworking.send(new BarLoadout.Save(new BarLoadout(BarLoadout.clean(new ArrayList<>(order)), BarLoadout.clean(hidden),
			BarLoadout.clean(auto))));
		waitTicks = RESEND_TICKS;
	}
}
