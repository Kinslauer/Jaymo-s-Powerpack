package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * What folk say to a player in passing about the player themselves (Andy, 2026-12-25: "it should be something, anything
 * DIRECTLY related to them"): first what's between the two of them ({@link Recollections#passing}), then what they know of
 * the player's story ({@link PlayerStory}). What their town heard ({@link Deeds}) and what they can see (gear, dirt, blood...)
 * come after, and wait while the speaker has something truer to say ({@link Mentions#may}).
 * <p>
 * Each chapter is brought up at most once a day, and by any one person once. A chapter nobody has brought up yet is real
 * news: it doesn't wait for the quiet between remarks ({@link Mentions#CALM}), that once.
 */
final class StoryRemarks {
	// ---- tuning ----
	/** How often each player is looked at (ticks), how near someone speaks up (blocks), and the chance they do at a look. */
	static final int LOOK_EVERY = 40;
	static final double RANGE = 6.0;
	static final float CHANCE = 0.35F;
	/** A chapter isn't brought up again within this long (ticks). */
	static final long AGAIN = 24000L;

	/** A chapter someone could bring up, and how they know it. */
	private record Next(PlayerStory.Chapter chapter, PlayerStory.Step step) {
	}

	private StoryRemarks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StoryRemarks::tick);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((server.getTickCount() + player.getId()) % LOOK_EVERY != 0 || !player.isAlive() || player.isSpectator() || player.isInvisible()) {
				continue;
			}
			ServerLevel level = player.level();
			boolean calm = Mentions.due(player, level.getGameTime());
			if (!calm && PlayerStory.of(player).stream().noneMatch(c -> c.said() < 0L) || player.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			if (Conversations.busy(player) || Menus.asking(player) || Handshakes.awaited(player)) {
				continue;
			}
			List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE), e -> speaks(e, player));
			near.sort(Comparator.comparingDouble(player::distanceToSqr));
			for (LivingEntity who : near) {
				if (Mentions.turn(level, who, player) && remark(level, player, who, calm)) {
					break;
				}
			}
			if (Mentions.due(player, level.getGameTime()) && RopeMarks.shows(player)) {
				// (nobody grown had anything to say: a child asks what grown folk don't)
				level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE), v -> v.isBaby() && v.isAlive() && !v.isSleeping()
					&& !Outlaws.is(v) && v.hasLineOfSight(player)).stream().filter(v -> Mentions.may(level, v, player)).findFirst()
					.ifPresent(v -> marks(level, player, v));
			}
		}
	}

	/** {@code e} is one of a settlement's grown people, about their day, who can see {@code player} and would speak to them. */
	static boolean speaks(LivingEntity e, ServerPlayer player) {
		return Deeds.friendly(e) && e.isAlive() && !e.isBaby() && !e.isSleeping() && !Captives.bound(e) && !Downed.isDowned(e)
			&& !(e instanceof Mob m && (m.isAggressive() || m.getTarget() != null || Handshakes.engaged(m) || Approaches.talking(m)))
			&& !(e instanceof Villager v && (Outlaws.is(v) || Introductions.wary(player, v))) && e.hasLineOfSight(player);
	}

	/** {@code who} has something to say to {@code player} that's about the two of them, or the player's story. */
	static boolean has(ServerLevel level, Entity who, ServerPlayer player) {
		return who instanceof LivingEntity e && (Recollections.hasPassing(e, player) || WoreTheRope.hasWord(e, player) || OwnWord.hasWord(e, player) || SkyTalk.hasWord(e, player) || next(level, player, e, true) != null) && speaks(e, player);
	}

	/** {@code who} says it, if they have anything to say; {@code calm}: no remark was made to the player lately (else only news). */
	private static boolean remark(ServerLevel level, ServerPlayer player, LivingEntity who, boolean calm) {
		if (calm) {
			Component between = Recollections.passing(who, player, who.getRandom());
			if (between != null) {
				Speech.sayTo(level, who, player, between, Speech.WHITE);
				Mentions.made(level, who, player, between);
				return true;
			}
		}
		if (calm && (SkyTalk.speak(level, player, who) || WoreTheRope.speak(level, player, who) || OwnWord.speak(level, player, who))) {
			return true;
		}
		Next next = next(level, player, who, calm);
		if (next == null) {
			return calm && !Deeds.owes(level, player) && marks(level, player, who);
		}
		List<Component> ways = new ArrayList<>(PlayerStory.wordings(level, player, who, next.chapter(), next.step()));
		ways.removeIf(w -> Mentions.again(player, w));
		if (ways.isEmpty()) {
			return false;
		}
		Component words = ways.get(who.getRandom().nextInt(ways.size()));
		if (who instanceof Mob m) {
			m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		Speech.sayTo(level, who, player, words, Speech.WHITE);
		PlayerStory.tell(who, player, next.chapter());
		PlayerStory.said(player, next.chapter(), level.getGameTime());
		Mentions.made(level, who, player, words);
		return true;
	}

	/** {@code who} speaks of the marks they see on {@code player} ({@link RopeMarks}), if there are any they haven't spoken of. */
	private static boolean marks(ServerLevel level, ServerPlayer player, LivingEntity who) {
		List<Component> ways = new ArrayList<>(RopeMarks.remark(player, who));
		boolean gold = ways.isEmpty();
		if (gold) {
			ways.addAll(SolmeriKin.remark(player, who));
		}
		ways.removeIf(w -> Mentions.again(player, w));
		if (ways.isEmpty()) {
			return false;
		}
		Component words = ways.get(who.getRandom().nextInt(ways.size()));
		Speech.sayTo(level, who, player, words, Speech.WHITE);
		if (gold) {
			SolmeriKin.spoke(player, who);
		} else {
			RopeMarks.spoke(player, who);
		}
		Mentions.made(level, who, player, words);
		return true;
	}

	/**
	 * The latest chapter {@code who} knows of and could bring up now; one nobody has brought up yet comes first, then one who went
	 * back for the others ({@link PlayerStory.Kind#RESCUER}). Null if none.
	 */
	private static @Nullable Next next(ServerLevel level, ServerPlayer player, LivingEntity who, boolean calm) {
		long now = level.getGameTime();
		Next best = null;
		List<PlayerStory.Chapter> story = PlayerStory.of(player);
		for (int i = story.size() - 1; i >= 0; i--) {
			PlayerStory.Chapter c = story.get(i);
			boolean news = c.said() < 0L;
			boolean leads = c.type() == PlayerStory.Kind.RESCUER;
			if (best != null && !news && !leads || !news && (!calm || now - c.said() < AGAIN)) {
				continue;
			}
			PlayerStory.Step step = PlayerStory.knows(level, player, who, c);
			if (c.type() == PlayerStory.Kind.START && (OwnWord.answered(player, who) || PlayerStory.knows(player, who, PlayerStory.Kind.AIM) != null
				|| PlayerStory.knows(player, who, PlayerStory.Kind.RESCUER) != null)) {
				// (they've had the player's own word on it: OwnWord has what comes of that; or how it ended is the better story: Andy's picks, "Finishing your aim changes what they say")
				continue;
			}
			if (step == null || PlayerStory.told(who, player, c) || PlayerStory.wordings(level, player, who, c, step).isEmpty()) {
				continue;
			}
			best = new Next(c, step);
			if (news) {
				break;
			}
		}
		return best;
	}
}
