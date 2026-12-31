package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Accusations;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "you should also be able to hail other prisoners and chat with them, right now you can only plead,
 * and offer to break them out."
 * <p>
 * A captive in chains ({@link Captives#bound}) can be hailed like anyone else ({@link Hails}): the friendly, funny and mean
 * acts, answered the way someone chained in a camp would. To one who is free they beg to be got out; to a fellow captive
 * (a player in a camp's chains, {@link StoryHard#shackled}) they talk low, and a fourth topic, <b>Plot</b>
 * ({@link Hails.Topic#PRISON}), opens:
 * <ul>
 * <li><b>When do they look away?</b> What they've seen of the camp's day ({@link CaptorRounds}): whether a round is on
 * now, coming soon, or a while off, or that by night they doze. They nod toward where the camp gathers.</li>
 * <li><b>How do I get loose?</b> A tip each time, for how you're held: a rope frays at anything sharp, a chain gives to a
 * rock, the stake can be worked at bare-handed ({@link CaptiveHands}), flint turns up in the gravel, the shackle slips
 * while the camp is off.</li>
 * <li><b>Make a scene for me</b>: one who trusts you enough (by their temperament, {@link #plotting}; trust comes from the
 * kindness you've shown them) wails and rattles their chain, and the camp's folk nearby go to shout them down ({@link CaptorRounds#stir}), their backs to you.
 * They won't do it again for a while ({@link #STIR_GAP}), and it costs them some of that trust.</li>
 * <li><b>Teach me their words</b> (only while you don't speak their tongue): they point and name things, slowly, and you
 * pick up {@link #TEACH_POINTS} of it ({@link Languages#learn}), once every {@link #TEACH_GAP}.</li>
 * </ul>
 * Andy (2026-12-03): "Not all the villagers are willing to work with you either, it should depend on temperament how they
 * respond to plots". Each of the three plots (when, how, a scene) is weighed by the captive's temperament
 * ({@link Temperaments}, {@link #plotting}): the kindhearted and the brave tell you what they know at once and the brave
 * and hotheaded will make a scene for a word; the suspicious and the proud want to know you first, the dutiful and the
 * devout would rather keep their heads down, the greedy ask what's in it for them, the gloomy see no use in it, the timid
 * won't breathe a word with a captor looking ({@link CaptiveConduct#watched}), and the spiteful barely ever. Worse: a
 * greedy or spiteful one who has no time for you calls out to the camp that you're plotting ({@link #inform}), and that is
 * acting up ({@link CaptiveConduct#actUp}). Each says no in their own way.
 * <p>
 * Everything they say is in their tongue ({@link Speech#sayTo}): without it you get words you don't know, and only their
 * nod toward the gathering place or the gravel. A stir needs words to plan, so without a shared tongue they only shrug;
 * the words they teach are said plainly. A gagged one only mumbles. Plain right click on a captive while you're in chains
 * yourself brings no rescue card (you can't free anyone from a chain): they hush you and turn to talk low.
 * <p>
 * Andy's answers on fellow captives (2026-12-03):
 * <ul>
 * <li>The trust each one has in you is kept with them ({@link #TRUSTED}), so a plan made over several days lasts.</li>
 * <li><b>Here, take this</b> ({@link Hails.Act#GIVE}): they take the food in your hand (one) or the coins (up to
 * {@link #GIFT_MILLI}'s worth). The greedy count it {@link #GIFT_GREEDY} trust a gift, which answers their "what's in it for
 * me"; anyone else takes it as a kind word (a point, once a day); the spiteful take it and give nothing back.</li>
 * <li><b>Got anything sharp?</b> ({@link Hails.Act#ASK_PASS}): a captive scrapes at the dirt as you do, and now and then turns
 * up a rock or flint ({@link #FOUND}, likelier the longer they've been held), which no search finds on them. One who trusts
 * you as much as they'd need to tell you what they know tosses it to land at your feet when no captor's looking at you. A
 * captor who sees the toss deals with you for it (acting up, "passed"), and they're gagged for a day.</li>
 * <li>Two players in the same camp's chains: one who sneaks and drops what they hold tosses it to the other
 * ({@link #tossed}); seen, it's acting up.</li>
 * <li><b>They come with you</b>: you get loose, and as you pass, those who trust you as much as they'd need to tell you
 * what they know whisper to be taken along ({@link #gotLoose}); a soured greedy or spiteful one yells to the camp that
 * you're loose instead (it misses you, and hunts). With the camp about ({@link #about}), a captive's chain is worked loose
 * by holding use on them ({@link #work}): {@link #WORK_POINTS} a few seconds bare-handed, quicker with a rock, flint or
 * blade (the keeper's key opens it at once, {@link CampNights#unlock}). It clanks as it gives, and a light sleeper within
 * {@link #CLANK_RANGE} may wake. Freed so, they follow you home as any rescue does, and run when you run; the camp's people
 * who see them chase them, and one caught is chained again (taken back unseen) and trusts you less ({@link #chased}).
 * One who got out of the chains with you is a friend for life ({@link #TOGETHER}): more hearts and reputation at home
 * ({@link Captives}), and caught with you again they help without being asked (always willing, and pass you what they
 * find unasked).</li>
 * <li><b>A breakout together</b> ({@link Hails.Act#TOGETHER_SCENE}, {@link Hails.Act#TOGETHER_RUN}): one who trusts you as
 * much as they'd need to make a scene agrees, for tonight only (it's off at dawn), to a scene or a run, as you ask. The
 * signal is your own chain coming off, or <b>Now!</b> ({@link Hails.Act#NOW}), heard within {@link #SIGNAL_RANGE}; either
 * of two players held at the camp can give it. A scene: they all wail and rattle at once, for {@link #SCENE_TICKS}. A
 * run: their chains give (they've been at them since), and they run with you; the camp chases whoever it sees. Ask a
 * soured greedy or spiteful one and they tell the camp: that night its watch is doubled ({@link CampNights#alert}) and
 * everyone held there is searched, which finds what the runners were working with. A timid one who agreed may lose their
 * nerve ({@link #NERVE}).</li>
 * </ul>
 */
public final class PrisonTalk {
	/** Lines for each of their answers. */
	static final int LINES = 3;
	/** Trust (per captive, per player, in memory): the most, and what a slight takes off it. */
	static final int TRUST_MOST = 5, MEAN_COST = 2;
	/** A captive who has told the camp on someone won't again (to anyone) for this long (ticks); and they call it this loud (blocks). */
	static final long INFORM_GAP = 20L * 60 * 5;
	static final double INFORM_RANGE = 16.0;
	/** Never calls out to the camp, whatever you've done. */
	private static final int NEVER = Integer.MIN_VALUE;
	/** A stir again from the same captive only after this long (ticks); their wail comes this long after they agree. */
	static final long STIR_GAP = 20L * 60 * 5;
	static final int STIR_DELAY = 50;
	/** A lesson: how much of the tongue (points), and how long (ticks) before the same captive will give another. */
	static final int TEACH_POINTS = 4;
	static final long TEACH_GAP = 20L * 90;
	/** A round this soon (ticks) is "any moment". */
	static final long SOON = 20L * 60;
	/** Gravel is looked for this near the shackle (blocks across, and up or down). */
	static final int GRAVEL_REACH = 8, GRAVEL_RISE = 2;
	/** A chained player brought this near a captive in chains (blocks) is spoken to low, at most this often (ticks). */
	static final double NEAR = 8.0;
	static final long NEAR_GAP = 20L * 60;
	/** A gift: coins up to this worth (milli: five silver pennies); what one is worth in trust to the greedy. */
	static final long GIFT_MILLI = 2500L;
	static final int GIFT_GREEDY = 2;
	/** How often (ticks) a captive in chains may turn something up, and the chance each time, and again for each day held, up to this many days. */
	static final long FIND_EVERY = 1200L;
	static final float FIND_CHANCE = 0.015F;
	static final int FIND_DAYS = 4;
	/** Of what they turn up, the share that is flint (the rest a rock). */
	static final float FIND_FLINT = 0.35F;
	/** A toss: how far (blocks) it carries, ticks in the air, how soon after they agree, and how long they wait for the camp to look away. */
	static final double TOSS_REACH = 12.0;
	static final int TOSS_TICKS = 12;
	static final long TOSS_DELAY = 30L, TOSS_WAIT = 20L * 30;
	/** A captive seen passing things is gagged this long after (ticks), for this long. */
	static final long SEEN_GAG_AFTER = 200L, SEEN_GAG = 24000L;
	/** Loose, you're whispered to by captives this near (blocks), for this long after (ticks). */
	static final double WHISPER_RANGE = 5.0;
	static final long LOOSE_TICKS = 24000L;
	/** Working a captive's chain loose: points it takes (one a use, bare-handed), a tool's points a use, how long a let-go is forgiven (ticks). */
	static final float WORK_POINTS = 30.0F, WORK_TOOL = 1.5F;
	static final long WORK_GAP = 10L;
	/** How far the clank of a chain giving carries to the camp's sleepers (blocks). */
	static final double CLANK_RANGE = 8.0;
	/** A camp is a captive's if its middle is this near (blocks); it's about if any of its people are this near them (blocks). */
	static final double CAMP_NEAR = 40.0, ABOUT = 32.0;
	/** The camp's people chase a freed captive they see this near (blocks), at this pace; this close, they've caught them. */
	static final double CHASE_SIGHT = 24.0, CAUGHT = 1.6;
	static final double CHASE_SPEED = 1.15;
	/** Out of a camp with you, they keep up at this pace when you run; caught, their trust in you falls this much. */
	static final float FLEE_PACE = 1.1F;
	static final int CAUGHT_TRUST = 2;
	/** A freed captive is chased for this long after they got out (ticks). */
	static final long CHASED_FOR = 24000L;
	/** A breakout's signal is heard this far (blocks); a scene of them all goes on this long (ticks); the chance a timid one loses their nerve. */
	static final double SIGNAL_RANGE = 16.0;
	static final int SCENE_TICKS = CaptorRounds.STIR_TICKS * 2;
	static final float NERVE = 0.5F;

	/** On a captive freed with their camp about: the camp, which chases them. Saved. */
	static final AttachmentType<Integer> FLED = AttachmentRegistry.create(JaymosKingdoms.id("prison_fled"), builder -> builder.persistent(Codec.INT));
	/** On a captive: the players (UUIDs) they got out of a camp's chains with, friends for life. Saved. */
	static final AttachmentType<List<String>> TOGETHER = AttachmentRegistry.create(JaymosKingdoms.id("prison_together"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/** On a captive caught again: the camp's middle, where they're taken back to once nobody's near to see. Saved. */
	static final AttachmentType<BlockPos> RETURN = AttachmentRegistry.create(JaymosKingdoms.id("prison_return"), builder -> builder.persistent(BlockPos.CODEC));

	/** On a captive in chains: the trust they have in each player (by UUID). Saved. */
	static final AttachmentType<Map<String, Integer>> TRUSTED = AttachmentRegistry.create(JaymosKingdoms.id("prison_trust"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On a captive in chains: the rock or flint they've turned up and kept hidden. Saved. */
	static final AttachmentType<ItemStack> FOUND = AttachmentRegistry.create(JaymosKingdoms.id("prison_found"),
		builder -> builder.persistent(ItemStack.CODEC));
	/** On a captive in chains gagged for passing things: until when (game time). Saved. */
	static final AttachmentType<Long> GAGGED_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("prison_gagged_until"),
		builder -> builder.persistent(Codec.LONG));

	/** Captive → player → the day they last took a gift from them as a kindness. */
	private static final Map<UUID, Map<UUID, Long>> GIFTED = new HashMap<>();
	/** Tosses agreed: waiting for the camp to look away. */
	private static final List<Toss> TOSSES = new ArrayList<>();
	/** Captives seen passing things, to be gagged a little after. */
	private static final List<Pending> GAGS = new ArrayList<>();
	/** Captive → player → the last act and when (the same kindness again straight off adds nothing). */
	private static final Map<UUID, Map<UUID, long[]>> LAST = new HashMap<>();
	/** Captive → player → the day a kindness was last worth a heart. */
	private static final Map<UUID, Map<UUID, Long>> HEARTED = new HashMap<>();
	/** Captive → when they last raised a stir; captive → player → when they last taught them. */
	private static final Map<UUID, Long> STIRRED = new HashMap<>();
	private static final Map<UUID, Map<UUID, Long>> TAUGHT = new HashMap<>();
	/** Captive → player → how many tips on getting loose they've given (each ask, the next). */
	private static final Map<UUID, Map<UUID, Integer>> TIPS = new HashMap<>();
	/** Captive → when they last spoke low to a chained player near them. */
	private static final Map<UUID, Long> HUSHED = new HashMap<>();
	/** Stirs agreed and about to start. */
	private static final List<Pending> PENDING = new ArrayList<>();

	private record Pending(Villager captive, int camp, long at) {
	}

	private record Toss(Villager captive, UUID player, long from, long until) {
	}

	/** A player just loose from {@code camp}'s chains at {@code at}, till {@code until}; the captives who've whispered to them. */
	private record Escape(int camp, BlockPos at, long until, Set<UUID> heard) {
	}

	/** A chain being worked loose: whose, how far along, when last. */
	private static final class Work {
		final Villager captive;
		float points;
		long last;

		Work(Villager captive, long last) {
			this.captive = captive;
			this.last = last;
		}
	}

	/** A breakout agreed: by whom, at which camp, a run (else a scene), till when. */
	private record Plan(UUID player, int camp, boolean run, long until) {
	}

	/** Player → their escape, fresh. */
	private static final Map<UUID, Escape> ESCAPES = new HashMap<>();
	/** Player → the chain they're working at. */
	private static final Map<UUID, Work> WORKING = new HashMap<>();
	/** Captive → the breakout they've agreed to. */
	private static final Map<Villager, Plan> PLANS = new HashMap<>();
	/** Camp → until when its breakout plans are spoiled (told on, searched). */
	private static final Map<Integer, Long> SPOILED = new HashMap<>();

	private PrisonTalk() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PrisonTalk::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			GIFTED.clear();
			ESCAPES.clear();
			WORKING.clear();
			PLANS.clear();
			SPOILED.clear();
			TOSSES.clear();
			GAGS.clear();
			LAST.clear();
			HEARTED.clear();
			STIRRED.clear();
			TAUGHT.clear();
			TIPS.clear();
			HUSHED.clear();
			PENDING.clear();
			INFORMED.clear();
		});
	}

	// ---- what can be said -----------------------------------------------------------------------------------------------

	/** What {@code player} can say to {@code captive}, in chains ({@link Hails.Act#bit}s). */
	static long acts(ServerPlayer player, Mob captive) {
		long give = StoryHard.shackled(player) && giveable(player.getMainHandItem()) ? Hails.Act.GIVE.bit() : 0;
		if (Gags.gagged(captive)) {
			// (gagged, they can still take something from your hand)
			return Hails.Act.GREET.bit() | Hails.Act.WAVE.bit() | Hails.Act.ENCOURAGE.bit() | give;
		}
		if (Gags.gagged(player)) {
			// ((Andy, 2026-12-03) gagged for talking, CaptiveConduct: a wave or a gesture, nothing said)
			return Hails.Act.WAVE.bit() | Hails.Act.RUDE_GESTURE.bit();
		}
		long acts = Hails.FRIENDLY | Hails.FUNNY | Hails.MEAN;
		if (planned(heldAt(player), player.level().getGameTime())) {
			// (a breakout agreed at your camp: the signal, chained or loose)
			acts |= Hails.Act.NOW.bit();
		}
		if (StoryHard.shackled(player)) {
			acts |= Hails.Act.TOGETHER_SCENE.bit() | Hails.Act.TOGETHER_RUN.bit();
			acts |= Hails.Act.ASK_WATCH.bit() | Hails.Act.ASK_WAY.bit() | Hails.Act.STIR.bit() | Hails.Act.ASK_PASS.bit() | give;
			Languages.Tongue t = Languages.of(captive);
			if (t != null && !Languages.speaks(player, t)) {
				acts |= Hails.Act.TEACH.bit();
			}
		}
		return acts;
	}

	// ---- their answers ------------------------------------------------------------------------------------------------

	/** {@code captive}, in chains, answers {@code act} from {@code player}. */
	static void answer(ServerLevel level, ServerPlayer player, Mob captive, Hails.Act act) {
		if (!(captive instanceof Villager v)) {
			return;
		}
		Captives.face(v, player);
		RandomSource random = level.getRandom();
		if (act == Hails.Act.GIVE) {
			give(level, player, v, random);
			return;
		}
		if (act == Hails.Act.NOW) {
			// (gagged or not, they hear it)
			signal(player);
			return;
		}
		if (act == Hails.Act.GREET && !StoryHard.shackled(player) && Captives.bound(v)) {
			// (Andy 2026-12-18: "right clicking or greeting a prisoner should start the talk") greeted by one who's free, they
			// greet you back and their talk opens (a gagged one's on pulling the gag out)
			greetedFree(level, player, v, random);
			return;
		}
		if (Gags.gagged(v)) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.gagged"), Speech.WHITE);
			return;
		}
		boolean fellow = StoryHard.shackled(player);
		switch (act) {
			case ASK_WATCH -> {
				if (willing(level, player, v, false, random)) {
					watch(level, player, v, random);
				}
			}
			case ASK_WAY -> {
				if (willing(level, player, v, false, random)) {
					way(level, player, v, random);
				}
			}
			case ASK_PASS -> {
				if (willing(level, player, v, false, random)) {
					pass(level, player, v, random);
				}
			}
			case TOGETHER_SCENE -> plan(level, player, v, false, random);
			case TOGETHER_RUN -> plan(level, player, v, true, random);
			case STIR -> stir(level, player, v, random);
			case TEACH -> teach(level, player, v, random);
			case ANTAGONIZE, MOCK, RUDE_GESTURE, LAUGH -> {
				trust(v, player, -MEAN_COST);
				say(level, player, v, "mean." + random.nextInt(LINES), Speech.YELLOW);
			}
			default -> kindness(level, player, v, act, fellow, random);
		}
	}

	/** A greeting, a wave, a compliment, thanks, encouragement, a joke or a tease. */
	private static void kindness(ServerLevel level, ServerPlayer player, Villager v, Hails.Act act, boolean fellow, RandomSource random) {
		long now = level.getGameTime();
		long[] last = LAST.computeIfAbsent(v.getUUID(), k -> new HashMap<>()).computeIfAbsent(player.getUUID(), k -> new long[] {-1L, 0L});
		boolean again = last[0] == act.ordinal() && now - last[1] < Hails.AGAIN_TICKS;
		last[0] = act.ordinal();
		last[1] = now;
		if (again) {
			say(level, player, v, "again." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		Temperaments.Temperament t = Temperaments.of(v);
		int liking = switch (act) {
			case GREET -> 1;
			case COMPLIMENT -> Hails.easing(t, 0.0F) > 0.0F ? 1 : 0;
			default -> Hails.liking(act, t);
		};
		if (trust(v, player, 0) < 0 && liking > 0) {
			// (one who's been mocked warms slowly)
			liking = 0;
		}
		String group = switch (act) {
			case GREET -> "greet";
			case JOKE, TEASE -> "laugh";
			default -> "cheer";
		};
		if (!fellow) {
			// one who's free: whatever you say, they beg to be got out
			say(level, player, v, liking > 0 ? "plea." + random.nextInt(LINES) : group + ".flat." + random.nextInt(LINES), Speech.YELLOW);
		} else {
			say(level, player, v, group + (liking > 0 ? ".warm." : ".flat.") + random.nextInt(LINES), Speech.WHITE);
		}
		if (liking > 0) {
			trust(v, player, 1);
			heart(level, player, v);
		} else if (liking < 0) {
			trust(v, player, -1);
		}
	}

	/**
	 * Greeted by {@code player}, who is free: they greet you back by their temperament (warm, wary or bitter, and bitter to
	 * one who's mocked them), then ask you to take them home, all in the talk box ({@link Captives#talk}). The greeting wins
	 * their trust as any kind word does.
	 */
	private static void greetedFree(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		if (Gags.gagged(v)) {
			Captives.talk(level, player, v);
			return;
		}
		long now = level.getGameTime();
		long[] last = LAST.computeIfAbsent(v.getUUID(), k -> new HashMap<>()).computeIfAbsent(player.getUUID(), k -> new long[] {-1L, 0L});
		boolean again = last[0] == Hails.Act.GREET.ordinal() && now - last[1] < Hails.AGAIN_TICKS;
		last[0] = Hails.Act.GREET.ordinal();
		last[1] = now;
		boolean mocked = trust(v, player, 0) < 0;
		String how = mocked ? "bitter" : switch (Temperaments.of(v)) {
			case KINDHEARTED, CHEERFUL, DEVOUT, BRAVE -> "warm";
			case HOTHEADED, SPITEFUL, GLOOMY -> "bitter";
			case null, default -> "wary";
		};
		if (!again && !mocked) {
			trust(v, player, 1);
			heart(level, player, v);
		}
		Captives.talk(level, player, v, Component.translatable("hail.jaymoskingdoms.prison.free." + how + "." + random.nextInt(LINES)));
	}

	/** When do they look away? What the captive has seen of the camp's day. */
	private static void watch(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		int camp = StoryHard.shackleCamp(player);
		long now = level.getGameTime();
		long until = CaptorRounds.untilNext(camp, now);
		String key;
		if (CaptorRounds.open(player)) {
			key = "watch.now";
		} else if (level.isDarkOutside()) {
			key = "watch.night";
		} else if (until >= 0L && until <= SOON) {
			key = "watch.soon";
		} else {
			key = "watch.later";
		}
		say(level, player, v, key + "." + random.nextInt(LINES), Speech.WHITE);
		if (CaptorRounds.watch(camp) != null && CaptorRounds.open(player)) {
			// (and who's been left to watch)
			PENDING_WORDS.add(new Words(v, player.getUUID(), "watch.guard." + random.nextInt(LINES), now + 40L));
		}
		// a nod toward where they gather (or the middle of the camp): the one thing that needs no words
		Vec3 spot = CaptorRounds.spot(camp);
		if (spot == null) {
			Faction f = Factions.get(level.getServer(), camp);
			spot = f == null ? null : Vec3.atCenterOf(f.seat());
		}
		if (spot != null) {
			nod(v, spot);
		}
	}

	/** How do I get loose? The next tip of those that fit how {@code player} is held. */
	private static void way(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		Shackles.Tether tether = player.getAttached(Shackles.TETHER);
		StoryHard.Shackle shackle = player.getAttached(StoryHard.SHACKLE);
		BlockPos gravel = shackle == null ? null : gravel(level, shackle.at());
		List<String> tips = new ArrayList<>();
		if (tether != null) {
			tips.add(tether.rope() ? "way.rope" : "way.chain");
			tips.add("way.stake");
		}
		tips.add(gravel != null ? "way.gravel" : "way.dig");
		tips.add("way.slip");
		Map<UUID, Integer> given = TIPS.computeIfAbsent(v.getUUID(), k -> new HashMap<>());
		int n = given.getOrDefault(player.getUUID(), 0);
		given.put(player.getUUID(), n + 1);
		String tip = tips.get(n % tips.size());
		say(level, player, v, tip + "." + random.nextInt(LINES), Speech.WHITE);
		if (tip.equals("way.gravel") && gravel != null) {
			nod(v, Vec3.atCenterOf(gravel));
		} else if (tip.equals("way.stake") && tether != null) {
			nod(v, Vec3.atCenterOf(tether.stake()));
		}
	}

	/** Make a scene for me: they wail and rattle their chain, if they trust you and understand what you're asking. */
	private static void stir(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		if (!Languages.understands(player, v)) {
			// (a plan needs words: they don't follow)
			Languages.shrug(player, v);
			return;
		}
		long now = level.getGameTime();
		Long last = STIRRED.get(v.getUUID());
		if (last != null && now - last < STIR_GAP) {
			say(level, player, v, "stir.again." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		if (!willing(level, player, v, true, random)) {
			return;
		}
		STIRRED.put(v.getUUID(), now);
		trust(v, player, -1);
		say(level, player, v, "stir.yes." + random.nextInt(LINES), Speech.WHITE);
		PENDING.add(new Pending(v, StoryHard.shackleCamp(player), now + STIR_DELAY));
	}

	/** The two words each teaching line shows ({@code hail.jaymoskingdoms.prison.teach.<n>}), in English. */
	static final String[][] TEACH_WORDS = {{"fire", "chain"}, {"eat", "sleep"}, {"quiet", "you"}};

	/** Teach me their words: a few of them, slowly, pointed at. */
	private static void teach(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		Languages.Tongue t = Languages.of(v);
		if (t == null || Languages.speaks(player, t)) {
			return;
		}
		long now = level.getGameTime();
		Map<UUID, Long> taught = TAUGHT.computeIfAbsent(v.getUUID(), k -> new HashMap<>());
		Long last = taught.get(player.getUUID());
		if (last != null && now - last < TEACH_GAP) {
			Speech.sayPlainly(level, v, player, Component.translatable("hail.jaymoskingdoms.prison.teach.tired." + random.nextInt(LINES)), Speech.YELLOW);
			return;
		}
		taught.put(player.getUUID(), now);
		// (pointed at and mimed, so you follow it before you speak a word of the tongue; and (Andy 2026-12-18) the very words
		// you'll hear them say, TongueWords#foreign)
		int lesson = random.nextInt(LINES);
		String[] words = TEACH_WORDS[lesson % TEACH_WORDS.length];
		Speech.sayPlainly(level, v, player, Component.translatable("hail.jaymoskingdoms.prison.teach." + lesson,
			TongueWords.foreign(t, words[0]), TongueWords.foreign(t, words[1])), Speech.WHITE);
		Languages.learn(player, t, TEACH_POINTS);
		trust(v, player, 1);
	}

	/** A heart (MCA) from {@code v} for {@code player}, the first kindness each day. */
	private static void heart(ServerLevel level, ServerPlayer player, Villager v) {
		long day = Deeds.today(level.getServer());
		Map<UUID, Long> hearted = HEARTED.computeIfAbsent(v.getUUID(), k -> new HashMap<>());
		if (!Long.valueOf(day).equals(hearted.get(player.getUUID()))) {
			hearted.put(player.getUUID(), day);
			McaCompat.hearts(v, player, 1);
		}
	}

	/** {@code stack} is something a fellow captive would take as a gift: food, or coins. */
	static boolean giveable(ItemStack stack) {
		return !stack.isEmpty() && (stack.has(DataComponents.FOOD) || Currencies.isMoney(stack));
	}

	/** Here, take this: the food or coins in {@code player}'s hand, and what it buys with {@code v}. */
	private static void give(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		ItemStack hand = player.getMainHandItem();
		if (!StoryHard.shackled(player) || !giveable(hand)) {
			return;
		}
		boolean food = hand.has(DataComponents.FOOD);
		ItemStack given;
		if (food) {
			given = hand.split(1);
		} else {
			Currency c = Currency.byItem(hand.getItem());
			int n = c == null ? 1 : (int)Math.max(1L, Math.min(hand.getCount(), GIFT_MILLI / c.base));
			given = hand.split(n);
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (food) {
			// (eaten there and then, before anyone sees)
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
		} else {
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.2F);
			ItemStack left = v.getInventory().addItem(given);
			if (!left.isEmpty()) {
				v.spawnAtLocation(level, left);
			}
		}
		boolean gagged = Gags.gagged(v);
		Temperaments.Temperament t = Temperaments.of(v);
		String key;
		if (t == Temperaments.Temperament.SPITEFUL) {
			// (they take it, and you get nothing for it)
			key = "give.spite";
		} else if (t == Temperaments.Temperament.GREEDY) {
			// (that answers "what's in it for me")
			trust(v, player, GIFT_GREEDY);
			heart(level, player, v);
			key = "give.greedy";
		} else {
			// (anyone else: a kind word's worth, once a day)
			long day = Deeds.today(level.getServer());
			Map<UUID, Long> gifted = GIFTED.computeIfAbsent(v.getUUID(), k -> new HashMap<>());
			if (!Long.valueOf(day).equals(gifted.get(player.getUUID()))) {
				gifted.put(player.getUUID(), day);
				trust(v, player, 1);
				heart(level, player, v);
			}
			key = "give.thanks";
		}
		if (gagged) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.gagged"), Speech.WHITE);
		} else {
			say(level, player, v, key + "." + random.nextInt(LINES), Speech.WHITE);
		}
	}

	/** Got anything sharp? If they've turned something up, they toss it to you when the camp isn't looking. */
	private static void pass(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		ItemStack found = v.getAttached(FOUND);
		if (found == null || found.isEmpty()) {
			say(level, player, v, "pass.none." + random.nextInt(LINES), Speech.WHITE);
			return;
		}
		for (Toss t : TOSSES) {
			if (t.captive == v) {
				say(level, player, v, "again." + random.nextInt(LINES), Speech.YELLOW);
				return;
			}
		}
		long now = level.getGameTime();
		boolean watched = CaptiveConduct.watched(player);
		say(level, player, v, (watched ? "pass.wait." : "pass.yes.") + random.nextInt(LINES), Speech.WHITE);
		TOSSES.add(new Toss(v, player.getUUID(), now + TOSS_DELAY, now + TOSS_WAIT));
	}

	/** {@code v} tosses what they found to {@code player}'s feet. A captor who sees it deals with {@code player}, and gags {@code v} after. */
	private static void toss(ServerLevel level, ServerPlayer player, Villager v) {
		ItemStack found = v.getAttached(FOUND);
		v.removeAttached(FOUND);
		if (found == null || found.isEmpty()) {
			return;
		}
		Vec3 from = v.getEyePosition().add(0.0, -0.3, 0.0);
		ItemEntity item = new ItemEntity(level, from.x, from.y, from.z, found);
		item.setPickUpDelay(10);
		lob(item, from, player.position(), TOSS_TICKS);
		level.addFreshEntity(item);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.3F, 0.7F);
		Mob seen = CaptiveConduct.seenBy(player, v);
		if (seen != null) {
			CaptiveConduct.actUpTo(player, "passed", seen);
			GAGS.add(new Pending(v, StoryHard.shackleCamp(player), level.getGameTime() + SEEN_GAG_AFTER));
		}
	}

	/**
	 * Two players in the same camp's chains: {@code player} sneaked and dropped {@code item}, so it's tossed to the nearest
	 * other ({@code ServerPlayer#drop}). Seen, it's acting up, for whichever of them a captor sees.
	 */
	public static void tossed(ServerPlayer player, ItemEntity item) {
		int camp = StoryHard.shackleCamp(player);
		if (camp < 0 || !StoryHard.shackled(player)) {
			return;
		}
		ServerPlayer to = null;
		double best = TOSS_REACH * TOSS_REACH;
		for (ServerPlayer other : player.level().players()) {
			double d = other.distanceToSqr(player);
			if (other != player && other.isAlive() && !other.isSpectator() && d < best && StoryHard.shackled(other) && StoryHard.shackleCamp(other) == camp) {
				best = d;
				to = other;
			}
		}
		if (to == null) {
			return;
		}
		lob(item, item.position(), to.position(), TOSS_TICKS);
		if (CaptiveConduct.watched(player)) {
			CaptiveConduct.actUp(player, "passed");
			CaptiveConduct.actUp(to, "passed");
		}
	}

	/** Sets {@code item} moving from {@code from} so it comes down at {@code to} in about {@code ticks} (an item's own gravity and drag). */
	static void lob(Entity item, Vec3 from, Vec3 to, int ticks) {
		double carry = (1.0 - Math.pow(0.98, ticks)) / 0.02;
		// (straight up is linear in the throw: where it is after the ticks thrown flat, and thrown up at 1)
		double flat = fall(0.0, ticks), up = fall(1.0, ticks);
		double vy = (to.y + 0.1 - from.y - flat) / (up - flat);
		item.setDeltaMovement((to.x - from.x) / carry, vy, (to.z - from.z) / carry);
	}

	private static double fall(double vy, int ticks) {
		double y = 0.0;
		for (int i = 0; i < ticks; i++) {
			vy -= 0.04;
			y += vy;
			vy *= 0.98;
		}
		return y;
	}

	/**
	 * A captive in chains, now and then ({@link Captives}' thinking): they turn something up in the dirt by them, likelier
	 * the longer they've been held; and a day's gag for passing things comes off.
	 */
	static void scratch(ServerLevel level, Villager v, long since, long now) {
		Long until = v.getAttached(GAGGED_UNTIL);
		if (until != null && now >= until) {
			v.removeAttached(GAGGED_UNTIL);
			v.removeAttached(Gags.GAGGED);
		}
		BlockPos back = v.getAttached(RETURN);
		if (back != null && level.getNearestPlayer(v, 48.0) == null && Loaded.made(level, back.getX() - 10, back.getZ() - 10, back.getX() + 10, back.getZ() + 10)) {
			// (caught and led back to the camp, out of anyone's sight)
			v.removeAttached(RETURN);
			RandomSource random = level.getRandom();
			BlockPos spot = Construction.standable(level, back.offset(Mth.nextInt(random, -6, 6), 0, Mth.nextInt(random, -6, 6)), 4);
			v.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
		}
		if (v.hasAttached(FOUND)) {
			// (a friend for life in the same chains as you: what they find is yours, unasked)
			helpUnasked(level, v, now);
			return;
		}
		if ((now + v.getId() * 20L) % FIND_EVERY != 0L) {
			return;
		}
		RandomSource random = level.getRandom();
		long days = Math.max(0L, now - since) / 24000L;
		if (random.nextFloat() < FIND_CHANCE * (1 + Math.min(days, FIND_DAYS))) {
			v.setAttached(FOUND, new ItemStack(random.nextFloat() < FIND_FLINT ? Items.FLINT : CaptiveHands.rock()));
		}
	}

	// ---- they come with you --------------------------------------------------------------------------------------------

	/** {@code player} is loose from camp {@code camp}'s chains at {@code at}: the captives near will whisper, and it's a breakout's signal. */
	static void gotLoose(ServerPlayer player, int camp, BlockPos at) {
		ESCAPES.put(player.getUUID(), new Escape(camp, at, player.level().getGameTime() + LOOSE_TICKS, new HashSet<>()));
		signal(player);
	}

	/** Those loose: captives in chains they pass beg to come (or yell to the camp). */
	private static void escapes(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Escape>> it = ESCAPES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Escape> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Escape esc = e.getValue();
			if (now >= esc.until() || player != null && (StoryHard.shackled(player) || player.distanceToSqr(Vec3.atCenterOf(esc.at())) > 96.0 * 96.0)) {
				it.remove();
				continue;
			}
			if (player == null || !player.isAlive() || player.isSpectator()) {
				continue;
			}
			ServerLevel level = player.level();
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WHISPER_RANGE), Captives::bound)) {
				if (Gags.gagged(v) || !esc.heard().add(v.getUUID())) {
					continue;
				}
				Plotting p = plotting(Temperaments.of(v));
				int trust = trust(v, player, 0);
				RandomSource random = level.getRandom();
				if (together(v, player) || trust >= p.share()) {
					Captives.face(v, player);
					say(level, player, v, "come.beg." + random.nextInt(LINES), Speech.WHITE);
				} else if (trust <= p.informs() && now - INFORMED.getOrDefault(v.getUUID(), Long.MIN_VALUE / 2) >= INFORM_GAP) {
					// (a soured greedy or spiteful one: they yell that you're loose, and the camp misses you)
					INFORMED.put(v.getUUID(), now);
					Speech.say(level, v, Component.translatable("hail.jaymoskingdoms.prison.come.yell." + random.nextInt(LINES)), Speech.RED, INFORM_RANGE);
					StoryHard.missed(player);
				}
			}
		}
	}

	/** The camp {@code at} lies in (a camp's middle within {@link #CAMP_NEAR}), or -1. */
	static int campOf(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		int best = -1;
		double bestD = CAMP_NEAR * CAMP_NEAR;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			if (f.fallen()) {
				continue;
			}
			Camps.CampData data = Camps.data(server, f.id());
			BlockPos center = data != null ? data.center() : f.seat();
			double d = center.distSqr(at);
			if (d < bestD) {
				bestD = d;
				best = f.id();
			}
		}
		return best;
	}

	/** Camp {@code camp}'s people are about {@code at}: one of them alive and on their feet (awake or asleep) this near. */
	static boolean about(ServerLevel level, Vec3 at, int camp) {
		return camp >= 0 && !level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at, at).inflate(ABOUT),
			m -> m.isAlive() && !m.isNoAi() && !Downed.isDowned(m) && !Captives.bound(m) && CaptiveConduct.captor(m, camp)).isEmpty();
	}

	/**
	 * {@code player}, free, uses their hand on {@code v} in chains: with the camp about, they work the chain loose (held use,
	 * quicker with a rock or blade), and it clanks as it gives. False if the camp isn't about (the rescue card as ever).
	 */
	static boolean work(ServerLevel level, ServerPlayer player, Villager v) {
		ItemStack held = player.getMainHandItem();
		if (Gags.RAG != null && held.is(Gags.RAG) && !Gags.gagged(v)) {
			return false;
		}
		int camp = campOf(level, v.blockPosition());
		if (!about(level, v.position(), camp)) {
			return false;
		}
		long now = level.getGameTime();
		Work w = WORKING.get(player.getUUID());
		if (w == null || w.captive != v || now - w.last > WORK_GAP) {
			w = new Work(v, now);
			WORKING.put(player.getUUID(), w);
			Captives.face(v, player);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive.working").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		w.last = now;
		boolean tool = Shackles.rock(held) || Shackles.cutter(held) || Shackles.saw(held);
		w.points += tool ? WORK_TOOL : 1.0F;
		if ((int)w.points % 4 == 0) {
			player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 0.5F, 0.8F);
		}
		if (w.points < WORK_POINTS) {
			return true;
		}
		WORKING.remove(player.getUUID());
		// (it gives with a clank: a light sleeper near may wake)
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 0.8F, 1.0F);
		CampNights.noise(level, v.position(), CLANK_RANGE);
		Captives.free(level, player, v);
		if (!Gags.gagged(v)) {
			say(level, player, v, "come.free." + level.getRandom().nextInt(LINES), Speech.WHITE);
		}
		return true;
	}

	/**
	 * Kitchen's interact key still held on {@code v} after its press (Andy, 2026-12-21: "Keep holding" said, and holding X did
	 * nothing): the chain {@code player} is already working at goes on, as a held right-click's does. Nothing new starts here.
	 */
	static boolean keepWorking(ServerPlayer player, Villager v) {
		Work w = WORKING.get(player.getUUID());
		ServerLevel level = player.level();
		if (w == null || w.captive != v || level.getGameTime() - w.last > WORK_GAP || StoryHard.shackled(player)) {
			return false;
		}
		return work(level, player, v);
	}

	/** {@code captive} was just freed by {@code player}: with their camp about it'll chase them; out of its chains together, friends for life. */
	static void freed(ServerLevel level, ServerPlayer player, Villager captive) {
		PLANS.remove(captive);
		int camp = campOf(level, captive.blockPosition());
		if (!about(level, captive.position(), camp)) {
			return;
		}
		captive.setAttached(FLED, camp);
		Escape esc = ESCAPES.get(player.getUUID());
		if (esc != null && esc.camp() == camp || StoryHard.shackleCamp(player) == camp) {
			List<String> with = new ArrayList<>(captive.getAttachedOrElse(TOGETHER, List.of()));
			if (!with.contains(player.getStringUUID())) {
				with.add(player.getStringUUID());
				captive.setAttached(TOGETHER, with);
			}
		}
	}

	/** {@code v} got out of a camp's chains with {@code player}: friends for life. */
	public static boolean together(Villager v, ServerPlayer player) {
		return v.getAttachedOrElse(TOGETHER, List.of()).contains(player.getStringUUID());
	}

	/** How fast {@code v}, following {@code rescuer}, walks: out of a camp with them, they run when they run. */
	static float pace(Villager v, ServerPlayer rescuer, float walk) {
		return v.hasAttached(FLED) && rescuer.isSprinting() ? FLEE_PACE : walk;
	}

	/**
	 * {@code v}, freed with their camp about, following their rescuer: the camp's people who see them come after them, and
	 * one who reaches them puts them back in chains. True if they were caught.
	 */
	static boolean chased(ServerLevel level, Villager v, Captives.Captive c, long now) {
		Integer camp = v.getAttached(FLED);
		if (camp == null) {
			return false;
		}
		if (now - c.since() > CHASED_FOR) {
			v.removeAttached(FLED);
			return false;
		}
		Mob nearest = null;
		double best = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(CHASE_SIGHT), m -> m.isAlive() && !m.isNoAi() && !Downed.isDowned(m)
			&& !m.isSleeping() && !CampNights.asleep(m) && !Captives.bound(m) && m.getTarget() == null && CaptiveConduct.captor(m, camp) && m.hasLineOfSight(v))) {
			double d = m.distanceToSqr(v);
			m.getNavigation().moveTo(v, CHASE_SPEED);
			if (d < best) {
				best = d;
				nearest = m;
			}
		}
		if (nearest == null || best > CAUGHT * CAUGHT) {
			return false;
		}
		// caught: back in chains, and taken back to the camp once nobody's about to see
		nearest.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		caught(level, v, c, camp);
		return true;
	}

	/**
	 * (Andy, 2026-12-03) {@code player} was caught by camp {@code camp}'s trackers ({@link CampChase}): whoever got out with them
	 * and is still at their side, within {@link #CHASE_SIGHT}, is chained again too.
	 */
	static void caughtWith(ServerLevel level, ServerPlayer player, int camp) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CHASE_SIGHT),
			x -> x.isAlive() && Captives.rescuedBy(x, player))) {
			Captives.Captive c = v.getAttached(Captives.CAPTIVE);
			if (c != null) {
				caught(level, v, c, camp);
			}
		}
	}

	/** {@code v}, freed from camp {@code camp}, is caught: back in chains, and taken back to the camp once nobody's about to see. */
	private static void caught(ServerLevel level, Villager v, Captives.Captive c, int camp) {
		Speech.say(level, v, Component.translatable("hail.jaymoskingdoms.prison.come.caught." + level.getRandom().nextInt(LINES)), Speech.YELLOW, INFORM_RANGE);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.0F, 0.9F);
		Captives.rechain(level, v);
		v.removeAttached(FLED);
		Faction f = Factions.get(level.getServer(), camp);
		Camps.CampData data = Camps.data(level.getServer(), camp);
		if (data != null || f != null) {
			v.setAttached(RETURN, data != null ? data.center() : f.seat());
		}
		if (c.rescuer().isPresent()) {
			ServerPlayer rescuer = level.getServer().getPlayerList().getPlayer(c.rescuer().get());
			trust(v, c.rescuer().get().toString(), -CAUGHT_TRUST);
			if (rescuer != null) {
				Post.report(rescuer.getUUID(), Component.translatable("tidings.jaymoskingdoms.captive.caught", v.getDisplayName()));
			}
		}
	}

	/**
	 * {@code v}, out of a camp's chains on a breakout's signal, while {@code rescuer} is still held there (Now! given from the
	 * chain): they don't wait about, they run off away from the camp. True if they did.
	 */
	static boolean runOff(ServerLevel level, Villager v, ServerPlayer rescuer) {
		Integer camp = v.getAttached(FLED);
		if (camp == null || !StoryHard.shackled(rescuer)) {
			return false;
		}
		Faction f = Factions.get(level.getServer(), camp);
		Camps.CampData data = Camps.data(level.getServer(), camp);
		BlockPos center = data != null ? data.center() : f != null ? f.seat() : rescuer.blockPosition();
		Vec3 away = v.position().subtract(Vec3.atCenterOf(center)).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 0.01) {
			away = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 to = v.position().add(away.normalize().scale(16.0));
		net.minecraft.world.entity.ai.behavior.BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(to), FLEE_PACE, 1);
		return true;
	}

	/** {@code v} holds something they found: to a friend for life in chains near them, it's tossed unasked. */
	private static void helpUnasked(ServerLevel level, Villager v, long now) {
		List<String> with = v.getAttachedOrElse(TOGETHER, List.of());
		if (with.isEmpty() || Gags.gagged(v)) {
			return;
		}
		for (Toss t : TOSSES) {
			if (t.captive == v) {
				return;
			}
		}
		for (String id : with) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(UUID.fromString(id));
			if (p != null && p.level() == level && StoryHard.shackled(p) && p.distanceTo(v) <= TOSS_REACH) {
				say(level, p, v, "pass.wait." + level.getRandom().nextInt(LINES), Speech.WHITE);
				TOSSES.add(new Toss(v, p.getUUID(), now + TOSS_DELAY, now + TOSS_WAIT));
				return;
			}
		}
	}

	// ---- a breakout together ------------------------------------------------------------------------------------------

	/** Tonight, together? {@code v} agrees to a breakout ({@code run}, or a scene) if they trust you enough to make a scene. */
	private static void plan(ServerLevel level, ServerPlayer player, Villager v, boolean run, RandomSource random) {
		if (!Languages.understands(player, v)) {
			// (a plan needs words: they don't follow)
			Languages.shrug(player, v);
			return;
		}
		if (PLANS.containsKey(v)) {
			say(level, player, v, "plan.again." + random.nextInt(LINES), Speech.YELLOW);
			return;
		}
		long now = level.getGameTime();
		int camp = StoryHard.shackleCamp(player);
		if (!willing(level, player, v, true, random)) {
			Long told = INFORMED.get(v.getUUID());
			if (told != null && told == now) {
				// (told on: the camp knows something's planned)
				spoil(level, player, camp, now);
			}
			return;
		}
		PLANS.put(v, new Plan(player.getUUID(), camp, run, now + Accusations.untilDawn(level.getOverworldClockTime())));
		say(level, player, v, "plan.yes." + (run ? "run." : "scene.") + random.nextInt(LINES), Speech.WHITE);
	}

	/** A breakout at camp {@code camp} is told on: the watch is doubled tonight, and everyone held there is searched. */
	private static void spoil(ServerLevel level, ServerPlayer teller, int camp, long now) {
		if (camp < 0) {
			return;
		}
		long until = now + Accusations.untilDawn(level.getOverworldClockTime());
		SPOILED.put(camp, until);
		CampNights.alert(camp, until);
		Faction f = Factions.get(level.getServer(), camp);
		Camps.CampData data = Camps.data(level.getServer(), camp);
		BlockPos center = data != null ? data.center() : f != null ? f.seat() : teller.blockPosition();
		// (the captives in chains: what they were working at their chains with is found)
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(center).inflate(CAMP_NEAR), Captives::bound)) {
			v.removeAttached(FOUND);
		}
		for (ServerPlayer p : level.players()) {
			if (p != teller && StoryHard.shackled(p) && StoryHard.shackleCamp(p) == camp) {
				Mob searcher = CaptiveConduct.watcher(p);
				if (searcher == null) {
					searcher = level.getNearestEntity(Mob.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().ignoreLineOfSight(),
						p, p.getX(), p.getY(), p.getZ(), p.getBoundingBox().inflate(ABOUT));
				}
				if (searcher != null && CaptiveConduct.captor(searcher, camp)) {
					CampNights.patDown(level, searcher, p);
				}
			}
		}
	}

	/** The camp whose chains hold {@code player}, or that they're freshly loose from; or -1. */
	static int heldAt(ServerPlayer player) {
		int camp = StoryHard.shackleCamp(player);
		if (camp >= 0) {
			return camp;
		}
		Escape esc = ESCAPES.get(player.getUUID());
		return esc == null ? -1 : esc.camp();
	}

	/** A breakout agreed at camp {@code camp}, still on. */
	private static boolean planned(int camp, long now) {
		if (camp < 0) {
			return false;
		}
		for (Plan p : PLANS.values()) {
			if (p.camp() == camp && now < p.until()) {
				return true;
			}
		}
		return false;
	}

	/** The signal, from {@code player} (their chain off, or Now!): every breakout agreed at their camp, near enough to hear, goes. */
	static void signal(ServerPlayer player) {
		int camp = heldAt(player);
		if (camp < 0 || PLANS.isEmpty()) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		boolean spoiled = SPOILED.containsKey(camp);
		boolean ran = false;
		for (Map.Entry<Villager, Plan> e : new ArrayList<>(PLANS.entrySet())) {
			Villager v = e.getKey();
			Plan plan = e.getValue();
			if (plan.camp() != camp || now >= plan.until() || v.level() != level || v.distanceTo(player) > SIGNAL_RANGE) {
				continue;
			}
			PLANS.remove(v);
			if (!v.isAlive() || !Captives.bound(v)) {
				continue;
			}
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(plan.player());
			ServerPlayer with = owner != null && owner.level() == level ? owner : player;
			if (Temperaments.of(v) == Temperaments.Temperament.TIMID && random.nextFloat() < NERVE) {
				// (they lose their nerve, and stay put)
				say(level, with, v, "plan.nerve." + random.nextInt(LINES), Speech.YELLOW);
				continue;
			}
			if (!plan.run()) {
				CaptorRounds.stir(level, v, camp, SCENE_TICKS);
				continue;
			}
			if (spoiled) {
				// (the search found what they'd been working at the chain with: it holds)
				say(level, with, v, "plan.found." + random.nextInt(LINES), Speech.YELLOW);
				continue;
			}
			// their chain gives (they've been at it since), and they run with you
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.0F, 1.1F);
			Captives.free(level, with, v);
			say(level, with, v, "plan.run." + random.nextInt(LINES), Speech.WHITE);
			ran = true;
		}
		if (ran) {
			CampNights.noise(level, player.position(), true);
		}
	}

	// ---- temperament ----------------------------------------------------------------------------------------------------

	/**
	 * How a temperament takes to plotting: the trust it takes before they'll tell you what they know ({@code share}: when
	 * the camp looks away, how to get loose) and before they'll make a scene ({@code stir}); at or below what trust they
	 * tell the camp on you instead ({@code informs}, or {@link #NEVER}); whether a captor looking on shuts them up
	 * ({@code scared}); and how they say no ({@code no}: a {@code plot.} line group, or null for the plain one).
	 */
	record Plotting(int share, int stir, int informs, boolean scared, @Nullable String no) {
	}

	static Plotting plotting(Temperaments.@Nullable Temperament t) {
		if (t == null) {
			return new Plotting(-1, 2, NEVER, false, null);
		}
		return switch (t) {
			case KINDHEARTED -> new Plotting(-TRUST_MOST, 1, NEVER, false, null);
			case CHEERFUL -> new Plotting(-2, 2, NEVER, false, null);
			case BRAVE -> new Plotting(-2, 0, NEVER, false, null);
			case HOTHEADED -> new Plotting(0, 0, NEVER, false, null);
			case DEVOUT -> new Plotting(-1, 3, NEVER, false, "rules");
			case DUTIFUL -> new Plotting(0, 4, NEVER, false, "rules");
			case PROUD -> new Plotting(1, 3, NEVER, false, "wary");
			case SUSPICIOUS -> new Plotting(2, 3, NEVER, false, "wary");
			case GREEDY -> new Plotting(1, 3, -1, false, "price");
			case TIMID -> new Plotting(0, 4, NEVER, true, "scared");
			case GLOOMY -> new Plotting(1, 4, NEVER, false, "hopeless");
			case SPITEFUL -> new Plotting(2, TRUST_MOST, -1, false, "spite");
		};
	}

	/**
	 * Whether {@code v} goes along with {@code player}'s plot (a scene if {@code stir}, else what they know). If not they
	 * say why, as their temperament has it; or, sour enough on {@code player}, they tell the camp.
	 */
	private static boolean willing(ServerLevel level, ServerPlayer player, Villager v, boolean stir, RandomSource random) {
		if (together(v, player)) {
			// (one who got out of a camp's chains with you before: they help without being asked twice)
			return true;
		}
		Plotting p = plotting(Temperaments.of(v));
		int trust = trust(v, player, 0);
		if (trust <= p.informs() && inform(level, player, v, random)) {
			return false;
		}
		if (p.scared() && CaptiveConduct.watched(player)) {
			say(level, player, v, "plot.scared." + random.nextInt(LINES), Speech.YELLOW);
			return false;
		}
		if (trust < (stir ? p.stir() : p.share())) {
			say(level, player, v, (p.no() != null ? "plot." + p.no() : stir ? "stir.no" : "plot.wary") + "." + random.nextInt(LINES), Speech.YELLOW);
			return false;
		}
		return true;
	}

	/**
	 * {@code v} calls out to the camp that {@code player} is plotting: if a captor is near enough to hear and they haven't
	 * lately. It's said aloud, for everyone near, and the camp takes it as acting up.
	 */
	private static boolean inform(ServerLevel level, ServerPlayer player, Villager v, RandomSource random) {
		long now = level.getGameTime();
		Long last = INFORMED.get(v.getUUID());
		if (last != null && now - last < INFORM_GAP) {
			return false;
		}
		int camp = StoryHard.shackleCamp(player);
		boolean heard = !level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(INFORM_RANGE),
			m -> m.isAlive() && CaptiveConduct.captor(m, camp) && !CaptorRounds.away(m)).isEmpty();
		if (!heard) {
			return false;
		}
		INFORMED.put(v.getUUID(), now);
		Speech.say(level, v, Component.translatable("hail.jaymoskingdoms.prison.plot.inform." + random.nextInt(LINES)), Speech.RED, INFORM_RANGE);
		CaptiveConduct.actUp(player, "informed");
		return true;
	}

	/** Captive → the game time they last told the camp on someone. */
	private static final Map<UUID, Long> INFORMED = new HashMap<>();

	// ---- a chained player near or at them ------------------------------------------------------------------------------

	/** A plain or sneaking right click on {@code v} from {@code player}, in chains themselves: no rescue card, they hush you. */
	static void clicked(ServerLevel level, ServerPlayer player, Villager v) {
		Captives.face(v, player);
		if (Gags.gagged(v)) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.gagged"), Speech.WHITE);
			return;
		}
		HUSHED.put(v.getUUID(), level.getGameTime());
		say(level, player, v, "hush." + level.getRandom().nextInt(LINES), Speech.WHITE);
	}

	/**
	 * Instead of begging a chained player ({@link Captives}' cry for help) to free them: now and then, a word low, one
	 * captive to another. True if {@code player} is a fellow captive (whether or not they spoke).
	 */
	static boolean near(ServerLevel level, Villager v, ServerPlayer player, long now) {
		if (!StoryHard.shackled(player)) {
			return false;
		}
		Long last = HUSHED.get(v.getUUID());
		if (Gags.gagged(v) || v.distanceTo(player) > NEAR || last != null && now - last < NEAR_GAP) {
			return true;
		}
		HUSHED.put(v.getUUID(), now);
		Captives.face(v, player);
		say(level, player, v, "near." + level.getRandom().nextInt(LINES), Speech.WHITE);
		return true;
	}

	// ---- bits ---------------------------------------------------------------------------------------------------------

	/** Words that follow a beat after an answer. */
	private record Words(Villager v, UUID player, String key, long at) {
	}

	private static final List<Words> PENDING_WORDS = new ArrayList<>();

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Pending> it = PENDING.iterator(); it.hasNext();) {
			Pending p = it.next();
			if (now < p.at) {
				continue;
			}
			it.remove();
			if (p.captive.isAlive() && Captives.bound(p.captive) && p.captive.level() instanceof ServerLevel there) {
				CaptorRounds.stir(there, p.captive, p.camp);
			}
		}
		if (now % 10L == 0L) {
			escapes(server, now);
		}
		PLANS.entrySet().removeIf(e -> now >= e.getValue().until() || !e.getKey().isAlive() || !Captives.bound(e.getKey()));
		SPOILED.values().removeIf(t -> now >= t);
		WORKING.values().removeIf(w -> now - w.last > WORK_GAP * 4);
		for (Iterator<Toss> it = TOSSES.iterator(); it.hasNext();) {
			Toss t = it.next();
			if (now < t.from) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(t.player);
			if (player == null || !StoryHard.shackled(player) || !t.captive.isAlive() || !Captives.bound(t.captive) || t.captive.level() != player.level()
				|| t.captive.distanceTo(player) > TOSS_REACH) {
				it.remove();
				continue;
			}
			if (CaptiveConduct.watched(player)) {
				// (they wait for the camp to look away from you; not forever)
				if (now >= t.until) {
					it.remove();
					say(player.level(), player, t.captive, "pass.later." + player.level().getRandom().nextInt(LINES), Speech.YELLOW);
				}
				continue;
			}
			it.remove();
			toss(player.level(), player, t.captive);
		}
		for (Iterator<Pending> it = GAGS.iterator(); it.hasNext();) {
			Pending p = it.next();
			if (now < p.at) {
				continue;
			}
			it.remove();
			if (p.captive.isAlive() && Captives.bound(p.captive)) {
				Gags.gag(p.captive);
				p.captive.setAttached(GAGGED_UNTIL, now + SEEN_GAG);
			}
		}
		for (Iterator<Words> it = PENDING_WORDS.iterator(); it.hasNext();) {
			Words w = it.next();
			if (now < w.at) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(w.player);
			if (player != null && w.v.isAlive() && w.v.level() == player.level()) {
				say(player.level(), player, w.v, w.key, Speech.WHITE);
				Mob guard = CaptorRounds.watch(StoryHard.shackleCamp(player));
				if (guard != null) {
					nod(w.v, guard.getEyePosition());
				}
			}
		}
	}

	/** {@code v}'s trust in {@code player}, moved by {@code by} (kept between -{@link #TRUST_MOST} and {@link #TRUST_MOST}). Saved on them. */
	static int trust(Villager v, ServerPlayer player, int by) {
		return trust(v, player.getStringUUID(), by);
	}

	/** As above, for the player whose UUID is {@code key}. */
	static int trust(Villager v, String key, int by) {
		Map<String, Integer> of = v.getAttachedOrElse(TRUSTED, Map.of());
		int was = of.getOrDefault(key, 0);
		int now = Mth.clamp(was + by, -TRUST_MOST, TRUST_MOST);
		if (now != was) {
			Map<String, Integer> next = new HashMap<>(of);
			if (now == 0) {
				next.remove(key);
			} else {
				next.put(key, now);
			}
			if (next.isEmpty()) {
				v.removeAttached(TRUSTED);
			} else {
				v.setAttached(TRUSTED, next);
			}
		}
		return now;
	}

	/** Gravel near {@code at} (on top, where it can be dug at), or null. */
	private static @Nullable BlockPos gravel(ServerLevel level, BlockPos at) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-GRAVEL_REACH, -GRAVEL_RISE - 1, -GRAVEL_REACH), at.offset(GRAVEL_REACH, GRAVEL_RISE, GRAVEL_REACH))) {
			if ((level.getBlockState(p).is(Blocks.GRAVEL) || level.getBlockState(p).is(BlockTags.SAND)) && level.getBlockState(p.above()).isAir()) {
				double d = p.distSqr(at);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}

	/** A nod and a look toward {@code at}: what a captive can say without words. */
	private static void nod(Villager v, Vec3 at) {
		double dx = at.x - v.getX(), dz = at.z - v.getZ();
		float yaw = (float)(Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		v.setYHeadRot(yaw);
		v.setYRot(yaw);
		if (v.level() instanceof ServerLevel level) {
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 0.4F, 1.0F);
		}
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String key, int color) {
		// (in their tongue: words a player who doesn't speak it doesn't know, Speech.sayTo)
		Speech.sayTo(level, v, player, Component.translatable("hail.jaymoskingdoms.prison." + key), color);
	}
}
