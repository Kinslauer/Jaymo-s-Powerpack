package com.jaymoskingdoms;

import com.jaymoskingdoms.Likes.Profile;
import com.jaymoskingdoms.Likes.Thing;
import com.jaymoskingdoms.Temperaments.Temperament;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.DarkAltars;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Playing to the crowd (Andy's picks E1 and E6, 2026-12-03, after Fable II). An expression from Powers' ] wheel
 * ({@code core.Expressions}) is a performance: everyone within {@link #RANGE} who can see you takes it as they like
 * ({@link #expressed}), and one you face squarely within {@link #AIM_RANGE} takes it twice as much (aimed at them).
 * <ul>
 * <li>How it goes down is their likes and dislikes ({@link Likes}) and their nature (a cheerful soul enjoys a joke, the
 * timid shrink from a growl, the devout like a prayer and not a wink). A strong one counts for more, a weak one for less,
 * and one that backfired (too late, a belch gone wrong) puts nearly everyone off, while the spiteful and the children
 * laugh at you.</li>
 * <li>What shows: heads turn; a few say what they think in bubbles; those who love it clap; a timid one runs from a scary
 * one; a child copies you, hopping about.</li>
 * <li>What it does: a heart (up or down) the first time each day for each kind with each person, their opinion of you
 * (funny, frightening, attractive: {@link Opinions}; calm ones earn respect, {@link Bearings}), and their tension with
 * you (Hails). Seeing them love or hate it plainly tells you that they do ({@link Likes#learn}).</li>
 * </ul>
 * <b>Requests</b> (E6, Andy's answer: "once you're known in a town, about one every few minutes while you're in its
 * streets; never in a fight or a talk"): someone calls out for a turn (dance for us, show us your muscles, scare my
 * brother) in a hail bubble; do it within {@link #REQUEST_TICKS} where they can see it for hearts, a coin or a small gift,
 * and a little standing in the town.
 * <p>
 * Follow me ({@link Admirers#followMe}) and a friend's "show me something" ask ({@link FriendAsks#showed}) are taken here too.
 */
public final class Crowd {
	/** Who watches (blocks), and who it's aimed at. */
	static final double RANGE = 16.0, AIM_RANGE = 6.0;
	/** How square on you must face someone to aim it at them (the cosine of the angle off your look). */
	static final double AIM_FACING = 0.9;
	/** The most who say something about one expression. */
	static final int SPEAKERS = 3;
	/** What each kind does to their opinion of you, a liked one and a disliked one ({@link Opinions#move}). */
	static final int FUNNY_AMUSES = 3, FLIRTY_CHARMS = 3, FLIRTY_PUTS_OFF = 3, SCARY_FRIGHTENS = 4, SCARY_SHOCKS = 8;
	/** Requests: known in a town from this standing; one every this many ticks or so (a third more at random); the asker this near; this long to do it. */
	static final int KNOWN_REP = 100, REQUEST_EVERY = 20 * 60 * 3, REQUEST_RANGE = 12, REQUEST_TICKS = 20 * 60;
	/** A request done: hearts (a strong one more), the town's regard, and the coin (milli). */
	static final int REQUEST_HEARTS = 2, REQUEST_REP = 2;
	static final long REQUEST_COIN = Money.worth(1) / 2;
	static final int LINES = 3;
	static final int SAY = Speech.WHITE;

	/** What each topic's requests ask for, by name (a kind of turn, or one expression). */
	private static final Map<Thing, String[]> ASKS = Map.of(
		Thing.FUNNY, new String[] {"dance", "flex", "chicken"},
		Thing.SCARY, new String[] {"growl", "roar", "threaten"},
		Thing.FLIRTY, new String[] {"kiss", "wink", "pose"},
		Thing.CALM, new String[] {"bow", "salute", "curtsy"});

	/** A request called out: by whom, for which expression (or any of its kind, {@code name} empty), till when. */
	private record Request(UUID asker, Thing kind, String name, long until) {
	}

	private static final Map<UUID, Request> REQUESTS = new HashMap<>();
	/** Player → when the next request may come (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** "player|person|kind" → the day it last moved their hearts. Not kept. */
	private static final Map<String, Long> COUNTED = new HashMap<>();

	private Crowd() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Crowd::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			REQUESTS.remove(handler.player.getUUID());
			NEXT.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			REQUESTS.clear();
			NEXT.clear();
			COUNTED.clear();
		});
	}

	/**
	 * (Jaymo's Powers, by reflection) {@code player} made expression {@code name} of {@code topic}, {@code how} it went
	 * (0 weak, 1 strong, 2 backfired).
	 */
	public static void expressed(ServerPlayer player, String name, String topic, int how) {
		if ("kneel".equals(name) || "pray".equals(name)) {
			// kneeling at the Ash Whisperer's hidden altar with a captive
			DarkAltars.knelt(player);
		}
		Thing kind = Thing.topic(topic);
		if (kind == null || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		boolean backfired = how == 2;
		Mob aimed = aimed(player);
		List<Mob> crowd = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE),
			m -> m.isAlive() && !m.isNoAi() && Temperaments.humanoid(m) && !m.isSleeping() && !Downed.isDowned(m)
				&& m.distanceToSqr(player) <= RANGE * RANGE && m.hasLineOfSight(player) && !Hails.foe(m, player) && !Captives.bound(m));
		List<Mob> speakers = new ArrayList<>(crowd);
		java.util.Collections.shuffle(speakers, new java.util.Random(random.nextLong()));
		int spoken = 0;
		long day = Deeds.today(level.getServer());
		for (Mob m : crowd) {
			int score = score(m, kind, how, name);
			boolean at = m == aimed;
			watch(m, player);
			effect(level, player, m, kind, score, at, day, backfired);
			// a child copies a turn it liked, hopping about
			if (m.isBaby() && score > 0 && m.onGround()) {
				m.setDeltaMovement(m.getDeltaMovement().add(0.0, 0.42, 0.0));
				m.needsSync = true;
			}
			if (score >= 2 && !m.isBaby() && random.nextInt(3) == 0) {
				// a clap
				m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			if (score <= -2 && kind == Thing.SCARY && m instanceof Villager v && (m.isBaby() || Temperaments.is(m, Temperament.TIMID))) {
				Frights.scare(level, v, player.position());
			}
			Profile p = Likes.of(m);
			if (p != null && Math.abs(score) >= 2 && (p.likes(kind) || p.dislikes(kind))) {
				// plain to see: you know now how they take it
				Likes.learn(player, m, p.fact(kind));
			}
			if (spoken < SPEAKERS && speakers.indexOf(m) < SPEAKERS * 2 && (score != 0 || at)) {
				spoken++;
				Speech.say(level, m, Component.translatable("crowd.jaymoskingdoms." + tone(m, kind, score, backfired, name) + "." + random.nextInt(LINES)),
					score < 0 ? Speech.YELLOW : SAY, RANGE);
			}
		}
		if (!backfired) {
			done(level, player, kind, name, how, crowd);
			FriendAsks.showed(player, kind, crowd);
			if (name.equals("follow_me")) {
				Admirers.followMe(player, crowd);
			}
		}
	}

	/** How {@code m} takes it: about -3 to 3. */
	static int score(Mob m, Thing kind, int how, String name) {
		Profile p = Likes.of(m);
		Temperament t = Temperaments.of(m);
		boolean backfired = how == 2;
		if (backfired) {
			// gone wrong: the spiteful, the hotheads and the children laugh at you; a belch or fart gone wrong disgusts the rest
			if (m.isBaby() || t == Temperament.SPITEFUL || t == Temperament.HOTHEADED) {
				return 1;
			}
			return name.equals("belch") || name.equals("fart") ? -2 : -1;
		}
		int score = 0;
		if (p != null && p.likes(kind)) {
			score += 2;
		}
		if (p != null && p.dislikes(kind)) {
			score -= 2;
		}
		score += nature(t, kind, m.isBaby());
		if (how == 1) {
			// strong: it lands harder either way
			score += Integer.signum(score);
		} else if (how == 0) {
			// weak: it hardly lands
			score = score / 2;
		}
		return Math.max(-3, Math.min(3, score));
	}

	/** How their nature takes a kind of expression: 1, 0 or -1. */
	private static int nature(@Nullable Temperament t, Thing kind, boolean child) {
		if (child) {
			return kind == Thing.FUNNY ? 1 : kind == Thing.SCARY ? -1 : 0;
		}
		if (t == null) {
			return 0;
		}
		return switch (kind) {
			case FUNNY -> switch (t) {
				case CHEERFUL, HOTHEADED, GREEDY, BRAVE -> 1;
				case GLOOMY, DEVOUT, PROUD -> -1;
				default -> 0;
			};
			case SCARY -> switch (t) {
				case BRAVE, HOTHEADED, SPITEFUL -> 1;
				case TIMID, KINDHEARTED, CHEERFUL, DEVOUT -> -1;
				default -> 0;
			};
			case FLIRTY -> switch (t) {
				case CHEERFUL, GREEDY -> 1;
				case DEVOUT, SUSPICIOUS, GLOOMY, DUTIFUL -> -1;
				default -> 0;
			};
			case CALM -> switch (t) {
				case DEVOUT, DUTIFUL, PROUD, KINDHEARTED -> 1;
				case HOTHEADED -> -1;
				default -> 0;
			};
			default -> 0;
		};
	}

	/** What they say: a cheer, liking, a shrug, a frown, a shriek, disgust, a jeer, a child's delight. */
	private static String tone(Mob m, Thing kind, int score, boolean backfired, String name) {
		if (backfired) {
			return score > 0 ? "jeer" : name.equals("belch") || name.equals("fart") ? "disgust" : "flop";
		}
		if (m.isBaby() && score > 0) {
			return "child";
		}
		if (score < 0 && kind == Thing.SCARY) {
			return "scared";
		}
		if (score < 0 && kind == Thing.FLIRTY) {
			return "put_off";
		}
		return score >= 2 ? "love." + kind.key() : score > 0 ? "like" : score < 0 ? "dislike" : "flat";
	}

	/** Their head turns to you. */
	private static void watch(Mob m, ServerPlayer player) {
		if (m instanceof Villager v) {
			v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), 60L);
		} else {
			m.getLookControl().setLookAt(player);
		}
	}

	/** The hearts, opinion and tension it moves ({@code at}: aimed at them, twice). */
	private static void effect(ServerLevel level, ServerPlayer player, Mob m, Thing kind, int score, boolean at, long day, boolean backfired) {
		if (score == 0) {
			return;
		}
		int times = at ? 2 : 1;
		String key = player.getUUID() + "|" + m.getUUID() + "|" + kind.ordinal();
		Long was = COUNTED.get(key);
		if (was == null || was != day) {
			COUNTED.put(key, day);
			if (COUNTED.size() > 8192) {
				COUNTED.entrySet().removeIf(e -> e.getValue() < day);
			}
			McaCompat.hearts(m, player, Integer.signum(score) * times);
		}
		if (backfired) {
			if (score > 0) {
				// they laugh at you
				Opinions.move(m, player, -Opinions.JOKE * times, 0);
			} else {
				Opinions.move(m, player, 0, -FLIRTY_PUTS_OFF * times);
			}
			return;
		}
		switch (kind) {
			case FUNNY -> {
				if (score > 0) {
					Opinions.move(m, player, -FUNNY_AMUSES * times, 0);
				}
				Hails.nudge(m, player, score > 0 ? -0.5F : 0.5F);
			}
			case FLIRTY -> {
				Opinions.move(m, player, 0, (score > 0 ? FLIRTY_CHARMS : -FLIRTY_PUTS_OFF) * times);
				Hails.nudge(m, player, score > 0 ? -0.5F : 0.5F);
			}
			case SCARY -> {
				Opinions.move(m, player, (score > 0 ? SCARY_FRIGHTENS : SCARY_SHOCKS) * times, 0);
				Hails.nudge(m, player, score > 0 ? 0.0F : 1.0F);
			}
			case CALM -> {
				if (score > 0) {
					Bearings.move(m, player, 0, times, 1);
				}
				Hails.nudge(m, player, score > 0 ? -1.0F : 0.0F);
			}
			default -> {
			}
		}
		if (score < 0) {
			level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, m.isBaby() ? 1.4F : 1.0F);
		}
	}

	/** The humanoid {@code player} faces most squarely within {@link #AIM_RANGE}, in sight; or null. */
	static @Nullable Mob aimed(ServerPlayer player) {
		Vec3 eyes = player.getEyePosition(), look = player.getLookAngle();
		Mob best = null;
		double bestDot = AIM_FACING;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(AIM_RANGE),
			m -> m.isAlive() && Temperaments.humanoid(m) && m.distanceToSqr(player) <= AIM_RANGE * AIM_RANGE)) {
			double dot = m.getEyePosition().subtract(eyes).normalize().dot(look);
			if (dot > bestDot && player.hasLineOfSight(m)) {
				bestDot = dot;
				best = m;
			}
		}
		return best;
	}

	// ---- requests ---------------------------------------------------------------------------------------------------

	/** A request {@code player} had waiting, done by this expression where the asker could see it. */
	private static void done(ServerLevel level, ServerPlayer player, Thing kind, String name, int how, List<Mob> crowd) {
		Request r = REQUESTS.get(player.getUUID());
		if (r == null || r.kind != kind || !r.name.isEmpty() && !r.name.equals(name)) {
			return;
		}
		Mob asker = null;
		for (Mob m : crowd) {
			if (m.getUUID().equals(r.asker)) {
				asker = m;
			}
		}
		if (asker == null) {
			return;
		}
		REQUESTS.remove(player.getUUID());
		McaCompat.hearts(asker, player, REQUEST_HEARTS + (how == 1 ? 1 : 0));
		Faction f = Theft.lawAt(level, asker.blockPosition());
		if (f != null) {
			Reputation.change(player, f, REQUEST_REP);
		}
		RandomSource random = level.getRandom();
		if (random.nextBoolean()) {
			Money.pay(player, f, REQUEST_COIN);
		} else {
			ItemStack gift = new ItemStack(switch (random.nextInt(4)) {
				case 0 -> Items.COOKIE;
				case 1 -> Items.POPPY;
				case 2 -> Items.APPLE;
				default -> Items.BREAD;
			});
			if (!player.getInventory().add(gift)) {
				player.spawnAtLocation(player.level(), gift);
			}
		}
		Speech.say(level, asker, Component.translatable("crowd.jaymoskingdoms.request.thanks." + random.nextInt(LINES)), Speech.GOLD, RANGE);
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 40L != 0L) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Request>> it = REQUESTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Request> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() > e.getValue().until) {
				it.remove();
				if (player.level().getEntity(e.getValue().asker) instanceof Mob asker && asker.isAlive() && asker.distanceTo(player) < RANGE) {
					Speech.say(player.level(), asker, Component.translatable("crowd.jaymoskingdoms.request.never_mind." + player.getRandom().nextInt(LINES)),
						Speech.YELLOW, RANGE);
				}
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			request(player);
		}
	}

	/** Now and then, in a town that knows {@code player}, someone calls out for a turn. */
	private static void request(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long next = NEXT.get(player.getUUID());
		RandomSource random = level.getRandom();
		if (next == null) {
			NEXT.put(player.getUUID(), now + REQUEST_EVERY / 2 + random.nextInt(REQUEST_EVERY));
			return;
		}
		if (now < next || REQUESTS.containsKey(player.getUUID()) || !PowersCompat.hasExpressions() || player.isSpectator() || Downed.isDowned(player)
			|| player.isSleeping()) {
			return;
		}
		NEXT.put(player.getUUID(), now + REQUEST_EVERY + random.nextInt(REQUEST_EVERY / 3));
		Faction f = Theft.lawAt(level, player.blockPosition());
		if (f == null || Reputation.get(player, f.id()) < KNOWN_REP) {
			return;
		}
		// never in a fight or a talk
		if (fighting(player)) {
			return;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(REQUEST_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && v.hasLineOfSight(player) && !Hails.foe(v, player)
				&& !TalkBusy.occupied(v) && Likes.of(v) != null);
		for (Villager v : near) {
			if (Conversations.talking(player, v)) {
				return;
			}
		}
		if (near.isEmpty()) {
			return;
		}
		Villager asker = near.get(random.nextInt(near.size()));
		if (McaCompat.isMca(asker) && McaCompat.heartsOf(asker, player) < 0) {
			return;
		}
		Profile p = Likes.of(asker);
		Thing kind = p.like0().group == Likes.Group.EXPRESSION ? p.like0() : p.like1().group == Likes.Group.EXPRESSION ? p.like1() : Thing.FUNNY;
		// one they can do, if they know one of the kind's; else anything of its kind
		String name = "";
		for (String n : ASKS.get(kind)) {
			if (PowersCompat.knowsExpression(player, n) && (name.isEmpty() || random.nextBoolean())) {
				name = n;
			}
		}
		REQUESTS.put(player.getUUID(), new Request(asker.getUUID(), kind, name, now + REQUEST_TICKS));
		asker.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), 100L);
		String key = name.isEmpty() ? "kind." + kind.key() : "do." + name;
		Speech.say(level, asker, Component.translatable("crowd.jaymoskingdoms.request." + key + "." + random.nextInt(LINES)), Speech.GOLD, RANGE);
	}

	/** {@code player} has struck or been struck in the last ten seconds. */
	static boolean fighting(ServerPlayer player) {
		return player.tickCount - player.getLastHurtByMobTimestamp() < 200 && player.getLastHurtByMob() != null
			|| player.getLastHurtMob() != null && player.tickCount - player.getLastHurtMobTimestamp() < 200;
	}
}
