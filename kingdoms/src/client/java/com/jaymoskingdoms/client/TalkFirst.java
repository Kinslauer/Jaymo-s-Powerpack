package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Conversations;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.IntroTones;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.LastWords;
import com.jaymoskingdoms.NightbornBlood;
import com.jaymoskingdoms.OpenTopics;
import com.jaymoskingdoms.Questioning;
import com.jaymoskingdoms.Replies;
import com.jaymoskingdoms.TemperamentWays;
import com.jaymoskingdoms.Withholding;
import com.jaymoskingdoms.ZFighterFolk;
import com.jaymoskingdoms.client.mixin.mca.McaButtonExAccessor;
import com.jaymoskingdoms.client.mixin.mca.McaInteractScreenAccessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.conczin.mca.client.gui.InteractScreen;
import net.conczin.mca.client.gui.MCAButton;
import net.conczin.mca.entity.CommonSpeechManager;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.network.Network;
import net.conczin.mca.network.c2s.InteractionDialogueInitMessage;
import net.conczin.mca.network.c2s.InteractionDialogueMessage;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-25): "I want all interactions accessible through talk so removal of both the talk and interaction button
 * and leaving the wheel, and the buttons that remain are gift and trade, even family tree should be accessed through
 * talk". MCA's villager screen opens straight into the talk: the villager speaks and the talk wheel
 * ({@code McaDialogueBoxMixin}) comes up with their answers, and the button column holds only Gift and Trade.
 *
 * <p>Everything MCA's column offered is a spoke on the wheel instead. Each MCA page (main, Interact, Work, Professions,
 * Locations, Ask the Way) is still laid out by MCA and by our page mixins as before, so every rule about who sees which
 * button (strangers, tailors, family, farmhands, a villager's own offers, Z Fighter characters) still decides; this only
 * hides the laid-out buttons and shows the ones that are there as spokes, pressed exactly as the button was. On the
 * talk's first ring: Family Tree, and "Ask of them..." (MCA's Interact page with the main page's Inventory, Work, Quests
 * and the tailor's work); a page's spokes end with Back, which returns to the ring it came from.
 *
 * <p>Kept from before: one you haven't been introduced to gets only the introduction on the wheel (with Gift and Trade);
 * the talk starts once they've told you who they are. Andy (2026-12-07): "There should be three, friendly neutral and
 * confrontational introduction. you would confront whatever they last said with the confrontation": Friendly, Introduce
 * yourself and Confront ({@link IntroTones}). Confront's label quotes the last thing you heard them say
 * ({@link SpeechBubbles#lastHeard}), so you can see what you're taking up before you pick it. The Judge, the Keeper and the masters get only their own talk, no
 * Gift. Held down for questioning, only the questions; the vampire Elder making his offer to one of the Nightborn, only
 * its two answers ({@link NightbornBlood}).
 *
 * <p>Andy (2026-11-27): "there should always be an option to address what they say here. either the first on the tree
 * or a button". First on the talk's first ring: a reply to the line they opened with ({@link Replies}).
 *
 * <p>Andy (2026-11-27): one with a gold ! or a ? over them has Quests on the first ring too (next after the reply), and a
 * tip says so ({@link QuestTip}).
 *
 * <p>Andy (2026-11-27): the talk goes back to the wheel after every reply, and ends when you end it: "Take your leave"
 * ({@link Conversations#GOODBYE}) is last on the first ring. Back on the wheel, the reply spoke answers what they said last.
 *
 * <p>Andy (2026-12-01): "the sections of the talk wheel should branch based on topic like the gif instead of scrolling
 * tabs". Between the reply (and Quests) and Take your leave, the first ring holds topics ({@link #TOPICS}: Friendly, Funny,
 * Get to know, Close, Mean, Ask a favour, More), each opening to its answers with Back; a topic with only one answer shows
 * that answer itself, and an empty one isn't there. MCA's answers, ours and the buttons' spokes are sorted by
 * {@link #topicOf}; the lock-on's {@link Hails} acts that MCA's talk lacks (compliment, encourage, tease, and the mean ones)
 * are spokes too, said as from the lock-on. No ring shows more than {@link #PER_RING}: past that, the last spoke is
 * "More..." to the next ones, and Back comes back (no more scrolling through pages).
 *
 * <p>Andy (2026-12-09): "rework the hail and talk wheel, similar to the ] wheel, it should start with main trees, like
 * replies, questions, relations, and the existing options branch from there". His picks t1 to t12: the first ring is four
 * trees as coloured slices ({@link #TREES}, drawn by {@link TreeWheel}) with Leave in the middle, and Quests as a slice of
 * its own while they have a ! or ? over them.
 * <ul>
 * <li>Reply: everything that answers them: their question's or offer's answers ({@link AskHails}), the reply to their last
 * line, Thank them, Apologise, Clear the air.</li>
 * <li>Ask: what you ask of them: Get to know, Ask of them..., Family Tree, and More.</li>
 * <li>Relations: how you treat them: Friendly, Funny, Close, Mean, and Calm once there's tension to calm.</li>
 * <li>Favours: what you want them to do (Ask a favour as it was).</li>
 * </ul>
 * A tree or topic with nothing in it is left off; one with a single option shows that option in its place. Clicking a
 * slice opens it (pointing alone doesn't); right click or Backspace goes back. After their answer the wheel opens again on
 * the ring you were last in, so a run of questions is a click each.
 */
public final class TalkFirst {
	/** A spoke that isn't one of MCA's answers: this prefix, then the MCA button it presses (or one of ours below). */
	public static final String LOCAL = "jk:";
	/** Our own spokes: back to the last ring, and the stranger's introduction. */
	static final String BACK = LOCAL + "back", INTRODUCE = LOCAL + "introduce", INTRODUCE_WARM = LOCAL + "introduce_warm",
		INTRODUCE_CONFRONT = LOCAL + "introduce_confront", BUSINESS = LOCAL + "business", NO_BUSINESS = LOCAL + "no_business";
	/**
	 * Andy (2026-12-09): "the player should always actually say something different than what is written". What you say for
	 * an introduction spoke is never the words on it: Confront takes up what they said without saying it back
	 * ({@link #CONFRONT_HEARD} ways), and picking a spoke again says something new each time ({@link #AGAIN} more ways,
	 * in turn), never the same line twice running.
	 */
	static final int CONFRONT_HEARD = 6, AGAIN = 3;

	/**
	 * (Andy's refusal picks, 2026-12-17) The refused wheel's spokes, once they've kept their name ({@link Withholding}):
	 * {@code WITHHELD + way}, and two of the wheel's own: something offered (MCA's Gift, w2) and Leave.
	 */
	static final String WITHHELD = LOCAL + "withheld_", OFFER = WITHHELD + "offer", WITHHELD_LEAVE = WITHHELD + "leave";
	/** Ways each refused spoke is said (never its button's words). */
	static final int WITHHELD_SAID = 3;
	/** Villagers this client let be just now (their mark may not have reached it yet): id → game time. */
	private static final Map<java.util.UUID, Long> LET_BE = new java.util.HashMap<>();
	/** "villager/spoke" → times you've said that spoke to them (the next line said for it, in turn). */
	private static final Map<String, Integer> TIMES = new java.util.HashMap<>();
	/** Confront's label quotes this many characters of what they said, at most. */
	static final int QUOTE_LABEL = 28;
	/** MCA's buttons that are never spokes: the column's two, the talk itself, MCA's back arrow (Back stands in). */
	static final String TALK = "gui.button.talk", INTERACT = "gui.button.interact", TRADE = "gui.button.trade", GIFT = "gui.button.gift",
		BACK_ARROW = "gui.button.backarrow", FAMILY = "gui.button.familyTree";
	/** The main page's Quests button: on Ask of them..., and on the first ring too while they have a quest mark over them. */
	static final String QUESTS = "gui.button.quests";
	/** The main page's buttons that go on "Ask of them..." with the Interact page's, not on the first ring. */
	static final Set<String> TO_ASK = Set.of("gui.button.inventory", "gui.button.work", "gui.button.quests", "gui.button.tailor",
		"gui.button.costume", "gui.button.costume_table", "gui.button.costume_mend", "gui.button.haircut",
		"gui.button.hair_basket");
	static final String MAIN = "main", ASK = "interact";
	/** The first ring's topics, in order; a topic spoke, "More..." to a ring's next spokes, and a {@link Hails} act. */
	static final List<String> TOPICS = List.of("friendly", "funny", "know", "close", "mean", "favours", "more");
	static final String TOPIC = LOCAL + "topic.", MORE = LOCAL + "more", HAIL = LOCAL + "hail.";
	/**
	 * (Andy's picks t1 to t5) The first ring's trees, in order, and what each holds: a part named as its tree is options
	 * straight on its ring; any other part is a topic of options under it.
	 */
	static final List<String> TREES = List.of("reply", "ask", "relations", "favours");
	static final Map<String, List<String>> TREE_PARTS = Map.of(
		"reply", List.of("reply"),
		"ask", List.of("ask", "know", "more"),
		"relations", List.of("friendly", "funny", "close", "mean", "calm"),
		"favours", List.of("favours"));
	/** A tree's spoke: this, then the tree. */
	static final String TREE = LOCAL + "tree.";
	/**
	 * An answer to what they've just asked or offered you ({@link AskHails}: an offer of food, help, a quest put to you):
	 * this, then the answer's place in it. Andy (2026-12-09: "I also tried to reply to his offer for help and couldnt"):
	 * first on the wheel while it waits on you, so it's answered in the talk as on the hail wheel.
	 */
	static final String ANSWER = LOCAL + "answer.";
	/**
	 * (Andy's pick b1, 2026-12-15) A conversation of theirs left unfinished ({@link TalkThreadsClient}): a slice of its own on
	 * the first ring, "Matter", that takes it up again.
	 */
	static final String MATTER = LOCAL + "matter";
	/**
	 * Most options on a ring past the first, before More... and Back (the first is kept to the reply, Quests, the topics and
	 * Take your leave). Andy's pick t2 (2026-12-25): "5, then More, then Leave", as the list shows at once ({@link TalkList}).
	 */
	public static final int PER_RING = TalkList.PER_PAGE;
	/** The lock-on's acts that MCA's talk has nothing like, by topic: on the wheel too. */
	static final List<Hails.Act> HAILS = List.of(Hails.Act.COMPLIMENT, Hails.Act.ENCOURAGE, Hails.Act.TEASE, Hails.Act.ANTAGONIZE,
		Hails.Act.MOCK, Hails.Act.RUDE_GESTURE, Hails.Act.LAUGH);
	/** (Andy's pick t4) The lock-on's calming acts: on the wheel under Calm while the lock-on offers them (there's tension). */
	static final List<Hails.Act> CALMING = List.of(Hails.Act.DEFUSE, Hails.Act.APOLOGISE, Hails.Act.STAND_DOWN, Hails.Act.CONFESS);
	/** Answers (less our {@code jaymoskingdoms_}) and buttons by topic; anything else goes under More. */
	static final Map<String, String> TOPIC_OF = new java.util.HashMap<>();

	static {
		topic("friendly", "chat", "handshake", "hail.compliment", "hail.encourage");
		// (Andy's pick t2) Reply: what answers them
		topic("reply", "thank", "thank_fed", "apologize", "apologise", "clear_air");
		topic("calm", "hail.defuse", "hail.apologise", "hail.stand_down", "hail.confess");
		topic("funny", "joke", "rock_paper_scissor", "story", "hail.tease");
		topic("know", "name", "whats_up", "rumors", "stars", "tail", "blood", "magic", "gift", "alchemy", "old_adventures", "fishing",
			"training", "work", "doing", "school", "valor", "boxing", "word", "tribe_mood", "pedlar_captains", "ranger_hunt", "rescue", "ask_after", "tides", "bound",
			"storm_chaser", "druid_wild", "pay_news", "far_places");
		// (Andy's pick t3) Ask: Ask of them... and the Family Tree straight on its ring
		topic("ask", FAMILY, INTERACT);
		topic("close", "hug", "flirt", "kiss", "procreate", "procreate_engaged", "adopt", "solmere_where", "divorcePapers", "divorceInitiate", "newborn");
		topic("mean", "hail.antagonize", "hail.mock", "hail.rude_gesture", "hail.laugh", "accuse", "thief");
		topic("favours", "hire", "stay", "banking", "bargain", "errands", "discipline", "drill", "bout", "duel", "valor_spar", "trial",
			"kings_trial", "audience", "tribute", "enchanted_tack", "revive_horse", "hunt", "ranger_way", "pedlar_wares", "sworn_raid",
			"sworn_spy", "haven_vouch", "leaf_cloak", "bone_charm", "ask_drink", "feud_duel");
	}

	private static void topic(String topic, String... answers) {
		for (String a : answers) {
			TOPIC_OF.put(a, topic);
		}
	}

	/** The topic a first-ring spoke goes under. */
	static String topicOf(String spoke) {
		if (spoke.startsWith(ANSWER) || Replies.is(spoke)) {
			return "reply";
		}
		String id = local(spoke) ? spoke.substring(LOCAL.length()) : spoke.startsWith("jaymoskingdoms_") ? spoke.substring("jaymoskingdoms_".length()) : spoke;
		return TOPIC_OF.getOrDefault(id, "more");
	}

	/** The tree a topic is part of. */
	static String treeOf(String topic) {
		for (Map.Entry<String, List<String>> e : TREE_PARTS.entrySet()) {
			if (e.getValue().contains(topic)) {
				return e.getKey();
			}
		}
		return "ask";
	}

	/**
	 * (Andy's pick t8) A spoke's colour: its tree's. (Andy 2026-12-25) The positive simple reply is plain, the negative one
	 * red, wherever they stand.
	 */
	public static int accent(String spoke) {
		if (Replies.negative(spoke)) {
			return TreeWheel.NO;
		}
		if (Replies.simpleReply(spoke)) {
			return 0;
		}
		if (spoke.startsWith(TREE)) {
			return treeAccent(spoke.substring(TREE.length()));
		}
		if (spoke.equals(LOCAL + QUESTS)) {
			return TreeWheel.QUESTS;
		}
		if (spoke.equals(MATTER)) {
			return TreeWheel.MATTER;
		}
		if (spoke.equals(Conversations.GOODBYE)) {
			return TreeWheel.LEAVE;
		}
		if (withheldSpoke(spoke)) {
			String way = spoke.substring(WITHHELD.length());
			return way.equals("press") || way.equals("leave") ? TreeWheel.LEAVE : way.equals("let_be") || way.equals("mine") || way.equals("bow")
				|| way.equals("sorry") ? TreeWheel.RELATIONS : way.equals("coin") || way.equals("offer") || way.equals("promise") ? TreeWheel.FAVOURS
				: TreeWheel.REPLY;
		}
		if (introduction(spoke)) {
			return spoke.equals(INTRODUCE_CONFRONT) || spoke.equals(NO_BUSINESS) ? TreeWheel.LEAVE : spoke.equals(INTRODUCE_WARM) ? TreeWheel.RELATIONS
				: TreeWheel.REPLY;
		}
		return treeAccent(treeOf(spoke.startsWith(TOPIC) ? spoke.substring(TOPIC.length()) : topicOf(spoke)));
	}

	/** The colour of the ring open now. */
	public static int ringAccent() {
		return openTree != null ? treeAccent(openTree) : openTopic != null ? treeAccent(treeOf(openTopic)) : TreeWheel.PLAIN;
	}

	static int treeAccent(String tree) {
		return switch (tree) {
			case "reply" -> TreeWheel.REPLY;
			case "ask" -> TreeWheel.ASK;
			case "relations" -> TreeWheel.RELATIONS;
			case "favours" -> TreeWheel.FAVOURS;
			default -> TreeWheel.PLAIN;
		};
	}

	/**
	 * (Andy's pick t8) Whether the ring last made ({@link #spokes}) is a first ring, drawn as slices with Leave in the middle:
	 * the trees, or a stranger's introductions.
	 */
	public static boolean sliced() {
		return rootRing;
	}

	/** Whether there's somewhere for right click or Backspace to go back to (a tree, a topic, a page, More...'s next spokes). */
	public static boolean canGoBack(InteractScreen s) {
		forScreen(s);
		return !froms.isEmpty() || openTopic != null || openTree != null || !MAIN.equals(s.getActiveScreen());
	}

	/** The tree open (null: the first ring), the topic open in it (null: the tree's own ring), and where a ring past {@link #PER_RING} is shown from. */
	private static @Nullable String openTree;
	private static @Nullable String openTopic;
	/** The last ring made was a first ring ({@link #sliced}). */
	private static boolean rootRing;
	private static int from, chunk;
	private static final Deque<Integer> froms = new ArrayDeque<>();
	/** The ring last shown (page, question, topic): a new one starts from its first spokes. */
	private static String ringKey = "";

	/** The screen this is for (one villager screen is open at a time). */
	private static @Nullable InteractScreen screen;
	/** The laid-out page's buttons that are spokes now (hidden from the column), and the main page's that go on Ask. */
	private static final List<AbstractWidget> page = new ArrayList<>();
	private static final Map<String, Spoke> askExtras = new LinkedHashMap<>();
	/** The rings walked through, for Back. */
	private static final Deque<String> trail = new ArrayDeque<>();
	/** The talk has been asked for (it starts once, when the screen first lays out for one you know). */
	private static boolean talkAsked;
	/** The main page's Trade, when this villager offers it: kept in the column on every page ({@link #laidOut}). */
	private static @Nullable MCAButton trade;
	/** What the villager last said in the talk box: the reply spoke answers it ({@link Replies}). */
	private static @Nullable Component said;

	/** One of the main page's buttons kept for the Ask ring: MCA's button and its label. */
	private record Spoke(MCAButton button, Component label) {
	}

	private TalkFirst() {
	}

	/** Whether {@code answer} is one of ours rather than one of MCA's dialogue answers. */
	public static boolean local(@Nullable String answer) {
		return answer != null && answer.startsWith(LOCAL);
	}

	private static void forScreen(InteractScreen s) {
		if (screen != s) {
			screen = s;
			page.clear();
			askExtras.clear();
			trail.clear();
			talkAsked = false;
			trade = null;
			openTopic = null;
			openTree = null;
			ringKey = "";
			// (Andy 2026-11-27) back on the wheel after a reply: the reply spoke answers what they last said
			said = DialogueCinematic.lastLine(((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity().getId());
		}
	}

	/** The Judge, the Keeper, a master: one of Powers' Z Fighter characters, with their own trimmed talk. */
	static boolean special(Entity v) {
		return v.getAttached(ZFighterFolk.PART) != null;
	}

	/**
	 * One you haven't been introduced to (and not one of those, who are never shown the stranger's page; nor a cheerful or
	 * kindhearted one, who talks with you straight away and gives their name as it starts, {@code Temperaments#forward}).
	 */
	static boolean stranger(Entity v) {
		return !Introductions.knownHere(v) && !special(v) && !com.jaymoskingdoms.Temperaments.forward(v) && !easedHere(v);
	}

	/** (Andy's refusal picks c1) You let {@code v} be today: the talk carries on without names. */
	static boolean easedHere(Entity v) {
		net.minecraft.world.entity.player.Player me = Introductions.viewer.get();
		if (me == null) {
			return false;
		}
		Long at = LET_BE.get(v.getUUID());
		return Withholding.eased(me, v) || at != null && me.level().getGameTime() - at < Withholding.DAY && !Introductions.knows(me, v);
	}

	/** (Andy's refusal picks n1) {@code v} kept their name from you today: the refused spokes stand in for the introductions. */
	private static List<String> withheld(Entity v) {
		net.minecraft.world.entity.player.Player me = Introductions.viewer.get();
		Withholding.Mark m = Withholding.mark(me, v);
		List<String> out = new ArrayList<>();
		if (m == null) {
			return out;
		}
		if (m.has(Withholding.NO_TONGUE)) {
			// (w2) gestures only
			out.add(WITHHELD + Withholding.Way.BOW.key());
			out.add(OFFER);
			out.add(WITHHELD_LEAVE);
			return out;
		}
		out.add(WITHHELD + Withholding.Way.LET_BE.key());
		if (m.call().isEmpty()) {
			out.add(WITHHELD + Withholding.Way.CALL.key());
		}
		if (m.has(Withholding.OUTLAW)) {
			// (w1) an outlaw's own
			if (!m.has(Withholding.PROMISED)) {
				out.add(WITHHELD + Withholding.Way.PROMISE.key());
			}
			out.add(WITHHELD + Withholding.Way.DEED.key());
		} else {
			out.add(WITHHELD + Withholding.Way.TAKE.key());
			if (m.has(Withholding.TOLD) && "grudge".equals(m.reason())) {
				out.add(WITHHELD + Withholding.Way.SORRY.key());
			}
			if (!m.has(Withholding.MINE)) {
				out.add(WITHHELD + Withholding.Way.MINE.key());
			}
			if (!m.voucher().isEmpty()) {
				out.add(WITHHELD + Withholding.Way.VOUCH.key());
			}
		}
		if (m.has(Withholding.PURSE)) {
			out.add(WITHHELD + Withholding.Way.COIN.key());
		}
		out.add(WITHHELD + Withholding.Way.PRESS.key());
		out.add(WITHHELD_LEAVE);
		return out;
	}

	/** Whether {@code spoke} is one of the refused wheel's. */
	static boolean withheldSpoke(String spoke) {
		return spoke.startsWith(WITHHELD);
	}

	/**
	 * MCA (and our page mixins) laid out {@code layout}: its buttons become spokes and leave the column, except Trade on
	 * the main page; the main page gets Gift beside it ({@code add}, unless it's one of the special characters); and the
	 * talk starts the first time the main page is laid out for one you know.
	 *
	 * <p>Andy (2026-12-12 clip: Gift and Trade went from the column while Ask of them... and Ask the Way were open) Gift and
	 * Trade are the two buttons that stay, so every other page of the talk gets them too, where MCA's own column stood: Gift
	 * as on the main page, and Trade as the main page had it (when this villager offers it).
	 */
	public static void laidOut(InteractScreen s, String layout, List<? extends GuiEventListener> children, java.util.function.Consumer<AbstractWidget> addGift) {
		forScreen(s);
		page.clear();
		boolean main = MAIN.equals(layout);
		if (main) {
			askExtras.clear();
			trail.clear();
		}
		AbstractWidget talk = null, trade = null, anchor = null;
		for (GuiEventListener l : children) {
			if (!(l instanceof McaButtonExAccessor ex) || !(l instanceof AbstractWidget w)) {
				continue;
			}
			MCAButton b = ex.jaymoskingdoms$apiButton();
			String id = b.identifier();
			if (main && id.equals(TALK)) {
				talk = w;
			}
			if (main && id.equals(TRADE)) {
				trade = w;
				TalkFirst.trade = w.visible ? b : null;
				continue;
			}
			if (!id.equals(BACK_ARROW) && (anchor == null || w.getY() < anchor.getY())) {
				// (the column's top: where Gift goes on a page past the main one)
				anchor = w;
			}
			if (w.visible && !id.equals(BACK_ARROW) && !id.equals(TALK) && !id.equals(GIFT)) {
				if (main && TO_ASK.contains(id)) {
					if (w.active) {
						askExtras.put(id, new Spoke(b, w.getMessage()));
					}
				} else {
					page.add(w);
				}
			}
			w.visible = false;
		}
		Entity v = ((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity();
		if (main && talk != null && !special(v)) {
			gift(s, talk, addGift);
			if (trade != null && trade.visible) {
				trade.setY(talk.getY() + talk.getHeight() + 1);
			}
		} else if (!main && anchor != null) {
			// (Andy 2026-12-12) the other pages keep Gift and Trade in the column too
			int y = anchor.getY();
			if (!special(v)) {
				gift(s, anchor, addGift);
				y += anchor.getHeight() + 1;
			}
			MCAButton tradeButton = TalkFirst.trade;
			if (tradeButton != null) {
				addGift.accept(net.minecraft.client.gui.components.Button.builder(Component.translatable(TRADE), b -> press(s, tradeButton))
					.bounds(anchor.getX(), y, anchor.getWidth(), anchor.getHeight()).build());
			}
		}
		if (main && !talkAsked && !stranger(v) && v instanceof VillagerEntityMCA) {
			talkAsked = true;
			Network.sendToServer(new InteractionDialogueInitMessage(v.getUUID()));
		}
	}

	/** Our Gift button, where {@code anchor} (a button of MCA's column) stands: pressed as MCA's own Gift. */
	private static void gift(InteractScreen s, AbstractWidget anchor, java.util.function.Consumer<AbstractWidget> add) {
		add.accept(net.minecraft.client.gui.components.Button.builder(Component.translatable(GIFT), b -> press(s,
				new MCAButton(GIFT, "", 0, 0, 0, 0, anchor.getWidth(), anchor.getHeight(), false, false, "", false, false)))
			.bounds(anchor.getX(), anchor.getY(), anchor.getWidth(), anchor.getHeight()).build());
	}

	/**
	 * The spokes for the wheel now: on the main page our own first (Family Tree, Ask of them...) and then MCA's answers to
	 * {@code question} (null while there's no talk yet); on any other page its buttons and Back. Empty: no wheel.
	 */
	public static List<String> spokes(InteractScreen s, @Nullable String question, @Nullable List<String> answers) {
		forScreen(s);
		String key = s.getActiveScreen() + "|" + question + "|" + openTree + "|" + openTopic;
		if (!key.equals(ringKey)) {
			ringKey = key;
			from = 0;
			froms.clear();
		}
		rootRing = false;
		List<String> all = ring(s, question, answers);
		return rootRing ? all : fit(all);
	}

	/** {@code all} kept to {@link #PER_RING}: from {@link #from}, with More... to the rest and Back (to the last). */
	private static List<String> fit(List<String> all) {
		boolean back = !all.isEmpty() && all.getLast().equals(BACK);
		List<String> items = back ? all.subList(0, all.size() - 1) : all;
		boolean needBack = back || !froms.isEmpty();
		int room = PER_RING;
		int start = Math.min(from, Math.max(0, items.size() - 1));
		List<String> out = new ArrayList<>();
		if (items.size() - start <= room) {
			out.addAll(items.subList(start, items.size()));
			chunk = out.size();
		} else {
			chunk = room;
			out.addAll(items.subList(start, start + chunk));
			out.add(MORE);
		}
		if (needBack) {
			out.add(BACK);
		}
		return out;
	}

	/** The whole ring now, before {@link #fit}. */
	private static List<String> ring(InteractScreen s, @Nullable String question, @Nullable List<String> answers) {
		McaInteractScreenAccessor interact = (McaInteractScreenAccessor) s;
		List<String> out = new ArrayList<>();
		if (interact.jaymoskingdoms$giftMode()) {
			return out;
		}
		Entity v = interact.jaymoskingdoms$villager().asEntity();
		page.removeIf(w -> !s.children().contains(w));
		if (!MAIN.equals(s.getActiveScreen())) {
			for (AbstractWidget w : page) {
				if (w.active) {
					out.add(LOCAL + ((McaButtonExAccessor) w).jaymoskingdoms$apiButton().identifier());
				}
			}
			if (ASK.equals(s.getActiveScreen())) {
				for (String id : askExtras.keySet()) {
					out.add(LOCAL + id);
				}
			}
			out.add(BACK);
			return out;
		}
		// held down for questioning, or the Elder's offer to one of the Nightborn: only those answers
		boolean questioned = answers != null && !answers.isEmpty()
			&& (Questioning.ANSWERS.containsAll(answers) || NightbornBlood.ANSWERS.containsAll(answers));
		if (answers != null && MAIN.equals(question) && answers.stream().anyMatch(OpenTopics::isAnswer)) {
			// (Andy 2026-12-09) something's open between you ("Who let you in?"): only your answers to it, Change the
			// subject last of them, until it's closed (strangers too: it has to be answered before introductions)
			answers.stream().filter(a -> OpenTopics.isAnswer(a) && !a.equals(OpenTopics.DROP)).forEach(out::add);
			if (answers.contains(OpenTopics.DROP)) {
				out.add(OpenTopics.DROP);
			}
			out.add(Conversations.GOODBYE);
			return out;
		}
		if (stranger(v) && !questioned) {
			// (Andy 2026-12-15) one you've not been introduced to can still have something to say to you first (thanks for
			// getting them up): its answers stand on the stranger's ring too
			for (int option : AskHails.answers(v.getId())) {
				out.add(ANSWER + option);
			}
			if (Withholding.refused(Introductions.viewer.get(), v)) {
				// (Andy's refusal picks n1, n2) they've said no: what fits a no, never the introductions again
				rootRing = true;
				out.addAll(withheld(v));
				return out;
			}
			if (asksBusiness(v)) {
				// (Andy, 2026-12-09: "this conversation went nowhere") a suspicious one asked your business before your name:
				// the wheel answers that (another introduction only got the question again)
				rootRing = true;
				out.add(BUSINESS);
				out.add(NO_BUSINESS);
				out.add(INTRODUCE_CONFRONT);
				return out;
			}
			// (Andy: "no options but gift trade or introduce"; 2026-12-07: friendly, neutral and confrontational)
			rootRing = true;
			out.add(INTRODUCE_WARM);
			out.add(INTRODUCE);
			out.add(INTRODUCE_CONFRONT);
			return out;
		}
		if (talkAsked && question == null) {
			// their first words aren't in yet
			return out;
		}
		if (answers != null && MAIN.equals(question) && !questioned) {
			// (Andy 2026-12-01) the first ring branches by topic; (Andy 2026-12-09, picks t1 to t7) and the topics by tree
			List<String> items = new ArrayList<>();
			// (what they've just asked or offered you, and the reply to their last line: first in Reply)
			for (int option : AskHails.answers(v.getId())) {
				items.add(ANSWER + option);
			}
			String topic = topic();
			// (Andy 2026-12-25) the two simple replies, first on the first list; never to the Judge, the Keeper or a master
			// (their own trimmed talk), nor to words in a tongue you don't know (a shrug answers those)
			boolean simple = !special(v) && !Replies.FOREIGN.equals(topic);
			if (!special(v) && !Replies.NONE.equals(topic) && !Replies.GIFT.equals(topic)) {
				// (Andy 2026-12-17) not to their answer to your last reply: there's nothing new in it to answer; (Andy 2026-12-25)
				// nor to a gift, which the simple thank-you answers
				items.add(Replies.answer(topic));
			}
			if (simple && said != null) {
				// (Andy 2026-12-25, pick r1) Say that again, last in Reply
				items.add(Replies.answer(Replies.AGAIN));
			}
			for (AbstractWidget w : page) {
				if (w.active) {
					items.add(LOCAL + ((McaButtonExAccessor) w).jaymoskingdoms$apiButton().identifier());
				}
			}
			items.addAll(answers);
			if (!special(v)) {
				for (Hails.Act act : HAILS) {
					if (!(v instanceof net.minecraft.world.entity.LivingEntity l && l.isBaby()) || act == Hails.Act.COMPLIMENT) {
						items.add(HAIL + act.key());
					}
				}
				for (Hails.Act act : CALMING) {
					if (HailsClient.offers(v.getId(), act)) {
						items.add(HAIL + act.key());
					}
				}
			}
			if (openTopic != null) {
				for (String item : items) {
					if (topicOf(item).equals(openTopic)) {
						out.add(item);
					}
				}
				if (out.size() >= 2) {
					out.add(BACK);
					return out;
				}
				// (what was open has gone to one or none: back to its tree)
				openTopic = null;
				out.clear();
			}
			if (openTree != null) {
				out.addAll(entries(openTree, items));
				if (out.size() >= 2) {
					out.add(BACK);
					return out;
				}
				openTree = null;
				out.clear();
			}
			// the first ring: the two simple replies (Andy 2026-12-25, pick p1), then the trees (one with a single option shows it
			// in its place), Quests, and Leave in the middle
			rootRing = true;
			if (simple) {
				out.add(Replies.simpleAnswer(topic, true));
				out.add(Replies.simpleAnswer(topic, false));
			}
			for (String tree : TREES) {
				List<String> in = entries(tree, items);
				if (in.size() == 1) {
					out.add(in.getFirst());
				} else if (in.size() > 1) {
					out.add(TREE + tree);
				}
			}
			if (TalkThreadsClient.pending(v.getId())) {
				out.add(MATTER);
			}
			if (questsUp(v)) {
				out.add(LOCAL + QUESTS);
			}
			out.add(Conversations.GOODBYE);
			return out;
		}
		if ((question == null || MAIN.equals(question)) && !questioned) {
			if (questsUp(v)) {
				// (Andy 2026-11-27) one with a ! or a ? over them: Quests on the first ring, not only under Ask of them...
				out.add(LOCAL + QUESTS);
			}
			for (AbstractWidget w : page) {
				if (w.active) {
					out.add(LOCAL + ((McaButtonExAccessor) w).jaymoskingdoms$apiButton().identifier());
				}
			}
		}
		if (answers != null) {
			if (MAIN.equals(question) && !questioned && !special(v) && !Replies.NONE.equals(topic())) {
				// (Andy 2026-11-27) "there should always be an option to address what they say": first on the wheel (not their
				// answer to your last reply, Andy 2026-12-17)
				out.addFirst(Replies.answer(topic()));
			}
			out.addAll(answers);
			if (MAIN.equals(question) && !questioned) {
				// (Andy 2026-11-27) the talk goes on till you end it: last on the wheel, take your leave
				out.add(Conversations.GOODBYE);
			}
		}
		return out;
	}

	/**
	 * What {@code tree}'s ring holds of {@code items}: its own options as they are, then each topic under it (Andy's pick
	 * t7: a topic with one option shows that option; one with none isn't there).
	 */
	private static List<String> entries(String tree, List<String> items) {
		List<String> out = new ArrayList<>();
		for (String part : TREE_PARTS.get(tree)) {
			if (part.equals(tree)) {
				String again = null;
				for (String item : items) {
					if (topicOf(item).equals(part)) {
						if (item.equals(Replies.answer(Replies.AGAIN))) {
							again = item;
						} else {
							out.add(item);
						}
					}
				}
				if (again != null) {
					// (Andy's pick r1) Say that again last in Reply
					out.add(again);
				}
				continue;
			}
			String only = null;
			int count = 0;
			for (String item : items) {
				if (topicOf(item).equals(part)) {
					only = item;
					count++;
				}
			}
			if (count == 1) {
				out.add(only);
			} else if (count > 1) {
				out.add(TOPIC + part);
			}
		}
		return out;
	}

	/** Whether Quests goes on the first ring for {@code v}: it's on their main page, and they have a ! or a ? over them. */
	private static boolean questsUp(Entity v) {
		return askExtras.containsKey(QUESTS) && QuestClient.mark(v) != 0;
	}

	/**
	 * (Andy 2026-11-27) The tip for the talk now ({@link QuestTip}): on the first ring, with Quests on it, while the talk is
	 * under way; null for none.
	 */
	public static @Nullable Component questTip(InteractScreen s) {
		forScreen(s);
		if (!MAIN.equals(s.getActiveScreen())) {
			return null;
		}
		Entity v = ((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity();
		return stranger(v) || !questsUp(v) ? null : QuestTip.tip(v);
	}

	/** The villager said {@code text} in the talk box (MCA's question line, or one of ours): the reply spoke answers it. */
	public static void said(InteractScreen s, Component text) {
		forScreen(s);
		said = text;
	}

	/** The topic of what they last said ({@link Replies#topicOf}), from the key MCA picked for it and its words. */
	static String topic() {
		Component line = said;
		if (line == null) {
			return Replies.GENERAL;
		}
		// (a line said again with a sigh round it is still the line it was: Replies#again)
		line = Replies.unwrapAgain(line);
		if (line != topicOf || topic == null) {
			TranslatableContents tc = translatable(line, 0);
			topic = Replies.topicOf(tc == null ? null : key(tc), line.getString());
			topicOf = line;
		}
		return topic;
	}

	/** The topic of {@code line} ({@link Replies#topicOf}), from the key it was sent with and its words. */
	static String lineTopic(Component line) {
		TranslatableContents tc = translatable(line, 0);
		return Replies.topicOf(tc == null ? null : key(tc), line.getString());
	}

	/** The last line's topic, worked out once (the wheel asks every frame). */
	private static @Nullable Component topicOf;
	private static @Nullable String topic;

	/** The first translated part of {@code c} (the line itself, or its parts and arguments). */
	private static @Nullable TranslatableContents translatable(Component c, int depth) {
		if (c.getContents() instanceof TranslatableContents tc) {
			return tc;
		}
		if (depth > 4) {
			return null;
		}
		for (Component part : c.getSiblings()) {
			TranslatableContents tc = translatable(part, depth + 1);
			if (tc != null) {
				return tc;
			}
		}
		return null;
	}

	/**
	 * The line's key: the one MCA's pooled lines resolved it to (e.g. {@code guard.dialogue.main.night/4}, which tells the
	 * creeper warning from the other night lines), when that is a pick of this line's own key; else the key it was sent
	 * with, less MCA's {@code #G..}/{@code #P..} speaker parts.
	 */
	private static String key(TranslatableContents tc) {
		String sent = tc.getKey();
		int hash = sent.lastIndexOf('#');
		String base = hash < 0 ? sent : sent.substring(sent.indexOf('.', hash) + 1);
		String resolved = CommonSpeechManager.INSTANCE.translations.get(tc);
		if (resolved != null && resolved.replaceAll("/\\d+$", "").endsWith(base)) {
			return resolved;
		}
		return base;
	}

	/** A spoke's label. */
	public static Component label(String spoke) {
		if (spoke.equals(BACK)) {
			return Component.translatable("gui.jaymoskingdoms.talk.back");
		}
		if (spoke.equals(INTRODUCE)) {
			return Component.translatable("gui.jaymoskingdoms.introduce");
		}
		if (spoke.equals(INTRODUCE_WARM)) {
			return Component.translatable("gui.jaymoskingdoms.introduce.warm");
		}
		if (spoke.equals(BUSINESS)) {
			return Component.translatable("dialogue.main." + TemperamentWays.BUSINESS);
		}
		if (spoke.equals(NO_BUSINESS)) {
			return Component.translatable("dialogue.main." + TemperamentWays.NO_BUSINESS);
		}
		if (spoke.equals(INTRODUCE_CONFRONT)) {
			Component heard = screen == null ? null : SpeechBubbles.lastHeard(((McaInteractScreenAccessor) screen).jaymoskingdoms$villager().asEntity().getId());
			return heard == null ? Component.translatable("gui.jaymoskingdoms.introduce.confront")
				: Component.translatable("gui.jaymoskingdoms.introduce.confront.quote", clip(heard.getString(), QUOTE_LABEL));
		}
		if (spoke.equals(MORE)) {
			return Component.translatable("gui.jaymoskingdoms.talk.more");
		}
		if (withheldSpoke(spoke)) {
			String way = spoke.substring(WITHHELD.length());
			if (way.equals(Withholding.Way.VOUCH.key()) && screen != null) {
				Withholding.Mark m = Withholding.mark(Introductions.viewer.get(), ((McaInteractScreenAccessor) screen).jaymoskingdoms$villager().asEntity());
				return Component.translatable("gui.jaymoskingdoms.talk.withheld.vouch", m == null ? "" : m.voucherName());
			}
			return Component.translatable("gui.jaymoskingdoms.talk.withheld." + way);
		}
		if (spoke.startsWith(TOPIC)) {
			return Component.translatable("gui.jaymoskingdoms.talk.topic." + spoke.substring(TOPIC.length()));
		}
		if (spoke.startsWith(TREE)) {
			return Component.translatable("gui.jaymoskingdoms.talk.tree." + spoke.substring(TREE.length()));
		}
		if (spoke.startsWith(HAIL)) {
			return Component.translatable("hail.jaymoskingdoms.act." + spoke.substring(HAIL.length()));
		}
		if (spoke.equals(MATTER)) {
			return Component.translatable("gui.jaymoskingdoms.talk.matter");
		}
		if (spoke.startsWith(ANSWER) && screen != null) {
			return AskHails.label(((McaInteractScreenAccessor) screen).jaymoskingdoms$villager().asEntity().getId(), answerIndex(spoke));
		}
		if (!local(spoke)) {
			// (an MCA answer: its words are its question's, McaDialogueBoxMixin's to look up; never its raw id)
			return Component.translatable("dialogue.main." + spoke);
		}
		String id = spoke.substring(LOCAL.length());
		if (id.equals(INTERACT)) {
			return Component.translatable("gui.jaymoskingdoms.talk.ask");
		}
		Spoke extra = askExtras.get(id);
		if (extra != null) {
			return extra.label();
		}
		for (AbstractWidget w : page) {
			if (((McaButtonExAccessor) w).jaymoskingdoms$apiButton().identifier().equals(id)) {
				return w.getMessage();
			}
		}
		return Component.translatable(id);
	}

	/**
	 * A new question in the talk (MCA's answer to a pick). (Andy's pick t12) The wheel opens again on the ring you were last
	 * in, so a run of questions takes a click each; a ring that has emptied falls back to its tree, then the first ring.
	 */
	public static void newQuestion() {
		from = 0;
		froms.clear();
	}

	/**
	 * A spoke picked: Back, More..., a topic, one of the lock-on's acts, the introduction, or the MCA button it stands for,
	 * pressed as that button was.
	 */
	public static void pick(InteractScreen s, String spoke) {
		forScreen(s);
		Entity v = ((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity();
		if (spoke.equals(BACK)) {
			if (!froms.isEmpty()) {
				// back to the ring's last spokes
				from = froms.pop();
				return;
			}
			if (openTopic != null && MAIN.equals(s.getActiveScreen())) {
				// (out of a topic: to its tree's ring, if that ring has more than this topic on it)
				openTopic = null;
				return;
			}
			if (openTree != null && MAIN.equals(s.getActiveScreen())) {
				openTree = null;
				return;
			}
			s.setLayout(trail.isEmpty() ? MAIN : trail.pop());
			return;
		}
		if (spoke.equals(MORE)) {
			froms.push(from);
			from += chunk;
			return;
		}
		if (spoke.startsWith(TREE)) {
			openTree = spoke.substring(TREE.length());
			openTopic = null;
			return;
		}
		if (spoke.startsWith(TOPIC)) {
			// (a topic straight off the first ring, its tree holding nothing else: Back goes back to the first ring)
			openTopic = spoke.substring(TOPIC.length());
			return;
		}
		if (spoke.startsWith(HAIL)) {
			// (Andy 2026-12-01) said as from the lock-on: they answer over their head, and in the box
			Hails.Act act = Hails.Act.of(spoke.substring(HAIL.length()));
			if (act != null) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new Hails.Hail(v.getId(), act.ordinal()));
			}
			return;
		}
		if (spoke.equals(MATTER)) {
			// (Andy's pick b1) back to what was left unfinished: they put it to you again, its answers first on Reply
			DialogueCinematic.mine(Component.translatable("gui.jaymoskingdoms.talk.matter.i_say"));
			TalkThreadsClient.resume(v.getId());
			return;
		}
		if (spoke.startsWith(ANSWER)) {
			// (Andy 2026-12-09) an answer to their question or offer: what you say for it (never the words on it: SaidLines),
			// then the server does what it does and they answer in the box
			int option = answerIndex(spoke);
			Component shown = AskHails.label(v.getId(), option);
			Component said = com.jaymoskingdoms.SaidLines.of(shown);
			if (!com.jaymoskingdoms.SaidLines.turnsBack(shown)) {
				DialogueCinematic.mine(said != null ? said : shown);
			}
			AskHails.answer(v.getId(), option);
			return;
		}
		if (withheldSpoke(spoke)) {
			pickWithheld(s, v, spoke);
			return;
		}
		if (introduction(spoke)) {
			// what you say, in the box under your name; then they answer
			DialogueCinematic.mine(introLine(v, spoke));
			TIMES.merge(v.getUUID() + "/" + spoke, 1, Integer::sum);
			if (TIMES.size() > 512) {
				TIMES.clear();
			}
			if (spoke.equals(INTRODUCE_CONFRONT)) {
				SpeechBubbles.forgetHeard(v.getId());
			}
			Network.sendToServer(new InteractionDialogueMessage(v.getUUID(), MAIN, answerOf(spoke)));
			return;
		}
		String id = spoke.substring(LOCAL.length());
		if (id.equals(QUESTS)) {
			QuestTip.picked();
		}
		Spoke extra = askExtras.get(id);
		MCAButton button = extra != null ? extra.button() : null;
		for (AbstractWidget w : page) {
			MCAButton b = ((McaButtonExAccessor) w).jaymoskingdoms$apiButton();
			if (button == null && b.identifier().equals(id)) {
				button = b;
			}
		}
		if (button == null) {
			return;
		}
		String before = s.getActiveScreen();
		press(s, button);
		if (net.minecraft.client.Minecraft.getInstance().gui.screen() == s && !before.equals(s.getActiveScreen())) {
			trail.push(before);
		}
	}

	/**
	 * (Andy 2026-12-11: "they should show a single word topic for the section") The one word on {@code spoke}'s slice of
	 * the first ring: a tree's name, Quests, the stranger's way of meeting them, or for one option standing in its tree's
	 * place, its tree's name.
	 */
	public static Component word(String spoke) {
		if (spoke.startsWith(TREE)) {
			return label(spoke);
		}
		if (spoke.equals(LOCAL + QUESTS)) {
			return label(spoke);
		}
		if (introduction(spoke) || spoke.equals(MATTER)) {
			return Component.translatable("gui.jaymoskingdoms.talk.word." + spoke.substring(LOCAL.length()));
		}
		if (withheldSpoke(spoke)) {
			return label(spoke);
		}
		String topic = spoke.startsWith(TOPIC) ? spoke.substring(TOPIC.length()) : topicOf(spoke);
		return Component.translatable("gui.jaymoskingdoms.talk.tree." + treeOf(topic));
	}

	/**
	 * (Andy 2026-12-11: "then extend out with a vanilla button") Whether {@code spoke}'s slice has a button out of it with the
	 * option's whole label: false for a slice that is only its word (a tree, Quests). The label is the talk box's to word
	 * ({@code McaDialogueBoxMixin}): an MCA answer's words come from the question it answers, which {@link #label} can't see.
	 */
	public static boolean button(String spoke) {
		return !spoke.startsWith(TREE) && !spoke.equals(LOCAL + QUESTS);
	}

	/** Whether picking {@code spoke} opens more options (a tree, Quests, a topic, More...) rather than doing or saying something. */
	public static boolean opens(String spoke) {
		return spoke.startsWith(TREE) || spoke.startsWith(TOPIC) || spoke.equals(MORE) || spoke.equals(LOCAL + QUESTS);
	}

	/** The answer's place in their question, for an {@link #ANSWER} spoke. */
	static int answerIndex(String spoke) {
		try {
			return Integer.parseInt(spoke.substring(ANSWER.length()));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Whether {@code spoke} is one of the stranger's spokes: the three introductions, or an answer to a suspicious one's question. */
	static boolean introduction(String spoke) {
		return spoke.equals(INTRODUCE) || spoke.equals(INTRODUCE_WARM) || spoke.equals(INTRODUCE_CONFRONT) || spoke.equals(BUSINESS)
			|| spoke.equals(NO_BUSINESS);
	}

	/** The MCA {@code main} answer a stranger's spoke sends. */
	static String answerOf(String spoke) {
		return spoke.equals(INTRODUCE_WARM) ? IntroTones.WARM : spoke.equals(INTRODUCE_CONFRONT) ? IntroTones.CONFRONT
			: spoke.equals(BUSINESS) ? TemperamentWays.BUSINESS : spoke.equals(NO_BUSINESS) ? TemperamentWays.NO_BUSINESS
			: Introductions.INTRODUCE;
	}

	/**
	 * Whether {@code v} is waiting on your business before they'll give their name (a suspicious one asked it,
	 * {@code TemperamentWays}): the last thing you heard them say was that question.
	 */
	static boolean asksBusiness(Entity v) {
		Component heard = SpeechBubbles.lastHeard(v.getId());
		return LastWords.keyed(heard, "ways.suspicious.ask.") || LastWords.keyed(heard, "ways.suspicious.again.");
	}

	/**
	 * What you say for a stranger's spoke: worded by your blood or class where a line is written for it
	 * ({@link TalkWheel#line}). Andy (2026-12-09): "the player should always actually say something different than what is
	 * written". Confront takes up what you heard them say in words of your own, never their words read back off the spoke
	 * ({@link #CONFRONT_HEARD} ways); and a spoke picked again with the same person says something new
	 * ({@link #AGAIN} more ways, in turn), so nothing is said twice running.
	 */
	static Component introLine(Entity v, String spoke) {
		String answer = answerOf(spoke);
		int times = TIMES.getOrDefault(v.getUUID() + "/" + spoke, 0);
		if (spoke.equals(INTRODUCE_CONFRONT) && SpeechBubbles.lastHeard(v.getId()) != null) {
			int start = Math.floorMod(v.getUUID().hashCode(), CONFRONT_HEARD);
			return Component.translatable("talkwheel.jaymoskingdoms." + IntroTones.CONFRONT + ".heard." + (start + times) % CONFRONT_HEARD);
		}
		if (times > 0) {
			String again = "talkwheel.jaymoskingdoms." + answer + ".again.";
			if (net.minecraft.locale.Language.getInstance().has(again + "0")) {
				return Component.translatable(again + (times - 1) % AGAIN);
			}
		}
		Component line = TalkWheel.line(answer);
		return line != null ? line : label(spoke);
	}

	/**
	 * (Andy's refusal picks) A refused spoke picked: what you say for it (in your own words, never the button's: Andy's rule
	 * of 2026-12-09), then the server does it ({@link Withholding#pick}). Something offered opens MCA's Gift; Leave bids them
	 * goodbye.
	 */
	private static void pickWithheld(InteractScreen s, Entity v, String spoke) {
		String way = spoke.substring(WITHHELD.length());
		if (spoke.equals(OFFER)) {
			press(s, new MCAButton(GIFT, "", 0, 0, 0, 0, 0, 0, false, false, "", false, false));
			return;
		}
		int times = TIMES.merge(v.getUUID() + "/" + spoke, 1, Integer::sum) - 1;
		if (TIMES.size() > 512) {
			TIMES.clear();
		}
		Withholding.Mark m = Withholding.mark(Introductions.viewer.get(), v);
		String said = way.equals("press") && m != null && m.has(Withholding.OUTLAW) ? "press_outlaw" : way;
		int n = Math.floorMod(v.getUUID().hashCode() + times, WITHHELD_SAID);
		Object arg = way.equals("vouch") && m != null ? m.voucherName()
			: way.equals("mine") && Introductions.viewer.get() != null ? Introductions.viewer.get().getName().getString() : "";
		DialogueCinematic.mine(Component.translatable("talkwheel.jaymoskingdoms.withheld." + said + "." + n, arg));
		if (way.equals("leave")) {
			Network.sendToServer(new InteractionDialogueMessage(v.getUUID(), MAIN, Conversations.GOODBYE));
			return;
		}
		if (way.equals(Withholding.Way.LET_BE.key())) {
			// (the talk carries on without names: MCA's main menu comes back with their answer)
			LET_BE.put(v.getUUID(), v.level().getGameTime());
			talkAsked = true;
		}
		Network.sendToServer(new InteractionDialogueMessage(v.getUUID(), MAIN, Withholding.PREFIX + way));
	}

	/** {@code s} cut to {@code max} characters at a word, with "..." if cut. */
	static String clip(String s, int max) {
		s = s.strip();
		if (s.length() <= max) {
			return s;
		}
		int cut = s.lastIndexOf(' ', max);
		return s.substring(0, cut > max / 2 ? cut : max) + "...";
	}

	private static void press(InteractScreen s, MCAButton button) {
		((McaInteractScreenAccessor) s).jaymoskingdoms$press(button);
	}
}
