package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.training.LessonSteps;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-11-19, clip: "the npcs should stop moving and return their message from the separate cam. the convo ends
 * when it ends and only then do they resume their tasks") A talk with an MCA villager is a cutscene
 * ({@link com.jaymoskingdoms.client.DialogueCinematic}): from the moment their talk menu opens until the client says the
 * talk is over (their reply has been said and read, {@link DialogueCue.Done}), the villager stands where they are,
 * turned to you, and goes back to their work only after. MCA shuts its menu as soon as a chat, joke or story is picked,
 * which used to let them walk off mid-sentence; now the hold outlasts the menu for the reply.
 *
 * <p>As in every cutscene (standing ruling): the speaker stops to talk, and the player is held and can't be hurt while it
 * runs.
 *
 * <p>Andy (2026-11-27, clip): "conversations end prematurely it should go back to the wheel unless you end the
 * conversation, they get bored or refuse talking to you, or something outside influences it". After any talk action
 * (an answer on the wheel, a reply, a command from Ask of them...) MCA shuts its menu; once the villager's reply has been
 * said, the client asks for the talk again ({@link DialogueCue.Again}) and their menu opens back on the wheel, with no new
 * greeting ({@link #takeResumed}). The talk ends only when:
 * <ul>
 * <li>the player ends it: Esc, or "Take your leave" ({@link #GOODBYE}) on the wheel;</li>
 * <li>they get bored: each pick on the wheel spends their patience for this talk ({@link #patience}: hearts, mood and
 * nature, worked out once when the talk starts, so they keep one attitude all through it), a refused pick spends more,
 * and leaving them waiting on the wheel ({@link #IDLE_TICKS}) does it too. They say so, and won't start another talk
 * with you for a while ({@link #WORN_OUT_TICKS});</li>
 * <li>one of you says goodbye: any goodbye of yours on one of our talk screens ({@link #leaves}), or a line of theirs that's a parting
 * ({@link TalkEnds}); or, with the wheel back up after their answer, you leave it be a moment (Andy, 2026-12-31: "they should flow and end
 * organically", {@link DialogueCue.Speaker#SETTLED});</li>
 * <li>they refuse to talk to you: a grudge turns a chat down, they've talked enough today (MCA's fatigue), they turn
 * their back on you ({@link #refusedTalk}); or what you asked ends it by its nature (an audience, a duel: {@link #ends});</li>
 * <li>something outside breaks in: either of you hurt or set upon, a monster close or coming for either of you, fire on
 * either of you or a fire alarm, someone asleep, something they must see to ({@link TalkBusy#why}), distance, water, a
 * mount, falling out of play.</li>
 * </ul>
 *
 * <p>Andy (2026-12-03, clip): "the villager got distracted by a creeper, but the talk didnt end. it should end immediately
 * with their last message lingering in your fov as a bubble for a second after it is ended abruptly like this." A talk
 * broken off from outside ends at once ({@link DialogueCue.Speaker#BROKEN}): the box and the answers go, and the client
 * leaves their last words hanging in view a second. A fight is told by the brain's attack target too ({@link
 * Comrades#target}: what MCA's guards and villagers use, which {@code getTarget()} never showed). Our own talks (someone's
 * question, an illager's talk) are watched the same way from when the client opens them ({@link #watch}): the guard asking
 * a toll in Andy's clip cried out at a creeper and talked on, as nothing here knew that talk was on.
 */
public final class Conversations {
	/** "Take your leave": the wheel's goodbye, an MCA main answer handled by us ({@code McaDialogueMixin}). */
	public static final String GOODBYE = "jaymoskingdoms_goodbye";
	/** A talk with no word from the client in this long ends anyway (ticks): the longest reply shot, and some. */
	static final int REPLY_TICKS = 20 * 16;
	/** Farther apart than this (blocks), the talk is over. */
	static final double RANGE = 10.0;
	/** A menu opened and shut with nothing said in it ends the talk after this long (ticks: time for the menu to show). */
	static final int MENU_GRACE = 10;
	/**
	 * Patience: how many picks on the wheel a talk lasts, before hearts, mood and nature; hearts for one more (fewer below
	 * none), at most {@link #HEARTS_PATIENCE_MAX} more or {@link #HEARTS_PATIENCE_MIN} fewer; mood points for one more or
	 * fewer (MCA's mood runs -15 to 15); never fewer than {@link #PATIENCE_MIN}.
	 */
	static final int PATIENCE = 6, HEARTS_PER_PATIENCE = 20, HEARTS_PATIENCE_MIN = -2, HEARTS_PATIENCE_MAX = 5, MOOD_PER_PATIENCE = 5,
		PATIENCE_MIN = 2;
	/** What a refused pick costs on top of the pick itself. */
	static final int REFUSAL_COST = 1;
	/** Left waiting on the wheel this long with nothing picked (ticks), they lose interest. */
	static final int IDLE_TICKS = 20 * 45;
	/** Once they've had enough of you, they won't start another talk with you for this long (ticks). */
	static final int WORN_OUT_TICKS = 20 * 60;
	/** A talk set aside for Family Tree or one of our own talk screens keeps this long at most (ticks). */
	static final int ASIDE_TICKS = 20 * 60 * 5;
	/** A monster this close to the villager (blocks) breaks the talk off; or one this near that's after either of you. */
	static final double DANGER_CLOSE = 4.0, DANGER_RANGE = 10.0;
	/** How often the monster check runs (ticks). */
	static final int DANGER_EVERY = 10;
	/**
	 * A talk of ours ({@link #watch}) with no word from the client in this long is let go quietly (ticks): its screen is long
	 * shut.
	 */
	static final int WATCH_TICKS = 20 * 60 * 5;
	/** You've said goodbye: your words have this long on screen (ticks), and the talk is over ({@link #leaves}). */
	static final int LEAVING_TICKS = 40;
	/** A talk broken off is remembered this long (ticks), so the screen it shuts isn't taken for walking off ({@link #brokeOff}). */
	static final int BROKE_TICKS = 20 * 5;
	/** How many lines each way of ending has, per tone. */
	static final int BORED_LINES = 2, GOODBYE_LINES = 6;
	/**
	 * Andy (2026-12-15, his note on pick b2): "NPCs should end conversations their own way and more often too". From this many
	 * picks on, each time the talk comes back to the wheel there's this chance (times the picks past the first) that they
	 * excuse themselves for a reason of their own ({@link #excuse}); lines per reason and tone.
	 */
	static final int EXCUSE_FROM = 2, EXCUSE_LINES = 3;
	static final float EXCUSE_CHANCE = 0.1F;
	/** One "not now" line to a player every this many ticks while they've had enough of them. */
	static final int WORN_GAP = 40;
	/**
	 * Andy's pick c3 (2026-12-17, "THE TALK STILL ISNT FOCUSED and skips over the subject often"): for this long after a talk
	 * ends (ticks), the one you talked with says nothing else aloud ({@link #hushed}), as during it.
	 */
	static final int QUIET_TICKS = 20 * 5;

	private static final Identifier HOLD = JaymosKingdoms.id("talk_hold");

	/** How a talk is ending: their last word is said ({@code PARTED}), or still to say, bored of you ({@code BORED}). */
	enum End {
		PARTED, BORED
	}

	private static final class Talk {
		final Mob villager;
		final long started;
		long until;
		/** Something was said in it (a pick, a reply): the talk outlasts the menu for the reply. */
		boolean said;
		/** Picks on the wheel this talk lasts (worked out once, when it starts), the picks made, and the last one's time. */
		final int patience;
		int picks;
		long lastPick;
		// A change in trust has to last into another exchange before it changes how they speak.
		@Nullable Boolean cold;
		int changedAt = -1;
		/** Set once the talk is to end after the reply on screen; null while it goes on. */
		@Nullable End ending;
		/** The last thing they said was a parting ({@link TalkEnds#parting}): with that read, the talk is over. */
		boolean parted;
		/** You've said goodbye: when the talk ends (game time); 0 while it goes on ({@link #leaves}). */
		long leavesAt;
		/** Set aside for another screen (Family Tree, one of our talk screens); gone back to the wheel, menu not yet open. */
		boolean aside, resumed;
		/**
		 * A talk on one of our screens ({@link #watch}), not MCA's: only watched for something pulling them away. Nobody is
		 * held, no menu is waited on, and no blow is kept off you.
		 */
		final boolean watched;
		/**
		 * (watched talks) What already had them busy when it opened (a guard who came over about your crime is about it):
		 * only something else breaks it off.
		 */
		final TalkBusy.@Nullable Why busyAtStart;
		/** (watched talks) Who they were set on when it opened (you, for a guard come to arrest you). */
		final @Nullable LivingEntity targetAtStart;
		/**
		 * What they sat on when it opened (a chair, a bench, a cart; null: on their feet). Andy's pick f2 (2026-12-17): one
		 * sitting stays sat to talk; only getting on something new pulls them away.
		 */
		final net.minecraft.world.entity.@Nullable Entity seatAtStart;

		Talk(Mob villager, long started, int patience) {
			this(villager, started, patience, false, null, null);
		}

		Talk(Mob villager, long started, int patience, boolean watched, TalkBusy.@Nullable Why busyAtStart, @Nullable LivingEntity targetAtStart) {
			this.villager = villager;
			this.started = started;
			this.until = started + REPLY_TICKS;
			this.patience = patience;
			this.lastPick = started;
			this.watched = watched;
			this.busyAtStart = busyAtStart;
			this.targetAtStart = targetAtStart;
			this.seatAtStart = villager.getVehicle();
		}
	}

	/** A talk broken off from outside: with whom, and when ({@link #brokeOff}). */
	private record Broke(int villager, long at) {
	}

	/**
	 * What broke a talk off: what pulled them away ({@link CutTalks}; null when it's nothing they come back from: you
	 * walked apart, struck them, or one of you is gone), who or what did, and whether it was you set upon.
	 */
	private record Pull(CutTalks.@Nullable Cause cause, @Nullable Entity what, boolean you) {
	}

	/** Broken off by nothing they come back from. */
	private static final Pull APART = new Pull(null, null, false);

	/** Player → the one they're talking to. */
	private static final Map<UUID, Talk> TALKS = new HashMap<>();
	/** "villager/player" → the game time they'll talk to that player again, having had enough of them. */
	private static final Map<String, Long> WORN = new HashMap<>();
	/** player → the game time of their last "not now". */
	private static final Map<UUID, Long> WORN_SAID = new HashMap<>();
	/** player → their talk last broken off from outside. */
	private static final Map<UUID, Broke> BROKE = new HashMap<>();
	/** (c3) Someone whose talk just ended → the game time they may speak of other things again. */
	private static final Map<UUID, Long> QUIET = new HashMap<>();
	/** The menu is being opened again by {@link #again}, not by a click: a click's checks don't apply. */
	private static boolean reopening;

	private Conversations() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Conversations::tick);
		// (the player is out of harm's way while the cutscene runs)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return true;
			}
			Talk talk = TALKS.get(player.getUUID());
			if (talk == null) {
				return true;
			}
			if (source.getEntity() instanceof LivingEntity attacker && (attacker != talk.villager || talk.watched)) {
				// (Andy 2026-11-27: "something outside influences it") someone going for you breaks the talk off; this
				// blow is still kept off you, the cutscene being on when it came (a talk of ours only watched shields nobody)
				end(player, true, attacker == talk.villager ? APART : new Pull(attacker instanceof Enemy ? CutTalks.Cause.MONSTER
					: CutTalks.Cause.FIGHT, attacker, true));
			}
			return talk.watched;
		});
		// (Andy 2026-11-30: "you should not be able to strike until the window is closed") nothing of yours harms the one you talk to
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !(source.getEntity() instanceof ServerPlayer player)) {
				return true;
			}
			Talk talk = TALKS.get(player.getUUID());
			if (talk != null && talk.villager == entity) {
				// (Andy, 2026-12-02: Grigory "became invulnerable" mid-fight) a blow at the one you're talking to is the talk
				// over, and it lands: a talk left open (set aside, or its menu shut in a fight) never shields them from you
				// (your doing: nothing they come back over)
				end(player, true, APART);
			}
			return true;
		});
		// (the villager is hurt: they break off to see to it)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob mob && !TALKS.isEmpty()) {
				breakOff(mob, new Pull(CutTalks.Cause.HURT, source.getEntity(), false));
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> end(handler.player, false));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TALKS.clear();
			WORN.clear();
			WORN_SAID.clear();
			BROKE.clear();
			QUIET.clear();
		});
	}

	/**
	 * {@code player} is talking to {@code villager}: their menu opened, or ({@code said}) a line was said in it. Holds both
	 * till it's over.
	 */
	public static void begin(ServerPlayer player, Entity villager, boolean said) {
		if (!(villager instanceof Mob mob) || !mob.isAlive() || mob.level() != player.level()) {
			return;
		}
		// (Andy 2026-12-11) a talk with one of a people opens their start (RaisedPeoples)
		RaisedPeoples.meet(player, mob);
		LessonSteps.did(player, "talk.talk");
		long now = mob.level().getGameTime();
		Talk talk = TALKS.get(player.getUUID());
		if (talk != null && talk.villager == mob && !talk.watched) {
			talk.until = Math.max(talk.until, now + REPLY_TICKS);
			talk.said |= said;
			return;
		}
		if (talk != null && talk.watched && talk.villager == mob) {
			// (a talk of ours with them goes on as their own: it's held from here)
			TALKS.remove(player.getUUID());
		} else if (talk != null) {
			end(player, true);
		}
		for (Talk other : TALKS.values()) {
			if (other.villager == mob) {
				// (one talk at a time: they're already busy with someone)
				return;
			}
		}
		if (!said && Rulers.is(mob) && !mob.isBaby() && !Introductions.knows(player, mob)) {
			// (Andy, 2026-12-12: "can you make talk/ hail options that make you emote actually do the emote?") the plain right
			// click on a ruler you don't know reads "Bow" (Hails.talk): you bow as the ] wheel's Bow does, everyone seeing it,
			// and the ruler takes it as that bow (Hearing)
			PowersCompat.emote(player, PowersCompat.BOW_EMOTE);
		}
		Talk fresh = new Talk(mob, now, patience(player, mob));
		fresh.said = said;
		TALKS.put(player.getUUID(), fresh);
		hold(mob, true);
		hold(player, true);
		still(mob, player);
	}

	/**
	 * The client opened one of our talks on {@code villagerId} (someone's question, an illager's talk): it's watched from
	 * here till the client says it's over ({@link #done}), and ended at once if something pulls them away, as a talk with
	 * a villager is. Nothing is held for it.
	 */
	static void watch(ServerPlayer player, int villagerId) {
		if (!(player.level().getEntity(villagerId) instanceof Mob mob) || !mob.isAlive()) {
			return;
		}
		Talk talk = TALKS.get(player.getUUID());
		if (talk != null && talk.villager == mob) {
			// (already on: their villager talk, or this one again for the next question)
			return;
		}
		if (talk != null) {
			end(player, true);
		}
		TalkBusy.Why busy = mob instanceof PathfinderMob pm ? TalkBusy.why(pm, player) : null;
		TALKS.put(player.getUUID(), new Talk(mob, mob.level().getGameTime(), 0, true, busy, Comrades.target(mob)));
	}

	/**
	 * Whether {@code player}'s talk with {@code villagerId} was just broken off from outside (true once): its screen shutting
	 * is no walking off on them ({@code Approaches}).
	 */
	public static boolean brokeOff(ServerPlayer player, int villagerId) {
		Broke b = BROKE.get(player.getUUID());
		if (b == null || b.villager() != villagerId) {
			return false;
		}
		BROKE.remove(player.getUUID());
		long now = player.level().getGameTime();
		return now >= b.at() && now - b.at() <= BROKE_TICKS;
	}

	/**
	 * How many picks {@code mob}'s patience with {@code player} lasts this talk: {@link #PATIENCE}, more for hearts, a good
	 * mood and a warm nature, fewer for none, a low mood, a timid nature or one cold to you ({@link Replies#tone}).
	 */
	static int patience(ServerPlayer player, Mob mob) {
		int p = PATIENCE;
		if (mob instanceof Villager v) {
			p += Math.clamp(Math.floorDiv(McaCompat.heartsOf(v, player), HEARTS_PER_PATIENCE), HEARTS_PATIENCE_MIN, HEARTS_PATIENCE_MAX);
			p += McaCompat.mood(v) / MOOD_PER_PATIENCE;
		}
		p += switch (Replies.tone(player, mob)) {
			case "gentle" -> 1;
			case "timid", "cold" -> -1;
			default -> 0;
		};
		return Math.max(PATIENCE_MIN, p);
	}

	/** {@code player} picked something on {@code villager}'s wheel: it spends their patience. */
	static void picked(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		if (talk != null) {
			talk.parted = false;
			talk.picks++;
			talk.lastPick = villager.level().getGameTime();
			tire(talk);
		}
	}

	/**
	 * {@code villager} turned down {@code player}'s pick (MCA's dice, {@code McaRefusalMixin}): it costs more patience; and
	 * if it was that they've talked enough today ({@code tired}), the talk ends with that.
	 */
	public static void refused(ServerPlayer player, Entity villager, boolean tired) {
		Talk talk = of(player, villager);
		if (talk == null) {
			return;
		}
		if (tired) {
			talk.ending = End.PARTED;
			return;
		}
		talk.picks += REFUSAL_COST;
		tire(talk);
	}

	/** {@code villager} won't talk with {@code player} (a grudge, a back turned): what they said is their last word. */
	public static void refusedTalk(ServerPlayer player, Entity villager) {
		ends(player, villager);
	}

	/** {@code player} is in a talk with {@code villager} just now (the wheel's topics say {@link Hails} acts to them too). */
	public static boolean talking(ServerPlayer player, Entity villager) {
		return of(player, villager) != null;
	}

	/** Keep a single tone through a reply, including its follow-up lines. Reading never advances a change. */
	static boolean coldReply(ServerPlayer player, LivingEntity who, boolean cold) {
		Talk talk = of(player, who);
		if (talk == null) {
			return cold;
		}
		if (talk.cold == null || talk.cold == cold) {
			talk.cold = cold;
			talk.changedAt = -1;
		} else if (talk.changedAt < 0) {
			talk.changedAt = talk.picks;
		} else if (talk.picks > talk.changedAt) {
			talk.cold = cold;
			talk.changedAt = -1;
		}
		return talk.cold;
	}

	/** What {@code player} asked of {@code villager} ends the talk by its nature (an audience, a duel, a spar). */
	public static void ends(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		if (talk != null) {
			talk.ending = End.PARTED;
		}
	}

	/** {@code player}'s talk ends now, with no last word: the menu shuts and both are let go (the Elder's bite, given). */
	public static void close(ServerPlayer player) {
		end(player, true);
	}

	/** "Take your leave": {@code villager} bids {@code player} goodbye, and the talk ends after it. */
	public static void goodbye(ServerPlayer player, Entity villager) {
		// (a guard you keep walking off from tells you to speak plain instead: Quips)
		if (!Quips.leftTalk(player, villager)) {
			say(player, villager, "goodbye", GOODBYE_LINES);
		}
		ends(player, villager);
	}

	/**
	 * {@code player} said goodbye to {@code villager} on one of our talk screens ({@link TalkEnds#goodbye}): the whole talk ends once their
	 * words have had a moment, with no second goodbye on the first list (Andy, 2026-12-31).
	 */
	static void leaves(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		if (talk != null) {
			talk.ending = End.PARTED;
			talk.leavesAt = villager.level().getGameTime() + LEAVING_TICKS;
		}
	}

	/** {@code villager} said {@code words} to {@code player}: the last thing they say in a talk ends it, if it's a parting. */
	public static void heard(ServerPlayer player, Entity villager, Component words) {
		Talk talk = of(player, villager);
		if (talk != null) {
			talk.parted = TalkEnds.parting(words);
		}
	}

	/** Whether {@code player}'s talk with {@code villager} ends with what's on screen now (their goodbye, or yours). */
	static boolean ending(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		return talk != null && (talk.ending != null || talk.parted && !Menus.asking(player));
	}

	/** Whether {@code mob} came along with {@code player} (one following them, their partner in the Patrol): they've nowhere else to be. */
	private static boolean together(ServerPlayer player, Mob mob) {
		return mob instanceof Villager v && player.getUUID().equals(McaCompat.following(v)) || PowersCompat.zfighterWith(player, mob);
	}

	private static void tire(Talk talk) {
		if (talk.ending == null && talk.picks >= talk.patience) {
			talk.ending = End.BORED;
		}
	}

	/**
	 * {@code villager}'s line for {@code kind} (bored, idle, goodbye, worn) to {@code player}, in their tone; a gesture to
	 * one who doesn't share their tongue.
	 */
	private static void say(ServerPlayer player, Entity villager, String kind, int lines) {
		if (!(villager instanceof LivingEntity who) || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		if (!Languages.understands(player, who)) {
			Speech.sayPlainly(level, who, player, Component.translatable("talk_end.jaymoskingdoms.gesture." + kind), Speech.WHITE);
			return;
		}
		String key = "talk_end.jaymoskingdoms." + kind + "." + Replies.tone(player, who) + (lines > 1 ? "." + who.getRandom().nextInt(lines) : "");
		Component line = Component.translatable(key, Recollections.nameTo(player, who));
		if (kind.equals("worn")) {
			// (no talk is on: over their head)
			Speech.tell(level, who, player, line, Speech.WHITE);
		} else {
			McaCompat.talkSay(who, player, line);
		}
	}

	/**
	 * The client has shown {@code villagerId}'s reply to {@code player}'s last pick: the talk goes back to the wheel (their
	 * menu opens again), or, if it's ending, ends with their last word.
	 */
	static void again(ServerPlayer player, int villagerId) {
		Talk talk = TALKS.get(player.getUUID());
		if (talk == null || talk.villager.getId() != villagerId) {
			DialogueCue.end(player, villagerId);
			return;
		}
		Mob mob = talk.villager;
		long now = mob.level().getGameTime();
		talk.aside = false;
		talk.until = Math.max(talk.until, now + REPLY_TICKS);
		if (talk.ending == End.BORED) {
			// bored of you: they say so, and that's the end of it
			talk.ending = End.PARTED;
			WORN.put(mob.getUUID() + "/" + player.getUUID(), now + WORN_OUT_TICKS);
			say(player, mob, "bored", BORED_LINES);
			DialogueCue.last(player, mob);
			return;
		}
		if (ending(player, mob)) {
			// (what they were asked ends it, or they've said their goodbyes)
			end(player, true);
			return;
		}
		if (talk.picks >= EXCUSE_FROM && !TalkThreads.busy(mob) && !together(player, mob) && mob.getRandom().nextFloat() < EXCUSE_CHANCE * (talk.picks - 1)) {
			String why = excuse(mob);
			if (why != null) {
				// (Andy's note on b2) they end it their own way: what they have to get to, in their own words
				talk.ending = End.PARTED;
				say(player, mob, "excuse." + why, EXCUSE_LINES);
				DialogueCue.last(player, mob);
				return;
			}
		}
		talk.lastPick = now;
		if (McaCompat.interactingWith(mob, player)) {
			// (already back on it: Family Tree shut, the bow to a ruler done)
			return;
		}
		talk.resumed = true;
		reopening = true;
		try {
			if (!McaCompat.talkReopen(mob, player)) {
				talk.resumed = false;
				end(player, true);
			} else if (!Menus.asking(player)) {
				// (Andy, 2026-12-31) you've had your answer: the list is there if you want more, and the talk closes by itself if you don't
				DialogueCue.settled(player, mob);
			}
		} finally {
			reopening = false;
		}
	}

	/**
	 * Why {@code mob} would end the talk themselves now, from what's really so: work waiting in work hours, the hour late,
	 * hungry or thirsty, caught in the rain; else by their temper (the gloomy want to be alone, the rest have somewhere to be).
	 * Null for a child, who just runs off bored instead.
	 */
	static @Nullable String excuse(Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		long time = level.getOverworldClockTime() % 24000L;
		boolean working = !v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NONE)
			&& !v.getVillagerData().profession().is(net.minecraft.world.entity.npc.villager.VillagerProfession.NITWIT);
		Needs.Need need = Needs.pressing(v);
		if (need == Needs.Need.HUNGER) {
			return "hungry";
		}
		if (need == Needs.Need.THIRST) {
			return "thirsty";
		}
		if (level.isRaining() && level.isRainingAt(mob.blockPosition().above(2))) {
			return "weather";
		}
		if (time >= 12500L && time < 23000L) {
			return "late";
		}
		if (working && time >= 2000L && time < 9000L) {
			return "work";
		}
		return Temperaments.of(mob) == Temperaments.Temperament.GLOOMY ? "alone" : "errand";
	}

	/** The client set the talk with {@code villagerId} aside for another screen (Family Tree, one of our talk screens). */
	static void aside(ServerPlayer player, int villagerId) {
		Talk talk = TALKS.get(player.getUUID());
		if (talk != null && talk.villager.getId() == villagerId) {
			talk.aside = true;
			talk.until = talk.villager.level().getGameTime() + ASIDE_TICKS;
		}
	}

	/** Whether the talk menu is being opened again by {@link #again} (a click's checks don't apply). */
	public static boolean reopening() {
		return reopening;
	}

	/**
	 * Whether {@code player}'s talk with {@code villager} has just gone back to the wheel ({@link #again}): the talk goes
	 * on, so the menu opening shows the wheel and no new greeting. True once.
	 */
	public static boolean takeResumed(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		if (talk == null || !talk.resumed) {
			return false;
		}
		talk.resumed = false;
		return true;
	}

	/**
	 * Right click on {@code entity}: if they had enough of {@code player} a moment ago, they say "not now" (now and then:
	 * not on every click) and true is returned, so the menu stays shut.
	 */
	public static boolean wornOut(ServerPlayer player, Entity entity) {
		if (WORN.isEmpty()) {
			return false;
		}
		String pair = entity.getUUID() + "/" + player.getUUID();
		Long until = WORN.get(pair);
		if (until == null) {
			return false;
		}
		long now = entity.level().getGameTime();
		if (now >= until || until - now > WORN_OUT_TICKS) {
			WORN.remove(pair);
			return false;
		}
		Long said = WORN_SAID.get(player.getUUID());
		if (said == null || now < said || now - said >= WORN_GAP) {
			WORN_SAID.put(player.getUUID(), now);
			say(player, entity, "worn", 1);
		}
		return true;
	}

	private static @Nullable Talk of(ServerPlayer player, Entity villager) {
		Talk talk = TALKS.get(player.getUUID());
		return talk != null && talk.villager == villager ? talk : null;
	}

	/** The client says the talk with {@code villagerId} is over (the reply shot ended, or the menu was left). */
	static void done(ServerPlayer player, int villagerId) {
		Talk talk = TALKS.get(player.getUUID());
		if (talk != null && (villagerId < 0 || talk.villager.getId() == villagerId)) {
			end(player, false);
		}
	}

	private static void tick(MinecraftServer server) {
		if (TALKS.isEmpty()) {
			return;
		}
		boolean look = server.getTickCount() % DANGER_EVERY == 0;
		for (Iterator<Map.Entry<UUID, Talk>> it = TALKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Talk> e = it.next();
			Talk talk = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Mob mob = talk.villager;
			Pull pull = player == null ? APART : pulledAway(talk, player, look);
			boolean broken = pull != null;
			long now = mob.level().getGameTime();
			boolean over = broken || talk.leavesAt > 0L && now >= talk.leavesAt;
			if (talk.watched) {
				// (one of our talks: nothing held, no menu to wait on; let go quietly once it's long gone)
				if (!over && now - talk.started > WATCH_TICKS) {
					it.remove();
					continue;
				}
				if (over) {
					it.remove();
					release(player, mob, true, pull);
				} else if (player != null && Menus.askedBy(player, mob)) {
					// (Andy 2026-12-25, pick w1) their question waits on you: they stay to hear your answer, fright or not (a monster
					// close and in sight still breaks it off, above)
					still(mob, player);
				}
				continue;
			}
			if (!over && !talk.said && !talk.aside && now - talk.started > MENU_GRACE) {
				// (the menu left with nothing said in it: nothing to wait for)
				over = !inMenu(mob, player);
			}
			if (!over && now > talk.until) {
				// (still in their menu: the talk goes on as long as it's open)
				over = talk.aside || !inMenu(mob, player);
				if (!over) {
					talk.until = now + REPLY_TICKS;
				}
			}
			if (over) {
				it.remove();
				release(player, mob, true, pull);
				continue;
			}
			if (talk.ending == null && !talk.aside && now - talk.lastPick > IDLE_TICKS && inMenu(mob, player)) {
				// left waiting on the wheel: they lose interest, say so, and the talk ends with that
				talk.ending = End.PARTED;
				talk.until = now + REPLY_TICKS;
				WORN.put(mob.getUUID() + "/" + player.getUUID(), now + WORN_OUT_TICKS);
				say(player, mob, "idle", 1);
				McaCompat.talkClose(mob, player);
				DialogueCue.last(player, mob);
			}
			still(mob, player);
		}
	}

	/**
	 * Something outside pulls {@code talk}'s villager away from {@code player} (Andy 2026-11-27: "something outside
	 * influences it"): either of them gone, dead or out of play, too far apart; fire on either of them, a fire alarm, sleep;
	 * a fight (a goal's target or the brain's, a guard's cry to arms), something they must see to now ({@link TalkBusy#why}),
	 * a monster about ({@code look}: checked every {@link #DANGER_EVERY} ticks); for a villager's own talk, water or a mount.
	 * A talk of ours only breaks for what wasn't already so when it opened (a guard come over about your crime is set on you).
	 */
	private static @Nullable Pull pulledAway(Talk talk, ServerPlayer player, boolean look) {
		Mob mob = talk.villager;
		if (!player.isAlive() || !mob.isAlive() || mob.isRemoved() || mob.level() != player.level() || mob.distanceTo(player) > RANGE
			|| player.isSleeping()) {
			// (one of you gone, or walked apart: that's no cut; Andy's pick c10, walking off stays walking off)
			return APART;
		}
		if (PowersCompat.outOfPlay(player)) {
			return new Pull(CutTalks.Cause.OTHER, null, true);
		}
		if (PowersCompat.outOfPlay(mob)) {
			return new Pull(CutTalks.Cause.HURT, null, false);
		}
		if (mob.isOnFire() || player.isOnFire()) {
			return new Pull(CutTalks.Cause.FIRE, null, player.isOnFire());
		}
		if (mob.isSleeping()) {
			return new Pull(CutTalks.Cause.BEDTIME, null, false);
		}
		if (FireAlarm.alarmed(mob)) {
			return new Pull(CutTalks.Cause.ALARM, null, false);
		}
		if (!talk.watched && (mob.isPassenger() && mob.getVehicle() != talk.seatAtStart || mob.isInWater())) {
			return new Pull(CutTalks.Cause.OTHER, null, false);
		}
		LivingEntity target = Comrades.target(mob);
		if (target != null && (!talk.watched || target != talk.targetAtStart)) {
			// (set on you: no talk to come back to)
			return target == player ? APART : new Pull(target instanceof Enemy ? CutTalks.Cause.MONSTER : CutTalks.Cause.FIGHT, target, false);
		}
		if (mob instanceof PathfinderMob pm) {
			TalkBusy.Why why = TalkBusy.why(pm, player);
			if (why == TalkBusy.Why.DANGER || why == TalkBusy.Why.HIDING || why == TalkBusy.Why.WARY) {
				// (Andy 2026-12-25, pick w1: the tax collector took fright and hid while her question was up, and the talk shut
				// before he could answer) their own fright, hiding or watching for danger doesn't end a talk they're in: only a
				// monster close and in sight does (the look below), or a fight, fire, a hurt or sleep
				why = null;
			}
			if (why != null && (!talk.watched || why != talk.busyAtStart)) {
				return new Pull(switch (why) {
					case FIGHT -> CutTalks.Cause.FIGHT;
					case DANGER -> CutTalks.Cause.MONSTER;
					default -> CutTalks.Cause.BUSY;
				}, null, false);
			}
		}
		if (look) {
			Mob monster = dangerFrom(mob, player);
			if (monster != null) {
				return new Pull(CutTalks.Cause.MONSTER, monster, monster.getTarget() == player);
			}
		}
		return null;
	}

	/**
	 * A monster close to {@code mob}, or one near that's after either of them. (One who is a monster themselves, an illager
	 * talking with you among their own, isn't put off by their own kind standing by.)
	 */
	static boolean danger(Mob mob, ServerPlayer player) {
		return dangerFrom(mob, player) != null;
	}

	/**
	 * The monster close to {@code mob}, or near and after either of them ({@link #danger}); null if none. (Andy 2026-12-25:
	 * "they need to keep a realistic sightline to react to") Only one that either of them can see: a monster behind a wall or
	 * under the floor isn't danger to a talk.
	 */
	private static @Nullable Mob dangerFrom(Mob mob, ServerPlayer player) {
		boolean kin = mob instanceof Enemy;
		for (Mob m : mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(DANGER_RANGE), m -> m != mob && m instanceof Enemy
			&& m.isAlive() && (m.getTarget() == player || m.getTarget() == mob || !kin && m.distanceTo(mob) < DANGER_CLOSE))) {
			if (mob.hasLineOfSight(m) || player.hasLineOfSight(m)) {
				return m;
			}
		}
		return null;
	}

	/** Whether {@code mob} is in a talk with anyone. */
	public static boolean inTalk(Mob mob) {
		for (Talk t : TALKS.values()) {
			if (t.villager == mob) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether {@code e} is in a talk just now: a villager talking with someone, or a player talking with someone. Nothing is
	 * brought up unasked by, or to, someone who is (Mentions, Stench): the words would land in the talk's box as if they were
	 * the reply to what the player just asked (Andy, 2026-12-07: "Introduce yourself" answered with "Fetch the healer,
	 * someone's been cut up").
	 */
	public static boolean busy(Entity e) {
		if (e instanceof ServerPlayer p) {
			return TALKS.containsKey(p.getUUID());
		}
		return e instanceof Mob m && inTalk(m);
	}

	/**
	 * Whether {@code player}'s talk with {@code villager} is already under way: it's MCA's, and something has been said in it
	 * (a name given on the stranger's page). Their menu asking for the talk now isn't the start of one, so no greeting is
	 * said over what they've just said ({@code McaTalkResumeMixin}).
	 */
	public static boolean underway(ServerPlayer player, Entity villager) {
		Talk talk = of(player, villager);
		return talk != null && !talk.watched && talk.said;
	}

	/**
	 * Something outside takes {@code mob} out of any talk they're in (shouldered aside, sent off: {@link Purists#slink}):
	 * it ends at once, as for a fight, with their last words hanging in view.
	 */
	static void interrupt(Mob mob) {
		breakOff(mob, new Pull(CutTalks.Cause.SHOVED, null, false));
	}

	/**
	 * Andy's pick c3: {@code e} is in a talk with someone, or one just ended ({@link #QUIET_TICKS}): no other line of theirs
	 * is said aloud (strays, hunts, chatter, war calls, idle remarks; {@link Speech#say}). Real danger still breaks in
	 * ({@link #cried}).
	 */
	public static boolean hushed(Entity e) {
		if (!(e instanceof Mob m)) {
			return false;
		}
		if (!TALKS.isEmpty() && inTalk(m)) {
			return true;
		}
		Long until = QUIET.get(m.getUUID());
		if (until == null) {
			return false;
		}
		if (until <= m.level().getGameTime()) {
			QUIET.remove(m.getUUID());
			return false;
		}
		return true;
	}

	/**
	 * Andy's pick c3: {@code e} cries out about real danger ({@link Speech#urgent}): any talk they're in is broken off at once
	 * for it ({@code cause}), the cry over their head saying why, and they're no longer quiet after one.
	 */
	static void cried(Entity e, CutTalks.Cause cause) {
		if (e instanceof Mob m) {
			QUIET.remove(m.getUUID());
			if (!TALKS.isEmpty() && inTalk(m)) {
				breakOff(m, new Pull(cause, null, false));
			}
		}
	}

	/** Whether {@code mob} is in a talk with someone other than {@code player}. */
	static boolean talkingWithOther(Mob mob, ServerPlayer player) {
		for (Map.Entry<UUID, Talk> e : TALKS.entrySet()) {
			if (e.getValue().villager == mob && !e.getKey().equals(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** Whether MCA's menu on {@code mob} is open for {@code player}. */
	private static boolean inMenu(Mob mob, ServerPlayer player) {
		return McaCompat.interactingWith(mob, player);
	}

	/** Whatever talk {@code mob} is in is broken off. */
	private static void breakOff(Mob mob, Pull pull) {
		for (Iterator<Map.Entry<UUID, Talk>> it = TALKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Talk> e = it.next();
			if (e.getValue().villager == mob) {
				it.remove();
				ServerPlayer player = mob.level().getServer().getPlayerList().getPlayer(e.getKey());
				// (struck by the one they were talking to: your doing, nothing to come back over)
				release(player, mob, true, player != null && pull.what() == player ? APART : pull);
			}
		}
	}

	private static void end(ServerPlayer player, boolean tell) {
		end(player, tell, null);
	}

	/** {@code player}'s talk ends; {@code pull}: something outside pulled them away (their last words hang a moment). */
	private static void end(ServerPlayer player, boolean tell, @Nullable Pull pull) {
		Talk talk = TALKS.remove(player.getUUID());
		if (talk != null) {
			release(player, talk.villager, tell, pull);
		}
	}

	/**
	 * Both let go; {@code tell}: the talk was ended from here, so their menu shuts and the client's cutscene ends, at once
	 * with their last words left in view if it was {@code broken} off from outside.
	 */
	private static void release(@Nullable ServerPlayer player, Mob mob, boolean tell, @Nullable Pull pull) {
		boolean broken = pull != null;
		hold(mob, false);
		long at = mob.level().getGameTime();
		if (!broken) {
			// ((c3) a few seconds yet before the talk's out of their mind and other things are said)
			QUIET.put(mob.getUUID(), at + QUIET_TICKS);
		}
		if (player != null) {
			// ((c1) what it was about, for the next thing they say to you)
			AfterTalks.ended(player, mob);
		}
		if (player != null) {
			hold(player, false);
			if (tell) {
				if (broken && pull.cause() != null) {
					// (Andy 2026-12-10) they come back to it, or say why next time (told first: a question in its box is held)
					CutTalks.cut(player, mob, pull.cause(), pull.what(), pull.you());
				}
				if (broken) {
					// (told first: the client ends it at once, not as a menu shut after a pick that waits for a reply)
					BROKE.put(player.getUUID(), new Broke(mob.getId(), mob.level().getGameTime()));
					DialogueCue.broken(player, mob);
				}
				McaCompat.talkClose(mob, player);
				if (!broken) {
					DialogueCue.end(player, mob);
				}
			}
		}
	}

	/** The villager stands where they are, turned to the player. */
	static void still(Mob mob, ServerPlayer player) {
		mob.getNavigation().stop();
		Vec3 motion = mob.getDeltaMovement();
		// (one hovering beside a flyer stays at that height)
		mob.setDeltaMovement(0.0, mob.isNoGravity() ? 0.0 : Math.min(motion.y, 0.0), 0.0);
		if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (Questioning.heldFromBehind(player, mob)) {
			// (2026-12-13) held in a choke hold from behind: they can't turn to look at you (Powers keeps them facing away)
			if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
				mob.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
			}
			return;
		}
		if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
	}

	/** Held still (no walking, no jumping) while the talk runs, or let go. */
	static void hold(LivingEntity entity, boolean on) {
		for (AttributeInstance a : new AttributeInstance[] {entity.getAttribute(Attributes.MOVEMENT_SPEED), entity.getAttribute(Attributes.JUMP_STRENGTH)}) {
			if (a == null) {
				continue;
			}
			if (on) {
				a.addOrUpdateTransientModifier(new AttributeModifier(HOLD, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				a.removeModifier(HOLD);
			}
		}
	}
}
