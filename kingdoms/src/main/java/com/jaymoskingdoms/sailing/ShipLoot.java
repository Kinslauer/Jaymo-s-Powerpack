package com.jaymoskingdoms.sailing;

import java.lang.reflect.Method;

import org.jspecify.annotations.Nullable;

import com.jaymoskingdoms.JaymosKingdoms;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * A Lootr chest or barrel sailing in a ship's hold (a boat the world made, cast off with her loot aboard): each player opens
 * their own share of it, as Lootr keeps it ashore. Lootr keeps the shares itself, by the chest's own id, so a share taken at
 * sea is still taken once she anchors and the chest is back in the world.
 *
 * <p>By reflection: Lootr is in the pack, but we don't compile against it (as {@code SpiltLoot.Lootr}).
 */
final class ShipLoot {
	private static boolean looked;
	private static @Nullable Class<?> lootrBlockEntity;
	private static @Nullable Method inventory;

	private ShipLoot() {
	}

	private static boolean find() {
		if (!looked) {
			looked = true;
			if (!FabricLoader.getInstance().isModLoaded("lootr")) {
				return false;
			}
			try {
				Class<?> api = Class.forName("noobanidus.mods.lootr.common.api.LootrAPI");
				Class<?> container = Class.forName("noobanidus.mods.lootr.common.api.data.ILootrContainerInstance");
				lootrBlockEntity = Class.forName("noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity");
				inventory = api.getMethod("getInventory", container, ServerPlayer.class);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Ship loot: Lootr's API isn't where it was, so Lootr chests at sea open as plain chests", e);
				lootrBlockEntity = null;
			}
		}
		return lootrBlockEntity != null;
	}

	/** Whether {@code be} is one of Lootr's own chests, barrels or the like. */
	static boolean is(BlockEntity be) {
		return find() && lootrBlockEntity.isInstance(be);
	}

	/** {@code player}'s own share of Lootr's chest {@code be}, filled from its loot table the first time; null if Lootr won't give one. */
	static @Nullable Container share(BlockEntity be, ServerPlayer player) {
		if (!is(be)) {
			return null;
		}
		try {
			return inventory.invoke(null, be, player) instanceof Container share ? share : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Ship loot: Lootr wouldn't give a share of a chest at sea", e);
			return null;
		}
	}
}
