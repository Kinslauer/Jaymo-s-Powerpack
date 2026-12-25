package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "match the npcs to these climate maps too, anyone that doesnt match comments and is commented on".
 * Someone of a harsher land's heritage away from it ({@link HomeLands#atHome}; the mild lands' folk and the Verdant are
 * at home anywhere), in the Overworld:
 * <ul>
 * <li>a villager says so aloud now and then, missing home ({@link #SAY_CHANCE}, at most once a day, {@link #DAY}), and
 * when chatted with (MCA's talk menu, {@link #chat});</li>
 * <li>the folk at home round them remark on them ({@link #remarkOn}): each of them at most once a day, and the one they
 * talk of at most once in {@link #REMARKED_EVERY};</li>
 * <li>a player is remarked on the same way, to their face, and now and then thinks of home: a grey line over their own
 * head ({@link #THOUGHT_COLOUR}, at most once a day).</li>
 * </ul>
 * Lines by the land they're of ({@link HomeLands.Land}): {@code speech.jaymoskingdoms.astray.<home|about|you|thought>.<land>.<n>}.
 */
public final class OutOfPlace {
	/** How often it's looked at (ticks), and a day (game ticks): each says their piece at most once in one. */
	static final int CHECK_TICKS = 100;
	static final long DAY = 24_000L;
	/** The chance a check that someone out of place says (or thinks) their piece, with their day's piece unsaid: about once in five minutes heard. */
	static final float SAY_CHANCE = 1.0F / 60.0F;
	/** The chance a check that someone near remarks on one out of place, and how seldom one is remarked on (ticks). */
	static final float REMARK_CHANCE = 0.25F;
	static final long REMARKED_EVERY = 3_600L;
	/** How near the folk who remark must be, and how far off a player hears it (blocks). */
	static final double REMARK_RANGE = 8.0, HEAR = 16.0;
	/** Chatted with (MCA's talk menu), the chance it turns to being far from home. */
	public static final float CHAT_CHANCE = 0.3F;
	/** Lines of each kind for each land. */
	static final int LINES = 3;
	/** A player's own thought of home: grey. */
	static final int THOUGHT_COLOUR = 0xAAAAAA;

	/** When each one last said their piece (out of place, or of someone who is); a player's last thought; when each was last remarked on. */
	private static final Map<UUID, Long> SAID = new HashMap<>(), THOUGHT = new HashMap<>(), REMARKED = new HashMap<>();

	private OutOfPlace() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(OutOfPlace::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SAID.clear();
			THOUGHT.clear();
			REMARKED.clear();
		});
	}

	/** {@code e}'s heritage if they're out of their land where they stand (in the Overworld); null if they're at home. */
	static Heritage.@Nullable Kind astray(LivingEntity e) {
		Heritage.Kind kind = e instanceof ServerPlayer player ? Heritage.of(player) : VillagerHeritage.of(e);
		if (kind == null || HomeLands.home(kind) == null || !Stacked.in(e, Level.OVERWORLD) || SkyFolk.at(e.level(), e.blockPosition())) {
			return null;
		}
		return HomeLands.atHome(kind, e.level(), e.blockPosition()) ? null : kind;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_TICKS != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		RandomSource random = server.overworld().getRandom();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || StoryStasis.holding(player) || StoryBegin.waiting(player)) {
				continue;
			}
			Heritage.Kind kind = astray(player);
			if (kind == null) {
				continue;
			}
			if (now - THOUGHT.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) >= DAY && random.nextFloat() < SAY_CHANCE) {
				THOUGHT.put(player.getUUID(), now);
				Speech.privately(player, player, line("thought", kind, random), THOUGHT_COLOUR);
			} else {
				remarkOn(player.level(), player, kind, now, random);
			}
		}
		for (LivingEntity villager : new ArrayList<>(VillagerHeritage.LOADED)) {
			if (!(villager.level() instanceof ServerLevel level) || !villager.isAlive() || villager.isRemoved() || villager.isSleeping()
				|| level.getNearestPlayer(villager, HEAR) == null) {
				continue;
			}
			Heritage.Kind kind = astray(villager);
			if (kind == null) {
				continue;
			}
			if (!villager.isBaby() && calm(villager) && fresh(villager, now) && random.nextFloat() < SAY_CHANCE) {
				SAID.put(villager.getUUID(), now);
				Speech.say(level, villager, own(villager, kind, random), Speech.WHITE, HEAR);
			} else {
				remarkOn(level, villager, kind, now, random);
			}
		}
		if (SAID.size() > 4_000) {
			SAID.values().removeIf(at -> now - at >= DAY);
			REMARKED.values().removeIf(at -> now - at >= REMARKED_EVERY);
		}
	}

	/**
	 * One of the folk near {@code subject} (who's of {@code kind} and out of its land), at home here and of another blood,
	 * who hasn't had their say today and can see them, remarks on them: aloud, or to a player's face.
	 */
	private static void remarkOn(ServerLevel level, LivingEntity subject, Heritage.Kind kind, long now, RandomSource random) {
		if (now - REMARKED.getOrDefault(subject.getUUID(), Long.MIN_VALUE / 2) < REMARKED_EVERY || random.nextFloat() >= REMARK_CHANCE) {
			return;
		}
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, subject.getBoundingBox().inflate(REMARK_RANGE),
			e -> e != subject && e.isAlive() && !e.isBaby() && !e.isSleeping() && VillagerHeritage.eligible(e) && VillagerHeritage.of(e) != null
				&& VillagerHeritage.of(e) != kind && astray(e) == null && fresh(e, now) && calm(e) && e.hasLineOfSight(subject));
		if (near.isEmpty()) {
			return;
		}
		LivingEntity speaker = near.get(random.nextInt(near.size()));
		// (one thing at a time: a remark waits on the last one's answer, Mentions)
		if (subject instanceof ServerPlayer p && !Mentions.may(level, speaker, p)) {
			return;
		}
		Component said = line(subject instanceof ServerPlayer ? "you" : "about", kind, random);
		if (subject instanceof ServerPlayer p && Mentions.again(p, said)) {
			return;
		}
		SAID.put(speaker.getUUID(), now);
		REMARKED.put(subject.getUUID(), now);
		if (subject instanceof ServerPlayer player) {
			Speech.sayTo(level, speaker, player, said, Speech.WHITE);
			Mentions.made(level, speaker, player, said);
		} else {
			Speech.say(level, speaker, said, Speech.WHITE, HEAR);
		}
	}

	/**
	 * (MCA's talk menu, chatting) one out of their land talks of missing it; one at home talks of how far the player is from
	 * theirs, if they are. Null if neither, or not this time ({@link #CHAT_CHANCE}).
	 */
	public static @Nullable Component chat(LivingEntity villager, ServerPlayer player) {
		RandomSource random = villager.getRandom();
		if (random.nextFloat() >= CHAT_CHANCE) {
			return null;
		}
		Heritage.Kind own = astray(villager);
		if (own != null) {
			return own(villager, own, random);
		}
		Heritage.Kind theirs = astray(player);
		return theirs != null && theirs != VillagerHeritage.of(villager) ? line("you", theirs, random) : null;
	}

	/**
	 * What {@code villager} (out of their land, of {@code kind}) mutters of home; one of the Divine-born come down, a hint
	 * at why they're here ({@link Fallen}).
	 */
	private static Component own(LivingEntity villager, Heritage.Kind kind, RandomSource random) {
		String why = kind == Heritage.Kind.DIVINE ? Fallen.why(villager) : null;
		return why != null ? Component.translatable("speech.jaymoskingdoms.astray.fallen." + why + "." + random.nextInt(LINES)) : line("home", kind, random);
	}

	/** One of the {@code which} lines for {@code kind}'s land, its heritage's name for {@code %1$s}. */
	private static Component line(String which, Heritage.Kind kind, RandomSource random) {
		HomeLands.Land land = HomeLands.home(kind);
		return Component.translatable("speech.jaymoskingdoms.astray." + which + "." + (land == null ? "snow" : land.key()) + "." + random.nextInt(LINES),
			Component.translatable("heritage.jaymoskingdoms." + kind.key()));
	}

	/** Not yet had their say today. */
	private static boolean fresh(LivingEntity e, long now) {
		return now - SAID.getOrDefault(e.getUUID(), Long.MIN_VALUE / 2) >= DAY;
	}

	/** Not fighting, down, or with danger about (nobody muses on the weather with the village burning). */
	private static boolean calm(LivingEntity e) {
		return !(e instanceof Mob mob && mob.getTarget() != null) && !Downed.isDowned(e) && !Emergencies.in(e) && !Outlaws.is(e);
	}
}
