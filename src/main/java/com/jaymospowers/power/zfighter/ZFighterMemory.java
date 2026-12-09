package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * What the Z Fighter's masters remember of them (Andy's Z Fighter beat sheet, Z9 and Z10): the story foes they spared,
 * finished or walked away from, each foe's last fate by name, the lessons they took from good masters and from dark
 * ones, their last deed and when, and the master who has taught them most. Masters greet them by it
 * ({@link #greeting}), and a good master grows cold to one who has bled for a dark one. Kept through death (a fighter's
 * story isn't undone by dying).
 */
public final class ZFighterMemory {
	/** How a story foe's fight ended. */
	public static final String SPARED = "spared", KILLED = "killed", LEFT = "left";
	/** A deed is fresh news this many days. */
	static final long FRESH_DAYS = 3L;
	/** A master who has taught this many lessons comes to watch a story fight (from afar, felt). */
	static final int WATCHER_LESSONS = 3;

	public static final AttachmentType<CompoundTag> MEMORY = AttachmentRegistry.create(JaymosPowers.id("zfighter_memory"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	private ZFighterMemory() {
	}

	private static CompoundTag of(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? new CompoundTag() : tag.copy();
	}

	/** How {@code player}'s fight with the story foe {@code key} ended ({@link #SPARED}, {@link #KILLED}, {@link #LEFT}). */
	public static void foe(ServerPlayer player, String key, String outcome) {
		CompoundTag tag = of(player);
		tag.putInt(outcome, tag.getIntOr(outcome, 0) + 1);
		tag.putString("foe." + key, outcome);
		tag.putInt("beaten." + key, ZFighterTraining.of(player).totalLevels());
		tag.putString("deed", outcome);
		tag.putLong("deedDay", player.level().getGameTime() / ZFighterMasters.DAY);
		// (news for a tale waiting on how it ended: ZFighterTales "fate")
		tag.putString("fresh." + key, outcome);
		player.setAttached(MEMORY, tag);
	}

	/** How a fight with {@code key} ended since {@link #unfresh} was last called (a tale waits on it), or null. */
	static @Nullable String fresh(ServerPlayer player, String key) {
		CompoundTag tag = player.getAttached(MEMORY);
		String fate = tag == null ? "" : tag.getStringOr("fresh." + key, "");
		return fate.isEmpty() ? null : fate;
	}

	/** A tale begins to wait on how the next fight with {@code key} ends. */
	static void unfresh(ServerPlayer player, String key) {
		CompoundTag tag = of(player);
		tag.remove("fresh." + key);
		player.setAttached(MEMORY, tag);
	}

	/** A word kept about {@code player} (the Keeper's question's answer, a ward on the wrist...), or "". */
	static String note(ServerPlayer player, String key) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? "" : tag.getStringOr("note." + key, "");
	}

	static void note(ServerPlayer player, String key, String value) {
		CompoundTag tag = of(player);
		tag.putString("note." + key, value);
		player.setAttached(MEMORY, tag);
	}

	/** How {@code player}'s last fight with {@code key} ended, or null if they never fought him to the end. */
	public static @Nullable String fate(ServerPlayer player, String key) {
		CompoundTag tag = player.getAttached(MEMORY);
		String fate = tag == null ? "" : tag.getStringOr("foe." + key, "");
		return fate.isEmpty() ? null : fate;
	}

	/** {@code player}'s training (all stat levels) when they last beat {@code key}, or -1 if they never have. */
	public static int beatenAt(ServerPlayer player, String key) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? -1 : tag.getIntOr("beaten." + key, -1);
	}

	/** One more of {@code what} ({@link #count}). */
	static void bump(ServerPlayer player, String what) {
		CompoundTag tag = of(player);
		tag.putInt(what, tag.getIntOr(what, 0) + 1);
		player.setAttached(MEMORY, tag);
	}

	public static int count(ServerPlayer player, String what) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? 0 : tag.getIntOr(what, 0);
	}

	/** A lesson from a master ({@code dark}: a dark one's, paid for in blood). */
	static void lesson(ServerPlayer player, UUID master, boolean dark) {
		CompoundTag tag = of(player);
		String key = dark ? "darkLessons" : "lessons";
		tag.putInt(key, tag.getIntOr(key, 0) + 1);
		if (!dark) {
			String by = "lessonsBy." + master;
			int n = tag.getIntOr(by, 0) + 1;
			tag.putInt(by, n);
			if (n >= tag.getIntOr("teacherLessons", 0)) {
				tag.putString("teacher", master.toString());
				tag.putInt("teacherLessons", n);
			}
		}
		player.setAttached(MEMORY, tag);
	}

	/** (L8) The name of a master who has taught {@code player}, kept for the god form's ring. */
	static void teacherName(ServerPlayer player, UUID master, String name) {
		CompoundTag tag = of(player);
		tag.putString("teacherName." + master, name);
		player.setAttached(MEMORY, tag);
	}

	/**
	 * (L8) The good masters who have taught {@code player}, most lessons first, at most {@code most}: their names, or empty
	 * for one whose name was never kept (taught before names were).
	 */
	static List<String> teachers(ServerPlayer player, int most) {
		CompoundTag tag = player.getAttached(MEMORY);
		if (tag == null) {
			return List.of();
		}
		List<String> keys = new ArrayList<>();
		for (String key : tag.keySet()) {
			if (key.startsWith("lessonsBy.")) {
				keys.add(key);
			}
		}
		keys.sort(Comparator.comparingInt((String key) -> tag.getIntOr(key, 0)).reversed());
		List<String> names = new ArrayList<>();
		for (int i = 0; i < keys.size() && i < most; i++) {
			names.add(tag.getStringOr("teacherName." + keys.get(i).substring("lessonsBy.".length()), ""));
		}
		return names;
	}

	/** (O4) The good masters who have taught {@code player}, by their UUIDs, most lessons first. */
	static List<UUID> teacherIds(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		if (tag == null) {
			return List.of();
		}
		List<String> keys = new ArrayList<>();
		for (String key : tag.keySet()) {
			if (key.startsWith("lessonsBy.")) {
				keys.add(key);
			}
		}
		keys.sort(Comparator.comparingInt((String key) -> tag.getIntOr(key, 0)).reversed());
		List<UUID> ids = new ArrayList<>();
		for (String key : keys) {
			try {
				ids.add(UUID.fromString(key.substring("lessonsBy.".length())));
			} catch (IllegalArgumentException e) {
				// (not a UUID: skipped)
			}
		}
		return ids;
	}

	/** The good master who has taught {@code player} most, once he has taught enough to come and watch; else null. */
	static @Nullable UUID watcher(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		if (tag == null || tag.getIntOr("teacherLessons", 0) < WATCHER_LESSONS) {
			return null;
		}
		try {
			return UUID.fromString(tag.getStringOr("teacher", ""));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** {@code player}'s master watched their last story fight (he says so when next they meet). */
	static void watched(ServerPlayer player, boolean seen) {
		CompoundTag tag = of(player);
		tag.putBoolean("watched", seen);
		player.setAttached(MEMORY, tag);
	}

	/** A saga told to its end: its technique is the one pupils copy after ({@code technique}, a training id). */
	static void told(ServerPlayer player, int technique) {
		CompoundTag tag = of(player);
		tag.putInt("told", tag.getIntOr("told", 0) + 1);
		tag.putInt("bestTechnique", technique);
		tag.putString("deed", "told");
		tag.putLong("deedDay", player.level().getGameTime() / ZFighterMasters.DAY);
		player.setAttached(MEMORY, tag);
	}

	/** The technique a story was last told with (what pupils copy), or -1. */
	static int bestTechnique(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? -1 : tag.getIntOr("bestTechnique", -1);
	}

	/** {@code player}'s last deed while it is still news ({@link #SPARED}, {@link #KILLED}, {@link #LEFT}, "told"), or null. */
	static @Nullable String freshDeed(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		if (tag == null || tag.getStringOr("deed", "").isEmpty()) {
			return null;
		}
		long day = player.level().getGameTime() / ZFighterMasters.DAY;
		return day - tag.getLongOr("deedDay", Long.MIN_VALUE / 2) <= FRESH_DAYS ? tag.getStringOr("deed", "") : null;
	}

	/** The story (saga index) a friend last ran in with a bean in, or -1 (once a saga: Z7). */
	static int beanStory(ServerPlayer player) {
		CompoundTag tag = player.getAttached(MEMORY);
		return tag == null ? -1 : tag.getIntOr("beanStory", -1);
	}

	static void beanGiven(ServerPlayer player, int story) {
		CompoundTag tag = of(player);
		tag.putInt("beanStory", story);
		player.setAttached(MEMORY, tag);
	}

	/**
	 * The greeting a master gives {@code player} (the last part of its lang key): a good master is cold to one who has
	 * taken dark lessons, mentions a master's watching or fresh news of a fight, or knows them by their stories; a dark
	 * master warms to a killer and sneers at mercy.
	 */
	static String greeting(ServerPlayer player, boolean dark) {
		CompoundTag tag = player.getAttached(MEMORY);
		if (tag == null) {
			return "greet";
		}
		String deed = freshDeed(player);
		if (dark) {
			if (KILLED.equals(deed)) {
				return "greet_blooded";
			}
			if (SPARED.equals(deed)) {
				return "greet_soft";
			}
			return tag.getIntOr(KILLED, 0) > tag.getIntOr(SPARED, 0) ? "greet_blooded" : "greet";
		}
		if (tag.getIntOr("darkLessons", 0) > 0) {
			return "greet_cold";
		}
		if (tag.getBooleanOr("watched", false)) {
			return "greet_watched";
		}
		if (deed != null) {
			return "greet_heard_" + deed;
		}
		return tag.getIntOr("told", 0) > 0 ? "greet_known" : "greet";
	}

	/** A good master is cold to one who has bled for a dark one: his lessons are worth half. */
	static boolean cold(ServerPlayer player) {
		return count(player, "darkLessons") > 0;
	}
}
