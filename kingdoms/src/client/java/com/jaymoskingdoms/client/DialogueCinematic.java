package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DialogueCue;
import com.jaymoskingdoms.DialogueCue.Speaker;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.client.mixin.mca.McaInteractScreenAccessor;
import net.conczin.mca.client.gui.InteractScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A letterbox cutscene for talking to an NPC: black bars, the HUD cleared, and the camera always facing the villager -
 * close over the player's shoulder on the villager's face while the villager speaks, a wider shot from behind the
 * player taking in both of them while the player speaks. Walls pull the camera in, and a shot with no room behind
 * the player swaps to the other shoulder or to a side-on view, so the camera never ends up inside anyone. The server tells the client whose turn it is ({@link DialogueCue}); the cutscene
 * starts when MCA's talk screen opens and ends when it closes.
 *
 * <p>(Andy 2026-11-19: "the npcs should stop moving and return their message from the sepearate cam. the convo ends when
 * it ends") MCA shuts its screen the moment a chat, joke or story is picked. When it shuts just after a pick, the
 * cutscene plays on: the player's line on camera, then the villager's reply from their own shot for as long as their
 * words are up over their head, and only then is it over. The server keeps the villager standing still till the client
 * says so ({@link DialogueCue.Done}, {@link com.jaymoskingdoms.Conversations}).
 *
 * <p>Andy (2026-11-21): "a lot of text is over the villager's head and the framing of the convo window occludes it ...
 * keep the framing, just put the villager's text in a box on the left side of the screen, and then a list of responses
 * on the right that pops up after the villager finishes their sentence." While the cutscene runs, what the villager
 * says goes in a box low on the left, under their name, a few letters a tick ({@link TypedLine#CHARS_PER_TICK}), not over their
 * head. MCA's answers and its button column on the right ({@code McaDialogueBoxMixin}, {@code McaButtonColumnMixin})
 * show only once the line is all out ({@link #answersUp}).
 *
 * <p>Andy (2026-11-21): "the camera should pan from the over user shoulder pov, maybe fading the player's character model
 * out while their line's play so you can see the person you interact with. it should also pan and swap to outside on the
 * left or right of both characters." While the villager speaks you aren't drawn ({@link #hidesPlayer}), so the shot over
 * your shoulder sees them clearly. Your own lines are shot side-on, from outside the two of you, the other side each time.
 * (It glided from shot to shot then; since Andy's picks of 2026-12-17, below, it cuts.)
 *
 * <p>Andy (2026-11-21): the answers as a wheel worded by your origin ({@link TalkWheel}), and "the chat should also be
 * hidden for the duration of the interaction". The line you pick is what you say: it goes in the box under your own name
 * ({@link #mine}) until the villager answers. Chat isn't drawn while the talk runs; what was said there is still in it after.
 *
 * <p>Andy (2026-11-27): "conversations end prematurely it should go back to the wheel unless you end the conversation,
 * they get bored or refuse talking to you, or something outside influences it". When MCA's menu shuts after any talk
 * action (not by Esc: {@link #left}), the reply plays out as above and then the client asks for the talk again
 * ({@link DialogueCue.Again}): the menu opens back on the wheel, the camera staying on them throughout. The server ends it
 * instead when it's over ({@link com.jaymoskingdoms.Conversations}), with their last word shown first
 * ({@link DialogueCue.Speaker#LAST}). Family Tree, or one of our talk screens opened on them, sets the talk aside
 * ({@link DialogueCue.Aside}) and it carries on when that shuts.
 *
 * <p>Andy (2026-11-28): every line in the box, theirs and yours, is a {@link TypedLine}: a click while it types finishes
 * it, and once it's out it stays with "Click to continue" until a click acknowledges it ({@link #click}). Nothing moves on
 * by itself: the answers wait for it, their reply waits for your line to be acknowledged (a line that comes while one is
 * up waits behind it, {@link #QUEUE}), and the talk goes back to the wheel or ends only once their reply is. With no
 * screen up (their reply after MCA's menu shut) the click is caught before it can swing at them ({@code TalkClickMixin}).
 * A talk screen of ours opened by itself (someone asking you something, {@link TalkScreen}) gets the camera too.
 *
 * <p>Andy (2026-12-03, clip): "the villager got distracted by a creeper, but the talk didnt end. it should end immediately
 * with their last message lingering in your fov as a bubble for a second". The server watches every talk the camera runs
 * on ({@link DialogueCue.Open} for our own screens), and when something outside pulls them away it says so
 * ({@link DialogueCue.Speaker#BROKEN}): the talk's screen shuts, the camera, box and answers go at once, and their last
 * words ({@link #theirLast}) hang in view a second ({@link TalkBreak}).
 *
 * <p>Andy's pick list (2026-12-09, l1-l3, b5): a long speech comes in short paragraphs, split at sentence ends ({@link
 * #paragraphs}), each a click. While one has more to come, a small wheel ({@link #cutUp}) offers Cut in (the rest is
 * dropped and the answers come up now) and Leave; a click anywhere else goes on to the next paragraph. The server hears of
 * either ({@link com.jaymoskingdoms.BubbleTalk.CutIn}): a proud or hotheaded one minds it. When a talk ends, the last thing they said in it
 * stays over their head a few seconds ({@link SpeechBubbles#afterTalk}), so the talk and the bubble agree.
 *
 * <p>Andy's picks (2026-12-17, after his clip of a talk by a campfire: "talk should work similar to this for the swapped
 * povs and back and forths"). The camera cuts, the instant a line starts and whenever the speaker changes, between three
 * beats ({@link Beat}): their line, over your shoulder on them (you faded out, as before, p2); you picking an answer, from
 * behind them on your face (p1); your line, side-on or on your face from their side, at random (p3). Each new line takes a
 * framing of that beat's set ({@link Framing}: close, wide, from behind) other than the last (p4), and drifts a few inches
 * while it holds (p5). The two of you keep one side of the line all talk, picked by where there's room (p7); each is framed
 * at their own eye height, seated, a child or a giant (f1); a shot with no room falls back wide to close, the other
 * shoulder, three-quarter, then side-on, never inside a wall or a body (f3). Both of you gesture on your own lines by their
 * tone, and the one listening nods or looks away now and then (b1, b2). The camera runs at a table with a companion too,
 * and for a moment when you answer a hail ({@link #hailed}, b3). Their words go in a box at the top in the middle, the
 * answers in a numbered list low in the middle ({@link TalkList}, l2).
 *
 * <p>Andy's picks (2026-12-25, after "the talk and hails screen are too large and distracting ... how does crimson desert do
 * it?"): their words are subtitles low on the left (t1, t3; the middle until 2026-12-27: the speaker's name in colour, then their words, three rows at a
 * time on a soft dark backing, no frame, {@link TypedLine#drawSubtitle}), long speeches still split into paragraphs with Cut
 * in and Leave; the answers a short list on the right ({@link TalkList}); the letterbox bars half as tall (t4); the camera's
 * cuts as they were (t5). And ("the screens also drop early due to mistaken left click inputs, please prevent that so
 * players dont skip messages"): a stray click can't skip a line ({@link TypedLine#START_GUARD_MS}), pick Cut in or Leave
 * unless the pointer has rested on it ({@link #CUT_AIM_MS}), or end a hail's moment on camera before their answer is up
 * ({@link #HAIL_CLICK_AFTER}).
 */
public final class DialogueCinematic {
	/**
	 * A line of theirs longer than this (letters) is split into paragraphs of about this many, at sentence ends (Andy's pick
	 * l1: "around 120 letters, about two lines in the box").
	 */
	static final int SPLIT_OVER = 140, PARAGRAPH = 120;
	/** The Cut in / Leave wheel: its radius, and how far in from the right edge it stands (GUI pixels). */
	static final int CUT_RADIUS = 30, CUT_EDGE = 18;
	/** Each bar's height, as a share of the screen; how much of the way they slide a tick. */
	static final float BAR_SHARE = 0.055F, BAR_EASE = 0.25F;
	/**
	 * (Andy's picks t1 and t3) The subtitle: its widest wrap (GUI pixels, before the Talk size), how far its foot is over the
	 * bottom bar, and how many rows show at once.
	 */
	static final int SUB_WIDTH = 400, SUB_GAP = 6, SUB_ROWS = 3;
	/** How far in from the left the subtitle stands (its backing fades out over the space before it). */
	static final int SUB_LEFT = 18;
	/**
	 * (Andy 2026-12-25: mistaken clicks) Cut in or Leave is picked only once the pointer has rested on it this long, and not
	 * this soon after the little wheel comes up (ms); a hail's moment on camera can be clicked away only once their answer
	 * has been up this long (ticks).
	 */
	static final long CUT_AIM_MS = 300L, CUT_OPEN_GUARD_MS = 500L;
	static final int HAIL_CLICK_AFTER = 10;
	/** The side-on view of the two of them: how far out from the middle between them, and up (blocks, for a body of {@link #MAN} high). */
	static final double PROFILE_OUT = 2.4, PROFILE_UP = 0.5;
	/** A grown body's height (blocks): shots are spaced for it, and closer or further for smaller or bigger folk. */
	static final double MAN = 1.8;
	/**
	 * A shot over one's shoulder rides this share of the way from that one's eyes to the other's height (Andy's pick f1: a
	 * seated villager, a child, a Stoneborn or a giant gets the camera lowered or raised to meet them).
	 */
	static final double MEET = 0.35;
	/** (Andy's pick p5) Within a shot the camera drifts in this far at most (blocks), closing in on it over about this long (s). */
	static final double DRIFT = 0.22, DRIFT_SECONDS = 6.0;
	/** A chosen shot is given up for another once the room it has falls under this share of its distance. */
	static final double ROOM_LOST = 0.55;
	/** (Andy's pick b2) How often the one listening reacts to a line, and how soon into it at the least (ticks; up to twice that). */
	static final float LISTEN_CHANCE = 0.6F;
	static final int LISTEN_AFTER = 15;
	/**
	 * (Andy's pick b3) Answering a hail: the camera stays on you this long for your words, then on them this long for their
	 * answer (ticks); moving off this far (blocks), a blow, or a screen opening ends it at once.
	 */
	static final int HAIL_MINE = 30, HAIL_THEIRS = 70;
	static final double HAIL_STEP_OFF = 0.6;
	/** How far the camera stays off a wall; the share of a shot's distance that must be free for it to be used. */
	static final double WALL_MARGIN = 0.3, ROOM_NEEDED = 0.8;
	/**
	 * (Andy 2026-12-17, clip: "you cant see my face through Helge") A shot over their shoulder on your face sits out to the
	 * side far enough that the line to your face passes this far clear of their body's edge (blocks, for a body of {@link
	 * #MAN}: room for hair, a hood or a hat), at most {@link #OUT_MOST} out; a shot whose line to the face still crosses
	 * anyone's body isn't used (the next fallback is).
	 */
	static final double HEAD_CLEAR = 0.3, OUT_MOST = 1.6;
	/** How long the camera stays on the player after they pick an answer before it swaps to the villager's reply (ticks). */
	static final int PLAYER_HOLD = 40;
	/** The menu shutting this soon after a pick or a line (ticks) means a reply is coming: the cutscene plays on for it. */
	static final int REPLY_WINDOW = 10;
	/**
	 * The villager's reply shot after the menu has shut: at least this long, and when no reply comes at all, this long before
	 * the talk moves on (ticks). Andy (2026-12-09, a quest accepted to silence: "I also couldnt leave that conversation"):
	 * it was twelve seconds of nothing; now three.
	 */
	static final int REPLY_MIN = 40, NO_REPLY = 60;
	/** Asked for the talk again, the menu not open this long after (ticks): the talk is over. */
	static final int AGAIN_WAIT = 40;
	/** With nothing said yet, the answers come up this long after the talk opens (ticks), in case a greeting is on its way. */
	static final int OPEN_WAIT = 10;
	/** The box: its left margin, its width at most and its text's wrap width, its padding, and its gap above the bottom bar (GUI pixels). */
	public static final int BOX_MARGIN = 10, BOX_WIDTH = 220, BOX_PAD = 6, BOX_GAP = 8;
	/**
	 * The box at the top's widest and narrowest, words wrapped inside it, and the room kept clear down the left for MCA's
	 * lines (name, trade, mood...) so a narrow screen's box never covers them (GUI pixels; Andy's pick l2).
	 */
	public static final int TOP_WIDTH = 300, TOP_NARROWEST = 180, INFO_ROOM = 150;

	/** The top box's width on a screen {@code guiWidth} wide. */
	static int topWidth(int guiWidth) {
		return Math.max(TOP_NARROWEST, Math.min(TOP_WIDTH, guiWidth - INFO_ROOM * 2));
	}

	/** The subtitle's wrap on a screen {@code guiWidth} wide at {@code scale} (the Talk size). */
	static int subWrap(int guiWidth, float scale) {
		// (on the left, the answers on the right: the room the list leaves)
		return Math.max(TOP_NARROWEST, Math.min(SUB_WIDTH,
			Math.round((guiWidth - SUB_LEFT - TalkList.EDGE) / scale) - TalkList.WIDE - TypedLine.SUB_PAD_X * 2 - TypedLine.SUB_SOFT - TalkList.GAP));
	}
	/** How far up from the bottom the action bar's line is drawn (vanilla's), and the room kept between it and the box (GUI pixels). */
	static final int OVERLAY_Y = 68, OVERLAY_GAP = 3;
	/** The speaker's name colour on our dark look (the box itself comes from TalkLook). */
	public static final int NAME_COLOR = 0xFFFFD27A;

	/** How far your head turns from them with the mouse, across and up or down (degrees), and how much of the way a tick. */
	static final float HEAD_YAW = 40.0F, HEAD_PITCH = 25.0F, HEAD_EASE = 0.4F;
	/** A click within this long of the last line's acknowledgement (ticks) is still for the talk, not a blow. */
	static final int SETTLE = 10;

	private static final Identifier[] HIDDEN = { VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR,
		VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR,
		VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH, VanillaHudElements.INFO_BAR,
		VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS,
		VanillaHudElements.CHAT };

	private static boolean running;
	private static @Nullable Speaker speaker;
	private static int villager = -1;
	private static float bars, barsO;
	private static @Nullable CameraType viewBefore;
	/** The villager's reply, waiting for the player's turn on camera to end; the client tick it may show. */
	private static @Nullable Speaker pending;
	private static @Nullable Runnable openTrade;

	/** Keep the conversation on screen until the player has finished asking to trade. */
	public static boolean askTrade(Runnable open) {
		if (!running || hailCut) {
			return false;
		}
		if (openTrade == null) {
			openTrade = open;
			cue(Minecraft.getInstance(), villager, Speaker.PLAYER);
			mine(Component.translatable("talk.jaymoskingdoms.ask_trade"));
		}
		return true;
	}
	private static int ticks, holdUntil;
	/** The menu has shut after a pick: the reply plays out (from {@code replyFrom}) with no screen up. */
	private static boolean replying;
	/**
	 * The player left the talk (Esc), or the villager's last word is in: no going back to the wheel after the reply. The
	 * talk was MCA's (not an illager's, which ends as before). The talk has been asked for again (since {@code againFrom}).
	 * It's set aside for another screen on them.
	 */
	private static boolean leaving, mca, again, aside;
	private static int againFrom;
	private static int replyFrom, lastCue = Integer.MIN_VALUE / 2;
	/** What is said in the box (no text: nothing yet, or the player's turn). */
	private static final TypedLine LINE = new TypedLine();
	/** The last thing they said in this talk (in the box, or waiting behind it): what hangs in view if it's broken off. */
	private static @Nullable Component theirLast;
	/**
	 * Their lines that came while one was still up waiting for its click: each shows once the one before is acknowledged.
	 * Each is a paragraph of a line they said ({@code full}), with {@code left} more of it after.
	 */
	private static final java.util.ArrayDeque<Part> QUEUE = new java.util.ArrayDeque<>();

	/** A paragraph of a line of theirs: its words, the whole line's, and how many paragraphs of it come after. */
	private record Part(Component text, String full, int left) {
	}

	/** The whole line the box's paragraph is from, and how many more paragraphs of it are to come (0: none). */
	private static @Nullable String lineFull;
	private static int lineLeft;
	/** The last paragraph of theirs shown in the box: what stays over their head after the talk (Andy's pick b5). */
	private static @Nullable Component lastShown;
	/** The Cut in / Leave wheel: when it came up (ms), and when one of it was picked (ms). */
	private static long cutOpenedAt, cutPickedAt;
	/** The Cut in / Leave slice the pointer is on, and since when (ms): a click picks it only once it has rested there. */
	private static int cutAimed = TreeWheel.NONE;
	private static long cutAimedAt;
	/** The subtitle's top as last drawn (GUI pixels; the action bar's line goes over it). */
	private static int subTop = Integer.MAX_VALUE;
	/** The tick the talk began, and the tick the box's line was acknowledged. */
	private static int startedAt, ackedAt = Integer.MIN_VALUE / 2;
	/** Where the mouse has turned your head, off from facing them (degrees): what it's easing to, and where it is. */
	private static float wantYaw, wantPitch, headYaw, headPitch;
	/** The box's line is the player's own (picked on the wheel), not the villager's. */
	private static boolean lineMine;
	/**
	 * (Andy's pick p7) The side of the line between the two of you the camera keeps for the whole talk: +1 your right, -1
	 * your left, 0 not chosen yet (chosen by where there's room on the first shot).
	 */
	private static int keptSide;
	/** The beat of the talk the camera last cut for, the framing it cut to, the fallback in use, and when the cut was (ms). */
	private static @Nullable Beat beat;
	private static @Nullable Framing framing;
	private static int fallback = -1;
	private static long cutAt;
	/** (Andy's pick b2) When the one listening next reacts (client tick; 0 none due). */
	private static int reactAt;
	/** (Andy's pick b3) Answering a hail: the camera cuts to you for your words, to them for their answer, then back to play. */
	private static boolean hailCut;
	private static int hailUntil, hailTheirsAt;
	private static @Nullable Vec3 hailFrom;

	private DialogueCinematic() {
	}

	static void register() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("mca")) {
			return; // MCA's talk screen is what starts it; without MCA nothing here may touch MCA's classes
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> tick(minecraft));
		for (Identifier id : HIDDEN) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (!running) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		// (Andy 2026-12-12 clip: "They step back from you..." sat partly behind the talk box) the action bar's line goes up
		// over the box while the box is up, so a word on the bar during a talk can be read
		HudElementRegistry.replaceElement(VanillaHudElements.OVERLAY_MESSAGE, old -> (graphics, delta) -> {
			int lift = overlayLift(graphics.guiHeight(), delta.getGameTimeDeltaPartialTick(false));
			if (lift <= 0) {
				old.extractRenderState(graphics, delta);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(0.0F, (float) -lift);
			old.extractRenderState(graphics, delta);
			graphics.pose().popMatrix();
		});
		HudElementRegistry.addLast(JaymosKingdoms.id("dialogue_cinematic"), (HudElement) DialogueCinematic::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> stop(client, false));
	}

	/** MCA's talk screen opened on {@code villager}: the villager speaks first. */
	static void start(Minecraft minecraft, int villager) {
		if (running && DialogueCinematic.villager == villager) {
			return;
		}
		stop(minecraft);
		running = true;
		replying = false;
		leaving = false;
		again = false;
		aside = false;
		speaker = Speaker.VILLAGER;
		DialogueCinematic.villager = villager;
		viewBefore = minecraft.options.getCameraType();
		SpeechBubbles.talkOpened(villager);
		LINE.clear();
		QUEUE.clear();
		theirLast = null;
		lastShown = null;
		lineFull = null;
		lineLeft = 0;
		startedAt = ticks;
		if (minecraft.getConnection() != null && ClientPlayNetworking.canSend(DialogueCue.Open.TYPE)) {
			// (the server watches it, so something pulling them away ends it: a villager's own talk it knows of already)
			ClientPlayNetworking.send(new DialogueCue.Open(villager));
		}
		wantYaw = wantPitch = headYaw = headPitch = 0.0F;
		freshCamera();
	}

	/** A new talk: no side kept yet, no shot cut to. */
	private static void freshCamera() {
		keptSide = 0;
		beat = null;
		framing = null;
		fallback = -1;
		reactAt = 0;
		hailCut = false;
		hailFrom = null;
	}

	/** The speaker changed to {@code speaker} on {@code villager}'s talk screen. */
	static void cue(Minecraft minecraft, int villager, Speaker speaker) {
		if (!running) {
			start(minecraft, villager);
		}
		DialogueCinematic.villager = villager;
		lastCue = ticks;
		if (speaker == Speaker.LAST) {
			// their last word: shown from their shot, then the talk is over
			leaving = true;
			again = false;
			replying = true;
			replyFrom = ticks;
			speaker = Speaker.VILLAGER;
		}
		if (speaker == Speaker.PLAYER) {
			// the player's line gets its moment on camera; a reply sent the same tick waits for it
			TalkRest.clear();
			DialogueCinematic.speaker = speaker;
			pending = null;
			holdUntil = ticks + PLAYER_HOLD;
			if (!lineMine && !LINE.waiting()) {
				LINE.clear(); // their last line is answered: the box waits for the next (or shows yours)
			}
		} else if (ticks < holdUntil) {
			pending = speaker;
		} else {
			DialogueCinematic.speaker = speaker;
		}
	}

	/** The talk is over (or the player left): give the camera back, and the villager their feet. */
	static void stop(Minecraft minecraft) {
		stop(minecraft, true);
	}

	private static void stop(Minecraft minecraft, boolean tell) {
		TalkRest.clear();
		openTrade = null;
		Component linger = lastShown != null ? lastShown : theirLast;
		if (running && tell && villager >= 0 && linger != null) {
			// (Andy's pick b5) their last words stay over their head a few seconds, as the talk had them
			SpeechBubbles.afterTalk(villager, linger);
		}
		if (running && viewBefore != null && minecraft.player != null) {
			minecraft.options.setCameraType(viewBefore);
		}
		if (running && tell && villager >= 0 && minecraft.getConnection() != null && ClientPlayNetworking.canSend(DialogueCue.Done.TYPE)) {
			ClientPlayNetworking.send(new DialogueCue.Done(villager));
		}
		if (running && tell && !hailCut) {
			// (Andy 2026-12-31: a hail "stays toggled until ... you leave the conversation through talk")
			com.jaymoskingdoms.PowersCompat.letGoOfHail(villager);
		}
		running = false;
		replying = false;
		leaving = false;
		again = false;
		aside = false;
		speaker = null;
		pending = null;
		holdUntil = 0;
		villager = -1;
		viewBefore = null;
		LINE.clear();
		QUEUE.clear();
		theirLast = null;
		lastShown = null;
		lineFull = null;
		lineLeft = 0;
		lineMine = false;
		freshCamera();
	}

	/**
	 * Something outside pulled {@code villagerId} away (Andy, 2026-12-03): the talk ends now. Its screen on them shuts (a
	 * question's as unanswered: the server knows it was no walking off), the camera goes back, and the last thing they said
	 * hangs in view a second ({@link TalkBreak}).
	 */
	static void broken(Minecraft minecraft, int villagerId) {
		Screen screen = minecraft.gui.screen();
		Entity on = screen == null ? null : villagerOf(screen);
		boolean theirs = on != null && on.getId() == villagerId || aside(screen) && running && villager == villagerId;
		boolean ours = running && villager == villagerId;
		if (!theirs && !ours) {
			return;
		}
		Component last = ours ? theirLast : null;
		if (ours) {
			// (it hangs in view as TalkBreak has it, not again over their head)
			theirLast = null;
			lastShown = null;
		}
		if (theirs && screen instanceof TalkScreen box && AskHails.cutJustNow(villagerId)) {
			// (Andy 2026-12-10: cut from outside, they come back to it: its question is kept, not answered as left)
			box.cutOff();
		} else if (theirs) {
			screen.onClose();
		}
		if (ours) {
			stop(minecraft);
		}
		if (last != null) {
			TalkBreak.linger(villagerId, last);
		}
	}

	/**
	 * The player shut the talk menu or talk box themselves (Esc): the talk ends now, camera and all. Andy (2026-12-09): "Esc or
	 * Leave always ends the talk at once and gives the camera back; no wait with no way out" (it used to wait out their reply).
	 */
	public static void left() {
		leaving = true;
		if (running) {
			stop(Minecraft.getInstance());
		}
	}

	/**
	 * Esc pressed with no screen up ({@code TalkEscapeMixin}): during a talk (their reply playing out after the menu shut,
	 * their last word) it ends the talk at once rather than pausing. False when there's no talk on.
	 */
	public static boolean escape() {
		Minecraft minecraft = Minecraft.getInstance();
		if (!running || minecraft.gui.screen() != null) {
			return false;
		}
		leaving = true;
		if (hailCut) {
			// (Andy 2026-12-31: Esc lets a hail go, its moment on camera and all)
			com.jaymoskingdoms.PowersCompat.letGoOfHail(villager);
		}
		stop(minecraft);
		return true;
	}

	/** What the villager last said in the box, if it's theirs and the talk is on (the wheel's reply answers it): else null. */
	public static @Nullable Component lastLine(int villagerId) {
		return running && villagerId == villager && !lineMine ? LINE.text() : null;
	}

	/** Whether {@code entity} isn't drawn now: the player, while the villager is speaking to them over their shoulder. */
	public static boolean hidesPlayer(Entity entity) {
		// (Andy's pick p2: faded out while they speak over your shoulder; p1: drawn while you pick, your face in the shot)
		return running && entity == Minecraft.getInstance().player && (beat != null ? beat == Beat.THEIRS && framing != null && framing.overYou
			&& framing != Framing.SIDE_ON : speaker != Speaker.PLAYER);
	}

	/**
	 * {@code entityId} says {@code text}: if it's the villager being talked to, it goes in the box (true) instead of over
	 * their head. The same words again leave the box as it is.
	 */
	public static boolean said(int entityId, Component text) {
		if (!running || hailCut || entityId != villager) {
			return false;
		}
		theirLast = text;
		String full = text.getString();
		String last = QUEUE.isEmpty() ? (lineMine ? null : lineFull) : QUEUE.peekLast().full();
		if (full.equals(last)) {
			return true;
		}
		java.util.List<Component> parts = split(text);
		for (int k = 0; k < parts.size(); k++) {
			Part part = new Part(parts.get(k), full, parts.size() - 1 - k);
			if (k == 0 && !LINE.waiting()) {
				showPart(part);
			} else {
				QUEUE.add(part); // the line up now is still to be read: this one waits for its click
			}
		}
		return true;
	}

	/**
	 * {@code text} as the box shows it: whole, or (longer than {@link #SPLIT_OVER} letters) in paragraphs of about {@link
	 * #PARAGRAPH}, split at sentence ends (Andy's pick l1), each in the line's own style.
	 */
	static java.util.List<Component> split(Component text) {
		java.util.List<String> paragraphs = paragraphs(text.getString());
		if (paragraphs.size() <= 1) {
			return java.util.List.of(text);
		}
		java.util.List<Component> styled = styled(text, paragraphs);
		if (styled != null) {
			return styled;
		}
		java.util.List<Component> out = new java.util.ArrayList<>(paragraphs.size());
		net.minecraft.network.chat.Style style = text.getStyle();
		if (style.isEmpty() && !text.getSiblings().isEmpty()) {
			style = text.getSiblings().getFirst().getStyle();
		}
		for (String p : paragraphs) {
			out.add(Component.literal(p).withStyle(style));
		}
		return out;
	}

	/**
	 * {@code paragraphs} of {@code text}, each letter keeping the style it had there (Dege, 2026-12-12: a long illager line
	 * came out in plain letters, the words not yet known out of their glyphs, {@code IllagerWords}); null if the paragraphs
	 * can't be matched back to the line letter for letter (then the line's own style is used, as ever).
	 */
	static java.util.@Nullable List<Component> styled(Component text, java.util.List<String> paragraphs) {
		StringBuilder letters = new StringBuilder();
		java.util.List<net.minecraft.network.chat.Style> styles = new java.util.ArrayList<>();
		text.visit((style, piece) -> {
			for (int i = 0; i < piece.length(); i++) {
				letters.append(piece.charAt(i));
				styles.add(style);
			}
			return java.util.Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		java.util.List<Component> out = new java.util.ArrayList<>(paragraphs.size());
		int at = 0;
		for (String p : paragraphs) {
			while (at < letters.length() && Character.isWhitespace(letters.charAt(at))) {
				at++;
			}
			net.minecraft.network.chat.MutableComponent part = Component.empty();
			StringBuilder run = new StringBuilder();
			net.minecraft.network.chat.Style runStyle = null;
			for (int i = 0; i < p.length(); i++) {
				char c = p.charAt(i);
				if (at >= letters.length()) {
					return null;
				}
				net.minecraft.network.chat.Style style = styles.get(at);
				if (Character.isWhitespace(c)) {
					if (!Character.isWhitespace(letters.charAt(at))) {
						return null;
					}
					while (at < letters.length() && Character.isWhitespace(letters.charAt(at))) {
						at++;
					}
				} else if (letters.charAt(at) == c) {
					at++;
				} else {
					return null;
				}
				if (runStyle != null && !style.equals(runStyle)) {
					part.append(Component.literal(run.toString()).withStyle(runStyle));
					run.setLength(0);
				}
				runStyle = style;
				run.append(c);
			}
			if (runStyle != null) {
				part.append(Component.literal(run.toString()).withStyle(runStyle));
			}
			out.add(part);
		}
		return out;
	}

	/**
	 * {@code said} in paragraphs: sentences (ending in . ! ? or an ellipsis, with any closing quote) gathered while they
	 * fit in {@link #PARAGRAPH} letters; a sentence longer than that stands alone. One paragraph when it's {@link
	 * #SPLIT_OVER} letters or fewer.
	 */
	public static java.util.List<String> paragraphs(String said) {
		String text = said.strip();
		if (text.length() <= SPLIT_OVER) {
			return java.util.List.of(said);
		}
		java.util.List<String> sentences = new java.util.ArrayList<>();
		int from = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c != '.' && c != '!' && c != '?' && c != '\u2026') {
				continue;
			}
			int end = i + 1;
			while (end < text.length() && ".!?\u2026\"'\u201D\u2019)".indexOf(text.charAt(end)) >= 0) {
				end++;
			}
			if (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
				i = end - 1; // (inside a word: 3.5, e.g.)
				continue;
			}
			sentences.add(text.substring(from, end).strip());
			from = end;
			i = end - 1;
		}
		if (from < text.length() && !text.substring(from).isBlank()) {
			sentences.add(text.substring(from).strip());
		}
		java.util.List<String> out = new java.util.ArrayList<>();
		StringBuilder now = new StringBuilder();
		for (String s : sentences) {
			if (now.length() > 0 && now.length() + 1 + s.length() > PARAGRAPH) {
				out.add(now.toString());
				now.setLength(0);
			}
			if (now.length() > 0) {
				now.append(' ');
			}
			now.append(s);
		}
		if (now.length() > 0) {
			out.add(now.toString());
		}
		return out.isEmpty() ? java.util.List.of(said) : out;
	}

	/**
	 * {@code entityId} says each of {@code lines} in turn ({@link TalkNet.Ask#more}): the first goes in the box, the rest wait
	 * behind it, each up once the one before is clicked on, with no "Go on." between (Andy, 2026-12-08). Lines already up or
	 * waiting (as the hail brought them in) aren't said twice. False when it isn't the one being talked to.
	 */
	public static boolean saidAll(int entityId, java.util.List<Component> lines) {
		if (!running || hailCut || entityId != villager) {
			return false;
		}
		int from = 0;
		String up = lineMine ? null : lineFull;
		for (int k = 0; k < lines.size(); k++) {
			String said = lines.get(k).getString();
			if (said.equals(up) || QUEUE.stream().anyMatch(c -> c.full().equals(said))) {
				from = k + 1;
			}
		}
		for (int k = from; k < lines.size(); k++) {
			said(entityId, lines.get(k));
		}
		return true;
	}

	/**
	 * A click with the talk on: the box's line all out at once while it types, else acknowledged (and the next line that was
	 * waiting comes up). False when no line wants a click, so the click goes on to whatever it was for.
	 */
	public static boolean click() {
		if (running && hailCut) {
			// (a hail's moment on camera: a click is back to play, once their answer has been up a moment; a click before
			// that, maybe the one that picked the hail's answer twice over, does nothing)
			if (speaker == Speaker.VILLAGER && ticks - hailTheirsAt >= HAIL_CLICK_AFTER) {
				stop(Minecraft.getInstance(), false);
			}
			return true;
		}
		if (running && cutUp()) {
			// (Andy's pick l2) Cut in or Leave, picked on their little wheel; a click anywhere else goes on to the next paragraph.
			// (Andy 2026-12-25) Only a slice the pointer has rested on, the wheel up a moment: a click to read on, the head
			// turned that way by chance, never leaves the talk.
			int at = cutAt();
			long now = net.minecraft.util.Util.getMillis();
			if (at != cutAimed || now - cutAimedAt < CUT_AIM_MS || now - cutOpenedAt < CUT_OPEN_GUARD_MS) {
				at = TreeWheel.NONE;
			}
			if (at == 0) {
				cutIn();
				return true;
			}
			if (at == 1) {
				leaveEarly();
				return true;
			}
		}
		if (!running || !LINE.click()) {
			return false;
		}
		if (LINE.acked()) {
			ackedAt = ticks;
			if (lineMine && openTrade != null) {
				Runnable open = openTrade;
				openTrade = null;
				open.run();
				return true;
			}
			Part next = QUEUE.poll();
			if (next != null) {
				showPart(next);
				if (pending != null) {
					speaker = pending;
					pending = null;
				} else if (speaker == Speaker.PLAYER) {
					speaker = Speaker.VILLAGER;
				}
			}
		}
		return true;
	}

	/** Whether a line in the box wants a click now (typing, or out and not yet acknowledged). */
	public static boolean awaitingClick() {
		return running && LINE.waiting();
	}

	/** Whether the talk camera is running on {@code entityId}. */
	public static boolean with(int entityId) {
		return running && villager == entityId;
	}

	/** Whether a talk's words are on screen: the talk camera is running, and not only for a hail (whose words stay in their bubble). */
	static boolean subtitled() {
		return running && !hailCut;
	}

	/** Whether the talk camera is running. */
	public static boolean on() {
		return running;
	}

	/**
	 * Whether a click now is the talk's (Andy, 2026-11-30: "you also should not be able to strike until the window is
	 * closed"): all through it, between lines and while the wheel is on its way back too, and a moment after its last line.
	 */
	public static boolean holdsClicks() {
		return Minecraft.getInstance().gui.screen() == null && (running || ticks - ackedAt < SETTLE);
	}

	/** The mouse moved with no screen up: your head turns by it, the body held on them ({@link #face}). */
	public static void look(double yaw, double pitch) {
		wantYaw = Mth.clamp(wantYaw + (float) yaw, -HEAD_YAW, HEAD_YAW);
		wantPitch = Mth.clamp(wantPitch + (float) pitch, -HEAD_PITCH, HEAD_PITCH);
	}

	/**
	 * Andy (2026-11-30): "your character should also be locked in a certain degree angle facing who you are talking to, and
	 * the mouse can move your head". Your body is turned to them, and your head too, off by where the cursor is on the
	 * screen (its middle: straight at them; right is right, down is down), or by the mouse with no screen up.
	 */
	private static void face(Minecraft minecraft, LocalPlayer self, Entity them) {
		Vec3 to = them.getEyePosition().subtract(self.getEyePosition());
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		if (self.isPassenger() || flat < 1.0E-3) {
			return;
		}
		if (minecraft.gui.screen() != null) {
			int wide = Math.max(1, minecraft.getWindow().getScreenWidth()), high = Math.max(1, minecraft.getWindow().getScreenHeight());
			wantYaw = Mth.clamp((float) (minecraft.mouseHandler.xpos() / wide * 2.0 - 1.0), -1.0F, 1.0F) * HEAD_YAW;
			wantPitch = Mth.clamp((float) (minecraft.mouseHandler.ypos() / high * 2.0 - 1.0), -1.0F, 1.0F) * HEAD_PITCH;
		}
		headYaw += (wantYaw - headYaw) * HEAD_EASE;
		headPitch += (wantPitch - headPitch) * HEAD_EASE;
		float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = (float) -Math.toDegrees(Math.atan2(to.y, flat));
		// (the near way round, so nothing spins)
		float head = self.getYRot() + Mth.wrapDegrees(yaw + headYaw - self.getYRot());
		self.setYRot(head);
		self.setXRot(Mth.clamp(pitch + headPitch, -90.0F, 90.0F));
		self.setYHeadRot(head);
		self.yBodyRot += Mth.wrapDegrees(yaw - self.yBodyRot);
	}

	/** The player picked a line on the wheel ({@link TalkWheel}): it's what they say, in the box under their name. */
	public static void mine(Component text) {
		if (running) {
			show(text, true);
			LocalPlayer self = Minecraft.getInstance().player;
			if (self != null) {
				// (Andy's pick b1) your own hands with your words too
				String low = text.getString().strip().toLowerCase(java.util.Locale.ROOT);
				TalkPose.play(self, low.endsWith("?") ? com.jaymoskingdoms.Chats.Emote.LIFT : low.startsWith("yes") || low.startsWith("aye")
					? com.jaymoskingdoms.Chats.Emote.NOD : tone(low), true);
			}
		}
	}

	private static void show(Component text, boolean own) {
		lineMine = own;
		if (own) {
			lineFull = null;
			lineLeft = 0;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Entity them = own || minecraft.level == null ? null : minecraft.level.getEntity(villager);
		// (their murmur under their words, and their head with them: Andy's picks d1, d3)
		LINE.voice(them);
		// (Andy's picks t1, t3) a subtitle: the speaker's name in colour, then the words, three rows at a time
		Entity speaking = own ? minecraft.player : them;
		Component lead = speaking == null ? null : Component.empty().withColor(NAME_COLOR & 0xFFFFFF).append(IntroNames.hide(speaking.getDisplayName())).append(": ");
		LINE.set(text, minecraft.font, subWrap(minecraft.getWindow().getGuiScaledWidth(), TalkSettings.scale()), lead, SUB_ROWS);
		if (them != null) {
			headFor(them, text.getString());
		}
	}

	/**
	 * (Andy's pick d3) {@code them}'s head as they say {@code words}: a nod for a yes, the head lifted on a question, the
	 * eyes down on a "...". Anything else, the gestures the server sends.
	 */
	static void headFor(Entity them, String words) {
		String low = words.strip().toLowerCase(java.util.Locale.ROOT);
		com.jaymoskingdoms.Chats.Emote emote = null;
		if (low.contains("...") || low.contains("\u2026")) {
			emote = com.jaymoskingdoms.Chats.Emote.LOOK_DOWN;
		} else if (low.endsWith("?")) {
			emote = com.jaymoskingdoms.Chats.Emote.LIFT;
		} else if (low.startsWith("yes") || low.startsWith("aye") || low.startsWith("agreed") || low.startsWith("of course") || low.startsWith("done")
			|| low.startsWith("very well") || low.startsWith("good") || low.startsWith("right") || low.startsWith("that's right") || low.startsWith("true")) {
			emote = com.jaymoskingdoms.Chats.Emote.NOD;
		}
		if (emote != null) {
			TalkPose.play(them, emote, true);
		} else {
			// (Andy's pick b1) else their hands with the words, by the line's tone, unless the server's gesture is on already
			TalkPose.play(them, tone(low), false);
		}
	}

	/**
	 * (Andy's pick b1, 2026-12-17) How a line is said with the hands, by its tone: a plea, a no waved off, a laugh, a point
	 * at something, unsure, else hands moving with the words.
	 */
	static com.jaymoskingdoms.Chats.Emote tone(String low) {
		if (low.startsWith("no") && (low.length() == 2 || !Character.isLetter(low.charAt(2))) || low.startsWith("never") || low.startsWith("nay")
			|| low.startsWith("don't") || low.startsWith("not ")) {
			return com.jaymoskingdoms.Chats.Emote.SHAKE;
		}
		if (low.contains("please") || low.contains("i beg") || low.contains("help me") || low.contains("could you") || low.contains("would you")
			|| low.contains("i need")) {
			return com.jaymoskingdoms.Chats.Emote.PLEAD;
		}
		if (low.contains("haha") || low.contains("ha!") || low.contains("heh")) {
			return com.jaymoskingdoms.Chats.Emote.LAUGH;
		}
		if (low.contains("over there") || low.contains("that way") || low.contains("yonder") || low.contains("look at") || low.contains("you!")) {
			return com.jaymoskingdoms.Chats.Emote.POINT;
		}
		if (low.startsWith("well") || low.startsWith("um") || low.startsWith("er") && low.length() > 2 && !Character.isLetter(low.charAt(2))
			|| low.contains("i suppose") || low.contains("i guess") || low.contains("not sure")) {
			return com.jaymoskingdoms.Chats.Emote.RUB_HEAD;
		}
		return com.jaymoskingdoms.Chats.Emote.GESTURE;
	}

	/**
	 * (Andy's pick b2) How the one listening takes a line: a nod for thanks, sorry or agreement, the eyes down at bad news,
	 * a hand to the chin at a question, the head up at a shout; null mostly (they just listen).
	 */
	static com.jaymoskingdoms.Chats.@Nullable Emote listening(String low) {
		if (BAD_NEWS.matcher(low).find()) {
			return com.jaymoskingdoms.Chats.Emote.LOOK_DOWN;
		}
		if (LYING.matcher(low).find()) {
			// (Andy's pick b2: a look away when lied to; the words are all the client has to go on)
			return com.jaymoskingdoms.Chats.Emote.LOOK_AROUND;
		}
		if (AGREED.matcher(low).find()) {
			return com.jaymoskingdoms.Chats.Emote.NOD;
		}
		if (low.endsWith("?")) {
			return com.jaymoskingdoms.Chats.Emote.CHIN;
		}
		if (low.endsWith("!")) {
			return com.jaymoskingdoms.Chats.Emote.LIFT;
		}
		return java.util.concurrent.ThreadLocalRandom.current().nextFloat() < 0.4F ? com.jaymoskingdoms.Chats.Emote.NOD : null;
	}

	/** Whole words for {@link #listening}: bad news, a lie, thanks or agreement ("raid" not in "afraid", "lie" not in "believe"). */
	private static final java.util.regex.Pattern BAD_NEWS = java.util.regex.Pattern.compile(
		"\\b(dead|died|dies|killed|lost|missing|sick|burn(ed|t|ing)?|raid(s|ed|ers)?|war|sorry for)\\b"),
		LYING = java.util.regex.Pattern.compile("\\b(lie|lies|lying|liar|swear it|trust me)\\b"),
		AGREED = java.util.regex.Pattern.compile("\\b(thanks?|thank you|sorry|of course)\\b|^(yes|aye)\\b");

	/** (Andy's pick b2) The one listening reacts a moment into the other's line, now and then. */
	private static void listenerLater() {
		reactAt = java.util.concurrent.ThreadLocalRandom.current().nextFloat() < LISTEN_CHANCE
			? ticks + LISTEN_AFTER + java.util.concurrent.ThreadLocalRandom.current().nextInt(LISTEN_AFTER) : 0;
	}

	/** The listener's reaction, when it's due: you while they speak, them while you do. */
	private static void react(Minecraft minecraft) {
		if (reactAt <= 0 || ticks < reactAt || minecraft.level == null || minecraft.player == null) {
			return;
		}
		reactAt = 0;
		Entity them = minecraft.level.getEntity(villager);
		Entity listener = beat == Beat.MINE ? them : beat == Beat.THEIRS ? minecraft.player : null;
		Component words = LINE.text();
		if (listener == null || words == null || TalkPose.busy(listener)) {
			return;
		}
		com.jaymoskingdoms.Chats.Emote emote = listening(words.getString().strip().toLowerCase(java.util.Locale.ROOT));
		if (emote != null) {
			TalkPose.play(listener, emote, false);
		}
	}

	private static void showPart(Part part) {
		boolean was = cutUp();
		show(part.text(), false);
		lineFull = part.full();
		lineLeft = part.left();
		lastShown = part.text();
		if (!was && cutUp()) {
			cutOpenedAt = net.minecraft.util.Util.getMillis();
		}
	}

	/** Whether the Cut in / Leave wheel is up: a paragraph of theirs in the box with more of the same speech to come. */
	public static boolean cutUp() {
		return running && !lineMine && lineLeft > 0 && LINE.text() != null && !QUEUE.isEmpty();
	}

	/** The Cut in / Leave wheel's middle (GUI pixels): right of the box, half way down. */
	private static int cutX(int width) {
		return width - CUT_EDGE - CUT_RADIUS;
	}

	private static int cutY(int height) {
		return height / 2;
	}

	/**
	 * Where the pointer is on the screen (GUI pixels): the mouse with a screen up; with none, where the mouse has turned
	 * your head ({@link #look}), its middle straight at them.
	 */
	private static int[] pointer() {
		Minecraft minecraft = Minecraft.getInstance();
		int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
		if (minecraft.gui.screen() != null) {
			double sx = minecraft.mouseHandler.xpos() * w / Math.max(1, minecraft.getWindow().getScreenWidth());
			double sy = minecraft.mouseHandler.ypos() * h / Math.max(1, minecraft.getWindow().getScreenHeight());
			return new int[] { (int) sx, (int) sy };
		}
		return new int[] { Math.round(w / 2.0F + wantYaw / HEAD_YAW * w / 2.0F), Math.round(h / 2.0F + wantPitch / HEAD_PITCH * h / 2.0F) };
	}

	/** The slice of the Cut in / Leave wheel under the pointer: 0 Cut in, 1 Leave, else {@link TreeWheel#NONE}. */
	private static int cutAt() {
		Minecraft minecraft = Minecraft.getInstance();
		int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
		int[] at = pointer();
		return TreeWheel.sliceAt(at[0] - cutX(w), at[1] - cutY(h), CUT_RADIUS, 2, false);
	}

	/**
	 * (Andy's pick l2) Cut in: the rest of what they were saying is dropped, the answers come up now; the server hears of it
	 * (a proud or hotheaded one minds, {@link com.jaymoskingdoms.BubbleTalk}).
	 */
	private static void cutIn() {
		cutPickedAt = net.minecraft.util.Util.getMillis();
		LINE.skip();
		ackedAt = ticks;
		QUEUE.clear();
		lineLeft = 0;
		sendCut(false);
	}

	/** (Andy's pick l2) Leave before they're done: the talk ends now, as by Esc; the server hears they were cut off. */
	private static void leaveEarly() {
		Minecraft minecraft = Minecraft.getInstance();
		sendCut(true);
		Screen screen = minecraft.gui.screen();
		if (screen != null) {
			screen.onClose();
		}
		left();
	}

	private static void sendCut(boolean left) {
		if (villager >= 0 && Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(com.jaymoskingdoms.BubbleTalk.CutIn.TYPE)) {
			ClientPlayNetworking.send(new com.jaymoskingdoms.BubbleTalk.CutIn(villager, left));
		}
	}

	/** Draws the Cut in / Leave wheel, and with no screen up a dot where your look points. */
	private static void cutWheel(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		int cx = cutX(w), cy = cutY(h);
		int at = cutAt();
		long now = net.minecraft.util.Util.getMillis();
		if (at != cutAimed) {
			cutAimed = at;
			cutAimedAt = now;
		}
		java.util.List<Component> names = java.util.List.of(Component.translatable("gui.jaymoskingdoms.talk.cut_in"),
			Component.translatable("gui.jaymoskingdoms.talk.leave"));
		boolean pressed = now - cutPickedAt < TreeWheel.PICK_MS;
		TreeWheel.slices(graphics, minecraft.font, cx, cy, CUT_RADIUS, names, new int[] { TreeWheel.REPLY, TreeWheel.LEAVE }, null, at,
			cutOpenedAt, pressed, pressed ? cutPickedAt : 0L);
		if (minecraft.gui.screen() == null) {
			int[] p = pointer();
			graphics.fill(p[0] - 1, p[1] - 1, p[0] + 2, p[1] + 2, 0xC0FFFFFF);
		}
	}

	/**
	 * Whether the answers may show: no talk on, or the box's line is out and acknowledged with nothing waiting behind it
	 * (or nothing said a moment after opening).
	 */
	public static boolean answersUp() {
		if (!running) {
			return true;
		}
		if (LINE.waiting() || !QUEUE.isEmpty()) {
			return false;
		}
		if (LINE.text() == null) {
			return ticks - startedAt >= OPEN_WAIT && speaker != Speaker.PLAYER;
		}
		if (lineMine) {
			// your own line, acknowledged: the villager's answer replaces it; should none come, the answers come back after a while
			return ticks >= ackedAt + PLAYER_HOLD;
		}
		return true;
	}

	/**
	 * (Andy's pick b3, 2026-12-17) You answered {@code entityId}'s hail (an answer to their question, or your words back to
	 * what they said, on the hail wheel): the camera cuts to you for your words and to them for their answer, then back to
	 * play. Their words stay over their head as a hail's do (no box, nothing to click). Not when a talk is on already.
	 */
	public static void hailed(int entityId) {
		Minecraft minecraft = Minecraft.getInstance();
		if (running || minecraft.level == null || minecraft.player == null || minecraft.gui.screen() != null) {
			return;
		}
		Entity them = minecraft.level.getEntity(entityId);
		if (them == null || !them.isAlive() || them.distanceTo(minecraft.player) > 8.0F) {
			return;
		}
		freshCamera();
		running = true;
		hailCut = true;
		villager = entityId;
		viewBefore = minecraft.options.getCameraType();
		speaker = Speaker.PLAYER;
		pending = null;
		holdUntil = 0;
		LINE.clear();
		QUEUE.clear();
		startedAt = ticks;
		hailTheirsAt = ticks + HAIL_MINE;
		hailUntil = hailTheirsAt + HAIL_THEIRS;
		hailFrom = minecraft.player.position();
		wantYaw = wantPitch = headYaw = headPitch = 0.0F;
		listenerLater();
	}

	/** A hail's cut, a tick on: to their answer after your words, and over when it's said, or when you move off, are struck or open a screen. */
	private static void hailTick(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		Entity them = minecraft.level == null ? null : minecraft.level.getEntity(villager);
		boolean moved = self != null && hailFrom != null && self.position().subtract(hailFrom).horizontalDistance() > HAIL_STEP_OFF;
		if (self == null || them == null || !them.isAlive() || moved || self.hurtTime > 0 || minecraft.gui.screen() != null || ticks >= hailUntil) {
			stop(minecraft, false);
			return;
		}
		if (speaker == Speaker.PLAYER && ticks >= hailTheirsAt) {
			speaker = Speaker.VILLAGER;
		}
		react(minecraft);
		minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		face(minecraft, self, them);
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		barsO = bars;
		LINE.tick();
		if (running && hailCut) {
			hailTick(minecraft);
		} else {
			if (running && minecraft.level != null && ticks % 20 == 0 && answersUp() && !LINE.waiting()) {
				// (d3) waiting on your answer, they breathe
				Entity waiting = minecraft.level.getEntity(villager);
				if (waiting != null && !TalkPose.busy(waiting)) {
					TalkPose.play(waiting, com.jaymoskingdoms.Chats.Emote.BREATHE, false);
				}
			}
			boolean yoursUp = lineMine && LINE.waiting();
			if (pending != null && ticks >= holdUntil && !yoursUp) {
				speaker = pending;
				pending = null;
			}
			LocalPlayer self = minecraft.player;
			Screen screen = minecraft.gui.screen();
			// (an illager's talk screen too: it is laid out as MCA's and gets the same camera, IllagerTalkScreen; and one of our
			// talk screens opened by itself, TalkScreen, not one set aside from MCA's talk on the same person)
			// (Andy's pick b3, 2026-12-17) and sitting at a table with a companion, TableTalkScreen
			boolean talking = self != null && minecraft.level != null && (screen instanceof InteractScreen || screen instanceof IllagerTalkScreen
				|| screen instanceof TableTalkScreen || screen instanceof TalkScreen && !(running && mca && aside(screen)));
			if (talking && !running) {
				Entity v = villagerOf(screen);
				if (v != null) {
					start(minecraft, v.getId());
				}
			}
			if (talking) {
				replying = false;
				again = false;
				leaving = false;
				mca = screen instanceof InteractScreen;
				if (aside) {
					// (back from Family Tree: the talk goes on; the server is told so)
					aside = false;
					if (ClientPlayNetworking.canSend(DialogueCue.Again.TYPE)) {
						ClientPlayNetworking.send(new DialogueCue.Again(villager));
					}
				}
			} else if (running && mca && !leaving && aside(screen)) {
				// Family Tree, or one of our talk screens on them: the talk waits for it
				if (!aside) {
					aside = true;
					replying = false;
					again = false;
					if (ClientPlayNetworking.canSend(DialogueCue.Aside.TYPE)) {
						ClientPlayNetworking.send(new DialogueCue.Aside(villager));
					}
				}
			} else if (running && !replying && !again && screen == null && self != null && minecraft.level != null
				&& (mca && !leaving || ticks - lastCue <= REPLY_WINDOW)) {
				// the menu shut after a pick (or, Andy 2026-11-27, any talk action, or a screen set aside): their reply is still
				// to come, and then the talk goes on
				replying = true;
				replyFrom = ticks;
				aside = false;
			}
			if (replying && pending == null && speaker == Speaker.PLAYER && ticks >= holdUntil && !yoursUp) {
				// (nothing more came from the server: it's their turn all the same)
				speaker = Speaker.VILLAGER;
			}
			if (running && replying && mca && !leaving && replied(minecraft)) {
				// (Andy 2026-11-27) said and read: back to the wheel, unless the server says the talk is over
				replying = false;
				again = true;
				againFrom = ticks;
				if (ClientPlayNetworking.canSend(DialogueCue.Again.TYPE)) {
					ClientPlayNetworking.send(new DialogueCue.Again(villager));
				} else {
					stop(minecraft);
				}
			}
			boolean waiting = (replying || again) && screen == null;
			if (running && (!(talking || waiting || aside && aside(screen)) || self == null || minecraft.level == null
				|| replying && replied(minecraft) || again && ticks - againFrom > AGAIN_WAIT)) {
				stop(minecraft);
			}
			if (running) {
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				Entity them = minecraft.level.getEntity(villager);
				if (them != null) {
					face(minecraft, self, them);
				}
			}
			if (running) {
				react(minecraft);
				TalkRest.tick(minecraft, villager, answersUp());
			}
		}
		bars += ((running ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!running && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	/**
	 * The reply has been said and read: their line in the box, all out and acknowledged with nothing waiting behind it (or,
	 * when no reply ever came, the longest wait).
	 */
	private static boolean replied(Minecraft minecraft) {
		Entity them = minecraft.level == null ? null : minecraft.level.getEntity(villager);
		if (them == null || !them.isAlive()) {
			return true;
		}
		if (LINE.waiting() || !QUEUE.isEmpty()) {
			return false;
		}
		int shot = Math.max(replyFrom, holdUntil);
		if (ticks < shot + REPLY_MIN) {
			return false;
		}
		return LINE.text() != null && !lineMine || ticks >= shot + NO_REPLY;
	}

	/** Whether {@code screen} is one that belongs to the talk on now: MCA's Family Tree, or one of our talk screens on them. */
	private static boolean aside(@Nullable Screen screen) {
		return screen instanceof net.conczin.mca.client.gui.FamilyTreeScreen || screen instanceof TalkScreen talk && talk.entityId() == villager;
	}

	@Nullable
	private static Entity villagerOf(Screen screen) {
		if (screen instanceof McaInteractScreenAccessor accessor) {
			return accessor.jaymoskingdoms$villager().asEntity();
		}
		if (screen instanceof IllagerTalkScreen talk && Minecraft.getInstance().level != null) {
			return Minecraft.getInstance().level.getEntity(talk.speaker());
		}
		if (screen instanceof TalkScreen talk && Minecraft.getInstance().level != null) {
			return Minecraft.getInstance().level.getEntity(talk.entityId());
		}
		if (screen instanceof TableTalkScreen table && Minecraft.getInstance().level != null) {
			return Minecraft.getInstance().level.getEntity(table.entityId());
		}
		return null;
	}

	/**
	 * The beats of a talk the camera cuts between (Andy's picks p1 to p3, after his clip of 2026-12-16): their line, said over
	 * your shoulder on their face with you faded out; your pick, from behind them on your face; your line, side-on or from
	 * their side on your face, at random.
	 */
	enum Beat {
		THEIRS(Framing.OVER_YOU_CLOSE, Framing.OVER_YOU_WIDE, Framing.BEHIND_YOU),
		PICK(Framing.OVER_THEM_CLOSE, Framing.OVER_THEM_WIDE, Framing.SIDE_ON),
		MINE(Framing.SIDE_ON, Framing.OVER_THEM_CLOSE, Framing.BEHIND_THEM);

		/** (Andy's pick p4) The framings a beat cuts to: a fresh one each time, never the one just shown. */
		final Framing[] framings;

		Beat(Framing... framings) {
			this.framings = framings;
		}
	}

	/**
	 * One framing: over whose shoulder (or side-on), how far back, out to the kept side and up (blocks, for a body of
	 * {@link #MAN}), and how far its look leans from the face it's on towards the middle of the two of you.
	 */
	enum Framing {
		OVER_YOU_CLOSE(true, 0.9, 0.55, 0.15, 0.0),
		OVER_YOU_WIDE(true, 2.0, 0.9, 0.35, 0.15),
		BEHIND_YOU(true, 1.4, 1.6, 0.1, 0.35),
		OVER_THEM_CLOSE(false, 0.9, 0.55, 0.15, 0.0),
		OVER_THEM_WIDE(false, 2.0, 0.9, 0.35, 0.15),
		BEHIND_THEM(false, 1.4, 1.6, 0.1, 0.35),
		SIDE_ON(true, 0.0, 0.0, 0.0, 0.0);

		/** Over your shoulder (on their face), else over theirs (on yours). */
		final boolean overYou;
		final double back, out, up, lean;

		Framing(boolean overYou, double back, double out, double up, double lean) {
			this.overYou = overYou;
			this.back = back;
			this.out = out;
			this.up = up;
			this.lean = lean;
		}

		/** The framing like this one, nearer in (for a tight spot), or itself. */
		Framing closer() {
			return switch (this) {
				case OVER_YOU_WIDE, BEHIND_YOU -> OVER_YOU_CLOSE;
				case OVER_THEM_WIDE, BEHIND_THEM -> OVER_THEM_CLOSE;
				default -> this;
			};
		}

		/** The three-quarter framing on the same face. */
		Framing threeQuarter() {
			return this == SIDE_ON ? this : this.overYou ? BEHIND_YOU : BEHIND_THEM;
		}
	}

	/** The beat of the talk now: your line, your pick (the answers up), else their line. */
	private static Beat beatNow() {
		if (speaker == Speaker.PLAYER) {
			return Beat.MINE;
		}
		if (!hailCut && !replying && !again && answersUp() && Minecraft.getInstance().gui.screen() != null) {
			return Beat.PICK;
		}
		return Beat.THEIRS;
	}

	/** Where the camera sits and which way it looks this frame, or null when the cutscene isn't running. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		if (!running || minecraft.player == null || minecraft.level == null) {
			return null;
		}
		LocalPlayer self = minecraft.player;
		Entity them = minecraft.level.getEntity(villager);
		if (them == null) {
			return null;
		}
		Vec3 me = self.getEyePosition(partialTicks);
		Vec3 you = them.getEyePosition(partialTicks);
		// the line from the player to the villager, flat, and the player's right hand side of it
		Vec3 axis = new Vec3(you.x - me.x, 0.0, you.z - me.z);
		axis = axis.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : axis.normalize();
		Vec3 side = new Vec3(-axis.z, 0.0, axis.x);
		if (keptSide == 0) {
			// (Andy's pick p7) the side with more room, kept for the whole talk
			double right = room(self, them, me, you, axis, side, Framing.OVER_YOU_CLOSE, 1) + room(self, them, me, you, axis, side, Framing.OVER_THEM_CLOSE, 1);
			double left = room(self, them, me, you, axis, side, Framing.OVER_YOU_CLOSE, -1) + room(self, them, me, you, axis, side, Framing.OVER_THEM_CLOSE, -1);
			keptSide = left > right + 0.05 ? -1 : 1;
		}
		Beat now = beatNow();
		long millis = net.minecraft.util.Util.getMillis();
		if (now != beat || framing == null) {
			// (Andy's picks p5, p6) a hard cut the moment the beat changes, to a framing of that beat's not just shown
			Framing[] set = now.framings;
			Framing pick;
			do {
				pick = set[java.util.concurrent.ThreadLocalRandom.current().nextInt(set.length)];
			} while (pick == framing && set.length > 1);
			beat = now;
			framing = pick;
			fallback = -1;
			cutAt = millis;
			if (now != Beat.PICK) {
				listenerLater();
			}
		}
		// (Andy's pick f3) the framing wanted, else the fallbacks in turn: nearer in, over the other shoulder, the three-quarter
		// shot, side-on, then side-on from the other side; whichever first has room, never in a wall or a body
		Framing want = framing;
		Shot[] tries = {
			new Shot(want, keptSide), new Shot(want.closer(), keptSide), new Shot(want, -keptSide), new Shot(want.threeQuarter(), keptSide),
			new Shot(want.closer(), -keptSide), new Shot(Framing.SIDE_ON, keptSide), new Shot(Framing.SIDE_ON, -keptSide) };
		if (fallback >= 0 && room(self, them, me, you, axis, side, tries[fallback].framing(), tries[fallback].side()) < ROOM_LOST) {
			fallback = -1;
		}
		if (fallback < 0) {
			double best = -1.0;
			for (int i = 0; i < tries.length; i++) {
				double room = room(self, them, me, you, axis, side, tries[i].framing(), tries[i].side());
				if (room >= ROOM_NEEDED) {
					fallback = i;
					break;
				}
				if (room > best) {
					best = room;
					fallback = i;
				}
			}
		}
		Shot shot = tries[fallback];
		Vec3[] placed = place(me, you, axis, side, shot.framing(), shot.side(), self, them);
		Vec3 pos = clipped(self, placed[0], placed[1]);
		Vec3 look = placed[2];
		// (Andy's pick p5) a slow drift in within the shot, a few inches
		double seconds = (millis - cutAt) / 1000.0;
		Vec3 toward = look.subtract(pos);
		double far = toward.length();
		if (far > 1.0E-3) {
			double drift = Math.min(DRIFT, far * 0.15) * (1.0 - Math.exp(-seconds / DRIFT_SECONDS));
			Vec3 moved = pos.add(toward.scale(drift / far));
			pos = clipped(self, pos, moved);
		}
		Vec3 dir = look.subtract(pos);
		if (dir.lengthSqr() < 1.0E-6) {
			dir = Vec3.directionFromRotation(0.0F, self.getYRot());
		} else {
			dir = dir.normalize();
		}
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z));
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] { pos.x, pos.y, pos.z, yaw, pitch };
	}

	/** A framing from one side of the line between you. */
	private record Shot(Framing framing, int side) {
	}

	/**
	 * Where {@code framing} from {@code sideSign}'s side puts the camera: {where it's anchored (the eyes it's over, or the
	 * middle), where it sits, where it looks}. Spaced by the size of the one it's over (Andy's pick f1), and its height met
	 * part way to the other's.
	 */
	private static Vec3[] place(Vec3 me, Vec3 you, Vec3 axis, Vec3 side, Framing framing, int sideSign, Entity self, Entity them) {
		Vec3 mid = me.add(you).scale(0.5);
		if (framing == Framing.SIDE_ON) {
			double k = size((self.getBbHeight() + them.getBbHeight()) * 0.5);
			Vec3 at = mid.add(side.scale(PROFILE_OUT * k * sideSign)).add(0.0, PROFILE_UP * k, 0.0);
			return new Vec3[] { mid, at, mid };
		}
		Vec3 over = framing.overYou ? me : you, on = framing.overYou ? you : me;
		Vec3 away = framing.overYou ? axis : axis.reverse();
		Entity fore = framing.overYou ? self : them;
		double k = size(fore.getBbHeight());
		double y = Mth.lerp(MEET, over.y, on.y) + framing.up * k;
		double out = framing.out * k;
		if (!framing.overYou) {
			// (Andy 2026-12-17) over their shoulder on your face: far enough out that their head isn't in the way (you aren't drawn
			// in the shots over your own shoulder, so those need nothing)
			// (clear of the front of their body, the side nearest your face, where the line to it has come in closest)
			double half = fore.getBbWidth() * 0.5;
			double apart = Math.max(0.3, Math.hypot(on.x - over.x, on.z - over.z) - half);
			double clear = half + HEAD_CLEAR * k;
			out = Math.min(Math.max(out, clear * (framing.back * k + half + apart) / apart), OUT_MOST * k);
		}
		Vec3 at = over.add(away.scale(-framing.back * k)).add(side.scale(out * sideSign));
		at = new Vec3(at.x, y, at.z);
		Vec3 look = on.lerp(mid, framing.lean);
		return new Vec3[] { over, at, look };
	}

	/** How much bigger or smaller than a grown man a body of {@code height} is, for spacing shots. */
	private static double size(double height) {
		return Mth.clamp(height / MAN, 0.6, 2.5);
	}

	/**
	 * The share of {@code framing}'s distance from its anchor that's free (0 to 1): a wall short of it cuts it, and a body
	 * where it would sit leaves it none.
	 */
	private static double room(LocalPlayer self, Entity them, Vec3 me, Vec3 you, Vec3 axis, Vec3 side, Framing framing, int sideSign) {
		Vec3[] placed = place(me, you, axis, side, framing, sideSign, self, them);
		double whole = placed[1].distanceTo(placed[0]);
		if (whole < 1.0E-3) {
			return 1.0;
		}
		Vec3 at = clipped(self, placed[0], placed[1]);
		double room = at.distanceTo(placed[0]) / whole;
		if (room >= ROOM_NEEDED) {
			net.minecraft.world.phys.AABB spot = new net.minecraft.world.phys.AABB(at, at).inflate(0.2);
			boolean hidden = framing.overYou && framing != Framing.SIDE_ON;
			for (Entity e : self.level().getEntities((Entity)null, spot, e -> e instanceof net.minecraft.world.entity.LivingEntity && e.isAlive())) {
				if (e == self && hidden) {
					continue; // (you're faded out from your own shoulder's shots)
				}
				if (e.getBoundingBox().inflate(0.1).contains(at)) {
					return 0.0;
				}
			}
			if (framing != Framing.SIDE_ON && blocked(self, them, at, framing)) {
				return 0.0;
			}
		}
		return room;
	}

	/**
	 * (Andy 2026-12-17) Whether someone's body stands between the camera at {@code at} and the face {@code framing} is on:
	 * the one whose shoulder it's over, or anyone else near. You don't count from your own shoulder's shots (you're faded out).
	 */
	private static boolean blocked(LocalPlayer self, Entity them, Vec3 at, Framing framing) {
		Entity subject = framing.overYou ? them : self;
		Vec3 face = subject.getEyePosition();
		Vec3 to = face.subtract(at);
		double far = to.length();
		if (far < 0.4) {
			return false;
		}
		// (stop short of the face, so the one on it never counts against their own shot)
		Vec3 end = at.add(to.scale((far - 0.3) / far));
		net.minecraft.world.phys.AABB path = new net.minecraft.world.phys.AABB(at, end).inflate(0.5);
		for (Entity e : self.level().getEntities((Entity)null, path, e -> e instanceof net.minecraft.world.entity.LivingEntity && e.isAlive())) {
			if (e == subject || e == self && framing.overYou) {
				continue;
			}
			if (e.getBoundingBox().inflate(0.05).clip(at, end).isPresent()) {
				return true;
			}
		}
		return false;
	}

	/** {@code want}, or short of it where a wall stands between it and {@code from}. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double far = back.length();
		return far > WALL_MARGIN ? from.add(back.scale((far - WALL_MARGIN) / far)) : from;
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown <= 0.0F) {
			return;
		}
		// (till the bars have slid away: nothing of the HUD's shows half under them)
		HudZones.hideFor(100);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR_SHARE * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
		subTop = Integer.MAX_VALUE;
		if (running && LINE.text() != null) {
			box(graphics, delta.getGameTimeDeltaPartialTick(false), bar);
		}
		if (cutUp()) {
			cutWheel(graphics);
		}
	}

	/**
	 * How far up the action bar's line goes so it clears the talk box (GUI pixels; 0 with no box up). The bar's line is drawn
	 * {@link #OVERLAY_Y} up from the bottom, as vanilla has it; the box's height is {@link TypedLine#draw}'s, with the name's
	 * row and the prompt's.
	 */
	private static int overlayLift(int height, float partial) {
		// (the answers are on the right now, Andy's pick t1: the action bar's line clears the subtitle low in the middle)
		if (!running || subTop == Integer.MAX_VALUE) {
			return 0;
		}
		int lineBottom = height - OVERLAY_Y - 4 + Minecraft.getInstance().font.lineHeight;
		return Math.max(0, lineBottom - (subTop - OVERLAY_GAP));
	}


	/**
	 * The speaker's name and words, typed out, as a subtitle low on the left, {@link #SUB_GAP} over the bottom bar, the
	 * prompt in the bar (Andy's pick, 2026-12-27; low in the middle from 2026-12-25; from 2026-12-17 it was a box at the top, before that low on the
	 * left).
	 */
	private static void box(GuiGraphicsExtractor graphics, float partial, int bar) {
		Minecraft minecraft = Minecraft.getInstance();
		int height = graphics.guiHeight();
		int foot = height - bar - SUB_GAP;
		subTop = LINE.drawSubtitle(graphics, minecraft.font, partial, SUB_LEFT, foot, TalkSettings.scale(),
			bar >= minecraft.font.lineHeight ? height - bar / 2 : Integer.MIN_VALUE);
	}
}
