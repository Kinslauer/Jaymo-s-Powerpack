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
	 * An answer to what they've just asked or offered you ({@link AskHails}: an offer of food, help, a quest put to you):
	 * this, then the answer's place in it. Andy (2026-12-09: "I also tried to reply to his offer for help and couldnt"):
	 * first on the wheel while it waits on you, so it's answered in the talk as on the hail wheel.
	 */
	static final String ANSWER = LOCAL + "answer.";
	/** Most spokes on a ring past the first (the first is kept to the reply, Quests, the topics and Take your leave). */
	public static final int PER_RING = 8;
	/** The lock-on's acts that MCA's talk has nothing like, by topic: on the wheel too. */
	static final List<Hails.Act> HAILS = List.of(Hails.Act.COMPLIMENT, Hails.Act.ENCOURAGE, Hails.Act.TEASE, Hails.Act.ANTAGONIZE,
		Hails.Act.MOCK, Hails.Act.RUDE_GESTURE, Hails.Act.LAUGH);
	/** Answers (less our {@code jaymoskingdoms_}) and buttons by topic; anything else goes under More. */
	static final Map<String, String> TOPIC_OF = new java.util.HashMap<>();

	static {
		topic("friendly", "chat", "handshake", "thank", "thank_fed", "ask_after", "apologize", "apologise", "clear_air", "hail.compliment", "hail.encourage");
		topic("funny", "joke", "rock_paper_scissor", "story", "hail.tease");
		topic("know", "name", "whats_up", "rumors", "stars", "tail", "blood", "magic", "gift", "alchemy", "old_adventures", "fishing",
			"training", "work", "school", "valor", "boxing", "word", "tribe_mood", "pedlar_captains", "ranger_hunt", "rescue", FAMILY);
		topic("close", "hug", "flirt", "kiss", "procreate", "procreate_engaged", "adopt", "divorcePapers", "divorceInitiate", "newborn");
		topic("mean", "hail.antagonize", "hail.mock", "hail.rude_gesture", "hail.laugh", "accuse", "thief");
		topic("favours", "hire", "stay", "banking", "bargain", "errands", "discipline", "drill", "bout", "duel", "valor_spar", "trial",
			"kings_trial", "audience", "tribute", "enchanted_tack", "revive_horse", "hunt", "ranger_way", "pedlar_wares", "sworn_raid",
			"sworn_spy", "haven_vouch", "leaf_cloak", "bone_charm", "ask_drink", INTERACT);
	}

	private static void topic(String topic, String... answers) {
		for (String a : answers) {
			TOPIC_OF.put(a, topic);
		}
	}

	/** The topic a first-ring spoke goes under. */
	static String topicOf(String spoke) {
		String id = local(spoke) ? spoke.substring(LOCAL.length()) : spoke.startsWith("jaymoskingdoms_") ? spoke.substring("jaymoskingdoms_".length()) : spoke;
		return TOPIC_OF.getOrDefault(id, "more");
	}

	/** The topic open on the first ring (null: the topics), and where a ring past {@link #PER_RING} is shown from. */
	private static @Nullable String openTopic;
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
			openTopic = null;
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
		return !Introductions.knownHere(v) && !special(v) && !com.jaymoskingdoms.Temperaments.forward(v);
	}

	/**
	 * MCA (and our page mixins) laid out {@code layout}: its buttons become spokes and leave the column, except Trade on
	 * the main page; the main page gets Gift beside it ({@code add}, unless it's one of the special characters); and the
	 * talk starts the first time the main page is laid out for one you know.
	 */
	public static void laidOut(InteractScreen s, String layout, List<? extends GuiEventListener> children, java.util.function.Consumer<AbstractWidget> addGift) {
		forScreen(s);
		page.clear();
		boolean main = MAIN.equals(layout);
		if (main) {
			askExtras.clear();
			trail.clear();
			openTopic = null;
		}
		AbstractWidget talk = null, trade = null;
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
				continue;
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
			AbstractWidget anchor = talk;
			addGift.accept(net.minecraft.client.gui.components.Button.builder(Component.translatable(GIFT), b -> press(s,
					new MCAButton(GIFT, "", 0, 0, 0, 0, anchor.getWidth(), anchor.getHeight(), false, false, "", false, false)))
				.bounds(anchor.getX(), anchor.getY(), anchor.getWidth(), anchor.getHeight()).build());
			if (trade != null && trade.visible) {
				trade.setY(anchor.getY() + anchor.getHeight() + 1);
			}
		}
		if (main && !talkAsked && !stranger(v) && v instanceof VillagerEntityMCA) {
			talkAsked = true;
			Network.sendToServer(new InteractionDialogueInitMessage(v.getUUID()));
		}
	}

	/**
	 * The spokes for the wheel now: on the main page our own first (Family Tree, Ask of them...) and then MCA's answers to
	 * {@code question} (null while there's no talk yet); on any other page its buttons and Back. Empty: no wheel.
	 */
	public static List<String> spokes(InteractScreen s, @Nullable String question, @Nullable List<String> answers) {
		forScreen(s);
		String key = s.getActiveScreen() + "|" + question + "|" + openTopic;
		if (!key.equals(ringKey)) {
			ringKey = key;
			from = 0;
			froms.clear();
		}
		List<String> all = ring(s, question, answers);
		return topics(all) ? all : fit(all);
	}

	/** {@code ring} is the first ring of topics (it's kept whole: the reply, Quests, the topics, Take your leave). */
	private static boolean topics(List<String> ring) {
		return openTopic == null && ring.contains(Conversations.GOODBYE);
	}

	/** {@code all} kept to {@link #PER_RING}: from {@link #from}, with More... to the rest and Back (to the last). */
	private static List<String> fit(List<String> all) {
		boolean back = !all.isEmpty() && all.getLast().equals(BACK);
		List<String> items = back ? all.subList(0, all.size() - 1) : all;
		boolean needBack = back || !froms.isEmpty();
		int room = PER_RING - (needBack ? 1 : 0);
		int start = Math.min(from, Math.max(0, items.size() - 1));
		List<String> out = new ArrayList<>();
		if (items.size() - start <= room) {
			out.addAll(items.subList(start, items.size()));
			chunk = out.size();
		} else {
			chunk = room - 1;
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
			if (asksBusiness(v)) {
				// (Andy, 2026-12-09: "this conversation went nowhere") a suspicious one asked your business before your name:
				// the wheel answers that (another introduction only got the question again)
				out.add(BUSINESS);
				out.add(NO_BUSINESS);
				out.add(INTRODUCE_CONFRONT);
				return out;
			}
			// (Andy: "no options but gift trade or introduce"; 2026-12-07: friendly, neutral and confrontational)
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
			// (Andy 2026-12-01) the first ring branches by topic
			List<String> items = new ArrayList<>();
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
				// (what was open has gone to one or none: back to the topics)
				openTopic = null;
				out.clear();
			}
			// (Andy 2026-12-09) what they've just asked or offered you, answered first
			for (int option : AskHails.answers(v.getId())) {
				out.add(ANSWER + option);
			}
			if (!special(v)) {
				out.add(Replies.answer(topic()));
			}
			if (questsUp(v)) {
				out.add(LOCAL + QUESTS);
			}
			for (String topic : TOPICS) {
				String only = null;
				int count = 0;
				for (String item : items) {
					if (topicOf(item).equals(topic)) {
						only = item;
						count++;
					}
				}
				if (count == 1) {
					out.add(only);
				} else if (count > 1) {
					out.add(TOPIC + topic);
				}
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
			if (MAIN.equals(question) && !questioned && !special(v)) {
				// (Andy 2026-11-27) "there should always be an option to address what they say": first on the wheel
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
		if (line != topicOf || topic == null) {
			TranslatableContents tc = translatable(line, 0);
			topic = Replies.topicOf(tc == null ? null : key(tc), line.getString());
			topicOf = line;
		}
		return topic;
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
		if (spoke.startsWith(TOPIC)) {
			return Component.translatable("gui.jaymoskingdoms.talk.topic." + spoke.substring(TOPIC.length()));
		}
		if (spoke.startsWith(HAIL)) {
			return Component.translatable("hail.jaymoskingdoms.act." + spoke.substring(HAIL.length()));
		}
		if (spoke.startsWith(ANSWER) && screen != null) {
			return AskHails.label(((McaInteractScreenAccessor) screen).jaymoskingdoms$villager().asEntity().getId(), answerIndex(spoke));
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

	/** A new question in the talk (MCA's answer to a pick): the first ring starts on its topics again. */
	public static void newQuestion() {
		openTopic = null;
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
				openTopic = null;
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
		if (spoke.startsWith(TOPIC)) {
			openTopic = spoke.substring(TOPIC.length());
			return;
		}
		if (spoke.startsWith(HAIL)) {
			// (Andy 2026-12-01) said as from the lock-on: they answer over their head, and in the box
			Hails.Act act = Hails.Act.of(spoke.substring(HAIL.length()));
			if (act != null) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new Hails.Hail(v.getId(), act.ordinal()));
			}
			openTopic = null;
			return;
		}
		if (spoke.startsWith(ANSWER)) {
			// (Andy 2026-12-09) an answer to their question or offer: what you say for it (never the words on it: SaidLines),
			// then the server does what it does and they answer in the box
			int option = answerIndex(spoke);
			Component shown = AskHails.label(v.getId(), option);
			Component said = com.jaymoskingdoms.SaidLines.of(shown);
			DialogueCinematic.mine(said != null ? said : shown);
			AskHails.answer(v.getId(), option);
			openTopic = null;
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

	/** The line you'd say for {@code spoke}, shown under the wheel while it's pointed at (null: none written). */
	public static @Nullable Component preview(InteractScreen s, String spoke) {
		if (spoke.startsWith(ANSWER)) {
			return com.jaymoskingdoms.SaidLines.of(AskHails.label(((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity().getId(),
				answerIndex(spoke)));
		}
		if (introduction(spoke)) {
			return introLine(((McaInteractScreenAccessor) s).jaymoskingdoms$villager().asEntity(), spoke);
		}
		return TalkWheel.line(spoke);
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
