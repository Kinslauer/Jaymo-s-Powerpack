package com.jaymoskingdoms.client;

import com.jaymoskingdoms.LastWords;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.client.hud.HudZones;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Words spoken in the world, floating over the speaker's head and fading (the client half of {@link Speech}; MCA
 * villagers' talk comes here too, through {@code McaVillagerMessageMixin}). Newest line at the bottom, older ones pushed
 * up, a few at most per speaker.
 */
public final class SpeechBubbles {
	/** How long a line stays: a base, plus a little per letter, capped (milliseconds). */
	static final long BASE_MS = 3000, PER_CHAR_MS = 60, MAX_MS = 9000;
	/** The last stretch of it, fading out (milliseconds). */
	static final long FADE_MS = 800;
	/** (0.7.51) The same line from the same speaker within this long shows once (milliseconds). */
	static final long REPEAT_MS = 1500;
	/** Lines kept per speaker; a longer line wraps at this width (font pixels). */
	static final int MAX_LINES = 3, WRAP_WIDTH = 170;
	/** Seen from no farther than this (blocks), as chat reached before. */
	static final double MAX_DISTANCE = 24.0;
	/**
	 * Where a name tag sits over the name tag spot (blocks, as vanilla draws it), and the gap left above it: the bubble's
	 * bottom sits there, so a name tag never runs into the words.
	 */
	static final double NAME_TAG_TOP = 0.5, NAME_TAG_GAP = 0.08;
	/** Text size in the world (blocks per font pixel), as a name tag's. */
	static final float SCALE = 0.025F;
	/**
	 * Andy's clip: words from a villager a block or two away filled the screen and ran off its top. Nearer than this
	 * (blocks) the words shrink with the distance, so they look the size they would from here.
	 */
	static final double FULL_SIZE_FROM = 5.0;
	/** Rows shown per speaker at most (the oldest go first), so a long talk doesn't tower over them. */
	static final int MAX_ROWS = 5;
	/** Background behind the words: black at this opacity (0-255), faded with the words; dark enough to read over sky or snow. */
	static final int BACKGROUND_ALPHA = 0xB0;
	/** (0.7.597) How strongly the words show through a block in the way (of their full opacity). */
	static final float SEE_THROUGH_ALPHA = 0.5F;
	/**
	 * Andy, 2026-12-02: a hail back to you, and anything else said to you alone, gets a solid background (this colour, fully
	 * opaque at full fade) so it reads plainly and is obviously meant for you, not overheard: a chat bubble ({@link #panels}).
	 */
	static final int TO_YOU_BACKGROUND = 0x1B1714;
	/** A startled "!" ({@link #exclaim}): how long it stays, how long it pops in, its size over a line's, and its colour. */
	static final long EXCLAIM_MS = 1800, EXCLAIM_POP_MS = 220;
	static final float EXCLAIM_SCALE = 3.0F;
	static final int EXCLAIM_COLOR = 0xFFD966;
	/**
	 * Andy, 2026-12-02: words to you "last longer than standard chats above heads": this many times as long, and up to
	 * {@link #TO_YOU_MAX_MS}; a question waiting on you ({@link #asked}) stays up while it waits, and goes {@link #SETTLE_MS}
	 * after it's answered or lapses.
	 */
	static final float TO_YOU_LONGER = 2.0F;
	static final long TO_YOU_MAX_MS = 18_000, SETTLE_MS = 2500;
	/**
	 * Words to you stand in a chat bubble (Andy pointed to the Chat Bubbles mod, "they should show like these"): one solid
	 * panel round all their rows with cut corners, a thin lighter rim, and a tail down to the speaker (font pixels).
	 */
	static final int PANEL_PAD_X = 4, PANEL_PAD_Y = 3, TAIL = 4, TAIL_HALF = 4, PANEL_RIM = 0x6A5E52;

	/**
	 * Andy, 2026-12-03: "chats to each other should have the overhead box colored in the same matching random color, so that
	 * interactions are also readable literally". Words said in a talk between people ({@link Speech#chat}) stand in a chat
	 * box of that talk's colour: its rim the colour, its fill a dark shade of it, the words white.
	 */
	static final float TINT_FILL = 0.42F;
	/**
	 * A row's panel ({@link Bubble#panels}): none, the panel of words to you, or of words muttered at you; else the RGB of
	 * the talk's tint.
	 */
	static final int NO_PANEL = -1, TO_YOU_PANEL = -2, MUTTER_PANEL = -3;

