package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.monsters.Sightings;
import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.Container;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "everyone should have responses and interactions based on temperament, some may skip the
 * introductions, or engage with you despite the blood fueds, etc. come up with more for me", then, ticking every idea on
 * the list: "Things like this are exactly what i need for immersion and moment to moment gameplay that sticks with the
 * player." How each of the twelve temperaments ({@link Temperaments}) shows in meeting you, in a blood feud (one who minds
 * your blood, {@link Prejudice#minds}) and day to day.
 * <p>
 * <b>Meeting someone new</b> (asking their name, {@link #askName}; their talk opening, {@link #opening}):
 * <ul>
 * <li><b>Timid</b>: the first ask today gets a stammer and no name; a second ask, or a gift given them, and they say it
 * quietly.</li>
 * <li><b>Suspicious</b>: your business first. Two answers appear ({@link #BUSINESS}, {@link #NO_BUSINESS}): telling it
 * gets their name, unless they remember you lying, threatening or robbing anyone; "none of theirs" ends the talk till
 * tomorrow.</li>
 * <li><b>Proud</b>: below real standing with their people ({@link Temperaments#PROUD_REP}) they give their family name
 * only (or nothing, if they have one name); the whole name once you're someone.</li>
 * <li><b>Dutiful</b> guards stop a stranger in their town for their name and business ({@link #GATE_SEE}), then give their
 * own; word goes round the town's guards and you're not asked twice that day.</li>
 * <li><b>Devout</b>: which god do you keep? Their own patron warms them (hearts), a rival's cools them, none at all gets a
 * prayer.</li>
 * <li><b>Greedy</b>: the name's free, the rest costs: "Pay for news" ({@link #PAY_NEWS}, {@link #NEWS_PRICE} silver) on
 * a greedy one you know, for what they've heard (another player's deeds, sightings, the land's talk).</li>
 * <li><b>Hotheaded</b>: stared at by a stranger (or anyone not a friend) for {@link #STARE_TICKS}, "what are you looking
 * at?"; keep staring and they shove you; again, and they start a scrap ({@link Retaliation#pickFight}, theirs, no crime of
 * yours).</li>
 * <li><b>Spiteful</b>: a false name (a neighbour's). The next of their neighbours whose name you ask tells you the real one
 * ({@link #LIE_RANGE}); the liar remembers being found out.</li>
 * <li><b>Gloomy</b>: a flat name, and now and then ({@link #GLOOMY_TURN}, once a day) they turn away before the talk
 * starts.</li>
 * </ul>
 * <b>Across a blood feud</b>:
 * <ul>
 * <li><b>Brave</b> talks to you despite it, and offers a fair fight ({@link #FEUD_DUEL}, an unranked duel). Win, and their
 * household ({@link McaCompat#kin}) sets your blood aside ({@link #SETTLED}).</li>
 * <li><b>Kindhearted</b> still gets you up when you're down, and says the blood doesn't matter now
 * ({@link Temperaments#comes}).</li>
 * <li><b>Timid</b> backs away and fetches kin or a guard, who tells you to leave them be.</li>
 * <li><b>Spiteful</b> spreads tales: for {@link #RUMOUR_DAYS} days their whole town minds you ({@link #RUMOURS}), unless
 * you win them round sooner (a gift, an apology, clearing the air).</li>
 * <li><b>Cheerful</b> jokes about it, and needs half the hearts to come round.</li>
 * <li><b>Devout</b> sets it aside if you make an offering at their patron's shrine with them by ({@link #offered}).</li>
 * <li><b>Suspicious</b> follows you about their town ({@link #FOLLOW}), and calls the guards if you open a chest nearby.</li>
 * <li><b>Hotheaded</b> shoves you instead of refusing; hit back within {@link #SHOVE_TICKS} and it's a scrap they started.</li>
 * </ul>
 * <b>Everyday</b>: greetings as you pass ({@link #GREET_NEAR}); how long a slight lasts ({@link #forgetsIn}); caught
 * stealing ({@link #caught}); fighting at your side ({@link #FIGHT_NEAR}); seeing your blood's powers ({@link #sawPower});
 * haggling ({@link Persuasion}'s Talk Them Round, {@link #haggleLean}); news spreading ({@link #gossip}); when you go down
 * ({@link #downed}); and moods round a camp fire ({@link Firesides}).
 */
public final class TemperamentWays {
	// ---- tuning ----
	/** Lines each kind of saying has. */
	static final int LINES = 2;
	/** "Tell them your business", "Say it's none of theirs", "Pay for news", "Settle it with a fair fight". */
	public static final String BUSINESS = "jaymoskingdoms_business", NO_BUSINESS = "jaymoskingdoms_no_business", PAY_NEWS = "jaymoskingdoms_pay_news",
		FEUD_DUEL = "jaymoskingdoms_feud_duel";
	/** What news costs from a greedy one (silver). */
	static final int NEWS_PRICE = 2;
	/** How long a suspicious one waits for your business (ticks). */
	static final int BUSINESS_TICKS = 2400;
	/** A dutiful guard stops a stranger this near (blocks). */
	static final double GATE_SEE = 9.0;
	/** The hothead's stare: how near, how long each step (ticks), and how straight at them (cosine). */
	static final double STARE_NEAR = 5.0, STARE_COS = 0.96;
	static final int STARE_TICKS = 80;
	/** A spiteful one's lie is found out by a neighbour this near them (blocks). */
	static final double LIE_RANGE = 64.0;
	/** The chance a gloomy one turns away before the talk starts (once a day). */
	static final float GLOOMY_TURN = 0.25F;
	/** How long a spiteful one's tales last (days). */
	static final int RUMOUR_DAYS = 3;
	/** A suspicious one follows within this (blocks) and keeps this far back. */
	static final double FOLLOW = 20.0, FOLLOW_BACK = 6.0, CHEST_SEEN = 14.0;
	/** Hit back within this long of a hothead's shove (ticks) and it's their fight. */
	static final int SHOVE_TICKS = 200;
	/** A greeting: how near, the chance at each look, the wait before the same one greets you again, between any two greetings (ticks). */
	static final double GREET_NEAR = 4.5;
	static final float GREET_CHANCE = 0.2F;
	static final int GREET_AGAIN = 12000, GREET_GAP = 300;
	/** Fighting at your side: how near, how long after the monster's blow, how long they keep at it (ticks), their blow. */
	static final double FIGHT_NEAR = 16.0, FIGHT_REACH = 2.4;
	static final int FIGHT_FRESH = 60, FIGHT_TICKS = 600, FIGHT_EVERY = 22;
	static final float FIGHT_HARM = 3.0F, FIGHT_FLEE = 0.4F;
	/** Seeing your powers: how near, and the wait (ticks) before another remark to you. */
	static final double POWER_NEAR = 16.0;
	static final int POWER_GAP = 600;
	/** When you go down: how near they're heard, and how many speak. */
	static final double DOWN_NEAR = 16.0;
	static final int DOWN_SPEAKERS = 2;
	/** How often (ticks) the stares, follows and fights are looked over; greetings and the gate. */
	static final int EVERY = 10, LOOK = 20;

	/**
	 * On a villager: the players whose blood they (and their household) set aside, a fair fight won or an offering made with
	 * them. Saved.
	 */
	static final AttachmentType<List<UUID>> SETTLED = AttachmentRegistry.create(JaymosKingdoms.id("feud_settled"),
		b -> b.persistent(UUIDUtil.CODEC.listOf()));
	/** On a player: the towns (faction ids) a spiteful one told tales of them in, to the day they wear off, and who told them. Saved. */
	record Rumour(int faction, long until, UUID teller) {
		static final Codec<Rumour> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("faction").forGetter(Rumour::faction), Codec.LONG.fieldOf("until").forGetter(Rumour::until),
			UUIDUtil.CODEC.fieldOf("teller").forGetter(Rumour::teller)).apply(i, Rumour::new));
	}

	static final AttachmentType<List<Rumour>> RUMOURS = AttachmentRegistry.create(JaymosKingdoms.id("spiteful_rumours"),
		b -> b.persistent(Rumour.CODEC.listOf()).copyOnDeath());

	/** "villager/player/day" → what's passed today (coaxed, turned away, joked, offered...). */
	private static final Map<String, Set<String>> TODAY = new HashMap<>();
	/** "villager/player" → until when a suspicious one waits for your business. */
	private static final Map<String, Long> BUSINESS_WAIT = new HashMap<>();
	/** Player → the spiteful one who lied to them and the name they gave. */
	private record Lie(UUID liar, String fake) {
	}

	private static final Map<UUID, Lie> LIES = new HashMap<>();
	/** "faction/player/day": the guards there have asked. */
	private static final Set<String> GATE_ASKED = new HashSet<>();
	/** A guard stopping a stranger: whom, and when their own name follows. */
	private record Stop(ServerPlayer player, long nameAt) {
	}

	private static final Map<PathfinderMob, Stop> STOPPING = new HashMap<>();
	/** Player → the hothead they're staring at, since when, and how far it's gone. */
	private static final class Stare {
		final UUID who;
		long since;
		int step;

		Stare(UUID who, long since) {
			this.who = who;
			this.since = since;
		}
	}

	private static final Map<UUID, Stare> STARES = new HashMap<>();
	/** Hothead → the player they shoved and until when hitting back is their fight. */
	private static final Map<UUID, long[]> SHOVED = new HashMap<>();
	private static final Map<UUID, UUID> SHOVED_WHO = new HashMap<>();
	/** Player → the suspicious one following them. */
	private static final Map<UUID, Villager> FOLLOWING = new HashMap<>();
	/** Someone fetched for a timid one: whom to, and until when they try. */
	private record Fetch(ServerPlayer player, long until) {
	}

	private static final Map<Villager, Fetch> FETCHED = new HashMap<>();
	/** A neighbour fighting a monster at a player's side: the monster, until when. */
	private record Aid(Mob foe, long until) {
	}

	private static final Map<Villager, Aid> AIDING = new HashMap<>();
	private static final Map<Villager, Long> NEXT_BLOW = new HashMap<>();
	/** "villager/player" → when they may greet you again; player → when anyone may. */
	private static final Map<String, Long> GREETED = new HashMap<>();
	private static final Map<UUID, Long> NEXT_GREET = new HashMap<>();
	/** Player → when the next remark on their powers may come. */
	private static final Map<UUID, Long> NEXT_POWER = new HashMap<>();
	/** Players down just now (so it's said once as they go down). */
	private static final Set<UUID> DOWN = new HashSet<>();

	private TemperamentWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TemperamentWays::tick);
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!world.isClientSide() && hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				BlockEntity be = level.getBlockEntity(hit.getBlockPos());
				if (be instanceof Container) {
					chestOpened(sp, level);
				}
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TODAY.clear();
			BUSINESS_WAIT.clear();
			LIES.clear();
			GATE_ASKED.clear();
			STOPPING.clear();
			STARES.clear();
			SHOVED.clear();
			SHOVED_WHO.clear();
			FOLLOWING.clear();
			FETCHED.clear();
			AIDING.clear();
			NEXT_BLOW.clear();
			GREETED.clear();
			NEXT_GREET.clear();
			NEXT_POWER.clear();
			DOWN.clear();
		});
	}

	// ---- small helpers ---------------------------------------------------------------------------------------------------

	private static Temperaments.@Nullable Temperament of(LivingEntity e) {
		// (Andy 2026-12-13) Powers' characters (a demon master, the Judge, a demon village's people...) speak in their part's
		// own voice, never a temperament's everyday one: a master who raised you doesn't hail you as a stranger
		if (ZFighterFolk.is(e)) {
			return null;
		}
		return Temperaments.of(e);
	}

	private static long today(ServerLevel level) {
		return Deeds.today(level.getServer());
	}

	private static String pair(LivingEntity v, ServerPlayer p) {
		return v.getUUID() + "/" + p.getUUID();
	}

	/** Whether {@code what} has already passed today between {@code v} and {@code p}; marks it so. */
	private static boolean once(LivingEntity v, ServerPlayer p, String what) {
		String key = pair(v, p) + "/" + today(p.level());
		return !TODAY.computeIfAbsent(key, k -> new HashSet<>()).add(what);
	}

	private static boolean had(LivingEntity v, ServerPlayer p, String what) {
		Set<String> s = TODAY.get(pair(v, p) + "/" + today(p.level()));
		return s != null && s.contains(what);
	}

	private static Component line(LivingEntity speaker, String key, Object... args) {
		return Dialects.trShared(speaker, "temperament.jaymoskingdoms.ways." + key + "." + speaker.getRandom().nextInt(LINES), args);
	}

	private static void say(ServerLevel level, LivingEntity speaker, ServerPlayer player, String key, int colour, Object... args) {
		Speech.sayTo(level, speaker, player, line(speaker, key, args), colour);
	}

	private static Component name(LivingEntity v) {
		return Component.literal(v.getName().getString());
	}

	/** {@code v} minds {@code player}'s blood: a feud of blood, not one of their own making (no grudge of theirs). */
	static boolean feud(ServerPlayer player, Villager v) {
		return Prejudice.minds(v, player) > 0.0F && Recollections.leaning(v, player) > Recollections.COLD;
	}

	/** {@code v} (or their household) has set {@code player}'s blood aside. */
	static boolean settled(ServerPlayer player, Villager v) {
		List<UUID> s = v.getAttached(SETTLED);
		return s != null && s.contains(player.getUUID());
	}

	private static void settle(ServerLevel level, ServerPlayer player, Villager v) {
		List<Villager> house = new ArrayList<>();
		house.add(v);
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(64.0), o -> o != v && McaCompat.kin(v, o) != McaCompat.STRANGERS)) {
			house.add(o);
		}
		for (Villager o : house) {
			List<UUID> s = new ArrayList<>(o.getAttachedOrElse(SETTLED, List.of()));
			if (!s.contains(player.getUUID())) {
				s.add(player.getUUID());
				o.setAttached(SETTLED, List.copyOf(s));
			}
		}
	}

	// ---- asking their name -------------------------------------------------------------------------------------------

	/**
	 * {@code player} asked {@code villager}'s name (not a ruler, an outlaw or one wary of them): what their temperament says
	 * instead of the plain answer, or null for the plain one. Learning the name is done here when it's given.
	 */
	static @Nullable Component askName(ServerPlayer player, Villager villager) {
		Temperaments.Temperament t = of(villager);
		if (t == null || Rulers.is(villager)) {
			return null;
		}
		ServerLevel level = player.level();
		Lie lie = LIES.get(player.getUUID());
		if (lie != null && lie.liar().equals(villager.getUUID())) {
			// asked again: the same lie
			return line(villager, "spiteful.again", Component.literal(lie.fake()));
		}
		Component given = switch (t) {
			case TIMID -> {
				boolean gift = Recollections.of(villager, player).stream().anyMatch(r -> "gift".equals(r.kind()));
				if (!gift && !once(villager, player, "coaxed")) {
					yield line(villager, "timid.stammer");
				}
				Introductions.learn(player, villager);
				yield line(villager, "timid.name", name(villager));
			}
			case SUSPICIOUS -> {
				// (Andy, 2026-12-09: asked again, it said the same thing and the talk "went nowhere") still waiting on your
				// business: they say so in other words, and the wheel has your answers to it (client TalkFirst)
				boolean waiting = awaitsBusiness(player, villager);
				BUSINESS_WAIT.put(pair(villager, player), level.getGameTime() + BUSINESS_TICKS);
				yield line(villager, waiting ? "suspicious.again" : "suspicious.ask");
			}
			case PROUD -> {
				Faction f = Approaches.home(level, villager);
				if (f != null && Reputation.get(player, f.id()) >= Temperaments.PROUD_REP) {
					Introductions.learn(player, villager);
					yield line(villager, "proud.whole", name(villager));
				}
				String[] parts = villager.getName().getString().trim().split(" ");
				yield parts.length > 1 ? line(villager, "proud.house", Component.literal(parts[parts.length - 1])) : line(villager, "proud.none");
			}
			case DEVOUT -> {
				Introductions.learn(player, villager);
				Patron mine = Patrons.of(player), theirs = Faiths.of(villager);
				if (mine == null || theirs == null) {
					yield line(villager, "devout.none", name(villager));
				}
				if (mine == theirs) {
					McaCompat.hearts(villager, player, 3);
					yield line(villager, "devout.same", name(villager), Component.translatable("patron.jaymoskingdoms." + theirs.key));
				}
				if (mine.rivals(theirs)) {
					McaCompat.hearts(villager, player, -2);
					yield line(villager, "devout.rival", name(villager), Component.translatable("patron.jaymoskingdoms." + mine.key));
				}
				yield line(villager, "devout.other", name(villager));
			}
			case GREEDY -> {
				Introductions.learn(player, villager);
				yield line(villager, "greedy.name", name(villager));
			}
			case SPITEFUL -> {
				String fake = fakeName(level, villager);
				if (fake == null) {
					yield null;
				}
				LIES.put(player.getUUID(), new Lie(villager.getUUID(), fake));
				yield line(villager, "spiteful.lie", Component.literal(fake));
			}
			case GLOOMY -> {
				Introductions.learn(player, villager);
				yield line(villager, "gloomy.name", name(villager));
			}
			default -> null;
		};
		return given;
	}

	/** A neighbour's first name, for a spiteful one's lie; or null with nobody near. */
	private static @Nullable String fakeName(ServerLevel level, Villager liar) {
		List<Villager> near = level.getEntitiesOfClass(Villager.class, liar.getBoundingBox().inflate(48.0),
			v -> v != liar && McaCompat.isMca(v) && !v.isBaby());
		if (near.isEmpty()) {
			return null;
		}
		String n = near.get(liar.getRandom().nextInt(near.size())).getName().getString().trim();
		return n.split(" ")[0];
	}

	/**
	 * {@code villager} just gave {@code player} their real name: if a spiteful neighbour lied to them, this one puts them
	 * right (a bubble after their answer), and the liar remembers being found out.
	 */
	static void namedHonestly(ServerPlayer player, Villager villager) {
		Lie lie = LIES.get(player.getUUID());
		if (lie == null || lie.liar().equals(villager.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		if (!(level.getEntity(lie.liar()) instanceof Villager liar) || liar.distanceToSqr(villager) > LIE_RANGE * LIE_RANGE) {
			return;
		}
		LIES.remove(player.getUUID());
		Introductions.learn(player, liar);
		say(level, villager, player, "spiteful.found_out", Speech.YELLOW, Component.literal(lie.fake()), name(liar));
		McaCompat.hearts(liar, player, -2);
		once(liar, player, "found_out");
	}

	/** A suspicious one is waiting for {@code player}'s business. */
	public static boolean awaitsBusiness(ServerPlayer player, LivingEntity v) {
		Long until = BUSINESS_WAIT.get(pair(v, player));
		return until != null && player.level().getGameTime() < until;
	}

	/** {@code player} told (or wouldn't tell) a suspicious one their business. */
	public static void business(ServerPlayer player, Villager v, boolean told) {
		BUSINESS_WAIT.remove(pair(v, player));
		ServerLevel level = player.level();
		if (!told) {
			McaCompat.hearts(v, player, -3);
			say(level, v, player, "suspicious.refused", Speech.RED);
			Introductions.shunToday(player, v);
			return;
		}
		boolean shady = Recollections.of(v, player).stream()
			.anyMatch(r -> "lied".equals(r.kind()) || "threatened".equals(r.kind()) || "robbed".equals(r.kind()) || "crime".equals(r.kind()));
		if (shady) {
			say(level, v, player, "suspicious.shady", Speech.RED);
			Introductions.shunToday(player, v);
			return;
		}
		Introductions.learn(player, v);
		namedHonestly(player, v);
		say(level, v, player, "suspicious.name", Speech.WHITE, name(v));
	}

	/** "Pay for news": shown on a greedy one you know. */
	public static boolean sellsNews(ServerPlayer player, LivingEntity v) {
		return Temperaments.is(v, Temperaments.Temperament.GREEDY) && Introductions.knows(player, v);
	}

	/** {@code player} pays a greedy one for news: what they've heard, or the coin back if they've nothing. */
	public static void payNews(ServerPlayer player, Villager v) {
		ServerLevel level = player.level();
		if (!Money.canPay(player, Money.worth(NEWS_PRICE))) {
			say(level, v, player, "greedy.no_coin", Speech.GOLD);
			return;
		}
		Component news = Recollections.gossipLine(v, player, level.getRandom());
		if (news == null) {
			news = Sightings.gossip(level, v);
		}
		if (news == null) {
			news = Deeds.gossip(level, player, Approaches.home(level, v));
		}
		if (news == null) {
			say(level, v, player, "greedy.nothing", Speech.GOLD);
			return;
		}
		Money.charge(player, Money.worth(NEWS_PRICE));
		Recollections.remember(v, player, Recollections.Kind.TRADE, Component.translatable("temperament.jaymoskingdoms.ways.greedy.news"));
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		Speech.sayTo(level, v, player, news, Speech.GOLD);
	}

	// ---- the talk's opening -------------------------------------------------------------------------------------------

	/** How a temperament opens a talk: a line of theirs with the menu after, or the talk ended (no line). */
	public record Opening(@Nullable Component line) {
	}

	/**
	 * What {@code villager}'s temperament does as {@code player} opens a talk (MCA's root), or null for the usual. Feuds
	 * first (one who minds your blood), then a gloomy one's turning away, then a spiteful one found out.
	 */
	public static @Nullable Opening opening(ServerPlayer player, Villager villager) {
		Temperaments.Temperament t = of(villager);
		if (t == null || villager.isBaby() || Rulers.is(villager)) {
			return null;
		}
		ServerLevel level = player.level();
		if (feud(player, villager) && !settled(player, villager)) {
			switch (t) {
				case HOTHEADED -> {
					shove(level, villager, player);
					return new Opening(null);
				}
				case TIMID -> {
					fetch(level, villager, player);
					return new Opening(null);
				}
				case SPITEFUL -> {
					if (!once(villager, player, "tales")) {
						spread(level, villager, player);
						return new Opening(line(villager, "spiteful.tales"));
					}
				}
				case CHEERFUL -> {
					if (!once(villager, player, "joke")) {
						return new Opening(line(villager, "cheerful.feud"));
					}
				}
				case BRAVE -> {
					if (!once(villager, player, "dare")) {
						return new Opening(line(villager, "brave.dare"));
					}
				}
				case DEVOUT -> {
					Patron p = Faiths.of(villager);
					if (p != null && !once(villager, player, "shrine")) {
						return new Opening(line(villager, "devout.feud", Component.translatable("patron.jaymoskingdoms." + p.key)));
					}
				}
				default -> {
				}
			}
		}
		if (t == Temperaments.Temperament.GLOOMY && !once(villager, player, "gloomy") && level.getRandom().nextFloat() < GLOOMY_TURN) {
			say(level, villager, player, "gloomy.away", Speech.WHITE);
			McaCompat.endTalk(player, villager);
			return new Opening(null);
		}
		if (had(villager, player, "found_out") && !once(villager, player, "caught_lying")) {
			return new Opening(line(villager, "spiteful.caught"));
		}
		return null;
	}

	/** A hothead who minds your blood shoves you off rather than talk; hit back soon and it's their scrap. */
	private static void shove(ServerLevel level, Villager v, ServerPlayer player) {
		McaCompat.endTalk(player, v);
		v.getLookControl().setLookAt(player);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.knockback(0.6, v.getX() - player.getX(), v.getZ() - player.getZ(), level.damageSources().mobAttack(v), 0.0F);
		player.syncVelocity = true;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.8F, 1.0F);
		say(level, v, player, "hotheaded.shove", Speech.RED);
		SHOVED.put(v.getUUID(), new long[] {level.getGameTime() + SHOVE_TICKS});
		SHOVED_WHO.put(v.getUUID(), player.getUUID());
	}

	/** {@code player} struck {@code victim}: a hothead who shoved them just now has a fight of their own making (Retaliation). */
	static boolean answersShove(ServerPlayer player, LivingEntity victim) {
		long[] until = SHOVED.get(victim.getUUID());
		if (until == null || !player.getUUID().equals(SHOVED_WHO.get(victim.getUUID())) || player.level().getGameTime() > until[0]) {
			return false;
		}
		SHOVED.remove(victim.getUUID());
		SHOVED_WHO.remove(victim.getUUID());
		return Retaliation.pickFight(player, player.level(), victim);
	}

	/** A timid one who minds your blood backs off and fetches kin, or a guard. */
	private static void fetch(ServerLevel level, Villager v, ServerPlayer player) {
		McaCompat.endTalk(player, v);
		say(level, v, player, "timid.fetch", Speech.YELLOW);
		Frights.scare(level, v, player.position());
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(32.0),
			o -> o != v && !o.isBaby() && o.isAlive() && !Downed.isDowned(o) && !o.isSleeping())) {
			boolean kin = McaCompat.kin(v, o) != McaCompat.STRANGERS;
			if (!kin && !Downed.isGuard(o)) {
				continue;
			}
			double d = o.distanceToSqr(v) * (kin ? 0.5 : 1.0);
			if (d < bestD) {
				bestD = d;
				best = o;
			}
		}
		if (best != null) {
			FETCHED.put(best, new Fetch(player, level.getGameTime() + 400));
			BehaviorUtils.setWalkAndLookTargetMemories(best, new EntityTracker(player, true), 0.7F, 2);
		}
	}

	/** A spiteful one's tales: their town minds you for {@link #RUMOUR_DAYS} days. */
	private static void spread(ServerLevel level, Villager v, ServerPlayer player) {
		Faction f = Approaches.home(level, v);
		if (f == null) {
			return;
		}
		List<Rumour> next = new ArrayList<>();
		for (Rumour r : player.getAttachedOrElse(RUMOURS, List.of())) {
			if (r.faction() != f.id() && r.until() >= today(level)) {
				next.add(r);
			}
		}
		next.add(new Rumour(f.id(), today(level) + RUMOUR_DAYS, v.getUUID()));
		player.setAttached(RUMOURS, List.copyOf(next));
	}

	/** A spiteful one's tales of {@code player} are going round {@code villager}'s town ({@link Introductions#wary}). */
	static boolean talesOf(ServerPlayer player, Villager villager, @Nullable Faction f) {
		if (f == null) {
			return false;
		}
		List<Rumour> rs = player.getAttached(RUMOURS);
		if (rs == null) {
			return false;
		}
		long day = today(player.level());
		for (Rumour r : rs) {
			if (r.faction() == f.id() && r.until() >= day && !r.teller().equals(villager.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** {@code who} remembers something of {@code player}: a gift, an apology or the air cleared with the teller ends their tales. */
	/** (Andy's refusal picks c3) Who is telling {@code villager}'s town spiteful tales of {@code player} ({@link #talesOf}); null if no one. */
	static @Nullable UUID teller(ServerPlayer player, Villager villager, @Nullable Faction f) {
		List<Rumour> rs = f == null ? null : player.getAttached(RUMOURS);
		if (rs == null) {
			return null;
		}
		long day = today(player.level());
		for (Rumour r : rs) {
			if (r.faction() == f.id() && r.until() >= day && !r.teller().equals(villager.getUUID())) {
				return r.teller();
			}
		}
		return null;
	}

	static void remembered(LivingEntity who, ServerPlayer player, String kind) {
		if (!"gift".equals(kind) && !"apologised".equals(kind) && !"aired".equals(kind)) {
			return;
		}
		List<Rumour> rs = player.getAttached(RUMOURS);
		if (rs == null || rs.stream().noneMatch(r -> r.teller().equals(who.getUUID()))) {
			return;
		}
		player.setAttached(RUMOURS, List.copyOf(rs.stream().filter(r -> !r.teller().equals(who.getUUID())).toList()));
	}

	/** One who minds your blood who'll deal with you all the same: a brave one (they'd settle it fairly). */
	static boolean bravesBlood(Villager villager) {
		return Temperaments.is(villager, Temperaments.Temperament.BRAVE);
	}

	/** A cheerful one comes round for half the hearts. */
	static float provenShare(Villager villager) {
		return Temperaments.is(villager, Temperaments.Temperament.CHEERFUL) ? 0.5F : 1.0F;
	}

	/** "Settle it with a fair fight": a brave one who minds your blood, not settled, not fought today. */
	public static boolean offersDuel(ServerPlayer player, LivingEntity v) {
		return v instanceof Villager villager && bravesBlood(villager) && feud(player, villager) && !settled(player, villager)
			&& !had(villager, player, "dueled");
	}

	/** The fair fight: won, their household sets your blood aside. */
	public static void duel(ServerPlayer player, Villager v) {
		ServerLevel level = player.level();
		if (!offersDuel(player, v)) {
			return;
		}
		once(v, player, "dueled");
		boolean begun = com.jaymoskingdoms.forms.Duels.feud(level, player, v, outcome -> {
			if (outcome == com.jaymoskingdoms.forms.Duels.Outcome.WON && v.isAlive()) {
				settle(level, player, v);
				say(level, v, player, "brave.settled", Speech.GOLD);
			}
		});
		if (!begun) {
			say(level, v, player, "brave.not_now", Speech.WHITE);
		}
	}

	/** An offering at {@code p}'s shrine: a devout one of that god who minds your blood, standing by, sets it aside. */
	public static void offered(ServerPlayer player, Patron p) {
		ServerLevel level = player.level();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(10.0),
			v -> Temperaments.is(v, Temperaments.Temperament.DEVOUT) && Faiths.of(v) == p && feud(player, v) && !settled(player, v))) {
			settle(level, player, v);
			say(level, v, player, "devout.settled", Speech.GOLD);
		}
	}

	// ---- caught stealing, haggling, news, slights -----------------------------------------------------------------------

	/**
	 * {@code mark} caught {@code player}'s hand in their pocket. True if their temperament settles it there (no cry, no law):
	 * a greedy one takes a cut to keep quiet, a kindhearted one asks why. A hothead swings and a timid one cries the louder,
	 * and the law takes it from there.
	 */
	static boolean caught(ServerPlayer player, ServerLevel level, LivingEntity mark) {
		Temperaments.Temperament t = of(mark);
		if (t == null) {
			return false;
		}
		switch (t) {
			case GREEDY -> {
				long took = Money.chargeUpTo(player, Money.worth(5));
				if (took > 0L) {
					say(level, mark, player, "greedy.cut", Speech.GOLD, Money.textPaid(player, took));
					return true;
				}
				return false;
			}
			case KINDHEARTED -> {
				say(level, mark, player, "kindhearted.why", Speech.WHITE);
				return true;
			}
			case HOTHEADED -> {
				say(level, mark, player, "hotheaded.caught", Speech.RED);
				Retaliation.pickFight(player, level, mark);
				return false;
			}
			case TIMID -> {
				Speech.say(level, mark, line(mark, "timid.cry"), Speech.RED, 32.0);
				if (mark instanceof Villager v) {
					Frights.scare(level, v, player.position());
				}
				return false;
			}
			default -> {
				return false;
			}
		}
	}

	/** Talk Them Round's chances, leaned by temperament (Persuasion). */
	static float haggleLean(ServerPlayer player, LivingEntity v, Persuasion.Move move) {
		Temperaments.Temperament t = of(v);
		if (t == null) {
			return 0.0F;
		}
		return switch (t) {
			case PROUD -> move == Persuasion.Move.PERSUADE ? -0.3F : move == Persuasion.Move.LIE ? -0.1F : 0.0F;
			case GREEDY -> move == Persuasion.Move.PERSUADE ? -0.1F : 0.0F;
			case TIMID -> move == Persuasion.Move.PERSUADE ? 0.15F : move == Persuasion.Move.THREATEN ? 0.2F : 0.0F;
			case KINDHEARTED -> move == Persuasion.Move.PERSUADE && poor(player) ? 0.2F : 0.0F;
			default -> 0.0F;
		};
	}

	/** Little coin on them (a kindhearted trader knocks off more). */
	static boolean poor(ServerPlayer player) {
		return Money.count(player) < Money.worth(10);
	}

	/** The share off a won haggle, leaned by temperament; and a word of theirs about it. */
	static float haggleWon(ServerLevel level, ServerPlayer player, LivingEntity v, Persuasion.Move move, float share) {
		if (move != Persuasion.Move.PERSUADE) {
			return share;
		}
		Temperaments.Temperament t = of(v);
		if (t == Temperaments.Temperament.KINDHEARTED && poor(player)) {
			say(level, v, player, "haggle.kind", Speech.GOLD);
			return share + 0.1F;
		}
		if (t == Temperaments.Temperament.TIMID) {
			say(level, v, player, "haggle.timid", Speech.GOLD);
		}
		if (t == Temperaments.Temperament.GREEDY) {
			return Math.max(0.04F, share - 0.05F);
		}
		return share;
	}

	/** A lost haggle: a proud one says so; a greedy one asks more for your trouble (the share their prices go up, 0 for none). */
	static float haggleLost(ServerLevel level, ServerPlayer player, LivingEntity v, Persuasion.Move move) {
		if (move != Persuasion.Move.PERSUADE) {
			return 0.0F;
		}
		Temperaments.Temperament t = of(v);
		if (t == Temperaments.Temperament.PROUD) {
			say(level, v, player, "haggle.proud", Speech.RED);
		} else if (t == Temperaments.Temperament.GREEDY) {
			say(level, v, player, "haggle.greedy", Speech.RED);
			return 0.1F;
		}
		return 0.0F;
	}

	/** How readily {@code teller} passes on what they know: the cheerful and greedy twice as readily, the gloomy and suspicious half. */
	static float gossip(LivingEntity teller) {
		Temperaments.Temperament t = of(teller);
		return t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.GREEDY ? 2.0F
			: t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.SUSPICIOUS ? 0.5F : 1.0F;
	}

	/**
	 * How long {@code who} keeps a slight (a memory against you) of {@code days} (0: for good): the cheerful forget by the
	 * next day, a hothead after two, the gloomy brood on it half as long again, the spiteful twice as long.
	 */
	static int forgetsIn(LivingEntity who, int days) {
		if (days <= 0) {
			return days;
		}
		Temperaments.Temperament t = of(who);
		return t == Temperaments.Temperament.CHEERFUL ? 1 : t == Temperaments.Temperament.HOTHEADED ? Math.min(days, 2)
			: t == Temperaments.Temperament.GLOOMY ? days * 3 / 2 : t == Temperaments.Temperament.SPITEFUL ? days * 2 : days;
	}

	/** A slight from today weighs double with a hothead while it's fresh (they flare, then cool). */
	static int sway(LivingEntity who, int sway, long day, long today) {
		return sway < 0 && day == today && Temperaments.is(who, Temperaments.Temperament.HOTHEADED) ? sway * 2 : sway;
	}

	// ---- seen and heard -----------------------------------------------------------------------------------------------

	/** {@code player} used their blood's power: those near who see it say what they make of it. */
	static void sawPower(ServerPlayer player, ServerLevel level) {
		long now = level.getGameTime();
		if (now < NEXT_POWER.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		LivingEntity seer = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(POWER_NEAR),
			e -> e instanceof Villager && !e.isBaby() && e.isAlive() && !Downed.isDowned(e) && !e.isSleeping() && e.hasLineOfSight(player))) {
			Temperaments.Temperament t = of(e);
			if (t == null || !powerWords(t)) {
				continue;
			}
			double d = e.distanceToSqr(player);
			if (d < best) {
				best = d;
				seer = e;
			}
		}
		if (seer == null) {
			return;
		}
		NEXT_POWER.put(player.getUUID(), now + POWER_GAP);
		Temperaments.Temperament t = of(seer);
		say(level, seer, player, "power." + t.key(), t == Temperaments.Temperament.SUSPICIOUS || t == Temperaments.Temperament.TIMID ? Speech.YELLOW : Speech.WHITE);
		if (t == Temperaments.Temperament.TIMID && seer instanceof Villager v) {
			Frights.scare(level, v, player.position());
		}
	}

	private static boolean powerWords(Temperaments.Temperament t) {
		return t == Temperaments.Temperament.DEVOUT || t == Temperaments.Temperament.SUSPICIOUS || t == Temperaments.Temperament.CHEERFUL
			|| t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.GREEDY;
	}

	/** {@code player} just went down: a word or two from those near, each in their own way. */
	private static void downed(ServerLevel level, ServerPlayer player) {
		List<LivingEntity> near = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(DOWN_NEAR),
			e -> e instanceof Villager && !e.isBaby() && e.isAlive() && !Downed.isDowned(e) && !e.isSleeping() && e.hasLineOfSight(player)));
		near.sort(java.util.Comparator.comparingDouble(player::distanceToSqr));
		int said = 0;
		for (LivingEntity e : near) {
			Temperaments.Temperament t = of(e);
			if (t != null && DownedFoes.foe(e, player)) {
				// (Andy's pick r3, 2026-12-18) one of the side that downed them: a foe's word by temperament ("Stay down."; a
				// laugh from the spiteful), never the worried lines, which are for those not fighting them
				say(level, e, player, DownedFoes.downedLine(t), t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.SPITEFUL
					? Speech.RED : Speech.WHITE);
				if (++said >= DOWN_SPEAKERS) {
					break;
				}
				continue;
			}
			if (t == null || t == Temperaments.Temperament.SPITEFUL) {
				// (a spiteful one jeers in their own time: Temperaments#jeer)
				continue;
			}
			say(level, e, player, "downed." + t.key(), t == Temperaments.Temperament.HOTHEADED ? Speech.RED : Speech.WHITE);
			if (++said >= DOWN_SPEAKERS) {
				break;
			}
		}
	}

	/** Who comes first to the downed (Downed's helper): the kindhearted and the brave, as if half as far off. */
	static double helperRank(LivingEntity helper, double distanceSqr) {
		return Temperaments.is(helper, Temperaments.Temperament.KINDHEARTED) || Temperaments.is(helper, Temperaments.Temperament.BRAVE)
			? distanceSqr * 0.25 : distanceSqr;
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			ServerLevel level = player.level();
			boolean down = Downed.isDowned(player);
			if (down && DOWN.add(player.getUUID())) {
				downed(level, player);
			} else if (!down) {
				DOWN.remove(player.getUUID());
			}
			stare(level, player);
			follow(level, player);
			aid(level, player);
			if (tick % LOOK == 0) {
				greet(level, player);
				gate(level, player);
			}
		}
		stops(server);
		fetches();
		fights();
		if (tick % 1200 == 0) {
			long now = server.overworld().getGameTime();
			BUSINESS_WAIT.values().removeIf(until -> until < now);
			GREETED.values().removeIf(until -> until < now);
			SHOVED.entrySet().removeIf(e -> e.getValue()[0] < now);
			SHOVED_WHO.keySet().retainAll(SHOVED.keySet());
			long day = Deeds.today(server);
			TODAY.keySet().removeIf(k -> !k.endsWith("/" + day));
			GATE_ASKED.removeIf(k -> !k.endsWith("/" + day));
		}
	}

	/** The hothead's stare: what are you looking at, a shove, then a scrap. */
	private static void stare(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		Villager at = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(STARE_NEAR),
			v -> !v.isBaby() && v.isAlive() && !Downed.isDowned(v) && !v.isSleeping() && Temperaments.is(v, Temperaments.Temperament.HOTHEADED)
				&& !ZFighterFolk.is(v) && !SceneMood.held(v))) {
			Vec3 to = v.getEyePosition().subtract(eye).normalize();
			if (to.dot(look) > STARE_COS && player.hasLineOfSight(v) && Recollections.leaning(v, player) < Recollections.WARM
				&& !Approaches.talking(v) && !Retaliation.brawling(v) && !McaCompat.interactingWith(v, player) && !com.jaymoskingdoms.forms.Duels.dueling(v, player)) {
				at = v;
				break;
			}
		}
		long now = level.getGameTime();
		Stare s = STARES.get(player.getUUID());
		if (at == null) {
			if (s != null && now - s.since > STARE_TICKS * 2L) {
				STARES.remove(player.getUUID());
			}
			return;
		}
		if (s == null || !s.who.equals(at.getUUID())) {
			STARES.put(player.getUUID(), new Stare(at.getUUID(), now));
			return;
		}
		if (now - s.since < STARE_TICKS) {
			return;
		}
		s.since = now;
		s.step++;
		at.getLookControl().setLookAt(player);
		switch (s.step) {
			case 1 -> say(level, at, player, "hotheaded.stare", Speech.RED);
			case 2 -> {
				if (at.distanceTo(player) > 2.5F) {
					BehaviorUtils.setWalkAndLookTargetMemories(at, new EntityTracker(player, true), 0.7F, 1);
					s.step = 1;
					return;
				}
				at.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				player.knockback(0.5, at.getX() - player.getX(), at.getZ() - player.getZ(), level.damageSources().mobAttack(at), 0.0F);
				player.syncVelocity = true;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.8F, 1.0F);
				say(level, at, player, "hotheaded.shove", Speech.RED);
				SHOVED.put(at.getUUID(), new long[] {now + SHOVE_TICKS});
				SHOVED_WHO.put(at.getUUID(), player.getUUID());
			}
			default -> {
				STARES.remove(player.getUUID());
				Retaliation.pickFight(player, level, at);
			}
		}
	}

	/** A suspicious one who minds your blood keeps an eye on you round their town. */
	private static void follow(ServerLevel level, ServerPlayer player) {
		Villager v = FOLLOWING.get(player.getUUID());
		if (v != null && (!v.isAlive() || v.level() != level || v.distanceTo(player) > FOLLOW * 1.5 || Downed.isDowned(v))) {
			FOLLOWING.remove(player.getUUID());
			v = null;
		}
		if (v == null) {
			if (level.getRandom().nextInt(20) != 0) {
				return;
			}
			for (Villager o : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(FOLLOW),
				o -> !o.isBaby() && o.isAlive() && !o.isSleeping() && Temperaments.is(o, Temperaments.Temperament.SUSPICIOUS) && McaCompat.isMca(o)
					&& !ZFighterFolk.is(o) && !SceneMood.held(o))) {
				if (feud(player, o) && !settled(player, o)) {
					v = o;
					FOLLOWING.put(player.getUUID(), o);
					say(level, o, player, "suspicious.watch", Speech.YELLOW);
					break;
				}
			}
			if (v == null) {
				return;
			}
		}
		if (Approaches.talking(v) || Retaliation.brawling(v)) {
			return;
		}
		if (v.distanceTo(player) > FOLLOW_BACK + 2.0) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(player, true), 0.5F, (int)FOLLOW_BACK);
		} else {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
		}
	}

	/** {@code player} opened a chest: a suspicious one following them calls the guards. */
	private static void chestOpened(ServerPlayer player, ServerLevel level) {
		Villager v = FOLLOWING.get(player.getUUID());
		if (v == null || v.distanceTo(player) > CHEST_SEEN || !v.hasLineOfSight(player)) {
			return;
		}
		Faction f = Approaches.home(level, v);
		Speech.say(level, v, line(v, "suspicious.guards"), Speech.RED, 24.0);
		if (f != null) {
			Approaches.suspect(player, f.id(), level.getGameTime());
		}
	}

	/** The one a timid one fetched comes over and has their say. */
	private static void fetches() {
		for (Map.Entry<Villager, Fetch> e : new ArrayList<>(FETCHED.entrySet())) {
			Villager o = e.getKey();
			ServerPlayer player = e.getValue().player();
			if (!o.isAlive() || o.level() != player.level() || o.level().getGameTime() > e.getValue().until()) {
				FETCHED.remove(o);
				continue;
			}
			if (o.distanceTo(player) <= 3.0F) {
				FETCHED.remove(o);
				o.getLookControl().setLookAt(player);
				say(player.level(), o, player, Downed.isGuard(o) ? "timid.guard" : "timid.kin", Speech.RED);
			}
		}
	}

	/** A dutiful guard stops a stranger in their town. */
	private static void gate(ServerLevel level, ServerPlayer player) {
		Faction f = Temperaments.placeOf(level.getServer(), level, player);
		if (f == null || Wars.enemy(player, f)) {
			return;
		}
		String key = f.id() + "/" + player.getUUID() + "/" + today(level);
		if (GATE_ASKED.contains(key)) {
			return;
		}
		for (Villager g : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(GATE_SEE),
			g -> Downed.isGuard(g) && Temperaments.is(g, Temperaments.Temperament.DUTIFUL) && g.isAlive() && !g.isSleeping() && !Downed.isDowned(g)
				&& !Approaches.talking(g) && !Introductions.knows(player, g) && g.hasLineOfSight(player))) {
			GATE_ASKED.add(key);
			g.getLookControl().setLookAt(player);
			BehaviorUtils.setWalkAndLookTargetMemories(g, new EntityTracker(player, true), 0.6F, 2);
			say(level, g, player, "dutiful.halt", Speech.YELLOW);
			STOPPING.put(g, new Stop(player, level.getGameTime() + 60));
			return;
		}
	}

	private static void stops(MinecraftServer server) {
		for (Map.Entry<PathfinderMob, Stop> e : new ArrayList<>(STOPPING.entrySet())) {
			PathfinderMob g = e.getKey();
			ServerPlayer player = e.getValue().player();
			if (!g.isAlive() || g.level() != player.level()) {
				STOPPING.remove(g);
				continue;
			}
			if (g.level().getGameTime() >= e.getValue().nameAt()) {
				STOPPING.remove(g);
				Introductions.learn(player, g);
				say(player.level(), g, player, "dutiful.name", Speech.WHITE, name(g));
			}
		}
	}

	/** A greeting as you pass, in their own way: as to a stranger, a friend, or one they've no time for. */
	private static void greet(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		if (now < NEXT_GREET.getOrDefault(player.getUUID(), 0L) || player.isShiftKeyDown() || Downed.isDowned(player)
			|| player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		RandomSource random = level.getRandom();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(GREET_NEAR),
			v -> !v.isBaby() && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && McaCompat.isMca(v) && !Approaches.talking(v)
				&& !SceneMood.held(v) && !Retaliation.brawling(v) && !McaCompat.interactingWith(v, player) && v.hasLineOfSight(player))) {
			String key = pair(v, player);
			if (now < GREETED.getOrDefault(key, 0L) || random.nextFloat() >= GREET_CHANCE) {
				continue;
			}
			Temperaments.Temperament t = of(v);
			if (t == null) {
				continue;
			}
			GREETED.put(key, now + GREET_AGAIN);
			NEXT_GREET.put(player.getUUID(), now + GREET_GAP);
			String how = Recollections.leaning(v, player) < 0 || Introductions.wary(player, v) ? "cold"
				: Introductions.knows(player, v) ? "warm" : "stranger";
			v.getLookControl().setLookAt(player);
			say(level, v, player, "greet." + t.key() + "." + how, how.equals("cold") ? Speech.YELLOW : Speech.WHITE,
				Introductions.knows(player, v) ? Identities.trueName(player) : Introductions.stranger());
			return;
		}
	}

	/** A monster just struck {@code player}: a brave neighbour (or a greedy one you've paid) comes at it, a dutiful one calls the guard, a timid one hides. */
	private static void aid(ServerLevel level, ServerPlayer player) {
		if (!(player.getLastHurtByMob() instanceof Mob foe) || !(foe instanceof Enemy) || !foe.isAlive()
			|| player.tickCount - player.getLastHurtByMobTimestamp() > FIGHT_FRESH) {
			return;
		}
		long now = level.getGameTime();
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(FIGHT_NEAR),
			v -> !v.isBaby() && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && !AIDING.containsKey(v) && McaCompat.isMca(v)
				&& !Approaches.talking(v) && !Retaliation.brawling(v))) {
			Temperaments.Temperament t = of(v);
			if (t == null || Recollections.leaning(v, player) < 0 || !Introductions.knows(player, v) || Downed.isGuard(v)) {
				continue;
			}
			if (once(v, player, "aid/" + foe.getUUID())) {
				continue;
			}
			switch (t) {
				case BRAVE -> {
					AIDING.put(v, new Aid(foe, now + FIGHT_TICKS));
					say(level, v, player, "aid.brave", Speech.GOLD);
				}
				case GREEDY -> {
					if (Recollections.of(v, player).stream().anyMatch(r -> "trade".equals(r.kind()) || "gift".equals(r.kind()) || "bribed".equals(r.kind()))) {
						AIDING.put(v, new Aid(foe, now + FIGHT_TICKS));
						say(level, v, player, "aid.greedy", Speech.GOLD);
					}
				}
				case DUTIFUL -> {
					Villager guard = null;
					for (Villager g : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(48.0), g -> Downed.isGuard(g) && g.isAlive() && !Downed.isDowned(g))) {
						if (guard == null || g.distanceToSqr(v) < guard.distanceToSqr(v)) {
							guard = g;
						}
					}
					Speech.say(level, v, line(v, "aid.dutiful"), Speech.YELLOW, 32.0);
					if (guard != null) {
						guard.setTarget(foe);
						guard.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, foe);
						BehaviorUtils.setWalkAndLookTargetMemories(guard, new EntityTracker(foe, true), 0.9F, 1);
					}
				}
				case TIMID -> {
					say(level, v, player, "aid.timid", Speech.YELLOW);
					Frights.scare(level, v, foe.position());
				}
				default -> {
				}
			}
		}
	}

	/** Those come to help strike at the monster till it's dead, they're hurt, or they've had enough. */
	private static void fights() {
		for (Map.Entry<Villager, Aid> e : new ArrayList<>(AIDING.entrySet())) {
			Villager v = e.getKey();
			Mob foe = e.getValue().foe();
			if (!(v.level() instanceof ServerLevel level) || !v.isAlive() || Downed.isDowned(v) || !foe.isAlive() || foe.level() != level
				|| level.getGameTime() > e.getValue().until() || v.getHealth() < v.getMaxHealth() * FIGHT_FLEE) {
				AIDING.remove(v);
				NEXT_BLOW.remove(v);
				continue;
			}
			if (v.distanceTo(foe) > FIGHT_REACH) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(foe, true), 0.8F, 1);
				continue;
			}
			v.getLookControl().setLookAt(foe);
			long now = level.getGameTime();
			if (now < NEXT_BLOW.getOrDefault(v, 0L)) {
				continue;
			}
			NEXT_BLOW.put(v, now + FIGHT_EVERY);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			foe.hurtServer(level, level.damageSources().mobAttack(v), FIGHT_HARM);
			level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.6), foe.getZ(), 4, 0.2, 0.2, 0.2, 0.1);
		}
	}
}
