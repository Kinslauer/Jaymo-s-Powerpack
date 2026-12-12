package com.jaymospowers.fishing;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * Track D: personal bests and the fisher's journal (Reel to Fish and Legendary Fishing's ideas, our own code). Every fish
 * an angler lands is written down: how many of each kind, how many went back, the heaviest (the personal best: beating it
 * plays a fanfare), the bait it took, where and on which day, and the hours each kind bites for them. The record is kept
 * through death (a Reincarnation wipes it with everything else). Read it on the Bestiary page of Kingdoms' Traveller's
 * Journal, which asks for it as pages ({@link #journalNotes}); no command (Andy's rule), and no Angler perk needed.
 */
public final class FishLog {
	/**
	 * One kind of fish in the journal: counts, the best's weight, day, bait and water, catches by time of day, and how
	 * cleanly the best was landed ({@code bestClean}, 1 to 3 stars; 0 for one written down before that was kept).
	 */
	public record Entry(int caught, int released, float best, int bestDay, String bestBait, String bestWater, List<Integer> hours,
		int bestClean) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("caught").forGetter(Entry::caught),
			Codec.INT.optionalFieldOf("released", 0).forGetter(Entry::released),
			Codec.FLOAT.optionalFieldOf("best", 0.0F).forGetter(Entry::best),
			Codec.INT.optionalFieldOf("best_day", 0).forGetter(Entry::bestDay),
			Codec.STRING.optionalFieldOf("best_bait", "").forGetter(Entry::bestBait),
			Codec.STRING.optionalFieldOf("best_water", "").forGetter(Entry::bestWater),
			Codec.INT.listOf().optionalFieldOf("hours", List.of(0, 0, 0, 0)).forGetter(Entry::hours),
			Codec.INT.optionalFieldOf("best_clean", 0).forGetter(Entry::bestClean)).apply(i, Entry::new));

		static final Entry NONE = new Entry(0, 0, 0.0F, 0, "", "", List.of(0, 0, 0, 0), 0);
	}

	/** An angler's whole journal: every kind, the legends they've landed, and their contests. */
	public record Log(Map<String, Entry> kinds, List<String> legends, int contests, int won, List<String> notes) {
		public static final Codec<Log> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Entry.CODEC).optionalFieldOf("kinds", Map.of()).forGetter(Log::kinds),
			Codec.STRING.listOf().optionalFieldOf("legends", List.of()).forGetter(Log::legends),
			Codec.INT.optionalFieldOf("contests", 0).forGetter(Log::contests),
			Codec.INT.optionalFieldOf("won", 0).forGetter(Log::won),
			Codec.STRING.listOf().optionalFieldOf("notes", List.of()).forGetter(Log::notes)).apply(i, Log::new));

		public static final Log EMPTY = new Log(Map.of(), List.of(), 0, 0, List.of());

		public Entry entry(Species sp) {
			return kinds.getOrDefault(sp.id, Entry.NONE);
		}
	}

	public static final AttachmentType<Log> LOG = AttachmentRegistry.create(JaymosPowers.id("fish_log"),
		builder -> builder.persistent(Log.CODEC).copyOnDeath().syncWith(ByteBufCodecs.fromCodec(Log.CODEC), AttachmentSyncPredicate.targetOnly()));

	/** The times of day, as {@link #quarter} counts them. */
	private static final String[] QUARTERS = {"dawn", "day", "dusk", "night"};

	private FishLog() {
	}

	public static Log of(Player player) {
		Log log = player.getAttached(LOG);
		return log == null ? Log.EMPTY : log;
	}

	/** Which quarter of the day it is: 0 dawn, 1 day, 2 dusk, 3 night. */
	static int quarter(ServerLevel level) {
		long t = level.getOverworldClockTime() % 24000L;
		return t >= 23000L || t < 1000L ? 0 : t < 11500L ? 1 : t < 13500L ? 2 : 3;
	}

	/**
	 * Write {@code sp} landed at {@code kg} into {@code player}'s journal. True if it beat their best of that kind (the
	 * first of a kind is written down quietly).
	 */
	static boolean landed(ServerPlayer player, Species sp, float kg, @Nullable Item bait, ServerLevel level, BlockPos pos,
		String legend) {
		return landed(player, sp, kg, bait, level, pos, legend, 0);
	}

	/** As above, with how cleanly it was landed ({@code clean} stars, 0 unknown), kept with a best. */
	static boolean landed(ServerPlayer player, Species sp, float kg, @Nullable Item bait, ServerLevel level, BlockPos pos,
		String legend, int clean) {
		Log log = of(player);
		Entry was = log.entry(sp);
		List<Integer> hours = new ArrayList<>(was.hours.size() == 4 ? was.hours : List.of(0, 0, 0, 0));
		int q = quarter(level);
		hours.set(q, hours.get(q) + 1);
		boolean best = kg > was.best;
		int day = (int) (level.getOverworldClockTime() / 24000L);
		String baitId = bait == null ? "" : BuiltInRegistries.ITEM.getKey(bait).toString();
		String water = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("");
		Entry now = best ? new Entry(was.caught + 1, was.released, kg, day, baitId, water, hours, clean)
			: new Entry(was.caught + 1, was.released, was.best, was.bestDay, was.bestBait, was.bestWater, hours, was.bestClean);
		Map<String, Entry> kinds = new HashMap<>(log.kinds);
		kinds.put(sp.id, now);
		List<String> legends = log.legends;
		if (!legend.isEmpty() && !legends.contains(legend)) {
			legends = new ArrayList<>(legends);
			legends.add(legend);
		}
		player.setAttached(LOG, new Log(kinds, legends, log.contests, log.won, log.notes));
		if (was.caught == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			player.sendSystemMessage(Component.translatable("message.jaymospowers.fishing.journal_new", Component.translatable(sp.nameKey()))
				.withStyle(ChatFormatting.DARK_AQUA), true);
			return false;
		}
		return best;
	}

	/** {@code player} put a fish of {@code sp} back. */
	static void released(ServerPlayer player, Species sp) {
		Log log = of(player);
		Entry was = log.entry(sp);
		Map<String, Entry> kinds = new HashMap<>(log.kinds);
		kinds.put(sp.id, new Entry(was.caught, was.released + 1, was.best, was.bestDay, was.bestBait, was.bestWater, was.hours, was.bestClean));
		player.setAttached(LOG, new Log(kinds, log.legends, log.contests, log.won, log.notes));
	}

	/** {@code player} read a torn note about {@code hint}: false if the journal had it already. */
	static boolean noted(ServerPlayer player, String hint) {
		Log log = of(player);
		if (log.notes.contains(hint)) {
			return false;
		}
		List<String> notes = new ArrayList<>(log.notes);
		notes.add(hint);
		player.setAttached(LOG, new Log(log.kinds, log.legends, log.contests, log.won, notes));
		return true;
	}

	/** {@code player} fished a contest, and maybe won it. */
	static void contest(ServerPlayer player, boolean won) {
		Log log = of(player);
		player.setAttached(LOG, new Log(log.kinds, log.legends, log.contests + 1, log.won + (won ? 1 : 0), log.notes));
	}

	/**
	 * The fish log as pages for Kingdoms' Traveller's Journal (its Bestiary tab), called by name from there. Each page is
	 * an {@code Object[]} of {@code {String key, Component name, List<Component> lines, Long day}}: {@code day} above 0
	 * marks a kind caught (the day of its best), 0 one not caught. In order: the fish a scrap told of but not yet caught,
	 * the newest scrap first (so the page opens on it); a page on your fishing (kinds caught, legends, contests); then
	 * every kind caught, as the species list has them.
	 */
	public static List<Object[]> journalNotes(ServerPlayer player) {
		Log log = of(player);
		List<Species> kinds = new ArrayList<>();
		for (Species sp : Species.values()) {
			if (sp != Species.OTHER && sp != Species.SHARK) {
				kinds.add(sp);
			}
		}
		List<Object[]> out = new ArrayList<>();
		for (int i = log.notes.size() - 1; i >= 0; i--) {
			Species sp = Species.byId(log.notes.get(i));
			if (sp != null && kinds.contains(sp) && log.entry(sp).caught <= 0) {
				out.add(new Object[] {"fish:" + sp.id, Component.translatable("gui.jaymospowers.journal.scrap_fish"),
					List.of(Component.translatable("gui.jaymospowers.journal.unknown"), Component.empty(),
						Component.translatable("gui.jaymospowers.journal.hint." + sp.id).withStyle(ChatFormatting.DARK_AQUA)), 0L});
			}
		}
		int known = 0;
		for (Species sp : kinds) {
			if (log.entry(sp).caught > 0) {
				known++;
			}
		}
		out.add(new Object[] {"fish:log", Component.translatable("gui.jaymospowers.journal.title"), List.of(
			Component.translatable("gui.jaymospowers.journal.sub", known, kinds.size()),
			log.legends.isEmpty() ? Component.translatable("gui.jaymospowers.journal.no_legends")
				: Component.translatable("gui.jaymospowers.journal.legends", String.join(", ", log.legends)),
			Component.translatable("gui.jaymospowers.journal.contests", log.contests, log.won)), 0L});
		for (Species sp : kinds) {
			Entry e = log.entry(sp);
			if (e.caught <= 0) {
				continue;
			}
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("gui.jaymospowers.journal.caught", e.caught, e.released));
			lines.add(Component.translatable("gui.jaymospowers.journal.best", String.format(java.util.Locale.ROOT, "%.1f", e.best), sp.lengthCm(e.best),
				e.bestDay));
			if (e.bestClean > 0) {
				lines.add(Component.translatable("gui.jaymospowers.journal.clean",
					"\u2605".repeat(e.bestClean) + "\u2606".repeat(Math.max(0, 3 - e.bestClean))));
			}
			lines.add(Component.translatable("gui.jaymospowers.journal.bait", bait(e.bestBait)));
			lines.add(Component.translatable("gui.jaymospowers.journal.water", water(e.bestWater)));
			int most = 0;
			for (int q = 1; q < 4 && q < e.hours.size(); q++) {
				if (e.hours.get(q) > e.hours.get(most)) {
					most = q;
				}
			}
			lines.add(Component.translatable("gui.jaymospowers.journal.hours", Component.translatable("gui.jaymospowers.journal.quarter." + QUARTERS[most])));
			if (log.notes.contains(sp.id)) {
				lines.add(Component.empty());
				lines.add(Component.translatable("gui.jaymospowers.journal.hint." + sp.id).withStyle(ChatFormatting.DARK_AQUA));
			}
			out.add(new Object[] {"fish:" + sp.id, Component.translatable(sp.nameKey()), List.copyOf(lines), (long) Math.max(1, e.bestDay)});
		}
		return out;
	}

	private static Component bait(String id) {
		Identifier key = id.isEmpty() ? null : Identifier.tryParse(id);
		Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		return item == null ? Component.translatable("gui.jaymospowers.journal.none") : new net.minecraft.world.item.ItemStack(item).getHoverName();
	}

	private static Component water(String id) {
		Identifier key = id.isEmpty() ? null : Identifier.tryParse(id);
		return key == null ? Component.translatable("gui.jaymospowers.journal.none")
			: Component.translatable("biome." + key.getNamespace() + "." + key.getPath());
	}
}
