package com.jaymoskingdoms.client;

import net.conczin.mca.entity.VillagerLike;
import net.conczin.mca.entity.ai.Mood;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** What MCA (synced to this client) says of one of its folk for the talk wheels' middle ({@link WheelCentre}). Only touched while MCA is loaded. */
final class McaTalkFace {
	private McaTalkFace() {
	}

	/** {@code e}'s hearts for {@code player}, or null if {@code e} isn't one of MCA's. */
	static @Nullable Integer hearts(Entity e, Player player) {
		return e instanceof VillagerLike<?> v ? v.getVillagerBrain().getMemoriesForPlayer(player).getHearts() : null;
	}

	/** {@code e}'s mood in MCA's words and colour, or null. */
	static @Nullable Component mood(Entity e) {
		if (!(e instanceof VillagerLike<?> v)) {
			return null;
		}
		Mood mood = v.getVillagerBrain().getMood();
		return mood == null ? null : mood.getText().copy().withStyle(mood.getColor());
	}
}
