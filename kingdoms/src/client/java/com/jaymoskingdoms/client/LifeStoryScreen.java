package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Doppelgangers;
import com.jaymoskingdoms.Flaws;
import com.jaymoskingdoms.GreenskinLife;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.LifeStory;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.RaisedPeoples;
import com.jaymoskingdoms.RoadLocks;
import com.jaymoskingdoms.LifeStory.Answer;
import com.jaymoskingdoms.LifeStory.Question;
import com.jaymoskingdoms.Voices;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.jaymoskingdoms.client.ui.PickerLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.216) The life story ({@link LifeStory}): a newcomer's first screen after MCA's look and name, in place of the
 * heritage and class screens. One question a page, its answers down the right; the left tells the answer pointed at
 * or picked (its picture, the line of your past it writes, and what it gives). An answer that names a realm (a noble
 * family, a banishment, an oath) is followed by a page of the world's realms. The last page reads the whole story
 * back, with the heritage's look to step through and a Mage's first spell or a Sorcerer's element to pick, and "Live
 * this life" seals it. It can't be shut; the answers so far are kept if something else closes it. (0.7.275) "On second
 * thought..." asks whether to skip the story: yes picks every answer at random and turns to the story page, where it
 * can still be changed.
 * (0.7.356) Andy: "this screen should scroll from left to right ... a larger image of the icon beside a larger image of
 * your character in their scenario, built out with all their customizations. I also want this screen to come after the
 * Creator". The road (where you start) is a carousel: one start at a time, its picture large beside you acting it out
 * on a backdrop of that place, stepped through with the arrows, the wheel, the keys or the strip of starts under it.
 * With MCA's creator still to come, the story stops at its last page short of the road; the creator follows, and then
 * this screen opens again on the road alone, with you drawn as the creator made you.
 */
final class LifeStoryScreen extends Screen {
	static final int MAX_W = 820, MAX_H = 560, LIST_ROW = 19, MIN_ROW = 12, HEADER = 24, FOOTER = 24;
	/** The story's accent: an old parchment brown, apart from the heritage teal and the class gold. */
	static final int ACCENT = 0xFFC89A5A;
	/** After "Live this life", how long the story may take to come back before the screen is put up again (ms). */
	static final long LIVE_GRACE_MS = 3000L;
	/** (0.7.304) The first page's rows, by MCA's names (their lang keys): 0 male, 1 female. */
	static final String[] GENDERS = {LifeStory.MALE, LifeStory.FEMALE};
	/** Pixels the story page moves for one notch of the wheel. */
	static final int SCROLL_STEP = 12;
	/** (0.7.269) The pause between two lines the narrator reads, and how long a line is given to start (ms). */
	static final long READ_GAP_MS = 350L, READ_START_MS = 500L;
	/**
	 * (0.7.360) Andy: "'as a child you were....' should be all it says. If players spend more than 10s on this screen then
	 * it plays, 'what kind of child were you?'". A question is read by its title alone; its line underneath only once
	 * the page has stood this long (ms) unanswered. The road's page is only ever its title.
	 */
	static final long SUB_DELAY_MS = 10_000L;
	/** (0.7.275) The skip-the-story ask: its box's size, and the height its words may take (the buttons go under them). */
	static final int ASK_W = 240, ASK_H = 160, ASK_TEXT_H = 70;
	/** (0.7.282) The figure of you at the foot of the left side ({@link StoryFigure}): its most height, and the least room it's drawn in. */
	static final int FIGURE_H = 96, FIGURE_MIN_H = 48;
	/**
	 * (0.7.356) The road's carousel: the arrows' width, the strip of starts under the stage (its height and a cell's
	 * width), the big picture's well and scale, the text column's share of the stage, and how long a turn slides (ms)
	 * and how far (pixels).
	 */
	static final int ARROW_W = 16, STRIP_H = 24, CELL_W = 22, ICON_WELL = 24, ICON_SCALE = 1;
	/** (0.7.451) The Locked / Open starts button's width, in the road's header. */
	static final int LOCKED_W = 96;
	/** The character creator's Randomize button's width, in its header. */
	/** How long a skipped story waits with no screen up for MCA's creator before this screen's own creator page takes over (ms). */
	static final long TAB_WAIT_MS = 8000L;
	static final float TEXT_SHARE = 0.60F;
	static final long SLIDE_MS = 220L;
	static final int SLIDE_PX = 36;

	/** One page: a question, the realm to name for a question's answer, the ideal, bond and flaw, or the story read back. */
	private record Step(@Nullable Question question, boolean realm, boolean gender, boolean sparks, boolean people) {
		static final Step SUMMARY = new Step(null, false, false);
		/** (Andy 2026-12-11) After the "Raised by another people" card: which people (RaisedPeoples.People), of those met. */
		static final Step PEOPLE = new Step(Question.ROAD, false, false, false, true);
		/** (0.7.304) Andy: "The first screen should be choosing your gender". */
		static final Step GENDER = new Step(null, false, true);
		/**
		 * Andy: "move the ideal bond and flaw to it's own screen, leave harder life here as they are optional. the ideal
		 * bond and flaw arent." Their own page, just before the story read back: one of each has to be picked to go on.
		 */
		static final Step SPARKS = new Step(null, false, false, true);

		Step(@Nullable Question question, boolean realm, boolean gender) {
			this(question, realm, gender, false, false);
		}

		Step(@Nullable Question question, boolean realm, boolean gender, boolean sparks) {
			this(question, realm, gender, sparks, false);
		}

		boolean summary() {
			return this.question == null && !this.gender && !this.sparks;
		}
	}

	/**
	 * The answers so far: an index per question (-1: none yet), the realms named, the look and the option, the heritage
	 * and class picked over the story's (ordinals, -1: the story's), and the page.
	 */
	private static final class Draft {
		final int[] answers = new int[Question.values().length];
		int raisedRealm = -1, roadRealm = -1, look = -1, option = -1, heritage = -1, cls = -1, step;
		/** (0.7.304) 0 male, 1 female, -1 not picked yet. */
		int gender = -1;
		/** (0.7.420) The flaws taken (a bit each, {@link Flaws.Flaw#bit}) and the hard-road switches ({@link Flaws#WARY} and the rest). */
		int flaws, switches;
		/** The ideal, bond and flaw picked: a position 1-3 in each offered list, 0 for none ({@link com.jaymoskingdoms.player.skills.Sparks}). */
		final int[] sparks = new int[3];
		boolean sparksTouched;
		/** (0.7.474) A half-orc's skin on the greenskin road's slider (0 to 1, {@link GreenskinLife#TONE}). */
		float tone = GreenskinLife.TONE_DEFAULT;
		/** (Andy 2026-12-11) The people picked on the "Raised by another people" card's page (its ordinal; -1 none yet). */
		int people = -1;
		/**
		 * Andy: "people who skip the story go to a new character creator that they can choose everything explicitly except
		 * their power (only affinity)". Whether the story was skipped for the creator: a row for each thing the story would
		 * have decided ({@link Field}), on a tab of MCA's creator when that is still to come ({@link #tabbed}), else on one
		 * page here.
		 */
		boolean explicit;
		/** Skipped for a guided first hour ({@link LifeStory#GUIDED}): the road is the teaching house's. */
		boolean guided;
		/** The look drawn at random for each heritage the story has shown, kept till a choice rules it out ({@link #rolledLook}). */
		final java.util.Map<Heritage.Kind, Integer> rolls = new java.util.EnumMap<>(Heritage.Kind.class);

		Draft() {
			Arrays.fill(this.answers, -1);
		}
	}

	private final boolean forced;
	private @Nullable Button back, next, look, heritageButton, classButton, later, skip, skipYes, skipNo, prev, after, lockedButton;
	/** The narrator's squelch ({@link NarratorSetting}): in the top right corner, or left of Next on a panel page. */
	private @Nullable Button squelch;
	/** (0.7.474) On the greenskin road: a half-orc's skin. */
	private @Nullable ToneSlider tone;
	/** Story preview and compact answer list. */
	private final PickerLayout picker = new PickerLayout();
	/** The character creator's: every row drawn again, and its presets (a name to save under, save, delete, load the next). */
	/** Whether the creator's cards ({@link CreatorTab}) are on this screen now: the story skipped, with no creator of MCA's to hold them. */
	private boolean cards;
	/**
	 * (0.7.451) Andy: "make only the starts the player has available listed. put the rest in another menu under 'locked'".
	 * Whether the carousel shows the locked starts instead of the open ones.
	 */
	private boolean showLocked;
	/** (0.7.364) The look of the stranger shown for a road that makes you another blood (-1: none drawn yet). */
	private int strangerLook = -1;
	/** (0.7.356) The carousel's last turn: when, and which way (-1 back, 1 on). */
	private long slidAt;
	private int slideDir;
	private int scroll, contentH, viewH;
	/** The page last drawn, so a page shown anew starts scrolled to its top. */
	private @Nullable Step shownStep;
	/** Where in the story the page last drawn was, so the next one slides in from its side. */
	private int shownIndex = -1;
	/**
	 * A new page of the story slides in (Andy, 2026-12-16: "any screen that progresses should animate"): Next from the
	 * right, Back from the left. The framed pages and the carousels slide their own insides ({@link #slidAt}); the
	 * full-screen list and gender pages slide whole with this.
	 */
	private final com.jaymoskingdoms.client.ui.ScreenMotion.Slide stepSlide = new com.jaymoskingdoms.client.ui.ScreenMotion.Slide();
	/** (0.7.275) Whether "On second thought..." is asking if they'd skip the story. */
	private boolean asking;
	/** The ask's leave-it-all-to-fate and wear-a-kept-face buttons, and the kept-face ask's two ({@link Doppelgangers}). */
	private @Nullable Button guidedHour, fateAll, pastFace, keepFace, dropFace;
	/** The life that just ended, offered to keep as a doppelganger preset (null: none, or answered). */
	private static Doppelgangers.@Nullable Offer offered;

	/** The story owed (the screen comes back whenever it's shut), the realms there are to name, and the answers so far. */
	private static boolean owed;
	/** (0.7.356) MCA's creator comes after this screen: the story stops short of the road, told after the creator. */
	private static boolean creatorAhead;
	/** (0.7.417, Start Together) The party mates who took a road lately, as the server last told. */
	private static List<LifeStory.Mate> mates = List.of();
	private static long quietUntil;
	/** Why the server refused the story last sent ({@link LifeStory.Refused}), shown on the story page till the next is sent (null: none). */
	private static @Nullable String refused;
	private static List<LifeStory.Realm> realms = List.of();
	/** (0.7.419) The locked roads the server said this player can take whatever their past (a deed, ops, a road they took), and those ops shut (keys). */
	private static List<String> unlockedRoads = List.of(), shutRoads = List.of();
	private static Draft draft = new Draft();
	/** The answers of the story last told, kept for going back into it from MCA's creator ({@link #retell}; null: none). */
	private static @Nullable Draft told;
	/**
	 * Going back into the story from MCA's creator: sent, and the server hasn't yet untold it on this client. Till then the
	 * story still on this client doesn't count as told (since when, ms; 0: not going back).
	 */
	private static long retellingSince;
	/** How long the server may take to untell the story before going back is given up (ms). */
	private static final long RETELL_WAIT_MS = 5000L;
	/** The creator's preset name as typed, and the preset last loaded (-1: none). */
	static String presetTyped = "";
	static int presetAt = -1;
	/** Since when (ms) a skipped story has waited with no screen up for MCA's creator to show its tab (0: it isn't waiting). */
	private static long tabIdleSince;
	/** (0.7.251) The page the narrator last began, so it reads each page once; the line being read and those still to read. */
	private static @Nullable String narrated;
	/** (0.7.352) The page under the skip-the-story ask, so shutting the ask doesn't read that page again. */
	private static @Nullable String underAsk;
	private static @Nullable SimpleSoundInstance reading;
	private static final ArrayDeque<String> toRead = new ArrayDeque<>();
	/** (0.7.269) When the line being read began, and when the next may (ms). */
	private static long readFrom, readNext;
	/** (0.7.360) When the page being read first showed (ms), and whether its line underneath has been read. */
	private static long pageSince;
	private static boolean subRead;

