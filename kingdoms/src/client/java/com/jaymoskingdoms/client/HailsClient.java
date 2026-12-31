package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.animals.AnimalHails;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.Hails.Topic;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RaisedPeoples;
import com.jaymoskingdoms.Temperaments;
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
import net.minecraft.locale.Language;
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
 *
 * <p>Andy (2026-12-25: "the talk and hails screen are too large and distracting ... how does crimson desert do it?"; his
 * picks h1 to h8, s1 and s2): the wheel is gone. The hail is a small column of prompts just right of the dot
 * ({@link HailPrompts}), as Crimson Desert shows a few one-key prompts by whoever you look at. There's no first ring of
 * trees: the column starts on the {@link #RING_BEST} choices that fit this person best from every tree ({@link #best}: an
 * answer to their question or a reply to their words always on top, then the plain right click, then {@link #fit}), and
 * More opens the trees ({@link #treesOpen}); a tree's or topic's list shows the best {@link #RING_BEST} and More as before,
 * with Back last. One line on top tells who they are (mood dot, name, hearts, the latest change); the full card is the
 * talk's. Four seconds ({@link #FOLD_MS}) after your last scroll or click the column folds to that line; a scroll, a right
 * click or a left click opens it again (a left click on a folded column picks nothing and never swings). After a pick your
 * words stand in one faded line where the choices were. A quick fade in, no spring or stagger. The same everywhere the
 * hail opens: animals and pets, downed, captives and cellmates.
 *
 * <p>Andy (2026-12-31: "Too often will i try to interact and it gets stuck or there arent applicable selections on the
 * list"; the hail now stays on them till the lock-on key again, Esc, or leaving a talk with them, {@code LockOnClient}):
 * <ul>
 * <li>Turned away from them, the column folds to its name line and takes no click, wheel or right click
 * ({@link #attending}); turned back, it's there again.</li>
 * <li>The row lit is a choice, not a place in the list ({@link #litSpoke}): the list changing round you (you step into
 * reach, they say something) neither moves the light to another row nor eats your click.</li>
 * <li>The plain right click is done to them, wherever on them the crosshair is ({@link #use}); it used to go to whatever was
 * under the crosshair, so it often did nothing.</li>
 * <li>Right click gets their attention ({@link #back}: a wave, or "Hey!"), and is still Back in More's lists; on the first
 * list it used to close the column with nothing to show for it, and the next left click was a punch.</li>
 * <li>What only this one offers, just now, comes before what anyone can be told ({@link #fit}).</li>
 * <li>With nothing to be said to them, or too far off to hear you, the column says so ({@link #note}); so does a choice the
 * server couldn't let you say ({@link Hails.Unsaid}).</li>
 * </ul>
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
	/** A list with more options than this shows only the best {@link #RING_BEST} of them and More (Andy's pick h2: 3 and More). */
	static final int RING_MOST = 4, RING_BEST = 3;
	/** (Andy's pick h6) The column folds to its name line this long after your last scroll or click (ms). */
	static final long FOLD_MS = 4000;
	/** (Andy's pick h8) A new list fades in over this long (ms). */
	static final long FADE_MS = 100;
	/** What you said lately counts toward an option's fit this long (ms). */
	static final long LATELY_MS = 10L * 60L * 1000L;
	/** An answer to a question they're waiting on you for ({@link AskHails}): this plus the answer's place in it. */
	static final int ANSWER = 1000;
	/** A tree's spoke: this plus its {@link Tree} ordinal. */
	static final int TREE = 400;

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
	/** The dot's outline as tension rises (ARGB; 0: the plain dark outline). */
	static final int CALM = 0, TENSE = 0xFFFFC040, SQUARED = 0xFFFF5A46;
	/** One step round per this much wheel (a notch is 1). */
	static final double SCROLL_STEP = 1.0;
	/**
	 * After you say something (ms): the wheel is away this long at most while your words show, and comes back after
	 * {@link #WAIT_MS} if no words came. (Not let be said, the server says so at once: {@link Hails.Unsaid}.)
	 */
	static final long HUSH_MS = 3500, WAIT_MS = 2000;
	/** While your words show, a left click this long after you said them (ms) brings the choices back; sooner, it's a stray one. */
	static final long BACK_MS = 1500;
	/** Just hailed, their choices are on their way from the server this long at most (ms): a click meant for them never swings. */
	static final long COMING_MS = 700;
	/** A note in the column's place for words you couldn't say stays this long (ms). */
	static final long NOTE_MS = 2500;
	/**
	 * After a click (ms): the spoke taken shows pressed this long before the wheel steps aside; an answer to their question
	 * stands in its plate this long (no words of yours come back for it); a rim flash lasts this long.
	 */
	static final long PRESS_MS = 200, ANSWER_MS = 2200, FLASH_MS = 220;
	/** What you chose, in the column while your words are on their way (ARGB). */
	static final int SENT_TEXT = TalkLook.LIGHT ? 0xFF404040 : 0xFFCFC4E0;

	private static Hails.Offer offer = Hails.Offer.NONE;
	/** The tree open (null: the first ring), the topic open (null: the tree's ring), the lit spoke, and whom they were for. */
	private static @Nullable Tree tree;
	private static @Nullable Topic open;
	/** (Andy's pick h3) More on the first list opened the trees (Reply, Ask, Relations, Favours). */
	private static boolean treesOpen;
	/**
	 * (Andy's pick h6) When you last scrolled, clicked or were asked something new here ({@code Util.getMillis()}), and what
	 * there was to answer then (a new question, words to reply to or something to beg pardon for opens a folded column).
	 */
	private static long activeAt;
	private static String waiting = "";
	private static int lit;
	/** The choice lit when the list was last drawn (a spoke), which stays lit as the list changes round it; {@link #NOTHING} for none. */
	private static int litSpoke = Integer.MIN_VALUE;
	private static final int NOTHING = Integer.MIN_VALUE;
	private static int litFor = -1;
	/** Whom the social lock was last seen on, and since when (ms); the note on why your words went unsaid, and when it came. */
	private static int hailedId = -1;
	private static long hailedAt;
	private static Hails.@Nullable Unsaid unsaid;
	private static long unsaidAt;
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
	/** A pick of the plain right click is handing it on to vanilla's use ({@code HailUseMixin} lets it by). */
	private static boolean passing;
	/** When you last said something from the wheel ({@code Util.getMillis()}), 0 for not lately. */
	private static long saidAt;
	/** What you chose (its label), and the wheel as it was when you clicked (its labels and the spoke taken). */
	private static Component sent = Component.empty();
	private static int pressedLit;
	/** The choice was an answer to their question (it stands for {@link #ANSWER_MS}, not {@link #WAIT_MS}). */
	private static boolean answered;
	/** Whom you chose it for. */
	private static int sentTo = -1;
	/** When the wheel's rim last flashed (a topic opened, Back), and when a click was taken while the wheel was away. */
	private static long flashAt, nudgedAt;
	private static java.lang.reflect.@Nullable Field dotX, dotY;
	/** The list last drawn (whose, which tree or topic, which lot of it), when it came up, and when one was last taken (ms). */
	private static String shownList = "";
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
		ClientPlayNetworking.registerGlobalReceiver(Hails.Unsaid.TYPE, (payload, context) -> {
			// (it won't be said: the choices come back now, with a word on why)
			unsaid = payload;
			unsaidAt = Util.getMillis();
			if (sentTo == payload.id()) {
				saidAt = 0;
				activeAt = unsaidAt;
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			offer = Hails.Offer.NONE;
			litFor = -1;
			treesOpen = false;
			activeAt = 0;
			saidAt = 0;
			hailedId = -1;
			unsaid = null;
			litSpoke = NOTHING;
			shownList = "";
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
			int id = PowersCompat.softLockId();
			if (id != hailedId) {
				hailedId = id;
				hailedAt = Util.getMillis();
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
				Class.forName("com.jaymospowers.client.LockOnClient").getField("speaks").set(null, (Predicate<LivingEntity>)HailsClient::speaks);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers' hail takes anyone alike (older Powers?)", e);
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

	/** {@code e} is of a sort that can be spoken to: whom the hail takes before a golem or an armour stand by them. */
	private static boolean speaks(LivingEntity e) {
		return e instanceof Player || Temperaments.humanoid(e) || AnimalHails.animal(e) || e instanceof Mob mob && RaisedPeoples.hailable(mob);
	}

	/** The dot's outline on {@code e}: plain, amber once they're tense with you, red once they square up. */
	static int edge(LivingEntity e) {
		if (offer.id() != e.getId()) {
			return CALM;
		}
		return offer.tension() >= Hails.SQUARE ? SQUARED : offer.tension() >= Hails.TENSE ? TENSE : CALM;
	}

	/** Whom the hail's choices are for and take the mouse for: the one held ({@link #held}), while you're turned toward them. */
	private static @Nullable LivingEntity current() {
		return attending() ? held() : null;
	}

	/** You're turned toward the one the social lock holds: looked away from, they stay held, and your mouse is your own. */
	private static boolean attending() {
		return PowersCompat.attendingHail();
	}

	/** The one the social lock holds, whatever can be said to them, or null. */
	private static @Nullable LivingEntity hailed() {
		Minecraft minecraft = Minecraft.getInstance();
		int id = PowersCompat.softLockId();
		return id >= 0 && minecraft.level != null && minecraft.player != null && minecraft.level.getEntity(id) instanceof LivingEntity living
			&& living.isAlive() ? living : null;
	}

	/** Whom the social lock holds, if there's something to say to them now, else null. */
	private static @Nullable LivingEntity held() {
		LivingEntity living = hailed();
		if (living == null) {
			return null;
		}
		int id = living.getId();
		// (someone waiting on your answer to a question has the wheel for it, hails or no; and whoever you just chose something
		// for keeps it while what you chose shows)
		return offer.id() == id && (offer.acts() != 0 || offer.more() != 0 || offer.last() != 0) || AskHails.answerable(living) || replyable(living)
			|| pardonable(living)
			|| id == sentTo && hushed() ? living : null;
	}

	/** {@code who} is near enough to hear you, with no more than a thin wall between ({@code Hails.within}, as the server has it). */
	private static boolean inEarshot(LivingEntity who) {
		Player me = Minecraft.getInstance().player;
		return me != null && me.distanceTo(who) <= Hails.EARSHOT && PowersCompat.hailSight(me, who) != PowersCompat.SIGHT_NONE;
	}

	/** They were only just hailed, and what can be said to them is still on its way: a click is for that, not a swing. */
	private static boolean coming() {
		return hailedId >= 0 && Util.getMillis() - hailedAt < COMING_MS && attending() && hailed() != null;
	}

	/**
	 * Why there's nothing to pick, or why what you picked wasn't said, in a few words under their name; null for no note. Not
	 * in their first moment held, while their choices are on the way.
	 */
	private static @Nullable Component note(LivingEntity who) {
		long now = Util.getMillis();
		if (unsaid != null && unsaid.id() == who.getId() && now - unsaidAt < NOTE_MS) {
			return Component.translatable(unsaid.far() ? "gui.jaymoskingdoms.hail.far" : "gui.jaymoskingdoms.hail.not_now");
		}
		if (held() != null || hailedId == who.getId() && now - hailedAt < COMING_MS) {
			return null;
		}
		return Component.translatable(inEarshot(who) ? "gui.jaymoskingdoms.hail.nothing" : "gui.jaymoskingdoms.hail.far");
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
			&& !com.jaymoskingdoms.Replies.NONE.equals(TalkFirst.lineTopic(line)) && inEarshot(who);
	}

	/** (Dege, 2026-12-13) {@code who} said something you only saw as dots, lately: you can beg their pardon. */
	private static boolean pardonable(LivingEntity who) {
		return !(who instanceof Player) && !AnimalHails.animal(who) && SpeechBubbles.missed(who.getId()) != null && inEarshot(who);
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
		LivingEntity who = current();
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
	 * The choices for {@code who} now: at first the best of everything ({@link #best}); with the trees opened (More), the
	 * trees (one with a single option shows it), then an unfinished conversation of theirs and, within reach of a plain right
	 * click that talks to them, that click, and Back; with a tree or topic open, its options and Back.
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
		if (!treesOpen) {
			return best(who);
		}
		// (Andy's pick t1) the trees; one with a single option shows it in its place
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
		if (talks(who)) {
			list.add(TALK);
		}
		list = fewer(who, list);
		list.add(BACK);
		return list;
	}

	/** Within reach of a plain right click that talks to {@code who} (talk, bow, introduce yourself). */
	private static boolean talks(LivingEntity who) {
		// (not through a wall, which a right click never went through)
		return !captor(who) && Hails.talk(who) != null && inReach(who) && !selfDowned()
			&& PowersCompat.hailSight(Minecraft.getInstance().player, who) == PowersCompat.SIGHT_CLEAR;
	}

	/**
	 * (Andy's picks h2 and h3, 2026-12-25) The first list: every choice there is for {@code who}, from every tree, with no
	 * trees or topics in the way; the answers to their question always first and all of them, then the best of the rest by
	 * {@link #fit}, {@link #RING_BEST} in all; and More (it opens the trees) when any are left out.
	 */
	private static List<Integer> best(LivingEntity who) {
		List<Integer> all = new ArrayList<>();
		for (Tree t : Tree.values()) {
			for (int entry : entries(t, who)) {
				if (entry >= TOPIC && entry < TREE) {
					for (Act act : acts(Topic.values()[entry - TOPIC])) {
						if (!all.contains(act.ordinal())) {
							all.add(act.ordinal());
						}
					}
				} else if (!all.contains(entry)) {
					all.add(entry);
				}
			}
		}
		if (TalkThreadsClient.pending(who.getId()) && inReach(who)) {
			all.add(MATTER);
		}
		if ("introduce".equals(Hails.talk(who))) {
			all.remove(Integer.valueOf(Act.ASK_LIKES.ordinal()));
		}
		if (talks(who)) {
			all.add(TALK);
		}
		if (all.size() <= RING_MOST) {
			all.sort(java.util.Comparator.comparingInt((Integer spoke) -> -fit(who, spoke)));
			return all;
		}
		List<Integer> out = new ArrayList<>();
		List<Integer> rest = new ArrayList<>();
		for (int spoke : all) {
			(spoke >= ANSWER ? out : rest).add(spoke);
		}
		rest.sort(java.util.Comparator.comparingInt((Integer spoke) -> -fit(who, spoke)));
		for (int spoke : rest) {
			if (out.size() >= RING_BEST) {
				break;
			}
			out.add(spoke);
		}
		if (out.size() < all.size()) {
			out.add(MORE);
		}
		return out;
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
		String ring = (treesOpen ? "trees/" : "") + (tree == null ? "" : tree.name()) + "/" + (open == null ? "" : open.name()) + "/" + who.getId();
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

	/** The acts anyone up and willing can be told: they come after what only this one offers ({@link #fit}). */
	private static final java.util.Set<Act> ANYONES = java.util.EnumSet.of(Act.GREET, Act.WAVE, Act.COMPLIMENT, Act.THANK, Act.ENCOURAGE,
		Act.JOKE, Act.TEASE, Act.ANTAGONIZE, Act.MOCK, Act.RUDE_GESTURE, Act.LAUGH, Act.APOLOGISE, Act.TAKE_HAND, Act.ASK_LIKES,
		Act.CALL_GUARD, Act.SOOTHE, Act.SHOO);
	/** The acts that answer something happening between you right now, and are gone if it passes. */
	private static final java.util.Set<Act> OF_THE_MOMENT = java.util.EnumSet.of(Act.MOMENT_HELP, Act.MOMENT_TAKE, Act.YIELD_SPARE, Act.YIELD_ROB,
		Act.HOSTAGE_BACK, Act.HOSTAGE_PASS, Act.SAY_SORRY, Act.PUSH_BACK, Act.THANK_HELP, Act.HELP_ME, Act.WATCH_OUT, Act.TAKE_BET,
		Act.OFFER_TRUCE, Act.TELL_TAKEN, Act.TRAIN_STOP, Act.NOW, Act.HAND_OVER);

	/**
	 * How well {@code spoke} fits {@code who} now (higher first): an answer to them above all; then a way to calm someone
	 * squaring up; a first word (your name, a bow, a reply, a greeting not yet given); what's happening between you now; the
	 * talk; what only this one offers ({@link #ANYONES} the rest). Among what anyone can be told: Calm once they're tense with
	 * you; Friendly and Funny with a friend, Calm with one who dislikes you; what you said to them lately, then what you said
	 * to anyone lately.
	 */
	private static int fit(LivingEntity who, int spoke) {
		if (spoke >= ANSWER) {
			return 100;
		}
		int tense = offer.id() == who.getId() ? offer.tension() : 0;
		if (spoke == REPLY_LINE) {
			return 92;
		}
		if (spoke == PARDON) {
			return 80;
		}
		if (spoke == Act.GREET.ordinal()) {
			// (greeted already, it's one more word among the rest)
			Long at = saidLately.get(Act.GREET);
			boolean greeted = at != null && Util.getMillis() - at < LATELY_MS && Integer.valueOf(who.getId()).equals(saidTo.get(Act.GREET));
			return greeted ? 3 : 90;
		}
		if (spoke == MATTER) {
			// (a conversation of theirs left unfinished)
			return 84;
		}
		if (spoke == TALK) {
			// Offer an introduction or bow first when close enough. Further away, greet them.
			return "talk".equals(Hails.talk(who)) ? 82 : 95;
		}
		if (spoke >= 0 && spoke < TOPIC) {
			Act act = Act.values()[spoke];
			if (tense >= Hails.TENSE && (act == Act.DEFUSE || act == Act.STAND_DOWN || act == Act.APOLOGISE)) {
				return tense >= Hails.SQUARE ? 97 : 88;
			}
			if (OF_THE_MOMENT.contains(act)) {
				return 86;
			}
			if (!ANYONES.contains(act) && act.topic != Topic.SIGNS) {
				return 70;
			}
		}
		Topic topic = spoke >= TOPIC && spoke < TREE ? Topic.values()[spoke - TOPIC] : spoke >= 0 && spoke < TOPIC ? Act.values()[spoke].topic : null;
		int score = 0;
		if (topic == Topic.CALM && tense >= Hails.TENSE) {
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

	/**
	 * The lit spoke's place for {@code who}: a fresh lock starts at the top. (2026-12-31) The choice lit stays lit while the list
	 * changes round it; only once it's gone does the light fall to whatever took its place.
	 */
	private static int lit(LivingEntity who, List<Integer> list) {
		if (AskHails.of(who.getId()) != null && answersFor != AskHails.asked()) {
			// (a new question: its answers head the first list, the first one lit)
			answersFor = AskHails.asked();
			fresh(who);
			return 0;
		}
		if (litFor != who.getId()) {
			fresh(who);
			return 0;
		}
		if (list.isEmpty()) {
			return 0;
		}
		int at = litSpoke == NOTHING ? -1 : list.indexOf(litSpoke);
		lit = at >= 0 ? at : Math.clamp(lit, 0, list.size() - 1);
		litSpoke = list.get(lit);
		return lit;
	}

	/** The first list for {@code who}, its top lit. */
	private static void fresh(LivingEntity who) {
		litFor = who.getId();
		home();
		activeAt = Util.getMillis();
	}

	/** Lights the row at {@code at} of the list now up (its choice is known once it's drawn). */
	private static void light(int at) {
		lit = at;
		litSpoke = NOTHING;
	}

	/** Which list is up for {@code who}: another one (not the same one changed a little) fades in, and takes no click at first. */
	private static String listNow(LivingEntity who) {
		return who.getId() + "/" + tree + "/" + open + "/" + treesOpen + "/" + morePage + "/" + (AskHails.of(who.getId()) == null ? -1 : AskHails.asked());
	}

	/** The wheel while the social lock holds someone: round the spokes. True when it took the scroll. */
	static boolean scroll(double yOffset) {
		LivingEntity who = current();
		if (who == null) {
			return false;
		}
		if (unfold(who)) {
			// (Andy's pick h6) a scroll opens a folded column, and turns nothing yet
			wheel = 0.0;
			return true;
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
		// a scroll down (negative) goes down the column
		light(Math.floorMod(lit(who, list) - steps, list.size()));
		activeAt = Util.getMillis();
		return true;
	}

	/**
	 * Left click (from {@link #PICK_PHASE}, ahead of everyone's left clicks, and {@code HailPickMixin}): opens the lit topic, goes Back, says the lit act or answer (back to the
	 * topics, on the topic it came from), or does the plain right click when that's lit. False when it isn't ours to take
	 * (no wheel, sneaking, a screen open), and the click swings as ever.
	 */
	public static boolean pick() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.gui.screen() != null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		LivingEntity who = current();
		if (who == null) {
			if (coming()) {
				// (quicker than their choices came: it isn't a blow)
				pickHeld = true;
				return true;
			}
			return false;
		}
		if (!pickHeld && unfold(who)) {
			// (Andy's pick h6) a click on a folded column opens it: it picks nothing you can't see, and never swings
			pickHeld = true;
			click(1.35F, 0.3F);
			return true;
		}
		if (hushed()) {
			// (while what you chose shows, a click is taken and does nothing: the wheel is away; a fresh press brightens
			// your words so you can see it's in hand)
			if (!pickHeld) {
				nudgedAt = Util.getMillis();
				if (nudgedAt - saidAt >= BACK_MS) {
					// (long enough after to be meant: the choices come back, as a scroll or a right click brings them)
					saidAt = 0;
					turned();
				}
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
		if (!listNow(who).equals(shownList) || Util.getMillis() - openedAt < TalkList.SETTLE_MS) {
			// (Andy 2026-12-25: "mistaken left click inputs") choices only just up take no click yet: it's taken, never swings
			return true;
		}
		activeAt = Util.getMillis();
		if (litSpoke != NOTHING && !list.contains(litSpoke)) {
			// (the choice you clicked went as you clicked it: nothing else is picked in its place)
			lit(who, list);
			click(0.8F, 0.3F);
			return true;
		}
		int spoke = list.get(lit(who, list));
		if (spoke == TALK) {
			// what right click always did there: handed on to vanilla's use, past HailUseMixin
			click(1.0F, 0.35F);
			use(minecraft, who);
		} else if (spoke == MORE && tree == null && open == null && !treesOpen) {
			// (Andy's pick h3) More on the first list opens the trees
			treesOpen = true;
			light(0);
			turned();
		} else if (spoke == MORE) {
			// (Andy 2026-12-17) the next lot of a long ring's options
			morePage++;
			light(0);
			turned();
		} else if (spoke >= ANSWER) {
			pressed(who, list, spoke, true);
			AskHails.answer(who.getId(), spoke - ANSWER);
			// (Andy's pick b3) answering their hail: the talk camera a moment, on you and then on them
			DialogueCinematic.hailed(who.getId());
			home();
		} else if (spoke == BACK) {
			goBack(who);
		} else if (spoke == REPLY_LINE) {
			// (Andy's pick b1) your words back to what they said; the server answers
			pressed(who, list, spoke, false);
			ClientPlayNetworking.send(new com.jaymoskingdoms.BubbleTalk.ReplyLine(who.getId(), replyTopic(who)));
			SpeechBubbles.replied(who.getId());
			DialogueCinematic.hailed(who.getId());
			home();
		} else if (spoke == MATTER) {
			// (Andy's pick b1) back to what was left unfinished: they put it to you again, its answers on Reply
			pressed(who, list, spoke, false);
			TalkThreadsClient.resume(who.getId());
			home();
		} else if (spoke == PARDON) {
			// (Dege, 2026-12-13) they say it again, to you (client side: SpeechBubbles#pardon)
			pressed(who, list, spoke, false);
			SpeechBubbles.pardon(who.getId());
			home();
		} else if (spoke >= TREE && spoke < ANSWER) {
			tree = Tree.values()[spoke - TREE];
			light(0);
			turned();
		} else if (spoke >= TOPIC) {
			open = Topic.values()[spoke - TOPIC];
			light(0);
			turned();
		} else {
			pressed(who, list, spoke, false);
			ClientPlayNetworking.send(new Hails.Hail(who.getId(), spoke));
			saidLately.put(Act.values()[spoke], Util.getMillis());
			saidTo.put(Act.values()[spoke], who.getId());
			home();
			// (back on the first list, lit on what you said if it's there)
			light(Math.max(0, spokes(who).indexOf(spoke)));
		}
		return true;
	}

	/**
	 * The plain right click, on {@code who}: vanilla's, past {@code HailUseMixin}, with them under the crosshair for it. The hail
	 * holds them anywhere near the middle of the screen, so what's really under it is as often a wall behind them.
	 */
	private static void use(Minecraft minecraft, LivingEntity who) {
		net.minecraft.world.phys.HitResult was = minecraft.hitResult;
		if (!(was instanceof net.minecraft.world.phys.EntityHitResult on && on.getEntity() == who)) {
			minecraft.hitResult = new net.minecraft.world.phys.EntityHitResult(who, who.getBoundingBox().getCenter());
		}
		passing = true;
		try {
			((com.jaymoskingdoms.client.mixin.tweaks.MinecraftUseInvoker)minecraft).jaymoskingdoms$startUseItem();
		} finally {
			passing = false;
			minecraft.hitResult = was;
		}
	}

	/** Back to the first list, its top lit. */
	private static void home() {
		open = null;
		tree = null;
		treesOpen = false;
		light(0);
	}

	/**
	 * (Andy's pick h6) The column is folded to its name line: nothing scrolled, clicked or newly asked for {@link #FOLD_MS}
	 * (your words showing count as busy). Something new to answer (a question, words to reply to, words to beg pardon for)
	 * opens it again.
	 */
	private static boolean folded(LivingEntity who) {
		String now = who.getId() + "/" + AskHails.asked() + "/" + replyable(who) + "/" + pardonable(who);
		if (!now.equals(waiting)) {
			waiting = now;
			activeAt = Util.getMillis();
		}
		if (saidAt != 0) {
			activeAt = Math.max(activeAt, Util.getMillis());
		}
		return Util.getMillis() - activeAt >= FOLD_MS;
	}

	/** Opens a folded column; true when it was folded (the input that opened it does nothing else). */
	private static boolean unfold(LivingEntity who) {
		if (!folded(who)) {
			return false;
		}
		activeAt = Util.getMillis();
		return true;
	}

	/** Attack is held from a click the wheel took (holding it then neither swings nor digs). */
	public static boolean pickHeld() {
		return pickHeld;
	}

	/**
	 * Right click (from {@code HailUseMixin}) on the one you hold: with More's lists open, back a list; otherwise it gets their
	 * attention, whether or not there's anything to pick ({@code HailAttention}, on the server: a wave if they can see you, else
	 * "Hey!"), and brings the choices back if they'd folded or your words stood in their place. Andy (2026-12-31): "while
	 * holding the hail, right clicking should "get their attention"". False when it isn't ours to take (nobody held or you're
	 * turned away, an animal, sneaking, a screen open), and the click uses as ever.
	 */
	public static boolean back() {
		Minecraft minecraft = Minecraft.getInstance();
		if (passing) {
			return false;
		}
		if (minecraft.gui.screen() != null || minecraft.player == null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		LivingEntity who = attending() ? hailed() : null;
		if (who == null || AnimalHails.animal(who)) {
			// (Andy, 2026-12-04: on an animal right click rides, feeds, milks or sits it as ever)
			return false;
		}
		boolean choices = held() != null;
		if (!choices && selfDowned()) {
			return false;
		}
		if (useHeld) {
			// (holding use repeats the click: one a press)
			return true;
		}
		useHeld = true;
		boolean folded = unfold(who);
		activeAt = Util.getMillis();
		if (choices && hushed()) {
			if (Util.getMillis() - saidAt < PRESS_MS) {
				return true;
			}
			saidAt = 0;
			wheel = 0.0;
			turned();
		} else if (choices && !folded && (open != null || tree != null || treesOpen) && spokes(who).contains(BACK)) {
			goBack(who);
			return true;
		} else {
			click(1.0F, 0.3F);
		}
		if (!selfDowned() && ClientPlayNetworking.canSend(com.jaymoskingdoms.HailAttention.Call.TYPE)) {
			ClientPlayNetworking.send(new com.jaymoskingdoms.HailAttention.Call(who.getId()));
		}
		return true;
	}

	/** Back a ring: out of a topic to its tree's ring (or the first ring), out of a tree to the first ring; lit where it came from. */
	private static void goBack(LivingEntity who) {
		if (open != null) {
			Topic was = open;
			open = null;
			List<Integer> now = spokes(who);
			int at = now.indexOf(TOPIC + was.ordinal());
			light(at >= 0 ? at : rootIndex(who, TOPIC + was.ordinal()));
		} else if (tree != null) {
			Tree was = tree;
			tree = null;
			light(Math.max(0, spokes(who).indexOf(TREE + was.ordinal())));
		} else if (treesOpen) {
			// (out of the trees: the first list, on its More)
			treesOpen = false;
			light(Math.max(0, spokes(who).indexOf(MORE)));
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
	 * The column of prompts, just right of the dot ({@link HailPrompts}). Not under a screen (chat aside): it takes no click
	 * there ({@link #pick}, {@link #back}), and under a talk box it stood beside the talk's own list as a second one (Andy's
	 * clip 2026-12-11).
	 */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() != null && !(minecraft.gui.screen() instanceof ChatScreen)) {
			return;
		}
		LivingEntity who = hailed();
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
		var font = minecraft.font;
		WheelCentre.Brief brief = WheelCentre.brief(who, offer.id() == who.getId() ? offer.tension() : 0);
		long now = Util.getMillis();
		// (nothing to pick, or what you picked couldn't be said: a word on why under their name or the choices, never just a dot)
		Component note = note(who);
		HailPrompts.Own why = note == null ? null : new HailPrompts.Own(Language.getInstance().getVisualOrder(font.substrByWidth(note,
			HailPrompts.WIDE - HailPrompts.PAD * 2)), SENT_TEXT, 0.85F);
		if (held() == null) {
			if (why != null) {
				HailPrompts.draw(graphics, font, x, y, brief, List.of(), -1, -1, why, 1.0F);
			}
			return;
		}
		if (attending() && hushed()) {
			if (now - saidAt < PRESS_MS && !pressedSpokes.isEmpty()) {
				// (Andy's pick h8) the choices as you clicked them, the one taken lit for a moment
				HailPrompts.draw(graphics, font, x, y, brief, rows(who, pressedSpokes), -1, pressedLit, null, 1.0F);
				return;
			}
			// (Andy's pick h7) your words in one faded line where the choices were; what you chose until they come
			Map.Entry<List<FormattedCharSequence>, Integer> line = ownLine();
			Component words;
			int colour;
			float fade;
			if (line != null && !line.getKey().isEmpty()) {
				words = joined(line.getKey());
				colour = 0xFF000000 | line.getValue();
				// (fading out over the last third of its time)
				float left = 1.0F - (float)(now - saidAt) / HUSH_MS;
				fade = Math.clamp(left * 3.0F, 0.35F, 0.85F);
			} else {
				words = sent;
				colour = SENT_TEXT;
				fade = 0.7F;
			}
			// (a click taken while the choices are away brightens it)
			fade = Math.min(1.0F, fade + flash(nudgedAt) * 0.5F);
			FormattedCharSequence one = Language.getInstance().getVisualOrder(font.substrByWidth(words, HailPrompts.WIDE - HailPrompts.PAD * 2));
			HailPrompts.draw(graphics, font, x, y, brief, List.of(), -1, -1, new HailPrompts.Own(one, colour, fade), 1.0F);
			return;
		}
		List<Integer> list = spokes(who);
		if (list.isEmpty()) {
			return;
		}
		int at = lit(who, list);
		// (a new question or someone new sends the list back to its first: lit)
		list = spokes(who);
		String up = listNow(who);
		if (!up.equals(shownList)) {
			// (a new list: it fades in)
			shownList = up;
			openedAt = now;
		}
		if (!attending() || folded(who)) {
			HailPrompts.draw(graphics, font, x, y, brief, List.of(), -1, -1, why, 1.0F);
			return;
		}
		float fade = Math.min(1.0F, (now - openedAt) / (float)FADE_MS);
		HailPrompts.draw(graphics, font, x, y, brief, rows(who, list), at, -1, why, Math.max(0.15F, fade));
	}

	/** {@code list}'s rows: their words, a tree's or topic's colour and arrow, More and Back faint. */
	private static List<HailPrompts.Row> rows(LivingEntity who, List<Integer> list) {
		List<HailPrompts.Row> out = new ArrayList<>(list.size());
		for (int spoke : list) {
			boolean opens = spoke >= TOPIC && spoke < ANSWER;
			Tree t = spoke >= TREE && spoke < ANSWER ? Tree.values()[spoke - TREE] : null;
			int accent = t != null ? t.accent() : spoke == MATTER ? TreeWheel.MATTER : 0;
			if (spoke >= TOPIC && spoke < TREE) {
				accent = Tree.of(Topic.values()[spoke - TOPIC]).accent();
			}
			out.add(new HailPrompts.Row(label(who, spoke).getString(), accent, opens, spoke == MORE || spoke == BACK));
		}
		return out;
	}

	/** Wrapped rows of words as one line again. */
	private static Component joined(List<FormattedCharSequence> rows) {
		StringBuilder out = new StringBuilder();
		for (FormattedCharSequence row : rows) {
			if (!out.isEmpty()) {
				out.append(' ');
			}
			row.accept((index, style, codePoint) -> {
				out.appendCodePoint(codePoint);
				return true;
			});
		}
		return Component.literal(out.toString());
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
