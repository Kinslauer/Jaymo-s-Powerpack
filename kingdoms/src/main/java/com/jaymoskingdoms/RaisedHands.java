package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Who raised you comes up in your hands (Andy's story picks, 2026-12-25): do something your family would have shown you with
 * someone looking on, and they notice ("That's a coast knot. Who were your people?"). What's done is read off the game's own
 * count of it ({@link #count}), so there's nothing to hook; each of them says it once, and it waits its turn like any other
 * remark ({@link Mentions}).
 */
final class RaisedHands {
	// ---- tuning ----
	/** How often (ticks) the count is looked at, how near (blocks) someone must be, and the chance they speak up. */
	static final int EVERY = 40;
	static final double RANGE = 10.0;
	static final float CHANCE = 0.35F;
	/** Lines for each family. */
	static final int LINES = 2;

	/** The families with something to notice ({@code story.jaymoskingdoms.raised.<family>.N}). */
	private static final Set<String> FAMILIES = Set.of("farmers", "smiths", "fisherfolk", "hunters", "merchants", "soldiers", "healers", "wizard",
		"outlaws", "nobles", "acrobats", "wolves", "chieftain", "master");
	/** The key in a villager's {@link Recollections.Bearing#talks} for having said it. */
	private static final String SAID = "story/raised";
	/** Player → their count when last looked at. */
	private static final Map<UUID, Integer> COUNTED = new HashMap<>();

	private RaisedHands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RaisedHands::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> COUNTED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> COUNTED.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String family = family(player);
			if (family == null) {
				continue;
			}
			int count = count(player, family);
			Integer had = COUNTED.put(player.getUUID(), count);
			if (had == null || count <= had || !player.isAlive() || player.isSpectator() || player.getRandom().nextFloat() >= CHANCE
				|| !Mentions.due(player, player.level().getGameTime())) {
				continue;
			}
			notice(player.level(), player, family);
		}
	}

	private static @Nullable String family(ServerPlayer player) {
		LifeStory.Answer raised = LifeStory.answer(player, LifeStory.Question.RAISED);
		if (raised == null) {
			return null;
		}
		String key = raised.key().equals("pack") ? "wolves" : raised.key().equals("ringmaster") ? "acrobats" : raised.key();
		return FAMILIES.contains(key) ? key : null;
	}

	/** How often {@code player} has done what {@code family} would have shown them. */
	private static int count(ServerPlayer player, String family) {
		ServerStatsCounter stats = player.getStats();
		return switch (family) {
			case "farmers" -> stats.getValue(net.minecraft.stats.Stats.BLOCK_MINED.get(Blocks.WHEAT))
				+ stats.getValue(net.minecraft.stats.Stats.ITEM_USED.get(Items.WHEAT_SEEDS));
			case "smiths" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.INTERACT_WITH_ANVIL));
			case "fisherfolk" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.FISH_CAUGHT));
			case "hunters" -> stats.getValue(net.minecraft.stats.Stats.ITEM_USED.get(Items.BOW));
			case "merchants" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TRADED_WITH_VILLAGER));
			case "healers" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.INTERACT_WITH_BREWINGSTAND));
			case "wizard" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.ENCHANT_ITEM));
			case "outlaws" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.OPEN_CHEST));
			case "nobles" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TALKED_TO_VILLAGER));
			// (a drop of four blocks or more between two looks)
			case "acrobats" -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.FALL_ONE_CM)) / 400;
			default -> stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.MOB_KILLS));
		};
	}

	private static void notice(ServerLevel level, ServerPlayer player, String family) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE), v -> StoryRemarks.speaks(v, player))) {
			if (Recollections.bearingOf(v, player).talks().containsKey(SAID) || !Mentions.may(level, v, player, Mentions.Rank.TOWN)) {
				continue;
			}
			List<Component> ways = new ArrayList<>();
			for (int n = 0; n < LINES; n++) {
				ways.add(Component.translatable("story.jaymoskingdoms.raised." + family + "." + n));
			}
			ways.removeIf(w -> Mentions.again(player, w));
			if (ways.isEmpty()) {
				return;
			}
			Component words = ways.get(v.getRandom().nextInt(ways.size()));
			v.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Speech.sayTo(level, v, player, words, Speech.WHITE);
			PlayerStory.tell(v, player, SAID);
			Mentions.made(level, v, player, words);
			return;
		}
	}
}
