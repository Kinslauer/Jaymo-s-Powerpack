package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.power.nanite.look.ScanPulse;
import com.jaymospowers.client.power.nanite.mixin.HudAccessor;
import org.jspecify.annotations.Nullable;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Turns key presses into form requests (the world double-checks every request):
 *  - double-tap crouch while looking at a block: disguise as that block
 *  - double-tap crouch while disguised: change back
 *  - double-tap crouch while looking at a player (or a mannequin): copy their skin; again (looking away): your own skin back
 *  - double-tap crouch while looking at a mob: become a nanite copy of it; again (looking away): change back
 *  - crouch and hold still (no keys) for a moment: blend in, the chameleon (the world decides; this only says so)
 *  - tap crouch once while disguised: lock onto the block grid
 *  - crouch-walk into a gap too low to crouch through: squeeze
 *  - the legs form (wheel or its key): your lower half into nanites; crouch + jump, its rise key (or walking into a tall wall)
 *    rises onto six legs, and crouch + jump (or the rise key) again settles back down
 *  - hold crouch and press jump: come apart into the scout swarm; the same again to pull back together
 *  - hold the shield wall key (Z unless you change it): spread out into a wall in front of you; let go to pull back
 *  - the emote key (B unless you change it): spell out your last /nano say or /nano emote again (a heart at first)
 *  - the scan key (V unless you change it): a pulse that lights up ores and creatures nearby, through walls
 *  - the suit key (N unless you change it): suit up (armor plating, a helmet and its display), or take it off
 *  - jump twice quickly (or jump while gliding): light the thrusters; jump twice again to cut them
 *  - right-click a far block with an empty hand: the grapple arm grabs it and reels you in; jump or crouch to let go
 * Boats, gliders and cushions start on their own (water, jumping mid-fall, landing).
 */
public final class NanoInput {
	private NanoInput() {
	}

	/** Two taps closer together than this (ticks, 20 per second) count as a double tap. */
	private static final int DOUBLE_TAP = 7;

