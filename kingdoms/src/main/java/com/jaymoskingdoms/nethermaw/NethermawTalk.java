package com.jaymoskingdoms.nethermaw;

import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Stacked;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.Level;

/**
 * What folk say about the Nethermaw, never more than a passing remark (Andy: lore only in talk, oblique). In the Nether a
 * villager near you may say a thing about the great swimmer of the lava seas; up in the Overworld, rarely, someone repeats
 * what miners and grandfathers say about the deep rock moving, and what is left behind down there (Andy's note).
 */
final class NethermawTalk {
	/** How often players are looked over (ticks), how long before the same player hears another (ticks), the odds a check speaks. */
	static final int EVERY = 200;
	static final long AGAIN = 20L * 60 * 20;
	static final int NETHER_ODDS = 6, SURFACE_ODDS = 30;
	/** How near (blocks) the speaker stands. */
	static final double NEAR = 7.0;
	static final int NETHER_LINES = 4, SURFACE_LINES = 3;

	private static final Map<UUID, Long> HEARD = new HashMap<>();

	private NethermawTalk() {
	}

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % EVERY == 0 && !level.players().isEmpty()) {
				talk(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HEARD.clear());
	}

	private static void talk(ServerLevel level) {
		long now = level.getGameTime();
		HEARD.values().removeIf(t -> now - t > AGAIN * 2);
		for (ServerPlayer player : level.players()) {
			Long last = HEARD.get(player.getUUID());
			if (player.isSpectator() || last != null && now - last < AGAIN) {
				continue;
			}
			boolean nether = Stacked.in(player, Level.NETHER);
			boolean surface = !nether && Stacked.in(player, Level.OVERWORLD);
			if (!nether && !surface || level.getRandom().nextInt(nether ? NETHER_ODDS : SURFACE_ODDS) != 0) {
				continue;
			}
			AbstractVillager speaker = null;
			for (AbstractVillager v : level.getEntitiesOfClass(AbstractVillager.class, player.getBoundingBox().inflate(NEAR))) {
				if (v.isAlive() && !v.isSleeping() && !v.isBaby() && v.hasLineOfSight(player)) {
					speaker = v;
					break;
				}
			}
			if (speaker == null) {
				continue;
			}
			HEARD.put(player.getUUID(), now);
			String key = nether ? "talk.jaymoskingdoms.nethermaw.nether." + level.getRandom().nextInt(NETHER_LINES)
				: "talk.jaymoskingdoms.nethermaw.surface." + level.getRandom().nextInt(SURFACE_LINES);
			Speech.say(level, speaker, Component.translatable(key), Speech.WHITE, NEAR + 2.0);
		}
	}
}
