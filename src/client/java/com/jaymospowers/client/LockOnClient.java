package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.core.LockOnRegions.Region;
import com.jaymospowers.core.wounds.BodyPlan;
import java.util.List;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.45, Andy's NOEA picks) Lock-on, the client half, for everyone (Andy: "make lock on middle mouse, and it should
 * work across the board"). Middle mouse locks onto the living thing nearest the crosshair within {@link LockOn#RANGE}
 * blocks that he can see, and sends its id to the server ({@link LockOn.Packet}); out of sight for a moment, or past the
 * range, it lets go. While it holds the camera eases round to the target ({@link #EASE}), so whatever he aims (a power, a
 * bow, a blow) goes there, and a small dot is drawn on it.
 *
 * <p>Andy (2026-11-13): "scrolling should pick the seperate regions you can target on the body (head, legs, limbs) and you
 * swap lock on targets now by having them right on your crosshair when you activate middle mouse". So while locked the
 * scroll wheel moves the aim down the body (scroll down) or up it (scroll up) through the target's regions
 * ({@link LockOnRegions}: head, torso, arms, legs, as its body has them); the camera eases onto that region, the dot
 * sits on it with its name under it, and the server lands his hits there. Middle mouse while locked swaps to whatever
 * living thing is right on the crosshair ({@link #onCrosshair}), or lets go if nothing else is. To get another one onto the
 * crosshair the camera stops easing while he turns it himself ({@link #FREE_LOOK_TICKS}).
 *
 * <p>Andy (2026-12-01): "locking on to anyone, and outside of combat mode, the lock on is a single small dot, only to signify
 * what you are looking at, from there you can greet antagonize or compliment npcs and humanoids you encounter". Out of Combo
 * Clash's combat mode the lock is the social one ({@link #soft}): a small dot on them instead of the bracket, and nothing of a
 * fight's lock: {@link #locked} and the server's {@code LockOn.target} say no one, so no locked swings, side-step, region aim or
 * skill bar. The camera still keeps to them. The scroll wheel is then Kingdoms' to pick what to say ({@link #softScroll}).
 * A lock on a monster, or on anyone set on a fight, puts combat mode on as before ({@link #fightLock}), and the lock is the
 * fight's again.
 * <p>Andy (2026-12-15): "the lock on dot, should go red when in combat mode, and white otherwise, i always lose track of what
 * mode im in". The dot's own colour tells the mode and nothing else (his picks): white out of combat mode, where Kingdoms'
 * tint for how tense they are with you is on its outline only ({@link #dotEdge}); in combat mode a red dot
 * ({@link #FIGHT_DOT}) and no bracket.
 * <p>Andy (2026-12-01): "even in combat mode, the lock on changes to a dot if you are unseen by the target, so that when you
 * get close you get the stealth takedown/kill prompt": a fight's lock on one who hasn't seen you ({@code LockOn#unseen}) was
 * drawn as the dot instead of the bracket. With no bracket any more, that difference is gone (a stealth kill still shows
 * its own prompt).
 * <p>Andy (2026-12-03): "Hails should not lock your view on that character after you manually look away, it should instead
 * just leave that lock, and return to your fov. only for the lock on, and it should kick in 1.5s after looking away now".
 * Once he turns the camera off the one the social lock holds (out of the deadzone, {@link #DEADZONE_DEGREES}), the camera stays his and isn't eased
 * back. (It let go after three seconds of that, till 2026-12-31.)
 * <p>Andy (Vanilla+, 2026-12-12, then for Reason too): "No more view dragging outside a small deadzone from your target, in
 * this clip im expeirencing an inability to hit who im looking at because of an old lockon. looking away should break the
 * lock, while it stays magnetic within the deadzone". The lock only pulls the camera while the crosshair is within
 * {@link #DEADZONE_DEGREES} of the point it aims at, or on the target's body ({@link #inDeadzone}). Turn the camera out of
 * that by hand and a fight's lock gives you a moment to turn back. The social lock never pulls you back either. A target that moves out of the deadzone by itself, while your hand is
 * still, is still followed: only your own turning breaks it.
 * <p>Andy (2026-12-18): "outside combat mode, holding middle mouse should put you in hails mode, bringing the dot on screen
 * while you hold, and the dot magnetizes to whatever you can hail, it floats within a 30% deadzone of the crosshair, and moves
 * if you drag your fov". Out of combat mode the key is held, not pressed ({@link HailKey}): a white dot shows at the
 * crosshair and snaps to the nearest one you can hail ({@link #hailable}, within {@link #HAIL_RANGE}) inside a circle round
 * the crosshair {@link #ZONE_SHARE} of the screen wide, gliding over ({@link #GLIDE_MS}) and keeping to the one it's on
 * until another is clearly nearer ({@link #STICK}). Whoever it rests on is held by the social lock at once, so Kingdoms'
 * wheel stands beside the dot while you hold; letting go keeps them held (nobody under the dot, nothing is). A quick tap
 * is a short hold; with nobody to hail in the zone, a tap on a monster near the crosshair locks it and turns combat mode
 * on as before. The social lock never pulls the camera now: the dot follows them across the screen as you turn. It holds through grates, glass and a thin wall
 * ({@code HailSight}); behind a wall, where you can't see them, the dot is a hollow ring. Combat mode is as it was.
 * <p>Andy (2026-12-20): "instead of the lockon dot the crosshair should magnetize to who you're fighting, only slightly so
 * you can still switch targets". There's no lock in combat mode now: the key does nothing there, the wheel no longer locks
 * or steps between foes ({@link #combatScroll}), and any lock held as combat mode comes on lets go ({@link #letGo}, and
 * {@link #ease} each tick). The crosshair is pulled a little toward whoever you last struck at instead
 * ({@code combat.AimPull}). Out of combat mode the key is the hail dot only: a tap on a monster no longer locks it (a hit
 * is what starts a fight now).
 * <p>Andy (2026-12-21): "you should still be able to lock onto whoever is on your crosshair, the magnetism doesnt feel
 * good, unless you are mid swing". The lock is back: in combat mode the key locks whoever is on the crosshair (or near it),
 * and a lock held as combat mode comes on stays; out of it, a tap with nobody to hail under the dot but a foe near the
 * crosshair locks that foe and puts combat mode on ({@code FightingClient#engage}), as before. The pull
 * ({@code AimPull}) works only mid-swing, and never while a lock holds. The wheel still locks nothing in combat mode.
 * <p>Andy (2026-12-31): "Too often will i try to interact and it gets stuck ... i want the dot outside of combat to only
 * appear while holding the mmb, then after locking on a target it stays toggled until you use mmb again or escape or you
 * leave the conversation through talk." So looking away no longer lets the social lock go: the key again does
 * ({@link HailKey}), or Esc ({@link #escape}), or leaving a talk with them ({@link #letGoOf}, from Kingdoms). While they're
 * out of the zone they stay held but the hail leaves your mouse alone ({@link #attending}). It still ends by itself when
 * there's nobody left to talk to: they're dead, down or asleep, or haven't been able to hear you for {@link #UNHEARD_TICKS}.
 * Whom the dot is on is measured to their whole body on the screen, not the middle of it, so it takes someone you stand face
 * to face with. If combat mode comes on while you look away from the one held, they're let go, not fought.
 */
public final class LockOnClient {
	static final String KEY_NAME = "key.jaymospowers.lock_on";
	/** Only things this far round from where he looks can be locked (cosine of the angle). */
	static final double PICK_COSINE = 0.7;
	/** The camera closes this share of the gap a tick, at most {@link #MAX_TURN} degrees. */
	static final float EASE = 0.3F;
	static final float MAX_TURN = 25.0F;
	/** Ticks out of sight before he lets go (as the server's). */
	static final int BLIND_TICKS = LockOn.BLIND_TICKS;
	/** The colour of the picked region's name under combat mode's dot. */
	static final int COLOR = 0xFFFFE6A0;
	/**
	 * Andy (2026-12-02): "The limb target crosshair should fade 2s after selecting a target, this way it isnt visible the
	 * whole time getting in the way of cut fx and information from the enemy movements". The region's name stays this long
	 * (ms) after a target or a region is picked, then fades out over FADE_MS; a new pick shows it again.
	 */
	static final long SHOWN_MS = 2000L, FADE_MS = 400L;
	/**
	 * Andy (2026-12-08: "the lockon needs to go opaque or barely visible, as it is right now i cant tell when im locked
	 * because it disappears"): the bracket faded only to this much (a share of full), never out. The bracket is gone now (his
	 * 2026-12-15 pick: combat mode's lock is a solid red dot); the region's name still goes once it has faded this far.
	 */
	static final float FADED = 0.3F;
	/** He's turning the camera himself when it moved more than this many degrees in a tick that the ease didn't make. */
	static final float FREE_LOOK_DEGREES = 1.5F;
	/** After he turns it himself, the camera stays his for this many ticks before easing back onto the target. */
	static final int FREE_LOOK_TICKS = 10;
	/** While the camera is his, it's still turning by his hand when it moved more than this many degrees in a tick. */
	static final float HAND_STILL_DEGREES = 0.05F;
	/**
	 * The deadzone: the lock pulls the camera only while the crosshair is this many degrees from the point it aims at, or on
	 * the target's body. Turning out of it starts a grace period before the lock lets go.
	 */
	static final double DEADZONE_DEGREES = 18.0;
	/** A fight's lock lets go after he's looked away this many ticks. */
	static final int FIGHT_AWAY_TICKS = 15;
	/** The social lock lets go of one who hasn't been able to hear him (too far, or walls between) for this many ticks. */
	static final int UNHEARD_TICKS = 200;
	/**
	 * The server is told again whom the social lock holds every this many ticks. It drops a lock by itself (out of its sight
	 * for {@link #BLIND_TICKS}), and told only once, the dot stayed on someone the server said nothing about: no choices, for
	 * as long as it was held.
	 */
	static final int TELL_TICKS = 20;
	/** How far round a thing's box the crosshair may pass and still be "right on" it for a swap (blocks). */
	static final double CROSSHAIR_SLACK = 0.3;
	/** One step of the region per this much wheel (a notch is 1; smooth wheels and trackpads send parts of one). */
	static final double SCROLL_STEP = 1.0;
	/**
	 * Andy (2026-12-17): in combat mode the hotbar keeps still and "a notch locks onto the foe nearest your crosshair, and
	 * more notches step to the next foe (up to the right, down to the left)". How long after a scroll's lock (or its last
	 * step) more notches step between foes ({@link #stepUntil}); after that the wheel picks the body region, as any lock's does.
	 * Andy (2026-12-19, pick k5): in combat mode this is the only way the lock moves between foes; a big turn of the mouse
	 * no longer hands it on or lets it go ({@code FlickStanceClient}).
	 */
	static final long STEP_MS = 700L;
	/** How far round from the crosshair a scroll's lock looks for a foe (the cosine: the half in front). */
	static final double FOE_COSINE = 0.0;
	/**
	 * Combat mode's dot follows the body part it's on with this lag (milliseconds, the time constant): about two thirds of
	 * the way there in this long, all but there in three times it (Andy's pick k4, 2026-12-19: "catching up within about a
	 * tenth of a second").
	 */
	static final float STEADY_MS = 35.0F;
	/** Where combat mode's dot is drawn (gliding after the body part), on whom, and when it was last moved. */
	private static float steadyX = -1.0F, steadyY = -1.0F;
	private static int steadyFor = -1;
	private static long steadyAt;
	/** The lock's dot: its half size in pixels (a dot 3 across), white out of combat mode, red in it. */
	static final int DOT = 1;
	static final int DOT_COLOR = 0xFFFFFFFF, FIGHT_DOT = 0xFFFF3A2E;
	/** The dot's outline, so it shows on snow and sky. */
	static final int DOT_EDGE = 0x90000000;

	/** (Andy 2026-12-18) The hail zone: a circle round the crosshair this share of the screen's width across. */
	static final double ZONE_SHARE = 0.30;
	/** The hail dot snaps to those within this many blocks (Kingdoms' hail range, 12, and its slack). */
	static final double HAIL_RANGE = 14.0;
	/** Someone else takes the hail dot from the one it's on only when nearer the crosshair by this share of the zone's radius. */
	static final double STICK = 0.25;
	/** How far up a body the points are that the dot's distance to it is measured from (shares of its height). */
	private static final double[] BODY = {0.15, 0.5, 0.85};
	/** How long the hail dot glides from where it was onto someone new. */
	static final long GLIDE_MS = 100L;
	/**
	 * (Andy 2026-12-18, pick z3) Whom the hail dot snaps to: whoever the hail wheel opens for (a social lock's sort, {@link #social};
	 * Kingdoms' people, players, its folk, animals), awake, on their feet, and not set on a fight with you.
	 */
	public static Predicate<LivingEntity> hailable = LockOnClient::hailableByDefault;
	/**
	 * Whether this one has anything to say or hear at all. Kingdoms sets it to its people and animals: one of them in the zone
	 * is taken before a golem or an armour stand nearer the crosshair.
	 */
	public static Predicate<LivingEntity> speaks = e -> true;
	/** Whether a lock on this one may stay the social one (Kingdoms widens it to its own folk); a lock on anything else is a fight's. */
	public static Predicate<LivingEntity> social = LockOnClient::socialByDefault;
	/**
	 * Foes holding off to talk before a fight (the Z Fighter's words, {@code ZFighterWords}): a lock on one stays the social
	 * one, monster or not, so the hails wheel can answer him. By entity id; the server says when the words start and end.
	 */
	public static final java.util.Set<Integer> PARLEY = new java.util.HashSet<>();
	/**
	 * Andy (2026-12-08, busy-fighting picks): "Combat key lowers your guard". Locked on one of the people who is fighting
	 * you, turning combat mode off (its key, or the ] wheel's slot) lowers your guard to them: the lock is the social one
	 * again, so the hails wheel shows (Kingdoms offers only Stand down, Apologise and an offer then). By entity id, -1 for
	 * none; a swing, combat mode on again, or the lock moving to someone else raises it ({@code FightingClient}).
	 */
	public static int guardDown = -1;
	/** The social lock's dot outline for the one locked (Kingdoms: by how tense they are with you), 0 for the plain one. */
	public static ToIntFunction<LivingEntity> dotEdge = e -> 0;
	/** The scroll wheel while the lock is the social one (Kingdoms: what to say); true when it took the scroll. */
	public static DoublePredicate softScroll = y -> false;
	/**
	 * While this says so the social lock turns the camera after the one it holds, as a fight's does (Kingdoms: the study key
	 * held on a beast, {@code StudyClient}). Turning it by hand still takes it back.
	 */
	public static java.util.function.BooleanSupplier softFollow = () -> false;
	/**
	 * Andy (2026-12-09, Kingdoms' hail picks b2, f4): "the hail wheel works on anyone in earshot" while you're downed. Kingdoms
	 * sets {@code downedHails} so the lock-on key stays live for an awake downed player ({@code DownedKeysMixin}), and
	 * {@code hailWheelUp} says when its hail wheel is up for them, so a press of attack (pick) and of use (back) gets through
	 * to it. Both false without Kingdoms: downed, every key stays dead as ever.
	 */
	public static java.util.function.BooleanSupplier downedHails = () -> false, hailWheelUp = () -> false;
	/** Where the social lock's dot was last drawn on the screen (gui pixels), or -1 when it wasn't (Kingdoms puts its words beside it). */
	public static int dotX = -1, dotY = -1;
	/**
	 * Where the lock's mark was last drawn on the screen (gui pixels), whatever it looks like, or -1 when it wasn't (the one
	 * locked behind the camera, or no lock): the incoming-blow cue forms its arrow round it ({@code IncomingBlowsClient}).
	 */
	public static int markX = -1, markY = -1;

	private static KeyMapping key;
	private static int locked = -1;
	/** (Andy 2026-12-18, 2026-12-31) The key out of combat mode: the hail dot out while it's down, a press to let go. */
	private static final HailKey HAIL = new HailKey();
	/** The one the social lock holds is in the zone (or the key is held): the hail's choices take the mouse. */
	private static boolean attending;
	/** Ticks since they could last hear him, ticks since the server was last told of them, and whether the lock was the social one last tick. */
	private static int unheard, told;
	private static boolean wasSoft;
	/** The social lock's one is behind a thin wall (heard, not seen): the dot is a hollow ring. */
	private static boolean throughWall;
	/** The hail dot's glide: onto whom, from where on the screen, since when; and where it was last drawn. */
	private static int glideFor = -1;
	private static float glideX, glideY, drawnX = -1.0F, drawnY = -1.0F;
	private static long glideAt;
	private static int blind;
	/** The region he picked (kept across a swap when the new target has it; the torso when it hasn't). */
	private static Region region = Region.TORSO;
	private static double wheel;
	/** Until when (milliseconds) the wheel steps between foes, not the body's regions ({@link #STEP_MS}). */
	private static long stepUntil;
	/** Where the ease left the camera last tick, and ticks the camera is still his own. */
	private static float easedYaw, easedPitch;
	private static boolean eased;
	private static int freeLook;
	/** Ticks he's been looking away from the one a fight's lock holds. */
	private static int away;
	/** The lock this side last made itself: one made another way (Kingdoms' Battle Stance) starts on the torso, as the server has it. */
	private static int lastLocked = -1;
	/** The target and region the bracket was last shown for, and when (ms) that pick was made. */
	private static int shownFor = -1;
	private static Region shownRegion;
	private static long shownAt;

	private LockOnClient() {
	}

	public static void init() {
		LockOn.clientTarget = player -> player == Minecraft.getInstance().player ? locked() : null;
		LockOn.clientRegion = player -> {
			LivingEntity target = player == Minecraft.getInstance().player ? locked() : null;
			return target == null ? Region.TORSO : LockOnRegions.fit(target, region);
		};
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping(KEY_NAME, InputConstants.Type.MOUSE, InputConstants.MOUSE_BUTTON_MIDDLE,
			JaymosPowersClient.CATEGORY));
		// (Andy, 2026-12-15) Kitchen's interact key leaves your fight's lock-on alone (no outline, no prompt), and outlines
		// nothing living in combat mode
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymospowers:interact_fighting",
			(java.util.function.Predicate<net.minecraft.world.entity.Entity>) e -> e.getId() == heldId());
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymospowers:interact_combat_mode",
			(java.util.function.BooleanSupplier) com.jaymospowers.client.fight.FightModeClient::active);
		ClientTickEvents.START_CLIENT_TICK.register(LockOnClient::input);
		ClientTickEvents.END_CLIENT_TICK.register(LockOnClient::ease);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("lock_on_marker"), LockOnClient::marker);
	}

	private static void release(boolean tell) {
		if (locked >= 0 && tell) {
			ClientPlayNetworking.send(new LockOn.Packet(-1, Region.TORSO.ordinal()));
		}
		locked = -1;
		throughWall = false;
		blind = 0;
		eased = false;
		freeLook = 0;
		away = 0;
		wheel = 0.0;
		stepUntil = 0L;
		attending = false;
		unheard = 0;
		told = 0;
		wasSoft = false;
	}

	/**
	 * Esc with no screen up ({@code HailEscapeMixin}; Andy, 2026-12-31): the hail lets go. True when that's all it does; one
	 * held off the screen, that you may have forgotten, is let go too, but the pause menu opens as ever.
	 */
	public static boolean escape() {
		boolean soft = soft();
		if (!soft && !HAIL.holding()) {
			return false;
		}
		boolean seen = HAIL.holding() || dotX >= 0;
		HAIL.stop();
		if (soft) {
			release(true);
		}
		return seen;
	}

	/** The social lock lets go of entity {@code id}, if it's them it holds (Kingdoms: you left a talk with them). */
	public static void letGoOf(int id) {
		if (softId() == id && id >= 0) {
			HAIL.stop();
			release(true);
		}
	}

	/**
	 * Whether the one the social lock holds is in the zone round the crosshair, or the key is held (Kingdoms: the hail's
	 * choices take the clicks and the wheel only then, so looking away from them your mouse does what it always does).
	 */
	public static boolean attending() {
		return attending && soft();
	}

	/** Combat mode came on (Andy, 2026-12-20): any lock held lets go, and the hail dot goes. */
	public static void letGo() {
		HAIL.stop();
		if (locked >= 0) {
			release(true);
		}
	}

	/** Locks onto {@code living} and tells the server (with the region picked). */
	private static void lock(LivingEntity living) {
		locked = living.getId();
		blind = 0;
		eased = false;
		freeLook = 0;
		away = 0;
		stepUntil = 0L;
		attending = true;
		unheard = 0;
		told = 0;
		wasSoft = false;
		lastLocked = locked;
		ClientPlayNetworking.send(new LockOn.Packet(locked, region.ordinal()));
	}

	/**
	 * The flintlock string's next foe ({@code client/armory/FlintlockStringClient}): the fight's lock moves onto
	 * {@code living}, or is taken up again on it if the shot killed the one held. Never the social lock.
	 */
	public static void lockOnto(LivingEntity living) {
		if (com.jaymospowers.client.fight.FightModeClient.off() || !living.isAlive()) {
			return;
		}
		lock(living);
	}

	/** The region picked, as the target's body has it. */
	public static Region region() {
		LivingEntity target = locked();
		return target == null ? Region.TORSO : LockOnRegions.fit(target, region);
	}

	/**
	 * (0.17.67) Who this player is locked onto for a fight, or null (the guard's lunge and timing bar). The social lock
	 * ({@link #soft}) is no one's here.
	 */
	public static @Nullable LivingEntity locked() {
		return soft() ? null : target(Minecraft.getInstance());
	}

	/** Who the lock is on, social or a fight's, or null. */
	public static @Nullable LivingEntity focused() {
		return target(Minecraft.getInstance());
	}

	/** Whether the lock held is the social one: out of combat mode. */
	public static boolean soft() {
		return locked >= 0 && com.jaymospowers.client.fight.FightModeClient.off();
	}

	/** The id of the one held by the social lock, or -1 (Kingdoms reads it). */
	public static int softId() {
		return soft() ? locked : -1;
	}

	/** The id of the one held by a fight's lock, or -1 (Kingdoms reads it). */
	public static int heldId() {
		return soft() ? -1 : locked;
	}

	/**
	 * Whether the lock is on someone it takes a fight to face: a monster, or anyone set on a fight just now. Combat
	 * mode goes on for it ({@code FightingClient}).
	 */
	public static boolean fightLock() {
		LivingEntity target = target(Minecraft.getInstance());
		Player self = Minecraft.getInstance().player;
		return target != null && !PARLEY.contains(target.getId()) && (!social.test(target)
			|| target.getId() != guardDown && target instanceof Mob mob && com.jaymospowers.fight.FightMode.fighting(mob));
	}

	/**
	 * Combat mode turned off by the player's hand: if the lock is a fight's only because the one held is set on a fight (one
	 * of the people, not a monster), the guard goes down to them ({@link #guardDown}). True if it did.
	 */
	public static boolean lowerGuard() {
		LivingEntity target = target(Minecraft.getInstance());
		if (target == null || PARLEY.contains(target.getId()) || !social.test(target)) {
			return false;
		}
		guardDown = target.getId();
		return true;
	}

	/** Whether the guard is down to the one the lock holds just now ({@link #guardDown}). */
	public static boolean guardLowered() {
		return guardDown >= 0 && guardDown == locked;
	}

	/** Whom the hail dot snaps to: one the social lock may hold, awake, up, and not fighting you (a talking foe, yes). */
	private static boolean hailableByDefault(LivingEntity e) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (PARLEY.contains(e.getId())) {
			return true;
		}
		return social.test(e) && !e.isSleeping() && !com.jaymospowers.core.wounds.Downed.isDowned(e)
			&& (player == null || !foe(player, e) || e.getId() == guardDown);
	}

	/** Without Kingdoms: people, villagers and their like, and anything that isn't a monster. */
	private static boolean socialByDefault(LivingEntity e) {
		return e instanceof Player || e instanceof AbstractIllager || e instanceof Witch || e instanceof AbstractPiglin || !(e instanceof Enemy);
	}

	private static @Nullable LivingEntity target(Minecraft minecraft) {
		if (locked < 0 || minecraft.level == null) {
			return null;
		}
		return minecraft.level.getEntity(locked) instanceof LivingEntity living ? living : null;
	}

	private static void input(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			if (locked >= 0) {
				release(false);
			}
			return;
		}
		boolean pressed = false;
		while (key.consumeClick()) {
			pressed = true;
		}
		boolean blocked = minecraft.gui.screen() != null || player.isSpectator();
		boolean calm = com.jaymospowers.client.fight.FightModeClient.off();
		// (Andy 2026-12-18, 2026-12-31) out of combat mode: hold for the hail dot (a tap is a short hold), again to let go.
		// (Turned away from the one held, a press is for whoever is in front now: it lets the old one go and starts afresh)
		switch (HAIL.tick(pressed, key.isDown(), calm && !blocked, attending ? locked : -1)) {
			case LET_GO -> release(true);
			case BEGIN -> {
				if (locked >= 0) {
					release(true);
				}
				begin(minecraft, player);
			}
			case SNAP -> snap(minecraft, player);
			case NOTHING -> {
			}
		}
		if (!pressed || blocked || calm) {
			return;
		}
		if (locked >= 0) {
			// another one right on the crosshair: the lock moves to it; nothing else there: it lets go
			LivingEntity next = onCrosshair(minecraft, player);
			if (next != null) {
				lock(next);
			} else {
				release(true);
			}
			return;
		}
		LivingEntity pick = pick(minecraft, player);
		if (pick != null) {
			// a fresh lock starts on the torso
			region = Region.TORSO;
			lock(pick);
		}
	}

	/**
	 * The hail key pressed out of combat mode with nobody held: the dot comes up and snaps at once. Nobody to hail in the
	 * zone, but a monster (or someone set on a fight) in it: that one is locked as before, and combat mode comes on for it.
	 */
	private static void begin(Minecraft minecraft, LocalPlayer player) {
		// (Andy, 2026-12-21: "you should still be able to lock onto whoever is on your crosshair") nobody to hail under the
		// dot, but a foe there: that one is locked, and combat mode comes on for it. (Only one in the dot's own zone: a foe
		// off to the side is no reason for the dot not to come up)
		if (snapTarget(minecraft, player, -1) == null) {
			LivingEntity foe = pick(minecraft, player);
			int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
			if (foe != null && foe(player, foe) && offCentre(minecraft, foe, w, h) <= zone(w)) {
				HAIL.stop();
				region = Region.TORSO;
				lock(foe);
				com.jaymospowers.client.fight.FightModeClient.engage();
				return;
			}
		}
		snap(minecraft, player);
	}

	/** While the hail key is held: the social lock goes to whoever the dot snaps to; with nobody else under it, it stays. */
	private static void snap(Minecraft minecraft, LocalPlayer player) {
		LivingEntity on = snapTarget(minecraft, player, locked);
		if (on != null && on.getId() != locked) {
			region = Region.TORSO;
			lock(on);
		}
	}

	/** The hail zone's radius on a screen {@code w} gui pixels wide. */
	private static double zone(int w) {
		return w * ZONE_SHARE / 2.0;
	}

	/**
	 * The one to hail nearest the crosshair on the screen inside the zone ({@link #ZONE_SHARE}), or null; {@code current}
	 * (the one the dot is on, or -1) keeps it unless someone else is nearer by {@link #STICK} of the zone's radius. One who
	 * can talk ({@link #speaks}) comes before anything that can't, and the one this press let go of isn't taken again.
	 */
	private static @Nullable LivingEntity snapTarget(Minecraft minecraft, LocalPlayer player, int current) {
		if (minecraft.level == null) {
			return null;
		}
		int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
		double radius = zone(w);
		Vec3 eye = player.getEyePosition();
		LivingEntity best = null, kept = null;
		double bestAt = Double.MAX_VALUE, keptAt = Double.MAX_VALUE;
		boolean shunnedThere = false;
		for (Entity entity : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(HAIL_RANGE + 2.0))) {
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()
				|| player.distanceTo(living) > HAIL_RANGE || !hailable.test(living)) {
				continue;
			}
			double at = offCentre(minecraft, living, w, h);
			if (at > radius || com.jaymospowers.core.HailSight.sight(player, living) == com.jaymospowers.core.HailSight.NONE) {
				continue;
			}
			if (living.getId() == HAIL.shunned()) {
				shunnedThere = true;
				continue;
			}
			// (two in line with the crosshair: the nearer)
			at += player.distanceTo(living) * 0.01 + (speaks.test(living) ? 0.0 : radius);
			if (living.getId() == current) {
				kept = living;
				keptAt = at;
			}
			if (at < bestAt) {
				best = living;
				bestAt = at;
			}
		}
		if (!shunnedThere) {
			HAIL.unshun();
		}
		return kept != null && keptAt <= bestAt + STICK * radius ? kept : best;
	}

	/**
	 * How far {@code living} shows from the middle of the screen (gui pixels): nothing with the crosshair on its body, else
	 * the nearest of its {@link #BODY} points. Measured to its middle alone, someone you stood right in front of was out of
	 * the zone while you looked them in the eye.
	 */
	private static double offCentre(Minecraft minecraft, LivingEntity living, int w, int h) {
		Camera camera = minecraft.gameRenderer.mainCamera();
		AABB box = living.getBoundingBox();
		Vec3 from = camera.position();
		Vector3fc forward = camera.forwardVector();
		// (past the range, for a camera behind his shoulder)
		if (box.clip(from, from.add(new Vec3(forward.x(), forward.y(), forward.z()).scale(LockOn.RANGE + 8.0))).isPresent()) {
			return 0.0;
		}
		Vec3 centre = box.getCenter();
		double least = Double.MAX_VALUE;
		for (double up : BODY) {
			least = Math.min(least, offCentre(minecraft, new Vec3(centre.x, box.minY + box.getYsize() * up, centre.z), w, h));
		}
		return least;
	}

	/** How far {@code point} shows from the middle of the screen (gui pixels), or the greatest distance if behind you. */
	private static double offCentre(Minecraft minecraft, Vec3 point, int w, int h) {
		double[] at = toScreen(minecraft.gameRenderer.mainCamera(), point, w, h);
		return at == null ? Double.MAX_VALUE : Math.hypot(at[0] - w / 2.0, at[1] - h / 2.0);
	}

	/** Where {@code point} shows on a screen {@code w} by {@code h} gui pixels, or null behind the camera. */
	private static double @Nullable [] toScreen(Camera camera, Vec3 point, int w, int h) {
		Vec3 d = point.subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z < 0.1) {
			return null;
		}
		double x = d.x * left.x() + d.y * left.y() + d.z * left.z();
		double y = d.x * up.x() + d.y * up.y() + d.z * up.z();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		return new double[] {w / 2.0 * (1.0 - x / z / (tan * w / h)), h / 2.0 * (1.0 - y / z / tan)};
	}

	/** The living thing (not the one locked) the crosshair is right on, nearest first, or null. */
	private static @Nullable LivingEntity onCrosshair(Minecraft minecraft, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(LockOn.RANGE));
		LivingEntity best = null;
		double bestAt = Double.MAX_VALUE;
		for (Entity entity : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(LockOn.RANGE))) {
			if (entity.getId() == locked || !(entity instanceof LivingEntity living) || !candidate(player, living)) {
				continue;
			}
			var hit = living.getBoundingBox().inflate(CROSSHAIR_SLACK).clip(eye, end);
			if (hit.isPresent()) {
				double at = hit.get().distanceToSqr(eye);
				if (at < bestAt) {
					best = living;
					bestAt = at;
				}
			}
		}
		return best;
	}

	/** The visible living thing nearest the crosshair. */
	private static @Nullable LivingEntity pick(Minecraft minecraft, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		LivingEntity best = null;
		double bestFacing = PICK_COSINE;
		for (Entity entity : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(LockOn.RANGE))) {
			if (!(entity instanceof LivingEntity living) || !candidate(player, living)) {
				continue;
			}
			Vec3 to = living.getBoundingBox().getCenter().subtract(eye);
			double facing = to.normalize().dot(look);
			if (facing > bestFacing) {
				best = living;
				bestFacing = facing;
			}
		}
		return best;
	}

	private static boolean candidate(LocalPlayer player, LivingEntity living) {
		if (!living.isAlive() || living.isSpectator() || living == player) {
			return false;
		}
		double distance = living.getBoundingBox().getCenter().distanceTo(player.getEyePosition());
		return distance <= LockOn.RANGE && distance > 1.0E-3 && player.hasLineOfSight(living);
	}

	/**
	 * The scroll wheel while locked: just after the wheel locked, notches step to the next foe; the social lock's wheel picks
	 * what to say. It no longer moves the aim over the target's body (Andy, 2026-12-20: each move aims at its own part).
	 * True when it took the scroll. Sneak + the wheel stays the stance's and the ledge grab's, and F + the wheel the
	 * guard's line ({@code GuardLineScroll}).
	 */
	public static boolean scroll(double yOffset) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		LivingEntity current = target(minecraft);
		// (0.18.57) Sneak + the wheel is the stance's (StanceScroll)
		if (current == null || player == null || yOffset == 0.0 || minecraft.gui.screen() != null || minecraft.options.keyShift.isDown()) {
			return false;
		}
		if (false) {
			// (Andy, 2026-12-18: "I would hold F and nothing happens") with the guard key held the wheel is the guard's
			// (GuardLineScroll), whichever of the two hooks on the wheel runs first
			return false;
		}
		if (soft()) {
			// no body regions to aim at out of a fight: the wheel picks what to say (Kingdoms), else the hotbar's
			return softScroll.test(yOffset);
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
		if (System.currentTimeMillis() < stepUntil) {
			// just locked by the wheel: the next foe along, to the right for a notch up, to the left for one down
			step(player, current, steps);
			return true;
		}
		// Andy (2026-12-20): "i want to remove scroll targeting of limbs, and replace it with each move having a target in
		// it's properties ... the multiple uses of the scroll wheel clutters combat and confuses players". The wheel no longer
		// moves the aim over the body (each move aims at its own part, LockOnRegions#moveRegion): it goes on as if
		// unlocked (in combat mode it does nothing; F + the wheel is the guard's line, GuardLineScroll)
		wheel = 0.0;
		return false;
	}

	/**
	 * From {@code CombatHotbarMixin}, the wheel turned in combat mode with nothing before it taking it (the hotbar keeps
	 * still there): with no lock, a notch locks onto the foe nearest the crosshair, and notches soon after step to the
	 * next foe ({@link #STEP_MS}). Sneak + the wheel stays the stance's and the ledge grab's.
	 */
	public static void combatScroll(double amount) {
		if (true) {
			// (Andy, 2026-12-20) no lock in combat mode: the wheel locks nothing (the hotbar still keeps still)
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (amount == 0.0 || player == null || minecraft.level == null || minecraft.gui.screen() != null || player.isSpectator()
			|| minecraft.options.keyShift.isDown() || target(minecraft) != null) {
			return;
		}
		LivingEntity foe = null;
		double best = FOE_COSINE;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		for (Entity entity : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(LockOn.RANGE))) {
			if (!(entity instanceof LivingEntity living) || !candidate(player, living) || !foe(player, living)) {
				continue;
			}
			double facing = living.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
			if (facing > best) {
				foe = living;
				best = facing;
			}
		}
		if (foe != null) {
			region = Region.TORSO;
			lock(foe);
			stepUntil = System.currentTimeMillis() + STEP_MS;
		}
	}

	/** The lock moves {@code steps} foes along from {@code current}: right for up, left for down; it stops at the last one. */
	private static void step(LocalPlayer player, LivingEntity current, int steps) {
		Minecraft minecraft = Minecraft.getInstance();
		stepUntil = System.currentTimeMillis() + STEP_MS;
		LivingEntity at = current;
		for (int n = 0; n < Math.abs(steps); n++) {
			float from = turnTo(player, at);
			LivingEntity next = null;
			float nearest = Float.MAX_VALUE;
			for (Entity entity : minecraft.level.getEntities(player, new AABB(player.getEyePosition(), player.getEyePosition()).inflate(LockOn.RANGE))) {
				if (entity == at || !(entity instanceof LivingEntity living) || !candidate(player, living) || !foe(player, living)) {
					continue;
				}
				// how far round it stands past the one held: positive to the right (the way a turn right takes the yaw)
				float past = (turnTo(player, living) - from) * (steps > 0 ? 1.0F : -1.0F);
				if (past > 0.0F && past < nearest) {
					next = living;
					nearest = past;
				}
			}
			if (next == null) {
				break;
			}
			at = next;
		}
		if (at != current) {
			lock(at);
			stepUntil = System.currentTimeMillis() + STEP_MS;
			player.playSound(com.jaymospowers.core.RetroSounds.LOCK_ON, 0.2F, 1.0F);
		}
	}

	/** The yaw turn from where {@code player} faces to {@code living}, in degrees (-180 to 180; positive to the right). */
	private static float turnTo(LocalPlayer player, LivingEntity living) {
		Vec3 to = living.getBoundingBox().getCenter().subtract(player.getEyePosition());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		return Mth.wrapDegrees(yaw - player.getYRot());
	}

	/** Whether {@code living} is one a fight's lock goes on: a monster, anyone set on a fight just now, a spar's partner. */
	private static boolean foe(LocalPlayer player, LivingEntity living) {
		return !PARLEY.contains(living.getId()) && (!social.test(living)
			|| living.getId() != guardDown && living instanceof Mob mob && com.jaymospowers.fight.FightMode.fighting(mob));
	}

	/** Every tick: lets go of a target that is gone, too far or unseen; otherwise turns the camera toward it. */
	private static void ease(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (locked < 0 || player == null) {
			return;
		}
		if (locked != lastLocked) {
			region = Region.TORSO;
			lastLocked = locked;
		}
		LivingEntity target = target(minecraft);
		if (target == null || !target.isAlive() || !player.isAlive() || player.distanceTo(target) > LockOn.RANGE + LockOn.SLACK) {
			release(true);
			return;
		}
		if (soft()) {
			wasSoft = true;
			hold(minecraft, player, target);
			return;
		}
		if (wasSoft) {
			// (Andy 2026-12-31) combat mode came on with someone hailed: they're who you fight only if they're set on it, or
			// you're looking at them, as when a lock you looked away from was gone in a moment
			wasSoft = false;
			if (!fightLock() && !inDeadzone(player, target)) {
				release(true);
				return;
			}
		}
		throughWall = false;
		blind = player.hasLineOfSight(target) ? 0 : blind + 1;
		if (blind > BLIND_TICKS) {
			release(true);
			return;
		}
		if (minecraft.gui.screen() != null || minecraft.isPaused()) {
			return;
		}
		// turned by his own hand since the ease last set it: the camera is his for a moment
		float handTurn = eased ? Math.abs(Mth.wrapDegrees(player.getYRot() - easedYaw)) + Math.abs(player.getXRot() - easedPitch) : 0.0F;
		boolean turned = handTurn > FREE_LOOK_DEGREES;
		if (turned) {
			freeLook = FREE_LOOK_TICKS;
		}
		boolean outside = !inDeadzone(player, target);
		// Give a flick time to come back. Only manual movement starts the countdown.
		if (!outside) {
			away = 0;
		} else if (away > 0 || turned || freeLook > 0 && handTurn > HAND_STILL_DEGREES) {
			if (++away >= FIGHT_AWAY_TICKS) {
				release(true);
			}
			easedYaw = player.getYRot();
			easedPitch = player.getXRot();
			eased = true;
			return;
		}
		if (freeLook > 0) {
			freeLook--;
			easedYaw = player.getYRot();
			easedPitch = player.getXRot();
			eased = true;
			return;
		}
		turnToward(player, target);
	}

	/** One tick's turn of the camera toward {@code target}. */
	private static void turnToward(LocalPlayer player, LivingEntity target) {
		Vec3 eye = player.getEyePosition();
		Vec3 to = LockOnRegions.point(target, LockOnRegions.fit(target, region), eye).subtract(eye);
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		float dYaw = Mth.clamp(Mth.wrapDegrees(yaw - player.getYRot()) * EASE, -MAX_TURN, MAX_TURN);
		float dPitch = Mth.clamp((pitch - player.getXRot()) * EASE, -MAX_TURN, MAX_TURN);
		player.setYRot(player.getYRot() + dYaw);
		player.setXRot(Mth.clamp(player.getXRot() + dPitch, -90.0F, 90.0F));
		easedYaw = player.getYRot();
		easedPitch = player.getXRot();
		eased = true;
	}

	/**
	 * A tick of the social lock on {@code target}. (Andy 2026-12-18, picks z5, z6) It never pulls the camera: the dot follows
	 * them over the screen. (2026-12-31) It stays till he lets go, and ends by itself only when there's no talking to them.
	 */
	private static void hold(Minecraft minecraft, LocalPlayer player, LivingEntity target) {
		blind = 0;
		boolean follow = softFollow.getAsBoolean();
		if (!follow) {
			eased = false;
			freeLook = 0;
		}
		// (a fight's lock on a monster, combat mode over: nobody to talk to)
		if (!PARLEY.contains(target.getId())
			&& (!social.test(target) || target.isSleeping() || com.jaymospowers.core.wounds.Downed.isDowned(target))) {
			release(true);
			return;
		}
		// (Andy 2026-12-18) through grates and glass, and heard through a thin wall: HailSight
		int sight = com.jaymospowers.core.HailSight.sight(player, target);
		throughWall = sight != com.jaymospowers.core.HailSight.CLEAR;
		if (minecraft.isPaused()) {
			return;
		}
		boolean heard = sight != com.jaymospowers.core.HailSight.NONE && player.distanceTo(target) <= HAIL_RANGE;
		unheard = heard ? 0 : unheard + 1;
		if (unheard > UNHEARD_TICKS) {
			release(true);
			return;
		}
		if (++told >= TELL_TICKS) {
			told = 0;
			ClientPlayNetworking.send(new LockOn.Packet(locked, region.ordinal()));
		}
		int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
		attending = HAIL.holding() || offCentre(minecraft, target, w, h) <= zone(w);
		if (follow && minecraft.gui.screen() == null) {
			if (eased && Math.abs(Mth.wrapDegrees(player.getYRot() - easedYaw)) + Math.abs(player.getXRot() - easedPitch) > FREE_LOOK_DEGREES) {
				freeLook = FREE_LOOK_TICKS;
			}
			if (freeLook > 0) {
				freeLook--;
				easedYaw = player.getYRot();
				easedPitch = player.getXRot();
				eased = true;
			} else {
				turnToward(player, target);
			}
		}
	}

	/**
	 * Whether the crosshair is in the lock's deadzone: within {@link #DEADZONE_DEGREES} of the point the lock aims at (the
	 * region picked), or on the target's body ({@link #CROSSHAIR_SLACK} round its box), so a big one close by doesn't count
	 * as looked away from while he's still looking at it.
	 */
	private static boolean inDeadzone(LocalPlayer player, LivingEntity target) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 to = LockOnRegions.point(target, LockOnRegions.fit(target, region), eye).subtract(eye);
		double length = to.length();
		if (length < 1.0E-3 || to.scale(1.0 / length).dot(look) >= Math.cos(Math.toRadians(DEADZONE_DEGREES))) {
			return true;
		}
		return target.getBoundingBox().inflate(CROSSHAIR_SLACK).clip(eye, eye.add(look.scale(LockOn.RANGE + 2.0))).isPresent();
	}

	/** The lock's dot on the target: white out of combat mode, red in it, with the picked region's name a moment (SHOWN_MS). */
	private static void marker(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity target = target(minecraft);
		LocalPlayer player = minecraft.player;
		dotX = -1;
		dotY = -1;
		markX = -1;
		markY = -1;
		if (player == null) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (target == null) {
			glideFor = -1;
			steadyX = steadyY = -1.0F;
			if (HAIL.holding()) {
				// (Andy 2026-12-18) the hail dot, held on nobody: at the crosshair
				drawnX = w / 2.0F;
				drawnY = h / 2.0F;
				dot(graphics, w / 2, h / 2, DOT_EDGE, false);
			} else {
				drawnX = drawnY = -1.0F;
			}
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		Camera camera = minecraft.gameRenderer.mainCamera();
		Region picked = LockOnRegions.fit(target, region);
		// on the picked region, moved along with the body between ticks
		Vec3 centre = LockOnRegions.point(target, picked, player.getEyePosition()).add(target.getPosition(partial).subtract(target.position()));
		double[] at = toScreen(camera, centre, w, h);
		if (at == null) {
			drawnX = drawnY = -1.0F;
			steadyX = steadyY = -1.0F;
			return;
		}
		int sx = (int) at[0];
		int sy = (int) at[1];
		if (!soft()) {
			// (Andy 2026-12-19, pick k4) combat mode's dot and its arrows glide after the body part rather than snapping to it
			// each frame, so they don't shake with the foe's swings and steps
			long nowMs = net.minecraft.util.Util.getMillis();
			if (target.getId() != steadyFor || steadyX < 0.0F) {
				steadyFor = target.getId();
				steadyX = (float) at[0];
				steadyY = (float) at[1];
			} else {
				float k = 1.0F - (float) Math.exp(-Math.max(0L, nowMs - steadyAt) / STEADY_MS);
				steadyX += ((float) at[0] - steadyX) * k;
				steadyY += ((float) at[1] - steadyY) * k;
			}
			steadyAt = nowMs;
			sx = Math.round(steadyX);
			sy = Math.round(steadyY);
		} else {
			steadyX = steadyY = -1.0F;
		}
		markX = sx;
		markY = sy;
		if (soft()) {
			// (Andy 2026-12-18, pick z4) the hail dot glides onto someone new from where it was (the crosshair, or the last one)
			long now = net.minecraft.util.Util.getMillis();
			if (target.getId() != glideFor) {
				glideFor = target.getId();
				glideAt = now;
				glideX = drawnX >= 0.0F ? drawnX : w / 2.0F;
				glideY = drawnY >= 0.0F ? drawnY : h / 2.0F;
			}
			float t = Math.min(1.0F, (now - glideAt) / (float) GLIDE_MS);
			sx = Math.round(Mth.lerp(t, glideX, (float) at[0]));
			sy = Math.round(Mth.lerp(t, glideY, (float) at[1]));
			drawnX = sx;
			drawnY = sy;
			// white, its outline tinted by how tense they are (Andy, 2026-12-15); a hollow ring behind a wall (pick g2)
			int edge = dotEdge.applyAsInt(target);
			dot(graphics, sx, sy, edge != 0 ? edge : DOT_EDGE, throughWall);
			if (sx >= 0 && sy >= 0 && sx < w && sy < h) {
				dotX = sx;
				dotY = sy;
			}
			return;
		}
		glideFor = -1;
		drawnX = drawnY = -1.0F;
		// one small red dot in combat mode (Andy, 2026-12-15); bigger with the Blow warning size setting (Andy's accessibility
		// pick i3: 3 pixels across, 5 on Large, 7 on Largest)
		int dot = DOT + 0;
		graphics.fill(sx - dot - 1, sy - dot - 1, sx + dot + 2, sy + dot + 2, DOT_EDGE);
		graphics.fill(sx - dot, sy - dot, sx + dot + 1, sy + dot + 1, FIGHT_DOT);
		// a region picked on the wheel shows its name a moment; it fades a moment later (SHOWN_MS). A new target alone no
		// longer does (Andy 2026-12-19, pick c1: by the middle only the dot, its arrows and the blow warnings)
		long now = net.minecraft.util.Util.getMillis();
		if (target.getId() != shownFor) {
			shownFor = target.getId();
			shownRegion = picked;
			shownAt = Long.MIN_VALUE / 2;
		} else if (picked != shownRegion) {
			shownRegion = picked;
			shownAt = now;
		}
		long age = now - shownAt;
		float fading = age <= SHOWN_MS ? 1.0F : 1.0F - Math.min(1.0F, (age - SHOWN_MS) / (float) FADE_MS);
		int alpha = Math.round(255 * fading);
		int color = alpha << 24 | COLOR & 0xFFFFFF;
		// the region's name under it, where there's a choice of more than one
		if (fading > FADED && LockOnRegions.regions(target).size() > 1) {
			Component name = picked.displayName(BodyPlan.of(target));
			graphics.centeredText(minecraft.font, name, sx, sy + DOT + 4, color);
		}
	}

	/** The white hail dot at {@code x, y} with its {@code edge}; {@code hollow}, a ring (one heard through a wall, not seen). */
	private static void dot(GuiGraphicsExtractor graphics, int x, int y, int edge, boolean hollow) {
		if (hollow) {
			// (a ring a size up, so its hole shows)
			graphics.fill(x - DOT - 2, y - DOT - 2, x + DOT + 3, y + DOT + 3, edge);
			graphics.fill(x - DOT - 1, y - DOT - 1, x + DOT + 2, y + DOT + 2, DOT_COLOR);
			graphics.fill(x - DOT, y - DOT, x + DOT + 1, y + DOT + 1, edge);
			return;
		}
		graphics.fill(x - DOT - 1, y - DOT - 1, x + DOT + 2, y + DOT + 2, edge);
		graphics.fill(x - DOT, y - DOT, x + DOT + 1, y + DOT + 1, DOT_COLOR);
	}
}