	private static int tick;
	/** The last crouch tap, how many quick taps in a row so far, and when that burst of taps counts as over (ticks). */
	private static int lastTap = -100;
	private static int taps;
	private static int tapsEnd = -1;
	private static int lastSqueezeAsk = -100;
	/** Was jump held last tick? (The swarm starts when jump is pressed, not while it's held.) */
	private static boolean jumpWasDown = true;
	/** The kinetic charge last time (to say when it goes up, fills or is let out). */
	private static int lastCharge;
	/** The last jump press (ticks): two close together light the thrusters, or cut them. */
	private static int lastJumpTap = -100;
	/**
	 * The second of two quick jump presses in the air (ticks), waiting to see it held: the thrusters light once it has been
	 * held a moment ({@link #THRUST_HOLD}), so two quick hops up a hill or through a forest never light them by accident.
	 */
	private static int thrustPending = -1;
	private static final int THRUST_HOLD = 3;
	/**
	 * For the thrusters, the second jump may come this long after the first (ticks): anywhere in the jump, the top of it
	 * included, and on the way down.
	 */
	private static final int THRUST_TAP = 11;
	/**
	 * A second jump on the way up or at the top of the jump, or with this much air under your feet (blocks), lights the
	 * thrusters at once: it can't be the next hop of someone bounding along, pressed just before landing. Falling, nearer
	 * the ground than this, it has to be held a moment.
	 */
	private static final double THRUST_CLEAR = 1.0;
	/** Where the mod's keys are listed in Controls. */
	private static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanotech"));
	/** The emote key: says your last body text again. */
	public static final KeyMapping EMOTE_KEY = new KeyMapping("key.jaymosnanites.emote", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The scan pulse key: ores and creatures nearby light up through walls for a few seconds. */
	public static final KeyMapping SCAN_KEY = new KeyMapping("key.jaymosnanites.scan", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The suit key: suit up, or take the suit off. */
	public static final KeyMapping SUIT_KEY = new KeyMapping("key.jaymosnanites.suit", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The piece keys: call the suit's helmet, chest, legs or boots on or off by itself (SuitCall), standing, moving or falling. */
	public static final KeyMapping HELMET_KEY = new KeyMapping("key.jaymosnanites.suit_helmet", InputConstants.UNKNOWN.getValue(), KEYS);
	public static final KeyMapping CHEST_KEY = new KeyMapping("key.jaymosnanites.suit_chest", InputConstants.UNKNOWN.getValue(), KEYS);
	public static final KeyMapping LEGS_PIECE_KEY = new KeyMapping("key.jaymosnanites.suit_legs", InputConstants.UNKNOWN.getValue(), KEYS);
	public static final KeyMapping BOOTS_KEY = new KeyMapping("key.jaymosnanites.suit_boots", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The four piece keys, helmet first, for registering. */
	public static final KeyMapping GLOVES_KEY = new KeyMapping("key.jaymosnanites.suit_gloves", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Just the boots and gloves, for flying and thrusting. */
	public static final KeyMapping FLIGHT_SET_KEY = new KeyMapping("key.jaymosnanites.suit_flight", InputConstants.UNKNOWN.getValue(), KEYS);
	/** In action order: SUIT_HELMET onwards (helmet, chest, legs, boots, gloves, the flight set). */
	public static final KeyMapping[] PIECE_KEYS = {HELMET_KEY, CHEST_KEY, LEGS_PIECE_KEY, BOOTS_KEY, GLOVES_KEY, FLIGHT_SET_KEY};
	/** The decoy key: send a decoy out, or call it back. */
	public static final KeyMapping DECOY_KEY = new KeyMapping("key.jaymosnanites.decoy", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The menu key: the Nanotech Body screen (every power with an on/off switch, and the look settings). */
	public static final KeyMapping MENU_KEY = new KeyMapping("key.jaymosnanites.menu", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Hold for the power wheel (Left Alt: easy to hold with a thumb while your fingers stay on the movement keys). */
	public static final KeyMapping WHEEL_KEY = new KeyMapping("key.jaymosnanites.wheel", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The size key: tiny, or back to your own size. */
	public static final KeyMapping SIZE_KEY = new KeyMapping("key.jaymosnanites.size", InputConstants.UNKNOWN.getValue(), KEYS);
	// Keys for the powers that start with a gesture: unbound until you set them (Controls, under Nanotech Body), for
	// anyone who switches a gesture off, plays with a controller mod, or just wants a key for it.
	/** Copy or disguise as what you're looking at; again to change back (a clean double tap of crouch does the same). */
	public static final KeyMapping COPY_KEY = new KeyMapping("key.jaymosnanites.copy", InputConstants.UNKNOWN.getValue(), KEYS);
	/** In the legs form: rise up onto six legs, or settle back down onto two (Andy's pick r1). */
	public static final KeyMapping RISE_KEY = new KeyMapping("key.jaymosnanites.rise", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Come apart into the scout swarm, or pull back together. */
	public static final KeyMapping SWARM_KEY = new KeyMapping("key.jaymosnanites.swarm", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Thrusters on (from the ground you hop up first), or off. */
	public static final KeyMapping THRUST_KEY = new KeyMapping("key.jaymosnanites.thrust", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Open the glider in mid-air (no fall needed first). */
	public static final KeyMapping GLIDE_KEY = new KeyMapping("key.jaymosnanites.glide", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Let the kinetic charge out (no crouch needed). */
	public static final KeyMapping BLAST_KEY = new KeyMapping("key.jaymosnanites.blast", InputConstants.UNKNOWN.getValue(), KEYS);
	/** Stretch a bridge across the gap in front of you. */
	public static final KeyMapping BRIDGE_KEY = new KeyMapping("key.jaymosnanites.bridge", InputConstants.UNKNOWN.getValue(), KEYS);
	/** The legs form: your lower half into nanites, or back (Andy's picks l1, u3: the old wall climber's key). */
	public static final KeyMapping LEGS_KEY = new KeyMapping("key.jaymosnanites.legs", InputConstants.UNKNOWN.getValue(), KEYS);
	/**
	 * (Andy's nanite suit pick c1) The four legs out of your back, or in: in the legs form; from your own body, the legs
	 * form with them out. Also on the power wheel.
	 */
	public static final KeyMapping BACK_LEGS_KEY = new KeyMapping("key.jaymosnanites.back_legs", InputConstants.UNKNOWN.getValue(), KEYS);
	/** All the keys above, for registering. */
	public static final KeyMapping[] GESTURE_KEYS = {COPY_KEY, RISE_KEY, SWARM_KEY, THRUST_KEY, GLIDE_KEY, BLAST_KEY, BRIDGE_KEY, LEGS_KEY, BACK_LEGS_KEY};
	/** Every Nanotech Body key (for spotting keys shared with other mods: see KeyClash). */
	public static final KeyMapping[] ALL_KEYS = {EMOTE_KEY, SCAN_KEY, SUIT_KEY, DECOY_KEY, MENU_KEY, WHEEL_KEY, SIZE_KEY,
		COPY_KEY, RISE_KEY, SWARM_KEY, THRUST_KEY, GLIDE_KEY, BLAST_KEY, BRIDGE_KEY, LEGS_KEY, BACK_LEGS_KEY, HELMET_KEY, CHEST_KEY, LEGS_PIECE_KEY, BOOTS_KEY, GLOVES_KEY, FLIGHT_SET_KEY};
	/** Thrusters asked for from the ground: sent once the hop has you in the air (a tick number, or -1). */
	private static int thrustAfterHop = -1;
	/** Your size last tick (a change shows a label). */
	private static int lastSize;
	/** Was your decoy out last tick? (A change shows a label.) */
	private static boolean lastDecoy;
	/** Whose skin you'd copied last tick (a change shows a label for a moment). */
	private static java.util.Optional<net.minecraft.world.item.component.ResolvableProfile> lastMimic = java.util.Optional.empty();
	/** Suited last tick (a change shows "Suited up" or "Suit off" for a moment). */
	private static boolean lastSuited;
	/** The suit pieces on last tick (0 with the suit off): one piece changing shows "Helmet on" or "Boots off". */
	private static int lastPieces = -1;
	/** What the emote key says (your last /nano say or /nano emote; a heart until then). */
	private static String lastSaid = "*heart";
	/** Your form last tick (a change shows the new form's name for a moment). */
	private static NanoForm lastForm = NanoForm.HUMAN;
	/** The label we last put up, so changing back only clears ours. */
	private static @Nullable Component shownLabel;

	/** Kinetic charge: a punch while crouching (at a mob or the air, not a block) lets the stored charge out. */
	public static void kineticPunch(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || !worldHasMod() || !player.isShiftKeyDown() || !NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.BLAST)) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (com.jaymospowers.power.nanite.form.KineticRules.releasesFrom(state.form()) && state.feature(NanoFeatures.KINETIC)
			&& NanoAttachments.charge(player) >= com.jaymospowers.power.nanite.form.KineticRules.MIN_RELEASE
			&& !(minecraft.hitResult != null && minecraft.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK)) {
			send(new NanoPayloads.Action(NanoPayloads.Action.KINETIC));
		}
	}

	/** Show a power's name for a moment (like a form change does), if labels are on. */
	public static void label(final String text) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (NanoSettings.labels) {
			shownLabel = Component.literal(text).withColor(0xD27FFF);
			minecraft.gui.hud.setOverlayMessage(shownLabel, false);
		}
	}

	/** A line over the hotbar that's worth saying whether or not the labels are on. */
	public static void told(final Component text) {
		shownLabel = text;
		Minecraft.getInstance().gui.hud.setOverlayMessage(text, false);
	}

	/** When you were last told it's too cold (ms), so a held or repeated key doesn't flood the screen. */
	private static long coldToldAt = Long.MIN_VALUE / 2;

	/**
	 * Chilled (see ChillRules), a power the cold stops says so instead of doing nothing: true if it did (this power is
	 * switched on, and only the cold is stopping it).
	 */
	static boolean cold(final NanoState state, final long bit) {
		if (!state.chilled() || !state.switchedOn(bit) || (bit & NanoFeatures.CHILL_STOPS) == 0L) {
			return false;
		}
		final long now = System.currentTimeMillis();
		if (now - coldToldAt > 700L) {
			coldToldAt = now;
			told(Txt.t("chill.too_cold", "Too cold to reshape!").withColor(0xBFEFFF));
			final LocalPlayer player = Minecraft.getInstance().player;
			if (player != null) {
				player.level().playLocalSound(player.getX(), player.getY() + 1.0, player.getZ(), net.minecraft.sounds.SoundEvents.BUCKET_FILL_POWDER_SNOW,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.5F, false);
			}
		}
		return true;
	}

	/** Can you throw a swarm shot right now (as far as your own game can tell: the world checks again)? */
	static boolean swarmShotFree(final LocalPlayer player, final NanoState state) {
		return state.feature(NanoFeatures.SWARM_SHOT) && com.jaymospowers.power.nanite.form.SwarmShotRules.throwsFrom(state.form()) && !player.isSpectator()
			&& ClientPlayNetworking.canSend(NanoPayloads.SwarmShot.TYPE);
	}

	/**
	 * Off the wheel (and ] again, which picks the last thing again): a swarm shot at what you're looking at, the thing under (or
	 * right by) the crosshair, else the spot you're looking at.
	 */
	static void swarmShot(final LocalPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (!swarmShotFree(player, state)) {
			cold(state, NanoFeatures.SWARM_SHOT);
			return;
		}
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final BlockHitResult wall = player.level().clip(new net.minecraft.world.level.ClipContext(eye,
			eye.add(look.scale(com.jaymospowers.power.nanite.form.SwarmShotRules.RANGE)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		final net.minecraft.world.entity.Entity target = com.jaymospowers.power.nanite.form.SwarmShotRules.aim(player, eye, look,
			wall.getType() == HitResult.Type.BLOCK ? wall.getLocation() : null, false);
		// (the world checks the rest: energy, how many are out; it says so if it can't)
		send(new NanoPayloads.SwarmShot(target != null ? target.getId() : -1));
	}

	/** Has the use button (right-click) been let go since the grapple arm last fired? Holding it down doesn't keep firing. */
	private static boolean useFresh = true;
	/** The grapple hold being watched, how close it has got you so far, and for how long it hasn't got you any closer. */
	private static long grappleSeen = Long.MIN_VALUE;
	private static double grappleBest;
	private static int grappleStuck;
	/** Ticks without getting any closer before the grapple arm gives up (something's in the way). */
	private static final int GRAPPLE_STUCK = 8;

	public static void tick(final Minecraft minecraft) {
		tick++;
		final LocalPlayer player = minecraft.player;
		final boolean powers = player != null && minecraft.level != null && worldHasMod();
		while (MENU_KEY.consumeClick()) {
			if (minecraft.gui.screen() == null && player != null && NanoAttachments.get(player).absorbed()) {
				minecraft.gui.setScreen(new NanoScreen(null));
			}
		}

		while (minecraft.options.keyShift.consumeClick()) {
			if (powers && grappleLetGo(player, false)) {
				continue; // crouch lets go of the grapple arm (and does nothing else)
			}
			// Taps are counted until they stop coming: exactly two is a double tap. Three or more is crouch spam (the
			// Minecraft hello), which shouldn't turn you into the friend you're waving at, or the block behind them.
			taps = tick - lastTap <= DOUBLE_TAP ? taps + 1 : 1;
			lastTap = tick;
			tapsEnd = tick + DOUBLE_TAP + 1;
		}
		if (!powers) {
			return;
		}

		final NanoState state = NanoAttachments.get(player);
		if (state.form() != lastForm) {
			final NanoForm previous = lastForm;
			lastForm = state.form();
			// (coming back from the grapple arm or the cushion doesn't say "Cube form" either: they're over in a moment; and
			// the everyday ones, gliding, the legs, thrusters and back, only say their name the first couple of
			// times, so they blend into play instead of announcing themselves every jump)
			final boolean everyday = lastForm == NanoForm.HUMAN || lastForm == NanoForm.GLIDER || lastForm == NanoForm.LEGS
				|| lastForm == NanoForm.RISEN || lastForm == NanoForm.THRUST;
			final boolean quiet = everyday && LABELS_SHOWN.merge(lastForm, 1, Integer::sum) > EVERYDAY_LABELS;
			final String label = quiet || (previous == NanoForm.GRAPPLE || previous == NanoForm.CUSHION) && lastForm == NanoForm.HUMAN ? null
				: label(lastForm);
			final HudAccessor hud = (HudAccessor) minecraft.gui.hud;
			// a power that ended because the energy ran out says so (instead of the new form's name), so it's clear why
			final boolean ranOut = com.jaymospowers.power.nanite.form.EnergyRules.fair(player) && NanoAttachments.energy(player) < 1.0F
				&& (previous == NanoForm.THRUST || previous == NanoForm.SWARM || previous == NanoForm.WALL || previous == NanoForm.MOB);
			// jumped out of the boat, still in the water: the first few times, how to get back in (instead of "Cube form")
			final boolean jumpedOut = previous == NanoForm.BOAT && lastForm == NanoForm.HUMAN && player.isInWater() && tick - lastJumpTap <= 10;
			if (ranOut) {
				shownLabel = (lastForm == NanoForm.GLIDER ? Txt.t("energy.out_gliding_short", "Out of energy: gliding") : Txt.t("energy.out", "Out of energy")).withColor(0xFFB030);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			} else if (NanoSettings.labels && jumpedOut && boatHints < BOAT_HINTS) {
				boatHints++;
				shownLabel = Txt.t("label.out_of_boat", "Out of the boat: tap jump to get back in").withColor(0xD27FFF);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			} else if (NanoSettings.labels && label != null) {
				shownLabel = Component.literal(label).withColor(0xD27FFF);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			} else if (shownLabel != null && hud.nanotech$getOverlayMessage() == shownLabel) {
				// back to normal: our label fades out quickly (anyone else's message is left alone)
				hud.nanotech$setOverlayMessageTime(Math.min(hud.nanotech$getOverlayMessageTime(), 10));
			}
		}
		if (state.blending() != lastBlending) {
			lastBlending = state.blending();
			if (lastBlending && NanoSettings.labels) {
				// blending in says so, the way a form change does (blending out just fades it)
				shownLabel = Txt.t("label.chameleon", "Chameleon").withColor(0xD27FFF);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			} else if (!lastBlending && shownLabel != null && ((HudAccessor) minecraft.gui.hud).nanotech$getOverlayMessage() == shownLabel) {
				((HudAccessor) minecraft.gui.hud).nanotech$setOverlayMessageTime(Math.min(((HudAccessor) minecraft.gui.hud).nanotech$getOverlayMessageTime(), 10));
			}
		}
		if (!minecraft.options.keyUse.isDown()) {
			useFresh = true;
		}
		final boolean jumpDown = minecraft.options.keyJump.isDown();
		// (a tap so quick it's let go again by the next tick still counts; a key held down repeating doesn't)
		boolean jumpClicked = false;
		while (minecraft.options.keyJump.consumeClick()) {
			jumpClicked = true;
		}
		if (!jumpWasDown && (jumpDown || jumpClicked)) {
			if (grappleLetGo(player, true)) {
				// jump lets go of the grapple arm, with a little hop
			} else if (minecraft.options.keyShift.isDown() && state.form() != NanoForm.THRUST) {
				if (state.form() == NanoForm.SWARM) {
					send(new NanoPayloads.Action(NanoPayloads.Action.UNSWARM));
				} else if (com.jaymospowers.power.nanite.form.NanoArms.legsForm(state.form())) {
					// (Andy 2026-12-11) in the legs form: pull the six legs out of the swarm and rise onto them, anywhere; again to
					// draw them back in, down to the legs form
					send(new NanoPayloads.Action(NanoPayloads.Action.RISE));
				} else if (state.form() == NanoForm.HUMAN && state.feature(NanoFeatures.SWARM) && NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.SWARM)) {
					send(new NanoPayloads.Action(NanoPayloads.Action.SWARM));
				} else if (state.form() == NanoForm.HUMAN && NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.SWARM)) {
					cold(state, NanoFeatures.SWARM);
				}
			} else {
				thrustTap(player, state);
			}
		}
		jumpWasDown = jumpDown;
		boostTick(minecraft, player);
		if (thrustPending >= 0) {
			if (!jumpDown || player.onGround() || state.form() != NanoForm.HUMAN) {
				thrustPending = -1; // let go (or landed) too soon: that was just two hops
			} else if (tick - thrustPending >= THRUST_HOLD) {
				thrustPending = -1;
				lightThrusters(player);
			}
		}
		gestureKeys(player, state);
		while (WHEEL_KEY.consumeClick()) {
			if (minecraft.gui.screen() == null && !player.isSpectator() && (state.absorbed()
				|| com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) != com.jaymospowers.power.nanite.chamber.NaniteChamber.NONE)) {
				PowerWheel.open(minecraft, player);
			}
		}
		final int charge = NanoAttachments.charge(player);
		if (charge != lastCharge) {
			if (charge > lastCharge && state.feature(NanoFeatures.KINETIC)) {
				label(charge >= com.jaymospowers.power.nanite.form.KineticRules.MAX ? Txt.s("label.fully_charged", "Fully charged: crouch and punch")
					: Txt.s("label.charge", "Charge %s%%", Math.round(100.0F * com.jaymospowers.power.nanite.form.KineticRules.power(charge))));
			} else if (charge == 0 && lastCharge >= com.jaymospowers.power.nanite.form.KineticRules.MIN_RELEASE && player.isAlive()) {
				label(Txt.s("label.blast", "Kinetic blast"));
			}
			lastCharge = charge;
		}
		while (SUIT_KEY.consumeClick()) {
			if (state.absorbed() && (com.jaymospowers.power.nanite.server.SuitEnchanting.isBook(minecraft.player.getMainHandItem())
				|| com.jaymospowers.power.nanite.server.SuitEnchanting.isBook(minecraft.player.getOffhandItem()))) {
				// an enchanted book in hand: the suit soaks it up instead (see SuitEnchanting.soak)
				send(new NanoPayloads.Action(NanoPayloads.Action.SOAK));
			} else if (state.absorbed() && player.isShiftKeyDown() && com.jaymospowers.power.nanite.form.Upgrades.food(player.getMainHandItem())) {
				// crouching with something the nanites grow on in hand: they eat it (see UpgradeServer.feedFromHand)
				send(new NanoPayloads.Action(NanoPayloads.Action.FEED));
			} else if (state.absorbed() && player.isShiftKeyDown()) {
				// crouching with anything else, or nothing: into the nanites with it, or out of them (see InsideServer.key)
				send(new NanoPayloads.InsideAct(NanoPayloads.InsideAct.KEY, 0));
			} else if (state.suited() || state.feature(NanoFeatures.SUIT)) {
				send(new NanoPayloads.Action(NanoPayloads.Action.SUIT));
			}
		}
		for (int i = 0; i < PIECE_KEYS.length; i++) {
			while (PIECE_KEYS[i].consumeClick()) {
				if (state.suited() || state.feature(NanoFeatures.SUIT)) {
					send(new NanoPayloads.Action(NanoPayloads.Action.SUIT_HELMET + i));
				}
			}
		}
		if (!state.mimic().equals(lastMimic)) {
			lastMimic = state.mimic();
			if (NanoSettings.labels) {
				final String text = lastMimic.map(profile -> profile.name().map(name -> Txt.s("label.copied_skin_of", "Copied %s's skin", name))
					.orElse(Txt.s("label.copied_a_skin", "Copied a skin"))).orElse(Txt.s("label.own_skin_again", "Your own skin again"));
				shownLabel = Component.literal(text).withColor(0xD27FFF);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			}
		}
		final int pieces = state.suited() ? com.jaymospowers.power.nanite.form.NanoAttachments.suitPieces(player) : 0;
		final int changed = lastPieces < 0 ? 0 : pieces ^ lastPieces;
		lastPieces = pieces;
		if (state.suited() != lastSuited) {
			lastSuited = state.suited();
			if (NanoSettings.labels && Integer.bitCount(changed) != 1 && changed != com.jaymospowers.power.nanite.form.NanoAttachments.SUIT_FLIGHT) {
				shownLabel = (lastSuited ? Txt.t("label.suited_up", "Suited up") : Txt.t("label.suit_off", "Suit off")).withColor(0xD27FFF);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			}
		}
		if (NanoSettings.labels && state.suited() && lastSuited && Integer.bitCount(changed) > 1
			&& pieces == com.jaymospowers.power.nanite.form.NanoAttachments.SUIT_ALL) {
			// the suit key filled in the rest of the pieces
			shownLabel = Txt.t("label.suited_up", "Suited up").withColor(0xD27FFF);
			minecraft.gui.hud.setOverlayMessage(shownLabel, false);
		}
		if (NanoSettings.labels && (Integer.bitCount(changed) == 1 || changed == com.jaymospowers.power.nanite.form.NanoAttachments.SUIT_FLIGHT)) {
			// one piece (or the flight set) called on or off by itself
			final net.minecraft.network.chat.Component name = com.jaymospowers.power.nanite.server.SuitCall.name(changed);
			shownLabel = ((pieces & changed) != 0 ? Txt.t("label.piece_on", "%s on", name) : Txt.t("label.piece_off", "%s off", name)).withColor(0xD27FFF);
			minecraft.gui.hud.setOverlayMessage(shownLabel, false);
		}
		grappleTick(player);
		final boolean decoyOut = com.jaymospowers.power.nanite.form.DecoyRules.out(player);
		while (DECOY_KEY.consumeClick()) {
			if (decoyOut || state.feature(NanoFeatures.DECOY) && com.jaymospowers.power.nanite.form.DecoyRules.sendsFrom(state.form())) {
				send(new NanoPayloads.Action(NanoPayloads.Action.DECOY));
			} else {
				cold(state, NanoFeatures.DECOY);
			}
		}
		if (decoyOut != lastDecoy) {
			lastDecoy = decoyOut;
			label(decoyOut ? Txt.s("label.decoy_out", "Decoy out: you're see-through") : Txt.s("label.decoy_back", "Decoy back"));
		}
		final int size = com.jaymospowers.power.nanite.form.SizeRules.size(player);
		while (SIZE_KEY.consumeClick()) {
			if (size != com.jaymospowers.power.nanite.form.SizeRules.NORMAL || state.feature(NanoFeatures.SIZE) && com.jaymospowers.power.nanite.form.SizeRules.keepsSize(state.form())) {
				send(new NanoPayloads.Action(NanoPayloads.Action.SIZE));
			} else {
				cold(state, NanoFeatures.SIZE);
			}
		}
		if (size != lastSize) {
			final boolean ranOut = lastSize == com.jaymospowers.power.nanite.form.SizeRules.GIANT && size == com.jaymospowers.power.nanite.form.SizeRules.NORMAL
				&& com.jaymospowers.power.nanite.form.EnergyRules.fair(player) && NanoAttachments.energy(player) < 1.0F;
			lastSize = size;
			if (ranOut) {
				shownLabel = Txt.t("energy.out_own_size", "Out of energy: back to your own size").withColor(0xFFB030);
				minecraft.gui.hud.setOverlayMessage(shownLabel, false);
			} else {
				label(com.jaymospowers.power.nanite.form.SizeRules.label(size));
			}
		}
		while (SCAN_KEY.consumeClick()) {
			if (state.feature(NanoFeatures.SCAN) && ScanPulse.ready()) {
				ScanPulse.start(minecraft);
			}
		}
		while (EMOTE_KEY.consumeClick()) {
			if (state.feature(NanoFeatures.SAY) && (state.form() == NanoForm.HUMAN || state.form() == NanoForm.SAY)) {
				send(new NanoPayloads.Say(lastSaid));
			}
		}
		if (tapsEnd >= 0 && tick >= tapsEnd) {
			tapsEnd = -1;
			final int count = taps;
			taps = 0;
			if (count == 2 && (NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.TAPS) || state.form() == NanoForm.BLOCK
				|| state.form() == NanoForm.MOB || state.mimic().isPresent())) {
				doubleTap(player, state);
			} else if (count == 1 && state.form() == NanoForm.BLOCK && !state.snapped() && !minecraft.options.keyShift.isDown()) {
				// A quick tap (not held down to sneak around) locks a block disguise onto the grid.
				send(new NanoPayloads.Action(NanoPayloads.Action.SNAP));
			}
		}

		if (state.form() == NanoForm.HUMAN
			&& state.feature(NanoFeatures.SQUEEZE)
			&& player.isShiftKeyDown()
			&& player.input.keyPresses.forward()
			&& player.horizontalCollision
			&& tick - lastSqueezeAsk > 10) {
			lastSqueezeAsk = tick;
			send(new NanoPayloads.Action(NanoPayloads.Action.SQUEEZE));
		}
	}

	/**
	 * A right-click that did nothing else (see GrappleUseMixin): with an empty hand, aimed at a block too far
	 * away to touch but within the grapple arm's reach, the arm shoots out for it. Fires once per press.
	 */
	public static void grappleClick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !useFresh || !worldHasMod() || !player.getMainHandItem().isEmpty()) {
			return;
		}
		if (com.jaymospowers.power.nanite.server.SuitSkin.ready(player) && !player.isShiftKeyDown()
			&& (minecraft.hitResult == null || minecraft.hitResult.getType() != HitResult.Type.BLOCK)) {
			useFresh = false;
			send(new NanoPayloads.Action(NanoPayloads.Action.DART));
			return;
		}
		if (minecraft.hitResult != null && minecraft.hitResult.getType() != HitResult.Type.MISS) {
			return; // something in reach: that's what a right-click is for
		}
		final NanoState state = NanoAttachments.get(player);
		final NanoForm form = state.form();
		if (!state.switchedOn(NanoFeatures.GRAPPLE) || player.isSpectator() || player.isPassenger() || player.getAbilities().flying || player.isInWater()
			|| form != NanoForm.HUMAN && form != NanoForm.GLIDER && form != NanoForm.THRUST && !com.jaymospowers.power.nanite.form.NanoArms.legsForm(form) && form != NanoForm.GRAPPLE) {
			return;
		}
		final BlockHitResult far = grappleAim(player);
		if (far == null) {
			return;
		}
		if (!state.feature(NanoFeatures.GRAPPLE)) {
			cold(state, NanoFeatures.GRAPPLE);
			return;
		}
		useFresh = false;
		send(new NanoPayloads.Grapple(far.getLocation()));
	}

	/** Where the grapple arm would grab, aiming where you look (within its reach), or null if there's nothing there. */
	static @Nullable BlockHitResult grappleAim(final LocalPlayer player) {
		final net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		final net.minecraft.world.phys.Vec3 end = eye.add(player.getViewVector(1.0F).scale(GrappleRules.RANGE));
		// (the blocks' own shapes, not the ones you get while you can slip through them: you still grab leaves and bars)
		final BlockHitResult far = player.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
			net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return far.getType() == HitResult.Type.BLOCK ? far : null;
	}

	/**
	 * Let go of the grapple arm's hold (jump: with a little hop, keeping the speed you have; crouch: just let go).
	 * Your own game stops pulling at once. False if the arm has hold of nothing.
	 */
	private static boolean grappleLetGo(final LocalPlayer player, final boolean hop) {
		final GrappleHold hold = GrappleRules.hold(player);
		if (hold == null || GrappleRules.releasedStart == hold.start()) {
			return false;
		}
		GrappleRules.releasedStart = hold.start();
		if (hop) {
			final net.minecraft.world.phys.Vec3 speed = player.getDeltaMovement();
			player.setDeltaMovement(speed.x, Math.max(speed.y, 0.0) + 0.32, speed.z);
		}
		send(new NanoPayloads.Action(NanoPayloads.Action.UNGRAPPLE));
		return true;
	}

	/**
	 * While the grapple arm pulls you: notice when you've got there (onto a top or a ledge you just land; up
	 * against a wall you hang on until the world says whether your nanite legs take hold), and give up if
	 * something's in the way and you stop getting closer.
	 */
	private static void grappleTick(final LocalPlayer player) {
		final GrappleHold hold = GrappleRules.hold(player);
		if (hold == null || GrappleRules.releasedStart == hold.start() || GrappleRules.hangingStart == hold.start()) {
			return;
		}
		if (hold.start() != grappleSeen) {
			grappleSeen = hold.start();
			grappleBest = Double.MAX_VALUE;
			grappleStuck = 0;
		}
		if (GrappleRules.elapsed(player, hold) < GrappleRules.SHOOT) {
			return;
		}
		if (GrappleRules.arrived(player, hold)) {
			final net.minecraft.world.phys.Vec3 speed = player.getDeltaMovement();
			if (GrappleRules.wall(player.level(), hold)) {
				GrappleRules.hangingStart = hold.start();
				player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			} else {
				GrappleRules.releasedStart = hold.start();
				player.setDeltaMovement(speed.x * 0.3, hold.face() == net.minecraft.core.Direction.DOWN ? 0.0 : Math.max(speed.y * 0.3, 0.05), speed.z * 0.3);
			}
			send(new NanoPayloads.Action(NanoPayloads.Action.GRAPPLE_ARRIVED));
			return;
		}
		final double distance = GrappleRules.distance(player, hold);
		if (distance < grappleBest - 0.05) {
			grappleBest = distance;
			grappleStuck = 0;
		} else if (++grappleStuck > GRAPPLE_STUCK) {
			grappleLetGo(player, false);
		}
	}

	/**
	 * The name shown when you change into a form. Back to your normal body says "Cube form", like the TikTok;
	 * a block disguise has none, since it already says "Disguised: Grass Block" (also like the TikTok).
	 */
	/** Last seen blending in (the chameleon), to say so when it starts. */
	private static boolean lastBlending;
	/** How many times each everyday form's name has shown this time playing, and how many times it shows at most. */
	private static final java.util.Map<NanoForm, Integer> LABELS_SHOWN = new java.util.EnumMap<>(NanoForm.class);
	private static final int EVERYDAY_LABELS = 2;
	/** How many times jumping out of the boat says how to get back in (each time the game starts). */
	private static final int BOAT_HINTS = 3;
	private static int boatHints;

	private static @Nullable String label(final NanoForm form) {
		return switch (form) {
			case HUMAN -> Txt.s("form.cube", "Cube form");
			case BOAT -> Txt.s("form.boat", "Boat form");
			case GLIDER -> Txt.s("form.glider", "Glider");
			case CUSHION -> null; // every fall of more than 3 blocks: no name popping up each time
			case SQUEEZE -> Txt.s("form.squeeze", "Squeeze");
			case LEGS -> Txt.s("form.legs", "Nanite legs");
			case RISEN -> Txt.s("form.risen", "Six legs");
			case BALL -> null; // (gone: never entered)
			case SWARM -> Txt.s("form.swarm", "Scout swarm");
			case WALL -> Txt.s("form.wall", "Shield wall");
			case BRIDGE -> Txt.s("form.bridge", "Bridge");
			case THRUST -> Txt.s("form.thrust", "Thrusters");
			case GRAPPLE -> null; // a quick move, like a jump: no name popping up every time
			case BLOCK, SAY, MOB -> null; // (the world says what you've become)
		};
	}

	/** Was the sprint key held down at the end of the last tick (a click while it's held is only its key repeating)? */
	private static boolean sprintWasDown;

	/** Gliding on the elytra inside you: a fresh press of sprint is a boost, a rocket's push, if there's the energy for it. */
	private static void boostTick(final Minecraft minecraft, final LocalPlayer player) {
		final boolean down = sprintHeld(minecraft);
		if (down && !sprintWasDown && minecraft.gui.screen() == null && FormRules.elytraBoostable(player)) {
			if (com.jaymospowers.power.nanite.form.EnergyRules.affords(player, com.jaymospowers.power.nanite.form.EnergyRules.ELYTRA_BOOST)) {
				send(new NanoPayloads.Action(NanoPayloads.Action.ELYTRA_BOOST));
			} else {
				label(Txt.s("label.boost_no_energy", "Not enough energy to boost"));
			}
		}
		sprintWasDown = down;
	}

	/**
	 * Is the sprint key held down right now, the key itself (with Toggle Sprint on, the game's own idea of it is whether
	 * you're sprinting, not the key)?
	 */
	private static boolean sprintHeld(final Minecraft minecraft) {
		final com.mojang.blaze3d.platform.InputConstants.Key key = com.mojang.blaze3d.platform.InputConstants.getKey(minecraft.options.keySprint.saveString());
		final boolean raw = key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD && key.getValue() >= 0
			&& com.mojang.blaze3d.platform.InputConstants.isKeyDown(key.getValue());
		return raw || !minecraft.options.toggleSprint().get() && minecraft.options.keySprint.isDown();
	}

	/**
	 * A jump press, for the thrusters: two quick presses in the air light them (creative players' two quick presses
	 * already switch on the game's own flying, so they light them from a glide instead), one press while gliding
	 * lights them too, and two quick presses while flying on them cut them.
	 */
	private static void thrustTap(final LocalPlayer player, final NanoState state) {
		final boolean quick = tick - lastJumpTap <= DOUBLE_TAP;
		final boolean quickAir = tick - lastJumpTap <= THRUST_TAP;
		lastJumpTap = tick;
		// (the limb thrusters too: a new host's scout swarm, until the real thrusters open)
		if (state.form() != NanoForm.THRUST && !com.jaymospowers.power.nanite.form.ThrustRules.usable(player, state)) {
			// (chilled, the same two presses that would light them say why they don't)
			if (quickAir && !player.onGround() && (state.form() == NanoForm.HUMAN || state.form() == NanoForm.GLIDER)
				&& NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.THRUST) && !player.getAbilities().mayfly && !player.isInWater() && !player.isPassenger()) {
				cold(state, NanoFeatures.THRUST);
			}
			return;
		}
		if (state.form() == NanoForm.THRUST) {
			if (quick) {
				lastJumpTap = -100;
				send(new NanoPayloads.Action(NanoPayloads.Action.UNTHRUST));
			}
		} else if (NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.THRUST) && state.form() == NanoForm.GLIDER) {
			// gliding: one press lights them
			lastJumpTap = -100;
			send(new NanoPayloads.Action(NanoPayloads.Action.THRUST));
		} else if (NanoSettings.gesture(com.jaymospowers.power.nanite.form.Gestures.THRUST) && state.form() == NanoForm.HUMAN && quickAir && !player.onGround()
			&& !player.getAbilities().mayfly && !player.isInWater() && !player.isPassenger() && !FormRules.hasRealGlider(player)
			&& (FormRules.elytraInside(player).isEmpty() || !state.feature(NanoFeatures.GLIDER))) {
			// (with an elytra inside, the second press opens it instead, and one more lights them)
			// two quick presses, the second one in the air: well clear of the ground they light at once; just above it, the
			// second one has to be held a moment (see the tick), so the next hop of someone bounding along never lights them
			// (switched off, they light from their own key instead; jumping twice still turns them off)
			lastJumpTap = -100;
			if (player.getDeltaMovement().y > -0.16 || player.level().noCollision(player, player.getBoundingBox().move(0.0, -THRUST_CLEAR, 0.0))) {
				lightThrusters(player);
			} else {
				thrustPending = tick;
			}
		}
	}

	/** Lights the thrusters (if the world agrees: the server checks it all again). */
	private static void lightThrusters(final LocalPlayer player) {
		send(new NanoPayloads.Action(NanoPayloads.Action.THRUST));
		// the jets catch you as they light (your own game moves you): no dropping back to the ground first
		if (com.jaymospowers.power.nanite.form.EnergyRules.affords(player, com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START)) {
			final net.minecraft.world.phys.Vec3 motion = player.getDeltaMovement();
			player.setDeltaMovement(motion.x, Math.max(motion.y, 0.2), motion.z);
		}
	}

	static void doubleTap(final LocalPlayer player, final NanoState state) {
		if (state.form() == NanoForm.BLOCK) {
			send(new NanoPayloads.Action(NanoPayloads.Action.UNDISGUISE));
			return;
		}
		if (state.form() == NanoForm.MOB) {
			// copying a mob: another mob in sight becomes the new copy; anywhere else, you change back
			final net.minecraft.world.entity.Entity target = copyTarget(player);
			if (target != null && !(target instanceof net.minecraft.world.entity.Avatar) && state.feature(NanoFeatures.MOB_COPY)) {
				send(new NanoPayloads.CopyMob(target.getId()));
			} else {
				send(new NanoPayloads.Action(NanoPayloads.Action.UNMOB));
			}
			return;
		}
		if (state.form() == NanoForm.HUMAN
			&& (cold(state, NanoFeatures.MIMIC) || cold(state, NanoFeatures.MOB_COPY) || cold(state, NanoFeatures.BLOCK))) {
			return;
		}
		if (state.form() == NanoForm.HUMAN) {
			final net.minecraft.world.entity.Entity target = copyTarget(player);
			if (target instanceof net.minecraft.world.entity.Avatar && state.feature(NanoFeatures.MIMIC)) {
				// a player (or a mannequin) in sight: copy their skin
				send(new NanoPayloads.Mimic(target.getId()));
				return;
			}
			if (target != null && !(target instanceof net.minecraft.world.entity.Avatar) && state.feature(NanoFeatures.MOB_COPY)) {
				// a mob in sight: become a nanite copy of it
				send(new NanoPayloads.CopyMob(target.getId()));
				return;
			}
			if (target == null && state.mimic().isPresent() && state.feature(NanoFeatures.MIMIC)) {
				// already copying someone's skin and looking elsewhere: your own back
				send(new NanoPayloads.Action(NanoPayloads.Action.UNMIMIC));
				return;
			}
		}
		if (!state.feature(NanoFeatures.BLOCK) || (state.form() != NanoForm.HUMAN && state.form() != NanoForm.SQUEEZE)) {
			return;
		}
		final HitResult hit = player.pick(NanoServer.DISGUISE_RANGE, 1.0F, false);
		if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult blockHit) {
			send(new NanoPayloads.Disguise(blockHit.getBlockPos()));
		}
	}

	/**
	 * What you're looking at that the body could copy, up to as far as a block disguise reaches and not behind a wall:
	 * a player or mannequin (their skin), or a mob small enough to copy. Null if nothing.
	 */
	static net.minecraft.world.entity.@Nullable Entity copyTarget(final LocalPlayer player) {
		final net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		final net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
		final net.minecraft.world.phys.Vec3 end = eye.add(look.scale(NanoServer.DISGUISE_RANGE));
		final HitResult wall = player.pick(NanoServer.DISGUISE_RANGE, 1.0F, false);
		final double reach = wall.getType() == HitResult.Type.MISS ? NanoServer.DISGUISE_RANGE * NanoServer.DISGUISE_RANGE
			: eye.distanceToSqr(wall.getLocation());
		final net.minecraft.world.phys.EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
			player, eye, end, player.getBoundingBox().expandTowards(look.scale(NanoServer.DISGUISE_RANGE)).inflate(1.0),
			entity -> entity != player && entity.isAlive() && !entity.isSpectator()
				&& (entity instanceof net.minecraft.world.entity.Avatar || com.jaymospowers.power.nanite.form.MobCopy.copyable(entity)), reach);
		return hit != null ? hit.getEntity() : null;
	}

	/** Spell something out with your body (already cleaned); the emote key repeats it. */
	public static void say(final String text) {
		lastSaid = text;
		send(new NanoPayloads.Say(text));
	}

	/** Does the world you're playing in have this mod? (If not, powers stay off and only the look changes.) */
	/** The keys for the powers that start with a gesture (unbound until set). */
	private static void gestureKeys(final LocalPlayer player, final NanoState state) {
		while (COPY_KEY.consumeClick()) {
			doubleTap(player, state);
		}
		while (RISE_KEY.consumeClick()) {
			if (com.jaymospowers.power.nanite.form.NanoArms.legsForm(state.form())) {
				send(new NanoPayloads.Action(NanoPayloads.Action.RISE));
			} else if (state.form() == NanoForm.HUMAN && state.feature(NanoFeatures.LEGS)) {
				label(Txt.s("label.legs_first", "Pour into the legs form first"));
			}
		}
		while (SWARM_KEY.consumeClick()) {
			if (state.form() == NanoForm.SWARM) {
				send(new NanoPayloads.Action(NanoPayloads.Action.UNSWARM));
			} else if (state.form() == NanoForm.HUMAN && state.feature(NanoFeatures.SWARM)) {
				send(new NanoPayloads.Action(NanoPayloads.Action.SWARM));
			} else if (state.form() == NanoForm.HUMAN) {
				cold(state, NanoFeatures.SWARM);
			}
		}
		while (THRUST_KEY.consumeClick()) {
			thrustKey(player, state);
		}
		if (thrustAfterHop >= 0 && tick >= thrustAfterHop) {
			thrustAfterHop = -1;
			if (!player.onGround() && state.form() == NanoForm.HUMAN) {
				send(new NanoPayloads.Action(NanoPayloads.Action.THRUST));
			}
		}
		while (GLIDE_KEY.consumeClick()) {
			send(new NanoPayloads.Action(NanoPayloads.Action.GLIDE));
		}
		while (BLAST_KEY.consumeClick()) {
			if (com.jaymospowers.power.nanite.form.KineticRules.releasesFrom(state.form()) && state.feature(NanoFeatures.KINETIC)
				&& NanoAttachments.charge(player) >= com.jaymospowers.power.nanite.form.KineticRules.MIN_RELEASE) {
				send(new NanoPayloads.Action(NanoPayloads.Action.KINETIC_KEY));
			} else if (state.feature(NanoFeatures.KINETIC)) {
				label(Txt.s("label.not_charged", "Not charged up yet: take some hits first"));
			}
		}
		while (BRIDGE_KEY.consumeClick()) {
			if (!cold(state, NanoFeatures.BRIDGE)) {
				send(new NanoPayloads.Action(NanoPayloads.Action.BRIDGE));
			}
		}
		while (LEGS_KEY.consumeClick()) {
			send(new NanoPayloads.Action(NanoPayloads.Action.LEGS));
		}
		while (BACK_LEGS_KEY.consumeClick()) {
			send(new NanoPayloads.Action(NanoPayloads.Action.BACK_LEGS));
		}
	}

	/** The thrusters' key (or the wheel): on (from the ground, a hop first), or off. */
	static void thrustKey(final LocalPlayer player, final NanoState state) {
		if (state.form() == NanoForm.THRUST) {
			send(new NanoPayloads.Action(NanoPayloads.Action.UNTHRUST));
		} else if ((state.form() == NanoForm.HUMAN || state.form() == NanoForm.GLIDER) && com.jaymospowers.power.nanite.form.ThrustRules.usable(player, state)) {
			if (player.onGround()) {
				player.jumpFromGround(); // a hop first: thrusters light in the air
				thrustAfterHop = tick + 2;
			} else {
				send(new NanoPayloads.Action(NanoPayloads.Action.THRUST));
			}
		} else if (state.form() == NanoForm.HUMAN || state.form() == NanoForm.GLIDER) {
			cold(state, NanoFeatures.THRUST);
		}
	}

	/** Tells the world which gestures are switched on (it checks the bridge's and the legs rising at a wall itself). */
	public static void sendGestures() {
		send(new NanoPayloads.GestureBits(NanoSettings.gestures));
	}

	/** Tells the world the suit's colors (it passes them on to everyone). */
	public static void sendSuitColors() {
		// (a world with an older version of the mod doesn't know suit colors: nothing to tell it)
		if (ClientPlayNetworking.canSend(NanoPayloads.SuitColorPick.TYPE)) {
			ClientPlayNetworking.send(new NanoPayloads.SuitColorPick(com.jaymospowers.power.nanite.form.SuitColors.pack(NanoSettings.suitPlates, NanoSettings.suitLights, NanoSettings.suitSteps)));
		}
	}

	public static boolean worldHasMod() {
		return ClientPlayNetworking.canSend(NanoPayloads.Action.TYPE);
	}

	public static void send(final CustomPacketPayload payload) {
		if (worldHasMod()) {
			ClientPlayNetworking.send(payload);
		}
	}
}