	LifeStoryScreen(boolean forced) {
		super(Component.translatable("gui.jaymoskingdoms.story.title"));
		this.forced = forced;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Doppelgangers.Offer.TYPE, (payload, context) -> offered = payload);
		ClientPlayNetworking.registerGlobalReceiver(LifeStory.Open.TYPE, (payload, context) -> {
			owed |= payload.forced();
			realms = payload.realms();
			creatorAhead = payload.creatorAhead();
			mates = payload.mates();
			unlockedRoads = payload.unlocked();
			shutRoads = payload.shut();
			StoryCurtain.raise();
			// (0.7.407) Andy: "the story screen seems to be cutting off the mca editor part of the character creation":
			// MCA marks the body made partway through its creator, and the road was asked on top of it. While the creator
			// is up the road waits; it opens on the first tick with no screen ({@code owed})
			if (payload.forced() && StoryCurtain.isCreator(context.client().gui.screen())) {
				return;
			}
			// (a skipped story is made in MCA's creator, coming up)
			if (tabbed()) {
				return;
			}
			// ("Who are you?" being typed on black first: the story opens after it, from the tick below or the intro itself)
			if (StoryIntroScreen.active()) {
				return;
			}
			context.client().gui.setScreen(new LifeStoryScreen(payload.forced()));
		});
		ClientPlayNetworking.registerGlobalReceiver(LifeStory.Refused.TYPE, (payload, context) -> {
			// the screen comes straight back, at the first page that wants mending (a realm that fell is unnamed again)
			refused = payload.reason();
			quietUntil = 0L;
			if (realmName(Question.RAISED) == null) {
				draft.raisedRealm = -1;
			}
			if (realmName(Question.ROAD) == null) {
				draft.roadRealm = -1;
			}
			List<Step> all = steps();
			for (int i = 0; i < all.size(); i++) {
				if (!answered(all.get(i))) {
					draft.step = i;
					break;
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (retellingSince != 0L && (minecraft.player != null && LifeStory.of(minecraft.player) == null
				|| System.currentTimeMillis() - retellingSince > RETELL_WAIT_MS)) {
				retellingSince = 0L;
			}
			if (!owed || minecraft.player == null) {
				return;
			}
			if (done()) {
				owed = false;
				refused = null;
				told = draft;
				draft = new Draft();
			} else if (tabbed()) {
				// a skipped story waits for MCA's creator and its tab. Should the creator never come (or shut without the
				// story sealed), the creator's page here takes over, so nobody is left on a black screen
				long now = System.currentTimeMillis();
				if (minecraft.gui.screen() != null) {
					tabIdleSince = 0L;
				} else if (tabIdleSince == 0L) {
					tabIdleSince = now;
				} else if (now - tabIdleSince > TAB_WAIT_MS) {
					tabIdleSince = 0L;
					creatorAhead = false;
				}
			} else if (minecraft.gui.screen() == null && System.currentTimeMillis() > quietUntil && !StoryIntroScreen.active()) {
				minecraft.gui.setScreen(new LifeStoryScreen(true));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			owed = false;
			refused = null;
			creatorAhead = false;
			mates = List.of();
			unlockedRoads = List.of();
			shutRoads = List.of();
			draft = new Draft();
			told = null;
			retellingSince = 0L;
			creatorScreen = null;
			offered = null;
			presetAt = -1;
			narrated = null;
			toRead.clear();
		});
	}

	/** Whether the story is still owed (the screen comes back whenever it's shut). */
	static boolean owed() {
		return owed;
	}

	/** (0.7.304) The gender picked on the first page: 0 male, 1 female, -1 none yet (the story figure follows it). */
	static int gender() {
		return draft.gender;
	}

	/**
	 * Whether the story is told: it came back from the server. (0.7.356) Told up to the road with MCA's creator to come,
	 * this screen is done till the creator is; after it, only once the road is told too.
	 */
	private static boolean done() {
		Minecraft minecraft = Minecraft.getInstance();
		List<String> story = minecraft.player == null ? null : LifeStory.of(minecraft.player);
		return retellingSince == 0L && story != null && (creatorAhead || !LifeStory.roadOwed(story));
	}

	/** Whether MCA's creator can go back into the story told before it: told up to the road, the road still to come. */
	static boolean canRetell() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && LifeStory.roadOwed(LifeStory.of(minecraft.player)) && ClientPlayNetworking.canSend(LifeStory.Retell.TYPE);
	}

	/**
	 * Andy: "You also NEED to be able to go back from every screen". From MCA's creator: the story told before it is untold
	 * on the server ({@link LifeStory.Retell}) and opens again on its last page with every answer as it was. The creator is
	 * owed again and opens once the story is told again, with the look made so far.
	 */
	static void retell() {
		if (!canRetell()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		// the answers as told; after a rejoin this client no longer holds them, so they are read back from the story the
		// server has (before it's untold), and every page from the first can still be stepped back to and changed
		Draft back = told;
		if (back == null && minecraft.player != null) {
			back = new Draft();
			back.gender = draft.gender;
			for (Question q : Question.values()) {
				Answer a = q == Question.ROAD ? null : LifeStory.answer(minecraft.player, q);
				if (a != null) {
					back.answers[q.ordinal()] = q.answers().indexOf(a);
				}
			}
		}
		ClientPlayNetworking.send(new LifeStory.Retell());
		retellingSince = System.currentTimeMillis();
		if (back != null) {
			draft = back;
		}
		draft.explicit = false;
		// (the last page: the story read back, with "On to your looks")
		draft.step = Integer.MAX_VALUE;
		owed = true;
		creatorAhead = true;
		refused = null;
		McaCreatorReopen.rearm();
		minecraft.gui.setScreen(new LifeStoryScreen(true));
	}

	/**
	 * Andy: "if they hit skip the story, their start is randomized and ALL creation options are moved to a tab within the
	 * MCA creator". Whether the story was skipped with MCA's creator still to come: nothing is told here, the creator opens
	 * with the story untold ({@code McaDestinyWaitMixin}) and its Life tab ({@link CreatorTab}) holds the rows, sealed as
	 * the creator is finished.
	 */
	static boolean tabbed() {
		Minecraft minecraft = Minecraft.getInstance();
		return draft.explicit && creatorAhead && minecraft.player != null && LifeStory.of(minecraft.player) == null;
	}

	/** (0.7.356) Whether only the road is left to tell (the rest was told before MCA's creator). */
	private static boolean roadOnly() {
		Minecraft minecraft = Minecraft.getInstance();
		return retellingSince == 0L && minecraft.player != null && LifeStory.roadOwed(LifeStory.of(minecraft.player));
	}

	@Override
	public void removed() {
		// (0.7.286) the stand-in figure is no longer MCA's editor figure
		StoryFigure.closed();
		// (gb-realmcards) nor are the realms' people kept
		REALM_FOLK.clear();
		// ((0.7.474) and you're no longer drawn on the greenskin road's slider)
		GreenskinLooks.previewTone = -1.0F;
		// (0.7.360) Andy: "if the narrator is still speaking when you move on, it will double up the voice. make it cut off
		// anytime the player advances." Leaving the story cuts the reading off too
		hush();
		super.removed();
	}

	/**
	 * The intro typed on black ({@link StoryIntroScreen}) had the narrator say its line: the "Who are you?" page doesn't
	 * read its title over again when it comes up.
	 */
	static void introSpoke() {
		hush();
		narrated = String.join(".", lines(Step.GENDER));
		pageSince = System.currentTimeMillis();
		subRead = false;
	}

	/**
	 * The intro's line glided up into this screen's title: for {@link #ARRIVE_MS} the page fades in from black, under the
	 * title ({@code keepTitle}: the line was the title's own words, so the title is there from the start).
	 */
	static void arriving(boolean keepTitle) {
		arrivedAt = System.currentTimeMillis();
		arriveKeepsTitle = keepTitle;
	}

	/** How long the page takes to fade in after the intro (ms), since when (ms), and whether its title stays lit meanwhile. */
	private static final long ARRIVE_MS = 800L;
	private static long arrivedAt = Long.MIN_VALUE / 2;
	private static boolean arriveKeepsTitle;

	/** (0.7.360) The narrator stops at once, and forgets what it was about to read. */
	static void hush() {
		if (reading != null) {
			Minecraft.getInstance().getSoundManager().stop(reading);
			reading = null;
		}
		toRead.clear();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return !this.forced;
	}

	// ---- the pages ---------------------------------------------------------------------------------------------------

	/** The pages as the answers so far make them: each question asked, a realm page after an answer that names one, then the story. */
	private static List<Step> steps() {
		List<Step> out = new ArrayList<>();
		// (0.7.356) after MCA's creator: the road, and the realm it names
		if (roadOnly()) {
			out.add(new Step(Question.ROAD, false, false));
			Answer a = picked(Question.ROAD);
			if (pagedRoad(a)) {
				out.add(Step.PEOPLE);
			}
			if (a != null && a.realm() && !realms.isEmpty()) {
				out.add(new Step(Question.ROAD, true, false));
			}
			return out;
		}
		// the story skipped: the character creator's one page
		if (draft.explicit) {
			out.add(Step.SUMMARY);
			return out;
		}
		// (0.7.304) who you are comes first: MCA's body is a man's or a woman's
		if (McaCompat.LOADED) {
			out.add(Step.GENDER);
		}
		for (Question q : Question.told()) {
			// (0.7.356) the road waits for MCA's creator when it's still to come
			if (!q.asked() || q == Question.ROAD && creatorAhead) {
				continue;
			}
			out.add(new Step(q, false, false));
			Answer a = picked(q);
			if (q == Question.ROAD && pagedRoad(a)) {
				out.add(Step.PEOPLE);
			}
			// with no realm standing yet there's none to pick: the first to rise is the one the story names (realmName)
			if (a != null && a.realm() && !realms.isEmpty()) {
				out.add(new Step(q, true, false));
			}
		}
		out.add(Step.SPARKS);
		out.add(Step.SUMMARY);
		return out;
	}

	private static Step step() {
		List<Step> all = steps();
		draft.step = Math.clamp(draft.step, 0, all.size() - 1);
		return all.get(draft.step);
	}

	private static @Nullable Answer picked(Question q) {
		// the road waits for MCA's creator: one left over from before (an earlier page, an earlier open) isn't this story's yet
		if (q == Question.ROAD && creatorAhead && !roadOnly()) {
			return null;
		}
		int i = draft.answers[q.ordinal()];
		// (0.7.356) on the road alone, the rest is the story told before MCA's creator
		Minecraft minecraft = Minecraft.getInstance();
		if (i < 0 && q != Question.ROAD && minecraft.player != null && roadOnly()) {
			return LifeStory.answer(minecraft.player, q);
		}
		return i >= 0 && i < q.answers().size() ? q.answers().get(i) : null;
	}

	/** The realm named for {@code q}'s answer (-1: none). */
	private static int realmOf(Question q) {
		return q == Question.RAISED ? draft.raisedRealm : draft.roadRealm;
	}

	private static void setRealm(Question q, int id) {
		if (q == Question.RAISED) {
			draft.raisedRealm = id;
		} else {
			draft.roadRealm = id;
		}
	}

	/**
	 * Whether an answer can be picked: one offered here; (0.7.349) one that's only for a heritage (the Verdant World's start)
	 * only for those born to it. Andy (2026-12-04, on "No realm stands in this world yet"): "it should always load your
	 * start, and you can skip later". One that names a realm is open with no realm standing too: the first realm is raised
	 * behind the loading screen as the start loads (its wait can be skipped), and a noble family's title is in the first
	 * realm to stand ({@code LifeStory#NOBLE_OWED}).
	 */
	private static boolean open(Answer a) {
		return a.offered() && a.fits(bornAs()) && earned(a) && woken(a) && !otherFaith(a) && havenMet(a) && vileFits(a);
	}

	/**
	 * (Andy 2026-12-12, "flow=road") With Vile soul ticked the Vile soul's card is the only road, and without it that card is
	 * never one ({@link Flaws#VILE}).
	 */
	private static boolean vileFits(Answer a) {
		return a.start() == null || vileRoad(a) == vile();
	}

	/** Whether this life is a Vile soul's: ticked on the story page, or (the road told after) as the server says it was. */
	static boolean vile() {
		return roadOnly() ? unlockedRoads.contains(Flaws.VILE_KEY) : !draft.explicit && (draft.switches & Flaws.VILE) != 0;
	}

	/** {@code road} is the Vile soul's card, whose page picks the monster you are born. */
	private static boolean vileRoad(@Nullable Answer road) {
		return road != null && road.start() == LifeStory.Start.VILE_SOUL;
	}

	/** The Vile soul's card on the road page, as an index into the road's answers (-1: none). */
	private static int vileCard() {
		List<Answer> roads = Question.ROAD.answers();
		for (int i = 0; i < roads.size(); i++) {
			if (vileRoad(roads.get(i))) {
				return i;
			}
		}
		return -1;
	}

	/** A Vile soul's road and its people are picked: the story can be lived. */
	private static boolean vileDone() {
		return vileRoad(picked(Question.ROAD)) && peopleOpen(draft.people);
	}

	/** (Andy 2026-12-11) The "Born in a haven" card asks that one of your own blood has been met (or ops opened it). */
	private static boolean havenMet(Answer a) {
		Heritage.Kind kind = bornAs();
		return a.start() != LifeStory.Start.HAVEN || kind != null && unlockedRoads.contains(RaisedPeoples.HAVEN_KEY + kind.key());
	}

	/** A faith that isn't the one the blood is bound to ({@code Faiths#bound}: the Tideborn's Deep Mother, the Dawnborn's Crowned Sun). */
	private static boolean otherFaith(Answer a) {
		com.jaymoskingdoms.player.faith.Patron bound = com.jaymoskingdoms.player.faith.Faiths.bound(heritage());
		return a.patron() != null && bound != null && a.patron() != bound;
	}

	/**
	 * (Andy, 2026-11-17) The chip a Cleric's option is held to: the patron the story's faith page names; -1 when it's theirs to
	 * pick (another class, no faith, or a Warlock, whose pact is a demon's). The server holds them to it too ({@link LifeStory}).
	 */
	private static int patronChip() {
		Classes.PlayerClass cls = youthClass();
		Answer faith = picked(Question.FAITH);
		return cls != Classes.PlayerClass.CLERIC || faith == null || faith.patron() == null ? -1
			: cls.options.indexOf(faith.patron().key);
	}

	/**
	 * (0.7.501) Whether a birthplace's blood is one this player may be born to: an earned one (the Bio-built's vats) only once
	 * woken. (Andy 2026-12-12, "hide=monsters") never the orc's war camp, the goblin's warren, the Hornkin's war fort or the
	 * illager's outpost: those four leave the birthplace page ({@code RaisedPeoples#vileBlood}).
	 */
	private static boolean woken(Answer a) {
		Minecraft mc = Minecraft.getInstance();
		if (RaisedPeoples.vileBlood(a.heritage())) {
			return false;
		}
		return a.heritage() == null || mc.player == null || Heritage.unlocked(mc.player, a.heritage());
	}

	/**
	 * (0.7.419) Whether a road is earned: a basic road, one a deed (or ops, or a road taken) opened for this player, or one the
	 * story picked so far opens (a secret past). The server checks again when the answer arrives ({@link RoadLocks#allowed}).
	 */
	private static boolean earned(Answer a) {
		if (shutRoads.contains(a.key())) {
			return false;
		}
		if (RoadLocks.basic(a.start())) {
			return true;
		}
		return unlockedRoads.contains(a.key()) || RoadLocks.pastOpens(a.start(), q -> {
			Answer answered = picked(q);
			return answered == null ? null : answered.key();
		});
	}

	/** (0.7.417) The heritages a road is only for, as "A, B or C" (in heritage order). */
	private static Component onlyForNames(Answer a) {
		List<Heritage.Kind> kinds = new ArrayList<>(a.onlyFor());
		kinds.sort(java.util.Comparator.comparingInt(Heritage.Kind::ordinal));
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		for (int i = 0; i < kinds.size(); i++) {
			if (i > 0) {
				out.append(Component.translatable(i == kinds.size() - 1 ? "gui.jaymoskingdoms.story.only_for.or" : "gui.jaymoskingdoms.story.only_for.comma"));
			}
			out.append(Component.translatable("heritage.jaymoskingdoms." + kinds.get(i).key()));
		}
		return out;
	}

	/** (0.7.349) The road's hold on the heritage: the start that makes you one (the afterlife's), or is only for one (the Verdant World's). */
	private static boolean roadFixesHeritage() {
		Answer road = picked(Question.ROAD);
		return road != null && (road.makes() != null || !road.onlyFor().isEmpty());
	}

	/** Whether the page is answered, so Next can go on. */
	private static boolean answered(Step s) {
		if (s.gender) {
			return draft.gender >= 0;
		}
		if (s.sparks) {
			return sparksPicked();
		}
		if (s.question == null) {
			// (0.7.349) a road that's no longer open (the birthplace changed under it) has to be picked again
			Answer road = picked(Question.ROAD);
			// (Andy 2026-12-12) a Vile soul's road isn't told yet: "On to the road" puts its card in place of any picked before
			boolean roadAhead = vile() && !vileDone();
			if (road != null && !roadAhead && !open(road)) {
				return false;
			}
			// the creator's one row with nothing picked for you
			if (draft.explicit && McaCompat.LOADED && draft.gender < 0) {
				return false;
			}
			// a realm the story names has to be one there is (it may have fallen since it was picked)
			for (Question q : new Question[] {Question.RAISED, Question.ROAD}) {
				Answer a = picked(q);
				if (a != null && a.realm() && realmName(q) == null && !(q == Question.ROAD && roadAhead)) {
					return false;
				}
			}
			// (Andy 2026-12-11) the people of the "Raised by another people" card picked, and still open
			if (!roadAhead && (peoplesRoad(road) && !peopleOpen(draft.people) || bloodRoad(road) && !bloodOpen(draft.people))) {
				return false;
			}
			Classes.PlayerClass cls = youthClass();
			return cls == null || cls.options.isEmpty() || draft.option >= 0;
		}
		if (s.people) {
			return bloodPage() ? bloodOpen(draft.people) : peopleOpen(draft.people);
		}
		if (s.realm) {
			return realmName(s.question) != null;
		}
		// (0.7.356) the carousel shows every road, open or not: only an open one goes on
		// (Andy 2026-12-16) the question pages are one answer at a time now too: the one shown is the pick, so only an open one goes on
		Answer a = picked(s.question);
		return a != null && open(a);
	}

	/** The heritage the story makes (or the one picked over it), and its look (the childhood's leaning until one is picked). */
	private static Heritage.@Nullable Kind heritage() {
		Answer road = picked(Question.ROAD);
		if (madeBy(road) != null) {
			return madeBy(road);
		}
		if (draft.heritage >= 0 && draft.heritage < Heritage.Kind.values().length && !pastDawnborn(Heritage.Kind.values()[draft.heritage])) {
			return Heritage.Kind.values()[draft.heritage];
		}
		return storyHeritage();
	}

	/** The heritage picked over the story's, as sent: none if it is one no longer offered ({@link #pastDawnborn}). */
	private static int heritageOverride() {
		// (a Vile soul's blood is the people picked on its page)
		return !vile() && draft.heritage >= 0 && draft.heritage < Heritage.Kind.values().length && !pastDawnborn(Heritage.Kind.values()[draft.heritage]) ? draft.heritage : -1;
	}

	/** (0.7.356) Your heritage as the story told before MCA's creator made it (null before then). */
	private static Heritage.@Nullable Kind told() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && roadOnly() ? Heritage.of(minecraft.player) : null;
	}

	private static Heritage.@Nullable Kind storyHeritage() {
		Answer road = picked(Question.ROAD);
		return madeBy(road) != null ? madeBy(road) : told() != null ? told() : bornAs();
	}

	/** (0.7.349) The heritage the birthplace gives, whatever the road makes of it. */
	private static Heritage.@Nullable Kind bornAs() {
		// (0.7.356) after MCA's creator, the heritage already yours (the server checks the Verdant World's road against it)
		if (told() != null) {
			return told();
		}
		Answer born = picked(Question.BORN);
		return born == null ? null : born.heritage();
	}

	/**
	 * (0.7.448) Andy: "this screen should recontextualize dependent on which heritage you pick. bio built wouldnt have anyone
	 * who raised them". The lang key for {@code rest} ("raised.title", "raised.farmers.tale") as the birthplace's blood
	 * tells it, {@code story.jaymoskingdoms.as.<heritage>.<rest>}, where it tells it its own way; else the plain one.
	 */
	static String story(String rest) {
		Heritage.Kind kind = bornAs();
		if (kind != null) {
			// who raised you can retell where you were born (a Frostborn nobody raised here was born on Hail):
			// story.jaymoskingdoms.as.<heritage>.from_<raised>.born...
			Answer raised = rest.startsWith("born.") ? picked(Question.RAISED) : null;
			if (raised != null) {
				String retold = "story.jaymoskingdoms.as." + kind.key() + ".from_" + raised.key() + "." + rest;
				if (Language.getInstance().has(retold)) {
					return retold;
				}
			}
			String key = "story.jaymoskingdoms.as." + kind.key() + "." + rest;
			if (Language.getInstance().has(key)) {
				return key;
			}
		}
		return "story.jaymoskingdoms." + rest;
	}

	/**
	 * (0.7.448) The answers a page lists, as indices into its question's: every road (the carousel shows the shut ones
	 * too), and of the rest only those asked of the birthplace's blood (no noble house for a vat-born; the Tinkerer for
	 * them alone).
	 */
	private static List<Integer> listed(Question q) {
		List<Integer> out = new ArrayList<>();
		Heritage.Kind kind = bornAs();
		if (q == Question.FAITH) {
			// (gb-faith) every patron is open to every blood (folk of any blood hold any faith now and then), the one most of
			// your blood pray to listed first
			com.jaymoskingdoms.player.faith.Patron usual = kind == null ? null : com.jaymoskingdoms.player.faith.Faiths.startOf(kind);
			// (Andy, 2026-11-17) but the Tideborn and the Dawnborn are bound to theirs: it's the only one listed
			com.jaymoskingdoms.player.faith.Patron bound = com.jaymoskingdoms.player.faith.Faiths.bound(heritage());
			if (bound != null) {
				for (int i = 0; i < q.answers().size(); i++) {
					if (q.answers().get(i).patron() == bound) {
						out.add(i);
					}
				}
				return out;
			}
			for (int i = 0; i < q.answers().size(); i++) {
				if (usual != null && q.answers().get(i).patron() == usual) {
					out.add(i);
				}
			}
			for (int i = 0; i < q.answers().size(); i++) {
				if (q.answers().get(i).patron() != usual && q.answers().get(i).patron() != null) {
					out.add(i);
				}
			}
			// no faith, always last
			for (int i = 0; i < q.answers().size(); i++) {
				if (q.answers().get(i).patron() == null) {
					out.add(i);
				}
			}
			return out;
		}
		for (int i = 0; i < q.answers().size(); i++) {
			// (Andy, 2026-12-02: "remove bio built from the start screen until unlocked") a birthplace whose blood is earned is
			// left off the list until this player has woken it
			if (q == Question.ROAD || q == Question.BORN && woken(q.answers().get(i)) || q != Question.BORN && q.answers().get(i).fits(kind)) {
				out.add(i);
			}
		}
		return out;
	}

	/** (0.7.448) The answer on row {@code row} of {@code q}'s page. */
	private static Answer listedAt(Question q, int row) {
		return q.answers().get(listed(q).get(row));
	}

	/**
	 * The next heritage open to them after the one shown (wrapping), or (0.7.282, a right click) the one before; back at
	 * the story's, the override is dropped.
	 */
	private static void cycleHeritage(int step) {
		Heritage.Kind story = storyHeritage(), now = heritage();
		Minecraft minecraft = Minecraft.getInstance();
		// (0.7.349) the afterlife's road makes you Divine-born, and the Verdant World's is the Verdant-born's alone
		if (story == null || now == null || minecraft.player == null || roadFixesHeritage()) {
			return;
		}
		Heritage.Kind[] kinds = Heritage.Kind.values();
		for (int i = 1; i <= kinds.length; i++) {
			Heritage.Kind next = kinds[Math.floorMod(now.ordinal() + i * step, kinds.length)];
			if (Heritage.unlocked(minecraft.player, next) && (next == story || !pastDawnborn(next))) {
				draft.heritage = next == story ? -1 : next.ordinal();
				draft.look = -1;
				return;
			}
		}
	}

	/**
	 * (Andy 2026-12-11: "all heritages after dawnborn should be hidden from this screen as they have no applicable life story
	 * or customization") The bloods listed after the Dawnborn that no birthplace makes (the earned and the monstrous ones) are
	 * never stepped to by the story's Heritage button or the creator's Life tab, so MCA's creator never shows one either; one
	 * the story itself makes (the road's) is still yours.
	 */
	static boolean pastDawnborn(Heritage.Kind kind) {
		return kind.ordinal() > Heritage.Kind.DAWNBORN.ordinal() && bornOf(kind) < 0;
	}

	/** The next class after the one shown (wrapping), or the one before; back at the story's, the override is dropped. */
	private static void cycleClass(int step) {
		Answer youth = picked(Question.YOUTH);
		Classes.PlayerClass story = youth == null ? null : youth.cls(), now = youthClass();
		if (story == null || now == null) {
			return;
		}
		Classes.PlayerClass[] classes = Classes.PlayerClass.values();
		Classes.PlayerClass next = classes[Math.floorMod(now.ordinal() + step, classes.length)];
		draft.cls = next == story ? -1 : next.ordinal();
		draft.option = -1;
	}

	/** The heritage's next look after the one shown (wrapping), or the one before. */
	private static void cycleLook(int step) {
		Heritage.Kind kind = heritage();
		if (kind != null) {
			draft.look = Math.floorMod(lookIndex() + step, HeritageVariants.looks(kind) + 1);
		}
	}

	private static int lookIndex() {
		Heritage.Kind kind = heritage();
		if (kind == null) {
			return 0;
		}
		return draft.look >= 0 ? draft.look : rolledLook(kind, picked(Question.CHILDHOOD), true);
	}

	/**
	 * Andy: "all heritage paths should no longer be shown on this screen, instead randomize the one shown on the side. and
	 * change it as selections allow". The look of {@code kind} the story gives: one drawn at random from those
	 * {@code childhood} allows (the looks it leans to, else every look), kept while it stays allowed. {@code keep}: whether
	 * a new draw is kept (not for an answer only pointed at).
	 */
	private static int rolledLook(Heritage.Kind kind, @Nullable Answer childhood, boolean keep) {
		List<Integer> allowed = new ArrayList<>();
		if (childhood != null) {
			for (String key : childhood.looks()) {
				HeritageVariants.Variant v = HeritageVariants.Variant.byKey(key);
				if (v != null && v.heritage == kind && !allowed.contains(v.index())) {
					allowed.add(v.index());
				}
			}
		}
		if (allowed.isEmpty()) {
			for (int i = 0; i <= HeritageVariants.looks(kind); i++) {
				allowed.add(i);
			}
		}
		Integer had = draft.rolls.get(kind);
		if (had != null && allowed.contains(had)) {
			return had;
		}
		if (!keep) {
			// pointed at only: the same one each frame, the kept draw untouched
			return allowed.get(Math.floorMod(had == null ? 0 : had, allowed.size()));
		}
		int drawn = allowed.get(new java.util.Random().nextInt(allowed.size()));
		draft.rolls.put(kind, drawn);
		return drawn;
	}

	// ---- layout ------------------------------------------------------------------------------------------------------

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int panelH() {
		return Math.min(MAX_H, this.height - 8);
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int tellWidth() {
		return Math.max(110, panelW() * 36 / 100);
	}

	private int paneX() {
		return left() + tellWidth();
	}

	private int paneW() {
		return panelW() - tellWidth();
	}

	/** The rows the page lists: a question's answers, or the realms. */
	private int rowCount(Step s) {
		return s.gender ? GENDERS.length : s.question == null ? 0 : s.people ? bloodPage() ? bloodRows().size() : peopleRows().size() : s.realm ? realms.size()
			: listed(s.question).size();
	}

	private int rowH(Step s) {
		int fit = (panelH() - HEADER - FOOTER - 4) / Math.max(1, rowCount(s));
		return Math.clamp(fit, MIN_ROW, LIST_ROW);
	}

	private int rowY(Step s, int index) {
		return top() + HEADER + index * rowH(s) - this.scroll;
	}

	/** A question's answers (or the gender) are listed in the picker layout: figure, list, info panel across the screen. */
	private static boolean pickerPage(Step s) {
		return (s.gender || s.question != null && !s.realm) && !carousel(s);
	}

	private int rowAt(Step s, int mouseX, int mouseY) {
		// (Andy 2026-12-16) the gender page is two halves; a question page shows one answer at a time, with no rows to point at
		if (s.gender) {
			return genderAt(mouseX, mouseY);
		}
		if (answerCarousel(s)) {
			return -1;
		}
		if (pickerPage(s)) {
			return this.picker.rowAt(rowCount(s), mouseX, mouseY);
		}
		int viewTop = top() + HEADER, viewBottom = top() + panelH() - FOOTER;
		if (mouseY < viewTop || mouseY >= viewBottom) {
			return -1;
		}
		if (s.realm) {
			return cardAt(mouseX, mouseY);
		}
		int rh = rowH(s);
		for (int i = 0; i < rowCount(s); i++) {
			if (Ui.over(mouseX, mouseY, paneX() + 6, rowY(s, i), paneW() - 14, rh - 2)) {
				return i;
			}
		}
		return -1;
	}

	@Override
	protected void init() {
		if (done() || tabbed()) {
			onClose();
			return;
		}
		int y = top() + panelH() - FOOTER + 4;
		int right = paneX() + paneW() - 6;
		this.next = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.next"), b -> forward()).bounds(right - 110, y, 110, 16).build());
		this.back = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.back"), b -> {
			// Andy: "it pushed me through the creator and i couldnt go back to modify the hair i wanted": the start page,
			// told after MCA's creator, goes back into the creator (on its looks); finishing it comes back here
			if (roadOnly() && draft.step == 0 && McaCompat.LOADED) {
				hush();
				McaCreatorReopen.open();
				return;
			}
			// (from the character creator: back to the story's first page, to tell it after all)
			draft.explicit = false;
			draft.step = Math.max(0, draft.step - 1);
			this.scroll = 0;
		}).bounds(paneX() + 6, y, 60, 16).build());
		// on the story page: the heritage's look, stepped through on each press
		this.look = addRenderableWidget(FlatButton.builder(Component.empty(), b -> cycleLook(1)).bounds(left() + 6, y, tellWidth() - 12, 16).build());
		// (Andy: "allow a player override AFTER the result") the heritage and class, stepped past the story's on each press
		this.heritageButton = addRenderableWidget(FlatButton.builder(Component.empty(), b -> cycleHeritage(1)).bounds(left() + 6, y - 40, tellWidth() - 12, 16).build());
		this.classButton = addRenderableWidget(FlatButton.builder(Component.empty(), b -> cycleClass(1)).bounds(left() + 6, y - 20, tellWidth() - 12, 16).build());
		if (!this.forced) {
			this.later = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.class.later"), b -> onClose()).bounds(paneX() + 70, y, 50, 16).build());
		}
		// (0.7.275) Andy: "a button that says 'on second thought...' then asks if you would like to skip the story"; on the
		// question pages it sits where the story page's look button does
		this.skip = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip"), b -> this.asking = true)
			.bounds(left() + 6, y, tellWidth() - 12, 16).build());
		// (0.7.356) the road's carousel: a turn back and a turn on, either side of the stage
		int arrowY = top() + HEADER + (panelH() - HEADER - FOOTER - STRIP_H - 4) / 2 - 10;
		this.prev = addRenderableWidget(FlatButton.builder(Component.literal("<"), b -> turn(-1)).bounds(left() + 4, arrowY, ARROW_W, 16).build());
		this.after = addRenderableWidget(FlatButton.builder(Component.literal(">"), b -> turn(1)).bounds(left() + panelW() - 4 - ARROW_W, arrowY, ARROW_W, 16).build());
		// (0.7.474) Andy: "half orcs should look just like these green skins, just with a skin color slider that includes more
		// than green": on the greenskin road, under you (placed as the page is drawn)
		this.tone = addRenderableWidget(new ToneSlider());
		// (0.7.451) the locked starts, in a menu of their own
		this.lockedButton = addRenderableWidget(FlatButton.builder(Component.empty(), b -> flipLocked())
			.bounds(left() + panelW() - 8 - LOCKED_W - 64, top() + 4, LOCKED_W, 14).build());
		// Andy: "you need to be able to toggle the selections in the box": the story skipped with no creator of MCA's to come,
		// its cards are here, the same ones as on the creator's Life tab (this screen's own Back is the way to the story)
		this.cards = step().summary() && draft.explicit;
		if (this.cards) {
			CreatorTab.build(this.width, this.height, this.font, this::addRenderableWidget, this::rebuildWidgets, null);
		}
		int ax = (this.width - ASK_W) / 2, ay = top() + (panelH() - ASK_H) / 2;
		this.skipYes = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip.yes"), b -> {
			guide(false);
			skipStory(null);
		}).bounds(ax + 10, ay + ASK_H - 24, ASK_W / 2 - 14, 16).build());
		this.skipNo = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip.no"), b -> this.asking = false)
			.bounds(ax + ASK_W / 2 + 4, ay + ASK_H - 24, ASK_W / 2 - 14, 16).build());
		// (Andy 2026-12-27: "a guided first hour start as another option in the 'second thought' window") the character is made as
		// with any skipped story, and wakes in the teaching house
		this.guidedHour = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.guided"), b -> {
			guide(true);
			skipStory(null);
		}).bounds(ax + 10, ay + ASK_TEXT_H + 4, ASK_W - 20, 16).build());
		this.guidedHour.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.story.guided.desc")));
		// Andy: "add another option to the origin story, after choosing gender and skipping, to TRULY randomize, everything
		// else. then you start. nothing else is told or chosen."
		this.fateAll = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.fate_all"), b -> {
			this.asking = false;
			guide(false);
			leaveAllToFate();
		}).bounds(ax + 10, ay + ASK_TEXT_H + 24, ASK_W - 20, 16).build());
		this.fateAll.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.story.fate_all.desc")));
		// a face kept from a life that ended: skipped as ever, with that face and that life's picks on the creator
		CharacterPresets.Preset face = CharacterPresets.lastFace();
		this.pastFace = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.past_face", face == null ? "" : face.name), b -> {
			CharacterPresets.Preset kept = CharacterPresets.lastFace();
			if (kept != null) {
				guide(false);
				skipStory(kept);
			}
		}).bounds(ax + 10, ay + ASK_TEXT_H + 44, ASK_W - 20, 16).build());
		this.pastFace.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.story.past_face.desc")));
		this.keepFace = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.doppel.keep"), b -> keepFace(true))
			.bounds(ax + 10, ay + ASK_H - 24, ASK_W / 2 - 14, 16).build());
		this.dropFace = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.doppel.drop"), b -> keepFace(false))
			.bounds(ax + ASK_W / 2 + 4, ay + ASK_H - 24, ASK_W / 2 - 14, 16).build());
		// Andy: "can you make a button in the story to squelch the narrator?" (placed as the page is drawn)
		this.squelch = addRenderableWidget(NarratorSetting.button(this.width - 4 - NarratorSetting.SIZE, 4));
	}

	/** Whether the skipped story is to begin with a guided first hour: kept, and the server told. */
	private static void guide(boolean on) {
		draft.guided = on;
		if (ClientPlayNetworking.canSend(LifeStory.Guide.TYPE)) {
			ClientPlayNetworking.send(new LifeStory.Guide(on));
		}
	}

	/**
	 * The story skipped (its "Skip the story"): every row drawn at random, or set from {@code preset} (a kept face's, with
	 * that face put on), for the character creator to change.
	 */
	private void skipStory(CharacterPresets.@Nullable Preset preset) {
		draft.explicit = true;
		// (a skipped story has no Vile soul: its road is fate's)
		draft.switches &= ~Flaws.VILE;
		randomize(false);
		if (draft.sparks[0] == 0 && draft.sparks[1] == 0 && draft.sparks[2] == 0 && !draft.sparksTouched) {
			Arrays.fill(draft.sparks, 1);
		}
		if (preset != null) {
			presetAt = CharacterPresets.all().indexOf(preset);
			presetTyped = preset.name;
			apply(preset);
		}
		this.asking = false;
		// (with MCA's creator to come, the rows are a tab of it: this screen steps aside)
		if (tabbed()) {
			hush();
			onClose();
			return;
		}
		this.scroll = 0;
	}

	/**
	 * Andy: "TRULY randomize, everything else. then you start. nothing else is told or chosen." Past the gender, every
	 * answer is drawn (blood, upbringing, childhood, youth, calling, faith, the class's first pick, the ideal, bond and
	 * flaw), the start is fate's, and with MCA the look and name are drawn on the server and its creator never opens.
	 * Nothing is shown: the screen shuts at once and the story is lived.
	 */
	private void leaveAllToFate() {
		draft.explicit = false;
		// (a life left to fate is fate's: no Vile soul)
		draft.switches &= ~Flaws.VILE;
		randomize(true);
		java.util.Random random = new java.util.Random();
		for (int i = 0; i < draft.sparks.length; i++) {
			draft.sparks[i] = 1 + random.nextInt(3);
		}
		draft.sparksTouched = true;
		settle();
		if (McaCompat.LOADED) {
			McaCreatorDrop.drop();
		}
		ClientPlayNetworking.send(new LifeStory.Fated(life(draft.gender)));
		quietUntil = System.currentTimeMillis() + LIVE_GRACE_MS;
		hush();
		onClose();
	}

	/** The kept-face ask answered: the life that ended is saved as a preset (a doppelganger's), or let go. */
	private void keepFace(boolean keep) {
		Doppelgangers.Offer offer = offered;
		offered = null;
		if (keep && offer != null) {
			CharacterPresets.Preset p = CharacterPresets.fromOffer(offer);
			if (CharacterPresets.save(p)) {
				presetAt = CharacterPresets.all().indexOf(p);
				presetTyped = p.name;
			}
		}
		rebuildWidgets();
	}

	private static void place(@Nullable Button b, int x, int y, int w) {
		if (b != null) {
			b.setPosition(x, y);
			b.setWidth(w);
		}
	}

	/** Keep the actions clear of the story and its preview, even at large GUI scales. */
	private void placePicker() {
		int x = PickerLayout.MARGIN, y = this.height - FOOTER + 2;
		int available = this.width - 2 * x;
		int backW = Math.min(64, available / 6), nextW = Math.min(120, available / 3);
		place(this.back, x, y, backW);
		place(this.next, this.width - x - nextW, y, nextW);
		int laterW = this.later == null ? 0 : backW + 4;
		place(this.later, x + backW + 4, y, backW);
		place(this.skip, x + backW + laterW + 4, y, available - backW - laterW - nextW - 8);
	}

	private void pickerPage(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		// (Andy 2026-12-16) "split down the middle half and half, Man and Woman", and the question pages one answer at a time
		if (s.gender || answerCarousel(s)) {
			if (this.tone != null) {
				this.tone.visible = false;
			}
			GreenskinLooks.previewTone = -1.0F;
			if (s.gender) {
				genderPage(graphics, mouseX, mouseY);
			} else {
				answerPage(graphics, s, mouseX, mouseY);
			}
			return;
		}
		int n = rowCount(s);
		List<PickerLayout.Entry> entries = new ArrayList<>();
		int pickedRow = -1;
		for (int i = 0; i < n; i++) {
			if (s.gender) {
				entries.add(new PickerLayout.Entry(ItemStack.EMPTY, null, Component.translatable("story.jaymoskingdoms.gender." + GENDERS[i]), null, ACCENT, false));
				if (draft.gender == i) {
					pickedRow = i;
				}
				continue;
			}
			if (s.people && bloodPage()) {
				Heritage.Kind k = bloodRows().get(i);
				entries.add(new PickerLayout.Entry(new ItemStack(k.icon), null, Component.translatable(bornKey(k)),
					PickerLayout.tag(bornKey(k) + ".short"), ACCENT, false));
				if (draft.people == k.ordinal()) {
					pickedRow = i;
				}
				continue;
			}
			if (s.people) {
				RaisedPeoples.People p = peopleRows().get(i);
				entries.add(new PickerLayout.Entry(new ItemStack(peopleIcon(p)), null, Component.translatable(PEOPLE + p.key()),
					PickerLayout.tag(PEOPLE + p.key() + ".short"), ACCENT, !peopleOpen(p.ordinal())));
				if (draft.people == p.ordinal()) {
					pickedRow = i;
				}
				continue;
			}
			Answer a = listedAt(s.question, i);
			if (draft.answers[s.question.ordinal()] == s.question.answers().indexOf(a)) {
				pickedRow = i;
			}
			net.minecraft.resources.Identifier glyph = glyph(a);
			entries.add(new PickerLayout.Entry(com.jaymoskingdoms.player.gear.Crude.stack(a.icon()), glyph == null ? null : (g, x, y) -> drawGlyph(g, glyph, x, y),
				Component.translatable(story(s.question.key() + "." + a.key())), quickLine(s.question, a), ACCENT, !open(a)));
		}
		this.picker.storyLayout(this.font, this.width, this.height - FOOTER, entries);
		int hover = this.picker.rowAt(n, mouseX, mouseY);
		this.picker.header(graphics, this.font, heading(s), null, ACCENT);
		this.picker.list(graphics, this.font, entries, pickedRow, hover, ACCENT);
		int shown = hover >= 0 ? hover : pickedRow;
		PickerLayout.Info info = pickerInfo(s, shown);
		int[] box = this.picker.storyPreview(graphics, this.font, info);
		figure(graphics, s, mouseX, mouseY, box[0], box[1], box[2], box[3], true);
		this.picker.info(graphics, this.font, info, s.gender ? "gender" + shown : s.people ? "people." + shown : s.question + "." + shown,
			mouseX, mouseY);
		// (a half-orc's skin: the greenskin road's slider, under the figure, while the half-orc is the one shown)
		boolean halfOrc = s.people && !bloodPage() && peopleAt(shown) == RaisedPeoples.People.HALF_ORC && peopleOpen(RaisedPeoples.People.HALF_ORC.ordinal());
		GreenskinLooks.previewTone = halfOrc ? draft.tone : -1.0F;
		if (this.tone != null) {
			this.tone.visible = halfOrc && !this.asking;
			if (halfOrc) {
				this.tone.setX(box[0] + 4);
				this.tone.setY(box[3] - TONE_H - 3);
				this.tone.setWidth(box[2] - box[0] - 8);
				int rx0 = box[0] + 4, rx1 = box[2] - 4, ry = box[3] - TONE_H - 8;
				for (int rx = rx0; rx < rx1; rx++) {
					graphics.fill(rx, ry, rx + 1, ry + 4, GreenskinLife.toneColor((rx - rx0) / (float)Math.max(1, rx1 - rx0 - 1)));
				}
			}
		}
	}

	// ---- (Andy 2026-12-11) the peoples' page, after the "Raised by another people" card ----------------------------------

	private static final String PEOPLE = "story.jaymoskingdoms.people.";

	// ---- (Andy 2026-12-11, round 3 "cards") the bloods' page, after the "Of another blood" card --------------------------

	private static final String BLOODS = "story.jaymoskingdoms.bloodline.";

	/** {@code road} is the "Of another blood" card, whose page picks one of the bloods woken in you. */
	private static boolean bloodRoad(@Nullable Answer road) {
		return road != null && road.start() == LifeStory.Start.BLOODLINE;
	}

	/** {@code road} is a card with a page after it (a people's, or a blood's). */
	private static boolean pagedRoad(@Nullable Answer road) {
		return peoplesRoad(road) || bloodRoad(road);
	}

	/** The page after the road is the bloods'. */
	private static boolean bloodPage() {
		return bloodRoad(picked(Question.ROAD));
	}

	/** The rows of the bloods' page: those of {@link BloodWakes#BLOODLINE} woken in this player, in its order. */
	private static List<Heritage.Kind> bloodRows() {
		Minecraft mc = Minecraft.getInstance();
		List<Heritage.Kind> out = new ArrayList<>();
		for (Heritage.Kind k : com.jaymoskingdoms.BloodWakes.BLOODLINE) {
			if (com.jaymoskingdoms.BloodWakes.bloodlineOpen(mc.player, k)) {
				out.add(k);
			}
		}
		return out;
	}

	/** Whether blood {@code ordinal} (a {@link Heritage.Kind}'s) may be picked on the bloods' page. */
	private static boolean bloodOpen(int ordinal) {
		Heritage.Kind[] kinds = Heritage.Kind.values();
		return ordinal >= 0 && ordinal < kinds.length && bloodRows().contains(kinds[ordinal]);
	}

	/** The lang key of {@code kind}'s birthplace (its title; {@code .tale}, {@code .short}, {@code .tag} after it). */
	private static String bornKey(Heritage.Kind kind) {
		for (Answer a : Question.BORN.answers()) {
			if (a.heritage() == kind) {
				return story(Question.BORN.key() + "." + a.key());
			}
		}
		return "heritage.jaymoskingdoms." + kind.key();
	}

	/** The info panel for blood row {@code row} of the bloods' page (-1: none picked or pointed at yet). */
	private PickerLayout.Info bloodInfo(int row) {
		List<Component> story = new ArrayList<>();
		List<PickerLayout.Section> sections = new ArrayList<>();
		List<Heritage.Kind> rows = bloodRows();
		Heritage.Kind k = row >= 0 && row < rows.size() ? rows.get(row) : null;
		if (k == null) {
			story.add(Component.translatable(BLOODS + "lead").withColor(Ui.DIM));
			return new PickerLayout.Info(ItemStack.EMPTY, null, Component.translatable(BLOODS + "title"), null, ACCENT, List.of(), story, sections, null,
				List.of(), -1);
		}
		story.add(Component.translatable(bornKey(k) + ".tale"));
		List<Component> gives = new ArrayList<>();
		Heritage.Kind was = bornAs();
		gives.add(was == null || was == k ? Component.translatable("heritage.jaymoskingdoms." + k.key())
			: Component.translatable("gui.jaymoskingdoms.story.people.replaces", Component.translatable("heritage.jaymoskingdoms." + k.key()),
				Component.translatable("heritage.jaymoskingdoms." + was.key())));
		gives.add(Component.translatable(BLOODS + "wake." + k.key()));
		sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.strengths"), Ui.GOOD, gives));
		return new PickerLayout.Info(new ItemStack(k.icon), null, Component.translatable(bornKey(k)),
			PickerLayout.tag(bornKey(k) + ".tag"), ACCENT, List.of(), story, sections, null, List.of(), -1);
	}

	/** {@code road} is a card whose page picks a people: the "Raised by another people" card, or the Vile soul's. */
	private static boolean peoplesRoad(@Nullable Answer road) {
		return road != null && road.start() == LifeStory.Start.GREENSKIN || vileRoad(road);
	}

	private static final String VILE = "story.jaymoskingdoms.vile.";

	/** The lang root of the peoples' page's title and lead: the Vile soul's ("Which vile soul?") or the card's ("Who raised you?"). */
	private static String peoplePage() {
		return vileRoad(picked(Question.ROAD)) ? VILE : PEOPLE;
	}

	/** Whether people {@code ordinal} may be picked: on the page, met (or opened by ops), and for the first page's blood. */
	private static boolean peopleOpen(int ordinal) {
		RaisedPeoples.People p = RaisedPeoples.People.of(ordinal);
		// (Andy 2026-12-12, "list=open") a Vile soul's peoples are open to everyone from the start
		return p != null && peopleRows().contains(p) && (p.vile() || p.fits(bornAs()) && unlockedRoads.contains(RaisedPeoples.PEOPLE_KEY + p.key()));
	}

	/**
	 * The peoples the page lists, in order. (Andy 2026-12-12, "raised=trim") the card's page keeps the half-orc, the
	 * goblin-raised and the Scalebound; one born an orc, a goblin, a Hornkin or an illager is left off ({@code People#vile}).
	 */
	private static List<RaisedPeoples.People> peopleRows() {
		// (Andy 2026-12-12) the Vile soul's page lists the four instead: the orc, the goblin, the Hornkin, the illager
		boolean vile = vileRoad(picked(Question.ROAD));
		List<RaisedPeoples.People> out = new ArrayList<>();
		for (RaisedPeoples.People p : RaisedPeoples.People.values()) {
			if (p.vile() == vile) {
				out.add(p);
			}
		}
		return out;
	}

	/** The people on row {@code row} of the page, or null. */
	private static RaisedPeoples.@Nullable People peopleAt(int row) {
		List<RaisedPeoples.People> rows = peopleRows();
		return row >= 0 && row < rows.size() ? rows.get(row) : null;
	}

	/** The people picked on the page, while the road is its card; else null. */
	private static RaisedPeoples.@Nullable People pickedPeople() {
		return peoplesRoad(picked(Question.ROAD)) && peopleOpen(draft.people) ? RaisedPeoples.People.of(draft.people) : null;
	}

	/** The blood the road (and the people on its page) make you, over the first page's; null for none. */
	private static Heritage.@Nullable Kind madeBy(@Nullable Answer road) {
		if (road == null) {
			return null;
		}
		if (road.makes() != null) {
			return road.makes();
		}
		if (bloodRoad(road)) {
			return bloodOpen(draft.people) ? Heritage.Kind.values()[draft.people] : null;
		}
		RaisedPeoples.People p = peoplesRoad(road) && peopleOpen(draft.people) ? RaisedPeoples.People.of(draft.people) : null;
		return p == null ? null : p.makes;
	}

	private static net.minecraft.world.item.Item peopleIcon(RaisedPeoples.People p) {
		return switch (p) {
			case HALF_ORC, ORC -> net.minecraft.world.item.Items.BONE;
			case GOBLIN_RAISED, GOBLIN -> net.minecraft.world.item.Items.ROTTEN_FLESH;
			case HORNKIN -> net.minecraft.world.item.Items.GOAT_HORN;
			case ILLAGER -> net.minecraft.world.item.Items.CROSSBOW;
			case SCALEBANE -> net.minecraft.world.item.Items.BOW;
			case WROTH -> net.minecraft.world.item.Items.WITHER_ROSE;
		};
	}

	/** The info panel for people {@code row} (-1: none picked or pointed at yet). */
	private PickerLayout.Info peopleInfo(int row) {
		List<Component> story = new ArrayList<>();
		List<PickerLayout.Section> sections = new ArrayList<>();
		RaisedPeoples.People p = peopleAt(row);
		if (p == null) {
			story.add(Component.translatable(peoplePage() + "lead").withColor(Ui.DIM));
			return new PickerLayout.Info(ItemStack.EMPTY, null, Component.translatable(peoplePage() + "title"), null, ACCENT, List.of(), story, sections, null,
				List.of(), -1);
		}
		story.add(Component.translatable(PEOPLE + p.key() + ".short"));
		List<Component> gives = new ArrayList<>();
		gives.add(Component.translatable(PEOPLE + p.key() + ".wake"));
		Heritage.Kind was = bornAs();
		if (p.makes != null) {
			// (Andy's b1) the people's blood replaces the first page's, and the summary says so
			gives.add(was == null || was == p.makes ? Component.translatable("heritage.jaymoskingdoms." + p.makes.key())
				: Component.translatable("gui.jaymoskingdoms.story.people.replaces", Component.translatable("heritage.jaymoskingdoms." + p.makes.key()),
					Component.translatable("heritage.jaymoskingdoms." + was.key())));
		}
		sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.strengths"), Ui.GOOD, gives));
		if (!peopleOpen(p.ordinal())) {
			Component why = !p.fits(was) ? Component.translatable("gui.jaymoskingdoms.story.people.passing")
				: Component.translatable(PEOPLE + p.met + ".hint");
			sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.weaknesses"), Ui.BAD, List.of(why)));
		}
		return new PickerLayout.Info(new ItemStack(peopleIcon(p)), null, Component.translatable(PEOPLE + p.key()),
			PickerLayout.tag(PEOPLE + p.key() + ".tag"), ACCENT, List.of(), story, sections, null, List.of(), -1);
	}

	/** The info panel for row {@code row} of the page (-1: none picked or pointed at yet). */
	private PickerLayout.Info pickerInfo(Step s, int row) {
		List<Component> story = new ArrayList<>();
		List<PickerLayout.Section> sections = new ArrayList<>();
		List<PickerLayout.Path> paths = new ArrayList<>();
		Component name, tag = null, note = null;
		ItemStack icon = ItemStack.EMPTY;
		net.minecraft.resources.Identifier glyph = null;
		if (s.gender) {
			name = Component.translatable(row < 0 ? "story.jaymoskingdoms.gender.title" : "story.jaymoskingdoms.gender." + GENDERS[row]);
			return new PickerLayout.Info(icon, null, name, null, ACCENT, List.of(), story, sections, null, paths, -1);
		}
		if (s.people) {
			return bloodPage() ? bloodInfo(row) : peopleInfo(row);
		}
		Answer a = row >= 0 ? listedAt(s.question, row) : null;
		if (a == null) {
			name = Component.translatable(story(s.question.key() + ".title"));
			story.add(Component.translatable("gui.jaymoskingdoms.story.lead").withColor(Ui.DIM));
			return new PickerLayout.Info(icon, null, name, null, ACCENT, List.of(), story, sections, null, paths, -1);
		}
		icon = com.jaymoskingdoms.player.gear.Crude.stack(a.icon());
		glyph = glyph(a);
		net.minecraft.resources.Identifier g = glyph;
		name = Component.translatable(story(s.question.key() + "." + a.key()));
		tag = PickerLayout.tag("story.jaymoskingdoms." + s.question.key() + "." + a.key() + ".tag");
		if (s.question == Question.BORN && a.heritage() == Heritage.Kind.BIOBUILT) {
			// Andy: "all bio built info should be hidden except unlock method"
			sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.hint"), Ui.DIM,
				List.of(Component.translatable("heritage.jaymoskingdoms.biobuilt.hint"))));
			return new PickerLayout.Info(icon, g == null ? null : (gr, x, y) -> drawGlyph(gr, g, x, y), name, tag, ACCENT, List.of(), story, sections, null, paths, -1);
		}
		Component line = account(s.question, a);
		if (line != null) {
			story.add(line);
		}
		List<Component> gives = gives(s.question, a, false);
		List<PickerLayout.Pill> pills = new ArrayList<>();
		if (s.question == Question.BORN && a.heritage() != null) {
			// Andy: "this place should display all heritage strengths and weaknesses": the heritage's whole kit, from its card as the
			// heritage screen sorts it (so what's added to a heritage shows here too), for the look the figure wears
			Heritage.Kind kind = a.heritage();
			int look = draft.look >= 0 && kind == heritage() ? draft.look : rolledLook(kind, picked(Question.CHILDHOOD), true);
			pills.addAll(HeritageScreen.statPills(kind));
			for (PickerLayout.Section kit : HeritageScreen.kitSections(kind, HeritageVariants.at(kind, look))) {
				List<Component> lines = new ArrayList<>();
				if (kit.color() == Ui.GOOD) {
					lines.addAll(gives);
				}
				lines.addAll(kit.lines());
				if (kit.color() == Ui.BAD && !open(a)) {
					lines.add(reason(a));
				}
				sections.add(new PickerLayout.Section(kit.label(), kit.color(), lines));
			}
		} else {
			sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.strengths"), Ui.GOOD, gives));
			if (!open(a)) {
				sections.add(new PickerLayout.Section(Component.translatable("gui.jaymoskingdoms.picker.weaknesses"), Ui.BAD, List.of(reason(a))));
			}
		}
		// the paths: a trade's class and what it picks (a birthplace's looks aren't listed: the figure wears one drawn at random)
		if (a.cls() != null && !a.cls().options.isEmpty()) {
			Classes.PlayerClass cls = a.cls();
			for (String option : cls.options) {
				List<ItemStack> icons = new ArrayList<>();
				for (ItemStack stack : Classes.gear(cls, option)) {
					if (!stack.isEmpty() && icons.size() < 3) {
						icons.add(stack);
					}
				}
				paths.add(new PickerLayout.Path(icons, Component.translatable(cls.optionKey(option)), -1));
			}
			note = Component.translatable("gui.jaymoskingdoms.picker.paths_options", Component.translatable("class.jaymoskingdoms." + cls.key()));
		}
		return new PickerLayout.Info(icon, g == null ? null : (gr, x, y) -> drawGlyph(gr, g, x, y), name, tag, ACCENT, pills, story, sections, note, paths, -1);
	}

	/**
	 * (0.7.275) Skip the story: every question answered at random (only answers open here, a realm drawn for one that
	 * names one), a Mage's spell or a Sorcerer's element drawn too, nothing picked over the story. It fills the character
	 * creator's rows, where every one of them can be set outright: with {@code all} every row is drawn again (its
	 * Randomize button), without it only what the story hadn't got to yet.
	 */
	static void randomize(boolean all) {
		java.util.Random random = new java.util.Random();
		if (!all) {
			// what the story had made so far stays; the look is the one it leant to, a row of its own from here on
			fill(random, false);
			draft.look = lookIndex();
			settle();
			draft.step = 0;
			return;
		}
		fill(random, true);
		draft.heritage = -1;
		draft.cls = -1;
		Heritage.Kind kind = heritage();
		draft.look = kind == null ? -1 : random.nextInt(HeritageVariants.looks(kind) + 1);
		Classes.PlayerClass cls = youthClass();
		draft.option = cls == null || cls.options.isEmpty() ? -1 : random.nextInt(cls.options.size());
		settle();
		draft.step = steps().size() - 1;
	}

	/** Answers the questions at random, in order (a birthplace decides who could have raised you): all of them, or only those with no open answer yet. */
	private static void fill(java.util.Random random, boolean all) {
		for (Question q : Question.values()) {
			Answer had = picked(q);
			if (!all && had != null && open(had)) {
				continue;
			}
			List<Integer> open = new ArrayList<>();
			for (int i = 0; i < q.answers().size(); i++) {
				if (open(q.answers().get(i))) {
					open.add(i);
				}
			}
			int pick = !q.asked() || open.isEmpty() || q == Question.ROAD && creatorAhead ? -1 : open.get(random.nextInt(open.size()));
			draft.answers[q.ordinal()] = pick;
			if (pick >= 0 && q.answers().get(pick).realm() && !realms.isEmpty()) {
				setRealm(q, realms.get(random.nextInt(realms.size())).id());
			}
		}
	}

	/**
	 * (0.7.251) The narrator reads a page when it first shows ({@link Voices}): a question's title and the line under it,
	 * a realm page's ask, and (0.7.269) on the story page the whole tale, line by line with {@link #READ_GAP_MS} between,
	 * then the closing line. Turning the page cuts the reading short. The realm a tale names isn't read: the clip says
	 * "the realm". (0.7.352) While {@code asking}, it reads the skip-the-story ask instead; saying no goes back to the page
	 * quietly.
	 */
	private static void narrate(Step s, boolean asking) {
		// (squelched: nothing is read, and the page isn't marked read, so letting the narrator speak again reads it from the top)
		if (NarratorSetting.squelched()) {
			hush();
			narrated = null;
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		// (the character creator is made in silence: there's no tale to read, and every row changed would start one over)
		String page = s.summary() ? draft.explicit ? "creator" : "story" + Arrays.toString(draft.answers) : String.join(".", lines(s));
		if (asking) {
			if (!"skip".equals(narrated)) {
				underAsk = narrated;
			}
			page = "skip";
		} else if ("skip".equals(narrated) && page.equals(underAsk)) {
			if (reading != null) {
				minecraft.getSoundManager().stop(reading);
				reading = null;
			}
			toRead.clear();
			narrated = page;
		}
		if (!page.equals(narrated)) {
			narrated = page;
			pageSince = now;
			subRead = false;
			// (0.7.360) whatever was still being read stops: this page's lines only, never two at once
			hush();
			StoryHoldScreen.hush(minecraft);
			// (the ask's line underneath is the creator's now, and not recorded)
			toRead.addAll(asking ? List.of("gui.jaymoskingdoms.story.skip.ask") : lines(s));
			readNext = 0L;
		}
		if (reading != null) {
			// (a sound only counts as playing once the engine has picked it up, so give it a moment first)
			if (now - readFrom < READ_START_MS || minecraft.getSoundManager().isActive(reading)) {
				return;
			}
			reading = null;
			readNext = now + READ_GAP_MS;
		}
		if (now < readNext) {
			return;
		}
		// (0.7.360) a question left unanswered a while: its line underneath, once
		if (!asking && !subRead && toRead.isEmpty() && !s.gender && !s.realm && s.question != null && s.question != Question.ROAD
			&& picked(s.question) == null && now - pageSince >= SUB_DELAY_MS) {
			subRead = true;
			toRead.add(story(s.question.key() + ".sub"));
		}
		while (!toRead.isEmpty()) {
			Holder<SoundEvent> voice = Voices.of(toRead.poll());
			if (voice != null) {
				reading = SimpleSoundInstance.forUI(voice.value(), 1.0F, 1.0F);
				readFrom = now;
				minecraft.getSoundManager().play(reading);
				return;
			}
		}
	}

	/** The lines the narrator reads on page {@code s}, as lang keys. */
	private static List<String> lines(Step s) {
		// (the ideal, bond and flaw are picked in silence: there's no tale on that page)
		if (s.sparks) {
			return List.of();
		}
		if (s.gender) {
			// (0.7.360) Andy: "should just say, 'Who are you' no other voice line, on this screen"
			return List.of("story.jaymoskingdoms.gender.title");
		}
		if (s.question == null) {
			List<String> out = new ArrayList<>();
			if (draft.explicit) {
				return out;
			}
			for (Question q : Question.told()) {
				Answer a = q.asked() ? picked(q) : null;
				if (a != null) {
					out.add(story(q.key() + "." + a.key() + ".tale"));
				}
				RaisedPeoples.People p = q == Question.ROAD ? pickedPeople() : null;
				if (p != null) {
					// (Andy 2026-12-11) and who raised you, and what you were born
					out.add(PEOPLE + p.key() + ".tale");
				}
				if (q == Question.ROAD && bloodRoad(a) && bloodOpen(draft.people)) {
					// (Andy 2026-12-11) and the blood's own birthplace
					out.add(bornKey(Heritage.Kind.values()[draft.people]) + ".tale");
				}
			}
			out.add(Voices.STORY_END);
			return out;
		}
		if (s.people) {
			return List.of(bloodPage() ? BLOODS + "title" : peoplePage() + "title");
		}
		if (s.realm) {
			Answer a = picked(s.question);
			return List.of("story.jaymoskingdoms.realm." + (a == null ? "raised" : a.key()));
		}
		return List.of(story(s.question.key() + ".title"));
	}

	/** Next: on to the next page, or on the last, live this life. */
	private void forward() {
		Step s = step();
		if (!answered(s)) {
			return;
		}
		hush();
		// (0.7.356) after MCA's creator: the road's last page sets out
		if (roadOnly()) {
			if (draft.step < steps().size() - 1) {
				draft.step++;
				this.scroll = 0;
				return;
			}
			Answer road = picked(Question.ROAD);
			refused = null;
			ClientPlayNetworking.send(new LifeStory.Road(draft.answers[Question.ROAD.ordinal()], road != null && road.realm() ? draft.roadRealm : -1, lookIndex(),
				draft.tone, pagedRoad(road) ? draft.people : -1));
			quietUntil = System.currentTimeMillis() + LIVE_GRACE_MS;
			onClose();
			return;
		}
		// (Andy 2026-12-12) a Vile soul's people picked on its page, told before the story page: back to the story page to live it
		if (s.people && vileRoad(picked(Question.ROAD)) && !creatorAhead) {
			draft.step = steps().size() - 1;
			this.scroll = 0;
			return;
		}
		if (!s.summary()) {
			draft.step++;
			this.scroll = 0;
			return;
		}
		// (a skipped story's picks made whole first: its road is fate's, and every pick one this character can have)
		if (draft.explicit) {
			settle();
		}
		if (vile() && !vileDone()) {
			// (Andy 2026-12-12, "flow=road") a Vile soul: "On to the road" opens on the Vile soul's card, its page after it
			draft.answers[Question.ROAD.ordinal()] = vileCard();
			if (!peopleOpen(draft.people)) {
				draft.people = -1;
			}
			draft.look = -1;
			if (!creatorAhead) {
				// (no MCA: the road is a page of the story, told now)
				List<Step> steps = steps();
				for (int i = 0; i < steps.size(); i++) {
					if (steps.get(i).question == Question.ROAD && !steps.get(i).realm && !steps.get(i).people) {
						draft.step = i;
						break;
					}
				}
				this.scroll = 0;
				return;
			}
			// with MCA its creator is never shown: the look is drawn on the server, and the road is asked straight after
			if (McaCompat.LOADED) {
				McaCreatorDrop.drop();
			}
			creatorScreen = null;
			// (the road told after opens on its card, not on its page)
			draft.step = 0;
		}
		refused = null;
		ClientPlayNetworking.send(life(draft.gender));
		quietUntil = System.currentTimeMillis() + LIVE_GRACE_MS;
		onClose();
	}

	/** The answers so far as the packet that lives them, as {@code gender} (0 male, 1 female, -1 not picked here). */
	private static LifeStory.Live life(int gender) {
		List<Integer> answers = new ArrayList<>();
		for (Question q : Question.values()) {
			// (with MCA's creator to come the road is told after it: none is sent now, whatever the draft held)
			answers.add(q.asked() && !(q == Question.ROAD && creatorAhead) ? draft.answers[q.ordinal()] : -1);
		}
		Answer raised = picked(Question.RAISED), road = picked(Question.ROAD);
		return new LifeStory.Live(List.copyOf(answers), raised != null && raised.realm() ? draft.raisedRealm : -1,
			road != null && road.realm() ? draft.roadRealm : -1, lookIndex(), draft.option, heritageOverride(), draft.cls, gender,
			draft.flaws, draft.switches, draft.sparks[0] | draft.sparks[1] << 3 | draft.sparks[2] << 6, pagedRoad(road) ? draft.people : -1);
	}

	/**
	 * MCA's creator, set aside while the story is told from its Life tab ({@link #tellInstead}): this screen gives way to it
	 * again once the story is lived or skipped again. Kept on the client: the server is never asked for the creator anew
	 * (asking reset MCA's "body made" mark, and a player whose creator then never came was never set down).
	 */
	private static @Nullable Screen creatorScreen;

	/**
	 * From the tab in MCA's creator: the story told after all. The creator steps aside for this screen at the story's first
	 * page (the gender stays as picked), and comes back when this screen closes.
	 */
	static void tellInstead() {
		if (tabbed()) {
			Minecraft minecraft = Minecraft.getInstance();
			creatorScreen = minecraft.gui.screen();
			draft.explicit = false;
			guide(false);
			draft.step = 0;
			minecraft.gui.setScreen(new LifeStoryScreen(true));
		}
	}

	/** Back to MCA's creator if the story was told from its Life tab, otherwise closed as ever. */
	@Override
	public void onClose() {
		Screen back = creatorScreen;
		creatorScreen = null;
		if (back != null && this.minecraft != null) {
			this.minecraft.gui.setScreen(back);
			return;
		}
		super.onClose();
	}

	/** From the tab in MCA's creator, as the creator is finished: the skipped story is sealed, as the gender the creator made. */
	static void sealFromTab(int gender) {
		if (tabbed()) {
			settle();
			ClientPlayNetworking.send(new LifeStory.Skipped(life(gender)));
			quietUntil = System.currentTimeMillis() + LIVE_GRACE_MS;
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (modal()) {
			// (only the ask's buttons answer while it's up)
			return super.mouseClicked(event, doubleClick);
		}
		Step s = step();
		int mx = (int)event.x(), my = (int)event.y();
		// (0.7.282) Andy: "right clicking should take you back on any of these options": the heritage, class and look
		// buttons step back, and the element or spell chips too
		// (the character creator's page is all widgets, the cards of CreatorTab)
		if (s.summary() && draft.explicit) {
			return super.mouseClicked(event, doubleClick);
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			Runnable back = null;
			if (over(this.heritageButton, mx, my)) {
				back = () -> cycleHeritage(-1);
			} else if (over(this.classButton, mx, my)) {
				back = () -> cycleClass(-1);
			} else if (over(this.look, mx, my)) {
				back = () -> cycleLook(-1);
			} else if (s.summary() && chipAt(mx, my) >= 0) {
				Classes.PlayerClass cls = youthClass();
				int n = cls == null ? 0 : cls.options.size();
				back = () -> draft.option = n == 0 ? -1 : Math.floorMod((draft.option < 0 ? 0 : draft.option) - 1, n);
			}
			if (back != null) {
				back.run();
				click();
				return true;
			}
		}
		if (carousel(s)) {
			int cell = cellAt(mx, my);
			if (cell >= 0) {
				int cur = draft.answers[Question.ROAD.ordinal()];
				if (cell != cur) {
					pickRoad(cell, cell < cur ? -1 : 1);
				}
				return true;
			}
		} else if (answerCarousel(s)) {
			int cell = answerCellAt(s.question, mx, my);
			if (cell >= 0) {
				int cur = draft.answers[s.question.ordinal()];
				if (cell != cur) {
					List<Integer> view = listed(s.question);
					turnTo(s.question, cell, view.indexOf(cell) < view.indexOf(cur) ? -1 : 1);
				}
				return true;
			}
		} else if (s.gender) {
			int row = rowAt(s, mx, my);
			if (row >= 0) {
				draft.gender = row;
				click();
				return true;
			}
		} else if (s.people && bloodPage()) {
			int row = rowAt(s, mx, my);
			List<Heritage.Kind> rows = bloodRows();
			if (row >= 0 && row < rows.size()) {
				draft.people = rows.get(row).ordinal();
				draft.look = -1;
				click();
				return true;
			}
		} else if (s.people) {
			int row = rowAt(s, mx, my);
			RaisedPeoples.People p = peopleAt(row);
			if (p != null) {
				if (peopleOpen(p.ordinal())) {
					draft.people = p.ordinal();
					// (a people that makes another blood drops a look picked for the old one)
					draft.look = -1;
					click();
				}
				return true;
			}
		} else if (s.question != null) {
			int row = rowAt(s, mx, my);
			if (row >= 0) {
				if (s.realm) {
					int id = realms.get(row).id();
					if (id != realmOf(s.question)) {
						// (gb-realmcards) the one picked walks over from its card to the review card
						walkRealm = id;
						walkAt = System.currentTimeMillis();
						walkFromX = cardX(row) + CARD_W / 2.0F;
						walkFromY = cardY(row) + CARD_TOP;
					}
					setRealm(s.question, id);
				} else {
					int index = listed(s.question).get(row);
					if (!open(s.question.answers().get(index))) {
						return true;
					}
					pickAnswer(s.question, index);
				}
				click();
				return true;
			}
		} else {
			int chip = chipAt(mx, my);
			if (chip >= 0) {
				draft.option = chip;
				click();
				return true;
			}
			// (0.7.420) a flaw or a switch of a harder life
			int choice = choiceAt(mx, my);
			if (choice >= 0 && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				// (0.7.457) Andy: "i still cant tick any flaws or switches". 26.3 numbers the mouse buttons from 1 (left 1,
				// right 3), so the left button was never 0 and no flip ever came
				flip(choice);
				click();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/**
	 * Picks answer {@code index} of {@code q} (a row clicked, or (Andy 2026-12-16) the one turned to on a question page's
	 * arrows), dropping what was picked over or after it that no longer fits.
	 */
	private static void pickAnswer(Question q, int index) {
		if (draft.answers[q.ordinal()] == index) {
			return;
		}
		Answer a = q.answers().get(index);
		draft.answers[q.ordinal()] = index;
		// (0.7.448) a new birthplace drops what its blood was never asked (a vat-born's Tinkerer, a noble house)
		if (q == Question.BORN) {
			for (Question other : Question.values()) {
				Answer had = other == Question.BORN || other == Question.ROAD ? null : picked(other);
				if (had != null && !had.fits(bornAs())) {
					draft.answers[other.ordinal()] = -1;
				}
			}
		}
		// a new answer drops what was picked over it
		if (q == Question.BORN) {
			draft.heritage = -1;
		}
		if (q == Question.YOUTH) {
			draft.cls = -1;
		}
		// (0.7.349) a road that fixes the heritage drops one picked over the story's; a new birthplace drops a road it shuts
		if (q == Question.ROAD && (a.makes() != null || !a.onlyFor().isEmpty())) {
			draft.heritage = -1;
			draft.look = -1;
		}
		Answer road = picked(Question.ROAD);
		if (q == Question.BORN && road != null && !open(road)) {
			draft.answers[Question.ROAD.ordinal()] = -1;
		}
		// a new birthplace starts its look over; a new youth its option
		if (q == Question.BORN || q == Question.CHILDHOOD) {
			draft.look = -1;
		}
		if (q == Question.YOUTH) {
			draft.option = -1;
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (modal()) {
			return true;
		}
		// (0.7.356) the wheel turns the carousel
		if (carousel(step()) && scrollY != 0) {
			turn(scrollY > 0 ? -1 : 1);
			return true;
		}
		// (Andy 2026-12-16) on a question page the wheel scrolls the text box while over it, and turns the answers elsewhere
		if (answerCarousel(step()) && scrollY != 0) {
			if (Ui.over((int)mouseX, (int)mouseY, this.textBox[0], this.textBox[1], this.textBox[2], this.textBox[3])) {
				return this.picker.scrolled(mouseX, mouseY, scrollY, 0);
			}
			turn(scrollY > 0 ? -1 : 1);
			return true;
		}
		if (pickerPage(step())) {
			return this.picker.scrolled(mouseX, mouseY, scrollY, rowCount(step())) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}
		if (this.contentH > this.viewH && mouseX >= paneX()) {
			this.scroll = Math.clamp(this.scroll - (int)Math.round(scrollY * SCROLL_STEP), 0, this.contentH - this.viewH);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// (0.7.356) left and right (or A and D) turn the carousel
		if (!modal() && (carousel(step()) || answerCarousel(step()))) {
			int key = event.key();
			if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
				turn(-1);
				return true;
			}
			if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
				turn(1);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private static boolean over(@Nullable Button b, int mx, int my) {
		return b != null && b.visible && b.active && b.isMouseOver(mx, my);
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------

	/** (0.7.238) Andy: black behind the story, never the world they're about to land in. */
	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		StoryCurtain.background(graphics, this);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (done() || tabbed()) {
			onClose();
			return;
		}
		// a Cleric's (a Warlock's) patron is the faith page's, however the option was last moved
		if (patronChip() >= 0) {
			draft.option = patronChip();
		}
		Step s = step();
		// Andy: "every new window should start you at the top of the scrolling list": a page shown anew starts at its top
		if (!s.equals(this.shownStep)) {
			int dir = this.shownStep == null || this.shownIndex < 0 ? 0 : Integer.signum(draft.step - this.shownIndex);
			this.shownStep = s;
			this.scroll = 0;
			this.picker.toTop();
			if (dir != 0) {
				if (pickerPage(s) && !answerCarousel(s)) {
					this.stepSlide.go(dir);
				} else {
					slide(dir);
				}
			}
		}
		this.shownIndex = draft.step;
		if (this.cards != (s.summary() && draft.explicit)) {
			rebuildWidgets();
		}
		narrate(s, this.asking);
		int x = left(), y = top(), w = panelW(), h = panelH();
		graphics.fillGradient(0, 0, this.width, this.height, 0xE51B120C, 0xED0C0908);
		boolean wheel = carousel(s), picking = pickerPage(s);
		if (picking) {
			placePicker();
			this.stepSlide.begin(graphics, 0, 0, this.width, this.height);
			pickerPage(graphics, s, mouseX, mouseY);
			this.stepSlide.end(graphics);
		} else {
			Ui.panelFramed(graphics, x, y, w, h, ACCENT);
			if (wheel) {
				carouselPage(graphics, mouseX, mouseY);
			} else {
				page(graphics, s, mouseX, mouseY);
			}
		}

		int chapters = steps().size();
		int barX = picking ? PickerLayout.MARGIN : x + 6, barW = picking ? this.width - 2 * barX : w - 12;
		int barY = picking ? 19 : y + HEADER - 4;
		for (int i = 0; i < chapters; i++) {
			int start = barX + i * barW / chapters;
			graphics.fill(start, barY, barX + (i + 1) * barW / chapters - 2, barY + 2,
				i == draft.step ? 0xFFFFDB90 : i < draft.step ? ACCENT : 0xFF554334);
		}
		if (!picking) {
			int fy = y + h - FOOTER + 4;
			int base = s.summary() ? paneX() : x;
			int room = x + w - base - 12;
			int bw = Math.min(60, room / (this.later == null ? 3 : 4) - 3);
			int nw = Math.min(110, s.summary() ? room / 2 - 4 : room / 3);
			place(this.back, base + 6, fy, bw);
			place(this.later, base + 10 + bw, fy, bw);
			int offset = this.later == null ? bw + 4 : 2 * bw + 8;
			place(this.skip, base + 6 + offset, fy, Math.max(1, room - offset - nw - 4));
			place(this.next, x + w - 6 - nw, fy, nw);
		}
		for (Button b : new Button[] {this.prev, this.after}) {
			if (b != null) {
				b.visible = (wheel || answerCarousel(s)) && !this.asking;
			}
		}
		if (wheel) {
			// (the question pages move the arrows into their left half: back where the road has them)
			int arrowY = top() + HEADER + (panelH() - HEADER - FOOTER - STRIP_H - 4) / 2 - 10;
			if (this.prev != null) {
				this.prev.setPosition(left() + 4, arrowY);
			}
			if (this.after != null) {
				this.after.setPosition(left() + panelW() - 4 - ARROW_W, arrowY);
			}
		}
		if (!wheel && !picking) {
			if (this.tone != null) {
				this.tone.visible = false;
			}
			GreenskinLooks.previewTone = -1.0F;
		}
		if (this.lockedButton != null) {
			int locked = roadView(true).size();
			this.lockedButton.visible = wheel && !this.asking && (this.showLocked || locked > 0);
			this.lockedButton.setMessage(this.showLocked ? Component.translatable("gui.jaymoskingdoms.story.open_starts", roadView(false).size())
				: Component.translatable("gui.jaymoskingdoms.story.locked", locked));
		}

		if (this.next != null) {
			// (0.7.356) with MCA's creator to come the story's page leads on to it; after it, the road's last page sets out
			boolean last = draft.step >= steps().size() - 1;
			String label = roadOnly() ? last ? "gui.jaymoskingdoms.story.live" : "gui.jaymoskingdoms.story.next"
				: s.summary() ? vile() && !vileDone() ? "gui.jaymoskingdoms.story.vile_road" : creatorAhead ? "gui.jaymoskingdoms.story.creator" : "gui.jaymoskingdoms.story.live"
				: s.people && vileRoad(picked(Question.ROAD)) ? "gui.jaymoskingdoms.story.live" : "gui.jaymoskingdoms.story.next";
			// (gb-realmcards) a realm picked, the review card is confirmed
			if (s.realm && answered(s) && !(roadOnly() && last)) {
				label = "gui.jaymoskingdoms.story.confirm";
			}
			this.next.setMessage(Component.translatable(label));
			this.next.active = answered(s);
		}
		if (this.back != null) {
			this.back.active = draft.step > 0 || draft.explicit || roadOnly() && McaCompat.LOADED;
		}
		if (this.look != null) {
			Heritage.Kind kind = heritage();
			// (Andy 2026-12-12, "random=look") a Vile soul's look is drawn at random: no look to pick
			this.look.visible = s.summary() && !draft.explicit && kind != null && !vile();
			if (kind != null) {
				this.look.setMessage(Component.translatable("gui.jaymoskingdoms.heritage.variant", HeritageVariants.title(kind, lookIndex()),
					lookIndex() + 1, HeritageVariants.looks(kind) + 1));
			}
		}
		Heritage.Kind kind = heritage();
		Classes.PlayerClass cls = youthClass();
		if (this.heritageButton != null) {
			this.heritageButton.visible = s.summary() && !draft.explicit && kind != null && !vile();
			if (kind != null) {
				this.heritageButton.setMessage(Component.translatable("gui.jaymoskingdoms.story.heritage", Component.translatable("heritage.jaymoskingdoms." + kind.key()))
					.withColor(draft.heritage >= 0 ? ACCENT : Ui.TEXT));
			}
		}
		if (this.classButton != null) {
			this.classButton.visible = s.summary() && !draft.explicit && cls != null;
			if (cls != null) {
				this.classButton.setMessage(Component.translatable("gui.jaymoskingdoms.story.class", Component.translatable("class.jaymoskingdoms." + cls.key()))
					.withColor(draft.cls >= 0 ? ACCENT : Ui.TEXT));
			}
		}
		if (this.skip != null) {
			// (Andy: "gender should be before you can select skip the story")
			this.skip.visible = (s.question != null || s.gender) && !roadOnly() && (!McaCompat.LOADED || draft.gender >= 0);
		}
		if (modal()) {
			if (offered != null) {
				keepAsk(graphics);
			} else {
				ask(graphics);
			}
			for (Button b : new Button[] {this.next, this.back, this.look, this.heritageButton, this.classButton, this.later, this.skip}) {
				if (b != null) {
					b.visible = false;
				}
			}
		} else {
			// (0.7.282) the footer comes back once the ask is answered: without this, Next and Back stayed hidden
			// after a skip and the story could never be lived
			for (Button b : new Button[] {this.next, this.back, this.later}) {
				if (b != null) {
					b.visible = true;
				}
			}
		}
		boolean asked = this.asking && offered == null;
		if (this.skipYes != null && this.skipNo != null) {
			this.skipYes.visible = asked;
			this.skipNo.visible = asked;
		}
		if (this.fateAll != null) {
			this.fateAll.visible = asked;
		}
		if (this.guidedHour != null) {
			this.guidedHour.visible = asked && ClientPlayNetworking.canSend(LifeStory.Guide.TYPE);
		}
		if (this.pastFace != null) {
			this.pastFace.visible = asked && CharacterPresets.lastFace() != null && ClientPlayNetworking.canSend(Doppelgangers.Wear.TYPE);
		}
		if (this.keepFace != null && this.dropFace != null) {
			this.keepFace.visible = offered != null;
			this.dropFace.visible = offered != null;
		}
		if (this.squelch != null) {
			// a question page fills the screen and its top right corner is bare; a panel's corner holds its heading, so
			// there it sits in the footer, left of Next
			if (picking || this.next == null) {
				this.squelch.setX(this.width - 4 - NarratorSetting.SIZE);
				this.squelch.setY(4);
			} else {
				this.squelch.setX(this.next.getX() - 4 - NarratorSetting.SIZE);
				this.squelch.setY(this.next.getY());
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// just after the intro typed on black: the page fades in from black, its title (the line that glided up) on top
		long since = System.currentTimeMillis() - arrivedAt;
		if (since >= 0L && since < ARRIVE_MS) {
			float t = since / (float)ARRIVE_MS;
			float dark = 1.0F - t * t * (3.0F - 2.0F * t);
			graphics.fill(0, 0, this.width, this.height, Math.round(dark * 255.0F) << 24);
			if (arriveKeepsTitle && picking) {
				Ui.lineCentred(graphics, this.font, heading(s), this.width / 2, StoryIntroScreen.TITLE_Y, this.width - 2 * PickerLayout.MARGIN, ACCENT);
			}
		}
	}

	/** A page as it always was: the answers (or the story) down the right, the one pointed at told on the left. */
	private void page(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		int x = left(), y = top(), h = panelH();
		graphics.fill(x + tellWidth() - 1, y + 4, x + tellWidth(), y + h - 4, Ui.ROW);
		// the header over the right: the question (or the realm's, or the story's); (0.7.269) the line under it is only heard
		int px = paneX(), pw = paneW();
		Ui.line(graphics, this.font, heading(s), px + 8, y + 7, pw - 16, Ui.TEXT);
		Ui.rule(graphics, px + 6, px + pw - 6, y + HEADER - 4);

		int viewTop = y + HEADER, viewBottom = y + h - FOOTER;
		this.viewH = viewBottom - viewTop;
		graphics.enableScissor(px + 1, viewTop, px + pw - 1, viewBottom);
		// a page shown anew slides in under its heading
		graphics.pose().pushMatrix();
		graphics.pose().translate(slideOff(), 0);
		if (s.sparks) {
			sparksPage(graphics, mouseX, mouseY);
		} else if (!s.summary()) {
			rows(graphics, s, mouseX, mouseY);
		} else if (draft.explicit) {
			// (the cards are widgets, drawn with the buttons)
			this.contentH = 0;
		} else {
			summary(graphics, mouseX, mouseY);
		}
		graphics.pose().popMatrix();
		graphics.disableScissor();
		Ui.scrollbar(graphics, px + pw - 4, viewTop, this.viewH, this.viewH, this.contentH, this.scroll);

		tell(graphics, s, mouseX, mouseY);
	}

	// ---- the road's carousel (0.7.356) -------------------------------------------------------------------------------

	/**
	 * (0.7.356) Each start's backdrop behind the figure: the sky's top and foot, and the ground (ARGB), by road key. A
	 * start without one stands on a dusk road.
	 */
	static final java.util.Map<String, int[]> BACKDROPS = java.util.Map.ofEntries(
		java.util.Map.entry("city", new int[] {0xFF3A2A4A, 0xFFC08050, 0xFF6A5A4A}),
		java.util.Map.entry("banished", new int[] {0xFF2A2A34, 0xFF6A5A5A, 0xFF4A3A2A}),
		java.util.Map.entry("cave", new int[] {0xFF08080C, 0xFF20242C, 0xFF3A3A40}),
		java.util.Map.entry("shipwreck", new int[] {0xFF4A6A8A, 0xFF8AB0C8, 0xFFC8B880}),
		java.util.Map.entry("sworn", new int[] {0xFF3A4A6A, 0xFF8A9AB0, 0xFF6A6A6A}),
		// a white city under a sea sky
		java.util.Map.entry("honor_squire", new int[] {0xFF4A7AB0, 0xFFD8E4EC, 0xFF9A9A94}),
		java.util.Map.entry("village", new int[] {0xFF5A8AC8, 0xFFB0D0E8, 0xFF5A8A3A}),
		java.util.Map.entry("monolith", new int[] {0xFF2A1A4A, 0xFF7A5AA0, 0xFF5A5A62}),
		java.util.Map.entry("wild", new int[] {0xFF4A7AA8, 0xFFA8C8D8, 0xFF3A6A2A}),
		java.util.Map.entry("skyfall", new int[] {0xFF1A2A6A, 0xFF8AA8E8, 0xFF7A5A3A}),
		java.util.Map.entry("timelost", new int[] {0xFF0A1A2A, 0xFF2A7A8A, 0xFF3A4A52}),
		java.util.Map.entry("burned", new int[] {0xFF2A0A0A, 0xFFC04A1A, 0xFF2A2420}),
		java.util.Map.entry("snowed", new int[] {0xFF8A9AB0, 0xFFE0E8F0, 0xFFF4F8FC}),
		java.util.Map.entry("captive", new int[] {0xFF2A1A12, 0xFF8A5A3A, 0xFF4A3A2A}),
		java.util.Map.entry("whalers", new int[] {0xFF2A3A4A, 0xFF7A8A9A, 0xFF1A3A5A}),
		java.util.Map.entry("unarmed", new int[] {0xFF2A2A2A, 0xFF6A6A6A, 0xFF4A4A4A}),
		// (0.7.412) the hard roads: a camp's firelight, a bare wasteland, a cell's cold stone, a night street, a den's lamplight, a haven's far lights
		java.util.Map.entry("chained", new int[] {0xFF1A1410, 0xFF5A3A2A, 0xFF3A2E24}),
		java.util.Map.entry("rock_bottom", new int[] {0xFF1A1A1E, 0xFF4A4A44, 0xFF3A3830}),
		java.util.Map.entry("sentenced", new int[] {0xFF0C0C10, 0xFF2A2E38, 0xFF4A4A50}),
		java.util.Map.entry("evicted", new int[] {0xFF1A1A3A, 0xFF6A5A7A, 0xFF4A4448}),
		java.util.Map.entry("hideout", new int[] {0xFF0A0A12, 0xFF3A2A1A, 0xFF2A1E16}),
		java.util.Map.entry("cast_out", new int[] {0xFF1A2A2E, 0xFF5A7A6A, 0xFF3A4A3A}),
		// (0.7.443) a camp's smoky dusk over bog ground
		java.util.Map.entry("greenskin", new int[] {0xFF1E2416, 0xFF7A6A3A, 0xFF3A4428}),
		// (0.7.414) the kit roads: a dusk road with a far fire, a King's Road under morning light, a meadow at first light, a grey dawn over a bare moor
		java.util.Map.entry("heirloom", new int[] {0xFF1A2230, 0xFF9A6A4A, 0xFF3A3A32}),
		java.util.Map.entry("trader", new int[] {0xFF5A7AA8, 0xFFE0C890, 0xFF8A7A5A}),
		java.util.Map.entry("pup", new int[] {0xFF6A9AC8, 0xFFE8E0B0, 0xFF5A9A3A}),
		java.util.Map.entry("nobodies", new int[] {0xFF3A4048, 0xFF8A8A82, 0xFF4A4438}),
		// (0.7.417) the powered roads: a lab's green glass and lamplight, a workshop's brass dusk, a sky with the moon rising red over a field
		java.util.Map.entry("lab", new int[] {0xFF0C1A14, 0xFF4A9A6A, 0xFF3A3A34}),
		java.util.Map.entry("android", new int[] {0xFF14181E, 0xFF8A7A5A, 0xFF4A4C50}),
		java.util.Map.entry("moon_cursed", new int[] {0xFF0A0610, 0xFFA02A2A, 0xFF2A2A2E}),
		java.util.Map.entry("bitten", new int[] {0xFF1A0A12, 0xFF7A1A28, 0xFF30262C}),
		java.util.Map.entry("moon", new int[] {0xFF000004, 0xFF10101A, 0xFFB8B8C0}),
		java.util.Map.entry("verdant", new int[] {0xFF2A6A2A, 0xFF9AD07A, 0xFF4A8A2A}),
		java.util.Map.entry("rustfall", new int[] {0xFF3A1A0A, 0xFFA05A2A, 0xFF5A3A2A}),
		java.util.Map.entry("maw", new int[] {0xFF000000, 0xFF3A1E12, 0xFF242020}),
		java.util.Map.entry("demon", new int[] {0xFF1A0000, 0xFF8A1A1A, 0xFF3A1010}),
		java.util.Map.entry("afterlife", new int[] {0xFFB0C8E8, 0xFFF8F0D0, 0xFFF0F0F0}),
		java.util.Map.entry("fate", new int[] {0xFF0A0A2A, 0xFF4A2A7A, 0xFF2A2A3A}));
	static final int[] DUSK = {0xFF2A2A4A, 0xFF8A6A6A, 0xFF4A4A3A};

	/** (0.7.412) The colour of each difficulty mark (by {@link LifeStory.Mark} ordinal): green, gold, orange, red, deep red, grey (fate's). */
	static final int[] MARK_COLORS = {0xFF6ABF6A, 0xFFD6C25A, 0xFFE0903A, 0xFFD0503A, 0xFFB02A2A, 0xFF9A9AB0};

	/** (0.7.412) A start's card line: its difficulty mark and starting purse. */
	private static Component terms(LifeStory.Start start) {
		LifeStory.Terms t = LifeStory.terms(start);
		Component purse = start == LifeStory.Start.FATE ? Component.translatable("gui.jaymoskingdoms.story.purse.varies")
			: t.purse() == 0 ? Component.translatable("gui.jaymoskingdoms.story.purse.none")
			: Component.translatable(t.purse() == 1 ? "gui.jaymoskingdoms.story.purse.one" : "gui.jaymoskingdoms.story.purse", t.purse());
		return Component.translatable("gui.jaymoskingdoms.story.terms", Component.translatable("gui.jaymoskingdoms.story.mark." + t.mark().key()), purse);
	}

	/**
	 * (Andy 2026-12-16) Whether page {@code s} is a question shown one answer at a time like the road: its picture large on
	 * the left with arrows and a strip, its account under it, you large on the right. Every question page but the road's
	 * (which has its own carousel), the realms it names and the peoples' and bloods' pages.
	 */
	private static boolean answerCarousel(Step s) {
		return s.question != null && !s.realm && !s.people && s.question != Question.ROAD;
	}

	/** (0.7.356) Whether page {@code s} is the road's carousel (not the realm it names). */
	private static boolean carousel(Step s) {
		return s.question == Question.ROAD && !s.realm && !s.people;
	}

	/**
	 * (0.7.451) The starts the carousel goes through, as indices into the road's answers: those open to this story, or
	 * ({@code locked}) the rest, each in the road's order.
	 */
	private static List<Integer> roadView(boolean locked) {
		List<Answer> roads = Question.ROAD.answers();
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < roads.size(); i++) {
			// (the Vile soul's card shows only while it is ticked, and then it's the only one: no others shown shut)
			if (vileRoad(roads.get(i)) != vile()) {
				continue;
			}
			if (open(roads.get(i)) != locked) {
				out.add(i);
			}
		}
		return out;
	}

	private List<Integer> roadView() {
		return roadView(this.showLocked);
	}

	/** Starts a carousel's (or a framed page's) slide in from {@code dir}'s side, unless Screen motion is off. */
	private void slide(int dir) {
		this.slidAt = System.currentTimeMillis();
		this.slideDir = com.jaymoskingdoms.client.ui.ScreenMotion.on() ? dir : 0;
	}

	/** Where a framed page's contents are in their slide now (0 when still). */
	private int slideOff() {
		float t = Math.min(1F, (System.currentTimeMillis() - this.slidAt) / (float)SLIDE_MS);
		return Math.round(this.slideDir * (1F - (1F - (1F - t) * (1F - t) * (1F - t))) * SLIDE_PX);
	}

	/** (0.7.451) Over to the locked starts, or back to the open ones (the first of them shown, unless one already is). */
	private void flipLocked() {
		this.showLocked = !this.showLocked;
		List<Integer> view = roadView();
		int ri = Question.ROAD.ordinal();
		if (!view.contains(draft.answers[ri])) {
			draft.answers[ri] = view.isEmpty() ? -1 : view.get(0);
		}
		slide(this.showLocked ? 1 : -1);
	}

	/** (0.7.356) Turns the carousel one start back ({@code -1}) or on ({@code 1}), wrapping (through the starts in view). */
	private void turn(int dir) {
		// (Andy 2026-12-16) a question page's arrows turn its answers
		Step s = step();
		if (answerCarousel(s)) {
			List<Integer> answers = listed(s.question);
			if (!answers.isEmpty()) {
				int at = answers.indexOf(draft.answers[s.question.ordinal()]), n = answers.size();
				turnTo(s.question, answers.get(at < 0 ? (dir > 0 ? 0 : n - 1) : Math.floorMod(at + dir, n)), dir);
			}
			return;
		}
		List<Integer> view = roadView();
		if (view.isEmpty()) {
			return;
		}
		int at = view.indexOf(draft.answers[Question.ROAD.ordinal()]), n = view.size();
		pickRoad(view.get(at < 0 ? (dir > 0 ? 0 : n - 1) : Math.floorMod(at + dir, n)), dir);
	}

	/** (0.7.356) Shows (and picks, if it's open) road {@code i}, sliding in from {@code dir}'s side. */
	private void pickRoad(int i, int dir) {
		Answer a = Question.ROAD.answers().get(i);
		if (draft.answers[Question.ROAD.ordinal()] != i) {
			// (a page after another card picked something else)
			draft.people = -1;
		}
		draft.answers[Question.ROAD.ordinal()] = i;
		// (0.7.349) a road that fixes the heritage drops one picked over the story's
		if (a.makes() != null || !a.onlyFor().isEmpty()) {
			draft.heritage = -1;
			draft.look = -1;
		}
		slide(dir);
		click();
	}

	/** (0.7.356) The strip's first cell's left edge: centred when it fits, else scrolled to keep the shown start in the middle. */
	private int stripStart() {
		List<Integer> shown = roadView();
		int n = shown.size(), view = panelW() - 16, total = n * CELL_W;
		if (total <= view) {
			return left() + 8 + (view - total) / 2;
		}
		int cur = Math.max(0, shown.indexOf(draft.answers[Question.ROAD.ordinal()]));
		return left() + 8 - Math.clamp(cur * CELL_W + CELL_W / 2 - view / 2, 0, total - view);
	}

	private int stripY() {
		return top() + panelH() - FOOTER - STRIP_H;
	}

	/** (0.7.356) The strip's cell under the mouse, or -1. */
	private int cellAt(int mx, int my) {
		int y = stripY();
		if (my < y || my >= y + STRIP_H - 4 || mx < left() + 8 || mx >= left() + panelW() - 8) {
			return -1;
		}
		int i = Math.floorDiv(mx - stripStart(), CELL_W);
		List<Integer> view = roadView();
		return i >= 0 && i < view.size() ? view.get(i) : -1;
	}

	/**
	 * (0.7.356) The road, one start at a time: its picture large on the left over its name, its line of your past and
	 * what it gives; you on the right acting it out on a backdrop of the place; the strip of every start under them.
	 */
	private void carouselPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<Answer> roads = Question.ROAD.answers();
		int ri = Question.ROAD.ordinal();
		// (0.7.451) the open starts, or the locked ones; the locked menu with none left in it goes back to the open
		List<Integer> view = roadView();
		if (this.showLocked && view.isEmpty()) {
			this.showLocked = false;
			view = roadView();
		}
		// (the first start in view is shown when none in it is picked yet)
		if (!view.contains(draft.answers[ri])) {
			draft.answers[ri] = view.isEmpty() ? -1 : view.get(0);
		}
		int cur = Math.max(0, draft.answers[ri]);
		Answer a = roads.get(cur);
		int x = left(), y = top(), w = panelW();
		Ui.line(graphics, this.font, Component.translatable(this.showLocked ? "gui.jaymoskingdoms.story.locked_title" : "story.jaymoskingdoms.road.title"),
			x + 8, y + 7, w - 80 - LOCKED_W, this.showLocked ? Ui.DIM : Ui.TEXT);
		Ui.lineRight(graphics, this.font, Component.literal((view.indexOf(cur) + 1) + " / " + view.size()), x + w - 8, y + 7, 60, Ui.DIM);
		Ui.rule(graphics, x + 6, x + w - 6, y + HEADER - 4);

		int sx0 = x + ARROW_W + 8, sx1 = x + w - ARROW_W - 8, sy0 = y + HEADER, sy1 = stripY() - 4;
		int textW = (int)((sx1 - sx0) * TEXT_SHARE), split = sx0 + textW;
		float t = Math.min(1F, (System.currentTimeMillis() - this.slidAt) / (float)SLIDE_MS);
		int off = Math.round(this.slideDir * (1F - (1F - (1F - t) * (1F - t) * (1F - t))) * SLIDE_PX);

		// the place: its sky and ground, framed
		int bx0 = split + 6, bx1 = sx1, ground = sy1 - (sy1 - sy0) / 5;
		int[] colors = BACKDROPS.getOrDefault(a.key(), DUSK);
		Ui.well(graphics, bx0 - 1, sy0 - 1, bx1 - bx0 + 2, sy1 - sy0 + 2);
		graphics.fillGradient(bx0, sy0, bx1, ground, colors[0], colors[1]);
		graphics.fill(bx0, ground, bx1, sy1, colors[2]);
		graphics.fill(bx0, ground, bx1, ground + 1, 0x40000000);
		graphics.fillGradient(bx0, ground + 1, bx1, sy1, 0x00000000, 0x60000000);

		// (0.7.474) the greenskin road: you're drawn a half-orc on the slider's skin, the slider along the foot of the place
		// ((Andy 2026-12-11) the card holds every people now: the slider shows here once the half-orc is picked on its page)
		boolean greenskin = a.start() == LifeStory.Start.GREENSKIN && open(a) && draft.people == RaisedPeoples.People.HALF_ORC.ordinal();
		GreenskinLooks.previewTone = greenskin ? draft.tone : -1.0F;
		if (this.tone != null) {
			this.tone.visible = greenskin && !this.asking;
			this.tone.setX(bx0 + 4);
			this.tone.setY(sy1 - TONE_H - 3);
			this.tone.setWidth(bx1 - bx0 - 8);
			if (greenskin && !this.asking) {
				// the slider's skins, end to end, just over it
				int rx0 = bx0 + 4, rx1 = bx1 - 4, ry = sy1 - TONE_H - 8;
				for (int rx = rx0; rx < rx1; rx++) {
					graphics.fill(rx, ry, rx + 1, ry + 4, GreenskinLife.toneColor((rx - rx0) / (float)Math.max(1, rx1 - rx0 - 1)));
				}
			}
		}
		graphics.enableScissor(sx0, sy0, sx1, sy1);
		// you, acting the start out on the ground of the place
		figure(graphics, new Step(Question.ROAD, false, false), -1, -1, bx0 + off, sy0 + 4, bx1 + off, ground + (sy1 - ground) / 2, true);

		// its picture, large
		int ix = sx0 + off, wx = ix + (textW - ICON_WELL) / 2, wy = sy0 + 4;
		Ui.well(graphics, wx, wy, ICON_WELL, ICON_WELL);
		int size = 16 * ICON_SCALE;
		graphics.pose().pushMatrix();
		graphics.pose().translate(wx + (ICON_WELL - size) / 2F, wy + (ICON_WELL - size) / 2F);
		graphics.pose().scale(ICON_SCALE, ICON_SCALE);
		graphics.item(com.jaymoskingdoms.player.gear.Crude.stack(a.icon()), 0, 0);
		graphics.pose().popMatrix();
		boolean open = open(a);
		if (!open) {
			graphics.fill(wx + 1, wy + 1, wx + ICON_WELL - 1, wy + ICON_WELL - 1, 0x90000000);
		}

		// its name, its line of your past, and what it gives
		Component name = Component.translatable("story.jaymoskingdoms.road." + a.key());
		int ny = wy + ICON_WELL + 6;
		int descriptionY = ny;
		for (var line : this.font.split(name, textW - 8)) {
			graphics.centeredText(this.font, line, ix + textW / 2, descriptionY, open ? ACCENT : Ui.HINT);
			descriptionY += Ui.LINE;
		}
		descriptionY += 3;
		List<Component> lines = new ArrayList<>();
		boolean earned = earned(a);
		Component quick = earned ? quickLine(Question.ROAD, a) : null;
		if (quick != null) {
			lines.add(quick.copy().withColor(Ui.DIM));
		}
		if (a.start() != null) {
			int markColor = MARK_COLORS[LifeStory.terms(a.start()).mark().ordinal()];
			lines.add(terms(a.start()).copy().withColor(open ? markColor : Ui.HINT));
		}
		// (0.7.417, Start Together) a party mate who took this road: you will wake beside them
		for (LifeStory.Mate mate : mates) {
			if (mate.road().equals(a.key())) {
				lines.add(Component.translatable(mate.realm().isEmpty() ? "gui.jaymoskingdoms.story.together" : "gui.jaymoskingdoms.story.together.realm",
					mate.name(), mate.realm()).withColor(ACCENT));
			}
		}
		// (0.7.419) a road not earned yet shows only its one oblique hint, nothing of what it is
		Component line = earned ? account(Question.ROAD, a) : null;
		if (line != null) {
			lines.add(line);
		}
		if (!open) {
			lines.add(reason(a).withColor(earned ? Ui.BAD : Ui.DIM));
		}
		graphics.disableScissor();
		block(graphics, lines, earned ? gives(Question.ROAD, a, false) : List.of(), sx0 - 9 + off, descriptionY + 2, textW + 10, sy1);

		// the strip: every start, the shown one marked, those not open dimmed
		int stripY = stripY(), x0 = stripStart();
		int hover = cellAt(mouseX, mouseY);
		graphics.enableScissor(x + 8, stripY, x + w - 8, stripY + STRIP_H - 4);
		for (int k = 0; k < view.size(); k++) {
			int i = view.get(k), cx = x0 + k * CELL_W;
			boolean shown = i == cur, can = open(roads.get(i));
			graphics.fill(cx + 1, stripY, cx + CELL_W - 1, stripY + STRIP_H - 4, shown ? Ui.ROW_PICKED : i == hover ? Ui.ROW_HOVER : Ui.ROW_ALT);
			if (shown) {
				graphics.fill(cx + 1, stripY + STRIP_H - 6, cx + CELL_W - 1, stripY + STRIP_H - 4, ACCENT);
			}
			graphics.item(com.jaymoskingdoms.player.gear.Crude.stack(roads.get(i).icon()), cx + (CELL_W - 16) / 2, stripY + 2);
			if (roads.get(i).start() != null) {
				// (0.7.412) a thin bar in the difficulty's colour along the cell's top
				graphics.fill(cx + 1, stripY, cx + CELL_W - 1, stripY + 2, MARK_COLORS[LifeStory.terms(roads.get(i).start()).mark().ordinal()]);
			}
			if (!can) {
				graphics.fill(cx + 1, stripY, cx + CELL_W - 1, stripY + STRIP_H - 4, 0xA014100C);
			}
		}
		graphics.disableScissor();
	}

	// ---- (Andy 2026-12-16) the gender page's halves and the question pages' one-at-a-time layout -----------------------

	/** The question pages' split: the picture and its account take this share of the width, you the rest (Andy: "icon 60 model 40"). */
	static final float ANSWER_SHARE = 0.60F;

	/** Where the question page's text box was drawn last ({x, y, w, h}): the wheel scrolls it while over it. */
	private final int[] textBox = new int[4];

	/** Where the question page's strip was drawn last: its row's top, its first cell's left edge, and its clip ({x0, x1}). */
	private int answerStripY = -1, answerStripX, answerStripX0, answerStripX1;

	/** The gender page's half under the mouse: 0 the man's (left), 1 the woman's (right), -1 neither. */
	private int genderAt(int mouseX, int mouseY) {
		int top = this.picker.bodyTop, bottom = this.picker.bodyBottom;
		if (mouseY < top || mouseY >= bottom || mouseX < PickerLayout.MARGIN || mouseX >= this.width - PickerLayout.MARGIN) {
			return -1;
		}
		return mouseX < this.width / 2 ? 0 : 1;
	}

	/**
	 * (Andy 2026-12-16) "This screen should be split down the middle half and half, Man and Woman": you drawn large in each
	 * half, a man on the left and a woman on the right, named under; a click picks one, and the picked half has the gold rim.
	 */
	private void genderPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		this.picker.fit(this.width, this.height - FOOTER, 0, 0);
		this.picker.header(graphics, this.font, heading(Step.GENDER), null, ACCENT);
		LocalPlayer player = this.minecraft.player;
		int top = this.picker.bodyTop, bottom = this.picker.bodyBottom, h = bottom - top;
		int total = this.width - 2 * PickerLayout.MARGIN, half = (total - PickerLayout.GAP) / 2;
		int hover = this.asking ? -1 : genderAt(mouseX, mouseY);
		for (int i = 0; i < GENDERS.length; i++) {
			int x = PickerLayout.MARGIN + i * (half + PickerLayout.GAP);
			boolean picked = draft.gender == i;
			Ui.panelFramed(graphics, x, top, half, h, ACCENT);
			int sky = bottom - 20;
			// (a see-through wash over the half showed ghost boxes round the figure, which is drawn as a picture of its own:
			// the half pointed at gets a lighter sky instead, all solid)
			boolean lit = hover == i && !picked;
			graphics.fillGradient(x + 4, top + 4, x + half - 4, sky, lit ? 0xFF24213A : 0xFF171525, lit ? 0xFF7A5536 : 0xFF65442B);
			if (player != null) {
				StoryFigure.draw(graphics, player, null, 0, List.of(), ItemStack.EMPTY, x + 5, top + 5, x + half - 5, sky - 2, i);
			}
			Ui.lineCentred(graphics, this.font, Component.translatable("story.jaymoskingdoms.gender." + GENDERS[i]), x + half / 2, sky + 6, half - 12,
				picked ? ACCENT : hover == i ? Ui.TEXT : Ui.DIM);
			if (picked) {
				// the gold edge, two pixels in
				graphics.fill(x + 1, top + 1, x + half - 1, top + 3, ACCENT);
				graphics.fill(x + 1, bottom - 3, x + half - 1, bottom - 1, ACCENT);
				graphics.fill(x + 1, top + 3, x + 3, bottom - 3, ACCENT);
				graphics.fill(x + half - 3, top + 3, x + half - 1, bottom - 3, ACCENT);
			}
		}
	}

	/** Shows (and so picks) answer {@code index} of {@code q}, sliding in from {@code dir}'s side. */
	private void turnTo(Question q, int index, int dir) {
		pickAnswer(q, index);
		slide(dir);
		click();
	}

	/** The question page's strip cell under the mouse (an index into {@code q}'s answers), or -1. */
	private int answerCellAt(Question q, int mx, int my) {
		int y = this.answerStripY;
		if (y < 0 || my < y || my >= y + STRIP_H - 4 || mx < this.answerStripX0 || mx >= this.answerStripX1) {
			return -1;
		}
		int i = Math.floorDiv(mx - this.answerStripX, CELL_W);
		List<Integer> view = listed(q);
		return i >= 0 && i < view.size() ? view.get(i) : -1;
	}

	/** An answer's picture at {@code x, y}, {@code scale} times its 16 pixels: a faith's shrine glyph, else its item. */
	private static void answerIcon(GuiGraphicsExtractor graphics, Answer a, int x, int y, int scale) {
		net.minecraft.resources.Identifier glyph = glyph(a);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		if (glyph != null) {
			drawGlyph(graphics, glyph, 0, 0);
		} else {
			graphics.item(com.jaymoskingdoms.player.gear.Crude.stack(a.icon()), 0, 0);
		}
		graphics.pose().popMatrix();
	}

	/**
	 * (Andy 2026-12-16) A question page one answer at a time: "the icons should replace where the character model is, with
	 * left and right arrows to go back and forth, and model displayed on the right, large". On the left its picture large
	 * between the arrows, its name, the account the info panel gave (story, strengths and weaknesses) in a box under it and
	 * the strip of every answer at the foot; on the right you, built up by every answer so far, filling the column. The
	 * answer shown is the one picked: Next takes it, if it is open.
	 */
	private void answerPage(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		Question q = java.util.Objects.requireNonNull(s.question);
		List<Integer> view = listed(q);
		int qi = q.ordinal();
		// the first open answer is shown (and picked) when none in view is yet
		if (!view.isEmpty() && !view.contains(draft.answers[qi])) {
			int first = view.get(0);
			for (int i : view) {
				if (open(q.answers().get(i))) {
					first = i;
					break;
				}
			}
			pickAnswer(q, first);
		}
		this.picker.fit(this.width, this.height - FOOTER, 0, 0);
		this.picker.header(graphics, this.font, heading(s), null, ACCENT);
		int top = this.picker.bodyTop, bottom = this.picker.bodyBottom, h = bottom - top;
		int total = this.width - 2 * PickerLayout.MARGIN;
		int lx = PickerLayout.MARGIN, lw = (int)((total - PickerLayout.GAP) * ANSWER_SHARE);
		int fx = lx + lw + PickerLayout.GAP, fw = this.width - PickerLayout.MARGIN - fx;

		// you, on the right, large
		Ui.panelFramed(graphics, fx, top, fw, h, ACCENT);
		graphics.fillGradient(fx + 4, top + 4, fx + fw - 4, bottom - 4, 0xFF171525, 0xFF65442B);
		figure(graphics, s, -1, -1, fx + 5, top + 5, fx + fw - 5, bottom - 5, true);

		Ui.panelFramed(graphics, lx, top, lw, h, ACCENT);
		if (view.isEmpty()) {
			this.answerStripY = -1;
			Arrays.fill(this.textBox, 0);
			return;
		}
		int cur = draft.answers[qi];
		Answer a = q.answers().get(cur);
		boolean open = open(a);
		Ui.lineRight(graphics, this.font, Component.literal((view.indexOf(cur) + 1) + " / " + view.size()), lx + lw - 8, top + 6, 60, Ui.DIM);

		float t = Math.min(1F, (System.currentTimeMillis() - this.slidAt) / (float)SLIDE_MS);
		int off = Math.round(this.slideDir * (1F - (1F - (1F - t) * (1F - t) * (1F - t))) * SLIDE_PX);

		// its picture, large, between the arrows
		int scale = Math.clamp((h / 5 - 8) / 16, 1, 4), well = 16 * scale + 8;
		int wx = lx + (lw - well) / 2, wy = top + 8;
		int arrowY = wy + well / 2 - 8;
		if (this.prev != null) {
			this.prev.setPosition(lx + 6, arrowY);
		}
		if (this.after != null) {
			this.after.setPosition(lx + lw - 6 - ARROW_W, arrowY);
		}
		int clip0 = lx + 8 + ARROW_W, clip1 = lx + lw - 8 - ARROW_W;
		graphics.enableScissor(clip0, top + 2, clip1, bottom - 2);
		Ui.well(graphics, wx + off, wy, well, well);
		answerIcon(graphics, a, wx + off + 4, wy + 4, scale);
		if (!open) {
			graphics.fill(wx + off + 1, wy + 1, wx + off + well - 1, wy + well - 1, 0x90000000);
		}
		// its name and its short line
		int ny = wy + well + 6;
		for (var line : this.font.split(Component.translatable(story(q.key() + "." + a.key())), clip1 - clip0 - 4)) {
			graphics.centeredText(this.font, line, lx + lw / 2 + off, ny, open ? ACCENT : Ui.HINT);
			ny += Ui.LINE;
		}
		Component quick = quickLine(q, a);
		if (quick != null) {
			for (var line : this.font.split(quick, clip1 - clip0 - 4)) {
				graphics.centeredText(this.font, line, lx + lw / 2 + off, ny, Ui.DIM);
				ny += Ui.LINE;
			}
		}
		graphics.disableScissor();

		// the strip: every answer, the shown one lit, those not open dimmed
		int stripY = bottom - 6 - (STRIP_H - 4), sx0 = lx + 8, sx1 = lx + lw - 8;
		int n = view.size(), room = sx1 - sx0, stripW = n * CELL_W;
		int at = Math.max(0, view.indexOf(cur));
		int x0 = stripW <= room ? sx0 + (room - stripW) / 2 : sx0 - Math.clamp(at * CELL_W + CELL_W / 2 - room / 2, 0, stripW - room);
		this.answerStripY = stripY;
		this.answerStripX = x0;
		this.answerStripX0 = sx0;
		this.answerStripX1 = sx1;
		int hover = this.asking ? -1 : answerCellAt(q, mouseX, mouseY);
		graphics.enableScissor(sx0, stripY, sx1, stripY + STRIP_H - 4);
		for (int k = 0; k < n; k++) {
			int i = view.get(k), cx = x0 + k * CELL_W;
			boolean shown = i == cur;
			graphics.fill(cx + 1, stripY, cx + CELL_W - 1, stripY + STRIP_H - 4, shown ? Ui.ROW_PICKED : i == hover ? Ui.ROW_HOVER : Ui.ROW_ALT);
			if (shown) {
				graphics.fill(cx + 1, stripY + STRIP_H - 6, cx + CELL_W - 1, stripY + STRIP_H - 4, ACCENT);
			}
			answerIcon(graphics, q.answers().get(i), cx + (CELL_W - 16) / 2, stripY + 2, 1);
			if (!open(q.answers().get(i))) {
				graphics.fill(cx + 1, stripY, cx + CELL_W - 1, stripY + STRIP_H - 4, 0xA014100C);
			}
		}
		graphics.disableScissor();

		// its account, in a box between the name and the strip
		int by = ny + 4, bh = stripY - 6 - by;
		this.textBox[0] = lx + 6;
		this.textBox[1] = by;
		this.textBox[2] = lw - 12;
		this.textBox[3] = Math.max(0, bh);
		if (bh > 24) {
			int row = listed(q).indexOf(cur);
			this.picker.infoAt(graphics, this.font, pickerInfo(s, row), q + "." + row, mouseX, mouseY, lx + 6, by, lw - 12, bh);
		}
	}

	/** (0.7.356) Why an answer can't be picked here. */
	private static net.minecraft.network.chat.MutableComponent reason(Answer a) {
		return !a.offered() ? Component.translatable(a.start() == LifeStory.Start.NOBODIES ? "gui.jaymoskingdoms.story.needs_mca" : "gui.jaymoskingdoms.story.needs_powers")
			: !a.fits(bornAs())
				? Component.translatable("gui.jaymoskingdoms.story.only_for", onlyForNames(a))
				: !woken(a)
					? Component.translatable("heritage.jaymoskingdoms." + a.heritage().key() + ".hint")
				: !earned(a) || !havenMet(a)
					? Component.translatable("story.jaymoskingdoms.road." + a.key() + ".hint")
				: otherFaith(a)
					? Component.translatable("gui.jaymoskingdoms.story.bound_faith",
						Component.translatable("heritage.jaymoskingdoms." + java.util.Objects.requireNonNull(heritage()).key()), java.util.Objects.requireNonNull(com.jaymoskingdoms.player.faith.Faiths.bound(heritage())).named())
					: Component.empty();
	}

	/** Whether an ask is up over the page (the skip-the-story ask, or the kept-face one), so only its buttons answer. */
	private boolean modal() {
		return this.asking || offered != null;
	}

	/**
	 * The kept-face ask, over the dimmed page, as a new life's story opens: the life that ended ({@code offered}), and whether
	 * its face is saved as a preset to wear again, as a doppelganger.
	 */
	private void keepAsk(GuiGraphicsExtractor graphics) {
		Doppelgangers.Offer offer = offered;
		if (offer == null) {
			return;
		}
		graphics.fill(0, 0, this.width, this.height, 0xC0000000);
		int x = (this.width - ASK_W) / 2, y = top() + (panelH() - ASK_H) / 2;
		Ui.panel(graphics, x, y, ASK_W, ASK_H, ACCENT);
		String name = CharacterPresets.faceName(offer);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.doppel.ask", name), x + 10, y + 8, ASK_W - 20, ACCENT);
		int ty = y + 24;
		for (FormattedCharSequence line : this.font.split(Component.translatable("gui.jaymoskingdoms.doppel.desc", name), ASK_W - 20)) {
			if (ty + Ui.LINE > y + ASK_H - 28) {
				break;
			}
			graphics.text(this.font, line, x + 10, ty, Ui.TEXT);
			ty += Ui.LINE;
		}
	}

	/** (0.7.275) The skip-the-story ask, over the dimmed page: the question, what skipping does, and the yes and no under it. */
	private void ask(GuiGraphicsExtractor graphics) {
		if (pickerPage(step())) {
			graphics.fill(0, 0, this.width, this.height, 0xC0000000);
		} else {
			graphics.fill(left(), top(), left() + panelW(), top() + panelH(), 0xC0000000);
		}
		int x = (this.width - ASK_W) / 2, y = top() + (panelH() - ASK_H) / 2;
		Ui.panel(graphics, x, y, ASK_W, ASK_H, ACCENT);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.story.skip.ask"), x + 10, y + 8, ASK_W - 20, ACCENT);
		int ty = y + 24;
		for (FormattedCharSequence line : this.font.split(Component.translatable("gui.jaymoskingdoms.creator.skip.desc"), ASK_W - 20)) {
			if (ty + Ui.LINE > y + ASK_TEXT_H) {
				break;
			}
			graphics.text(this.font, line, x + 10, ty, Ui.TEXT);
			ty += Ui.LINE;
		}
	}

	private Component heading(Step s) {
		if (s.gender) {
			return Component.translatable("story.jaymoskingdoms.gender.title");
		}
		if (s.sparks) {
			return Component.translatable("gui.jaymoskingdoms.story.sparks");
		}
		if (s.question == null) {
			return Component.translatable(draft.explicit ? "gui.jaymoskingdoms.creator.title" : "gui.jaymoskingdoms.story.summary");
		}
		if (s.people) {
			return Component.translatable(bloodPage() ? BLOODS + "title" : peoplePage() + "title");
		}
		return s.realm ? Component.translatable("story.jaymoskingdoms.realm.title") : Component.translatable(story(s.question.key() + ".title"));
	}

	/** A question's answers (or the realms) down the right, the picked one marked. */
	private void rows(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		if (s.realm) {
			realmCards(graphics, s, mouseX, mouseY);
			return;
		}
		int n = rowCount(s), rh = rowH(s);
		this.contentH = n * rh;
		this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.contentH - this.viewH));
		int hover = rowAt(s, mouseX, mouseY);
		int x0 = paneX() + 6, x1 = paneX() + paneW() - 8;
		boolean icons = rh >= 17;
		for (int i = 0; i < n; i++) {
			int ry = rowY(s, i);
			boolean picked, open = true;
			Component label;
			ItemStack icon = ItemStack.EMPTY;
			net.minecraft.resources.@Nullable Identifier glyph = null;
			if (s.gender) {
				picked = draft.gender == i;
				label = Component.translatable("story.jaymoskingdoms.gender." + GENDERS[i]);
			} else if (s.realm) {
				LifeStory.Realm realm = realms.get(i);
				picked = realm.id() == realmOf(s.question);
				label = Component.literal(realm.name());
			} else {
				int index = listed(s.question).get(i);
				Answer a = s.question.answers().get(index);
				picked = draft.answers[s.question.ordinal()] == index;
				open = open(a);
				label = Component.translatable(story(s.question.key() + "." + a.key()));
				icon = com.jaymoskingdoms.player.gear.Crude.stack(a.icon());
				glyph = glyph(a);
			}
			graphics.fill(x0, ry, x1, ry + rh - 2, picked ? Ui.ROW_PICKED : i == hover && open ? Ui.ROW_HOVER : i % 2 == 0 ? Ui.ROW_ALT : 0x0CFFFFFF);
			if (picked) {
				graphics.fill(x0, ry, x0 + 2, ry + rh - 2, ACCENT);
			}
			int tx = x0 + 6;
			if (icons && glyph != null) {
				drawGlyph(graphics, glyph, x0 + 4, ry + 1);
				tx = x0 + 23;
			} else if (icons && !icon.isEmpty()) {
				graphics.item(icon, x0 + 4, ry + 1);
				tx = x0 + 23;
			}
			Ui.line(graphics, this.font, label, tx, ry + (rh - 2 - 8) / 2 + 1, x1 - tx - 4, picked ? ACCENT : !open ? Ui.HINT : i == hover ? Ui.TEXT : Ui.DIM);
		}
	}

	/** The story page: the whole tale, then what it makes of you, then (a Mage's, a Sorcerer's) the option chips. */
	private void summary(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int px = paneX(), pw = paneW(), textW = pw - 22;
		int y = top() + HEADER + 4 - this.scroll;
		int startY = y;
		// the server refused the story last sent: why, over the tale
		if (refused != null) {
			for (FormattedCharSequence line : this.font.split(Component.translatable("gui.jaymoskingdoms.story.refused." + refused), textW)) {
				graphics.text(this.font, line, px + 10, y, Ui.BAD);
				y += Ui.LINE;
			}
			y += 4;
		}
		List<FormattedCharSequence> tale = this.font.split(tale(), textW);
		for (FormattedCharSequence line : tale) {
			graphics.text(this.font, line, px + 10, y, Ui.TEXT);
			y += Ui.LINE;
		}
		y += 6;
		Ui.rule(graphics, px + 6, px + pw - 6, y - 3);
		int i = 0;
		for (Component row : results()) {
			List<FormattedCharSequence> split = this.font.split(row, textW);
			int rh = split.size() * Ui.LINE + 4;
			Ui.row(graphics, px + 6, y, px + pw - 8, y + rh - 1, i++, false);
			for (int l = 0; l < split.size(); l++) {
				graphics.text(this.font, split.get(l), px + 10, y + 2 + l * Ui.LINE, Ui.GOOD);
			}
			y += rh;
		}
		Classes.PlayerClass cls = youthClass();
		if (cls != null && !cls.options.isEmpty()) {
			y += 4;
			graphics.text(this.font, Component.translatable(switch (cls) {
					case MAGE -> "gui.jaymoskingdoms.story.spell";
					case CLERIC -> "gui.jaymoskingdoms.story.faith";
					case WARLOCK -> "gui.jaymoskingdoms.story.demon";
					case PALADIN -> "gui.jaymoskingdoms.story.oath";
					default -> "gui.jaymoskingdoms.story.element";
				}),
				px + 10, y, draft.option < 0 ? ACCENT : Ui.DIM);
			y += 12;
			this.chipsTop = y + this.scroll;
			int hover = chipAt(mouseX, mouseY);
			List<int[]> chips = chips(cls, y + this.scroll);
			for (int c = 0; c < chips.size(); c++) {
				int[] chip = chips.get(c);
				int cy = chip[1] - this.scroll;
				boolean chosen = c == draft.option;
				graphics.fill(chip[0], cy, chip[0] + chip[2], cy + 14, chosen ? Ui.ROW_PICKED : c == hover ? Ui.ROW_HOVER : Ui.CHIP);
				if (chosen) {
					graphics.fill(chip[0], cy + 12, chip[0] + chip[2], cy + 14, ACCENT);
				}
				graphics.centeredText(this.font, Component.translatable(cls.optionKey(cls.options.get(c))), chip[0] + chip[2] / 2, cy + 3,
					chosen ? ACCENT : patronChip() >= 0 ? Ui.DIM : Ui.TEXT);
				y = Math.max(y, cy + 18);
			}
		} else {
			this.chipsTop = -1;
		}
		y = choices(graphics, mouseX, mouseY, y, px, pw, textW);
		this.contentH = y + this.scroll - startY + 4;
		this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.contentH - this.viewH));
	}

	// ---- the character creator (the story skipped) --------------------------------------------------------------------

	/**
	 * What the character creator sets, a row each, in order: all the story would have decided. The power is not among
	 * them: {@link #AFFINITY} is the story's "then one day" answer, what leans it, and what wakes stays a surprise. Nor is
	 * the start: a skipped story's is fate's ({@link #settle}, and the server's {@code LifeStory.SKIPPED}).
	 */
	enum Field {
		GENDER, HERITAGE, LOOK, FAITH, RAISED, RAISED_REALM, CHILDHOOD, CLASS, OPTION, AFFINITY;

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** Whether the creator has a row for {@code f} now: a realm only for an answer that names one, an option only for a class that has them. */
	static boolean shown(Field f) {
		Answer raised = picked(Question.RAISED);
		Classes.PlayerClass cls = youthClass();
		return switch (f) {
			// (in MCA's creator the body is the one picked on the story's first page, before the skip)
			case GENDER -> McaCompat.LOADED && !tabbed();
			case HERITAGE, LOOK -> heritage() != null;
			case RAISED_REALM -> raised != null && raised.realm();
			case OPTION -> cls != null && !cls.options.isEmpty();
			case AFFINITY -> Question.TURN.asked();
			default -> true;
		};
	}

	static Component fieldLabel(Field f) {
		if (f == Field.OPTION) {
			Classes.PlayerClass cls = youthClass();
			String key = "gui.jaymoskingdoms.creator.option." + (cls == null ? "" : cls.key());
			return Component.translatable(Language.getInstance().has(key) ? key : "gui.jaymoskingdoms.creator.option");
		}
		return Component.translatable("gui.jaymoskingdoms.creator." + f.key());
	}

	private static Component answerName(Question q) {
		Answer a = picked(q);
		return a == null ? Component.translatable("gui.jaymoskingdoms.creator.pick") : Component.translatable(story(q.key() + "." + a.key()));
	}

	static Component fieldValue(Field f) {
		Heritage.Kind kind = heritage();
		Classes.PlayerClass cls = youthClass();
		return switch (f) {
			case GENDER -> Component.translatable(draft.gender < 0 ? "gui.jaymoskingdoms.creator.pick" : "story.jaymoskingdoms.gender." + GENDERS[draft.gender]);
			case HERITAGE -> kind == null ? Component.empty() : Component.translatable("heritage.jaymoskingdoms." + kind.key());
			case LOOK -> kind == null ? Component.empty() : HeritageVariants.title(kind, lookIndex());
			case FAITH -> answerName(Question.FAITH);
			case RAISED -> answerName(Question.RAISED);
			case RAISED_REALM -> Component.literal(java.util.Objects.requireNonNullElse(realmName(Question.RAISED), ""));
			case CHILDHOOD -> answerName(Question.CHILDHOOD);
			case CLASS -> cls == null ? Component.empty() : Component.translatable("class.jaymoskingdoms." + cls.key());
			case OPTION -> cls == null || draft.option < 0 || draft.option >= cls.options.size() ? Component.translatable("gui.jaymoskingdoms.creator.pick")
				: Component.translatable(cls.optionKey(cls.options.get(draft.option)));
			case AFFINITY -> answerName(Question.TURN);
		};
	}

	/** The picture of a row's pick, for its card in MCA's creator. */
	static ItemStack fieldIcon(Field f) {
		Heritage.Kind kind = heritage();
		Classes.PlayerClass cls = youthClass();
		Answer a = picked(switch (f) {
			case FAITH -> Question.FAITH;
			case RAISED, RAISED_REALM -> Question.RAISED;
			case CHILDHOOD -> Question.CHILDHOOD;
			case AFFINITY -> Question.TURN;
			default -> Question.YOUTH;
		});
		return switch (f) {
			case GENDER -> new ItemStack(net.minecraft.world.item.Items.ARMOR_STAND);
			case HERITAGE, LOOK -> kind == null ? ItemStack.EMPTY : new ItemStack(kind.icon);
			case RAISED_REALM -> new ItemStack(net.minecraft.world.item.Items.BANNER.pick(net.minecraft.world.item.DyeColor.WHITE));
			case CLASS, OPTION -> {
				List<ItemStack> gear = cls == null ? List.of()
					: Classes.gear(cls, draft.option >= 0 && draft.option < cls.options.size() ? cls.options.get(draft.option) : "");
				yield !gear.isEmpty() ? gear.get(0) : a == null ? ItemStack.EMPTY : com.jaymoskingdoms.player.gear.Crude.stack(a.icon());
			}
			default -> a == null ? ItemStack.EMPTY : com.jaymoskingdoms.player.gear.Crude.stack(a.icon());
		};
	}

	private static void say(List<Component> out, String key, net.minecraft.ChatFormatting colour, Object... args) {
		if (Language.getInstance().has(key)) {
			out.add(Component.translatable(key, args).withStyle(colour));
		}
	}

	/** All there is to read of a row's pick, a paragraph each, for its card in MCA's creator: what it is, then what it gives (green) and costs (red). */
	static List<Component> fieldText(Field f) {
		Heritage.Kind kind = heritage();
		Classes.PlayerClass cls = youthClass();
		List<Component> out = new ArrayList<>();
		net.minecraft.ChatFormatting plain = net.minecraft.ChatFormatting.WHITE, good = net.minecraft.ChatFormatting.GREEN;
		switch (f) {
			case GENDER -> say(out, "story.jaymoskingdoms.gender.desc", plain);
			case HERITAGE -> {
				if (kind != null) {
					say(out, "heritage.jaymoskingdoms." + kind.key() + ".desc", plain);
					say(out, "heritage.jaymoskingdoms." + kind.key() + ".gift", good);
					say(out, "heritage.jaymoskingdoms." + kind.key() + ".flaw", net.minecraft.ChatFormatting.RED);
				}
			}
			case LOOK -> {
				if (kind != null) {
					say(out, HeritageVariants.langKey(kind, lookIndex()) + ".desc", plain);
					say(out, HeritageVariants.langKey(kind, lookIndex()) + ".trait", good);
				}
			}
			case FAITH, RAISED, CHILDHOOD, AFFINITY -> {
				Question q = f == Field.FAITH ? Question.FAITH : f == Field.RAISED ? Question.RAISED : f == Field.CHILDHOOD ? Question.CHILDHOOD : Question.TURN;
				Answer a = picked(q);
				if (a != null) {
					say(out, story(q.key() + "." + a.key() + ".tale"), plain, java.util.Objects.requireNonNullElse(realmName(q), "..."));
					if (f != Field.AFFINITY) {
						for (Component line : gives(q, a, true)) {
							out.add(Component.empty().append(line).withStyle(good));
						}
					}
				}
				if (f == Field.AFFINITY) {
					say(out, "gui.jaymoskingdoms.creator.affinity.fx", net.minecraft.ChatFormatting.GRAY);
				}
			}
			case RAISED_REALM -> {
				Answer raised = picked(Question.RAISED);
				if (raised != null) {
					say(out, "story.jaymoskingdoms.realm." + raised.key() + ".desc", plain);
				}
			}
			case CLASS -> {
				if (cls != null) {
					say(out, "class.jaymoskingdoms." + cls.key() + ".desc", plain);
				}
			}
			case OPTION -> {
				if (cls != null && draft.option >= 0 && draft.option < cls.options.size()) {
					say(out, cls.optionKey(cls.options.get(draft.option)) + ".desc", plain);
				}
			}
		}
		return out;
	}

	/** Steps row {@code f} on ({@code dir} 1) or back (-1) through what's open to this character, wrapping. */
	static void cycle(Field f, int dir) {
		Classes.PlayerClass cls = youthClass();
		switch (f) {
			case GENDER -> draft.gender = draft.gender < 0 ? dir > 0 ? 0 : 1 : 1 - draft.gender;
			case HERITAGE -> cycleBlood(dir);
			case LOOK -> cycleLook(dir);
			case FAITH -> cycleAnswer(Question.FAITH, dir);
			case RAISED -> cycleAnswer(Question.RAISED, dir);
			case RAISED_REALM -> draft.raisedRealm = cycleRealm(draft.raisedRealm, dir);
			case CHILDHOOD -> cycleAnswer(Question.CHILDHOOD, dir);
			case CLASS -> cycleCalling(dir);
			case OPTION -> draft.option = cls == null || cls.options.isEmpty() ? -1 : Math.floorMod(Math.max(draft.option, 0) + dir, cls.options.size());
			case AFFINITY -> cycleAnswer(Question.TURN, dir);
		}
		settle();
	}

	private static List<Integer> openOf(Question q) {
		List<Integer> out = new ArrayList<>();
		for (int i : listed(q)) {
			if (open(q.answers().get(i))) {
				out.add(i);
			}
		}
		return out;
	}

	private static void cycleAnswer(Question q, int dir) {
		List<Integer> open = openOf(q);
		if (open.isEmpty()) {
			return;
		}
		int at = open.indexOf(draft.answers[q.ordinal()]);
		draft.answers[q.ordinal()] = open.get(Math.floorMod(at < 0 ? dir > 0 ? 0 : -1 : at + dir, open.size()));
	}

	private static int cycleRealm(int id, int dir) {
		if (realms.isEmpty()) {
			return -1;
		}
		int at = -1;
		for (int i = 0; i < realms.size(); i++) {
			if (realms.get(i).id() == id) {
				at = i;
			}
		}
		return realms.get(Math.floorMod(at < 0 ? 0 : at + dir, realms.size())).id();
	}

	/** The birthplace that makes {@code kind} and is open here (an index into the first question's answers), or -1: an earned blood has none. */
	private static int bornOf(Heritage.Kind kind) {
		List<Answer> born = Question.BORN.answers();
		for (int i = 0; i < born.size(); i++) {
			if (born.get(i).heritage() == kind && open(born.get(i))) {
				return i;
			}
		}
		return -1;
	}

	/** The creator's heritage: {@code kind} by its birthplace, or (an earned blood, which has none) picked over the birthplace as the story page does. */
	private static void setBlood(Heritage.Kind kind) {
		int born = bornOf(kind);
		if (born >= 0) {
			draft.answers[Question.BORN.ordinal()] = born;
			draft.heritage = -1;
		} else {
			draft.heritage = kind.ordinal();
		}
	}

	/** The next heritage open to them (every blood they may be born to, and the earned ones they have woken). */
	private static void cycleBlood(int dir) {
		Minecraft minecraft = Minecraft.getInstance();
		Heritage.Kind now = heritage();
		if (minecraft.player == null || roadFixesHeritage()) {
			return;
		}
		// (Andy 2026-12-16) in the birthplaces' order (Earthling straight after Hearthlander), then the bloods with none
		List<Heritage.Kind> kinds = new ArrayList<>();
		for (Answer a : Question.BORN.answers()) {
			if (a.heritage() != null && !kinds.contains(a.heritage())) {
				kinds.add(a.heritage());
			}
		}
		for (Heritage.Kind k : Heritage.Kind.values()) {
			if (!kinds.contains(k)) {
				kinds.add(k);
			}
		}
		int at = now == null ? 0 : kinds.indexOf(now);
		for (int i = 1; i <= kinds.size(); i++) {
			Heritage.Kind next = kinds.get(Math.floorMod(at + i * dir, kinds.size()));
			if (Heritage.unlocked(minecraft.player, next) && !pastDawnborn(next)) {
				setBlood(next);
				draft.look = 0;
				return;
			}
		}
	}

	/** The creator's class: {@code cls} by a youth that makes it, or (most have none) picked over the youth as the story page does. */
	private static void setCalling(Classes.PlayerClass cls) {
		draft.cls = cls.ordinal();
		for (int i : openOf(Question.YOUTH)) {
			if (Question.YOUTH.answers().get(i).cls() == cls) {
				draft.answers[Question.YOUTH.ordinal()] = i;
				draft.cls = -1;
				return;
			}
		}
	}

	private static void cycleCalling(int dir) {
		Classes.PlayerClass now = youthClass();
		Classes.PlayerClass[] classes = Classes.PlayerClass.values();
		setCalling(classes[Math.floorMod((now == null ? 0 : now.ordinal()) + dir, classes.length)]);
		draft.option = 0;
	}

	/**
	 * After a row changes: every other row is still one this character can have. An answer the new birthplace was never
	 * asked gives way to the first that is; a realm is named for an answer that names one; the look and the class's
	 * option stay within what the heritage and the class have.
	 */
	private static void settle() {
		for (Question q : Question.values()) {
			if (!q.asked() || q == Question.ROAD && creatorAhead) {
				continue;
			}
			// a skipped story's start is fate's: the "let fate decide" road
			if (q == Question.ROAD) {
				for (int i = 0; i < q.answers().size(); i++) {
					if (q.answers().get(i).start() == (draft.guided ? LifeStory.Start.WRITTEN : LifeStory.Start.FATE)) {
						draft.answers[q.ordinal()] = i;
					}
				}
				continue;
			}
			Answer had = picked(q);
			if (had == null || !open(had)) {
				List<Integer> open = openOf(q);
				draft.answers[q.ordinal()] = open.isEmpty() ? -1 : open.get(0);
			}
			Answer a = picked(q);
			if (a != null && a.realm() && realmNameOf(realmOf(q)).isEmpty() && !realms.isEmpty()) {
				setRealm(q, realms.get(0).id());
			}
		}
		Heritage.Kind kind = heritage();
		if (kind != null) {
			draft.look = Math.clamp(draft.look, 0, HeritageVariants.looks(kind));
		}
		Classes.PlayerClass cls = youthClass();
		draft.option = cls == null || cls.options.isEmpty() ? -1 : Math.clamp(draft.option, 0, cls.options.size() - 1);
	}

	// ---- the creator's presets ----------------------------------------------------------------------------------------

	/** The name of realm {@code id}, "" for none. */
	private static String realmNameOf(int id) {
		for (LifeStory.Realm r : realms) {
			if (r.id() == id) {
				return r.name();
			}
		}
		return "";
	}

	/** The realm called {@code name} in this world (its id), or -1. */
	private static int realmNamed(String name) {
		for (LifeStory.Realm r : realms) {
			if (!name.isEmpty() && r.name().equals(name)) {
				return r.id();
			}
		}
		return -1;
	}

	private static String key(Question q) {
		Answer a = picked(q);
		return a == null ? "" : a.key();
	}

	/** Saves the creator's rows under the name typed, over a preset of that name. */
	static void savePreset() {
		CharacterPresets.Preset p = new CharacterPresets.Preset();
		p.name = presetTyped.strip();
		if (p.name.isEmpty()) {
			return;
		}
		Heritage.Kind kind = heritage();
		Classes.PlayerClass cls = youthClass();
		p.gender = draft.gender;
		p.heritage = kind == null ? "" : kind.key();
		p.born = key(Question.BORN);
		p.raised = key(Question.RAISED);
		p.childhood = key(Question.CHILDHOOD);
		p.youth = key(Question.YOUTH);
		p.turn = key(Question.TURN);
		p.cls = cls == null ? "" : cls.key();
		p.option = cls == null || draft.option < 0 || draft.option >= cls.options.size() ? "" : cls.options.get(draft.option);
		p.raisedRealm = realmNameOf(draft.raisedRealm);
		p.look = lookIndex();
		p.flaws = draft.flaws;
		p.switches = draft.switches;
		p.sparks = draft.sparks.clone();
		// (a kept face saved over keeps its face)
		CharacterPresets.Preset old = CharacterPresets.named(p.name);
		if (old != null) {
			p.face = old.face;
			p.mca = old.mca;
		}
		if (CharacterPresets.save(p)) {
			presetAt = CharacterPresets.all().indexOf(p);
		}
	}

	static void loadNextPreset(int dir) {
		List<CharacterPresets.Preset> saved = CharacterPresets.all();
		if (saved.isEmpty()) {
			return;
		}
		presetAt = Math.floorMod(presetAt < 0 ? dir > 0 ? 0 : -1 : presetAt + dir, saved.size());
		CharacterPresets.Preset p = saved.get(presetAt);
		apply(p);
		presetTyped = p.name;
	}

	/** The spark picked of {@code kind} (0 ideal, 1 bond, 2 flaw): a position 1-3 in the offered list, 0 for none. */
	static int spark(int kind) {
		return draft.sparks[kind];
	}

	/** Steps the {@code kind} picked through its offers, round and round: never to none, since one of each must be picked. */
	static void cycleSpark(int kind, int dir) {
		int n = com.jaymoskingdoms.player.skills.Sparks.options(null, kind).size();
		draft.sparks[kind] = draft.sparks[kind] < 1 ? dir > 0 ? 1 : n : Math.floorMod(draft.sparks[kind] - 1 + dir, n) + 1;
		draft.sparksTouched = true;
	}

	/** The heritage and its look the creator's rows make now, for the figure in MCA's creator: the heritage's key and the variant's (null: its first look). */
	static @Nullable String heritageKey() {
		Heritage.Kind kind = heritage();
		return kind == null ? null : kind.key();
	}

	static @Nullable String variantKey() {
		Heritage.Kind kind = heritage();
		HeritageVariants.Variant variant = kind == null ? null : HeritageVariants.at(kind, lookIndex());
		return variant == null ? null : variant.key();
	}

	private static void setAnswer(Question q, @Nullable String key) {
		for (int i : listed(q)) {
			Answer a = q.answers().get(i);
			if (a.key().equals(key) && open(a)) {
				draft.answers[q.ordinal()] = i;
			}
		}
	}

	/**
	 * A preset onto the creator's rows, birthplace first (it decides which of the rest can be). What this world or this
	 * player can't have (a blood not woken, a realm of another world) is left as it was, and {@link #settle} mends the rest.
	 */
	private static void apply(CharacterPresets.Preset p) {
		Minecraft minecraft = Minecraft.getInstance();
		if (p.gender == 0 || p.gender == 1) {
			draft.gender = p.gender;
		}
		draft.heritage = -1;
		setAnswer(Question.BORN, p.born);
		for (Heritage.Kind kind : Heritage.Kind.values()) {
			if (kind.key().equals(p.heritage) && minecraft.player != null && Heritage.unlocked(minecraft.player, kind) && kind != heritage() && !pastDawnborn(kind)) {
				setBlood(kind);
			}
		}
		setAnswer(Question.RAISED, p.raised);
		setAnswer(Question.CHILDHOOD, p.childhood);
		setAnswer(Question.YOUTH, p.youth);
		setAnswer(Question.TURN, p.turn);
		draft.cls = -1;
		for (Classes.PlayerClass cls : Classes.PlayerClass.values()) {
			if (cls.key().equals(p.cls) && cls != youthClass()) {
				setCalling(cls);
			}
		}
		Classes.PlayerClass cls = youthClass();
		draft.option = cls == null || p.option == null ? -1 : cls.options.indexOf(p.option);
		draft.look = p.look;
		if (Flaws.valid(p.flaws, p.switches)) {
			draft.flaws = p.flaws;
			draft.switches = p.switches;
		}
		for (int i = 0; i < draft.sparks.length; i++) {
			// (a kept face from before one of each had to be picked: the first offer, as a new story starts with)
			int at = p.sparks != null && i < p.sparks.length ? p.sparks[i] : 0;
			draft.sparks[i] = at >= 1 && at <= 3 ? at : 1;
		}
		draft.sparksTouched = true;
		draft.raisedRealm = realmNamed(p.raisedRealm == null ? "" : p.raisedRealm);
		settle();
		// (Doppelgangers) a kept face is put on with its picks; any other preset takes a face worn off again
		if (ClientPlayNetworking.canSend(Doppelgangers.Wear.TYPE)) {
			ClientPlayNetworking.send(new Doppelgangers.Wear(p.face == null ? "" : p.face, CharacterPresets.look(p)));
		}
	}

	// ---- a harder life (0.7.420) --------------------------------------------------------------------------------------

	/** (Andy 2026-12-12, "points=free") The Vile soul's tick: its own row under the switches, no flaw slot and no points. */
	static final int VILE_CHOICE = 40;

	/** The switches shown under the flaws, as {bit, key}. */
	private static final String[] SWITCH_KEYS = {"wary", "hunted", "rags", "nothing"};
	private static final int[] SWITCH_BITS = {Flaws.WARY, Flaws.HUNTED, Flaws.RAGS, Flaws.NOTHING};
	/** (0.7.420) The choice rows as last laid out: {unscrolled y, height, index} (0..3 a flaw, 4..7 a switch). */
	private final List<int[]> choiceRows = new ArrayList<>();

	/** The effect line of choice {@code i}, with its numbers. */
	static Component effect(int i) {
		return switch (i) {
			case VILE_CHOICE -> Component.translatable("gui.jaymoskingdoms.story.switch.vile.fx");
			case 0 -> Component.translatable("gui.jaymoskingdoms.story.flaw.light_sleeper.fx", (int)Flaws.SLEEPER_RANGE);
			case 1 -> Component.translatable("gui.jaymoskingdoms.story.flaw.glass_jaw.fx", Math.round((Flaws.JAW_TAKEN - 1.0F) * 100.0F));
			case 2 -> Component.translatable("gui.jaymoskingdoms.story.flaw.poor_swimmer.fx", Math.round(-Flaws.SWIM_SLOW * 100.0));
			case 3 -> Component.translatable("gui.jaymoskingdoms.story.flaw.dark_fear.fx", Flaws.DARK_LIGHT, Math.round(-Flaws.DARK_MINING * 100.0));
			case 4 -> Component.translatable("gui.jaymoskingdoms.story.switch.wary.fx", Flaws.WARY_DROP);
			case 5 -> Component.translatable("gui.jaymoskingdoms.story.switch.hunted.fx");
			case 6 -> Component.translatable("gui.jaymoskingdoms.story.switch.rags.fx");
			default -> Component.translatable("gui.jaymoskingdoms.story.switch.nothing.fx", Flaws.REPAY);
		};
	}

	static boolean chosen(int i) {
		if (i == VILE_CHOICE) {
			return (draft.switches & Flaws.VILE) != 0;
		}
		return i < 4 ? (draft.flaws & Flaws.Flaw.values()[i].bit()) != 0 : (draft.switches & SWITCH_BITS[i - 4]) != 0;
	}

	/** Whether choice {@code i} can be switched on or off now (a third flaw can't be taken). */
	static boolean choosable(int i) {
		return i >= 4 || chosen(i) || Integer.bitCount(draft.flaws) < Flaws.MAX;
	}

	static Component choiceName(int i) {
		if (i == VILE_CHOICE) {
			return Component.translatable("gui.jaymoskingdoms.story.switch.vile");
		}
		return Component.translatable(i < 4 ? "gui.jaymoskingdoms.story.flaw." + Flaws.Flaw.values()[i].key() : "gui.jaymoskingdoms.story.switch." + SWITCH_KEYS[i - 4]);
	}

	/** Draws the flaws and switches under the story's results, and returns the y under them. */
	private int choices(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int y, int px, int pw, int textW) {
		this.choiceRows.clear();
		y += 6;
		Ui.rule(graphics, px + 6, px + pw - 6, y - 3);
		int free = Integer.bitCount(draft.flaws) * Flaws.POINTS_EACH * com.jaymoskingdoms.player.skills.Stats.STEP;
		graphics.text(this.font, Component.translatable("gui.jaymoskingdoms.story.harder"), px + 10, y, ACCENT);
		y += 11;
		int[] shown = draft.explicit ? new int[] {0, 1, 2, 3, 4, 5, 6, 7} : new int[] {0, 1, 2, 3, 4, 5, 6, 7, VILE_CHOICE};
		for (int i : shown) {
			if (i == 0) {
				graphics.text(this.font, Component.translatable("gui.jaymoskingdoms.story.flaws", Flaws.MAX, Flaws.POINTS_EACH * com.jaymoskingdoms.player.skills.Stats.STEP, free), px + 10, y, Ui.DIM);
				y += 11;
			} else if (i == 4) {
				y += 4;
				graphics.text(this.font, Component.translatable("gui.jaymoskingdoms.story.switches"), px + 10, y, Ui.DIM);
				y += 11;
			} else if (i == VILE_CHOICE) {
				y += 4;
			}
			boolean on = chosen(i), able = choosable(i);
			List<FormattedCharSequence> fx = this.font.split(effect(i), textW - 14);
			var names = this.font.split(choiceName(i), textW - 14);
			int rh = (names.size() + fx.size()) * Ui.LINE + 5;
			boolean hover = Ui.over(mouseX, mouseY, px + 6, y, pw - 14, rh - 1) && mouseY >= top() + HEADER && mouseY < top() + panelH() - FOOTER;
			this.choiceRows.add(new int[] {y + this.scroll, rh, i});
			if (on) {
				graphics.fill(px + 6, y, px + pw - 8, y + rh - 1, Ui.ROW_PICKED);
				graphics.fill(px + 6, y, px + 8, y + rh - 1, ACCENT);
			} else {
				Ui.row(graphics, px + 6, y, px + pw - 8, y + rh - 1, i, hover && able);
			}
			tickBox(graphics, px + 12, y + 1, on, able);
			for (int l = 0; l < names.size(); l++) {
				graphics.text(this.font, names.get(l), px + 24, y + 2 + l * Ui.LINE, on ? ACCENT : able ? Ui.TEXT : Ui.HINT);
			}
			for (int l = 0; l < fx.size(); l++) {
				graphics.text(this.font, fx.get(l), px + 24, y + 2 + (l + names.size()) * Ui.LINE, able ? Ui.DIM : Ui.HINT);
			}
			y += rh;
		}
		return y;
	}

	/** A flaw's or spark's box at x, y (9 square), struck with the story's hand-drawn X when {@code on}. */
	private static void tickBox(GuiGraphicsExtractor graphics, int x, int y, boolean on, boolean able) {
		int edge = on ? ACCENT : able ? Ui.DIM : Ui.HINT;
		graphics.fill(x, y, x + 9, y + 1, edge);
		graphics.fill(x, y + 8, x + 9, y + 9, edge);
		graphics.fill(x, y + 1, x + 1, y + 8, edge);
		graphics.fill(x + 8, y + 1, x + 9, y + 8, edge);
		if (on) {
			PickerLayout.cross(graphics, x, y, 9);
		}
	}

	/** The first choice index of the spark picks: 3 lists of 3, ideal then bond then flaw. */
	private static final int SPARK_BASE = 8;

	/** Whether one of each of the ideal, bond and flaw is picked (none of them is optional). */
	private static boolean sparksPicked() {
		for (int at : draft.sparks) {
			if (at < 1 || at > 3) {
				return false;
			}
		}
		return true;
	}

	/** The ideal, bond and flaw's own page: what they are, the three lists, and (while one is missing) what's wanted to go on. */
	private void sparksPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int px = paneX(), pw = paneW(), textW = pw - 22;
		int y = top() + HEADER + 4 - this.scroll;
		int startY = y;
		this.choiceRows.clear();
		this.chipsTop = -1;
		y = sparkRows(graphics, mouseX, mouseY, y, px, pw, textW);
		if (!sparksPicked()) {
			y += 6;
			for (FormattedCharSequence l : this.font.split(Component.translatable("gui.jaymoskingdoms.story.sparks.need"), textW)) {
				graphics.text(this.font, l, px + 10, y, ACCENT);
				y += Ui.LINE;
			}
		}
		this.contentH = y + this.scroll - startY + 4;
		this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.contentH - this.viewH));
	}

	/** The ideal, bond and flaw to play true to: three offered by the start for each, a list still unpicked headed in the accent. */
	private int sparkRows(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int y, int px, int pw, int textW) {
		Answer road = picked(Question.ROAD);
		com.jaymoskingdoms.LifeStory.Start start = road == null ? null : road.start();
		if (!draft.sparksTouched && draft.sparks[0] == 0 && draft.sparks[1] == 0 && draft.sparks[2] == 0) {
			Arrays.fill(draft.sparks, 1);
		}
		for (FormattedCharSequence l : this.font.split(Component.translatable("gui.jaymoskingdoms.story.sparks.about"), textW)) {
			graphics.text(this.font, l, px + 10, y, Ui.DIM);
			y += Ui.LINE;
		}
		String[] kinds = {"ideal", "bond", "flaw"};
		for (int kind = 0; kind < 3; kind++) {
			y += 4;
			graphics.text(this.font, Component.translatable("gui.jaymoskingdoms.story.sparks." + kinds[kind]), px + 10, y, draft.sparks[kind] == 0 ? ACCENT : Ui.DIM);
			y += 11;
			List<String> offered = com.jaymoskingdoms.player.skills.Sparks.options(start, kind);
			for (int pos = 0; pos < offered.size(); pos++) {
				int index = SPARK_BASE + kind * 3 + pos;
				boolean on = draft.sparks[kind] == pos + 1;
				Component fx = Component.translatable("spark." + kinds[kind] + "." + offered.get(pos) + ".fx");
				List<FormattedCharSequence> split = this.font.split(fx, textW - 14);
				var names = this.font.split(Component.translatable("spark." + kinds[kind] + "." + offered.get(pos)), textW - 14);
				int rh = (names.size() + split.size()) * Ui.LINE + 5;
				boolean hover = Ui.over(mouseX, mouseY, px + 6, y, pw - 14, rh - 1) && mouseY >= top() + HEADER && mouseY < top() + panelH() - FOOTER;
				this.choiceRows.add(new int[] {y + this.scroll, rh, index});
				if (on) {
					graphics.fill(px + 6, y, px + pw - 8, y + rh - 1, Ui.ROW_PICKED);
					graphics.fill(px + 6, y, px + 8, y + rh - 1, ACCENT);
				} else {
					Ui.row(graphics, px + 6, y, px + pw - 8, y + rh - 1, index, hover);
				}
				tickBox(graphics, px + 12, y + 1, on, true);
				for (int l = 0; l < names.size(); l++) {
					graphics.text(this.font, names.get(l), px + 24, y + 2 + l * Ui.LINE, on ? ACCENT : Ui.TEXT);
				}
				for (int l = 0; l < split.size(); l++) {
					graphics.text(this.font, split.get(l), px + 24, y + 2 + (l + names.size()) * Ui.LINE, Ui.DIM);
				}
				y += rh;
			}
		}
		return y;
	}

	/** The choice row at the mouse, or -1. */
	private int choiceAt(int mouseX, int mouseY) {
		Step s = step();
		if (!s.summary() && !s.sparks || mouseY < top() + HEADER || mouseY >= top() + panelH() - FOOTER || mouseX < paneX() + 6 || mouseX >= paneX() + paneW() - 8) {
			return -1;
		}
		for (int[] row : this.choiceRows) {
			int ry = row[0] - this.scroll;
			if (mouseY >= ry && mouseY < ry + row[1] - 1) {
				return row[2];
			}
		}
		return -1;
	}

	/** Flips choice {@code i}: a flaw (never a third), or a switch; or picks an ideal, bond or flaw (one stays picked: they aren't optional). */
	static void flip(int i) {
		if (i == VILE_CHOICE) {
			draft.switches ^= Flaws.VILE;
			return;
		}
		if (i >= SPARK_BASE) {
			int kind = (i - SPARK_BASE) / 3, pos = (i - SPARK_BASE) % 3 + 1;
			draft.sparks[kind] = pos;
			draft.sparksTouched = true;
			return;
		}
		if (!choosable(i)) {
			return;
		}
		if (i < 4) {
			draft.flaws ^= Flaws.Flaw.values()[i].bit();
		} else {
			draft.switches ^= SWITCH_BITS[i - 4];
		}
	}

	/** Where the option chips start (in unscrolled screen space, -1: none), as the story page last laid them out. */
	private int chipsTop = -1;

	/** The option chips laid out from {@code top} (unscrolled), as {x, y, w} each, wrapping. */
	private List<int[]> chips(Classes.PlayerClass cls, int top) {
		List<int[]> out = new ArrayList<>();
		int x0 = paneX() + 10, x = x0, y = top, right = paneX() + paneW() - 10;
		for (String option : cls.options) {
			int w = this.font.width(Component.translatable(cls.optionKey(option))) + 12;
			if (x + w > right && x > x0) {
				x = x0;
				y += 17;
			}
			out.add(new int[] {x, y, w});
			x += w + 4;
		}
		return out;
	}

	private int chipAt(int mouseX, int mouseY) {
		Classes.PlayerClass cls = youthClass();
		if (this.chipsTop < 0 || cls == null || cls.options.isEmpty() || !step().summary()) {
			return -1;
		}
		if (mouseY < top() + HEADER || mouseY >= top() + panelH() - FOOTER) {
			return -1;
		}
		List<int[]> chips = chips(cls, this.chipsTop);
		for (int c = 0; c < chips.size(); c++) {
			int[] chip = chips.get(c);
			if (Ui.over(mouseX, mouseY, chip[0], chip[1] - this.scroll, chip[2], 14)) {
				return c;
			}
		}
		return -1;
	}

	/** The class the story makes, or the one picked over it. */
	private static Classes.@Nullable PlayerClass youthClass() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && roadOnly()) {
			return Classes.classOf(minecraft.player);
		}
		if (draft.cls >= 0 && draft.cls < Classes.PlayerClass.values().length) {
			return Classes.PlayerClass.values()[draft.cls];
		}
		Answer youth = picked(Question.YOUTH);
		return youth == null ? null : youth.cls();
	}

	/** The whole story as one tale: each answer's line, in order. */
	private static Component tale() {
		var out = Component.empty();
		for (Question q : Question.told()) {
			Answer a = q.asked() ? picked(q) : null;
			if (a == null) {
				continue;
			}
			if (!out.getSiblings().isEmpty()) {
				out.append(" ");
			}
			out.append(Component.translatable(story(q.key() + "." + a.key() + ".tale"), java.util.Objects.requireNonNullElse(realmName(q), "")));
		}
		return out;
	}

	/**
	 * The realm named for {@code q}'s answer, by name (null with none). With no realm standing yet, "the first realm to
	 * stand": the one raised as the start loads, or the first to rise after (a noble family's).
	 */
	private static @Nullable String realmName(Question q) {
		if (realms.isEmpty()) {
			return Language.getInstance().getOrDefault("gui.jaymoskingdoms.story.realm_to_rise");
		}
		int id = realmOf(q);
		for (LifeStory.Realm r : realms) {
			if (r.id() == id) {
				return r.name();
			}
		}
		return null;
	}

	/**
	 * The line under an answer's name in the list (Andy, 2026-12-16: the short lines kept as quick lines beside the full
	 * tale): its short line, else its tag; null for an answer that names a realm before one is named, as {@link #account}.
	 */
	private static @Nullable Component quickLine(Question q, Answer a) {
		if (q == Question.BORN && a.heritage() == Heritage.Kind.BIOBUILT) {
			return null;
		}
		String realm = a.realm() ? realmName(q) : null;
		if (a.realm() && realm == null) {
			return null;
		}
		String key = story(q.key() + "." + a.key() + ".short");
		return Language.getInstance().has(key) ? Component.translatable(key, realm == null ? "" : realm)
			: PickerLayout.tag("story.jaymoskingdoms." + q.key() + "." + a.key() + ".tag");
	}

	/**
	 * {@code a}'s whole tale, shown on every page that tells an option (Andy, 2026-12-15: full text, wrapped, nothing cut;
	 * the short lines accompany the list), or null for an answer that names a realm before one is named.
	 * (0.7.407) Andy: "dont add the white sworn to text unless you have favor": the realm page after it is where you pick
	 * whose favour you have, so until then there's no "Sworn to , at its keep."
	 */
	private static @Nullable Component account(Question q, Answer a) {
		String realm = realmName(q);
		if (a.realm() && realm == null) {
			return null;
		}
		return Component.translatable(story(q.key() + "." + a.key() + ".tale"), realm == null ? "" : realm);
	}

	/** What the story makes of you, a row each. */
	private static List<Component> results() {
		List<Component> out = new ArrayList<>();
		for (Question q : Question.told()) {
			Answer a = q.asked() ? picked(q) : null;
			if (a != null) {
				out.addAll(gives(q, a, true));
			}
		}
		return out;
	}

	/**
	 * What answer {@code a} to {@code q} gives, a line each. {@code story}: on the story page, where the childhood's power
	 * lean only shows if fate was left to choose.
	 */
	private static List<Component> gives(Question q, Answer a, boolean story) {
		List<Component> out = new ArrayList<>();
		if (a.heritage() != null) {
			Heritage.Kind kind = story && heritage() != null ? heritage() : a.heritage();
			out.add(changed(Component.translatable("gui.jaymoskingdoms.story.gives.heritage", Component.translatable("heritage.jaymoskingdoms." + kind.key())),
				story && draft.heritage >= 0));
		}
		if (a.stat() != null) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.stat", Component.translatable("stat.jaymoskingdoms." + a.stat().key()), com.jaymoskingdoms.player.skills.Stats.GIFT_STEP));
		}
		if (a.freePoint()) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.free", com.jaymoskingdoms.player.skills.Stats.STEP));
		}
		if (a.realm() && q == Question.RAISED) {
			out.add(Component.translatable(realms.isEmpty() ? "gui.jaymoskingdoms.story.gives.noble.later" : "gui.jaymoskingdoms.story.gives.noble"));
		}
		if (a.patron() != null) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.faith", a.patron().named()));
		}
		if (a.key().equals("merchants")) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.purse"));
		}
		if (a.cls() != null) {
			Classes.PlayerClass cls = story && youthClass() != null ? youthClass() : a.cls();
			out.add(changed(Component.translatable("gui.jaymoskingdoms.story.gives.class", Component.translatable("class.jaymoskingdoms." + cls.key())),
				story && draft.cls >= 0));
		}
		if (q == Question.CHILDHOOD) {
			Heritage.Kind kind = heritage();
			int look = kind == null ? 0 : LifeStory.lookFor(kind, a);
			if (!story && kind != null && look > 0) {
				out.add(Component.translatable("gui.jaymoskingdoms.story.gives.look", HeritageVariants.title(kind, look)));
			}
			// (0.7.228, Andy: "remove this text from every entry") no "leans to <power>" line
		}
		if (q == Question.TURN) {
			Answer road = picked(Question.ROAD);
			if (story && road != null && road.start() == LifeStory.Start.TIMELOST) {
				// (lost in time wakes Chrono at once, whatever this was)
				out.add(Component.translatable("gui.jaymoskingdoms.story.gives.timelost", power("chrono")));
			}
			// (0.7.249) Andy: "this screen should not show the class you will get": what wakes is a surprise
		}
		if (a.start() != null && a.makes() != null && !story) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.heritage", Component.translatable("heritage.jaymoskingdoms." + a.makes().key())));
		}
		// (0.7.364) the Pale Moon wakes anyone but a Mage, a Sorcerer or a Stoneborn as a Z Fighter, ki keeping them alive
		if (a.start() == LifeStory.Start.MOON && !LifeStory.spaceborn(heritage(), youthClass())) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.moon_ki", power("zfighter")));
		}
		if (a.start() == LifeStory.Start.RUSTFALL) {
			out.add(Component.translatable("gui.jaymoskingdoms.story.gives.stat", Component.translatable("stat.jaymoskingdoms." + com.jaymoskingdoms.player.skills.Stats.Stat.MIGHT.key()), com.jaymoskingdoms.player.skills.Stats.GIFT_STEP));
		}
		if (a.start() != null) {
			out.add(Component.translatable("story.jaymoskingdoms.road." + a.key() + ".wake"));
			Answer turn = picked(Question.TURN);
			String echo = LifeStory.echo(a.start());
			if (LifeStory.powers() && !echo.isEmpty() && turn != null && echo.equals(turn.power())) {
				out.add(Component.translatable("gui.jaymoskingdoms.story.gives.echo"));
			}
		}
		return out;
	}

	/** {@code line}, marked as picked over the story's when {@code changed}. */
	private static Component changed(net.minecraft.network.chat.MutableComponent line, boolean changed) {
		return changed ? line.append(" ").append(Component.translatable("gui.jaymoskingdoms.story.override")) : line;
	}

	private static Component power(String id) {
		return Component.translatable("power.jaymospowers." + id);
	}

	/** The left: the answer pointed at or picked, its line of your past and what it gives; on the story page, your heritage's look. */
	private void tell(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		int x = left(), y = top(), w = tellWidth();
		Component name;
		ItemStack icon = ItemStack.EMPTY;
		net.minecraft.resources.@Nullable Identifier glyph = null;
		List<Component> lines = new ArrayList<>();
		List<Component> good = new ArrayList<>();
		if (s.realm) {
			// (gb-realmcards) the realm page's left is the review card the one picked walks over to
			reviewCard(graphics, s, mouseX, mouseY);
			return;
		}
		// the faith's sigil fills the whole panel, behind its text (inside the frame and the divider)
		Answer faith = faithShown(s, mouseX, mouseY);
		if (faith != null) {
			drawSigil(graphics, sigilOf(faith), x + 4, y + 4, w - 9, panelH() - 8);
		}
		if (s.gender) {
			int row = rowAt(s, mouseX, mouseY);
			int g = row >= 0 ? row : draft.gender;
			name = Component.translatable(g < 0 ? "story.jaymoskingdoms.gender.title" : "story.jaymoskingdoms.gender." + GENDERS[g]);
			// (0.7.352) its grey line is only heard now, like the questions'
		} else if (s.question == null) {
			Heritage.Kind kind = heritage();
			if (kind == null) {
				return;
			}
			int look = lookIndex();
			icon = new ItemStack(kind.icon);
			name = Component.translatable("heritage.jaymoskingdoms." + kind.key());
			String root = HeritageVariants.langKey(kind, look);
			lines.add(Component.translatable("gui.jaymoskingdoms.story.look", HeritageVariants.title(kind, look)).withColor(ACCENT));
			RaisedPeoples.People raisedBy = pickedPeople();
			Heritage.Kind was = bornAs();
			if (raisedBy != null && raisedBy.makes != null && was != null && was != raisedBy.makes
				|| bloodPage() && bloodOpen(draft.people) && was != null && was != kind) {
				// (Andy's b1) the people picked on the card's page replaces the first page's blood: the story says so
				lines.add(Component.translatable("gui.jaymoskingdoms.story.people.replaces", Component.translatable("heritage.jaymoskingdoms." + kind.key()),
					Component.translatable("heritage.jaymoskingdoms." + was.key())).withColor(Ui.DIM));
			}
			lines.add(Component.translatable(root + ".desc"));
			good.add(Component.translatable(root + ".trait"));
		} else if (s.realm) {
			int row = rowAt(s, mouseX, mouseY);
			int id = row >= 0 ? realms.get(row).id() : realmOf(s.question);
			String realm = "";
			for (LifeStory.Realm r : realms) {
				if (r.id() == id) {
					realm = r.name();
				}
			}
			name = realm.isEmpty() ? Component.translatable("story.jaymoskingdoms.realm.title") : Component.literal(realm);
			lines.add(Component.translatable("story.jaymoskingdoms.realm." + keyOf(picked(s.question)) + ".desc"));
		} else {
			int row = rowAt(s, mouseX, mouseY);
			Answer a = row >= 0 ? listedAt(s.question, row) : picked(s.question);
			if (a == null) {
				name = Component.translatable(story(s.question.key() + ".title"));
				lines.add(Component.translatable("gui.jaymoskingdoms.story.lead").withColor(Ui.DIM));
			} else {
				icon = com.jaymoskingdoms.player.gear.Crude.stack(a.icon());
				glyph = glyph(a);
				name = Component.translatable(story(s.question.key() + "." + a.key()));
				Component line = account(s.question, a);
				if (line != null) {
					lines.add(line);
				}
				good.addAll(gives(s.question, a, false));
				if (!open(a)) {
					lines.add(reason(a).withColor(Ui.BAD));
				}
			}
		}
		int ty = y + 8;
		Ui.line(graphics, this.font, this.title, x + 8, ty, w - 16, Ui.DIM);
		ty += 14;
		if (glyph != null) {
			Ui.well(graphics, x + 8, ty, 20, 20);
			drawGlyph(graphics, glyph, x + 10, ty + 2);
		} else if (!icon.isEmpty()) {
			Ui.well(graphics, x + 8, ty, 20, 20);
			graphics.item(icon, x + 10, ty + 2);
		}
		Ui.line(graphics, this.font, name, x + (icon.isEmpty() ? 9 : 33), ty + 6, w - 42, ACCENT);
		ty += 28;
		// (on the story page, above the heritage and class buttons)
		int bottom = y + panelH() - FOOTER - 2 - (s.summary() ? 40 : 0);
		// (0.7.282) the figure under the text, as much of it as there's room for
		int prose = good.isEmpty() ? 0 : 2;
		for (Component line : lines) {
			prose += this.font.split(line, w - 18).size() * Ui.LINE + 3;
		}
		for (Component line : good) {
			prose += this.font.split(line, w - 18).size() * Ui.LINE;
		}
		int figureH = Math.min(FIGURE_H, bottom - ty - prose);
		if (figureH >= FIGURE_MIN_H) {
			bottom -= figureH;
			figure(graphics, s, mouseX, mouseY, x + 8, bottom + 2, x + w - 8, bottom + figureH, false);
		}
		block(graphics, lines, good, x, ty, w, bottom);
	}

	/**
	 * The lines of a tale (each in its own colour, white if none) and, under a rule, what it gives (green), in the
	 * column {@code x}..{@code x + w} from {@code ty} down to {@code bottom}.
	 */
	private void block(GuiGraphicsExtractor graphics, List<Component> lines, List<Component> good, int x, int ty, int w, int bottom) {
		int textW = w - 18;
		// (UI text pass) laid out first; a tale longer than the room scrolls slowly through it and back
		List<FormattedCharSequence> seqs = new ArrayList<>();
		List<Integer> at = new ArrayList<>(), colors = new ArrayList<>();
		int oy = 0, ruleAt = -1;
		for (Component line : lines) {
			int color = line.getStyle().getColor() != null ? 0xFF000000 | line.getStyle().getColor().getValue() : Ui.TEXT;
			for (FormattedCharSequence seq : this.font.split(line, textW)) {
				seqs.add(seq);
				at.add(oy);
				colors.add(color);
				oy += Ui.LINE;
			}
			oy += 3;
		}
		if (!good.isEmpty()) {
			oy += 2;
			ruleAt = oy - 3;
		}
		for (Component line : good) {
			for (FormattedCharSequence seq : this.font.split(line, textW)) {
				seqs.add(seq);
				at.add(oy);
				colors.add(Ui.GOOD);
				oy += Ui.LINE;
			}
		}
		int view = Math.max(0, bottom - ty), over = Math.max(0, oy - view);
		int shift = over > 0 ? Ui.slide(over, Ui.SCROLL_MS_PER_LINE / Ui.LINE, Ui.SCROLL_PAUSE_MS) : 0;
		if (over > 0) {
			graphics.enableScissor(x, ty - 1, x + w, bottom);
		}
		if (ruleAt >= 0) {
			Ui.rule(graphics, x + 6, x + w - 6, ty + ruleAt - shift);
		}
		for (int i = 0; i < seqs.size(); i++) {
			int ly = ty + at.get(i) - shift;
			if (ly > ty - Ui.LINE && ly < bottom) {
				graphics.text(this.font, seqs.get(i), x + 9, ly, colors.get(i));
			}
		}
		if (over > 0) {
			graphics.disableScissor();
			Ui.scrollbar(graphics, x + w - 6, ty, view - 1, view, oy, shift);
		}
	}

	/**
	 * (0.7.282) Andy: "an animated simulation of the character in every story frame, like in bannerlord ... helps the
	 * user see the effect of every race on their character". You, drawn as the page would make you: the heritage and
	 * look of the birthplace or childhood pointed at (or picked), acting out the answer in its gear ({@link StoryFigure}).
	 * On the story page it follows the heritage, look and class buttons, in the class's gear. {@code sigil}: the faith's
	 * sigil behind it (the carousel; the story pages' panel draws its own).
	 */
	private void figure(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY, int x0, int y0, int x1, int y1, boolean sigil) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		Heritage.Kind kind = heritage();
		int look = lookIndex();
		ItemStack icon = ItemStack.EMPTY;
		if (s.gender) {
			// (0.7.304) the one pointed at, before the story gives you any blood
			int row = rowAt(s, mouseX, mouseY);
			StoryFigure.draw(graphics, player, null, 0, List.of(), ItemStack.EMPTY, x0, y0, x1, y1, row >= 0 ? row : draft.gender);
			return;
		}
		if (s.people && bloodPage()) {
			// (Andy 2026-12-11) the blood pointed at (or picked), shown as one born to it
			int row = rowAt(s, mouseX, mouseY);
			List<Heritage.Kind> rows = bloodRows();
			Heritage.Kind k = row >= 0 && row < rows.size() ? rows.get(row) : bloodOpen(draft.people) ? Heritage.Kind.values()[draft.people] : null;
			int gender = roadOnly() ? LifeStory.FEMALE.equals(player.getAttached(LifeStory.GENDER)) ? 1 : 0 : draft.gender;
			if (k != null) {
				StoryFigure.draw(graphics, player, k, 0, List.of(), new ItemStack(k.icon), x0, y0, x1, y1, gender);
			} else if (roadOnly()) {
				StoryFigure.drawYou(graphics, player, null, look, List.of(), icon, x0, y0, x1, y1);
			} else {
				StoryFigure.draw(graphics, player, kind, look, List.of(), icon, x0, y0, x1, y1, gender);
			}
			return;
		}
		if (s.people) {
			// (Andy 2026-12-11) the people pointed at (or picked): one born to it is shown as one of them, the raised as you
			int row = rowAt(s, mouseX, mouseY);
			RaisedPeoples.People p = row >= 0 ? peopleAt(row) : RaisedPeoples.People.of(draft.people);
			GreenskinLooks.previewTone = p == RaisedPeoples.People.HALF_ORC ? draft.tone : -1.0F;
			int gender = roadOnly() ? LifeStory.FEMALE.equals(player.getAttached(LifeStory.GENDER)) ? 1 : 0 : draft.gender;
			HornkinPlayerLook.preview = p == RaisedPeoples.People.HORNKIN;
			WrothLook.preview = p == RaisedPeoples.People.WROTH;
			try {
				if (WrothLook.preview) {
					// (Andy 2026-12-26) the one you made, as the Wroth made them
					StoryFigure.drawYou(graphics, player, roadOnly() ? null : kind, look, List.of(), new ItemStack(net.minecraft.world.item.Items.IRON_AXE), x0, y0, x1, y1);
				} else if (p != null && p.makes != null) {
					int shownLook = p == RaisedPeoples.People.SCALEBANE ? Math.max(0, HeritageVariants.of(p.makes).indexOf(HeritageVariants.Variant.SCALEBOUND)) : 0;
					StoryFigure.draw(graphics, player, p.makes, shownLook, List.of(), new ItemStack(peopleIcon(p)), x0, y0, x1, y1, gender);
				} else if (roadOnly()) {
					StoryFigure.drawYou(graphics, player, null, look, List.of(), icon, x0, y0, x1, y1);
				} else {
					StoryFigure.draw(graphics, player, kind, look, List.of(), icon, x0, y0, x1, y1, gender);
				}
			} finally {
				HornkinPlayerLook.preview = false;
				WrothLook.preview = false;
			}
			return;
		}
		// (0.7.364) Andy: "have every choice influence the model displayed, so it builds instead of resetting every page".
		// Every answer up to this page goes on the figure in turn (the one pointed at here in place of this page's), and the
		// story page, or the road after MCA's creator, shows the whole life built up
		Answer here = null;
		if (s.question != null) {
			int row = s.realm ? -1 : rowAt(s, mouseX, mouseY);
			here = row >= 0 ? listedAt(s.question, row) : picked(s.question);
			if (here != null) {
				icon = com.jaymoskingdoms.player.gear.Crude.stack(here.icon());
				if (s.question == Question.BORN && here.heritage() != null) {
					kind = here.heritage();
					look = draft.look >= 0 && kind == heritage() ? draft.look : rolledLook(kind, picked(Question.CHILDHOOD), true);
				} else if (s.question == Question.CHILDHOOD && kind != null && draft.look < 0) {
					look = rolledLook(kind, here, here == picked(Question.CHILDHOOD));
				}
			}
		}
		// (0.7.364) Andy: "make this a ki ghost instead of the character, implying what is all within us": fate's road shows
		// no one in particular, only the ki every one of them holds
		if (s.question == Question.ROAD && here != null && here.start() == LifeStory.Start.FATE) {
			KiGhost.draw(graphics, x0, y0, x1, y1, mouseX);
			return;
		}
		// (gb-faith) the chosen faith's sigil behind the figure, from this page on (on the story pages the panel draws it)
		Answer sigilFaith = sigil ? faithShown(s, mouseX, mouseY) : null;
		if (sigilFaith != null) {
			int side = (int)(Math.min(y1 - y0, x1 - x0) * 0.55F);
			if (side >= 16) {
				drawSigil(graphics, sigilOf(sigilFaith), (x0 + x1 - side) / 2, (y0 + y1 - side) / 2, side, side);
			}
		}
		// (gb-faith) on the faith page the figure is the chosen faith's champion; The Truth has no champion,
		// so it is drawn as a bright yellow-white ki ghost instead
		// (no faith has no champion: it shows you, as the other pages do)
		if (s.question == Question.FAITH && here != null && here.patron() != null) {
			com.jaymoskingdoms.player.faith.Patron faithPatron = here.patron();
			if (faithPatron == com.jaymoskingdoms.player.faith.Patron.TRUTH) {
				drawTruthGhost(graphics, x0, y0, x1, y1, mouseX);
				return;
			}
			com.jaymoskingdoms.player.faith.PatronChampion champ = null;
			net.minecraft.world.entity.EntityType<com.jaymoskingdoms.player.faith.PatronChampion> type = com.jaymoskingdoms.player.faith.PatronChampions.typeOf(faithPatron);
			if (type != null) {
				champ = type.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.LOAD);
			}
			if (champ != null) {
				// never added to a level, so it has no id; Cube Animals' glow check asks for one and crashed the screen
				champ.setId(-7_770_002);
			}
			if (champ != null) {
				drawChampion(graphics, x0, y0, x1, y1, champ);
				return;
			}
		}
		List<String> scenes = new ArrayList<>();
		List<Question> told = Question.told();
		for (Question q : told) {
			if (!q.asked()) {
				continue;
			}
			if (s.question != null && told.indexOf(q) > told.indexOf(s.question)) {
				break;
			}
			Answer a = q == s.question ? here : picked(q);
			// (the class picked over the story's on its page shows in that class's gear)
			if (q == Question.YOUTH && q != s.question && youthClass() != null && (a == null || a.cls() != youthClass())) {
				for (Answer y : Question.YOUTH.answers()) {
					if (y.cls() == youthClass()) {
						a = y;
						break;
					}
				}
			}
			if (a != null) {
				scenes.add(q.key() + "." + a.key());
			}
		}
		// (0.7.356) after MCA's creator it's you, as the creator made you (lent only the heritage a road makes you)
		if (roadOnly()) {
			Answer road = picked(Question.ROAD);
			// (0.7.364) Andy: "should just show a random divine born instead of ... your current char": a road that makes you
			// another blood shows a stranger of it (a look drawn at random each time the road is shown)
			if (road != null && road.makes() != null) {
				if (this.strangerLook < 0) {
					this.strangerLook = player.getRandom().nextInt(HeritageVariants.looks(road.makes()) + 1);
				}
				int gender = LifeStory.FEMALE.equals(player.getAttached(LifeStory.GENDER)) ? 1 : 0;
				StoryFigure.draw(graphics, player, road.makes(), this.strangerLook, scenes, icon, x0, y0, x1, y1, gender);
				return;
			}
			this.strangerLook = -1;
			StoryFigure.drawYou(graphics, player, null, look, scenes, icon, x0, y0, x1, y1);
			return;
		}
		StoryFigure.draw(graphics, player, kind, look, scenes, icon, x0, y0, x1, y1, draft.gender);
	}

	/**
	 * The faith whose sigil shows on this page: the one pointed at or picked on the faith page, the one picked after it;
	 * none on the gender page, while fate's road shows its ki ghost, or for no faith (it has no sigil).
	 */
	private @Nullable Answer faithShown(Step s, int mouseX, int mouseY) {
		Answer a = faithShownAny(s, mouseX, mouseY);
		return a == null || a.patron() == null ? null : a;
	}

	private @Nullable Answer faithShownAny(Step s, int mouseX, int mouseY) {
		if (s.gender) {
			return null;
		}
		if (s.question == Question.FAITH || s.question == Question.ROAD) {
			int row = s.realm ? -1 : rowAt(s, mouseX, mouseY);
			Answer here = row >= 0 ? listedAt(s.question, row) : picked(s.question);
			if (s.question == Question.FAITH) {
				return here;
			}
			if (here != null && here.start() == LifeStory.Start.FATE) {
				return null;
			}
		}
		return picked(Question.FAITH);
	}

	private static net.minecraft.resources.Identifier sigilOf(Answer faith) {
		return com.jaymoskingdoms.JaymosKingdoms.id("textures/block/shrine_glyph_" + faith.key() + ".png");
	}

	/** (gb-faith) A faith's sigil (its whole 16x16 glyph), stretched over {@code w} x {@code h} and semi-transparent. */
	private static void drawSigil(GuiGraphicsExtractor graphics, net.minecraft.resources.Identifier glyph, int x, int y, int w, int h) {
		graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, glyph, x, y, 0.0F, 0.0F, w, h, 16, 16, 16, 16, 0x60FFFFFF);
	}

	/**
	 * (gb-faith) The chosen faith's champion, standing in the figure's box. Champions stand far taller than a man, so it is
	 * sized to the player's height in the box (Andy: "patron heads are cut"), and drawn as an apparition, see-through and
	 * glowing (Andy: "they should be more ethereal looking"; {@link com.jaymoskingdoms.client.champions.ChampionRenderer#apparition}).
	 */
	private static void drawChampion(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, com.jaymoskingdoms.player.faith.PatronChampion champ) {
		float tall = Math.max(0.5F, champ.getBbHeight() / Math.max(0.01F, champ.getScale()));
		int size = Math.max(8, (int)((y1 - y0) * StoryFigure.SCALE * PLAYER_TALL / tall));
		float cx = (x0 + x1) / 2.0F, cy = y0 + (y1 - y0) * 0.35F;
		com.jaymoskingdoms.client.champions.ChampionRenderer.apparition = true;
		try {
			net.minecraft.client.gui.screens.inventory.InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x1, y1, size, 0.0625F, cx, cy, champ);
		} finally {
			com.jaymoskingdoms.client.champions.ChampionRenderer.apparition = false;
		}
	}

	/** A player's height (blocks): a champion is drawn this tall in the figure's box, as you are. */
	private static final float PLAYER_TALL = 1.8F;

	/** (gb-faith) The Truth has no champion: a bright yellow-white ki ghost. */
	private static void drawTruthGhost(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int mouseX) {
		KiGhost.draw(graphics, x0, y0, x1, y1, mouseX, 0xFFFFFE, 0xFFFFFFFF, 0xFFFFFF);
	}

	// ---- the realm page's people (gb-realmcards) ----------------------------------------------------------------------

	/**
	 * A realm's card on the realm page: its size, and where the figure stands in it; how long the one picked takes to walk
	 * over to the review card (ms), and how long one stride of it takes (ms).
	 */
	static final int CARD_W = 58, CARD_H = 82, CARD_TOP = 6, CARD_FOOT = 13;
	static final long WALK_MS = 1200L, STRIDE_MS = 50L;
	/** The review card's figure: its height at most, and the least room it is drawn in. */
	static final int REVIEW_FIGURE_H = 84, REVIEW_FIGURE_MIN = 40;
	/** A figure of each realm's people, made on the client to be drawn (never in the world), by realm id. */
	private static final java.util.Map<Integer, com.jaymoskingdoms.Folk> REALM_FOLK = new java.util.HashMap<>();
	/** The realm whose person is walking over, when they set off (ms), and from where (the middle of their card's top). */
	private static int walkRealm = -1;
	private static long walkAt, lastStride;
	private static float walkFromX, walkFromY;

	private int cardCols() {
		return Math.max(1, (paneW() - 14) / CARD_W);
	}

	private int cardX(int i) {
		return paneX() + 6 + i % cardCols() * CARD_W;
	}

	private int cardY(int i) {
		return top() + HEADER + i / cardCols() * CARD_H - this.scroll;
	}

	private int cardAt(int mouseX, int mouseY) {
		for (int i = 0; i < realms.size(); i++) {
			if (Ui.over(mouseX, mouseY, cardX(i) + 1, cardY(i) + 1, CARD_W - 2, CARD_H - 2)) {
				return i;
			}
		}
		return -1;
	}

	private static LifeStory.@Nullable Realm realmById(int id) {
		for (LifeStory.Realm r : realms) {
			if (r.id() == id) {
				return r;
			}
		}
		return null;
	}

	private static int realmRgb(LifeStory.Realm r) {
		return 0xFF000000 | net.minecraft.world.item.DyeColor.byId(r.colour()).getTextureDiffuseColor();
	}

	/** A person of realm {@code r} in its dress, made once (a client-side figure, never in the world). */
	private static com.jaymoskingdoms.@Nullable Folk realmFolk(LifeStory.Realm r) {
		Minecraft minecraft = Minecraft.getInstance();
		com.jaymoskingdoms.Folk folk = REALM_FOLK.get(r.id());
		if (folk != null && folk.level() == minecraft.level) {
			return folk;
		}
		if (minecraft.level == null) {
			return null;
		}
		folk = com.jaymoskingdoms.JaymosKingdoms.FOLK.create(minecraft.level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
		if (folk == null) {
			return null;
		}
		// an id of its own, as a figure never added to the world has none: other mods' render hooks ask for it (Cube
		// Animals' glow check crashed the story screen)
		folk.setId(-3000 - REALM_FOLK.size());
		folk.preview(com.jaymoskingdoms.Folk.GUARD, r.colour(), r.climate());
		net.minecraft.world.entity.EquipmentSlot[] slots = {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
			net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.MAINHAND,
			net.minecraft.world.entity.EquipmentSlot.OFFHAND};
		for (int i = 0; i < slots.length && i < r.dress().size(); i++) {
			try {
				folk.setItemSlot(slots[i], r.dress().get(i).copy());
			} catch (RuntimeException e) {
				// (another mod's equip hook; the figure is dressed all the same)
			}
		}
		// and the harness the realm's guards wear over it: its tabard, and its livery's levy cloth
		com.jaymoskingdoms.Harness.dress(folk, r.harness().stream().filter(s -> !s.isEmpty()).map(net.minecraft.world.item.ItemStack::copy)
			.toArray(net.minecraft.world.item.ItemStack[]::new));
		REALM_FOLK.put(r.id(), folk);
		return folk;
	}

	/** {@code r}'s person in the box, looking toward ({@code lookX}, {@code lookY}); striding along while {@code walking}. */
	private static void drawRealmFolk(GuiGraphicsExtractor graphics, LifeStory.Realm r, float x0, float y0, float x1, float y1, boolean walking,
		float lookX, float lookY) {
		com.jaymoskingdoms.Folk folk = realmFolk(r);
		if (folk == null || y1 - y0 < 8) {
			return;
		}
		long now = System.currentTimeMillis();
		if (walking && now - lastStride >= STRIDE_MS) {
			lastStride = now;
			folk.walkAnimation.update(StoryFigure.STRIDE, 1.0F, 1.0F);
		}
		int size = Math.max(8, (int)((y1 - y0) * StoryFigure.SCALE));
		net.minecraft.client.gui.screens.inventory.InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, (int)x0, (int)y0, (int)x1, (int)y1,
			size, 0.0625F, lookX, lookY, folk);
	}

	/** The realm page: a card for each realm with one of its people in its dress; the one picked has walked off its card. */
	private void realmCards(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		int n = realms.size(), cols = cardCols();
		this.contentH = (n + cols - 1) / cols * CARD_H;
		this.scroll = Math.clamp(this.scroll, 0, Math.max(0, this.contentH - this.viewH));
		int hover = cardAt(mouseX, mouseY), picked = realmOf(s.question);
		int viewTop = top() + HEADER, viewBottom = top() + panelH() - FOOTER;
		for (int i = 0; i < n; i++) {
			LifeStory.Realm r = realms.get(i);
			int x = cardX(i), y = cardY(i);
			if (y + CARD_H < viewTop || y > viewBottom) {
				continue;
			}
			boolean mine = r.id() == picked;
			graphics.fill(x + 1, y + 1, x + CARD_W - 1, y + CARD_H - 1, mine ? Ui.ROW_PICKED : i == hover ? Ui.ROW_HOVER : Ui.ROW_ALT);
			graphics.fill(x + 1, y + 1, x + CARD_W - 1, y + 3, realmRgb(r));
			// (Andy, 2026-11-26: the picked card stood empty) the picked one's figure is back on its card once it has walked over
			if (!mine || r.id() != walkRealm || System.currentTimeMillis() - walkAt >= WALK_MS) {
				drawRealmFolk(graphics, r, x + 4, y + CARD_TOP, x + CARD_W - 4, y + CARD_H - CARD_FOOT, false, mouseX, mouseY);
			}
			// its patron's glyph in the corner
			com.jaymoskingdoms.player.faith.Patron theirs = com.jaymoskingdoms.player.faith.Patron.byKey(r.patron());
			if (theirs != null) {
				graphics.pose().pushMatrix();
				graphics.pose().translate(x + CARD_W - 12, y + 5);
				graphics.pose().scale(0.625F, 0.625F);
				drawGlyph(graphics, com.jaymoskingdoms.JaymosKingdoms.id("textures/block/shrine_glyph_" + theirs.key + ".png"), 0, 0);
				graphics.pose().popMatrix();
			}
			cardName(graphics, r.name(), x + 4, y + CARD_H - CARD_FOOT + 2, CARD_W - 8, mine ? ACCENT : i == hover ? Ui.TEXT : Ui.DIM);
		}
	}

	/** (Andy, 2026-11-26: "Ardengar(") A realm's name on its card, drawn smaller when it is longer than the card, so all of it shows at once. */
	private void cardName(GuiGraphicsExtractor graphics, String name, int x, int y, int width, int colour) {
		int w = this.font.width(name);
		if (w <= width) {
			graphics.text(this.font, name, x, y, colour);
			return;
		}
		float k = Math.max(CARD_NAME_MIN_SCALE, width / (float)w);
		if (w * k > width) {
			Ui.line(graphics, this.font, Component.literal(name), x, y, width, colour);
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y + (1.0F - k) * this.font.lineHeight / 2.0F);
		graphics.pose().scale(k, k);
		graphics.text(this.font, name, 0, 0, colour);
		graphics.pose().popMatrix();
	}

	/** The smallest a realm's name is drawn on its card before it slides instead. */
	static final float CARD_NAME_MIN_SCALE = 0.6F;

	/**
	 * The realm page's left: the review card. The person of the realm picked walks over from its card and stands on it, over
	 * your stats as the story has them so far, the realm, and the faith you grew up in; Next (Confirm) goes on with it.
	 */
	private void reviewCard(GuiGraphicsExtractor graphics, Step s, int mouseX, int mouseY) {
		int x = left(), y = top(), w = tellWidth();
		int ty = y + 8;
		Ui.line(graphics, this.font, this.title, x + 8, ty, w - 16, Ui.DIM);
		ty += 14;
		LifeStory.Realm r = realmById(realmOf(s.question));
		Component name = r == null ? Component.translatable("story.jaymoskingdoms.realm.title") : Component.literal(r.name());
		Ui.line(graphics, this.font, name, x + 9, ty, w - 18, r == null ? ACCENT : realmRgb(r));
		ty += 12;
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("story.jaymoskingdoms.realm." + keyOf(picked(s.question)) + ".desc"));
		List<Component> good = new ArrayList<>();
		java.util.Map<com.jaymoskingdoms.player.skills.Stats.Stat, Integer> points = new java.util.EnumMap<>(com.jaymoskingdoms.player.skills.Stats.Stat.class);
		int free = 0;
		for (Question q : List.of(Question.RAISED, Question.CHILDHOOD)) {
			Answer a = picked(q);
			if (a != null && a.stat() != null) {
				points.merge(a.stat(), 1, Integer::sum);
			}
			if (a != null && a.freePoint()) {
				free++;
			}
		}
		Answer faith = picked(Question.FAITH);
		com.jaymoskingdoms.player.faith.Patron patron = faith == null ? null : faith.patron();
		// (Andy, 2026-11-26) what this realm gives its own: its land's and creed's points, its patron, the Crown's goodwill or Coin's account
		List<Component> realmGifts = new ArrayList<>();
		if (r != null) {
			boolean gives = com.jaymoskingdoms.RealmGifts.GIVING.contains(keyOf(picked(s.question)));
			com.jaymoskingdoms.player.faith.Patron theirs = com.jaymoskingdoms.player.faith.Patron.byKey(r.patron());
			if (theirs != null) {
				realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.patron", theirs.named()).withColor(0xFF000000 | theirs.colour));
			}
			if (!r.creed().isEmpty()) {
				realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.creed", Component.translatable("creed.jaymoskingdoms." + r.creed())));
			}
			if (gives) {
				points.merge(com.jaymoskingdoms.RealmGifts.landStat(com.jaymoskingdoms.Climate.byId(r.climate())), 1, Integer::sum);
				com.jaymoskingdoms.player.skills.Stats.Stat creedStat = com.jaymoskingdoms.RealmGifts.creedStat(r.creed());
				if (creedStat != null) {
					points.merge(creedStat, 1, Integer::sum);
				}
				if (theirs != null && theirs == patron) {
					realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.kindred", com.jaymoskingdoms.RealmGifts.KINDRED_FAVOUR));
				}
				if ("crown".equals(r.creed())) {
					realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.crown", com.jaymoskingdoms.RealmGifts.CROWN_GOODWILL));
				} else if ("coin".equals(r.creed())) {
					realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.coin", com.jaymoskingdoms.RealmGifts.COIN_PURSE));
				}
			} else {
				realmGifts.add(Component.translatable("gui.jaymoskingdoms.story.realm.none").withColor(Ui.DIM));
			}
		}
		// (a story answer's point is worth GIFT_STEP, as Stats.fromStory counts it)
		for (var e : points.entrySet()) {
			good.add(Component.translatable("gui.jaymoskingdoms.story.gives.stat", Component.translatable("stat.jaymoskingdoms." + e.getKey().key()),
				e.getValue() * com.jaymoskingdoms.player.skills.Stats.GIFT_STEP));
		}
		if (free > 0) {
			good.add(Component.translatable("gui.jaymoskingdoms.story.gives.free", free * com.jaymoskingdoms.player.skills.Stats.STEP));
		}
		good.addAll(realmGifts);
		int bottom = y + panelH() - FOOTER - 2;
		// the faith, its glyph beside it, at the foot of the card
		net.minecraft.resources.Identifier faithGlyph = faith == null ? null : glyph(faith);
		if (patron != null && faithGlyph != null) {
			bottom -= 20;
			Ui.well(graphics, x + 8, bottom + 1, 18, 18);
			drawGlyph(graphics, faithGlyph, x + 9, bottom + 2);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.story.review.faith", patron.named()), x + 30, bottom + 6, w - 38,
				0xFF000000 | patron.colour);
		}
		int textH = (good.size() + 4) * Ui.LINE + 8;
		int figureH = Math.min(REVIEW_FIGURE_H, bottom - ty - textH);
		if (r != null && figureH >= REVIEW_FIGURE_MIN) {
			float fx0 = x + 8, fx1 = x + w - 8, fy0 = ty;
			long since = System.currentTimeMillis() - walkAt;
			float t = r.id() == walkRealm ? Mth.clamp(since / (float)WALK_MS, 0.0F, 1.0F) : 1.0F;
			float e = t * t * (3.0F - 2.0F * t);
			float cardH = CARD_H - CARD_TOP - CARD_FOOT, cardHalf = (CARD_W - 8) / 2.0F;
			float cx = Mth.lerp(e, walkFromX, (fx0 + fx1) / 2.0F), top = Mth.lerp(e, walkFromY, fy0);
			float h = Mth.lerp(e, cardH, figureH), half = Mth.lerp(e, cardHalf, (fx1 - fx0) / 2.0F);
			boolean walking = t < 1.0F;
			// walking over, it faces the way it goes; there, it looks about at you
			float lookX = walking ? cx + Math.signum((fx0 + fx1) / 2.0F - walkFromX) * 200.0F : mouseX;
			float lookY = walking ? top + h * 0.3F : mouseY;
			drawRealmFolk(graphics, r, cx - half, top, cx + half, top + h, walking, lookX, lookY);
			ty += figureH + 4;
		}
		ty += 2;
		block(graphics, lines, good, x, ty, w, bottom);
	}

	/** (gb-faith) A faith answer's own picture: its patron's shrine glyph; null for any other answer. */
	private static net.minecraft.resources.@Nullable Identifier glyph(Answer a) {
		com.jaymoskingdoms.player.faith.Patron p = a.patron();
		return p == null ? null : com.jaymoskingdoms.JaymosKingdoms.id("textures/block/shrine_glyph_" + p.key + ".png");
	}

	private static void drawGlyph(GuiGraphicsExtractor graphics, net.minecraft.resources.Identifier glyph, int x, int y) {
		graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, glyph, x, y, 0.0F, 0.0F, 16, 16, 16, 16, 16, 16);
	}

	private static String keyOf(@Nullable Answer a) {
		return a == null ? "raised" : a.key().toLowerCase(Locale.ROOT);
	}

	/** (0.7.474) The greenskin road's slider's height. */
	static final int TONE_H = 14;

	/** (0.7.474) A half-orc's skin along {@link GreenskinLife#TONES}: greens, greys and browns. */
	private final class ToneSlider extends AbstractSliderButton {
		ToneSlider() {
			super(0, 0, 120, TONE_H, Component.empty(), draft.tone);
			this.visible = false;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("gui.jaymoskingdoms.story.half_orc_skin"));
		}

		@Override
		protected void applyValue() {
			draft.tone = (float)this.value;
		}
	}
}
