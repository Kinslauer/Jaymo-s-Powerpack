package com.jaymoskingdoms.client;

import com.jaymoskingdoms.AnimalHails;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.Hails.Topic;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RaisedPeoples;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.client.hud.HudStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link Hails}: while Powers' social lock (out of combat mode, a dot) holds someone the server says can
 * hear you, a talk wheel stands to the left of the dot. Andy (2026-12-01): "the sections of the talk wheel should branch
 * based on topic like the gif instead of scrolling tabs": its spokes are the topics (Friendly, Funny, Mean, and Calm once
 * there's something to calm), and picking one opens it to its acts, with Back to return; a topic with only one act shows
 * that act itself. The scroll wheel turns the lit spoke round (Powers hands it the wheel then, {@code LockOnClient#softScroll})
 * and left click takes it ({@code mixin.tweaks.HailPickMixin}), from as far off as {@link Hails#RANGE} (Andy: "the point is
 * to be able to engage with villagers from a distance outside of talk range"). Within a plain right click's reach of one
 * of MCA's folk, the last spoke is what right click always did there (talk, bow, introduce yourself), and picking it does
 * that right click. The middle shows who
 * they are, their mood and where you stand, hearts and all ({@link WheelCentre}). The dot's outline turns amber, then red, as
 * they grow tense with you ({@code LockOnClient#dotEdge}); the dot itself stays white (Andy, 2026-12-15: the dot is red in
 * combat mode and white otherwise, so its own colour only ever tells the mode). Andy (2026-12-02): "the right click on an option should remove the wheel,
 * so you know what you entered went through, then you should see your character's actual chat line": once you say
 * something the wheel steps aside and the words you actually said (the server picks them, worded unlike the spoke's
 * label) stand where it was, until they fade or {@link #HUSH_MS}; a scroll brings the wheel back sooner. Andy (2026-12-03):
 * "the wheel needs to react to your inputs, so show the player their click went through, there is currently no feedback so
 * players spam click": every click on the wheel clicks aloud; the spoke you took presses in, lit solid, for
 * {@link #PRESS_MS} while the rest dim, then what you chose stands in a plate where the wheel was until the words you
 * said take its place (an answer to their question stands there for {@link #ANSWER_MS}); a click while it's away is
 * taken and does nothing but blink the plate's rim. Opening a topic or going Back flashes the wheel's rim. Andy (2026-12-03):
 * "left click should go back in the hails wheel", then "it should close the wheel, and now that we use both keys, it should
 * be swapped. left click selects, right click goes back": left click picks ({@link #pick}); right click ({@link #back},
 * from {@code HailUseMixin}) is Back out of an open topic, brings the wheel back in place of what you just said, and on the
 * topics themselves closes the wheel until a scroll, another lock, a new question or another right click (Andy, 2026-12-03:
 * "right clicking when locked with no wheel, should reopen the hails") opens it again. Kingdoms also
 * tells Powers who a lock may stay social on ({@code LockOnClient#social}): people, its folk (raiders too, to get the drop
 * on), and anything not a monster. Andy (2026-12-04): "you can speak to them too, and pet your pets from there": the wheel
 * comes up on an animal as well ({@code AnimalHails}), and there right click stays what it always was (ride, feed, milk,
 * sit), wheel or no: Back is a spoke in an open topic, and middle mouse lets the hail go.
 *
 * <p>Andy (2026-12-09, picks t1, t8, t10, t11): the wheel starts with trees, as the talk's does ({@link TalkFirst}), and is a
 * smaller copy of the ] wheel ({@link TreeWheel}): the first ring's slices are Reply (answers to what they've asked you),
 * Ask (Get to know, signs), Relations (Friendly, Funny, Mean, Calm) and Favours (a captive's plots, begging, bargains, a
 * call for help), and the plain right click; a tree with one option shows it in its place. Scroll, left click and right
 * click work as before; Back stands in the middle of a tree's ring. On an animal Relations holds Speak softly, Shoo and Hold
 * out food straight, and your own pet has a Pet tree (Pet, Sit, Come).
 *
 * <p>Andy's picks b1, b2, f4 (2026-12-09): Reply also answers anything they said to you in a bubble, for 30 seconds
 * ({@link #REPLY_LINE}, worded for what they said: {@code BubbleTalk.ReplyLine}), and Thanks them for a favour once you're
 * up. Downed, the wheel still works on anyone in earshot, with only Reply: Help me, I can manage, Watch out (a foe near)
 * and Leave me. Powers lets the lock-on key, and the clicks the wheel takes, through while you're down for it
 * ({@code LockOnClient#downedHails}, {@code #hailWheelUp}).
 *
 * <p>Andy (2026-12-17, pick l2: "the wheel should stay for hails, and get simpler"; his card: the same acts, fewer per
 * ring). A tree's or topic's ring with more than {@link #RING_MOST} options shows the {@link #RING_BEST} that best fit
 * this person now ({@link #fit}: answers and replies first, Calm when they're tense with you, Friendly and Funny with a
 * friend, Calm with one who dislikes you, what you've lately said to them or anyone), then More, which turns to the
 * next ones. Nothing is taken off the wheel. Answering their question, or their words, on the wheel runs the talk camera
 * a moment ({@link DialogueCinematic#hailed}, Andy's pick b3).
 */
public final class HailsClient {
	/**
	 * Spokes that aren't acts: the plain right click, Back out of a topic, and each topic (this plus its ordinal). An act's
	 * spoke is its ordinal, so every act must stay under {@link #TOPIC} (there are more than a hundred of them).
	 */
	static final int TALK = -1, BACK = -2, TOPIC = 300;
	/** (Andy's pick b1) Reply to the last thing they said to you in a bubble. */
	static final int REPLY_LINE = -3;
	/** (Dege, 2026-12-13) Beg pardon: ask them to say again what you only saw as dots ({@link SpeechBubbles#missed}). */
	static final int PARDON = -4;
	/** (Andy's pick b1, 2026-12-15) Take up a conversation of theirs left unfinished ({@link TalkThreadsClient}): a slice of its own. */
	static final int MATTER = -5;
	/** (Andy 2026-12-17) More: the next of a long ring's options ({@link #fewer}). */
	static final int MORE = -6;
	/** A ring with more options than this shows only the best {@link #RING_BEST} of them and More. */
	static final int RING_MOST = 5, RING_BEST = 4;
	/** What you said lately counts toward an option's fit this long (ms). */
	static final long LATELY_MS = 10L * 60L * 1000L;
	/** An answer to a question they're waiting on you for ({@link AskHails}): this plus the answer's place in it. */
	static final int ANSWER = 1000;
	/** A tree's spoke: this plus its {@link Tree} ordinal. */
	static final int TREE = 400;
	/** The first ring's radius (slices with names inside), and a tree's (labels at the arms' ends). */
	static final int ROOT_RADIUS = 48;
	/** The widest a first-ring slice's button is (its label cut past this). */
	static final int SLICE_BUTTON_MAX = 170;

	/** (Andy's picks t1, t11) The trees on the first ring. */
	enum Tree {
		REPLY, ASK, RELATIONS, FAVOURS, PET;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		int accent() {
			return switch (this) {
				case REPLY -> TreeWheel.REPLY;
				case ASK -> TreeWheel.ASK;
				case RELATIONS -> TreeWheel.RELATIONS;
				case FAVOURS -> TreeWheel.FAVOURS;
				case PET -> TreeWheel.PET;
			};
		}

		/** The tree a topic is under. */
		static Tree of(Topic topic) {
			return switch (topic) {
				case FRIENDLY, FUNNY, MEAN, CALM -> RELATIONS;
				case WORDS, DOWNED -> REPLY;
				case KNOW, SIGNS -> ASK;
				case PETTING, PET -> PET;
				default -> FAVOURS;
			};
		}
	}
	/** Gap (gui pixels) between the dot and the wheel's labels, and the wheel's radius. */
	static final int GAP = 10, RADIUS = 40;
	/** The dot's outline as tension rises (ARGB; 0: the plain dark outline). */
	static final int CALM = 0, TENSE = 0xFFFFC040, SQUARED = 0xFFFF5A46;
	/** One step round per this much wheel (a notch is 1). */
	static final double SCROLL_STEP = 1.0;
	/**
	 * After you say something (ms): the wheel is away this long at most while your words show, and comes back after
	 * {@link #WAIT_MS} if no words came (the server didn't let it be said).
	 */
	static final long HUSH_MS = 3500, WAIT_MS = 1000;
	/**
	 * After a click (ms): the spoke taken shows pressed this long before the wheel steps aside; an answer to their question
	 * stands in its plate this long (no words of yours come back for it); a rim flash lasts this long.
	 */
	static final long PRESS_MS = 200, ANSWER_MS = 2200, FLASH_MS = 220;
	/** The plate of what you chose while your words are on their way: its text, and its rim lit (ARGB). */
	static final int SENT_TEXT = TalkLook.LIGHT ? 0xFF404040 : 0xFFCFC4E0, SENT_RIM = TalkLook.LIGHT ? 0xFF404040 : Ui.GOLD;
	/** A row of your words (gui pixels). */
	static final int OWN_ROW = 10;

	private static Hails.Offer offer = Hails.Offer.NONE;
	/** The tree open (null: the first ring), the topic open (null: the tree's ring), the lit spoke, and whom they were for. */
	private static @Nullable Tree tree;
	private static @Nullable Topic open;
	private static int lit;
	private static int litFor = -1;
	/** The question the wheel last showed answers to ({@link AskHails#asked}), so a new one starts on its first answer. */
	private static int answersFor = -1;
	private static double wheel;
	/**
	 * The wheel's left clicks are read ahead of every other left click (Andy, 2026-12-23: "trying to hail this npc ... it made
	 * me punch"): Jaymo's Powers' own clicks (its fight's phase, where a swing at someone living puts combat mode on and the
	 * string throws the blow), the spirits' jab ({@code SpiritKey}) and the sun glance all read the click before vanilla's
	 * attack, where {@code HailPickMixin} used to be the first to see it.
	 */
	static final Identifier PICK_PHASE = JaymosKingdoms.id("hail_pick");
	private static final Identifier POWERS_FIGHT = Identifier.fromNamespaceAndPath("jaymospowers", "before_fight");
	private static final Identifier POWERS_OLD_PHASE = Identifier.fromNamespaceAndPath("jaymospowers", "before_combo_clash");

	/** This press of attack picked on the wheel, and this press of use went back on it (holding either repeats nothing). */
	private static boolean pickHeld, useHeld;
	/** Whom the wheel was closed on (right click on the topics), -1 for none; and the question it was closed under. */
	private static int closedFor = -1, closedAsked;
	/** A pick of the plain right click is handing it on to vanilla's use ({@code HailUseMixin} lets it by). */
	private static boolean passing;
	/** When you last said something from the wheel ({@code Util.getMillis()}), 0 for not lately. */
	private static long saidAt;
	/** What you chose (its label), and the wheel as it was when you clicked (its labels and the spoke taken). */
	private static Component sent = Component.empty();
	private static String[] pressedLabels = new String[0];
	private static int pressedLit;
	/** The choice was an answer to their question (it stands for {@link #ANSWER_MS}, not {@link #WAIT_MS}). */
	private static boolean answered;
	/** Whom you chose it for. */
	private static int sentTo = -1;
	/** When the wheel's rim last flashed (a topic opened, Back), and when a click was taken while the wheel was away. */
	private static long flashAt, nudgedAt;
	private static java.lang.reflect.@Nullable Field dotX, dotY;
	/** The spokes last drawn, when they came up (a new ring springs open), and when one was last taken (ms). */
	private static List<Integer> shownSpokes = List.of();
	private static long openedAt, pickedAt;
	/** The wheel as it was when you clicked (its spokes), for its pressed frame. */
	private static List<Integer> pressedSpokes = List.of();
	/** Which of a long ring's lots More has turned to, and the ring it was for (tree, topic, whom). */
	private static int morePage;
	private static String moreRing = "";
	/** When you last said each act to anyone, and to whom (entity id) last. */
	private static final Map<Act, Long> saidLately = new java.util.EnumMap<>(Act.class);
	private static final Map<Act, Integer> saidTo = new java.util.EnumMap<>(Act.class);

	private HailsClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Hails.Offer.TYPE, (payload, context) -> offer = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			offer = Hails.Offer.NONE;
			litFor = -1;
			saidAt = 0;
			closedFor = -1;
			flashAt = 0;
			nudgedAt = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.options.keyUse.isDown()) {
				useHeld = false;
			}
			if (!minecraft.options.keyAttack.isDown()) {
				pickHeld = false;
			}
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("hails"), HailsClient::draw);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(PICK_PHASE, POWERS_FIGHT);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(PICK_PHASE, POWERS_OLD_PHASE);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(PICK_PHASE, com.jaymoskingdoms.client.spirits.SpiritKey.JAB_PHASE);
		ClientPreAttackCallback.EVENT.addPhaseOrdering(PICK_PHASE, Event.DEFAULT_PHASE);
		// (a click the wheel takes, or the key still held from one, stops here: nobody else's left click hears it, and
		// vanilla's attack is called off; HailPickMixin still stands in front of Better Combat's)
		ClientPreAttackCallback.EVENT.register(PICK_PHASE, (minecraft, player, clicks) -> clicks > 0 ? pick() : pickHeld);
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> lock = Class.forName("com.jaymospowers.client.LockOnClient");
				lock.getField("social").set(null, (Predicate<LivingEntity>)HailsClient::social);
				lock.getField("dotEdge").set(null, (ToIntFunction<LivingEntity>)HailsClient::edge);
				lock.getField("softScroll").set(null, (DoublePredicate)HailsClient::scroll);
				dotX = lock.getField("dotX");
				dotY = lock.getField("dotY");
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no social lock (older Powers?)", e);
			}
			try {
				// (Andy's pick b2) downed, the lock-on key still holds someone, and the wheel's clicks get through
				Class<?> lock = Class.forName("com.jaymospowers.client.LockOnClient");
				lock.getField("downedHails").set(null, (java.util.function.BooleanSupplier)() -> true);
				lock.getField("hailWheelUp").set(null, (java.util.function.BooleanSupplier)HailsClient::downedWheel);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers keeps every key from the downed (older Powers?)", e);
			}
		}
	}

	/** A lock on {@code e} may stay the social one: people, humanoids (raiders too), and anything not a monster. */
	static boolean social(LivingEntity e) {
		return e instanceof Player || Temperaments.humanoid(e) || !(e instanceof Enemy) || e instanceof Mob mob && RaisedPeoples.hailable(mob);
	}

	/** The dot's outline on {@code e}: plain, amber once they're tense with you, red once they square up. */
	static int edge(LivingEntity e) {
		if (offer.id() != e.getId()) {
			return CALM;
		}
		return offer.tension() >= Hails.SQUARE ? SQUARED : offer.tension() >= Hails.TENSE ? TENSE : CALM;
	}

	/** Whom the social lock holds, if the server says they can hear you and the wheel isn't closed on them, else null. */
	private static @Nullable LivingEntity current() {
		LivingEntity who = held();
		if (who != null && closedFor >= 0) {
			if (closedFor == who.getId() && closedAsked == AskHails.asked()) {
				return null;
			}
			// (another lock, or a new question: the wheel is open again)
			closedFor = -1;
		}
		return who;
	}

	/** Whom the social lock holds, if the server says they can hear you, else null (closed wheel or not). */
	private static @Nullable LivingEntity held() {
		Minecraft minecraft = Minecraft.getInstance();
		int id = PowersCompat.softLockId();
		if (id < 0 || minecraft.level == null || minecraft.player == null) {
			return null;
		}
		Entity e = minecraft.level.getEntity(id);
		if (!(e instanceof LivingEntity living) || !living.isAlive()) {
			return null;
		}
		// (someone waiting on your answer to a question has the wheel for it, hails or no; and whoever you just chose something
		// for keeps it while what you chose shows)
		return offer.id() == id && (offer.acts() != 0 || offer.more() != 0 || offer.last() != 0) || AskHails.answerable(living) || replyable(living)
			|| pardonable(living)
			|| id == sentTo && hushed() ? living : null;
	}

	private static boolean captor(LivingEntity who) {
		return offer.id() == who.getId() && offer.captor();
	}

	/** A captor's words have their own answers, even when the captive can't speak. */
	private static boolean replyable(LivingEntity who) {
		// (a question waiting on your answer has its own answers there, AskHails)
		Component line = SpeechBubbles.toYou(who.getId());
		// (Andy 2026-12-17) not their answer to your last reply: there's nothing new in it to answer
		return !captor(who) && !(who instanceof Player) && !AnimalHails.animal(who) && !AskHails.answerable(who) && line != null
			&& !com.jaymoskingdoms.Replies.NONE.equals(TalkFirst.lineTopic(line));
	}

	/** (Dege, 2026-12-13) {@code who} said something you only saw as dots, lately: you can beg their pardon. */
	private static boolean pardonable(LivingEntity who) {
		return !(who instanceof Player) && !AnimalHails.animal(who) && SpeechBubbles.missed(who.getId()) != null;
	}

	/** You're down (awake or out cold), by Jaymo's Powers' synced marks. */
	private static boolean selfDowned() {
		var player = Minecraft.getInstance().player;
		return player != null && PowersCompat.downedState(player) != 0;
	}

	/**
	 * (Andy's pick b2) The wheel is up for you lying downed, and takes a left click (pick) and a right click (back): Powers
	 * lets those through for it ({@code LockOnClient#hailWheelUp}).
	 */
	static boolean downedWheel() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.gui.screen() != null || minecraft.player.isShiftKeyDown() || !selfDowned()) {
			return false;
		}
		LivingEntity who = held();
		return who != null && !AnimalHails.animal(who);
	}

	/** The wheel is up on {@code entityId} (so a right click on them is the wheel's, not the talk box's: {@link AskHails#use}). */
	static boolean holds(int entityId) {
		LivingEntity who = current();
		return who != null && who.getId() == entityId && !spokes(who).isEmpty();
	}

	/** The acts offered under {@code topic}, in order. */
	private static List<Act> acts(Topic topic) {
		List<Act> out = new ArrayList<>();
		for (Act act : Act.values()) {
			if (act.topic == topic && offer.has(act)) {
				out.add(act);
			}
		}
		return out;
	}

	/**
	 * The spokes for {@code who} now: the topics (one with a single act shows the act), then, within reach of a plain
	 * right click that talks to them, that click; or, with a topic open, its acts and Back.
	 */
	private static List<Integer> spokes(LivingEntity who) {
		List<Integer> list = new ArrayList<>();
		if (open != null && acts(open).size() < 2) {
			open = null;
		}
		if (open != null) {
			for (Act act : acts(open)) {
				list.add(act.ordinal());
			}
			list = fewer(who, list);
			list.add(BACK);
			return list;
		}
		if (tree != null) {
			list.addAll(entries(tree, who));
			if (list.size() >= 2) {
				list = fewer(who, list);
				list.add(BACK);
				return list;
			}
			tree = null;
			list.clear();
		}
		// (Andy's pick t1) the first ring: the trees; one with a single option shows it in its place
		for (Tree t : Tree.values()) {
			List<Integer> in = entries(t, who);
			if (in.size() == 1) {
				list.add(in.getFirst());
			} else if (in.size() > 1) {
				list.add(TREE + t.ordinal());
			}
		}
		if (TalkThreadsClient.pending(who.getId()) && inReach(who)) {
			list.add(MATTER);
		}
		if (!captor(who) && Hails.talk(who) != null && inReach(who) && !selfDowned()) {
			list.add(TALK);
		}
		return list;
	}

	/**
	 * (Andy 2026-12-17) A ring's options as shown: all of them up to {@link #RING_MOST}; past it, {@link #RING_BEST} at a
	 * time, the best fitting first ({@link #fit}; ties in the server's order), then More to turn to the next lot (after the
	 * last lot, the first again).
	 */
	private static List<Integer> fewer(LivingEntity who, List<Integer> all) {
		if (all.size() <= RING_MOST) {
			return all;
		}
		String ring = (tree == null ? "" : tree.name()) + "/" + (open == null ? "" : open.name()) + "/" + who.getId();
		if (!ring.equals(moreRing)) {
			moreRing = ring;
			morePage = 0;
		}
		List<Integer> ranked = new ArrayList<>(all);
		ranked.sort(java.util.Comparator.comparingInt((Integer spoke) -> -fit(who, spoke)));
		int pages = (ranked.size() + RING_BEST - 1) / RING_BEST;
		int page = Math.floorMod(morePage, pages);
		List<Integer> out = new ArrayList<>(ranked.subList(page * RING_BEST, Math.min(ranked.size(), (page + 1) * RING_BEST)));
		out.add(MORE);
		return out;
	}

	/**
	 * How well {@code spoke} fits {@code who} now (higher first): an answer to them or a reply to their words above all;
	 * Calm once they're tense with you; Friendly and Funny with a friend, Calm with one who dislikes you; what you said to
	 * them lately, then what you said to anyone lately.
	 */
	private static int fit(LivingEntity who, int spoke) {
		if (spoke >= ANSWER || spoke == REPLY_LINE || spoke == PARDON) {
			return 100;
		}
		Topic topic = spoke >= TOPIC && spoke < TREE ? Topic.values()[spoke - TOPIC] : spoke >= 0 && spoke < TOPIC ? Act.values()[spoke].topic : null;
		int score = 0;
		int tension = offer.id() == who.getId() ? offer.tension() : 0;
		if (topic == Topic.CALM && tension >= Hails.TENSE) {
			score += 4;
		}
		Player me = Minecraft.getInstance().player;
		Integer hearts = McaCompat.LOADED && me != null ? McaTalkFace.hearts(who, me) : null;
		if (hearts != null) {
			if (hearts >= WheelCentre.FRIEND && (topic == Topic.FRIENDLY || topic == Topic.FUNNY)) {
				score += 2;
			} else if (hearts < WheelCentre.ACQUAINTANCE && topic == Topic.CALM) {
				score += 2;
			}
		}
		long now = Util.getMillis();
		int lately = 0;
		for (Act act : Act.values()) {
			boolean counts = spoke >= 0 && spoke < TOPIC ? act.ordinal() == spoke : topic != null && act.topic == topic;
			Long at = counts ? saidLately.get(act) : null;
			if (at != null && now - at < LATELY_MS) {
				lately = Math.max(lately, Integer.valueOf(who.getId()).equals(saidTo.get(act)) ? 2 : 1);
			}
		}
		return score + lately;
	}

	/**
	 * What {@code t}'s ring holds for {@code who}: Reply the answers to their question; the others their topics (a topic with
	 * one act shows the act). (Andy's pick t11) On an animal every act stands straight on its tree's ring, no topics.
	 */
	private static List<Integer> entries(Tree t, LivingEntity who) {
		List<Integer> out = new ArrayList<>();
		if (t == Tree.REPLY) {
			if (AskHails.answerable(who)) {
				for (int option : AskHails.answers(who.getId())) {
					out.add(ANSWER + option);
				}
			}
			if (replyable(who)) {
				// (Andy's pick b1) the last thing they said to you
				out.add(REPLY_LINE);
			}
			if (pardonable(who)) {
				// (Dege, 2026-12-13) say again what you couldn't make out
				out.add(PARDON);
			}
			if (offer.id() == who.getId()) {
				// (Andy's picks b2, f4) thanks for a favour; downed, the answers from the ground: straight on Reply's ring
				for (Topic topic : Topic.values()) {
					if (Tree.of(topic) == Tree.REPLY) {
						for (Act act : acts(topic)) {
							out.add(act.ordinal());
						}
					}
				}
			}
			return out;
		}
		if (offer.id() != who.getId()) {
			return out;
		}
		boolean animal = AnimalHails.animal(who);
		for (Topic topic : Topic.values()) {
			if (Tree.of(topic) != t) {
				continue;
			}
			List<Act> acts = acts(topic);
			if (acts.size() == 1 || animal) {
				for (Act act : acts) {
					out.add(act.ordinal());
				}
			} else if (!acts.isEmpty()) {
				out.add(TOPIC + topic.ordinal());
			}
		}
		return out;
	}

	/** The tree a spoke belongs to (its colour), or null for the plain right click. */
	private static @Nullable Tree treeOf(int spoke) {
		if (spoke >= ANSWER || spoke == REPLY_LINE || spoke == PARDON) {
			return Tree.REPLY;
		}
		if (spoke >= TREE) {
			return Tree.values()[spoke - TREE];
		}
		if (spoke >= TOPIC) {
			return Tree.of(Topic.values()[spoke - TOPIC]);
		}
		if (spoke >= 0) {
			return Tree.of(Act.values()[spoke].topic);
		}
		return null;
	}

	/** Where the first ring puts {@code spoke}'s way in: its tree's slice, its topic's, or itself. */
	private static int rootIndex(LivingEntity who, int spoke) {
		List<Integer> top = spokes(who);
		Tree t = treeOf(spoke);
		int at = t == null ? -1 : top.indexOf(TREE + t.ordinal());
		if (at < 0 && spoke >= 0 && spoke < TOPIC) {
			at = top.indexOf(TOPIC + Act.values()[spoke].topic.ordinal());
		}
		return Math.max(0, at >= 0 ? at : top.indexOf(spoke));
	}

	/** {@code who} is near enough for a plain right click to reach them. */
	private static boolean inReach(LivingEntity who) {
		var player = Minecraft.getInstance().player;
		double reach = player.entityInteractionRange();
		return who.getBoundingBox().distanceToSqr(player.getEyePosition()) <= reach * reach;
	}

	/** The lit spoke's place for {@code who}: a fresh lock starts on the topics, at the top. */
	private static int lit(LivingEntity who, List<Integer> list) {
		if (AskHails.of(who.getId()) != null && answersFor != AskHails.asked()) {
			// (a new question: its first answer lit)
			answersFor = AskHails.asked();
			litFor = who.getId();
			open = null;
			// (a new question: Reply's ring open on its first answer, if it has more than one)
			tree = Tree.REPLY;
			lit = 0;
			return 0;
		}
		if (litFor != who.getId()) {
			litFor = who.getId();
			open = null;
			tree = null;
			lit = 0;
			list = spokes(who);
		}
		return list.isEmpty() ? 0 : Math.floorMod(lit, list.size());
	}

	/** The wheel while the social lock holds someone: round the spokes. True when it took the scroll. */
	static boolean scroll(double yOffset) {
		LivingEntity who = current();
		if (who == null) {
			LivingEntity closed = held();
			if (closed != null && closed.getId() == closedFor) {
				// (a scroll opens a closed wheel again, and turns nothing yet)
				closedFor = -1;
				wheel = 0.0;
				turned();
				return true;
			}
			return false;
		}
		if (hushed()) {
			// (a scroll while your words show brings the wheel back, and turns nothing yet; not in the moment of the press)
			if (Util.getMillis() - saidAt < PRESS_MS) {
				return true;
			}
			saidAt = 0;
			wheel = 0.0;
			return true;
		}
		List<Integer> list = spokes(who);
		if (list.size() < 2) {
			return false;
		}
		if (wheel != 0.0 && Math.signum(wheel) != Math.signum(yOffset)) {
			wheel = 0.0;
		}
		wheel += yOffset;
		int steps = (int)(wheel / SCROLL_STEP);
		if (steps == 0) {
			return true;
		}
		wheel -= steps * SCROLL_STEP;
		// a scroll down (negative) turns clockwise
		lit = Math.floorMod(lit(who, list) - steps, list.size());
		return true;
	}

	/**
	 * Left click (from {@link #PICK_PHASE}, ahead of everyone's left clicks, and {@code HailPickMixin}): opens the lit topic, goes Back, says the lit act or answer (back to the
	 * topics, on the topic it came from), or does the plain right click when that's lit. False when it isn't ours to take
	 * (no wheel, sneaking, a screen open), and the click swings as ever.
	 */
	public static boolean pick() {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity who = current();
		if (who == null || minecraft.gui.screen() != null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		if (hushed()) {
			// (while what you chose shows, a click is taken and does nothing: the wheel is away; a fresh press blinks the
			// plate so you can see it's in hand)
			if (!pickHeld) {
				nudgedAt = Util.getMillis();
			}
			pickHeld = true;
			return true;
		}
		List<Integer> list = spokes(who);
		if (list.isEmpty()) {
			return false;
		}
		if (pickHeld) {
			return true;
		}
		pickHeld = true;
		int spoke = list.get(lit(who, list));
		if (spoke == TALK) {
			// what right click always did there: handed on to vanilla's use, past HailUseMixin
			click(1.0F, 0.35F);
			passing = true;
			try {
				((com.jaymoskingdoms.client.mixin.tweaks.MinecraftUseInvoker)minecraft).jaymoskingdoms$startUseItem();
			} finally {
				passing = false;
			}
		} else if (spoke == MORE) {
			// (Andy 2026-12-17) the next lot of a long ring's options
			morePage++;
			lit = 0;
			turned();
		} else if (spoke >= ANSWER) {
			pressed(who, list, spoke, true);
			AskHails.answer(who.getId(), spoke - ANSWER);
			// (Andy's pick b3) answering their hail: the talk camera a moment, on you and then on them
			DialogueCinematic.hailed(who.getId());
			open = null;
			tree = null;
			lit = 0;
		} else if (spoke == BACK) {
			goBack(who);
		} else if (spoke == REPLY_LINE) {
			// (Andy's pick b1) your words back to what they said; the server answers
			pressed(who, list, spoke, false);
			ClientPlayNetworking.send(new com.jaymoskingdoms.BubbleTalk.ReplyLine(who.getId(), replyTopic(who)));
			SpeechBubbles.replied(who.getId());
			DialogueCinematic.hailed(who.getId());
			open = null;
			tree = null;
			lit = 0;
		} else if (spoke == MATTER) {
			// (Andy's pick b1) back to what was left unfinished: they put it to you again, its answers on Reply
			pressed(who, list, spoke, false);
			TalkThreadsClient.resume(who.getId());
			open = null;
			tree = null;
			lit = 0;
		} else if (spoke == PARDON) {
			// (Dege, 2026-12-13) they say it again, to you (client side: SpeechBubbles#pardon)
			pressed(who, list, spoke, false);
			SpeechBubbles.pardon(who.getId());
			open = null;
			tree = null;
			lit = 0;
		} else if (spoke >= TREE && spoke < ANSWER) {
			tree = Tree.values()[spoke - TREE];
			lit = 0;
			turned();
		} else if (spoke >= TOPIC) {
			open = Topic.values()[spoke - TOPIC];
			lit = 0;
			turned();
		} else {
			pressed(who, list, spoke, false);
			ClientPlayNetworking.send(new Hails.Hail(who.getId(), spoke));
			saidLately.put(Act.values()[spoke], Util.getMillis());
			saidTo.put(Act.values()[spoke], who.getId());
			open = null;
			tree = null;
			lit = rootIndex(who, spoke);
		}
		return true;
	}

	/** Attack is held from a click the wheel took (holding it then neither swings nor digs). */
	public static boolean pickHeld() {
		return pickHeld;
	}

	/**
	 * Right click (from {@code HailUseMixin}): with a topic open, back to the topics; with what you just said in the wheel's
	 * place, the wheel back; on the topics, the wheel closes. False when it isn't ours to take (no wheel, sneaking, a screen
	 * open), and the click uses as ever.
	 */
	public static boolean back() {
		Minecraft minecraft = Minecraft.getInstance();
		if (passing) {
			return false;
		}
		if (minecraft.gui.screen() != null || minecraft.player == null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		LivingEntity animal = held();
		if (animal != null && AnimalHails.animal(animal)) {
			// (Andy, 2026-12-04: on an animal right click rides, feeds, milks or sits it as ever)
			return false;
		}
		LivingEntity who = current();
		if (who == null) {
			// (Andy, 2026-12-03: right click while still locked on with the wheel closed should open it again)
			LivingEntity held = held();
			if (held == null || closedFor != held.getId()) {
				return false;
			}
			if (!useHeld) {
				useHeld = true;
				closedFor = -1;
				open = null;
				wheel = 0.0;
				flashAt = Util.getMillis();
				click(1.0F, 0.3F);
			}
			return true;
		}
		if (useHeld) {
			// (holding use repeats the click: one step back a press)
			return true;
		}
		useHeld = true;
		if (hushed()) {
			if (Util.getMillis() - saidAt >= PRESS_MS) {
				saidAt = 0;
				wheel = 0.0;
				turned();
			}
			return true;
		}
		if ((open != null || tree != null) && spokes(who).contains(BACK)) {
			goBack(who);
			return true;
		}
		// on the topics: the wheel closes (a scroll, another lock or a new question opens it again)
		closedFor = who.getId();
		closedAsked = AskHails.asked();
		open = null;
		click(0.8F, 0.3F);
		return true;
	}

	/** Back a ring: out of a topic to its tree's ring (or the first ring), out of a tree to the first ring; lit where it came from. */
	private static void goBack(LivingEntity who) {
		if (open != null) {
			Topic was = open;
			open = null;
			List<Integer> now = spokes(who);
			int at = now.indexOf(TOPIC + was.ordinal());
			lit = at >= 0 ? at : rootIndex(who, TOPIC + was.ordinal());
		} else if (tree != null) {
			Tree was = tree;
			tree = null;
			lit = Math.max(0, spokes(who).indexOf(TREE + was.ordinal()));
		}
		turned();
	}

	/** A pick of the plain right click is being handed on to vanilla's use. */
	public static boolean passing() {
		return passing;
	}

	/**
	 * You took {@code spoke} (an act to say, or an answer): the wheel as it is now is kept to show it pressed, what it says is
	 * kept for the plate, and it clicks.
	 */
	private static void pressed(LivingEntity who, List<Integer> list, int spoke, boolean answer) {
		Minecraft minecraft = Minecraft.getInstance();
		pressedLabels = new String[list.size()];
		for (int i = 0; i < pressedLabels.length; i++) {
			pressedLabels[i] = Ui.cut(minecraft.font, label(who, list.get(i)).getString(), TopicWheel.LABEL_MAX);
		}
		pressedLit = Math.max(0, list.indexOf(spoke));
		pressedSpokes = List.copyOf(list);
		pickedAt = Util.getMillis();
		sent = label(who, spoke);
		answered = answer;
		sentTo = who.getId();
		saidAt = Util.getMillis();
		nudgedAt = 0;
		click(1.0F, 0.45F);
	}

	/** A topic opened or Back: a lighter click, and the rim flashes. */
	private static void turned() {
		flashAt = Util.getMillis();
		click(1.35F, 0.3F);
	}

	/** The wheel's own click, heard only by you. */
	private static void click(float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, volume));
	}

	/** How lit a flash begun at {@code at} still is (1 just begun, 0 gone). */
	private static float flash(long at) {
		if (at == 0) {
			return 0.0F;
		}
		long since = Util.getMillis() - at;
		return since >= FLASH_MS ? 0.0F : 1.0F - (float)since / FLASH_MS;
	}

	/** The words you just said from the wheel, while they show in its place; null when the wheel is up. */
	private static Map.@Nullable Entry<List<FormattedCharSequence>, Integer> ownLine() {
		Minecraft minecraft = Minecraft.getInstance();
		if (saidAt == 0 || minecraft.player == null) {
			return null;
		}
		long since = Util.getMillis() - saidAt;
		if (since >= HUSH_MS) {
			saidAt = 0;
			return null;
		}
		// (a little slack: the words come back from the server after the click)
		return SpeechBubbles.newestSince(minecraft.player.getId(), saidAt - 50);
	}

	/**
	 * The wheel is away (or showing your press): your words show in its place, or what you chose does while they're on their
	 * way from the server (an answer, for {@link #ANSWER_MS}).
	 */
	private static boolean hushed() {
		if (saidAt == 0) {
			return false;
		}
		long since = Util.getMillis() - saidAt;
		if (since < PRESS_MS || ownLine() != null) {
			return true;
		}
		if (since >= (answered ? ANSWER_MS : WAIT_MS)) {
			// (no words came, or they've faded: the wheel comes back)
			saidAt = 0;
		}
		return saidAt != 0;
	}

	/** What you just said from the wheel is showing where the wheel was (so {@link OwnSpeechHud} doesn't repeat it). */
	static boolean showsOwnLine() {
		return current() != null && ownLine() != null;
	}

	/**
	 * (Andy 2026-12-11: "they should show a single word topic for the section") The one word on {@code spoke}'s slice of the
	 * first ring: its tree's name (a tree, or one option standing in its tree's place), or the plain right click's.
	 */
	private static Component word(LivingEntity who, int spoke) {
		if (spoke == TALK) {
			String talk = Hails.talk(who);
			return Component.translatable("gui.jaymoskingdoms.talk.word." + talk);
		}
		if (spoke == MATTER) {
			return Component.translatable("gui.jaymoskingdoms.talk.word.matter");
		}
		Tree t = treeOf(spoke);
		return t == null ? label(who, spoke) : Component.translatable("gui.jaymoskingdoms.talk.tree." + t.key());
	}

	/** Whether {@code spoke}'s slice has a button out of it with its whole label: an option standing in its tree's place. */
	private static boolean button(LivingEntity who, int spoke) {
		return spoke != TALK && spoke != BACK && spoke != MORE && !(spoke >= TREE && spoke < ANSWER);
	}

	/** A spoke's label. */
	private static Component label(LivingEntity who, int spoke) {
		if (spoke == TALK) {
			return Component.translatable("hail.jaymoskingdoms.act." + Hails.talk(who));
		}
		if (spoke == BACK) {
			return Component.translatable("gui.jaymoskingdoms.talk.back");
		}
		if (spoke == MORE) {
			return Component.translatable("gui.jaymoskingdoms.talk.more");
		}
		if (spoke == PARDON) {
			return Component.translatable("hail.jaymoskingdoms.pardon");
		}
		if (spoke == MATTER) {
			return Component.translatable("gui.jaymoskingdoms.talk.matter");
		}
		if (spoke == REPLY_LINE) {
			return Component.translatable("dialogue.main." + com.jaymoskingdoms.Replies.answer(replyTopic(who)));
		}
		if (spoke >= ANSWER) {
			return AskHails.label(who.getId(), spoke - ANSWER);
		}
		if (spoke >= TREE) {
			return Component.translatable("gui.jaymoskingdoms.talk.tree." + Tree.values()[spoke - TREE].key());
		}
		if (spoke >= TOPIC) {
			return Component.translatable("gui.jaymoskingdoms.talk.topic." + Topic.values()[spoke - TOPIC].key());
		}
		Act act = Act.values()[spoke];
		if (act == Act.SIT && who instanceof TamableAnimal pet && pet.isInSittingPose()) {
			// (a pet sitting: the spoke gets it up)
			return Component.translatable("hail.jaymoskingdoms.act.sit.up");
		}
		if (act == Act.TAKE_HAND && who.hasAttached(com.jaymoskingdoms.HandInHand.HAND)) {
			// (their hand in yours already: the spoke lets go)
			return Component.translatable("hail.jaymoskingdoms.act.take_hand.let_go");
		}
		return Component.translatable("hail.jaymoskingdoms.act." + act.key());
	}

	/**
	 * (Andy's pick b1) What the last thing {@code who} said to you was about ({@link com.jaymoskingdoms.Replies#topicOf}),
	 * if there's a reply worded for it; else the general one.
	 */
	private static String replyTopic(LivingEntity who) {
		Component line = SpeechBubbles.toYou(who.getId());
		if (line == null) {
			return com.jaymoskingdoms.Replies.GENERAL;
		}
		String topic = TalkFirst.lineTopic(line);
		String answer = com.jaymoskingdoms.Replies.answer(topic);
		return net.minecraft.locale.Language.getInstance().has("dialogue.main." + answer)
			&& net.minecraft.locale.Language.getInstance().has("talkwheel.jaymoskingdoms." + answer) ? topic : com.jaymoskingdoms.Replies.GENERAL;
	}

	/** Whether the lock-on offers {@code act} to {@code entityId} now (the talk wheel's Calm, TalkFirst). */
	static boolean offers(int entityId, Act act) {
		return offer.id() == entityId && offer.has(act);
	}

	/** What you've found out of what {@code who} likes ({@code Likes#packed}), if the wheel is on them; else 0. */
	static long known(LivingEntity who) {
		return offer.id() == who.getId() ? offer.known() : 0L;
	}

	/**
	 * The wheel, to the left of the dot. Not under a screen (chat aside): it takes no click there ({@link #pick},
	 * {@link #back}), and under a talk box it stood beside the talk's own wheel as a second one (Andy's clip 2026-12-11).
	 */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() != null && !(minecraft.gui.screen() instanceof ChatScreen)) {
			return;
		}
		LivingEntity who = current();
		if (who == null || dotX == null || dotY == null) {
			return;
		}
		int x, y;
		try {
			x = dotX.getInt(null);
			y = dotY.getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return;
		}
		if (x < 0) {
			return;
		}
		if (hushed()) {
			if (Util.getMillis() - saidAt < PRESS_MS && !pressedSpokes.isEmpty()) {
				// the wheel as you clicked it, the spoke you took pressed in
				wheel(graphics, minecraft, who, x, y, pressedSpokes, pressedLit, true, 1.0F);
				return;
			}
			// your words, beside the dot where the wheel stood; what you chose until they come
			Map.Entry<List<FormattedCharSequence>, Integer> line = ownLine();
			List<FormattedCharSequence> rows;
			int color;
			if (line != null) {
				rows = line.getKey();
				color = 0xFF000000 | line.getValue();
			} else {
				rows = minecraft.font.split(sent, TopicWheel.LABEL_MAX * 2);
				color = SENT_TEXT;
			}
			if (rows.isEmpty()) {
				return;
			}
			int w = 0;
			for (FormattedCharSequence row : rows) {
				w = Math.max(w, minecraft.font.width(row));
			}
			int right = x - GAP;
			int top = Math.clamp(y - rows.size() * OWN_ROW / 2, 2, Math.max(2, graphics.guiHeight() - rows.size() * OWN_ROW - 2));
			int edge = TalkLook.VANILLA ? 4 : 0;
			int x0 = right - w - 3 - edge, y0 = top - 2 - edge, x1 = right + 2 + edge, y1 = top + rows.size() * OWN_ROW + edge;
			// (in the talk look: vanilla's window on the vanilla look, a dark plate on ours)
			if (TalkLook.VANILLA) {
				TalkLook.box(graphics, x0, y0, x1, y1);
			} else {
				graphics.fill(x0, y0, x1, y1, HudStyle.PLATE);
			}
			// (its rim lit while what you chose is on its way, and blinking at a click taken while the wheel is away)
			float nudge = flash(nudgedAt);
			if (line == null || nudge > 0.0F) {
				int rim = nudge > 0.0F ? lerp(SENT_RIM, 0xFFFFFFFF, nudge) : SENT_RIM;
				if (TalkLook.VANILLA) {
					x0 += 3;
					y0 += 3;
					x1 -= 3;
					y1 -= 3;
				}
				graphics.fill(x0, y0, x1, y0 + 1, rim);
				graphics.fill(x0, y1 - 1, x1, y1, rim);
				graphics.fill(x0, y0, x0 + 1, y1, rim);
				graphics.fill(x1 - 1, y0, x1, y1, rim);
			}
			for (int i = 0; i < rows.size(); i++) {
				FormattedCharSequence row = rows.get(i);
				TalkLook.text(graphics, minecraft.font, row, right - minecraft.font.width(row), top + i * OWN_ROW, color);
			}
			return;
		}
		List<Integer> list = spokes(who);
		if (list.isEmpty()) {
			return;
		}
		int at = lit(who, list);
		if (!list.equals(shownSpokes)) {
			// (a new ring: it springs open)
			shownSpokes = List.copyOf(list);
			openedAt = Util.getMillis();
		}
		wheel(graphics, minecraft, who, x, y, list, at, false, flash(flashAt));
	}

	/**
	 * The wheel itself, left of the dot at {@code x, y} (Andy's pick t8: a smaller copy of the ] wheel): the first ring as
	 * coloured slices, a tree's ring with its options at the arms' ends and Back in the middle; who they are, their mood
	 * and where you stand under it ({@link WheelCentre}).
	 */
	private static void wheel(GuiGraphicsExtractor graphics, Minecraft minecraft, LivingEntity who, int x, int y, List<Integer> list, int at,
		boolean pressed, float flash) {
		var font = minecraft.font;
		List<WheelCentre.Line> centre = WheelCentre.lines(who, offer.id() == who.getId() ? offer.tension() : 0);
		int below = centre.size() * (font.lineHeight + 1) + 6;
		boolean root = !list.contains(BACK);
		int cx, cy, radius;
		if (root) {
			// (Andy 2026-12-11) one word on each slice; a slice standing for one option has an arm out to it on a button
			radius = ROOT_RADIUS;
			List<Component> names = new ArrayList<>();
			int[] accents = new int[list.size()];
			String[] buttons = new String[list.size()];
			boolean anyButton = false;
			for (int i = 0; i < list.size(); i++) {
				names.add(word(who, list.get(i)));
				Tree t = treeOf(list.get(i));
				accents[i] = list.get(i) == MATTER ? TreeWheel.MATTER : t == null ? TreeWheel.PLAIN : t.accent();
				buttons[i] = button(who, list.get(i)) ? Ui.cut(font, label(who, list.get(i)).getString(), SLICE_BUTTON_MAX) : null;
				anyButton |= buttons[i] != null;
			}
			int reach = radius + (anyButton ? TreeWheel.LABEL_HIGH + TreeWheel.SLICE_ARM : 0) + 2;
			cx = x - GAP - TreeWheel.sliceRightRoom(font, buttons) - radius;
			cy = Math.clamp(y, reach, Math.max(reach, graphics.guiHeight() - reach - below));
			int[][] boxes = TreeWheel.sliceBoxes(font, cx, cy, radius, buttons);
			TreeWheel.slices(graphics, font, cx, cy, radius, names, accents, buttons, boxes, null, at, openedAt, pressed, pressed ? pickedAt : 0L);
			radius = TreeWheel.sliceBelow(radius, boxes, cy);
		} else {
			List<Integer> arms = list.subList(0, list.size() - 1);
			String[] labels = new String[arms.size()];
			for (int i = 0; i < labels.length; i++) {
				labels[i] = Ui.cut(font, label(who, arms.get(i)).getString(), TreeWheel.LABEL_MAX);
			}
			radius = RADIUS;
			cx = x - GAP - TreeWheel.rightRoom(font, labels) - radius;
			int room = radius + TreeWheel.LABEL_HIGH + 2;
			cy = Math.clamp(y, room, Math.max(room, graphics.guiHeight() - room - below));
			int[][] boxes = TreeWheel.boxes(font, cx, cy, radius, labels);
			Tree t = tree != null ? tree : open != null ? Tree.of(open) : null;
			int lit = at == list.size() - 1 ? TreeWheel.HUB : at;
			TreeWheel.arms(graphics, font, cx, cy, radius, labels, boxes, t == null ? TreeWheel.PLAIN : t.accent(),
				Component.translatable("gui.jaymoskingdoms.talk.back"), lit, openedAt, pressed, pressed ? pickedAt : 0L, flash, null);
			radius += TreeWheel.LABEL_HIGH;
		}
		// who they are, their mood and where you stand, under the wheel
		if (!centre.isEmpty()) {
			int w = 0;
			for (WheelCentre.Line l : centre) {
				w = Math.max(w, Math.min(TreeWheel.LABEL_MAX + 30, font.width(l.text())));
			}
			int top = cy + radius + 4, h = centre.size() * (font.lineHeight + 1) + 4;
			TalkLook.box(graphics, cx - w / 2 - 4, top, cx + w / 2 + 4, top + h);
			WheelCentre.draw(graphics, font, centre, cx, top + h / 2, TreeWheel.LABEL_MAX + 30);
		}
	}

	/** {@code a} toward {@code b} by {@code t} (ARGB, each channel). */
	static int lerp(int a, int b, float t) {
		int out = 0;
		for (int shift = 0; shift <= 24; shift += 8) {
			int ca = a >>> shift & 0xFF, cb = b >>> shift & 0xFF;
			out |= Math.round(ca + (cb - ca) * t) << shift;
		}
		return out;
	}
}
