package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.player.skills.BarAbilities;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.forms.FormSkills;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Keys on the skill bar (Dege, 2026-12-13: "Any other skills should be able to go on the toolbar as well"; picks page
 * "Rebind and takedowns windows"; {@link FormSkills#KEY_PREFIX}). While a bar key's own key is held, the key it stands
 * for counts as held: the class key (J), the second class key and the heritage ability's here, pressed once and held as
 * their own keys would be; Jaymo's Powers' power keys, Takedowns window and stances through its {@link #SHARE_HOLD}.
 * Each ability by itself ({@link BarAbilities}) either has a key of its own, held the same way, or is worked by the server,
 * which is told as its bar key goes down and up. Nothing works while the bar is shut (Andy, 2026-12-23: "skills should not be
 * accessible outside combat mode"; {@link CombatBar#shut}). Each skill's own key keeps working. Only touched when
 * {@link SpellList#LOADED}.
 */
public final class BarKeyDrive {
	/** Powers' {@code client.BarKeysClient}: whether one of its keys belongs on the bar now, and a key held or let go. */
	static final String SHARE_READY = "jaymospowers:bar_key_ready", SHARE_HOLD = "jaymospowers:bar_key_hold";
	/** The bar keys held last tick (key names), and the key mappings of ours held for them. */
	private static final Set<String> HELD = new HashSet<>();
	private static final Set<KeyMapping> HOLDING = new HashSet<>();
	/** The key mappings of ours held for a bar key, and the bar key that holds each (a wheel opened from the bar closes with it). */
	private static final Map<String, KeyMapping> DRIVEN = new HashMap<>();
	/** {@code KeyMapping}'s press count, so a press counts; null if it can't be reached. */
	private static java.lang.reflect.@Nullable Field clicks;

	private BarKeyDrive() {
	}

	static void register() {
		// (before the keys are read, at the end of the tick)
		ClientTickEvents.START_CLIENT_TICK.register(BarKeyDrive::tick);
	}

	/** Whether skill {@code spell} is offered on {@code player}'s bar: anything not a key, and a key that is theirs now. */
	@SuppressWarnings("unchecked")
	static boolean offered(LocalPlayer player, @Nullable Identifier spell) {
		String key = FormSkills.keyOf(spell);
		if (key == null || own(key) != null || BarAbilities.ours(key)) {
			return true;
		}
		Object ready = FabricLoader.getInstance().getObjectShare().get(SHARE_READY);
		return ready instanceof BiPredicate<?, ?> test && ((BiPredicate<Object, String>) test).test(player, key);
	}

	/** The key mapping of one of Kingdoms' own bar keys, or null if {@code key} is Powers'. */
	private static @Nullable String own(String key) {
		return switch (key) {
			case FormSkills.CLASS_KEY -> "key.jaymoskingdoms.imbue";
			case FormSkills.SECOND_CLASS_KEY -> "key.jaymoskingdoms.second_class";
			case FormSkills.HERITAGE_KEY -> "key.jaymoskingdoms.frost_prison";
			default -> BarAbilities.mapping(key);
		};
	}

	/** Whether the skill bar holds ability {@code id} down now ({@link BarAbilities}). */
	public static boolean held(String id) {
		return HELD.contains(id);
	}

	/** The bar key holding key {@code mapping} down now, or {@code mapping} itself when the bar isn't. */
	public static KeyMapping driver(KeyMapping mapping) {
		return SpellList.LOADED ? DRIVEN.getOrDefault(mapping.getName(), mapping) : mapping;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		Set<String> down = new HashSet<>();
		Set<KeyMapping> holding = new HashSet<>();
		Map<String, KeyMapping> driven = new HashMap<>();
		if (player != null && minecraft.gui.screen() == null && !CombatBar.shut()) {
			List<String> bar = SkillBar.bar();
			for (int slot = 0; slot < bar.size(); slot++) {
				String key = FormSkills.keyOf(Identifier.tryParse(bar.get(slot)));
				KeyMapping on = key == null ? null : SkillBar.keyAt(player, slot);
				if (key == null || on == null || !on.isDown()) {
					continue;
				}
				down.add(key);
				String name = own(key);
				if (name == null) {
					continue;
				}
				KeyMapping target = KeyMapping.get(name);
				if (target != null && target != on) {
					holding.add(target);
					driven.put(name, on);
					target.setDown(true);
					if (!HELD.contains(key)) {
						press(target);
					}
				}
			}
		}
		// the abilities worked on the server: told once as each goes down, and once as it's let go
		if (player != null && ClientPlayNetworking.canSend(BarAbilities.Use.TYPE)) {
			for (String key : down) {
				if (BarAbilities.ours(key) && !HELD.contains(key)) {
					ClientPlayNetworking.send(new BarAbilities.Use(key, true));
				}
			}
			for (String key : HELD) {
				if (BarAbilities.ours(key) && !down.contains(key)) {
					ClientPlayNetworking.send(new BarAbilities.Use(key, false));
				}
			}
		}
		// Powers' keys: each told whether it's held (and once more when it's let go)
		Object hold = FabricLoader.getInstance().getObjectShare().get(SHARE_HOLD);
		if (hold instanceof BiConsumer<?, ?> tell) {
			@SuppressWarnings("unchecked")
			BiConsumer<String, Boolean> to = (BiConsumer<String, Boolean>) tell;
			for (String key : down) {
				if (own(key) == null && !BarAbilities.ours(key)) {
					to.accept(key, true);
				}
			}
			for (String key : HELD) {
				if (!down.contains(key) && own(key) == null && !BarAbilities.ours(key)) {
					to.accept(key, false);
				}
			}
		}
		for (KeyMapping was : HOLDING) {
			if (!holding.contains(was)) {
				release(was);
			}
		}
		HELD.clear();
		HELD.addAll(down);
		HOLDING.clear();
		HOLDING.addAll(holding);
		DRIVEN.clear();
		DRIVEN.putAll(driven);
	}

	/** One press of {@code key}, as a press of its own key would count. */
	private static void press(KeyMapping key) {
		try {
			if (clicks == null) {
				clicks = KeyMapping.class.getDeclaredField("clickCount");
				clicks.setAccessible(true);
			}
			clicks.setInt(key, clicks.getInt(key) + 1);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("A key on the skill bar couldn't be pressed", e);
		}
	}

	/** Lets go of {@code key}, unless its own key is held. */
	private static void release(KeyMapping key) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		boolean own = com.jaymoskingdoms.client.HeldKeys.down(bound);
		if (!own) {
			key.setDown(false);
		}
	}
}
