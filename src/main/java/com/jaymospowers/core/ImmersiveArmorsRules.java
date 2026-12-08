package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Pack rules for Immersive Armors (Conczin / Luke100000, GPL-3.0-only, shipped untouched):
 * <ul>
 * <li><b>Slime Armor is off</b>: its recipes are disabled in data ({@code data/immersive_armors/recipe/slime_*.json}),
 * its four pieces are stripped from creative tabs, JEI ({@code ImmersiveArmorsJei}) and Immersive Armors' chest loot
 * lookup;</li>
 * <li><b>Wither Armor's retaliation</b> fires on every {@link #WITHER_HIT_EVERY}rd hit taken by its wearer instead of
 * every hit ({@code WitherThirdHitMixin}).</li>
 * </ul>
 */
public final class ImmersiveArmorsRules {
	public static final String MOD = "immersive_armors";
	static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/** Hits taken by a Wither Armor wearer between each Wither retaliation proc. */
	public static final int WITHER_HIT_EVERY = 3;
	private static final Set<String> DISABLED = Set.of("slime_helmet", "slime_chestplate", "slime_leggings", "slime_boots");
	/** Per-wearer hit count for Wither Armor's every-3rd-hit retaliation. */
	private static final Map<UUID, Integer> WITHER_HITS = new ConcurrentHashMap<>();

	private ImmersiveArmorsRules() {
	}

	public static void init() {
		if (!LOADED) {
			return;
		}
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			output.getDisplayStacks().removeIf(ImmersiveArmorsRules::disabled);
			output.getSearchTabStacks().removeIf(ImmersiveArmorsRules::disabled);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WITHER_HITS.clear());
		stripSlimeLoot();
	}

	/** Whether {@code stack} is one of the disabled Immersive Armors pieces (Slime Armor). */
	public static boolean disabled(ItemStack stack) {
		if (!LOADED || stack.isEmpty()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return MOD.equals(id.getNamespace()) && DISABLED.contains(id.getPath());
	}

	/** Counts a hit taken by {@code victim} in Wither Armor; returns true only on every {@link #WITHER_HIT_EVERY}rd hit. */
	public static boolean witherThirdHit(LivingEntity victim) {
		int next = WITHER_HITS.merge(victim.getUUID(), 1, Integer::sum);
		if (next >= WITHER_HIT_EVERY) {
			WITHER_HITS.put(victim.getUUID(), 0);
			return true;
		}
		return false;
	}

	/** Removes Slime Armor entries from Immersive Armors' runtime chest loot lookup map (by reflection, no compile dep). */
	@SuppressWarnings("unchecked")
	private static void stripSlimeLoot() {
		try {
			Class<?> itemsClass = Class.forName("immersive_armors.Items");
			Field lootField = itemsClass.getField("lootLookup");
			Object raw = lootField.get(null);
			if (!(raw instanceof Map<?, ?> tables)) {
				return;
			}
			for (Object entryObj : tables.values()) {
				if (!(entryObj instanceof Map<?, ?> pool)) {
					continue;
				}
				Iterator<? extends Map.Entry<?, ?>> it = pool.entrySet().iterator();
				while (it.hasNext()) {
					Object key = it.next().getKey();
					if (key instanceof Supplier<?> sup && sup.get() instanceof Item item) {
						Identifier id = BuiltInRegistries.ITEM.getKey(item);
						if (MOD.equals(id.getNamespace()) && DISABLED.contains(id.getPath())) {
							it.remove();
						}
					}
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't strip Slime Armor from Immersive Armors' loot lookup", e);
		}
	}
}
