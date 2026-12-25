package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's camp raid pick r4 (2026-12-25): <b>not believed, or turned down</b>, you can still post it as work on the notice
 * board, and travellers and adventurers may take it with you; or hire sellswords at a tavern (as you always could:
 * {@link Drifters}, {@link Adventurers}).
 * <ul>
 * <li>Whoever turns you away hands you paper to write it up on ({@link #hand}): a town notice,
 * {@code town|raid.<camp>|<you>|<written at>} ({@link TownNotices}), that pins up on any board as town notices do
 * ({@link Bounties#pin}).</li>
 * <li>Pinned, and you about the board ({@link #NEAR}), it's answered after a while ({@link #ANSWER_AFTER}): up to
 * {@link #MOST} of the adventurers and drifters looking for work about it ({@link #LOOK}) come over and take it, for no
 * pay but their share of what's taken. With none about, a traveller comes in off the road for it ({@link Drifters#arrive}).
 * They're your hired hands from then ({@link Drifters#takeOn}), and the notice comes down.</li>
 * <li>Anyone else who pulls it off has the paper, and can come along.</li>
 * </ul>
 */
final class RaidNotices {
	static final String PREFIX = "raid.";
	/** Looked to this often (ticks). */
	static final int EVERY = 100;
	/** You within this of the board; it's answered this long after it's first seen pinned with you about (ticks). */
	static final double NEAR = 64.0, LOOK = 96.0;
	static final long ANSWER_AFTER = 600L;
	/** Those who take it at most; how long one coming over has to reach you (ticks); close enough to join. */
	static final int MOST = 3;
	static final long COME_TICKS = 2400L;
	static final double JOIN = 4.0;
	static final int LINES = 3;

	/** Board spot → when it was first seen pinned with its writer about. */
	private static final Map<String, Long> SEEN = new HashMap<>();
	/** One coming over to take it: to whom, by when. */
	private record Coming(UUID player, long until) {
	}

	private static final Map<VillagerEntityMCA, Coming> COMING = new HashMap<>();
	/** The server running (a notice's words are read without one at hand). */
	private static @Nullable MinecraftServer running;

	private RaidNotices() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RaidNotices::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> running = server);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			running = null;
			SEEN.clear();
			COMING.clear();
		});
	}

	static @Nullable MinecraftServer server() {
		return running;
	}

	/** Whether {@code template} (the second part of a town notice's key) is one of these. */
	static boolean is(String template) {
		return template.startsWith(PREFIX) && camp(template) >= 0;
	}

	/** The camp a raid notice's {@code template} is against, or -1. */
	static int camp(String template) {
		try {
			return Integer.parseInt(template.substring(PREFIX.length()));
		} catch (NumberFormatException | IndexOutOfBoundsException e) {
			return -1;
		}
	}

	/** It's still worth pinning: its camp stands. */
	static boolean standing(MinecraftServer server, String template) {
		Faction f = Factions.get(server, camp(template));
		return f != null && !f.fallen();
	}

	static Component title(@Nullable MinecraftServer server, String template) {
		Faction f = server == null ? null : Factions.get(server, camp(template));
		return Component.translatable("quest.jaymoskingdoms.town.raid.title", f == null ? "" : f.name());
	}

	static Component text(@Nullable MinecraftServer server, String template) {
		Faction f = server == null ? null : Factions.get(server, camp(template));
		return Component.translatable("quest.jaymoskingdoms.town.raid.text", f == null ? "" : f.name());
	}

	/** (r4) {@code player}, turned away, is handed paper to write up a raid on {@code camp} (once: not if they carry one). */
	static void hand(ServerPlayer player, int camp) {
		ServerLevel level = player.level();
		String template = PREFIX + camp;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			String key = Bounties.noticeOf(player.getInventory().getItem(i));
			if (key != null && key.startsWith("town|" + template + "|")) {
				return;
			}
		}
		ItemStack paper = TownNotices.item(level, "town|" + template + "|" + player.getStringUUID() + "|" + level.getGameTime());
		if (!player.getInventory().add(paper)) {
			player.drop(paper, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.raid_notice.written").withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Map.Entry<String, String> e : Bounties.pinned(level).entrySet()) {
			String[] p = e.getValue().split("\\|");
			if (p.length < 4 || !p[0].equals("town") || !is(p[1])) {
				continue;
			}
			BlockPos board = BlockPos.of(Long.parseLong(e.getKey()));
			if (!standing(server, p[1])) {
				SEEN.remove(e.getKey());
				Bounties.unpinAt(level, board);
				continue;
			}
			ServerPlayer writer;
			try {
				writer = server.getPlayerList().getPlayer(UUID.fromString(p[2]));
			} catch (IllegalArgumentException x) {
				continue;
			}
			if (writer == null || writer.level() != level || writer.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(board)) > NEAR * NEAR || !level.isPositionEntityTicking(board)) {
				continue;
			}
			long seen = SEEN.computeIfAbsent(e.getKey(), k -> now);
			if (now - seen < ANSWER_AFTER) {
				continue;
			}
			SEEN.remove(e.getKey());
			answer(level, writer, board, now);
			Bounties.unpinAt(level, board);
		}
		for (Map.Entry<VillagerEntityMCA, Coming> e : List.copyOf(COMING.entrySet())) {
			VillagerEntityMCA v = e.getKey();
			ServerPlayer to = server.getPlayerList().getPlayer(e.getValue().player());
			if (!v.isAlive() || v.isRemoved() || to == null || to.level() != v.level() || now > e.getValue().until() || !Drifters.unhired(v)) {
				COMING.remove(v);
				continue;
			}
			if (v.distanceTo(to) <= JOIN) {
				COMING.remove(v);
				Speech.sayTo(level, v, to, Component.translatable("speech.jaymoskingdoms.raid_notice.join." + v.getRandom().nextInt(LINES)), Speech.WHITE);
				Drifters.takeOn(level, to, v, 0);
			} else {
				v.getNavigation().moveTo(to, 0.7);
			}
		}
	}

	/** The notice at {@code board} is taken: those looking for work about it come over to {@code writer}, or a traveller in off the road. */
	private static void answer(ServerLevel level, ServerPlayer writer, BlockPos board, long now) {
		int n = 0;
		for (VillagerEntityMCA v : level.getEntitiesOfClass(VillagerEntityMCA.class, new AABB(board).inflate(LOOK), Drifters::unhired)) {
			if (n >= MOST) {
				break;
			}
			if (COMING.containsKey(v) || level.getRandom().nextFloat() > 0.6F && n > 0) {
				continue;
			}
			COMING.put(v, new Coming(writer.getUUID(), now + COME_TICKS));
			n++;
		}
		if (n == 0) {
			Faction town = Factions.at(level.getServer(), level, board);
			VillagerEntityMCA v = town == null ? null : Drifters.arrive(level, town, now);
			if (v != null) {
				COMING.put(v, new Coming(writer.getUUID(), now + COME_TICKS));
				n++;
			}
		}
		JaymosKingdoms.LOGGER.info("A raid notice at {} was taken by {}", board, n);
	}
}
