package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-25): "a way for every player to have a consistent story throughout the world, something like a tag system
 * that travels with them, that every npc can read before their interactions, so everything makes sense".
 * <p>
 * A player's story is a short list of {@link Chapter}s on the player: how their life started ({@link StoryTalk#landed}) and
 * the big things they've done since ({@link Kind}). Nobody reads it whole. What someone knows of a chapter ({@link #knows})
 * follows from where they are and how long ago it was: folk about the place know it at once ({@link Step#THERE}); word goes
 * out at {@link #BLOCKS_A_DAY}, slower to anyone who lives off a realm's land, and reaches the near ones with your name on it
 * ({@link Step#HEARD}) and the far ones without ({@link Step#FAR}: "someone", and they aren't sure it's you). Nothing is
 * stored for each town and nothing ticks: it's worked out when it's asked.
 * <p>
 * What's done under a mask isn't written down (it's the mask's), and someone who can't tell who you are knows none of it.
 * A new life starts a clean story: the attachment goes with the old one (Powers' {@code Mortality.wipe}).
 */
public final class PlayerStory {
	// ---- tuning ----
	/** How near (blocks) a chapter's place folk were there for it. */
	static final double THERE_WITHIN = 112.0;
	/** How far word goes in a day (blocks; as a crime's news does down a road), the soonest it gets anywhere (ticks), and how many times longer it takes to reach someone off any realm's land. */
	static final double BLOCKS_A_DAY = CrimeWord.ROAD_BLOCKS_A_DAY;
	static final long SOONEST = CrimeWord.ROAD_MIN_TICKS;
	static final int OFF_THE_ROAD = 2;
	/** Within this many blocks of the place, word still has your name on it. */
	static final double NAMED_WITHIN = 1200.0;
	static final long DAY = 24000L;
	/** The most chapters kept; the oldest that folk would forget anyway goes first. */
	static final int MOST = 24;
	/** The same thing done again at the same place this long after (ticks) is news again. */
	static final long NEWS_AGAIN = 7L * DAY;
	/** Hearts with a villager from which they'd know who raised you: you'd have told a friend. */
	static final int FRIEND_HEARTS = 30;

	/**
	 * What a chapter is about: how many days folk talk of it (0: for good), and how many lines there are for someone who was
	 * there, who heard it with your name, and who heard it without ({@code story.jaymoskingdoms.told.<kind>.<there|heard|far>.N}).
	 */
	enum Kind {
		/** How this life started ({@code about}: the start). Those about the place use their own lines ({@link StoryTalk#met}). */
		START(21, 0, 0, 0),
		/** A camp's raid on a town beaten off, a siege of it broken, with the player among its defenders. */
		RAID(0, 3, 3, 3),
		SIEGE(0, 3, 3, 3),
		/** A captive brought home to their town. */
		RESCUE(21, 3, 3, 3),
		/** Got away from a camp that held them ({@link RopeMarks}). */
		ESCAPE(21, 3, 3, 3),
		/** Got away from a camp, then went back for others till the aim was done: what folk speak of first from then on. */
		RESCUER(0, 3, 3, 3),
		/** A crime heavy enough to be outlawed for ({@code about}: the crime, {@code recall.jaymoskingdoms.crime.<about>}). */
		OUTLAW(21, 3, 3, 3),
		/** Out of a realm's cells before the time was up. */
		BROKE_OUT(21, 3, 3, 3),
		/** A bout won in the fight pit. */
		PIT(14, 3, 3, 3),
		/** What they set out to do, done ({@code about}: the aim). */
		AIM(0, 3, 3, 3),
		/** What they set out to do, thrown over. Those about the start have their own say ({@code LifeAims}' scorn). */
		AIM_BROKEN(21, 0, 3, 3);

		final int days, there, heard, far;

		Kind(int days, int there, int heard, int far) {
			this.days = days;
			this.there = there;
			this.heard = heard;
			this.far = far;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		static @Nullable Kind of(String key) {
			for (Kind k : values()) {
				if (k.key().equals(key)) {
					return k;
				}
			}
			return null;
		}

		int lines(Step step) {
			return switch (step) {
				case THERE -> this.there;
				case HEARD -> this.heard;
				case FAR -> this.far;
			};
		}
	}

	/** How someone knows a chapter: they were about when it happened; word reached them, with a name; word reached them without. */
	enum Step {
		THERE, HEARD, FAR;

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/**
	 * One thing in a player's story: what ({@link Kind}), what about it (a start, a crime, an aim; else empty), the town it
	 * was in or against (its name; else empty), where and in which world, when (game time), and when anyone last brought it up
	 * to the player (-1: nobody yet).
	 */
	record Chapter(String kind, String about, String town, BlockPos at, String dimension, long time, long said) {
		static final Codec<Chapter> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Chapter::kind),
			Codec.STRING.optionalFieldOf("about", "").forGetter(Chapter::about),
			Codec.STRING.optionalFieldOf("town", "").forGetter(Chapter::town),
			BlockPos.CODEC.fieldOf("at").forGetter(Chapter::at),
			Codec.STRING.optionalFieldOf("dimension", "minecraft:overworld").forGetter(Chapter::dimension),
			Codec.LONG.fieldOf("time").forGetter(Chapter::time),
			Codec.LONG.optionalFieldOf("said", -1L).forGetter(Chapter::said)).apply(i, Chapter::new));

		/** Tells it from the others: the same thing done in the same town is one chapter. */
		String id() {
			return this.kind + "/" + this.about + "/" + this.town;
		}

		@Nullable Kind type() {
			return Kind.of(this.kind);
		}

		Chapter saidAt(long now) {
			return new Chapter(this.kind, this.about, this.town, this.at, this.dimension, this.time, now);
		}
	}

	/** On a player: their story so far, oldest first. Saved, kept through death. */
	static final AttachmentType<List<Chapter>> STORY = AttachmentRegistry.create(JaymosKingdoms.id("player_story"),
		builder -> builder.persistent(Chapter.CODEC.listOf()).copyOnDeath());

	private PlayerStory() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("player story attachment: {}", STORY);
	}

	// ---- writing it ----------------------------------------------------------------------------------------------------

	/** {@code player}'s story so far, oldest first. */
	static List<Chapter> of(ServerPlayer player) {
		return player.getAttachedOrElse(STORY, List.of());
	}

	/** {@code player} did something folk will talk of, at the seat of {@code town} (null: where they stand). Not under a mask. */
	static void add(ServerPlayer player, Kind kind, String about, @Nullable Faction town) {
		if (kind != Kind.START && Identities.maskedAs(player) != null) {
			return;
		}
		ServerLevel level = player.level();
		write(player, new Chapter(kind.key(), about, town == null ? "" : town.name(), town == null ? player.blockPosition() : town.seat(),
			level.dimension().identifier().toString(), level.getGameTime(), -1L));
	}

	/** Puts {@code fresh} in {@code player}'s story, in place of the same thing done before; past {@link #MOST}, one folk forget goes. */
	static void write(ServerPlayer player, Chapter fresh) {
		List<Chapter> next = new ArrayList<>(of(player));
		Chapter put = fresh;
		for (Chapter old : next) {
			if (old.id().equals(fresh.id()) && fresh.time() - old.time() < NEWS_AGAIN) {
				put = fresh.saidAt(old.said());
			}
		}
		next.removeIf(old -> old.id().equals(fresh.id()));
		next.add(put);
		while (next.size() > MOST) {
			Chapter drop = next.get(0);
			for (Chapter c : next) {
				Kind k = c.type();
				if (k == null || k.days > 0) {
					drop = c;
					break;
				}
			}
			next.remove(drop);
		}
		player.setAttached(STORY, List.copyOf(next));
	}

	/** Someone just brought {@code chapter} up to {@code player}. */
	static void said(ServerPlayer player, Chapter chapter, long now) {
		player.setAttached(STORY, of(player).stream().map(c -> c.id().equals(chapter.id()) ? c.saidAt(now) : c).toList());
	}

	// ---- reading it ----------------------------------------------------------------------------------------------------

	/** How {@code who} knows of {@code chapter} of {@code player}'s story, or null if they don't. */
	static @Nullable Step knows(ServerLevel level, ServerPlayer player, LivingEntity who, Chapter chapter) {
		Kind kind = chapter.type();
		long age = level.getGameTime() - chapter.time();
		if (kind == null || age < 0L || kind.days > 0 && age > kind.days * DAY || Identities.hiddenFrom(player, who)
			|| !level.dimension().identifier().toString().equals(chapter.dimension())) {
			return null;
		}
		double blocks = Math.sqrt(who.blockPosition().distSqr(chapter.at()));
		if (blocks <= THERE_WITHIN || kind == Kind.START && StoryTalk.about(player, who)) {
			return Step.THERE;
		}
		Faction home = Banners.owner(level.getServer(), ChunkPos.containing(who.blockPosition()));
		return age < travel(blocks, home != null && home.type() != FactionType.BARBARIAN) ? null
			: blocks <= NAMED_WITHIN ? Step.HEARD : Step.FAR;
	}

	/** How long (ticks) word takes to go {@code blocks}, to someone on a realm's land ({@code settled}) or off it. */
	static long travel(double blocks, boolean settled) {
		long ticks = Math.max(SOONEST, Math.round(blocks / BLOCKS_A_DAY * DAY));
		return settled ? ticks : ticks * OFF_THE_ROAD;
	}

	/** How {@code who} knows how {@code player}'s life started, if they do and it was as one of {@code starts}; else null. */
	static @Nullable Step knowsStart(ServerPlayer player, LivingEntity who, LifeStory.Start... starts) {
		if (!(who.level() instanceof ServerLevel level)) {
			return null;
		}
		for (Chapter c : of(player)) {
			if (c.type() != Kind.START) {
				continue;
			}
			for (LifeStory.Start s : starts) {
				if (s.name().toLowerCase(Locale.ROOT).equals(c.about())) {
					return knows(level, player, who, c);
				}
			}
		}
		return null;
	}

	/** How {@code who} knows of anything of {@code kind} in {@code player}'s story, or null if they know of none. */
	static @Nullable Step knows(ServerPlayer player, LivingEntity who, Kind kind) {
		if (who.level() instanceof ServerLevel level) {
			for (Chapter c : of(player)) {
				Step step = c.type() == kind ? knows(level, player, who, c) : null;
				if (step != null) {
					return step;
				}
			}
		}
		return null;
	}

	/** Who raised {@code player} (the key of their answer), if {@code who} would know: a friend, or the family they live with. */
	static @Nullable String raisedBy(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || Identities.hiddenFrom(player, who)
			|| McaCompat.heartsOf(v, player) < FRIEND_HEARTS && !FarmhandHome.familyOf(v, player)) {
			return null;
		}
		LifeStory.Answer raised = LifeStory.answer(player, LifeStory.Question.RAISED);
		return raised == null ? null : raised.key();
	}

	/** What {@code who}, who knows {@code chapter} at {@code step}, could say of it: every wording of it, or none. */
	static List<Component> wordings(ServerLevel level, ServerPlayer player, LivingEntity who, Chapter chapter, Step step) {
		Kind kind = chapter.type();
		if (kind == null) {
			return List.of();
		}
		if (kind == Kind.START && step == Step.THERE) {
			return StoryTalk.met(level, player, who);
		}
		Component town = chapter.town().isEmpty() ? Component.translatable("story.jaymoskingdoms.told.no_town") : Component.literal(chapter.town());
		Component about = switch (kind) {
			case OUTLAW -> Component.translatable("recall.jaymoskingdoms.crime." + chapter.about());
			case AIM -> Component.translatable("aim.jaymoskingdoms." + chapter.about() + ".title");
			default -> Component.empty();
		};
		List<Component> out = new ArrayList<>();
		for (int n = 0; n < kind.lines(step); n++) {
			out.add(Component.translatable("story.jaymoskingdoms.told." + kind.key() + "." + step.key() + "." + n, Recollections.nameTo(player, who), town, about));
		}
		return out;
	}

	/** Whether {@code who} has brought {@code chapter} up to {@code player} already (each does once). */
	static boolean told(LivingEntity who, ServerPlayer player, Chapter chapter) {
		Long at = Recollections.bearingOf(who, player).talks().get(TOLD + chapter.id());
		return at != null && at >= Math.floorDiv(chapter.time(), DAY);
	}

	/** {@code who} has now brought {@code chapter} up to {@code player}. */
	static void tell(LivingEntity who, ServerPlayer player, Chapter chapter) {
		tell(who, player, TOLD + chapter.id());
	}

	/** {@code who} has now spoken to {@code player} of {@code key}, today. */
	static void tell(LivingEntity who, ServerPlayer player, String key) {
		long day = Math.floorDiv(who.level().getGameTime(), DAY);
		Recollections.bear(who, player, b -> {
			Map<String, Long> m = new java.util.HashMap<>(b.talks());
			m.put(key, day);
			return new Recollections.Bearing(b.trust(), b.respect(), b.warmth(), b.settled(), Map.copyOf(m), b.quarrel());
		});
	}

	/** {@code who} has brought up how {@code player}'s life started, or ({@link #startTold}) has already. */
	static void tellStart(LivingEntity who, ServerPlayer player) {
		for (Chapter c : of(player)) {
			if (c.type() == Kind.START) {
				tell(who, player, c);
			}
		}
	}

	static boolean startTold(LivingEntity who, ServerPlayer player) {
		return of(player).stream().anyMatch(c -> c.type() == Kind.START && told(who, player, c));
	}

	/** The key in a villager's {@link Recollections.Bearing#talks} for a chapter they've brought up. */
	private static final String TOLD = "story/chapter/";
}
