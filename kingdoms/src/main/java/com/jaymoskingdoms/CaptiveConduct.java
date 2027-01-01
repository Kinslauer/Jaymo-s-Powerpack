package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * (0.7.584) A captive who keeps their place is left alone. Andy (2026-11-05), woken in chains at a camp and set on at once:
 * "they shouldnt do that until you try to escape or steal or do something slaves are not allowed".
 * <p>
 * A player in a camp's shackle ({@link StoryHard#shackled}) is spared by their captors (anyone who takes captives,
 * {@link Captors#sentient}, and the holding camp's own people): they don't pick them as a target, and any already on them
 * let go.
 * <p>
 * Andy (2026-12-03), of the whole camp falling on a captive who acted up: "they should choose from a list of a few outcomes
 * for bad prisoners, one involving slapping you acress the head with a short scolding scene, where you get knocked out,
 * everything goes black, and you wake up a few seconds later. this should be the fallback, and replace the WHOLE camp jumping
 * you". What a captive did ({@link #actUp}: striking anyone, breaking a block, rifling a chest or barrel, working at the
 * shackle where a captor sees or hears) is dealt with by the one captor who saw it ({@link #witness}; nobody seeing, nothing
 * happens). They walk over, the view swings onto their face as they scold the captive in their own tongue, and then
 * ({@link Outcome}, his answers):
 * <ul>
 * <li>caught at your bonds: the chain is cut short ({@link #reach}) for a day;</li>
 * <li>talking (a fellow captive telling on your plotting, or begging the same captor twice in a day): gagged for a day ({@link Gags});</li>
 * <li>stealing (their stores): no food at the fire for a day ({@link #starved});</li>
 * <li>hitting a captor: that one beats you briefly (no broken bones), then slaps you out;</li>
 * <li>anything else: the slap: half a heart, and out cold for about ten seconds ({@link PowersCompat#sceneOut}).</li>
 * </ul>
 * Each time is a strike ({@link #STRIKES}) and each makes the next harsher (a shorter chain, a longer gag, longer without
 * food, a longer blackout), but strikes no longer kill. Instead each captor minds for themselves ({@link #ANNOYED}): Andy,
 * "annoying any of the captors enough will have them comment on it, warn you then actually kill you". The first time they
 * deal with you they say so, the second they warn you, the third ({@link #ANNOY_KILL}; a blow to them counts twice) they
 * mean to kill you ({@link #doomed}): that one alone fights you down and puts you to death (Powers' executions, which spare
 * a held captive only while they aren't doomed). One they end that way loses the shackle and isn't taken captive again by
 * the death ({@link #executed}): they wake as anyone left for dead does, or their life is over.
 * <p>
 * Andy (2026-11-14): "after i am beaten i shouldnt continue to be downed, and they should help you up after being downed".
 * A captive lying down (not out cold from a slap) is hauled up by the nearest captor after {@link #HAUL_DELAY}
 * ({@link #haul}).
 */
public final class CaptiveConduct {
	/** How far (blocks) captors look for a captive working at their shackle, and let go of one keeping their place. */
	static final double WATCH_RANGE = 16.0, CALM_RANGE = 40.0;
	/** How often (ticks) captors about a well-behaved captive are made to let go. */
	static final int CALM_EVERY = 10;
	/** A captor whose walk ends this near (blocks) a captive keeping their place is stopped: they're not to crowd them. */
	static final double CROWD = 3.0;

	/** How many times one captor puts up with a captive: the first they remark on it, then warn, and at this many they kill. */
	static final int ANNOY_KILL = 3;
	/** How long (ticks) a beaten captive lies before a captor comes to haul them up, how long that takes at their side, how close that is. */
	static final int HAUL_DELAY = 100, HAUL_TICKS = 80;
	static final double HAUL_RANGE = 24.0, HAUL_REACH = 1.8;
	/** How long (ticks) after the killing blow a captive's death keeps them from being taken captive again. */
	static final long EXECUTED_TICKS = 2400L;

	/** A day (ticks): how long a short chain, a gag or going without food lasts the first time (the gag and the hunger longer after). */
	static final long DAY = 24000L;
	/** The chain cut short: this long the first time (blocks), this much shorter each time after, never under this. */
	static final double CUT_REACH = 3.0, CUT_LESS = 0.5, CUT_LEAST = 1.5;
	/** At most this many days of gag or hunger. */
	static final int MOST_DAYS = 3;
	/** The slap's blackout: this long the first time (ticks, about ten seconds), this much longer each time after, at most this. */
	static final int OUT_TICKS = 200, OUT_MORE = 100, OUT_MOST = 600;
	/** What the slap costs (health: half a heart), and each blow of a beating; a beating never takes them under this. */
	static final float SLAP_HURT = 1.0F, BLOW_HURT = 2.0F, BLOW_FLOOR = 6.0F;
	/** The scolding: how near the captor comes (blocks), how long they try to get there (ticks), how often they're sent on. */
	static final double SCOLD_REACH = 1.9;
	static final int SCOLD_WALK = 400, SCOLD_NUDGE = 10;
	/** Ticks into the scolding: the second line, and the act; with a beating first, its blows and later marks. */
	static final int SECOND_LINE = 28, ACT = 50, BEAT_SECOND = 62, BEAT_ACT = 84;
	static final int[] BLOWS = {18, 30, 42};
	/** The scold's camera (PrivateWords' arm grab) holds this long after it has swung round (ticks: PrivateWordsClient.HOLD_AFTER). */
	static final int CAMERA_HOLD = 40;
	/** Lines of each kind ({@code speech.jaymoskingdoms.captive.scold.<outcome>.<n>}, {@code ...captive.annoyed.<kind>.<n>}). */
	static final int LINES = 3;
	/** How far (blocks) a scolding is heard. */
	static final double SCOLD_HEARD = 16.0;
	/** Held still while scolded: walking and jumping taken. */
	static final net.minecraft.resources.Identifier HELD = JaymosKingdoms.id("captive_scolded");

	/** On a captive: how many times they've been dealt with in this shackle. Saved, kept through death as the shackle is. */
	static final AttachmentType<Integer> STRIKES = AttachmentRegistry.create(JaymosKingdoms.id("captive_strikes"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** On a captive: each captor (UUID) and how much they've had of them. Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> ANNOYED = AttachmentRegistry.create(JaymosKingdoms.id("captive_annoyed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On a captive one captor means to kill: that captor (UUID). Saved, kept through death. */
	static final AttachmentType<String> DOOMED_BY = AttachmentRegistry.create(JaymosKingdoms.id("captive_doomed_by"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/** A chain cut short: how far it reaches (blocks) until when (game time). */
	record Cut(long until, double reach) {
		static final Codec<Cut> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("until").forGetter(Cut::until),
			Codec.DOUBLE.fieldOf("reach").forGetter(Cut::reach)
		).apply(i, Cut::new));
	}

	/** On a captive whose chain was cut short. Saved, kept through death. */
	static final AttachmentType<Cut> CUT = AttachmentRegistry.create(JaymosKingdoms.id("captive_chain_cut"),
		builder -> builder.persistent(Cut.CODEC).copyOnDeath());
	/** On a captive gagged for talking, or kept from food: until when (game time). Saved, kept through death. */
	static final AttachmentType<Long> GAG_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("captive_gag_until"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());
	static final AttachmentType<Long> STARVED_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("captive_starved_until"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** What a captor does about a captive who acted up (Andy's list, 2026-12-03). */
	enum Outcome {
		/** Caught at their bonds: the chain cut short. */
		CHAIN("chain"),
		/** Talking: gagged. */
		GAG("gag"),
		/** Stealing: no food. */
		FOOD("food"),
		/** Hit a captor: that one beats them, then slaps them out. */
		BEAT("beat"),
		/** Anything else: slapped out. */
		SLAP("slap");

		final String key;

		Outcome(String key) {
			this.key = key;
		}

		/** For what a captive did ({@link #actUp}'s {@code what}), {@code hitThem}: struck the captor dealing with it. */
		static Outcome of(String what, boolean hitThem) {
			return switch (what) {
				case "pick", "worry", "saw", "slam" -> CHAIN;
				case "informed", "begged" -> GAG;
				// ((Andy, 2026-12-03) shouting for help, heard by a captor near: gagged. Called help that lost: beaten. CallForHelp)
				case "shouted" -> GAG;
				case "called" -> BEAT;
				case "stole" -> FOOD;
				// ((Andy, 2026-12-03) sick, they said, and he saw through it: FeignSick)
				case "faked" -> BEAT;
				// ((Andy, 2026-12-03) a ransom promised and never paid, found out: CaptorTalk)
				case "ransom" -> BEAT;
				default -> hitThem ? BEAT : SLAP;
			};
		}
	}

	/** A captor coming to deal with a captive: who, what they'll do, how far they've had it, when it began; its ticks at their side. */
	private static final class Scold {
		final Mob captor;
		final Outcome outcome;
		final int annoyed;
		final long since;
		int ticks = -1;

		Scold(Mob captor, Outcome outcome, int annoyed, long since) {
			this.captor = captor;
			this.outcome = outcome;
			this.annoyed = annoyed;
			this.since = since;
		}
	}

	/** A captor hauling a beaten captive up: who, and how long they've been at their side (ticks). Not saved. */
	private static final class Haul {
		final Mob captor;
		int ticks;

		Haul(Mob captor) {
			this.captor = captor;
		}
	}

	/** Captive → the game time they were first seen down this time. */
	private static final Map<UUID, Long> DOWN_SINCE = new HashMap<>();
	/** Captive → who's hauling them up. */
	private static final Map<UUID, Haul> HAULS = new HashMap<>();
	/** Captive put to death by their captors → the game time that stops counting ({@link #executed}). */
	private static final Map<UUID, Long> EXECUTED = new HashMap<>();
	/** Captive → the captor coming to deal with them. */
	private static final Map<UUID, Scold> SCOLDS = new HashMap<>();
	/** Captive slapped out → the game time they'll be round again (no hauling them up meanwhile). */
	private static final Map<UUID, Long> SLAPPED = new HashMap<>();

	private CaptiveConduct() {
	}

	static void register() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer sp && StoryHard.shackled(sp)) {
				actUp(sp, "struck", entity);
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
			// ((Andy, 2026-12-03) not the trees they were taken out to chop: CaptiveOutings)
			if (player instanceof ServerPlayer sp && StoryHard.shackled(sp) && !CaptiveOutings.mayBreak(sp, state)) {
				actUp(sp, "broke");
			}
			return true;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && StoryHard.shackled(sp) && level.getBlockEntity(hit.getBlockPos()) instanceof Container) {
				actUp(sp, "stole");
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(CaptiveConduct::tick);
		// (Andy, 2026-11-14) "before they end it": the killing blow on a doomed captive, already down, takes the shackle off
		// with them; their death isn't a capture (Captors#take asks executed)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			// (Powers' last blow lifts the downed mark before it lands: its finishing tag says they were lying there)
			if (entity instanceof ServerPlayer player && doomed(player)
				&& (Downed.isDowned(player) || player.entityTags().contains("jaymospowers.finishing"))) {
				EXECUTED.put(player.getUUID(), player.level().getGameTime() + EXECUTED_TICKS);
				StoryHard.release(player);
				forget(player);
			}
			return true;
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Scold scold = SCOLDS.remove(handler.getPlayer().getUUID());
			if (scold != null) {
				held(handler.getPlayer(), false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			DOWN_SINCE.clear();
			HAULS.clear();
			EXECUTED.clear();
			SCOLDS.clear();
			SLAPPED.clear();
		});
	}

	/** How many times {@code player} has been dealt with in this shackle. */
	static int strikes(Entity player) {
		Integer n = player.getAttached(STRIKES);
		return n == null ? 0 : n;
	}

	/** {@code player}'s captors have had enough: one of them means to kill them ({@link #DOOMED_BY}). */
	static boolean doomed(Entity player) {
		return StoryHard.shackled(player) && player.hasAttached(DOOMED_BY);
	}

	/** Whether {@code who} is the captor who means to kill captive {@code player}. */
	private static boolean killer(Entity player, Entity who) {
		String by = player.getAttached(DOOMED_BY);
		return by != null && by.equals(who.getStringUUID());
	}

	/** {@code player} was just put to death by their captors (so not taken captive by it); asked once, by {@link Captors#take}. */
	static boolean executed(ServerPlayer player) {
		Long until = EXECUTED.remove(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	private static void forget(ServerPlayer player) {
		player.removeAttached(STRIKES);
		player.removeAttached(ANNOYED);
		player.removeAttached(DOOMED_BY);
		player.removeAttached(CUT);
		player.removeAttached(STARVED_UNTIL);
		if (player.hasAttached(GAG_UNTIL)) {
			player.removeAttached(GAG_UNTIL);
			Gags.ungag(player, player);
		}
		DOWN_SINCE.remove(player.getUUID());
		SLAPPED.remove(player.getUUID());
		if (SCOLDS.remove(player.getUUID()) != null) {
			held(player, false);
		}
		Haul haul = HAULS.remove(player.getUUID());
		if (haul != null) {
			haul.captor.setShiftKeyDown(false);
		}
	}

	/** {@code player} isn't being dealt with just now, nor out cold from it. */
	static boolean settled(ServerPlayer player) {
		return !SCOLDS.containsKey(player.getUUID()) && SLAPPED.getOrDefault(player.getUUID(), Long.MIN_VALUE) <= player.level().getGameTime();
	}

	/** Whether {@code target} is a captive still keeping their place (shackled, and no captor out to kill them). */
	static boolean behaving(Entity target) {
		return StoryHard.shackled(target) && !doomed(target);
	}

	/**
	 * Whether {@code attacker} leaves {@code target} be: a captor, and their captive (asked by every {@code canAttack}). Only
	 * the one captor who means to kill a captive goes for them ({@link #DOOMED_BY}); the rest of the camp lets them be.
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!(target instanceof Player) || !(attacker.level() instanceof ServerLevel) || attacker == target || !StoryHard.shackled(target)
			|| killer(target, attacker)) {
			return false;
		}
		return captor(attacker, StoryHard.shackleCamp((ServerPlayer)target));
	}

	/** How far {@code player}'s chain reaches from the stake (blocks): its full length, or shorter while cut short. */
	public static double reach(ServerPlayer player) {
		// ((Andy, 2026-12-03) out on a guard's rope, or by the fire: CaptiveOutings)
		double out = CaptiveOutings.reach(player);
		if (!Double.isNaN(out)) {
			return out;
		}
		if (StoryHard.shackleCamp(player) == ShellHunters.CAMP) {
			// (in a Bellwarden's cell the chain's what keeps them in, not the door)
			return ShellHunters.CHAIN;
		}
		Cut cut = player.getAttached(CUT);
		if (cut == null) {
			return StoryHard.CHAIN_REACH;
		}
		if (player.level().getGameTime() >= cut.until()) {
			player.removeAttached(CUT);
			return StoryHard.CHAIN_REACH;
		}
		return cut.reach();
	}

	/** Whether {@code player} is kept from food at the camp's fire. */
	static boolean starved(ServerPlayer player) {
		Long until = player.getAttached(STARVED_UNTIL);
		return until != null && player.level().getGameTime() < until;
	}

	/** Whether {@code e} is a captive in camp {@code camp}'s chains (keeping their place or not). */
	public static boolean heldBy(Entity e, int camp) {
		return camp >= 0 && e instanceof ServerPlayer player && StoryHard.shackled(player) && StoryHard.shackleCamp(player) == camp;
	}

	/**
	 * One who takes captives, or one of camp {@code camp}'s people. (Andy, 2026-12-18, set on in chains) Or a sellsword or
	 * creature the camp keeps ({@link CampBeasts#hiredCamp}): a hired scalebane kept the aim it had before the capture and
	 * shot the captive down again and again, as none of the calming reached it.
	 */
	public static boolean captor(LivingEntity who, int camp) {
		if (Captors.sentient(who)) {
			return true;
		}
		if (camp == ShellHunters.CAMP) {
			return ShellHunters.warden(who);
		}
		if (camp >= 0 && CampBeasts.hiredCamp(who) == camp) {
			return true;
		}
		if (camp < 0 || !(who instanceof Mob mob)) {
			return false;
		}
		Faction f = Factions.get(who.level().getServer(), camp);
		return f != null && Captors.ofCamp(mob, f);
	}

	/**
	 * Whether a captor within {@link #WATCH_RANGE} can see {@code player} (working at a shackle where they'd be caught).
	 * (Andy, 2026-12-03) Not one called away to a round, and one turned to something else (the watch at a round, one shouting
	 * down a stir) sees only what's in front of him ({@link CaptorRounds}).
	 */
	static boolean watched(ServerPlayer player) {
		return sees(player, true) != null;
	}

	/**
	 * {@code player} is seen at their bonds or the ground: by a captor ({@link #watched}), or by the camp's watch beast, which
	 * barks ({@link CampNights#barks}).
	 */
	static boolean caughtAtIt(ServerPlayer player) {
		return watched(player) || CampNights.barks(player);
	}

	/** {@code m} is on their way to deal with a captive, or at it. */
	static boolean dealing(Mob m) {
		for (Scold s : SCOLDS.values()) {
			if (s.captor == m) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The nearest of {@code player}'s captors who can see {@code what} (a fellow captive passing them something:
	 * {@link PrisonTalk}), by the same rules as watching {@code player}; or null.
	 */
	static @org.jspecify.annotations.Nullable Mob seenBy(ServerPlayer player, Entity what) {
		int camp = StoryHard.shackleCamp(player);
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob m : what.level().getEntitiesOfClass(Mob.class, what.getBoundingBox().inflate(WATCH_RANGE), m -> m.isAlive() && !m.isNoAi()
			&& !Downed.isDowned(m) && !m.isSleeping() && !CampNights.asleep(m) && captor(m, camp) && !CaptorRounds.away(m)
			&& !CaptorTalk.lookingAway(m, player) && !CaptiveOutings.turnedAway(m) && m.hasLineOfSight(what))) {
			double d = m.distanceToSqr(what);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	/** The nearest captor who can see {@code player}, or null. */
	static @org.jspecify.annotations.Nullable Mob watcher(ServerPlayer player) {
		return sees(player, true);
	}

	/** The nearest captor within {@link #WATCH_RANGE} of {@code player}, on their feet and not away; one who can see them if {@code sight}. */
	private static @org.jspecify.annotations.Nullable Mob sees(ServerPlayer player, boolean sight) {
		int camp = StoryHard.shackleCamp(player);
		// ((Andy, 2026-12-03) not one asleep, at a camp's night or in a bed; the watch walking his beat sees only what's in front: CampNights)
		// ((Andy, 2026-12-03) nor one paid to look the other way: CaptorTalk; nor one with a captive out, his back turned to drink:
		// CaptiveOutings)
		return nearest(player, WATCH_RANGE, m -> m.isAlive() && !m.isNoAi() && !Downed.isDowned(m) && !m.isSleeping() && !CampNights.asleep(m)
			&& captor(m, camp) && !CaptorRounds.away(m) && !CaptorTalk.lookingAway(m, player) && !CaptiveOutings.turnedAway(m)
			&& (!sight || (CaptorRounds.turned(m) || CampNights.walking(m) ? Exposure.sees(m, player, WATCH_RANGE) : m.hasLineOfSight(player))));
	}

	/**
	 * The captor who deals with {@code player} for {@code what}: the one they struck, if a captor; else for what was heard or
	 * told (a slam, a fellow captive telling) or what was already seen by the caller (a pick, a worried knot, a sawn rope) the
	 * nearest, preferring one who sees them; for the rest the nearest who sees it. Null if nobody did.
	 */
	private static @org.jspecify.annotations.Nullable Mob witness(ServerPlayer player, String what, @org.jspecify.annotations.Nullable Entity struck) {
		if (struck instanceof Mob hit && hit.isAlive() && !Downed.isDowned(hit) && captor(hit, StoryHard.shackleCamp(player))) {
			return hit;
		}
		Mob seeing = sees(player, true);
		if (seeing != null) {
			return seeing;
		}
		return switch (what) {
			case "slam", "informed", "pick", "worry", "saw", "key", "lifted", "shouted" -> sees(player, false);
			default -> null;
		};
	}

	/**
	 * {@code player} did what a captive mustn't ({@code what}: struck, broke, stole, pick, worry, saw, slam, informed; faked,
	 * ran, slacked, pocketed, ransom; passed; shouted, called).
	 */
	static void actUp(ServerPlayer player, String what) {
		actUp(player, what, null);
	}

	/**
	 * {@code player} did what a captive mustn't ({@code what}); {@code struck}, what they hit, if anything. The captor who saw
	 * it ({@link #witness}) comes to deal with it ({@link Outcome}), or, had enough of them, means to kill them.
	 */
	static void actUp(ServerPlayer player, String what, @org.jspecify.annotations.Nullable Entity struck) {
		actUp(player, what, struck, null);
	}

	/**
	 * {@code player} did {@code what} to {@code captor}'s face (begged of him again, offered him a bribe he won't take, lied to
	 * him and was caught: {@link CaptorTalk}): that one deals with it, as if he'd seen it.
	 */
	static void actUpTo(ServerPlayer player, String what, Mob captor) {
		actUp(player, what, null, captor);
	}

	private static void actUp(ServerPlayer player, String what, @org.jspecify.annotations.Nullable Entity struck,
		@org.jspecify.annotations.Nullable Mob told) {
		UUID id = player.getUUID();
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (!StoryHard.shackled(player) || doomed(player) || SCOLDS.containsKey(id) || SLAPPED.getOrDefault(id, Long.MIN_VALUE) > now) {
			// (already being dealt with, or out cold from it)
			return;
		}
		Mob captor = told != null && told.isAlive() && !Downed.isDowned(told) ? told : witness(player, what, struck);
		if (captor == null) {
			return;
		}
		boolean hitThem = struck == captor;
		player.setAttached(STRIKES, strikes(player) + 1);
		Map<String, Integer> annoyed = new HashMap<>(player.getAttachedOrElse(ANNOYED, Map.of()));
		int had = annoyed.merge(captor.getStringUUID(), hitThem ? 2 : 1, Integer::sum);
		player.setAttached(ANNOYED, annoyed);
		Component line = Component.translatable("message.jaymoskingdoms.captive.unruly." + what);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		// (the row wakes the camp's sleepers near: CampNights)
		CampNights.noise(level, player.position(), true);
		if (had >= ANNOY_KILL) {
			// (Andy: "annoying any of the captors enough will have them comment on it, warn you then actually kill you")
			player.setAttached(DOOMED_BY, captor.getStringUUID());
			player.removeEffect(net.minecraft.world.effect.MobEffects.RESISTANCE);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.doomed", line).withStyle(ChatFormatting.DARK_RED));
			scold(level, captor, player, "annoyed.kill");
			captor.setTarget(player);
			return;
		}
		if (had == ANNOY_KILL - 1) {
			line = Component.translatable("message.jaymoskingdoms.captive.warned", line);
		}
		player.sendOverlayMessage(line.copy().withStyle(ChatFormatting.RED));
		SCOLDS.put(id, new Scold(captor, Outcome.of(what, hitThem), had, now));
	}

	/** {@code captor} says one of their {@code kind} lines at {@code player}, in their own tongue. */
	private static void scold(ServerLevel level, Mob captor, ServerPlayer player, String kind) {
		Component words = Dialects.trShared(captor, "speech.jaymoskingdoms.captive." + kind + "." + level.getRandom().nextInt(LINES));
		Speech.sayTo(level, captor, player, words, Speech.RED);
	}

	/** Walking and jumping taken from {@code player} while they're scolded (or given back). */
	private static void held(ServerPlayer player, boolean on) {
		for (net.minecraft.world.entity.ai.attributes.AttributeInstance a : new net.minecraft.world.entity.ai.attributes.AttributeInstance[] {
			player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED),
			player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH)}) {
			if (a == null) {
				continue;
			}
			if (on) {
				a.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HELD, -1.0,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				a.removeModifier(HELD);
			}
		}
	}

	/**
	 * A captor dealing with {@code player}, a tick: walking over; at their side, the view swung onto their face (PrivateWords'
	 * arm grab) as they scold them, beat them first if they were struck, say how far they've had it, and then do it. True
	 * once it's over.
	 */
	private static boolean scolding(ServerLevel level, ServerPlayer player, Scold s, long now) {
		Mob captor = s.captor;
		if (!player.isAlive() || !StoryHard.shackled(player) || !captor.isAlive() || captor.isRemoved() || Downed.isDowned(captor)
			|| captor.level() != level || captor.getTarget() != null && captor.getTarget() != player) {
			return true;
		}
		if (s.ticks < 0) {
			if (captor.distanceToSqr(player) > SCOLD_REACH * SCOLD_REACH) {
				if (now - s.since > SCOLD_WALK) {
					// (they couldn't get to them: a shout from where they are, and it's left at that)
					scold(level, captor, player, "scold." + s.outcome.key);
					return true;
				}
				if ((now - s.since) % SCOLD_NUDGE == 0L) {
					captor.getNavigation().moveTo(player, 1.0);
				}
				return false;
			}
			s.ticks = 0;
			held(player, true);
			boolean beat = s.outcome == Outcome.BEAT;
			if (ServerPlayNetworking.canSend(player, PrivateWords.Look.TYPE)) {
				ServerPlayNetworking.send(player, new PrivateWords.Look(captor.getId(), PrivateWords.Look.GRAB_ARM,
					Math.max(10, (beat ? BEAT_ACT : ACT) - CAMERA_HOLD)));
			}
			scold(level, captor, player, "scold." + s.outcome.key);
		}
		Approaches.hold(captor, player);
		int t = ++s.ticks;
		boolean beat = s.outcome == Outcome.BEAT;
		if (beat) {
			for (int blow : BLOWS) {
				if (t == blow) {
					captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					// (fists and boots: it hurts, but nothing breaks, and it never puts them down)
					player.setHealth(Math.max(Math.min(player.getHealth(), BLOW_FLOOR), player.getHealth() - BLOW_HURT));
					level.broadcastDamageEvent(player, level.damageSources().mobAttack(captor));
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 0.8F);
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.8F, 1.0F);
				}
			}
		}
		if (t == (beat ? BEAT_SECOND : SECOND_LINE)) {
			scold(level, captor, player, s.annoyed >= ANNOY_KILL - 1 ? "annoyed.warn" : "annoyed.comment");
		}
		if (t < (beat ? BEAT_ACT : ACT)) {
			return false;
		}
		held(player, false);
		deal(level, captor, player, s.outcome, now);
		// ((Andy, 2026-12-03) then they're patted down for whatever else they had: CampNights)
		CampNights.patDown(level, captor, player);
		return true;
	}

	/** {@code captor} does {@code outcome} to {@code player}, harsher for every time before. */
	private static void deal(ServerLevel level, Mob captor, ServerPlayer player, Outcome outcome, long now) {
		int strikes = Math.max(1, strikes(player));
		int days = Math.min(MOST_DAYS, strikes);
		switch (outcome) {
			case CHAIN -> {
				double reach = Math.max(CUT_LEAST, CUT_REACH - CUT_LESS * (strikes - 1));
				player.setAttached(CUT, new Cut(now + DAY, reach));
				captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.outcome.chain", (int) Math.ceil(reach))
					.withStyle(ChatFormatting.GRAY));
			}
			case GAG -> {
				Gags.gag(player);
				player.setAttached(GAG_UNTIL, now + DAY * days);
				captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.outcome.gag", days).withStyle(ChatFormatting.GRAY));
			}
			case FOOD -> {
				player.setAttached(STARVED_UNTIL, now + DAY * days);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.outcome.food", days).withStyle(ChatFormatting.GRAY));
			}
			case BEAT, SLAP -> {
				// the slap across the head: half a heart, and black for a while (longer each time)
				captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				player.setHealth(Math.max(1.0F, player.getHealth() - SLAP_HURT));
				level.broadcastDamageEvent(player, level.damageSources().mobAttack(captor));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.3F);
				int out = Math.min(OUT_MOST, OUT_TICKS + OUT_MORE * (strikes - 1));
				if (PowersCompat.sceneOut(player, "message.jaymoskingdoms.captive.slapped", out)) {
					SLAPPED.put(player.getUUID(), now + out + HAUL_DELAY);
				}
			}
		}
	}

	/**
	 * Each tick: captors on a captive keeping their place let go; a captor dealing with one goes on with it; a gag worn its
	 * time comes off; (Andy, 2026-11-14) a captive lying down is hauled up, and a doomed one is finished.
	 */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!StoryHard.shackled(player)) {
				if (player.hasAttached(STRIKES) || player.hasAttached(ANNOYED) || player.hasAttached(GAG_UNTIL) || DOWN_SINCE.containsKey(id)
					|| SCOLDS.containsKey(id)) {
					forget(player);
				}
				continue;
			}
			long now = player.level().getGameTime();
			Scold scold = SCOLDS.get(id);
			if (scold != null && scolding(player.level(), player, scold, now)) {
				SCOLDS.remove(id);
				held(player, false);
			}
			Long gag = player.getAttached(GAG_UNTIL);
			if (gag != null && now >= gag) {
				// (their time's up: a captor's word and the rag comes off, theirs to keep)
				player.removeAttached(GAG_UNTIL);
				Gags.ungag(player, player);
			}
			Long starved = player.getAttached(STARVED_UNTIL);
			if (starved != null && now >= starved) {
				player.removeAttached(STARVED_UNTIL);
			}
			Long out = SLAPPED.get(id);
			if (out != null && now >= out) {
				SLAPPED.remove(id);
			}
			if (doomed(player) && now % CALM_EVERY == 0L) {
				hunted(player);
			}
			beaten(player);
			if (now % CALM_EVERY != 0L || !player.isAlive()) {
				continue;
			}
			calm(player);
		}
	}

	/**
	 * Captors about {@code player}, a captive keeping their place, let go of them and go back to the camp's day. Andy
	 * (2026-11-19), just woken in chains: "im getting mobbed by my captors ... i think they were still aggrod, but not
	 * attacking". Only the goal target was let go here, and only every {@link #CALM_EVERY} ticks; a brain's attack target
	 * (MCA's people) stayed, a captain's bodyguard took up his boss's fight again each second, and the last blow the fight
	 * left them remembering set them on again. Now the brain's target and anger go too, the blow is forgotten, and anyone
	 * still walking up to them stops ({@link #CROWD} blocks short), so they go back to their fire. Their targeting itself
	 * is held off by {@code CaptorHoldMixin}.
	 */
	static void calm(ServerPlayer player) {
		if (!StoryHard.shackled(player)) {
			return;
		}
		Scold scold = SCOLDS.get(player.getUUID());
		Haul haul = HAULS.get(player.getUUID());
		AABB around = player.getBoundingBox().inflate(CALM_RANGE);
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, around, m -> m.isAlive() && spares(m, player))) {
			if (Comrades.target(mob) == player || mob.getTarget() == player) {
				Comrades.stand(mob);
			}
			if (mob.getBrain().hasMemoryValue(MemoryModuleType.ANGRY_AT)
				&& mob.getBrain().getMemory(MemoryModuleType.ANGRY_AT).filter(player.getUUID()::equals).isPresent()) {
				mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
			}
			if (mob instanceof NeutralMob neutral && neutral.isAngryAt(player, player.level())) {
				neutral.stopBeingAngry();
			}
			if (mob.getLastHurtByMob() == player) {
				mob.setLastHurtByMob(null);
			}
			if (mob.getTarget() == null && !mob.getNavigation().isDone() && (scold == null || scold.captor != mob)
				&& (haul == null || haul.captor != mob) && !CaptiveOutings.busy(mob) && !FeignSick.busy(mob)) {
				BlockPos to = mob.getNavigation().getTargetPos();
				if (to != null && to.closerToCenterThan(player.position(), CROWD)) {
					mob.getNavigation().stop();
				}
			}
		}
	}

	/**
	 * A doomed captive: the captor who means to kill them comes for them (Powers' executions take one fighting them). If
	 * that one is gone (dead, or nowhere about), nobody else holds it against them.
	 */
	private static void hunted(ServerPlayer player) {
		String by = player.getAttached(DOOMED_BY);
		Entity found = null;
		try {
			found = by == null ? null : player.level().getEntity(UUID.fromString(by));
		} catch (IllegalArgumentException e) {
			// (not a UUID: forgotten below)
		}
		if (!(found instanceof Mob killer) || !killer.isAlive() || killer.distanceToSqr(player) > CALM_RANGE * CALM_RANGE) {
			player.removeAttached(DOOMED_BY);
			return;
		}
		if (killer.getTarget() != player && !Downed.isDowned(killer)) {
			killer.setTarget(player);
		}
	}

	/**
	 * A captive lying down: after {@link #HAUL_DELAY} a captor hauls them up (not while out cold from a slap: they come round
	 * by themselves). A doomed one is kept as the target of the captor who means to kill them, for an execution; if that one
	 * is gone, nobody else holds it against them.
	 */
	private static void beaten(ServerPlayer player) {
		UUID id = player.getUUID();
		if (!player.isAlive() || !Downed.isDowned(player)) {
			DOWN_SINCE.remove(id);
			Haul haul = HAULS.remove(id);
			if (haul != null) {
				haul.captor.setShiftKeyDown(false);
			}
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		int camp = StoryHard.shackleCamp(player);
		if (doomed(player)) {
			// (lying there for the one who means to kill them: Powers' executions)
			return;
		}
		if (SLAPPED.getOrDefault(id, Long.MIN_VALUE) > now) {
			return;
		}
		long since = DOWN_SINCE.computeIfAbsent(id, k -> now);
		if (now - since < HAUL_DELAY || player.isPassenger() || PowersCompat.isCarried(player) || player.entityTags().contains(Downed.REVIVE_TAG)) {
			return;
		}
		Haul haul = HAULS.get(id);
		if (haul != null && !canHaul(haul.captor, player, camp)) {
			haul.captor.setShiftKeyDown(false);
			HAULS.remove(id);
			haul = null;
		}
		if (haul == null) {
			if (now % CALM_EVERY != 0L) {
				return;
			}
			Mob nearest = nearest(player, HAUL_RANGE, m -> canHaul(m, player, camp) && HAULS.values().stream().noneMatch(h -> h.captor == m));
			if (nearest == null) {
				return;
			}
			haul = new Haul(nearest);
			HAULS.put(id, haul);
		}
		if (haul(level, player, haul)) {
			HAULS.remove(id);
			DOWN_SINCE.remove(id);
		}
	}

	/** The nearest mob within {@code range} of {@code player} that {@code which} allows, or null. */
	private static @org.jspecify.annotations.Nullable Mob nearest(ServerPlayer player, double range, java.util.function.Predicate<Mob> which) {
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(range), which)) {
			double d = m.distanceToSqr(player);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	/** {@code m} may come and haul captive {@code player} up: one of their captors, on its feet, fighting nobody, near enough. */
	private static boolean canHaul(Mob m, ServerPlayer player, int camp) {
		return m.isAlive() && !m.isNoAi() && !m.isBaby() && !m.isPassenger() && !Downed.isDowned(m) && m.getTarget() == null
			&& m.level() == player.level() && m.distanceToSqr(player) < HAUL_RANGE * HAUL_RANGE * 1.5 && captor(m, camp);
	}

	/** The captor walks over, stoops and drags them to their feet. True once they're up (Powers raises them on the tag). */
	private static boolean haul(ServerLevel level, ServerPlayer player, Haul haul) {
		Mob captor = haul.captor;
		if (captor.distanceToSqr(player) > HAUL_REACH * HAUL_REACH) {
			captor.setShiftKeyDown(false);
			if (player.tickCount % 10 == 0) {
				captor.getNavigation().moveTo(player, 1.0);
			}
			return false;
		}
		captor.getNavigation().stop();
		captor.getLookControl().setLookAt(player.getX(), player.getY() + 0.2, player.getZ());
		captor.setShiftKeyDown(true);
		if (++haul.ticks % 25 == 0) {
			captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
		if (haul.ticks < HAUL_TICKS) {
			return false;
		}
		captor.setShiftKeyDown(false);
		// (Andy, 2026-11-19: "they should resusitate you, using dirty rags if you're lucky and bind you")
		// ((Andy, 2026-12-08) to their own standard: Powers' TakenCare, else the old dirty rags)
		if (!CaptiveCare.dressBy(player, CaptiveCare.campKeeper(level.getServer(), StoryHard.shackleCamp(player)))) {
			PowersCompat.tendCaptive(player);
		}
		player.addTag(Downed.REVIVE_TAG);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.hauled").withStyle(ChatFormatting.GRAY));
		return true;
	}
}
