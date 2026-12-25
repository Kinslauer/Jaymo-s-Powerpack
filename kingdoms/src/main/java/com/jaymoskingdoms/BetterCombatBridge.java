package com.jaymoskingdoms;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What used to read Better Combat's weapon attributes for NPCs' moves. Better Combat left the pack on 2026-12-25 (Andy:
 * Powers' fight is rebuilt from the ground up, NPCs on its new core at step 8), so a weapon has no moves or hold pose
 * from here and NPCs fight with vanilla's melee till then. The few categories other features read (a scythe mows, a
 * katana has its own grip and demand) come from the item's name.
 */
final class BetterCombatBridge {
	private BetterCombatBridge() {
	}

	/** The weapon's moves: none while Better Combat is out of the pack. */
	static MobCombat.@Nullable Moves moves(ItemStack weapon) {
		return null;
	}

	/** The weapon's category by its name: "scythe" or "katana", else null. */
	static @Nullable String category(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		if (path.contains("scythe")) {
			return "scythe";
		}
		if (path.contains("katana")) {
			return "katana";
		}
		return null;
	}

	/** The pose a two-handed weapon is held in: none while Better Combat is out of the pack. */
	static @Nullable String holdPose(ItemStack weapon) {
		return null;
	}
}
