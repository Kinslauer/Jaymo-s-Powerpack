package com.jaymospowers.client.combat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.IncomingBlows;
import com.jaymospowers.combat.SwingPaths;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * The incoming-blow cue on this side (see {@link IncomingBlows}): for a player's swing, the star at their weapon hand and
 * the warning sound (only you get them); for every blow coming at you, five dots that close in as it comes. White: parry
 * it. Violet (yellow until Andy's accessibility picks, 2026-12-19): can't be blocked, parry it or dodge, its mark drawn as two
 * strokes. Red: too heavy, block or dodge. Gold, the mark thicker, in its last {@link Guard#PERFECT_TICKS} (more while locked on to the one swinging): raise
 * the guard while it's gold for a perfect parry; any time before that is still a parry. The close is brought forward by
 * your own ping (up to {@link #MAX_PING_TICKS}), since your guard reaches the server that much later.
 * <p>
 * Sharper cues in a crowd (docs/Crowd-Fights-Plan.md, step 7; Andy: "every other power relies on cues ... instead of button
 * prompts"): a blow landing within {@link #CLOSE_TICKS} after another's pulses, its dots swelling and a ring round its middle
 * dot, so you know a second answer is wanted right after the first. No letters. A blow called off
 * ({@link AttackTells.Called}) takes its cue with it.
 * <p>
 * Andy (2026-12-12): "I also need the arrow to form from the existing indicator particles near the crosshair". A mob's
 * blow shows its line beside its star as a shape ({@link TellShapeParticle}: an up arrow for high, a down arrow for low,
 * a straight line across for the middle); the cue's dots gather into the same shape as that one does, upright, and set
 * with it. A blow with no shape (a player's swing) keeps its dots.
 * <p>
 * Andy (2026-12-12, after The Blood of Dawnwalker and God of War Ragnarok, ideas only): "our arrows should form around the
 * lock crosshair, and the current particles can form around the edges of the screen to tip players to incoming attacks".
 * Where the cue is drawn:
 * <ul>
 * <li>The blow of the one you're locked onto: a small mark hugging the lock's own ({@link LockOnClient#markX}), or the
 * crosshair while the lock's mark is off the screen ({@link #nearMark}; Andy, 2026-12-16: "the indicator should be way
 * understated. I put a small semicircle right under the dot, they should look more like that, with a line through the dot
 * for middle line hits"). A low blow is a semicircle under the mark, a high blow the same over it, a middle blow (or one
 * whose line isn't known) a short line through it. Andy's picks (2026-12-17, after a wither skeleton's blows showed only a
 * faint middle dash): the shapes are 2 pixels thick and at full strength from the moment the wind-up starts, gold in the
 * parry window, and round the crosshair when the lock's mark is off the screen. A second blow close behind blinks it;
 * once the blow meets your guard it flashes steel, gold, white or red and fades (no rings, no breaking apart). The shapes
 * below are the edge cue's only. (Andy's pick k3, 2026-12-19: one warning per blow.) While the weapon-side star's arrows
 * are up round the lock's dot, they carry all of this ({@link #starCue}) and this mark isn't drawn; it shows when they
 * can't, as when the lock's dot is off the screen. (Andy, 2026-12-20: "remove the indicators around the red combat
 * dot": for now nothing is drawn round the lock's dot. The locked foe's blow, its dot on the screen, warns at the screen's
 * edge as anyone else's does ({@link #MARK_ON_LOCK}); off the screen it still shows round the crosshair.)</li>
 * <li>Every other blow (anyone else's): at the screen's edge. A foe on
 * the screen shows on the edge it's toward from the middle; one off the screen (or right in the middle) shows round it
 * like a compass, as the crosshair's dots were (top: in front of you, bottom: behind, the sides: left and right).</li>
 * </ul>
 * Andy's picks (2026-12-12, on the pick page): "instead of the particles gathering on the edges it should be a more subtle
 * vignette. web users and chronos should get a white flash, and a lightning vignette for their sense indicators that is
 * much more apparent." So the edge cue is a soft glow ({@link #vignette}) in the cue's colour, faint as the blow starts
 * and stronger as it comes, with the blow's arrow showing in it once its line is known (no dots sliding in). For one with
 * a danger sense ({@link #sense}: Powers sets it for Web and Chrono), it opens with a white flash and lightning crackles
 * in from that edge ({@link #bolts}), much stronger.
 * <p>
 * Andy (2026-12-13): "we also need feedback on a succesful block on the indicators". (The left and right chevrons he asked
 * for then are gone: 2026-12-16, "the left and right attack chevrons need to go. return it to straight line, in the
 * middle of where the up and down chevrons would appear". A middle blow forms the straight line {@link #ACROSS}.) A
 * player's swing forms the shape of the line it's aimed at ({@link IncomingBlows.Incoming#line}) as it comes. When the
 * blow meets your guard ({@link IncomingBlows.Met}) the cue shows how it went for {@link #MET_TICKS}: blocked, its shape
 * flashes steel blue with a ring bursting out of it; parried, gold, a perfect parry white with a second, gold ring; past
 * the guard (your stance on another line, or knocked aside), red, and the shape breaks apart. At the screen's edge the glow flashes the same colour.
 * <p>
 * Andy (2026-12-22, of KenshiCraft): "i like how the npcs clearly indicate their attack directions, but i dont want the
 * rigid attack directions". His picks c1-c7: a blow from anyone in view draws the path its swing really takes on them
 * ({@link #arcPoints}, {@link #drawArc}): a thin curved streak along the blade's way, faint where it starts and an
 * arrowhead where it ends, at its true angle and curve (a thrust a short dart), in place of the arrow or line shape. The
 * timing and colours are as before, and so is the flash of how it met your guard. Only the one it's aimed at sees it (the
 * cue is only sent to them), a player's swing shows the same, each fighter in view draws its own, a feint's arc snaps to
 * the new path, and blows from anyone off the screen keep the edge glow. His pick p1: the gold window is as long as your
 * guard's line is close to the blow's ({@link Guard#apart}): whole on it, shorter beside it, none on the opposite line.
 */
public final class IncomingBlowsClient {
	/**
	 * The understated mark round the lock (Andy, 2026-12-16): the semicircle's inner radius, the middle line's half length,
	 * the gap the line leaves over the lock's dot, and how thick the shapes are (pixels).
	 */
	static final int NEAR_RADIUS = 5, NEAR_HALF_LINE = 6, NEAR_DOT_GAP = 2, NEAR_THICK = 2;
	/** Whether the locked foe's blow is marked round the lock's dot (off for now: Andy, 2026-12-20, see the class note). */
	static final boolean MARK_ON_LOCK = false;
	/**
	 * The same mark round the crosshair, when the lock's mark is off the screen: clear of the crosshair's arms (7 pixels
	 * out) and above the evasive meter (10 under).
	 */
	static final int CROSS_RADIUS = 8, CROSS_HALF_LINE = 13, CROSS_GAP = 8;
	/** The edge cue's dots: how many, and their size (pixels). */
	static final int DOTS = 5, DOT_SIZE = 3;
	/** How far in from the edge the middle of the blow's arrow sits in the edge glow (pixels). */
	static final float EDGE_SHAPE_IN = 14.0F;
	/** A foe on the screen this near its middle shows by the compass instead (pixels). */
	static final float ON_SCREEN_MIDDLE = 12.0F;
	/**
	 * The edge glow: its strongest alpha (0-255), the share of that as the cue starts, how deep it reaches in (share of the
	 * screen's smaller side), how far along the edge either way it spreads (share of that edge), and its soft steps.
	 */
	static final int VIGNETTE_ALPHA = 80;
	static final float VIGNETTE_START = 0.35F, VIGNETTE_DEPTH = 0.12F, VIGNETTE_LENGTH = 0.22F;
	static final int VIGNETTE_STEPS = 10, VIGNETTE_CELLS = 6;
	/** With a danger sense: the glow's alpha and depth, the white flash's alpha and length (ticks). */
	static final int SENSE_ALPHA = 150, FLASH_ALPHA = 210;
	static final float SENSE_DEPTH = 0.2F, FLASH_TICKS = 4.0F;
	/** The lightning: how many bolts, their kinks, how far they reach in (share of the glow's depth), how far each kink swings
	 * (pixels), their alpha, and how often they crackle into a new shape (ticks). */
	static final int BOLTS = 3, BOLT_KINKS = 5, BOLT_ALPHA = 235;
	static final float BOLT_REACH = 0.9F, BOLT_JAG = 7.0F, BOLT_FLICKER = 2.0F;
	/** How long the arc lingers after the blow, flashing (ticks). */
	static final int LINGER = 3;
	/** At most this many cues at once (the oldest go). */
	static final int MAX_CUES = 6;
	/** Ping compensation is capped at this (ticks). */
	static final int MAX_PING_TICKS = 4;
	/**
	 * The cue's colours. {@code YELLOW} is the unblockable blow's, violet since Andy's accessibility picks (2026-12-19, b2:
	 * its old yellow was nearly the parry window's gold); the name stays for {@link AttackTells#YELLOW_TELL_COLOR}.
	 */
	static final int WHITE = 0xFFFFFF, RED = 0xE02020, GOLD = 0xFFC940, YELLOW = AttackTells.YELLOW_TELL_COLOR, SHADOW = 0x000000;
	/** A blow landing this soon (ticks) after another's pulses; the pulse's period (ticks) and the ring's size (pixels). */
	static final int CLOSE_TICKS = 6, PULSE_PERIOD = 4, RING = 4;
	/** The edge cue's shape: its dot spacing (pixels). */
	static final float SHAPE_GAP = 5.0F;
	/**
	 * Where each of the arc's dots goes in the line's shape (across, down; in {@link #SHAPE_GAP}s), its middle dot the tip:
	 * a chevron pointing up (Andy, 2026-12-12: "instead of a full arrow it should just be a chevron like dawnwalker"), one
	 * pointing down, a line across.
	 */
	private static final float[][] UP = {{-2.0F, 1.0F}, {-1.0F, 0.0F}, {0.0F, -1.0F}, {1.0F, 0.0F}, {2.0F, 1.0F}};
	private static final float[][] DOWN = {{-2.0F, -1.0F}, {-1.0F, 0.0F}, {0.0F, 1.0F}, {1.0F, 0.0F}, {2.0F, -1.0F}};
	/** A straight line across, for a middle blow (Andy, 2026-12-16: "return it to straight line"). */
	private static final float[][] ACROSS = {{-2.0F, 0.0F}, {-1.0F, 0.0F}, {0.0F, 0.0F}, {1.0F, 0.0F}, {2.0F, 0.0F}};
	/**
	 * Andy's accessibility picks (2026-12-19, b2 and b3): in the parry window the mark is {@link #WINDOW_THICK} pixels thick,
	 * not {@link #NEAR_THICK}, as well as gold; an unblockable blow's mark is two strokes, each {@link #DOUBLE_THICK} thick
	 * ({@link #WINDOW_THICK} / 2 in the window) with a pixel between, so it reads apart from the rest by its shape too.
	 */
	static final int WINDOW_THICK = 4, DOUBLE_THICK = 1;
	/**
	 * The mark round the lock (or the crosshair), as pixel offsets from it ({x, y} pairs, y down): its line and its dark
	 * edge, made once for each line, place and look ({@link #mark}).
	 */
	private static final java.util.Map<Integer, int[][][]> MARKS = new java.util.HashMap<>();
	/**
	 * Shots at you (Andy's accessibility pick i5): who has drawn on you just now, as the server last said
	 * ({@link com.jaymospowers.combat.ShotWarnings}); their glow's colour (white, as a blow you can meet) and its strength as a share of a blow's.
	 */
	private static final List<Integer> SHOTS = new java.util.ArrayList<>();
	static final int SHOT = WHITE;
	static final float SHOT_GLOW = 0.8F;
	/** A player's swing (its line told, not shown beside a star) gathers into its chevron from this share of its way in, set by the second. */
	static final float TOLD_FORM_FROM = 0.3F, TOLD_FORM_TO = 0.75F;
	/** How long the cue shows how the blow met your guard (ticks), and the colour of a block. */
	static final int MET_TICKS = 10, STEEL = 0x8FD3FF;
	/** The ring bursting out of a blocked or parried cue: its size as it starts and as it fades (pixels, half-width). */
	static final float MET_RING_START = 4.0F, MET_RING_END = 16.0F;
	/** A cue past the guard: how far its dots fly apart and drop as it fades (pixels). */
	static final float BREAK_SPREAD = 9.0F, BREAK_DROP = 7.0F;

	/**
	 * The swing-path arc (Andy's picks c1-c7, 2026-12-22): how high on the swinger its middle is (share of their height),
	 * its size (share of their height, least and most in blocks), how far a high or low cut's middle leans up or down, how
	 * flat it's drawn toward you (share of its depth kept), its points, and how far off the screen a swinger may stand and
	 * still have it drawn (pixels).
	 */
	static final double ARC_HEIGHT = 0.62, ARC_RADIUS_SHARE = 0.42, ARC_RADIUS_LEAST = 0.55, ARC_RADIUS_MOST = 2.4, ARC_LIFT = 0.6, ARC_DEPTH = 0.45;
	static final int ARC_POINTS = 18, ARC_MARGIN = 8;
	/** A thrust's dart: where it starts toward its hand's side and how far toward you it ends (shares of the arc's size), its points. */
	static final double THRUST_FROM = 0.55, THRUST_REACH = 0.35;
	static final int THRUST_POINTS = 6;
	/** The arc's light where the blade starts (share of its end's), and as the wind-up starts and just before it goes solid (c3). */
	static final float ARC_TAIL = 0.2F, ARC_FAINT_START = 0.3F, ARC_FAINT_END = 0.6F;
	/** Its arrowhead: each wing's length (pixels) and spread (radians). */
	static final int ARC_HEAD = 6;
	static final float ARC_HEAD_ANGLE = 0.5F;

	/** One blow coming at you; once it has met your guard, how ({@link IncomingBlows#BLOCKED} and on) and when. */
	private static final class Cue {
		private final int attacker, ticks, line;
		private final long start;
		private final boolean heavy, yellow;
		/** The path its swing takes (Andy's picks c1-c7), or null for one made from its line as it's drawn. */
		private final SwingPaths.@org.jspecify.annotations.Nullable Path path;
		private int met = -1;
		private long metAt;

		Cue(int attacker, long start, int ticks, boolean heavy, boolean yellow, int line, int path) {
			this.attacker = attacker;
			this.start = start;
			this.ticks = ticks;
			this.heavy = heavy;
			this.yellow = yellow;
			this.line = line;
			this.path = SwingPaths.unpack(path);
		}

		/** The line it comes on: told, else its path's, else the middle. */
		int blowLine() {
			return this.line != IncomingBlows.NO_LINE ? this.line : this.path != null ? this.path.line() : GuardStances.MID;
		}

		int attacker() {
			return this.attacker;
		}

		long start() {
			return this.start;
		}

		int ticks() {
			return this.ticks;
		}

		boolean heavy() {
			return this.heavy;
		}

		boolean yellow() {
			return this.yellow;
		}
	}

	private static final List<Cue> CUES = new ArrayList<>();
	private static long now;
	/**
	 * Whether a player has a danger sense, so their edge cue is the white flash and lightning ({@link #bolts}). Powers
	 * sets it (Web and Chrono); alone, no one has one.
	 */
	public static Predicate<Player> sense = player -> false;

	private IncomingBlowsClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(IncomingBlows.Incoming.TYPE, (payload, context) -> received(context.client(), payload));
		// (Andy's Kingdom Come pick t2) a lesson's progress, kept on one tip card
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.combat.Coaching.LessonCard.TYPE,
			(payload, context) -> com.jaymospowers.client.hud.TipCard.keep(payload.title(), payload.text()));
		ClientPlayNetworking.registerGlobalReceiver(IncomingBlows.Met.TYPE, (payload, context) -> met(payload.attacker(), payload.result()));
		ClientPlayNetworking.registerGlobalReceiver(AttackTells.Called.TYPE, (payload, context) -> {
			TellGlintParticle.calledOff(payload.owner());
			CUES.removeIf(cue -> cue.attacker() == payload.owner());
		});
		// (Andy's accessibility pick i5) whoever has drawn on you just now
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.combat.ShotWarnings.Aimed.TYPE, (payload, context) -> {
			SHOTS.clear();
			SHOTS.addAll(payload.shooters());
		});
		ClientTickEvents.END_CLIENT_TICK.register(IncomingBlowsClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("incoming_blows"), IncomingBlowsClient::draw);
	}

	private static void received(Minecraft minecraft, IncomingBlows.Incoming payload) {
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		if (player == null || level == null) {
			return;
		}
		Entity attacker = level.getEntity(payload.attacker());
		if (!(attacker instanceof LivingEntity living)) {
			return;
		}
		int ticks = Math.max(1, payload.ticks() - pingTicks(minecraft, player));
		CUES.removeIf(cue -> cue.attacker() == payload.attacker());
		if (CUES.size() >= MAX_CUES) {
			CUES.remove(0);
		}
		CUES.add(new Cue(payload.attacker(), now, ticks, payload.heavy(), payload.yellow(), payload.line(), payload.path()));
		if (payload.tell()) {
			tell(level, living, payload.heavy());
		}
	}

	/**
	 * (Andy's KingdomCome pick d8, then his pick k3, 2026-12-19: "just the arrows") The side to meet the newest blow coming
	 * from {@code from} (the one locked) on, and its colour, for the weapon-side star ({@code FlickStanceClient}), which is
	 * now the only warning of that foe's blows while it's up ({@link #arrowsWarn}): so it tells everything the mark by the
	 * dot did. Lit the whole wind-up in the blow's colour (white parry it, violet can't be blocked, red too heavy), gold in
	 * the parry window, blinking when a second blow comes close behind, flashing on a moment after the blow ({@link #LINGER});
	 * once the blow met your guard, how (steel blocked, gold parried, white perfect, red past it), fading over
	 * {@link #MET_TICKS}. {@code {side, argb}}: the side a {@code Sides} one or {@code Sides.MIDDLE} for either middle side;
	 * null for none just now.
	 */
	public static int @org.jspecify.annotations.Nullable [] starCue(LivingEntity from, float partial) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return null;
		}
		for (int i = CUES.size() - 1; i >= 0; i--) {
			Cue cue = CUES.get(i);
			if (cue.attacker() != from.getId()) {
				continue;
			}
			float elapsed = now - cue.start() + partial;
			boolean landed = elapsed >= cue.ticks();
			int rgb, alpha;
			if (cue.met >= 0) {
				float since = now - cue.metAt + partial;
				if (since > MET_TICKS) {
					continue;
				}
				rgb = metColor(cue.met);
				alpha = Math.round(255.0F * Mth.clamp(1.0F - since / MET_TICKS, 0.0F, 1.0F));
			} else {
				if (elapsed > cue.ticks() + LINGER) {
					continue;
				}
				Guard.Shown shown = player.getAttached(Guard.SHOWN);
				int perfect = Guard.perfectTicks(Guard.PERFECT_TICKS[shown != null ? shown.keen() : 0], apart(player, cue));
				boolean window = !landed && !cue.heavy() && perfect > 0 && cue.ticks() - elapsed <= perfect;
				rgb = cue.heavy() ? RED : window ? GOLD : cue.yellow() ? YELLOW : WHITE;
				boolean pulse = !landed && second(cue) && FlashSettings.blinkLit((long) elapsed, PULSE_PERIOD / 2);
				alpha = landed ? (FlashSettings.tamed() || ((int) elapsed & 1) == 0 ? 255 : 90) : pulse ? 100 : 255;
			}
			// the line as the mark by the dot had it: told, else the shape the foe's blow forms, else the middle
			int line = cue.line;
			if (line == IncomingBlows.NO_LINE) {
				line = TellShapeParticle.formed(cue.attacker(), partial) < 0.0F ? GuardStances.MID : TellShapeParticle.line(cue.attacker());
			}
			return new int[] {com.jaymospowers.combat.Sides.toMeet(from, line), alpha << 24 | CombatColours.shown(rgb)};
		}
		return null;
	}

	/**
	 * Whether the weapon-side star's arrows warn of {@code attacker}'s blows just now (Andy's pick k3, 2026-12-19): the one
	 * locked, its dot on the screen and the star up. Then the mark by the dot isn't drawn as well.
	 */
	private static boolean arrowsWarn(int attacker, boolean onScreen) {
		LivingEntity locked = LockOnClient.locked();
		return onScreen && locked != null && locked.getId() == attacker && FlickStanceClient.flicking();
	}

	/** {@code attacker}'s blow met your guard, with {@code result}: its cue shows how ({@link #MET_TICKS}). */
	private static void met(int attacker, int result) {
		for (Cue cue : CUES) {
			// (a parry and the block of the same blow: the parry shows)
			if (cue.attacker() == attacker && !(cue.met >= IncomingBlows.PARRIED && result == IncomingBlows.BLOCKED && now - cue.metAt <= 1)) {
				cue.met = result;
				cue.metAt = now;
			}
		}
	}

	/** Your round trip to the server, in ticks: your guard lands that much later than you raise it. */
	public static int pingTicks(Minecraft minecraft, LocalPlayer player) {
		if (minecraft.getConnection() == null) {
			return 0;
		}
		PlayerInfo info = minecraft.getConnection().getPlayerInfo(player.getUUID());
		return info == null ? 0 : Mth.clamp(info.getLatency() / 50, 0, MAX_PING_TICKS);
	}

	/** A player's swing at you: the warning sound (and a heavy one's red star at their weapon hand), as a monster's wind-up shows everyone. */
	private static void tell(ClientLevel level, LivingEntity attacker, boolean heavy) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, attacker.getYHeadRot());
		Vec3 side = new Vec3(-facing.z, 0.0, facing.x).scale(attacker.getMainArm() == HumanoidArm.RIGHT ? -0.35 : 0.35);
		Vec3 at = attacker.getEyePosition().add(facing.scale(0.4)).add(side).add(0.0, -0.2, 0.0);
		// (2026-12-16) only a heavy swing shows its red star; every swing warns with its sound (AttackTells.warning)
		if (heavy) {
			float size = AttackTells.HEAVY_GLINT_SIZE;
			level.addAlwaysVisibleParticle(new AttackTells.Glint(AttackTells.HEAVY_TELL_COLOR, size, false), true, at.x, at.y, at.z, 0.0, 0.0, 0.0);
			level.addAlwaysVisibleParticle(new AttackTells.Glint(0xFFFFFF, size * AttackTells.CORE_SHARE, true), true, at.x, at.y, at.z, 0.0, 0.0, 0.0);
		}
		for (AttackTells.Voice voice : AttackTells.warning(attacker, heavy ? AttackTells.HEAVY : AttackTells.LIGHT, level.getRandom())) {
			level.playLocalSound(at.x, at.y, at.z, voice.sound(), SoundSource.PLAYERS, voice.volume(), voice.pitch(), false);
		}
	}

	private static void tick(Minecraft minecraft) {
		now++;
		if (minecraft.level == null) {
			CUES.clear();
			SHOTS.clear();
			return;
		}
		for (Iterator<Cue> it = CUES.iterator(); it.hasNext(); ) {
			Cue cue = it.next();
			Entity attacker = minecraft.level.getEntity(cue.attacker());
			// (once met, it shows how for its own while, even if the blow killed or ended the one who struck)
			boolean showing = cue.met >= 0 ? now - cue.metAt <= MET_TICKS : now - cue.start() <= cue.ticks() + LINGER && attacker != null && attacker.isAlive();
			if (!showing || attacker == null) {
				it.remove();
			}
		}
	}

	/**
	 * Shots at you (Andy's accessibility pick i5, 2026-12-19, {@link com.jaymospowers.combat.ShotWarnings}): for each one drawn on
	 * you, a steady glow at the screen's edge from their side, with one small dot {@link #EDGE_SHAPE_IN} in from it where a
	 * blow's chevron would be, from full draw until they shoot. (A blow coming from the same one shows its own cue instead.)
	 */
	private static void shots(GuiGraphicsExtractor graphics, Minecraft minecraft, Vec3 eye, float yaw, float partial, int w, int h) {
		if (SHOTS.isEmpty() || minecraft.level == null) {
			return;
		}
		int rgb = CombatColours.shown(SHOT);
		int glow = Math.min(255, Math.round(VIGNETTE_ALPHA * SHOT_GLOW * CueSize.scale()));
		int half = CueSize.px(DOT_SIZE) / 2 + 1;
		for (int id : SHOTS) {
			Entity shooter = minecraft.level.getEntity(id);
			if (shooter == null || CUES.stream().anyMatch(cue -> cue.attacker() == id)) {
				continue;
			}
			float[] way = way(shooter, eye, yaw, partial, w, h);
			float dx = way[0], dy = way[1];
			float t = edge(dx, dy, w, h, 0.0F);
			boolean side = Math.abs(dx) * (h / 2.0F) > Math.abs(dy) * (w / 2.0F);
			vignette(graphics, w / 2.0F + dx * t, h / 2.0F + dy * t, side, dx, dy, w, h, rgb, glow, VIGNETTE_DEPTH);
			float ts = edge(dx, dy, w, h, EDGE_SHAPE_IN);
			int x = Math.round(w / 2.0F + dx * ts), y = Math.round(h / 2.0F + dy * ts);
			graphics.fill(x - half - 1, y - half - 1, x + half + 2, y + half + 2, 0xC0000000 | SHADOW);
			graphics.fill(x - half, y - half, x + half + 1, y + half + 1, 0xFF000000 | rgb);
		}
	}

	/** Whether {@code cue}'s blow lands within {@link #CLOSE_TICKS} after another's (not before it: the first stays plain). */
	private static boolean second(Cue cue) {
		long lands = cue.start() + cue.ticks();
		for (Cue other : CUES) {
			long otherLands = other.start() + other.ticks();
			if (other != cue && other.attacker() != cue.attacker() && otherLands <= lands && lands - otherLands <= CLOSE_TICKS
				&& (otherLands < lands || other.attacker() < cue.attacker())) {
				return true;
			}
		}
		return false;
	}

	/** A square ring of half-size {@code half} round ({@code x}, {@code y}), a pixel thick. */
	private static void ring(GuiGraphicsExtractor graphics, int x, int y, int half, int argb) {
		graphics.fill(x - half, y - half, x + half + 1, y - half + 1, argb);
		graphics.fill(x - half, y + half, x + half + 1, y + half + 1, argb);
		graphics.fill(x - half, y - half, x - half + 1, y + half + 1, argb);
		graphics.fill(x + half, y - half, x + half + 1, y + half + 1, argb);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (CUES.isEmpty() && SHOTS.isEmpty() || player == null || minecraft.level == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float yaw = player.getViewYRot(partial);
		Vec3 eye = player.getEyePosition(partial);
		shots(graphics, minecraft, eye, yaw, partial, w, h);
		LivingEntity locked = LockOnClient.locked();
		// the lock's mark this frame (drawn before the crosshair, so before this), if it's on the screen; off it (or behind
		// you), the near mark sits round the crosshair instead
		boolean onScreen = locked != null && LockOnClient.markX >= 0 && LockOnClient.markY >= 0 && LockOnClient.markX < w
			&& LockOnClient.markY < h;
		boolean sense = IncomingBlowsClient.sense.test(player);
		float[] xs = new float[DOTS], ys = new float[DOTS];
		for (Cue cue : CUES) {
			Entity attacker = minecraft.level.getEntity(cue.attacker());
			if (attacker == null) {
				continue;
			}
			float elapsed = now - cue.start() + partial;
			float share = Mth.clamp(elapsed / cue.ticks(), 0.0F, 1.0F);
			Guard.Shown shown = player.getAttached(Guard.SHOWN);
			int keen = shown != null ? shown.keen() : 0;
			// (Andy's pick p1) the gold window by how close your guard's line is to the blow's: whole, shorter, or none
			int perfect = Guard.perfectTicks(Guard.PERFECT_TICKS[keen], apart(player, cue));
			boolean landed = elapsed >= cue.ticks();
			// once it met your guard: how, and how long ago
			float since = cue.met >= 0 ? now - cue.metAt + partial : -1.0F;
			// the parry window (Andy's accessibility pick b2, 2026-12-19: an unblockable blow shows its window too, since a
			// parry is its only answer short of a dodge)
			boolean window = cue.met < 0 && !landed && !cue.heavy() && perfect > 0 && cue.ticks() - elapsed <= perfect;
			int rgb;
			if (cue.met >= 0) {
				rgb = metColor(cue.met);
			} else if (cue.heavy()) {
				rgb = RED;
			} else if (window) {
				rgb = GOLD;
			} else if (cue.yellow()) {
				// can't be blocked: parry it in the window or dodge it
				rgb = YELLOW;
			} else {
				rgb = WHITE;
			}
			rgb = CombatColours.shown(rgb);
			// (the Flashes setting on Soft or Off: the landed cue holds steady, and a pulse beats no faster than about three
			// times a second)
			int alpha = cue.met >= 0 ? Math.round(255.0F * Mth.clamp(1.0F - since / MET_TICKS, 0.0F, 1.0F))
				: landed ? (FlashSettings.tamed() || ((int) elapsed & 1) == 0 ? 255 : 90) : Math.round(Mth.lerp(share, 220.0F, 255.0F));
			// a second blow close behind another pulses: a dot bigger every other beat, and a ring round the middle one
			boolean pulse = cue.met < 0 && !landed && second(cue) && FlashSettings.blinkLit((long) elapsed, PULSE_PERIOD / 2);
			// the blow's line shape, as far as it has gathered beside the star (none: the dots stay as they are); a player's
			// swing, its line told, gathers as it comes
			float form = TellShapeParticle.formed(cue.attacker(), partial);
			int line = TellShapeParticle.line(cue.attacker());
			if (form < 0.0F && cue.line != IncomingBlows.NO_LINE) {
				line = cue.line;
				form = Mth.clamp((share - TOLD_FORM_FROM) / (TOLD_FORM_TO - TOLD_FORM_FROM), 0.0F, 1.0F);
			}
			if (cue.met >= 0 && form >= 0.0F) {
				// met: the shape stands whole
				form = 1.0F;
			}
			float[][] shape = form < 0.0F ? null : line == GuardStances.HIGH ? UP : line == GuardStances.LOW ? DOWN : ACROSS;
			// (Andy's picks c1-c7, 2026-12-22) a blow from anyone in view draws its swing's path on them; blows from off the
			// screen keep the edge glow
			float[][] arc = arcPoints(attacker, eye, cue.path != null ? cue.path : SwingPaths.onLine(cue.blowLine(), com.jaymospowers.combat.Sides.RIGHT),
				partial, w, h);
			if (arc != null) {
				int solidFrom = cue.ticks() - AttackTells.SHAPE_SOLID;
				float faint = cue.met >= 0 || landed || elapsed >= solidFrom ? 1.0F
					: Mth.lerp(Mth.clamp(elapsed / Math.max(1, solidFrom), 0.0F, 1.0F), ARC_FAINT_START, ARC_FAINT_END);
				drawArc(graphics, arc, rgb, Math.round(alpha * faint), window, cue.yellow() && cue.met < 0, pulse, cue.met, since);
				if (sense && cue.met < 0) {
					// (a danger sense still flashes and crackles at the edge it's toward)
					float[] way = way(attacker, eye, yaw, partial, w, h);
					long seed = cue.attacker() * 31L + cue.start() + (long)(elapsed / Math.max(BOLT_FLICKER, FlashSettings.tamed() ? FlashSettings.SOFT_HALF_TICKS : 0));
					atEdge(graphics, xs, ys, null, way[0], way[1], w, h, share, 0.0F, rgb, alpha, pulse, window, elapsed, seed, -1, -1.0F);
				}
				continue;
			}
			if (locked != null && locked.getId() == cue.attacker() && (MARK_ON_LOCK || !onScreen)) {
				// its told line from the start, whole and at full strength (a line not known shows as the middle one)
				int near = cue.line != IncomingBlows.NO_LINE ? cue.line : form < 0.0F ? GuardStances.MID : line;
				int strength = cue.met >= 0 || landed ? alpha : 255;
				if (!arrowsWarn(cue.attacker(), onScreen)) {
					nearMark(graphics, near, rgb, Math.round(strength * (pulse ? 0.4F : 1.0F)), onScreen, window, cue.yellow() && cue.met < 0, w, h);
				}
			} else {
				float[] way = way(attacker, eye, yaw, partial, w, h);
				// (the Flashes setting on Soft or Off: the lightning holds each shape longer)
				long seed = cue.attacker() * 31L + cue.start() + (long)(elapsed / Math.max(BOLT_FLICKER, FlashSettings.tamed() ? FlashSettings.SOFT_HALF_TICKS : 0));
				atEdge(graphics, xs, ys, shape, way[0], way[1], w, h, cue.met >= 0 ? 1.0F : share, form, rgb, alpha, pulse, window, elapsed,
					sense && cue.met < 0 ? seed : -1L, cue.met, since);
			}
		}
	}

	/**
	 * How far your guard's line is from {@code cue}'s blow (Andy's pick p1: {@link Guard#apart}): 0 on its line, 1 beside
	 * it, 2 opposite, a shield in hand taken into account as the server does.
	 */
	private static int apart(LocalPlayer player, Cue cue) {
		net.minecraft.world.item.ItemStack held = player.getUseItem();
		if (com.jaymospowers.combat.Sides.greatShield(held) || com.jaymospowers.combat.Sides.poleaxe(held)) {
			return 0;
		}
		int flicked = com.jaymospowers.combat.Sides.of(player);
		int guard = com.jaymospowers.combat.Sides.valid(flicked) ? com.jaymospowers.combat.Sides.line(flicked)
			: GuardStances.lineOf(GuardStances.stance(player));
		int apart = Guard.apart(guard, cue.blowLine());
		return com.jaymospowers.combat.Sides.smallShield(held) ? Math.max(0, apart - 1) : apart;
	}

	/**
	 * The points (on the screen) of {@code path} drawn on {@code attacker} as you see them, from where the blade starts to
	 * where it ends; null when the attacker isn't in view (its blow keeps the edge glow then). The path is laid round their
	 * chest, {@link #ARC_RADIUS_SHARE} of their height out, in the upright facing you: a cut sweeps from its start, out
	 * toward you at its middle (higher for a high blow, lower for a low one), to its end; a thrust is a short dart from its
	 * hand's side into their middle ({@link SwingPaths}'s clock: 0 up, 90 their right).
	 */
	private static float @org.jspecify.annotations.Nullable [][] arcPoints(Entity attacker, Vec3 eye, SwingPaths.Path path, float partial, int w, int h) {
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		double height = attacker.getBbHeight();
		Vec3 chest = attacker.getPosition(partial).add(0.0, height * ARC_HEIGHT, 0.0);
		float[] middle = screen(camera, chest, w, h);
		if (middle == null || middle[0] < -ARC_MARGIN || middle[1] < -ARC_MARGIN || middle[0] > w + ARC_MARGIN || middle[1] > h + ARC_MARGIN) {
			return null;
		}
		Vec3 toward = eye.subtract(chest);
		if (toward.lengthSqr() < 1.0E-4) {
			return null;
		}
		toward = toward.normalize();
		Vec3 right = toward.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
		Vec3 up = right.cross(toward).normalize();
		double radius = Mth.clamp(height * ARC_RADIUS_SHARE, ARC_RADIUS_LEAST, ARC_RADIUS_MOST);
		Vec3 centre = chest.add(toward.scale(attacker.getBbWidth() * 0.5 + 0.1));
		Vec3[] along;
		if (path.thrust()) {
			Vec3 start = centre.add(clock(up, right, path.from()).scale(radius * THRUST_FROM));
			Vec3 end = centre.add(toward.scale(radius * THRUST_REACH));
			along = new Vec3[THRUST_POINTS];
			for (int i = 0; i < along.length; i++) {
				along[i] = start.lerp(end, i / (double) (along.length - 1));
			}
		} else {
			Vec3 from = clock(up, right, path.from()), to = clock(up, right, path.to());
			Vec3 mid = toward.add(up.scale(path.line() == GuardStances.HIGH ? ARC_LIFT : path.line() == GuardStances.LOW ? -ARC_LIFT : 0.0)).normalize();
			along = new Vec3[ARC_POINTS];
			for (int i = 0; i < along.length; i++) {
				double s = i / (double) (along.length - 1);
				Vec3 d = s < 0.5 ? slerp(from, mid, s * 2.0) : slerp(mid, to, (s - 0.5) * 2.0);
				// (flattened toward you, so a foe up close doesn't throw its middle past the camera)
				double in = d.dot(toward);
				d = d.subtract(toward.scale(in * (1.0 - ARC_DEPTH)));
				along[i] = centre.add(d.scale(radius));
			}
		}
		float[][] out = new float[along.length][];
		for (int i = 0; i < along.length; i++) {
			out[i] = screen(camera, along[i], w, h);
			if (out[i] == null) {
				return null;
			}
		}
		return out;
	}

	/** The way to {@code degrees} on a swinger's clock (0 up, 90 their right), from their {@code up} and {@code right}. */
	private static Vec3 clock(Vec3 up, Vec3 right, float degrees) {
		float a = degrees * Mth.DEG_TO_RAD;
		return up.scale(Mth.cos(a)).add(right.scale(Mth.sin(a)));
	}

	/** Part way ({@code t}) round from one way ({@code a}) to another ({@code b}), both of length one. */
	private static Vec3 slerp(Vec3 a, Vec3 b, double t) {
		double dot = Mth.clamp(a.dot(b), -1.0, 1.0);
		double angle = Math.acos(dot);
		if (angle < 1.0E-3) {
			return a.lerp(b, t).normalize();
		}
		double sin = Math.sin(angle);
		return a.scale(Math.sin((1.0 - t) * angle) / sin).add(b.scale(Math.sin(t * angle) / sin));
	}

	/** Where {@code point} is on a {@code w} by {@code h} screen ({@code {x, y}}), or null behind the camera. */
	private static float @org.jspecify.annotations.Nullable [] screen(Camera camera, Vec3 point, int w, int h) {
		Vec3 d = point.subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z < 0.05) {
			return null;
		}
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		double ox = -(d.x * left.x() + d.y * left.y() + d.z * left.z()) / z / (tan * w / h) * w / 2.0;
		double oy = -(d.x * up.x() + d.y * up.y() + d.z * up.z()) / z / tan * h / 2.0;
		return new float[] {(float)(w / 2.0 + ox), (float)(h / 2.0 + oy)};
	}

	/**
	 * The swing's path drawn on the screen along {@code points} (Andy's picks c1-c3): a thin streak in {@code rgb}, faint
	 * where the blade starts and full at its end, with an arrowhead there; on a faint dark edge. In the parry window
	 * ({@code window}) it's thicker; an unblockable blow ({@code doubled}) is two thin strokes; a second blow close behind
	 * ({@code pulse}) a pixel thicker. Once it met your guard ({@code result} 0 or more, {@code since} ticks ago): blocked or
	 * parried, a ring bursts from its head (two for a perfect parry); past the guard, it breaks and drops.
	 */
	private static void drawArc(GuiGraphicsExtractor graphics, float[][] points, int rgb, int alpha, boolean window, boolean doubled, boolean pulse,
		int result, float since) {
		if (alpha <= 2) {
			return;
		}
		int n = points.length;
		float t = result >= 0 ? Mth.clamp(since / MET_TICKS, 0.0F, 1.0F) : 0.0F;
		boolean broken = result == IncomingBlows.PAST;
		float[][] at = new float[n][2];
		for (int i = 0; i < n; i++) {
			float s = i / (float)(n - 1);
			at[i][0] = points[i][0];
			at[i][1] = points[i][1] + (broken ? BREAK_DROP * t * t * (0.4F + s) : 0.0F);
		}
		int thick = CueSize.px(window ? WINDOW_THICK : NEAR_THICK) + (pulse ? 1 : 0);
		int stroke = doubled ? Math.max(1, thick / 2) : thick;
		float apartPx = doubled ? stroke + 1.0F : 0.0F;
		for (int pass = 0; pass < 2; pass++) {
			boolean edge = pass == 0;
			for (int i = 0; i < n - 1; i++) {
				if (broken && i % 3 == 2) {
					continue;
				}
				float s = (i + 1) / (float)(n - 1);
				int a = Math.round(alpha * Mth.lerp(s, ARC_TAIL, 1.0F));
				int argb = edge ? (a / 2) << 24 | SHADOW : Math.min(255, a) << 24 | rgb;
				int size = edge ? stroke + 2 : stroke;
				float dx = at[i + 1][0] - at[i][0], dy = at[i + 1][1] - at[i][1];
				float length = Mth.sqrt(dx * dx + dy * dy);
				float nx = length > 0.01F ? -dy / length : 0.0F, ny = length > 0.01F ? dx / length : 0.0F;
				for (int k = doubled ? -1 : 0; k <= (doubled ? 1 : 0); k += 2) {
					float ox = nx * apartPx * 0.5F * k, oy = ny * apartPx * 0.5F * k;
					line(graphics, Math.round(at[i][0] + ox), Math.round(at[i][1] + oy), Math.round(at[i + 1][0] + ox), Math.round(at[i + 1][1] + oy),
						size, argb);
				}
			}
			// the arrowhead at the blade's end
			float[] tip = at[n - 1], back = at[Math.max(0, n - 3)];
			float dx = tip[0] - back[0], dy = tip[1] - back[1];
			float length = Mth.sqrt(dx * dx + dy * dy);
			if (length > 0.01F && !broken) {
				dx /= length;
				dy /= length;
				float head = CueSize.px(ARC_HEAD) + (window ? 1 : 0);
				int argb = edge ? (alpha / 2) << 24 | SHADOW : Math.min(255, alpha) << 24 | rgb;
				int size = edge ? thick + 2 : thick;
				for (int k = -1; k <= 1; k += 2) {
					float c = Mth.cos(ARC_HEAD_ANGLE), sn = Mth.sin(ARC_HEAD_ANGLE) * k;
					float wx = -(dx * c - dy * sn), wy = -(dx * sn + dy * c);
					line(graphics, Math.round(tip[0]), Math.round(tip[1]), Math.round(tip[0] + wx * head), Math.round(tip[1] + wy * head), size, argb);
				}
			}
		}
		if (result >= 0 && !broken) {
			// the ring bursts out from its head and fades
			float out = 1.0F - (1.0F - t) * (1.0F - t);
			int half = Math.round(Mth.lerp(out, MET_RING_START, MET_RING_END));
			int x = Math.round(at[n - 1][0]), y = Math.round(at[n - 1][1]);
			ring(graphics, x, y, half + 1, alpha / 2 << 24 | SHADOW);
			ring(graphics, x, y, half, alpha << 24 | rgb);
			if (result == IncomingBlows.PERFECT) {
				ring(graphics, x, y, Math.round(half * 1.5F), alpha << 24 | CombatColours.shown(GOLD));
			}
		}
	}

	/** The colour a cue turns once its blow met your guard. */
	private static int metColor(int result) {
		return switch (result) {
			case IncomingBlows.PAST -> RED;
			case IncomingBlows.PARRIED -> GOLD;
			case IncomingBlows.PERFECT -> WHITE;
			default -> STEEL;
		};
	}

	/**
	 * How the blow met your guard, on the cue's dots at ({@code xs}, {@code ys}), {@code since} ticks ago ({@code result}
	 * below 0: it hasn't): past the guard, they fly apart and drop; blocked or parried, a ring bursts out round them (two
	 * for a perfect parry, the outer gold).
	 */
	private static void met(GuiGraphicsExtractor graphics, float[] xs, float[] ys, int result, float since, int rgb, int alpha) {
		if (result < 0 || alpha <= 2) {
			return;
		}
		float cx = 0.0F, cy = 0.0F;
		for (int i = 0; i < DOTS; i++) {
			cx += xs[i] / DOTS;
			cy += ys[i] / DOTS;
		}
		float t = Mth.clamp(since / MET_TICKS, 0.0F, 1.0F);
		float out = 1.0F - (1.0F - t) * (1.0F - t);
		if (result == IncomingBlows.PAST) {
			// the shape breaks: its dots thrown out from its middle and falling
			for (int i = 0; i < DOTS; i++) {
				float dx = xs[i] - cx, dy = ys[i] - cy;
				float length = Mth.sqrt(dx * dx + dy * dy);
				float ux = length > 0.01F ? dx / length : 0.0F, uy = length > 0.01F ? dy / length : -1.0F;
				xs[i] += ux * BREAK_SPREAD * out;
				ys[i] += uy * BREAK_SPREAD * out + BREAK_DROP * t * t;
			}
			return;
		}
		// the ring bursts out from the shape and fades
		int half = Math.round(Mth.lerp(out, MET_RING_START, MET_RING_END));
		int x = Math.round(cx), y = Math.round(cy);
		ring(graphics, x, y, half + 1, alpha / 2 << 24 | SHADOW);
		ring(graphics, x, y, half, alpha << 24 | rgb);
		if (result == IncomingBlows.PERFECT) {
			ring(graphics, x, y, Math.round(half * 1.5F), alpha << 24 | CombatColours.shown(GOLD));
		}
	}

	/**
	 * The cue round the lock mark ({@link LockOnClient#markX}), or round the crosshair when that's off the screen
	 * ({@code onLock} false): a semicircle under it for a low blow, over it for a high one, a short line through it for a
	 * middle one, in {@code rgb} on a faint dark edge; thicker in the parry window ({@code window}), two strokes for an
	 * unblockable blow ({@code doubled}).
	 */
	private static void nearMark(GuiGraphicsExtractor graphics, int line, int rgb, int alpha, boolean onLock, boolean window, boolean doubled,
		int w, int h) {
		if (alpha <= 2) {
			return;
		}
		int mx = onLock ? LockOnClient.markX : w / 2, my = onLock ? LockOnClient.markY : h / 2;
		int[][][] mark = mark(line, onLock, window, doubled);
		int[][] shape = mark[0], edge = mark[1];
		int edgeArgb = alpha / 2 << 24 | SHADOW, argb = Math.min(255, alpha) << 24 | rgb;
		for (int[] p : edge) {
			graphics.fill(mx + p[0], my + p[1], mx + p[0] + 1, my + p[1] + 1, edgeArgb);
		}
		for (int[] p : shape) {
			graphics.fill(mx + p[0], my + p[1], mx + p[0] + 1, my + p[1] + 1, argb);
		}
	}

	/**
	 * The mark for {@code line} round the lock ({@code onLock}) or the crosshair, in the parry window ({@code window}) or
	 * not, one stroke or two ({@code doubled}): {@code {pixels, dark edge}}.
	 */
	private static int[][][] mark(int line, boolean onLock, boolean window, boolean doubled) {
		// (the Blow warning size setting, CueSize: every length and thickness grows with it)
		int size = CueSize.size();
		int key = ((size * 4 + line + 1) * 8) + (onLock ? 4 : 0) + (window ? 2 : 0) + (doubled ? 1 : 0);
		return MARKS.computeIfAbsent(key, k -> {
			int thick = CueSize.px(doubled ? (window ? WINDOW_THICK / 2 : DOUBLE_THICK) : window ? WINDOW_THICK : NEAR_THICK);
			java.util.LinkedHashSet<Long> set = new java.util.LinkedHashSet<>();
			int strokes = doubled ? 2 : 1;
			for (int s = 0; s < strokes; s++) {
				int out = s * (thick + 1);
				if (line == GuardStances.HIGH || line == GuardStances.LOW) {
					arc(set, line == GuardStances.LOW, CueSize.px(onLock ? NEAR_RADIUS : CROSS_RADIUS) + out, thick);
				} else {
					midLine(set, CueSize.px(onLock ? NEAR_HALF_LINE : CROSS_HALF_LINE), CueSize.px(onLock ? NEAR_DOT_GAP : CROSS_GAP), out, thick);
				}
			}
			int[][] shape = unpack(set);
			return new int[][][] {shape, edgeOf(shape)};
		});
	}

	/** Adds the semicircle's pixels to {@code set}: {@code radius} out and {@code thick} thick, under the mark ({@code low}) or over it. */
	private static void arc(java.util.Set<Long> set, boolean low, int radius, int thick) {
		for (int r = radius; r < radius + thick; r++) {
			for (int a = 0; a <= 180; a++) {
				double t = Math.toRadians(a);
				int x = (int) Math.round(r * Math.cos(t));
				int y = (int) Math.round(r * Math.sin(t)) * (low ? 1 : -1);
				set.add(pack(x, y));
			}
		}
	}

	/**
	 * Adds the middle line's pixels to {@code set}: {@code thick} thick, from {@code down} pixels below the mark's middle,
	 * leaving {@code gap} clear each side of the middle.
	 */
	private static void midLine(java.util.Set<Long> set, int half, int gap, int down, int thick) {
		for (int y = down; y < down + thick; y++) {
			for (int x = -half; x <= half; x++) {
				if (Math.abs(x) > gap) {
					set.add(pack(x, y));
				}
			}
		}
	}

	/** The pixels round {@code shape} (touching it, corners too) that aren't part of it: its dark edge. */
	private static int[][] edgeOf(int[][] shape) {
		java.util.Set<Long> in = new java.util.HashSet<>();
		for (int[] p : shape) {
			in.add(pack(p[0], p[1]));
		}
		java.util.LinkedHashSet<Long> out = new java.util.LinkedHashSet<>();
		for (int[] p : shape) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					long k = pack(p[0] + dx, p[1] + dy);
					if (!in.contains(k)) {
						out.add(k);
					}
				}
			}
		}
		return unpack(out);
	}

	private static long pack(int x, int y) {
		return (long) x << 32 | y & 0xFFFFFFFFL;
	}

	private static int[][] unpack(java.util.Set<Long> set) {
		int[][] out = new int[set.size()][];
		int i = 0;
		for (long k : set) {
			out[i++] = new int[] {(int) (k >> 32), (int) k};
		}
		return out;
	}

	/**
	 * The side of the screen the attacker's weapon hand is on as you see it: 1 your right, -1 your left (their main arm,
	 * from the way their head faces, against the camera's left).
	 */
	static int weaponSide(Entity attacker, float partial) {
		float headYaw = attacker instanceof LivingEntity living ? living.getYHeadRot() : attacker.getYRot();
		Vec3 facing = Vec3.directionFromRotation(0.0F, headYaw);
		boolean right = !(attacker instanceof LivingEntity body) || body.getMainArm() == HumanoidArm.RIGHT;
		// a body's right hand lies toward (facing.z, -facing.x)
		Vec3 hand = new Vec3(facing.z, 0.0, -facing.x).scale(right ? 1.0 : -1.0);
		Vector3fc left = Minecraft.getInstance().gameRenderer.mainCamera().leftVector();
		return hand.x * left.x() + hand.z * left.z() > 0.0 ? -1 : 1;
	}

	/**
	 * The way from the screen's middle to the edge {@code attacker}'s cue shows on ({@code {dx, dy}}, y down): toward
	 * where they stand on the screen, or by the compass (0 the top, clockwise; behind you the bottom) when they're off it
	 * or right in its middle.
	 */
	static float[] way(Entity attacker, Vec3 eye, float yaw, float partial, int w, int h) {
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		Vec3 d = attacker.getBoundingBox().getCenter().add(attacker.getPosition(partial).subtract(attacker.position())).subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z > 0.1) {
			double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
			double ox = -(d.x * left.x() + d.y * left.y() + d.z * left.z()) / z / (tan * w / h) * w / 2.0;
			double oy = -(d.x * up.x() + d.y * up.y() + d.z * up.z()) / z / tan * h / 2.0;
			double length = Math.sqrt(ox * ox + oy * oy);
			if (Math.abs(ox) <= w / 2.0 && Math.abs(oy) <= h / 2.0 && length > ON_SCREEN_MIDDLE) {
				return new float[] {(float)(ox / length), (float)(oy / length)};
			}
		}
		Vec3 to = attacker.getEyePosition(partial).subtract(eye);
		float bearing = (float) Math.toRadians(Math.toDegrees(Mth.atan2(to.z, to.x)) - 90.0 - yaw);
		return new float[] {Mth.sin(bearing), -Mth.cos(bearing)};
	}

	/**
	 * The cue at the screen's edge the way ({@code dx}, {@code dy}) meets: a soft glow in {@code rgb}, faint as it starts
	 * and full as the blow lands (stronger while it pulses), and the blow's arrow (upright) {@link #EDGE_SHAPE_IN} in from
	 * the edge as its line is known. {@code seed} 0 or more: a danger sense's cue, stronger, with the white flash as it
	 * starts and the lightning ({@code seed} picks its shape). {@code result} 0 or more: the blow met your guard
	 * {@code since} ticks ago, and the arrow shows how ({@link #met}). In the parry window ({@code window}) the arrow's dots
	 * swell as a pulse's do, as the mark thickens by the lock.
	 */
	private static void atEdge(GuiGraphicsExtractor graphics, float[] xs, float[] ys, float[][] shape, float dx, float dy, int w, int h,
		float share, float form, int rgb, int alpha, boolean pulse, boolean window, float elapsed, long seed, int result, float since) {
		boolean sense = seed >= 0L;
		float t = edge(dx, dy, w, h, 0.0F);
		float px = w / 2.0F + dx * t, py = h / 2.0F + dy * t;
		// a side edge, or the top or bottom
		boolean side = Math.abs(dx) * (h / 2.0F) > Math.abs(dy) * (w / 2.0F);
		float strength = alpha / 255.0F * Mth.lerp(share, VIGNETTE_START, 1.0F) * (pulse ? 1.4F : 1.0F);
		float depth = sense ? SENSE_DEPTH : VIGNETTE_DEPTH;
		// (the Blow warning size setting strengthens the glow by its share, CueSize)
		vignette(graphics, px, py, side, dx, dy, w, h, rgb, Math.min(255, Math.round((sense ? SENSE_ALPHA : VIGNETTE_ALPHA) * strength * CueSize.scale())), depth);
		if (sense) {
			if (elapsed < FLASH_TICKS) {
				// (the Flashes setting: at most two-thirds on Soft, none on Off)
				vignette(graphics, px, py, side, dx, dy, w, h, WHITE, FlashSettings.flashAlpha(Math.round(FLASH_ALPHA * (1.0F - elapsed / FLASH_TICKS))), depth);
			}
			bolts(graphics, px, py, side, dx, dy, w, h, rgb, Math.round(BOLT_ALPHA * Math.min(1.0F, strength + 0.3F)), depth, seed);
		}
		if (shape != null && form > 0.0F) {
			float ts = edge(dx, dy, w, h, EDGE_SHAPE_IN);
			float sx = w / 2.0F + dx * ts, sy = h / 2.0F + dy * ts;
			for (int i = 0; i < DOTS; i++) {
				xs[i] = sx + shape[i][0] * SHAPE_GAP;
				ys[i] = sy + shape[i][1] * SHAPE_GAP;
			}
			met(graphics, xs, ys, result, since, rgb, Math.round(alpha * form));
			dots(graphics, xs, ys, rgb, Math.round(alpha * form), pulse || window);
		}
	}

	/**
	 * A soft glow at the screen's edge round ({@code px}, {@code py}) on it: strongest at the edge, fading in toward the
	 * middle over {@code depth} (share of the smaller side) and along the edge either way over {@link #VIGNETTE_LENGTH},
	 * an oval's half. {@code side}: a side edge (the right one if {@code dx} is above 0), else the bottom if {@code dy} is.
	 */
	static void vignette(GuiGraphicsExtractor graphics, float px, float py, boolean side, float dx, float dy, int w, int h, int rgb, int alpha,
		float depth) {
		if (alpha <= 2) {
			return;
		}
		int step = Math.max(1, Math.round(Math.min(w, h) * depth) / VIGNETTE_STEPS);
		float half = (side ? h : w) * VIGNETTE_LENGTH, along = side ? py : px;
		int limit = side ? h : w;
		for (int i = 0; i < VIGNETTE_STEPS; i++) {
			float in = (float) i / VIGNETTE_STEPS, k = 1.0F - in;
			int a = Math.round(Math.min(255, alpha) * k * k);
			if (a <= 1) {
				break;
			}
			float reach = half * Mth.sqrt(1.0F - in * in);
			int o = side ? (dx > 0.0F ? w - (i + 1) * step : i * step) : (dy > 0.0F ? h - (i + 1) * step : i * step);
			for (int c = -VIGNETTE_CELLS; c < VIGNETTE_CELLS; c++) {
				float mid = (c + 0.5F) / VIGNETTE_CELLS;
				int cell = Math.round(a * (1.0F - mid * mid));
				int lo = Mth.clamp(Math.round(along + reach * c / VIGNETTE_CELLS), 0, limit);
				int hi = Mth.clamp(Math.round(along + reach * (c + 1) / VIGNETTE_CELLS), 0, limit);
				if (cell <= 1 || hi <= lo) {
					continue;
				}
				if (side) {
					graphics.fill(o, lo, o + step, hi, cell << 24 | rgb);
				} else {
					graphics.fill(lo, o, hi, o + step, cell << 24 | rgb);
				}
			}
		}
	}

	/**
	 * Lightning crackling in from the screen's edge at ({@code px}, {@code py}): {@link #BOLTS} jagged bolts spread along
	 * the glow, each a white core on a {@code rgb} edge, reaching in most of its {@code depth}; {@code seed} their shape.
	 */
	static void bolts(GuiGraphicsExtractor graphics, float px, float py, boolean side, float dx, float dy, int w, int h, int rgb, int alpha,
		float depth, long seed) {
		Random random = new Random(seed);
		float reach = Math.min(w, h) * depth * BOLT_REACH, half = (side ? h : w) * VIGNETTE_LENGTH, along = side ? py : px;
		int outer = Math.min(255, alpha) << 24 | rgb, core = Math.min(255, alpha) << 24 | WHITE;
		for (int b = 0; b < BOLTS; b++) {
			float start = along + (b - (BOLTS - 1) / 2.0F) * half * 0.55F + (random.nextFloat() - 0.5F) * half * 0.2F;
			float length = reach * (0.6F + 0.4F * random.nextFloat());
			float a0 = start, i0 = 0.0F;
			for (int k = 1; k <= BOLT_KINKS; k++) {
				float i1 = length * k / BOLT_KINKS;
				float a1 = a0 + (random.nextFloat() - 0.5F) * 2.0F * BOLT_JAG;
				int x0 = boltX(side, dx, w, a0, i0), y0 = boltY(side, dy, h, a0, i0);
				int x1 = boltX(side, dx, w, a1, i1), y1 = boltY(side, dy, h, a1, i1);
				line(graphics, x0, y0, x1, y1, 2, outer);
				line(graphics, x0, y0, x1, y1, 1, core);
				a0 = a1;
				i0 = i1;
			}
		}
	}

	/** A bolt's point {@code along} the edge, {@code in} from it, on the screen. */
	private static int boltX(boolean side, float dx, int w, float along, float in) {
		return Math.round(side ? (dx > 0.0F ? w - 1 - in : in) : along);
	}

	private static int boltY(boolean side, float dy, int h, float along, float in) {
		return Math.round(side ? along : (dy > 0.0F ? h - 1 - in : in));
	}

	/** A line of {@code size}-pixel squares from ({@code x0}, {@code y0}) to ({@code x1}, {@code y1}). */
	private static void line(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int size, int argb) {
		int n = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		int off = size / 2;
		for (int j = 0; j <= n; j++) {
			int x = x0 + (x1 - x0) * j / n - off, y = y0 + (y1 - y0) * j / n - off;
			graphics.fill(x, y, x + size, y + size, argb);
		}
	}

	/** How far from the middle of a {@code w} by {@code h} screen the way ({@code dx}, {@code dy}) meets its edge {@code inset} in. */
	private static float edge(float dx, float dy, int w, int h, float inset) {
		float tx = Math.abs(dx) > 1.0E-4F ? (w / 2.0F - inset) / Math.abs(dx) : Float.MAX_VALUE;
		float ty = Math.abs(dy) > 1.0E-4F ? (h / 2.0F - inset) / Math.abs(dy) : Float.MAX_VALUE;
		return Math.min(tx, ty);
	}

	/** The cue's five dots, the middle one bigger, each on a dark edge; with {@code pulse}, a beat bigger and a ring round the middle. */
	private static void dots(GuiGraphicsExtractor graphics, float[] xs, float[] ys, int rgb, int alpha, boolean pulse) {
		int swell = pulse ? 1 : 0;
		for (int i = 0; i < DOTS; i++) {
			int x = Math.round(xs[i]) - DOT_SIZE / 2, y = Math.round(ys[i]) - DOT_SIZE / 2;
			int middle = (i == DOTS / 2 ? 1 : 0) + swell;
			graphics.fill(x - 1 - middle, y - 1 - middle, x + DOT_SIZE + 1 + middle, y + DOT_SIZE + 1 + middle, alpha << 24 | SHADOW);
			graphics.fill(x - middle, y - middle, x + DOT_SIZE + middle, y + DOT_SIZE + middle, alpha << 24 | rgb);
			if (pulse && i == DOTS / 2) {
				ring(graphics, x + DOT_SIZE / 2, y + DOT_SIZE / 2, DOT_SIZE / 2 + middle + RING, alpha << 24 | rgb);
			}
		}
	}
}
