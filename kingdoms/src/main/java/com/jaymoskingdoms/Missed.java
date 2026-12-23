package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * News you missed (Andy's pick i1, 2026-12-23, after Perpetuity's digest of what happened while you were gone): come
 * back to a town after {@link #AWAY} days or more and its board has a sheet for you of what's happened since to people
 * you know ({@link PeopleLedger#news}: deaths, those who rose to captain, new rivals, those who left their side) and to
 * the sides (a side sacked at a war's end). Someone near says there's a sheet up, and using the board hands it to you
 * with whatever you pulled.
 * <p>Cost: every {@link #SCAN} ticks, one settlement lookup for each player.
 */
final class Missed {
	/** Days away from a town before its board has a sheet for you, the most lines on it, and how often players are looked at (ticks). */
	static final int AWAY = 3, LINES = 12, SCAN = 100;
	/** How near (blocks) someone must be to tell you of it. */
	static final double TELLS = 16.0;

	/** The day each player was last in each settlement (by its id), and the settlements with a sheet up for them (since which day). */
	static final AttachmentType<Map<String, Long>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("missed_seen"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());
	static final AttachmentType<Map<String, Long>> DUE = AttachmentRegistry.create(JaymosKingdoms.id("missed_due"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	private Missed() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Missed::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN != 0) {
			return;
		}
		long today = Deeds.today(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
				continue;
			}
			Faction f = Factions.at(server, level, player.blockPosition());
			if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			String id = Integer.toString(f.id());
			Map<String, Long> seen = player.getAttachedOrElse(SEEN, Map.of());
			Long last = seen.get(id);
			if (last != null && last == today) {
				continue;
			}
			if (last != null && today - last >= AWAY && !lines(server, player, last).isEmpty()) {
				Map<String, Long> due = new HashMap<>(player.getAttachedOrElse(DUE, Map.of()));
				due.putIfAbsent(id, last);
				player.setAttached(DUE, Map.copyOf(due));
				List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TELLS), v -> v.isAlive() && !v.isBaby() && !v.isSleeping());
				if (!near.isEmpty()) {
					Villager teller = near.get(level.getRandom().nextInt(near.size()));
					Speech.sayTo(level, teller, player, Component.translatable("missed.jaymoskingdoms.tell." + level.getRandom().nextInt(3)), Speech.WHITE);
				}
			}
			Map<String, Long> next = new HashMap<>(seen);
			next.put(id, today);
			player.setAttached(SEEN, Map.copyOf(next));
		}
	}

	/** What's happened since day {@code since} that {@code player} would want to know, the latest first, at most {@link #LINES}. */
	static List<Component> lines(MinecraftServer server, ServerPlayer player, long since) {
		PeopleLedger ledger = PeopleLedger.get(server);
		UUID life = Recollections.life(player);
		List<Component> out = new ArrayList<>();
		List<PeopleLedger.News> news = ledger.news();
		for (int i = news.size() - 1; i >= 0 && out.size() < LINES; i--) {
			PeopleLedger.News n = news.get(i);
			if (n.day() < since) {
				break;
			}
			if (n.who() != null) {
				PeopleLedger.Person p = ledger.person(n.who());
				if (p == null || !p.ties().containsKey(life) && !p.ties().containsKey(player.getUUID())) {
					continue;
				}
			}
			out.add(Component.translatable("missed.jaymoskingdoms." + n.kind(), n.day(), n.name(), n.other()));
		}
		return out;
	}

	/** (From the town board) {@code player} uses the board at {@code pos}: if its town has a sheet up for them, it's theirs. */
	static void take(ServerLevel level, ServerPlayer player, BlockPos pos) {
		Map<String, Long> due = player.getAttachedOrElse(DUE, Map.of());
		if (due.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction f = Factions.at(server, level, pos);
		Long since = f == null ? null : due.get(Integer.toString(f.id()));
		if (since == null) {
			return;
		}
		Map<String, Long> left = new HashMap<>(due);
		left.remove(Integer.toString(f.id()));
		player.setAttached(DUE, Map.copyOf(left));
		List<Component> lines = lines(server, player, since);
		if (lines.isEmpty()) {
			return;
		}
		ItemStack sheet = new ItemStack(TownNotices.ITEM);
		sheet.set(DataComponents.CUSTOM_NAME, Component.translatable("missed.jaymoskingdoms.sheet", f.name()).withStyle(style -> style.withItalic(false)));
		sheet.set(DataComponents.LORE, new ItemLore(lines.stream()
			.map(line -> (Component)line.copy().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY))).toList()));
		if (!player.getInventory().add(sheet)) {
			player.drop(sheet, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0F, 0.9F);
	}
}