	/**
	 * Andy, 2026-12-15: "there were way too many lines from the characters on screen, if they are saying or muttering
	 * something toward you, that is when you should see it, either bold or faint respectively, but always outlined or
	 * colored specifically. like we have with conversations between two npcs now." Over a character's head now show only:
	 * words said to you ({@link Speech#TO_YOU}: bold, in their solid box, its rim in the line's colour), words muttered at
	 * you ({@link Speech#MUTTER}: faint and italic, in a see-through box with a grey rim, no tail), a talk between people
	 * ({@link Speech#CHAT}: its tinted box, as before), and shouts called to whoever hears ({@link Earshot#shout}: as words
	 * to you). Anything else said aloud, or to someone else, shows only as dots ({@link #shows}); a player's words always show.
	 */
	static final float MUTTER_ALPHA = 0.55F;
	/** What a solid panel is drawn with: the words' own type, over a plain white texture. */
	private static final net.minecraft.client.renderer.rendertype.RenderType SOLID_PANEL =
		net.minecraft.client.renderer.rendertype.RenderTypes.text(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", "textures/astronomy/white.png"));
	/** A muttered line's box: its fill (black, this opacity 0-255, times the words' fade) and its rim (RGB). */
	static final int MUTTER_FILL_ALPHA = 0x60, MUTTER_RIM = 0x8A8F98;
	/**
	 * Andy, 2026-12-15 (three lines stacked over one guard in a spar): one line over a head at a time. A new one takes the
	 * last one's place, which fades out over this long (milliseconds).
	 */
	static final long REPLACED_FADE_MS = 250;

	/**
	 * Andy's pick list, 2026-12-06: a villager's speech bubble covered the coordinates. Words that would sit over HUD text
	 * ({@link #overHud}) fade to this much of their opacity, easing there and back over about this long (milliseconds).
	 */
	static final float OVER_HUD_ALPHA = 0.12F;
	static final float OVER_HUD_EASE_MS = 120.0F;
	/** Xaero's minimap and its coordinates line, top-left (gui pixels). Its size isn't read: this fits its default, as HudZones' rail does. */
	static final int MINIMAP_W = 124, MINIMAP_H = HudZones.RAIL_TOP_UNDER_MINIMAP;
	/** How wide the top-left rail under it runs at most, and the top zone's width (gui pixels). */
	static final int RAIL_W = 150, TOP_W = 200;
	/** The vanilla HUD at the bottom: hotbar, hearts and food, armour and air, and the action-bar line (gui pixels from the bottom). */
	static final int BOTTOM_H = HudZones.FOCUS_BOTTOM;
	/** With the F3 screen up: the share of the screen's width its text takes on each side. */
	static final float DEBUG_SIDE = 0.42F;
	static final boolean XAERO_MINIMAP = FabricLoader.getInstance().isModLoaded("xaerominimap");

	/**
	 * A line over someone's head. {@code heard}: you've made it out (said to you, or overheard near enough at some moment
	 * it showed, {@link Earshot}); till then an overheard line shows as {@link #MUFFLED}. {@code read}: it has shown as
	 * words (the one readable bubble, {@link #pickOne}), so once it loses that place it fades out as words, not as dots.
	 */
	private static final class Line {
		final String said;
		final Component text;
		final List<FormattedCharSequence> rows;
		final int color;
		final long shownAt, until;
		/** How long it was to stay when said (ms): it's given this again when it comes up as the one bubble late ({@link #restarted}). */
		final long lasts;
		final boolean toYou;
		final int tint;
		/** Who it's for ({@link Speech#TO_YOU} and the rest); a shout counts as said to you. */
		final int manner;
		/** A shout called to whoever hears it (taken as said to you, {@link #add}), not words said to you yourself. */
		final boolean cried;
		/** How long its last stretch fades (ms): {@link #FADE_MS}, or {@link #REPLACED_FADE_MS} once a new line took its place. */
		final long fade;
		boolean heard;
		boolean read;

		Line(String said, Component text, List<FormattedCharSequence> rows, int color, long shownAt, long until, boolean toYou, int tint, boolean heard) {
			this(said, text, rows, color, shownAt, until, toYou, tint, heard, toYou ? Speech.TO_YOU : tint >= 0 ? Speech.CHAT : Speech.ALOUD, false);
		}

		Line(String said, Component text, List<FormattedCharSequence> rows, int color, long shownAt, long until, boolean toYou, int tint, boolean heard,
			int manner, boolean cried) {
			this.said = said;
			this.text = text;
			this.rows = rows;
			this.color = color;
			this.shownAt = shownAt;
			this.until = until;
			this.lasts = Math.max(0L, until - shownAt);
			this.toYou = toYou || manner == Speech.TO_YOU;
			this.tint = tint;
			this.manner = this.toYou ? Speech.TO_YOU : manner;
			this.cried = cried;
			// (a shout isn't said to you: it still needs earshot, Andy's pick b2)
			this.heard = heard || this.toYou && !cried;
			this.fade = FADE_MS;
		}

		private Line(Line line, long shownAt, long until, long fade) {
			this.said = line.said;
			this.text = line.text;
			this.rows = line.rows;
			this.color = line.color;
			this.shownAt = shownAt;
			this.until = until;
			this.lasts = line.lasts;
			this.toYou = line.toYou;
			this.tint = line.tint;
			this.manner = line.manner;
			this.cried = line.cried;
			this.heard = line.heard;
			this.read = line.read;
			this.fade = fade;
		}

		Line until(long until) {
			return new Line(this, this.shownAt, until, this.fade);
		}

		/** A new line took its place: it fades out over {@link #REPLACED_FADE_MS} from now. */
		Line replaced(long now) {
			return new Line(this, this.shownAt, Math.min(this.until, now + REPLACED_FADE_MS), REPLACED_FADE_MS);
		}

		/** (Andy's pick f4) It comes up as the one readable bubble after waiting as dots: shown from the start, for its whole time. */
		Line restarted(long now) {
			return new Line(this, now, Math.max(this.until, now + this.lasts), FADE_MS);
		}

		/** It showed as words and is going: it fades out as words (a new line took its place, or its time is up). */
		boolean goingRead(long now) {
			return this.read && (this.fade == REPLACED_FADE_MS || this.until - this.fade <= now);
		}

		/** Said to you yourself (not a shout to whoever hears), or muttered at you (Andy's pick k4). */
		boolean forYou() {
			return this.manner == Speech.TO_YOU && !this.cried || this.manner == Speech.MUTTER;
		}

		int panel() {
			return this.toYou ? TO_YOU_PANEL : this.manner == Speech.MUTTER ? MUTTER_PANEL : this.tint >= 0 ? this.tint : NO_PANEL;
		}

		/** The box's rim: a line to you in its own colour (plain white talk keeps the warm brown), a talk's tint, a mutter's grey. */
		int rim() {
			return this.toYou ? (this.color & 0xFFFFFF) == Speech.WHITE ? PANEL_RIM : this.color & 0xFFFFFF : this.manner == Speech.MUTTER ? MUTTER_RIM : this.tint;
		}
	}

	/** (Dege, 2026-12-13) What overheard words look like till you make them out ({@link Earshot}): dots, one row a speaker. */
	static final Component MUFFLED = Component.literal("\u2022 \u2022 \u2022");
	private static final FormattedCharSequence MUFFLED_ROW = MUFFLED.getVisualOrderText();
	/** (Andy's pick k2) A shout's dots end in a "!", so a cry can be told from talk. */
	private static final FormattedCharSequence MUFFLED_SHOUT_ROW = Component.literal("\u2022 \u2022 \u2022 !").getVisualOrderText();

	/**
	 * Andy, 2026-12-18 (a captives' camp with seven lines readable over it at once as he slipped out of a tent): "I'd like 1
	 * text bubble visible and readable on screen from now on, the rest show as dots until you hail to focus, or beg pardon
	 * if it has been too long." His picks (all on the suggestion): whoever you've hailed (the lock-on, {@code
	 * PowersCompat.softLockId}) reads, as far as you can see them ({@link #MAX_DISTANCE}), while you hold them and
	 * {@link #FOCUS_MS} after you let go, until you hail someone else (f1, f2, b2); a talk they're in reads both sides (k1).
	 * With nobody hailed speaking, one line on screen reads ({@link #pickOne}): the newest said to you yourself or muttered
	 * at you (a question waiting on your answer counts, k3, k4), else the one nearest the middle of the screen of those you
	 * could read before (a talk between people, a shout) within earshot (f1, b2). It keeps its place until it fades, unless
	 * the one you've hailed speaks (f3); then the place passes to the next line still up, shown from its start (f4).
	 * Everything else is dots, and Beg pardon asks for it as before (b1). Players' words always read and don't count (k5).
	 */
	static final long FOCUS_MS = Earshot.KNOWN_MS;
	/** Whom you've hailed (entity id, -1 for nobody), till when (ms), and the tint of a talk they're in (k1; NO_TINT for none). */
	private static int focusId = -1;
	private static long focusUntil;
	private static int focusTint = Speech.NO_TINT;
	/** The one readable bubble's line, and whose it is (-1, null for none). */
	private static int slotId = -1;
	private static @Nullable Line slot;
	/**
	 * Entity id → the last line of theirs you saw only as dots, and its colour, for {@link #PARDON_MS}: the hail wheel's
	 * Beg pardon asks them to say it again ({@link #pardon}).
	 */
	private static final Map<Integer, Missed> MISSED = new HashMap<>();
	/** How long a missed line can be asked after (ms), and how long after you ask they say it again (ms). */
	static final long PARDON_MS = 30_000L, REPEAT_AFTER_MS = 700L;
	/** Lines to be said again, to you, once their time comes ({@link #pardon}). */
	private static final List<Repeat> REPEATS = new ArrayList<>();

	private record Missed(Component text, int color, long at) {
	}

	private record Repeat(int entityId, Component text, int color, long at) {
	}

	/** What a speaker shows this frame, taken off the entity for the renderer; each row's panel ({@link Line#panel}). */
	/**
	 * {@code through}: (Andy 2026-12-18, pick g3) the one your hail holds, whose words are drawn whole through the blocks
	 * between you (a grate, a wall), box and all, not as the faint copy everyone else's get.
	 */
	public record Bubble(List<FormattedCharSequence> rows, List<Integer> colors, List<Integer> panels, List<Integer> rims, Vec3 attachment, long exclaimAge,
		float fade, boolean through) {
	}

	private static final Map<Integer, Deque<Line>> SAID = new HashMap<>();
	/** Who has a startled "!" over their head, and since when (ms). */
	private static final Map<Integer, Long> EXCLAIMED = new HashMap<>();
	/** Entity id → the last words this player heard them say, and when (ms): the stranger wheel's Confront quotes it. */
	private static final Map<Integer, Heard> LAST_HEARD = new HashMap<>();
	/** How long (ms) a line is the last thing they said, for Confront (the server keeps it as long: LastWords#KEEP). */
	static final long LAST_HEARD_MS = 5L * 60 * 1000;

	private record Heard(Component text, long at) {
	}

	/**
	 * (Andy's pick b1) Entity id → the last line they said to you yourself, out of a talk, and when (ms): the hail wheel's
	 * Reply answers it for {@link #TO_YOU_REPLY_MS}. And entity id → till when (ms) their lines to you aren't taken up so,
	 * after you replied (their answer to your reply isn't one to reply to again, or the two of you would never stop).
	 */
	private static final Map<Integer, Heard> TO_YOU = new HashMap<>();
	private static final Map<Integer, Long> QUIET = new HashMap<>();
	/** (b1) How long a line to you can be replied to (ms): 30 seconds; and how long after a reply theirs aren't (ms). */
	static final long TO_YOU_REPLY_MS = 30_000L, QUIET_MS = 10_000L;
	/** Each speaker's fade over the HUD ({@link #OVER_HUD_ALPHA}). */
	private static final Map<Integer, HudFade> HUD_FADE = new HashMap<>();

	/** How much of a speaker's words shows while they ease in or out over the HUD, and when that was last worked out (ms). */
	private static final class HudFade {
		float shown;
		long at;

		HudFade(float shown, long at) {
			this.shown = shown;
			this.at = at;
		}
	}

	static final RenderStateDataKey<Bubble> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:speech");

	private SpeechBubbles() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Speech.Said.TYPE, (payload, context) -> add(payload.entityId(), payload.text(), payload.color(), payload.manner(), payload.tint()));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			prune();
			pickOne(client);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			SAID.clear();
			MISSED.clear();
			REPEATS.clear();
			EXCLAIMED.clear();
			LAST_HEARD.clear();
			TO_YOU.clear();
			QUIET.clear();
			HUD_FADE.clear();
			focusId = -1;
			focusTint = Speech.NO_TINT;
			slotId = -1;
			slot = null;
		});
	}

	/** An MCA villager (by UUID) says {@code text}; false when it isn't in sight here (then it goes to chat as before). */
	public static boolean say(UUID speaker, Component text) {
		Minecraft mc = Minecraft.getInstance();
		Entity entity = mc.level != null ? mc.level.getEntity(speaker) : null;
		if (entity == null || mc.player == null || entity.distanceToSqr(mc.player) > MAX_DISTANCE * MAX_DISTANCE) {
			return false;
		}
		add(entity.getId(), text, Speech.WHITE, true);
		// (MCA's villagers' lines come to you alone: Reply answers them, Andy's pick b1; and they're made out wherever you
		// stand, as words to you are)
		toYou(entity.getId(), text);
		Deque<Line> lines = SAID.get(entity.getId());
		if (lines != null && !lines.isEmpty()) {
			lines.getLast().heard = true;
		}
		return true;
	}

	static void add(int entityId, Component text, int color) {
		add(entityId, text, color, false);
	}

	static void add(int entityId, Component text, int color, boolean toYou) {
		add(entityId, text, color, toYou, Speech.NO_TINT);
	}

	static void add(int entityId, Component text, int color, boolean toYou, int tint) {
		add(entityId, text, color, toYou ? Speech.TO_YOU : tint >= 0 ? Speech.CHAT : Speech.ALOUD, tint);
	}

	/** {@code entityId} says {@code text}, for this player as {@code manner} says ({@link Speech#TO_YOU} and the rest). */
	static void add(int entityId, Component text, int color, int manner, int tint) {
		boolean toYou = manner == Speech.TO_YOU;
		// (an illager's line, as far as you know their tongue)
		text = IllagerWords.resolve(text);
		heard(entityId, text);
		// (an illager you are talking with: its words box has it too)
		IllagerTalkScreen.heard(entityId, text);
		// (the villager you're talking with speaks in the talk's box, not over their head)
		if (DialogueCinematic.said(entityId, text)) {
			return;
		}
		// (a bubble reads plain: a line's feeling marks are the talk box's, TalkMarks)
		text = TalkMarks.plain(text);
		long lasts = Math.min(MAX_MS, BASE_MS + PER_CHAR_MS * text.getString().length());
		if (toYou) {
			toYou(entityId, text);
			lasts = Math.min(TO_YOU_MAX_MS, (long)(lasts * TO_YOU_LONGER));
		}
		Minecraft mc = Minecraft.getInstance();
		Entity speaker = mc.level == null ? null : mc.level.getEntity(entityId);
		boolean cried = false;
		if (!toYou && manner != Speech.MUTTER && manner != Speech.CHAT && !(speaker instanceof Player) && Earshot.shout(text.getString())) {
			// (a shout, called to whoever hears it: as words to you)
			manner = Speech.TO_YOU;
			toYou = true;
			cried = true;
		}
		// (said aloud to no one in particular, or to someone else: only ever dots, so Beg pardon can ask, {@link #shows})
		put(entityId, text, color, toYou, lasts, tint, manner, cried);
	}

	/**
	 * (Andy, 2026-12-15) Whether a line {@code speaker} said, for this player as {@code manner}, shows as words: a player's
	 * always do; else only words to you, muttered at you, a talk between people, or a shout. Anything else (said aloud to no
	 * one in particular, or to someone else) only ever shows as dots, near or far, so Beg pardon can still ask for it.
	 */
	static boolean shows(@Nullable Entity speaker, int manner, String said) {
		if (speaker instanceof Player) {
			return true;
		}
		return manner == Speech.TO_YOU || manner == Speech.MUTTER || manner == Speech.CHAT || Earshot.shout(said);
	}

	/**
	 * {@code entityId} said {@code text} in your hearing: the last thing they said, for Confront. Not their answer to being
	 * confronted (Andy, 2026-12-09: it quoted their own words back, and Confront then quoted the quote); the server keeps
	 * it out the same way ({@link LastWords#heard}).
	 */
	private static void heard(int entityId, Component text) {
		if (!LastWords.keyed(text, LastWords.CONFRONT_ANSWER)) {
			LAST_HEARD.put(entityId, new Heard(text, Util.getMillis()));
		}
	}

	/** (b1) {@code entityId} said {@code text} to you, out of a talk with them: Reply can answer it a while. */
	private static void toYou(int entityId, Component text) {
		long now = Util.getMillis();
		Long quiet = QUIET.get(entityId);
		if (quiet != null && quiet > now) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && entityId == mc.player.getId() || DialogueCinematic.with(entityId)) {
			return;
		}
		if (TO_YOU.size() > 256) {
			TO_YOU.values().removeIf(h -> now - h.at() > TO_YOU_REPLY_MS);
		}
		TO_YOU.put(entityId, new Heard(text, now));
	}

	/** (Andy's pick b1) The last line {@code entityId} said to you within {@link #TO_YOU_REPLY_MS}, for Reply to answer; or null. */
	public static @Nullable Component toYou(int entityId) {
		Heard h = TO_YOU.get(entityId);
		return h == null || Util.getMillis() - h.at() > TO_YOU_REPLY_MS ? null : h.text();
	}

	/** A talk with {@code entityId} opened (on their last line to you, as like as not, Andy's pick b3): it's taken up there. */
	static void talkOpened(int entityId) {
		TO_YOU.remove(entityId);
		heardOut(entityId);
	}

	/** You replied to {@code entityId}'s line: it's answered, and their answer back isn't one to reply to again. */
	static void replied(int entityId) {
		TO_YOU.remove(entityId);
		heardOut(entityId);
		QUIET.put(entityId, Util.getMillis() + QUIET_MS);
	}

	/**
	 * You've dealt with {@code entityId}: their words are followed a while ({@link Earshot#know}), nothing of theirs is
	 * missed, and they're the one you've hailed ({@link #focus}).
	 */
	private static void heardOut(int entityId) {
		Earshot.know(entityId);
		MISSED.remove(entityId);
		focus(entityId, Util.getMillis());
	}

	/** (Dege, 2026-12-13) The last line of {@code entityId}'s you saw only as dots, within {@link #PARDON_MS}; or null. */
	static @Nullable Component missed(int entityId) {
		Missed m = MISSED.get(entityId);
		return m == null || Util.getMillis() - m.at() > SpeechSettings.reading(PARDON_MS) ? null : m.text();
	}

	/**
	 * (Dege, 2026-12-13) You beg {@code entityId}'s pardon: "Beg pardon?" over your own head, and a moment later they say
	 * their missed line again, to you, plainly; their words are followed a while after ({@link Earshot#know}).
	 */
	static void pardon(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		Missed m = MISSED.remove(entityId);
		Earshot.know(entityId);
		focus(entityId, Util.getMillis());
		if (mc.player != null) {
			put(mc.player.getId(), Component.translatable("hail.jaymoskingdoms.pardon"), Speech.WHITE, false, BASE_MS, Speech.NO_TINT);
		}
		if (m != null) {
			REPEATS.add(new Repeat(entityId, m.text(), m.color(), Util.getMillis() + REPEAT_AFTER_MS));
		}
	}

	/** The last words heard from {@code entityId} within {@link #LAST_HEARD_MS}, or null. */
	public static @Nullable Component lastHeard(int entityId) {
		Heard h = LAST_HEARD.get(entityId);
		return h == null || Util.getMillis() - h.at() > LAST_HEARD_MS ? null : h.text();
	}

	/** {@code entityId}'s last words have been answered for (Confront): they aren't quoted again. */
	public static void forgetHeard(int entityId) {
		LAST_HEARD.remove(entityId);
	}

	/**
	 * {@code entityId} asks you something ({@link AskHails}): their words stand over their head, to you, for as long as the
	 * question waits. (A talk with them already on has it in its box too, and the bubble is there after.)
	 */
	static void asked(int entityId, Component text, int color) {
		text = IllagerWords.resolve(text);
		heard(entityId, text);
		IllagerTalkScreen.heard(entityId, text);
		DialogueCinematic.said(entityId, text);
		put(entityId, text, color, true, AskHails.WAITS_MS, Speech.NO_TINT);
	}

	/** How long their last words stay over their head after a talk (Andy's pick b5: "a few seconds"; milliseconds). */
	static final long AFTER_TALK_MS = 4000;

	/**
	 * A talk with {@code entityId} ended: {@code words}, the last they said in it, stay over their head as words to you
	 * for {@link #AFTER_TALK_MS} (Andy's pick b5), so the talk and the bubble agree.
	 */
	static void afterTalk(int entityId, Component words) {
		// (what they said before that, in the talk, was on screen: only the last is left over their head)
		Deque<Line> lines = SAID.get(entityId);
		if (lines != null) {
			lines.removeIf(line -> !line.said.equals(words.getString()));
		}
		put(entityId, words, Speech.WHITE, true, AFTER_TALK_MS, Speech.NO_TINT);
	}

	/** {@code entityId}'s words to you are answered (or left): they go shortly. */
	static void settle(int entityId) {
		Deque<Line> lines = SAID.get(entityId);
		if (lines == null) {
			return;
		}
		long by = Util.getMillis() + SETTLE_MS;
		List<Line> kept = new ArrayList<>();
		for (Line line : lines) {
			kept.add(line.toYou && line.until > by ? swapped(line, line.until(by)) : line);
		}
		lines.clear();
		lines.addAll(kept);
	}

	/** {@code copy} stands for {@code old} now: if {@code old} was the one readable bubble, so is {@code copy}. */
	private static Line swapped(Line old, Line copy) {
		if (old == slot) {
			slot = copy;
		}
		return copy;
	}

	private static void put(int entityId, Component text, int color, boolean toYou, long lasts, int tint) {
		put(entityId, text, color, toYou, lasts, tint, toYou ? Speech.TO_YOU : tint >= 0 ? Speech.CHAT : Speech.ALOUD, false);
	}

	private static void put(int entityId, Component text, int color, boolean toYou, long lasts, int tint, int manner, boolean cried) {
		// (the Reading time setting, Andy's accessibility pick i4: every line stays up longer by its share, SpeechSettings)
		lasts = SpeechSettings.reading(lasts);
		// (while you're down, the words come as subtitles too: DownedSubtitles)
		DownedSubtitles.heard(entityId, text, lasts);
		Font font = Minecraft.getInstance().font;
		long now = Util.getMillis();
		Deque<Line> lines = SAID.computeIfAbsent(entityId, id -> new ArrayDeque<>());
		// (0.7.51) the same words twice at once (said to you and overheard, or one line sent to several of us) show once
		// (0.7.597) and words still showing aren't stacked again under themselves: they just stay up longer
		String said = text.getString();
		for (java.util.Iterator<Line> it = lines.iterator(); it.hasNext(); ) {
			Line old = it.next();
			if (old.said.equals(said) && (now - old.shownAt < REPEAT_MS || old.until - FADE_MS > now)) {
				if (now - old.shownAt < REPEAT_MS && (old.toYou || !toYou)) {
					return;
				}
				it.remove();
				Line again = new Line(said, old.text, old.rows, color, old.shownAt, Math.max(old.until, now + lasts), old.toYou || toYou, tint >= 0 ? tint : old.tint,
					old.heard, old.toYou || toYou ? Speech.TO_YOU : old.manner, old.cried && (cried || !toYou));
				again.read = old.read;
				lines.addLast(swapped(old, again));
				return;
			}
		}
		Minecraft mc = Minecraft.getInstance();
		Entity speaker = mc.level == null ? null : mc.level.getEntity(entityId);
		if (!shows(speaker, manner, said) && !focused(entityId, now)) {
			// (only dots: they don't push out words still showing over the same head; Beg pardon can ask for them still)
			for (Line old : lines) {
				if (old.read && old.fade == FADE_MS && old.until - FADE_MS > now) {
					MISSED.put(entityId, new Missed(text, color, now));
					return;
				}
			}
		}
		// (Andy, 2026-12-15) one line at a time: the last one fades out quickly as this one takes its place
		List<Line> kept = new ArrayList<>();
		for (Line old : lines) {
			kept.add(old.until > now + REPLACED_FADE_MS ? swapped(old, old.replaced(now)) : old);
		}
		lines.clear();
		lines.addAll(kept);
		lines.addLast(new Line(said, text, font.split(styled(text, toYou ? Speech.TO_YOU : manner), WRAP_WIDTH), color, now, now + lasts, toYou, tint, false,
			manner, cried));
		while (lines.size() > MAX_LINES) {
			lines.removeFirst();
		}
	}

	/** Words said to you are bold; muttered ones italic (and drawn faint, {@link #MUTTER_ALPHA}). */
	private static Component styled(Component text, int manner) {
		if (manner == Speech.TO_YOU) {
			return Component.empty().append(text).withStyle(style -> style.withBold(true));
		}
		if (manner == Speech.MUTTER) {
			return Component.empty().append(text).withStyle(style -> style.withItalic(true));
		}
		return text;
	}

	/** The words still showing over {@code entityId}'s head, newest last, with their colours (the player's own head is not drawn in first person, so a small HUD repeats it). */
	static List<Map.Entry<List<FormattedCharSequence>, Integer>> own(int entityId) {
		Deque<Line> lines = SAID.get(entityId);
		List<Map.Entry<List<FormattedCharSequence>, Integer>> out = new java.util.ArrayList<>();
		long now = Util.getMillis();
		if (lines != null) {
			for (Line line : lines) {
				if (line.until > now) {
					out.add(Map.entry(line.rows, line.color));
				}
			}
		}
		return out;
	}

	/**
	 * A startled "!" pops up over {@code entityId}'s head (Andy, 2026-12-02: when someone with a word for you catches your
	 * eye, "so you dont generally miss it").
	 */
	public static void exclaim(int entityId) {
		EXCLAIMED.put(entityId, Util.getMillis());
	}

	/** The newest words over {@code entityId}'s head first shown at or after {@code since} ({@code Util.getMillis()}) and still showing, with their colour; null if none. */
	static Map.@org.jspecify.annotations.Nullable Entry<List<FormattedCharSequence>, Integer> newestSince(int entityId, long since) {
		Deque<Line> lines = SAID.get(entityId);
		long now = Util.getMillis();
		if (lines != null) {
			for (java.util.Iterator<Line> it = lines.descendingIterator(); it.hasNext(); ) {
				Line line = it.next();
				if (line.until > now && line.shownAt >= since) {
					return Map.entry(line.rows, line.color);
				}
			}
		}
		return null;
	}

	private static void prune() {
		long now = Util.getMillis();
		EXCLAIMED.values().removeIf(at -> now - at > EXCLAIM_MS);
		if (!QUIET.isEmpty()) {
			QUIET.values().removeIf(until -> until <= now);
		}
		SAID.values().removeIf(lines -> {
			lines.removeIf(line -> line.until <= now);
			return lines.isEmpty();
		});
		HUD_FADE.keySet().removeIf(id -> !SAID.containsKey(id) && !EXCLAIMED.containsKey(id));
		if (!MISSED.isEmpty()) {
			MISSED.values().removeIf(m -> now - m.at() > SpeechSettings.reading(PARDON_MS));
		}
		if (!REPEATS.isEmpty()) {
			// (a begged pardon answered: the missed line again, to you)
			for (java.util.Iterator<Repeat> it = REPEATS.iterator(); it.hasNext(); ) {
				Repeat r = it.next();
				if (r.at() <= now) {
					it.remove();
					add(r.entityId(), r.text(), r.color(), true);
				}
			}
		}
	}

	/**
	 * (Andy's picks f1, f2, b1) You hail {@code entityId} (lock on, talk, reply, beg pardon): they're followed for
	 * {@link #FOCUS_MS} from now. Whoever you'd hailed before loses it (their words that showed fade out), and a line of the
	 * new one's still up that you haven't read shows at once, from its start.
	 */
	private static void focus(int entityId, long now) {
		if (entityId != focusId) {
			Deque<Line> was = focusId < 0 ? null : SAID.get(focusId);
			if (was != null) {
				fadeRead(was, now);
			}
			focusId = entityId;
			focusTint = Speech.NO_TINT;
			Deque<Line> lines = SAID.get(entityId);
			if (lines != null) {
				List<Line> kept = new ArrayList<>();
				for (Line line : lines) {
					kept.add(!line.read && line.fade == FADE_MS && line.until - FADE_MS > now && now - line.shownAt > RESTART_AFTER_MS ? swapped(line, line.restarted(now)) : line);
				}
				lines.clear();
				lines.addAll(kept);
			}
		}
		focusUntil = now + FOCUS_MS;
	}

	/** A line that has been up this long (ms) when it comes up as words is shown from its start again (Andy's pick f4). */
	static final long RESTART_AFTER_MS = 300L;

	/** Lines in {@code lines} that showed as words and still stand fade out quickly, as words ({@link Line#replaced}). */
	private static void fadeRead(Deque<Line> lines, long now) {
		List<Line> kept = new ArrayList<>();
		for (Line line : lines) {
			kept.add(line.read && line.until > now + REPLACED_FADE_MS ? swapped(line, line.replaced(now)) : line);
		}
		lines.clear();
		lines.addAll(kept);
	}

	/** (Andy's picks f1, k1) {@code entityId} is the one you've hailed, or talking with them in a talk between people. */
	private static boolean focused(int entityId, long now) {
		if (focusId < 0 || focusUntil <= now) {
			return false;
		}
		if (entityId == focusId) {
			return true;
		}
		if (focusTint < 0) {
			return false;
		}
		Deque<Line> lines = SAID.get(entityId);
		if (lines != null) {
			for (Line line : lines) {
				if (line.manner == Speech.CHAT && line.tint == focusTint) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code entityId} is near enough (blocks, {@link #MAX_DISTANCE}) for a hailed person's words to read. */
	private static boolean inSight(@Nullable Entity speaker, @Nullable Entity player) {
		return speaker != null && player != null && speaker.distanceToSqr(player) <= MAX_DISTANCE * MAX_DISTANCE;
	}

	/**
	 * Each tick: who you've hailed (the lock-on held keeps them), and which line is the one readable bubble. A hailed
	 * person's line up takes the place; else the line in it keeps it till its fade (or passes to the same speaker's next);
	 * else the newest line to you, then the one nearest the middle of the screen (see {@link #FOCUS_MS}).
	 */
	private static void pickOne(Minecraft mc) {
		long now = Util.getMillis();
		if (mc.player == null || mc.level == null) {
			slotId = -1;
			slot = null;
			return;
		}
		int locked = com.jaymoskingdoms.PowersCompat.softLockId();
		if (locked >= 0 && locked != mc.player.getId() && !(mc.level.getEntity(locked) instanceof Player)) {
			focus(locked, now);
		}
		if (focusId >= 0 && focusUntil <= now) {
			focusId = -1;
			focusTint = Speech.NO_TINT;
		}
		boolean focusSpeaks = false;
		if (focusId >= 0) {
			Deque<Line> lines = SAID.get(focusId);
			if (lines != null && seen(mc, mc.level.getEntity(focusId), locked)) {
				for (Line line : lines) {
					if (line.until > now) {
						focusSpeaks = true;
						if (line.manner == Speech.CHAT && line.tint >= 0) {
							// (k1) the talk they're in reads, both sides
							focusTint = line.tint;
						}
					}
				}
			}
			if (!focusSpeaks && focusTint >= 0) {
				for (Map.Entry<Integer, Deque<Line>> e : SAID.entrySet()) {
					if (e.getKey() != focusId && focused(e.getKey(), now) && seen(mc, mc.level.getEntity(e.getKey()), locked)) {
						focusSpeaks = true;
						break;
					}
				}
			}
		}
		if (focusSpeaks) {
			// (f3) the one you've hailed speaks: theirs is the bubble; one that showed elsewhere fades out
			dropSlot(now);
			return;
		}
		if (slot != null) {
			Deque<Line> lines = SAID.get(slotId);
			Entity speaker = mc.level.getEntity(slotId);
			if (lines != null && lines.contains(slot) && slot.until - slot.fade > now && slot.fade == FADE_MS && inSight(speaker, mc.player)) {
				return;
			}
			// (the same speaker's next line goes on in its place)
			Line next = null;
			if (lines != null && speaker != null && inSight(speaker, mc.player)) {
				for (Line line : lines) {
					if (line != slot && line.shownAt >= slot.shownAt && line.fade == FADE_MS && line.until - FADE_MS > now && eligible(speaker, line)) {
						next = line;
					}
				}
			}
			slot = null;
			slotId = -1;
			if (next != null) {
				slotId = speaker.getId();
				slot = next;
				return;
			}
		}
		// (f1, f4) a fresh pick, shown from its start: the newest line to you yourself; else the nearest the screen's middle
		Line best = null;
		int bestId = -1;
		boolean bestForYou = false;
		double bestOff = Double.MAX_VALUE;
		for (Map.Entry<Integer, Deque<Line>> e : SAID.entrySet()) {
			Entity speaker = mc.level.getEntity(e.getKey());
			if (speaker == null || speaker instanceof Player || !inSight(speaker, mc.player) || DialogueCinematic.with(speaker.getId())) {
				continue;
			}
			double off = offCentre(mc, speaker);
			if (off == Double.MAX_VALUE) {
				continue;
			}
			for (Line line : e.getValue()) {
				if (line.fade != FADE_MS || line.until - FADE_MS <= now || !eligible(speaker, line)) {
					continue;
				}
				boolean forYou = line.forYou();
				if (best == null || forYou && !bestForYou || forYou == bestForYou && (forYou ? line.shownAt > best.shownAt : off < bestOff)) {
					best = line;
					bestId = e.getKey();
					bestForYou = forYou;
					bestOff = off;
				}
			}
		}
		if (best != null) {
			Deque<Line> lines = SAID.get(bestId);
			Line chosen = best;
			if (now - best.shownAt > RESTART_AFTER_MS && !best.read) {
				chosen = best.restarted(now);
				List<Line> kept = new ArrayList<>();
				for (Line line : lines) {
					kept.add(line == best ? chosen : line);
				}
				lines.clear();
				lines.addAll(kept);
			}
			slotId = bestId;
			slot = chosen;
		}
	}

	/**
	 * Whether the one you've hailed (or the other in their talk) speaking takes the one bubble: in sight, and on the screen
	 * unless you're locked on them (someone hailed a minute ago speaking behind you doesn't blank the screen's words).
	 */
	private static boolean seen(Minecraft mc, @Nullable Entity speaker, int locked) {
		return inSight(speaker, mc.player) && (speaker.getId() == locked || offCentre(mc, speaker) != Double.MAX_VALUE);
	}

	/** The one readable bubble goes: its words, if they showed, fade out quickly. */
	private static void dropSlot(long now) {
		if (slot != null) {
			Deque<Line> lines = SAID.get(slotId);
			if (lines != null && lines.contains(slot) && slot.read && slot.until > now + REPLACED_FADE_MS) {
				List<Line> kept = new ArrayList<>();
				for (Line line : lines) {
					kept.add(line == slot ? line.replaced(now) : line);
				}
				lines.clear();
				lines.addAll(kept);
			}
		}
		slot = null;
		slotId = -1;
	}

	/**
	 * Whether {@code line} of {@code speaker}'s may be the one readable bubble: words you could read before (to you, muttered
	 * at you, a talk between people, a shout; {@link #shows}) that you make out where you stand ({@link Earshot}, Andy's pick b2).
	 */
	private static boolean eligible(Entity speaker, Line line) {
		return shows(speaker, line.manner, line.said) && (line.heard || Earshot.makesOut(speaker, line.said));
	}

	/**
	 * How far from the middle of the screen {@code speaker}'s head is (0 at the middle, 1 at the nearer edge), or
	 * {@link Double#MAX_VALUE} when it's off the screen.
	 */
	private static double offCentre(Minecraft mc, Entity speaker) {
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 d = speaker.getEyePosition().add(0.0, 0.6, 0.0).subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z < 0.1) {
			return Double.MAX_VALUE;
		}
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		double aspect = mc.getWindow().getWidth() / (double)Math.max(1, mc.getWindow().getHeight());
		double x = (d.x * left.x() + d.y * left.y() + d.z * left.z()) / (z * tan * aspect);
		double y = (d.x * up.x() + d.y * up.y() + d.z * up.z()) / (z * tan);
		if (Math.abs(x) > 1.05 || Math.abs(y) > 1.05) {
			return Double.MAX_VALUE;
		}
		return Math.sqrt(x * x + y * y);
	}

	/** Whether {@code entity}'s words are on screen now, in the talk you're in: the one you talk with, or you. */
	static boolean inTalk(Entity entity) {
		return DialogueCinematic.subtitled() && (DialogueCinematic.with(entity.getId()) || entity == Minecraft.getInstance().player)
			|| IllagerTalkScreen.with(entity.getId());
	}

	/** Render-state extraction: the entity's lines this frame, with their fade. */
	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		Deque<Line> lines = SAID.isEmpty() ? null : SAID.get(entity.getId());
		Long exclaimed = EXCLAIMED.isEmpty() ? null : EXCLAIMED.get(entity.getId());
		long now = Util.getMillis();
		long exclaimAge = exclaimed == null || now - exclaimed > EXCLAIM_MS ? -1L : now - exclaimed;
		// (Andy, 2026-12-27: "right now it doubles, shown on screen and in world") in the talk menu their words, and yours, are on
		// screen only; their last ones stand over their head once it's over ({@link #afterTalk})
		if ((lines == null || lines.isEmpty()) && exclaimAge < 0 || entity.isInvisible() || inTalk(entity)) {
			state.setData(KEY, null);
			return;
		}
		if (lines == null) {
			lines = new ArrayDeque<>();
		}
		List<FormattedCharSequence> rows = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		List<Integer> panels = new ArrayList<>();
		List<Integer> rims = new ArrayList<>();
		// (Dege, 2026-12-13) a speaker's overheard lines you can't make out show as one row of dots; (Andy, 2026-12-18) and
		// so does everything but the one readable bubble, the one you've hailed, and players' words (FOCUS_MS)
		boolean lastMuffled = false, anyDots = false;
		boolean focusHere = focused(entity.getId(), now) && inSight(entity, Minecraft.getInstance().player);
		for (Line line : lines) {
			float alpha = Math.clamp((line.until - now) / (float)line.fade, 0.0F, 1.0F) * Math.clamp((now - line.shownAt) / 150.0F, 0.0F, 1.0F)
				* (line.manner == Speech.MUTTER ? MUTTER_ALPHA : 1.0F);
			if (alpha <= 0.02F) {
				continue;
			}
			boolean words = entity instanceof Player || focusHere || line == slot || line.goingRead(now);
			if (words) {
				line.heard = true;
				if (!line.read) {
					line.read = true;
					MISSED.remove(entity.getId());
				}
			}
			if (!words) {
				anyDots = true;
				int panel = line.panel();
				int color = ARGB.color(alpha, line.color);
				if (lastMuffled && panels.getLast() == panel) {
					// (one row of dots for a run of lines: the brightest of them; a shout among them, its "!")
					if (ARGB.alpha(color) > ARGB.alpha(colors.getLast())) {
						colors.set(colors.size() - 1, color);
					}
					if (Earshot.shout(line.said)) {
						rows.set(rows.size() - 1, MUFFLED_SHOUT_ROW);
					}
				} else {
					rows.add(Earshot.shout(line.said) ? MUFFLED_SHOUT_ROW : MUFFLED_ROW);
					colors.add(color);
					panels.add(panel);
					rims.add(line.rim());
				}
				lastMuffled = true;
				Missed m = MISSED.get(entity.getId());
				if (m == null || m.at() < line.shownAt) {
					MISSED.put(entity.getId(), new Missed(line.text, line.color, line.shownAt));
				}
				continue;
			}
			lastMuffled = false;
			for (FormattedCharSequence row : line.rows) {
				rows.add(row);
				colors.add(ARGB.color(alpha, line.color));
				panels.add(line.panel());
				rims.add(line.rim());
			}
		}
		if (anyDots && exclaimAge < 0 && entity instanceof net.minecraft.world.entity.LivingEntity living && AskHails.answerable(living)) {
			// (Andy's pick k3) a question waiting on your answer that isn't the one bubble: their "!" stands over the dots
			exclaimAge = EXCLAIM_POP_MS + 200;
		}
		while (rows.size() > MAX_ROWS) {
			rows.removeFirst();
			colors.removeFirst();
			panels.removeFirst();
			rims.removeFirst();
		}
		Vec3 at = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
		if (at == null) {
			at = new Vec3(0.0, entity.getBbHeight(), 0.0);
		}
		if (rows.isEmpty() && exclaimAge < 0) {
			state.setData(KEY, null);
			return;
		}
		float fade = hudFade(entity.getId(), overHud(entity.getPosition(partialTicks).add(at), rows, exclaimAge >= 0), now);
		if (fade < 1.0F) {
			for (int i = 0; i < colors.size(); i++) {
				int color = colors.get(i);
				colors.set(i, ARGB.color((int)(ARGB.alpha(color) * fade), color));
			}
		}
		state.setData(KEY, new Bubble(rows, colors, panels, rims, at, exclaimAge, fade,
			entity.getId() == com.jaymoskingdoms.PowersCompat.softLockId()));
	}

	/** Eases {@code entityId}'s words toward faded (over the HUD) or full, and answers how much of them shows now. */
	private static float hudFade(int entityId, boolean over, long now) {
		float target = over ? OVER_HUD_ALPHA : 1.0F;
		HudFade fade = HUD_FADE.computeIfAbsent(entityId, id -> new HudFade(target, now));
		long dt = Math.max(0L, now - fade.at);
		fade.shown += (target - fade.shown) * (1.0F - (float)Math.exp(-dt / OVER_HUD_EASE_MS));
		fade.at = now;
		return fade.shown;
	}

	/**
	 * Whether these words, over the name tag spot {@code tag} (world position), would show on top of HUD text this frame:
	 * Xaero's minimap and its coordinates, the rail of pieces under it, the top zone, the hotbar's band at the bottom and
	 * the docks beside it, and the F3 screen's two columns. Their screen box is worked out as {@link #submit} draws them.
	 */
	private static boolean overHud(Vec3 tag, List<FormattedCharSequence> rows, boolean exclaimed) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.hud.isHidden()) {
			return false;
		}
		Font font = mc.font;
		Camera camera = mc.gameRenderer.mainCamera();
		int n = rows.size(), wide = 0;
		for (FormattedCharSequence row : rows) {
			wide = Math.max(wide, font.width(row));
		}
		// the words' size, as submit works it out from how far they are
		double rowsTall = n * (font.lineHeight + 1);
		// (the Speech size setting, Andy's accessibility pick i4: the bubble drawn bigger, SpeechSettings)
		float sized = SCALE * SpeechSettings.sizeScale();
		Vec3 words = tag.add(0.0, NAME_TAG_TOP + NAME_TAG_GAP + rowsTall * sized / 2.0, 0.0);
		double scale = sized * Math.min(1.0, words.distanceTo(camera.position()) / FULL_SIZE_FROM);
		// their box in the world: from the name tag's top up past every row (and the "!"), padding and tail round them
		double foot = tag.y + NAME_TAG_TOP + NAME_TAG_GAP;
		double bottom = foot - (PANEL_PAD_Y + TAIL) * scale;
		double top = foot + (rowsTall + PANEL_PAD_Y + (exclaimed ? font.lineHeight * EXCLAIM_SCALE * 1.35 + 2 : 0)) * scale;
		double half = (Math.max(wide, exclaimed ? 6 : 0) / 2.0 + PANEL_PAD_X + 1) * scale;
		Vec3 d = new Vec3(tag.x, (top + bottom) / 2.0, tag.z).subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z < 0.1) {
			return false;
		}
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		// (gui pixels per block at that depth; the words face the camera, so their box stays upright on the screen)
		double perBlock = h / 2.0 / (z * tan);
		double sx = w / 2.0 - (d.x * left.x() + d.y * left.y() + d.z * left.z()) * perBlock;
		double sy = h / 2.0 - (d.x * up.x() + d.y * up.y() + d.z * up.z()) * perBlock;
		double hw = half * perBlock, hh = (top - bottom) / 2.0 * perBlock;
		double x0 = sx - hw, x1 = sx + hw, y0 = sy - hh, y1 = sy + hh;
		if (x1 < 0 || x0 > w || y1 < 0 || y0 > h) {
			return false;
		}
		if (mc.getDebugOverlay().showDebugScreen() && (x0 < w * DEBUG_SIDE || x1 > w * (1.0F - DEBUG_SIDE))) {
			return true;
		}
		int railTop = HudZones.RAIL_TOP;
		if (XAERO_MINIMAP) {
			railTop = HudZones.RAIL_TOP_UNDER_MINIMAP;
			if (hits(x0, y0, x1, y1, 0, 0, MINIMAP_W, MINIMAP_H)) {
				return true;
			}
		}
		int rail = HudZones.stackHeight(HudZones.RAIL);
		if (rail > 0 && hits(x0, y0, x1, y1, 0, railTop, HudZones.RAIL_X + RAIL_W, railTop + rail)) {
			return true;
		}
		int topZone = HudZones.stackHeight(HudZones.TOP);
		if (topZone > 0 && hits(x0, y0, x1, y1, (w - TOP_W) / 2.0, 0, (w + TOP_W) / 2.0, HudZones.TOP_Y + topZone)) {
			return true;
		}
		// the bottom band, as tall as whatever stands over the hotbar there (the focus band, the docks)
		int focus = HudZones.stackHeight(HudZones.FOCUS);
		int band = Math.max(BOTTOM_H, Math.max(HudZones.stackHeight(HudZones.DOCK_LEFT), HudZones.stackHeight(HudZones.DOCK_RIGHT)) + 1);
		if (focus > 0) {
			band = Math.max(band, HudZones.FOCUS_BOTTOM + focus);
		}
		return hits(x0, y0, x1, y1, 0, h - band, w, h);
	}

	private static boolean hits(double ax0, double ay0, double ax1, double ay1, double bx0, double by0, double bx1, double by1) {
		return ax0 < bx1 && ax1 > bx0 && ay0 < by1 && ay1 > by0;
	}

	/** Draws them, facing the camera, over the name tag (the pose is at the entity's feet). */
	public static void submit(EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		@Nullable Bubble bubble = state.getData(KEY);
		if (bubble == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		poseStack.pushPose();
		int n = bubble.rows().size();
		// (2026-11-19) Andy's clip: in a captain's film, red words filled the top of the screen and ran off it. The shrink went by the
		// speaker's feet, but a film's camera sits up by the words, a block or so from them and several from the feet; it goes by
		// how far the words themselves are now
		double away = Math.sqrt(state.distanceToCameraSq);
		if (camera.pos != null) {
			Vec3 words = new Vec3(state.x, state.y, state.z).add(bubble.attachment())
				.add(0.0, NAME_TAG_TOP + NAME_TAG_GAP + n * (font.lineHeight + 1) * SCALE * SpeechSettings.sizeScale() / 2.0, 0.0);
			away = words.distanceTo(camera.pos);
		}
		float scale = SCALE * SpeechSettings.sizeScale() * (float)Math.min(1.0, away / FULL_SIZE_FROM);
		// (the bottom row's foot just above the name tag; rows are drawn from their top, down; a bubble's padding and tail
		// under words to you go above the name tag too)
		boolean tailed = n > 0 && bubble.panels().get(n - 1) != NO_PANEL;
		double lift = NAME_TAG_TOP + NAME_TAG_GAP + (font.lineHeight + (tailed ? PANEL_PAD_Y + TAIL : 0)) * scale;
		poseStack.translate(bubble.attachment().x, bubble.attachment().y + lift, bubble.attachment().z);
		poseStack.rotate(camera.orientation);
		poseStack.scale(scale, -scale, scale);
		panels(bubble, font, poseStack, collector);
		for (int i = 0; i < n; i++) {
			FormattedCharSequence row = bubble.rows().get(i);
			int color = bubble.colors().get(i);
			boolean boxed = bubble.panels().get(i) != NO_PANEL;
			// (words to you, and a talk's words, have their chat bubble behind them instead: panels)
			int background = boxed ? 0 : ARGB.color((int)(ARGB.alpha(color) / 255.0F * BACKGROUND_ALPHA), 0);
			float x = -font.width(row) / 2.0F;
			float y = (i - n + 1) * (font.lineHeight + 1);
			// (0.7.597) Andy's clip showed words cut off where a wall stood between them and the camera: like a name tag, a
			// faint copy shows through blocks, and the full words wherever nothing is in the way
			int faint = ARGB.color((int)(ARGB.alpha(color) * SEE_THROUGH_ALPHA), color);
			if (bubble.through()) {
				// (pick g3) the one you've hailed: whole words through the blocks, on their box's colour (the box itself, rim and
				// tail, only shows where nothing is in the way)
				int behind = boxed ? panelFill(bubble.panels().get(i), ARGB.alpha(color)) : background;
				collector.submitText(poseStack, x, y, row, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, color, behind, 0);
			} else {
				collector.submitText(poseStack, x, y, row, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, faint, background, 0);
			}
			collector.submitText(poseStack, x, y, row, true, Font.DisplayMode.NORMAL, 0xF000F0, color, 0, 0);
		}
		if (bubble.exclaimAge() >= 0) {
			// the "!": over any words, popping up big and settling, then fading
			long age = bubble.exclaimAge();
			float pop = age < EXCLAIM_POP_MS ? 1.35F * age / EXCLAIM_POP_MS : 1.0F + 0.35F * Math.max(0.0F, 1.0F - (age - EXCLAIM_POP_MS) / 160.0F);
			float alpha = Math.clamp((EXCLAIM_MS - age) / 400.0F, 0.0F, 1.0F) * bubble.fade();
			int color = ARGB.color(alpha, EXCLAIM_COLOR);
			FormattedCharSequence bang = Component.literal("!").getVisualOrderText();
			float size = EXCLAIM_SCALE * pop;
			poseStack.pushPose();
			poseStack.translate(0.0F, -(n * (font.lineHeight + 1)) - 2.0F, 0.0F);
			poseStack.scale(size, size, size);
			float bx = -font.width(bang) / 2.0F, by = -font.lineHeight;
			collector.submitText(poseStack, bx, by, bang, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, ARGB.color((int)(ARGB.alpha(color) * SEE_THROUGH_ALPHA), color), 0, 0);
			collector.submitText(poseStack, bx, by, bang, true, Font.DisplayMode.NORMAL, 0xF000F0, color, 0, 0);
			poseStack.popPose();
		}
		poseStack.popPose();
	}

	/**
	 * The chat bubbles behind words to you: each run of their rows gets one solid panel (corners cut a pixel, a thin rim),
	 * and the bottom one a tail down to the speaker. Drawn a hair behind the words (the pose's -z is away from the camera).
	 */
	private static void panels(Bubble bubble, Font font, PoseStack poseStack, SubmitNodeCollector collector) {
		int n = bubble.rows().size();
		int row = font.lineHeight + 1;
		for (int start = 0; start < n; start++) {
			int panel = bubble.panels().get(start);
			if (panel == NO_PANEL) {
				continue;
			}
			int end = start;
			int wide = 0, alpha = 0;
			while (end < n && bubble.panels().get(end) == panel) {
				wide = Math.max(wide, font.width(bubble.rows().get(end)));
				alpha = Math.max(alpha, ARGB.alpha(bubble.colors().get(end)));
				end++;
			}
			float x0 = -wide / 2.0F - PANEL_PAD_X, x1 = wide / 2.0F + PANEL_PAD_X;
			float y0 = (start - n + 1) * row - PANEL_PAD_Y, y1 = (end - 1 - n + 1) * row + font.lineHeight - 1 + PANEL_PAD_Y;
			boolean tail = end == n && panel != MUTTER_PANEL;
			int fill = panelFill(panel, alpha);
			int rim = ARGB.color(alpha, bubble.rims().get(end - 1));
			// (a solid panel writes depth, as the words' own type does: clouds drawn later don't come over it. A mutter's faint one doesn't,
			// or it would cut a hole in them)
			collector.submitCustomGeometry(poseStack, panel == MUTTER_PANEL ? net.minecraft.client.renderer.rendertype.RenderTypes.debugQuads() : SOLID_PANEL, (pose, buffer) -> {
				// the rim: the panel a pixel bigger, corners cut, behind the fill
				rect(pose, buffer, x0 - 1, y0, x1 + 1, y1, -0.1F, rim);
				rect(pose, buffer, x0, y0 - 1, x1, y1 + 1, -0.1F, rim);
				// the fill, corners cut a pixel
				rect(pose, buffer, x0, y0 + 1, x1, y1 - 1, -0.05F, fill);
				rect(pose, buffer, x0 + 1, y0, x1 - 1, y1, -0.05F, fill);
				if (tail) {
					tri(pose, buffer, -TAIL_HALF - 1, y1, TAIL_HALF + 1, y1, 0.0F, y1 + TAIL + 1, -0.1F, rim);
					tri(pose, buffer, -TAIL_HALF, y1 - 1, TAIL_HALF, y1 - 1, 0.0F, y1 + TAIL, -0.05F, fill);
				}
			});
			start = end - 1;
		}
	}

	/** A panel's fill colour at {@code alpha}: a mutter's faint grey, words to you dark, a talk's tint darkened. */
	private static int panelFill(int panel, int alpha) {
		return panel == MUTTER_PANEL ? ARGB.color(alpha * MUTTER_FILL_ALPHA / 255, 0)
			: ARGB.color(alpha, panel == TO_YOU_PANEL ? TO_YOU_BACKGROUND : ARGB.scaleRGB(panel, TINT_FILL));
	}

	private static void rect(PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer, float x0, float y0, float x1, float y1, float z, int color) {
		// (both windings, so it shows whichever way it's culled)
		corner(pose, buffer, x0, y0, z, color);
		corner(pose, buffer, x0, y1, z, color);
		corner(pose, buffer, x1, y1, z, color);
		corner(pose, buffer, x1, y0, z, color);
		corner(pose, buffer, x0, y0, z, color);
		corner(pose, buffer, x1, y0, z, color);
		corner(pose, buffer, x1, y1, z, color);
		corner(pose, buffer, x0, y1, z, color);
	}

	private static void tri(PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer, float ax, float ay, float bx, float by, float cx, float cy, float z, int color) {
		// (a quad with its last corner doubled)
		corner(pose, buffer, ax, ay, z, color);
		corner(pose, buffer, cx, cy, z, color);
		corner(pose, buffer, bx, by, z, color);
		corner(pose, buffer, bx, by, z, color);
		corner(pose, buffer, ax, ay, z, color);
		corner(pose, buffer, bx, by, z, color);
		corner(pose, buffer, cx, cy, z, color);
		corner(pose, buffer, cx, cy, z, color);
	}

	private static void corner(PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer, float x, float y, float z, int color) {
		// (a mutter's type has no texture or light: they're left out of it)
		buffer.addVertex(pose, x, y, z).setColor(color).setUv(0.5F, 0.5F).setLight(0xF000F0);
	}
}
