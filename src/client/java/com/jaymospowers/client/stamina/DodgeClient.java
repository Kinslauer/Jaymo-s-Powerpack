package com.jaymospowers.client.stamina;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.freerun.LandingRoll;
import com.jaymospowers.stamina.Dodge;
import com.jaymospowers.stamina.Feathers;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The dodge on this side (see {@link Dodge}): the Dodge key (Left Alt). It goes the way the movement keys point, any way
 * (back with none held), at once, and the server is told. One press: let go before {@link Dodge#ROLL_HOLD_TICKS} it's the dash; held, the dash goes on
 * into the roll (once, till you're back upright); still held as the roll comes onto its feet you go on down into prone. A
 * press in a dodge's last {@link #BUFFER} ticks of cooldown is kept and goes as it ends, so dashes run into each other.
 * <p>It's the same in combat mode: on the ground its own dash no longer answers ({@code ClientCombatMixin}); in the
 * air it still does (the air combo's cancel), and stunned, its evasive.
 * <p>In the air the key is the air's, as it was: a dive over water, the shield vault, the flip, a trick, the dive over land, and
 * the landing roll. Jump just after a backward dash throws the backflip ({@link #tickBackflip}, {@code AcrobaticsClient}).
 */
public final class DodgeClient {
	private static @Nullable KeyMapping dodgeKey;
	/** Quick feet's run of dashes ({@link Dodge#nextGap}). */
	private static final java.util.ArrayDeque<Long> RUN = new java.util.ArrayDeque<>();
	/** Ticks until the next dodge (the server's {@link Dodge#COOLDOWN}, kept here too so the hop isn't spent twice). */
	private static int cooldown;
	/** (0.15.67) Ticks left in which a dodge pressed in the air still rolls you as you land ({@link LandingRoll}; everyone's since Motion patch 0). */
	private static int landingRoll;
	/** Ticks since this player last dodged (the HUD flashes the row). */
	public static int sinceDodge = Integer.MAX_VALUE;
	/** A press this close to the cooldown's end (ticks) is kept, and goes as it ends. */
	private static final int BUFFER = 4;
	/** A fall past this hurts (blocks; a hop's drop doesn't); a foe of an air combo this near keeps Alt the air dash. */
	private static final double HARD_FALL = 2.5, COMBO_NEAR = 6.0;
	/** The server's copy of a dodge of ours starts at most about this much after ours (ticks). */
	private static final int SERVER_BEHIND = 10;
	/** Our own dodge: its kind, when it started (client game time; MIN_VALUE: none) and its way. Drawn at once ({@link EvadePose}). */
	static int kind = Dodge.DASH;
	static long start = Long.MIN_VALUE;
	static float wayX, wayZ;
	/** How our own dodge is drawn ({@link Dodge#look}), as we work it out; the server's word for it once its copy is back ({@link #look(Player)}). */
	static int look = Dodge.LOOK_OURS;
	/** Client game time our own last dodge was over: the server's copy of it, a little behind ours, isn't drawn after. */
	static long ended = Long.MIN_VALUE;
	/** The roll under way is a vampire's cloud of bats (Kingdoms' {@code BatCloud}), as the server will have it. */
	static boolean cloud;
	/** Rolled since we were last upright; the key's still held from this dodge's press; a press is waiting for the cooldown. */
	private static boolean rolled, holding, buffered;
	/** The dash now under way is the spirit's pull (Kingdoms' spirit-stands b9): drawn at {@link Dodge#PULL_SPEED}. */
	private static boolean pulled;
	/** The dash under way is the short forward step (Andy's KingdomCome pick d6). */
	private static boolean stepping;
	/** Client game time our own last backward dash started (MIN_VALUE: none); Jump was down last tick. */
	private static long backDashAt = Long.MIN_VALUE;
	private static boolean jumpWasDown;
	/** The Dodge key was down last tick: a press is the key going down, once, however long it's held. */
	private static boolean keyWasDown;

	/** How our own dodge under way is drawn: the server's word once its copy of it is back, ours till then. */
	static int look(Player player) {
		Dodge.Rolling rolling = player.getAttached(Dodge.ROLLING);
		return rolling != null && rolling.kind() == kind && rolling.start() >= start && rolling.start() - start <= SERVER_BEHIND ? rolling.look() : look;
	}

	/** Forgets our last own roll, so the next roll drawn for us is the server's copy (a leap off a mount ends in one the server throws). */
	public static void forgetRoll() {
		start = Long.MIN_VALUE;
		holding = false;
		buffered = false;
	}

	/** Leaving the ground faster than this upward (blocks/tick) is a jump, not a step off an edge. */
	static final double JUMP_RISE = 0.1;
	/** We were on the ground last tick; we're in the air off a jump; this jump's flip is spent. */
	private static boolean wasOnGround = true, jumped, flipped;
	/** This time in the air's dive over land is spent (one a jump). */
	private static boolean airDived;

	private DodgeClient() {
	}

	/**
	 * The Dodge key is held (Sneak + it zooms, see {@code SneakZoom}). (0.20.79) Read off the keyboard itself as well as the
	 * key mapping: Andy's Shift + Alt didn't zoom in 0.20.74-0.20.77 though the double tap did, so something between the
	 * key event and the mapping drops Alt while Shift is down. Left Alt itself always counts, wherever the Dodge key is.
	 */
	public static boolean keyDown() {
		KeyMapping key = dodgeKey;
		if (key == null) {
			return false;
		}
		if (key.isDown() || InputConstants.isKeyDown(InputConstants.KEY_LALT)) {
			return true;
		}
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		return bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0 && InputConstants.isKeyDown(bound.getValue());
	}

	/** The Dodge key's mapping (the move hints name its binding), or null before {@link #init}. */
	public static @Nullable KeyMapping key() {
		return dodgeKey;
	}

	public static void init() {
		dodgeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.dodge", InputConstants.KEY_LALT, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(DodgeClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (cooldown > 0) {
			cooldown--;
		}
		if (sinceDodge < Integer.MAX_VALUE) {
			sinceDodge++;
		}
		boolean down = keyDown();
		if (player == null || minecraft.gui.screen() != null) {
			landingRoll = 0;
			keyWasDown = down;
			holding = false;
			buffered = false;
			if (player == null) {
				start = Long.MIN_VALUE;
				ended = Long.MIN_VALUE;
			}
			return;
		}
		boolean ground = player.onGround();
		if (ground || player.isInWater() || player.isPassenger()) {
			com.jaymospowers.client.freerun.moves.AcrobaticsClient.grounded();
		}
		if (ground) {
			jumped = false;
			flipped = false;
			airDived = false;
		} else if (wasOnGround && player.getDeltaMovement().y > JUMP_RISE) {
			jumped = true;
			// (Kingdoms' spirit-stands b9) a jump while sprinting with a mana spirit out: it throws you into a longer leap
			leap(player);
		}
		wasOnGround = ground;
		boolean clicked = false;
		KeyMapping key = dodgeKey;
		while (key != null && key.consumeClick()) {
			clicked = true;
		}
		// one press, one move: the key going down (or a tap quicker than a tick), never its repeats while held;
		// (0.20.74) Sneak + Alt is the zoom (SneakZoom), not a dodge
		// (Andy, 2026-11-26) with a fishing line out, Alt is the zoom alone (SneakZoom): no dash, roll or dive to drop the cast
		// (Andy, 2026-12-01) and none while zoomed in by anything: a spyglass, a gun's sights, the scan lens (SneakZoom#zoomed)
		boolean wanted = (down || clicked) && !keyWasDown && !com.jaymospowers.client.SneakZoom.ownsAlt();
		keyWasDown = down;
		if (wanted && com.jaymospowers.client.CrawlTaps.rollUp(player)) {
			// (Andy) felled by a leg blow: the roll gets you back on your feet
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && com.jaymospowers.core.Crawl.crawling(player)) {
			// (Andy, 2026-11-28: "you shouldnt be able to dash while prone") lying prone, Alt is no dash, roll or dive
			// (a leg blow's roll back up is above, and stays)
			wanted = false;
			landingRoll = 0;
		}
		boolean clash = com.jaymospowers.client.combat.FightingClient.active();
		if (wanted && com.jaymospowers.power.chrono.ChronoFlow.stunned(player)) {
			// in a Time Flow stun Alt is the evasive and nothing else (in combat mode it goes as the fight's dash, which escapes it)
			if (clash && ClientPlayNetworking.canSend(com.jaymospowers.combat.Fighting.Dash.TYPE)) {
				ClientPlayNetworking.send(new com.jaymospowers.combat.Fighting.Dash(fightWay(player)));
			} else if (!clash && ClientPlayNetworking.canSend(com.jaymospowers.power.chrono.ChronoFlow.Escape.TYPE)) {
				ClientPlayNetworking.send(new com.jaymospowers.power.chrono.ChronoFlow.Escape());
			}
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && com.jaymospowers.client.power.chrono.ChronoFlowClient.slip(player)) {
			// in Time Flow with a red blow marked on you, Alt answers it: round to its back, no dash (Crowd-Fights-Plan step 3)
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && clash && landingSoon(player)) {
			// in combat mode too, a fall about to land is the landing roll's (the air dash stands aside)
			wanted = false;
			landingRoll = LandingRoll.EARLY_TICKS;
		}
		if (wanted && com.jaymospowers.combat.Vent.held(player) && !com.jaymospowers.client.combat.FightingClient.stunned()
			&& ClientPlayNetworking.canSend(com.jaymospowers.combat.Vent.Ask.TYPE)) {
			// (Andy, 2026-12-08) flinching from a blow or knocked flat: the dodge is the evasive's vent (combat.Vent;
			// the server spends a full evasive meter on it, or nothing happens)
			ClientPlayNetworking.send(new com.jaymospowers.combat.Vent.Ask());
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && com.jaymospowers.combat.Tempo.dodgeLocked(player) && !Dodge.quickFeet.test(player)) {
			// (a flinch, or the recovery after a miss: no dodge out of it, combat.Tempo)
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && (clash && !player.onGround() || com.jaymospowers.client.combat.FightingClient.stunned())) {
			// combat mode's: the air dash (the air combo's cancel), or stunned, the evasive (combat.Fighting), the way the
			// movement keys say
			if (ClientPlayNetworking.canSend(com.jaymospowers.combat.Fighting.Dash.TYPE)) {
				ClientPlayNetworking.send(new com.jaymospowers.combat.Fighting.Dash(fightWay(player)));
			}
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && com.jaymospowers.client.power.chrono.ChronoFlickerClient.step(player)) {
			// a Chrono overclocked in a low gear, with left, right, back or jump held: a blur step instead of the dash
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && dive(player)) {
			// (Andy, 2026-11-22) at an edge over deep water, or falling over it: a dive, head first
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && vault(player)) {
			// (0.21.22) in the air over a raised shield: the vault, not a roll
			wanted = false;
		}
		if (wanted && jumped && !flipped && tryFlip(player)) {
			// in the air off a jump, armed and schooled: the flip, once a jump
			wanted = false;
			flipped = true;
			landingRoll = 0;
		}
		if (wanted && !player.onGround() && com.jaymospowers.client.freerun.moves.AcrobaticsClient.trick(player)) {
			// in the air with time to spare before the ground: a trick (Acrobatics); nearer the ground the press is the landing roll's
			wanted = false;
			landingRoll = 0;
		}
		if (wanted && !airDived && airDive(player)) {
			// (Andy, 2026-11-23) in the air over land with no flip or trick to throw: the head-first dive, then the roll as you land
			wanted = false;
			airDived = true;
			landingRoll = com.jaymospowers.water.Dives.AIR_DIVE_ROLL_TICKS;
		}
		if (wanted && !player.onGround() && player.getDeltaMovement().y < 0.0) {
			// falling: held until you land
			landingRoll = LandingRoll.EARLY_TICKS;
		} else if (wanted) {
			tryDodge(player, false);
		}
		if (landingRoll > 0) {
			if (player.onGround()) {
				landingRoll = 0;
				tryDodge(player, true);
			} else if (player.isInWater() || player.getAbilities().flying) {
				landingRoll = 0;
			} else {
				landingRoll--;
			}
		}
		if (buffered && cooldown <= 0) {
			buffered = false;
			tryDodge(player, false);
		}
		tickBackflip(minecraft, player);
		tickGround(player, down);
	}

	/**
	 * (Andy, 2026-11-23) "The dive should be activated upon using alt in mid air. That way a quick space + alt gets you the
	 * dive everytime. And it can also be used to evade on the ground this way." Over land, in the air: thrown head first
	 * the way the movement keys point (forward with none, or Back alone unless locked on, as the roll), with a little
	 * lift; the landing roll that follows is the evade. Everyone sees it ({@code Dives#DIVING}, drawn by DivePose).
	 */
	private static boolean airDive(LocalPlayer player) {
		if (cooldown > 0 || !com.jaymospowers.water.Dives.canAirDive(player) || !Dodge.canDodge(player) || FreerunClient.active()
			|| !ClientPlayNetworking.canSend(com.jaymospowers.water.Dives.DiveKey.TYPE)) {
			return false;
		}
		Input input = player.input.keyPresses;
		float forward = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		if (com.jaymospowers.client.LockOnClient.locked() == null && forward < 0.0F) {
			forward = 0.0F;
		}
		if (forward == 0.0F && strafe == 0.0F) {
			forward = 1.0F;
		}
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double len = Math.sqrt(forward * forward + strafe * strafe);
		double x = (strafe * Mth.cos(yaw) - forward * Mth.sin(yaw)) / len, z = (forward * Mth.cos(yaw) + strafe * Mth.sin(yaw)) / len;
		double push = com.jaymospowers.water.Dives.AIR_DIVE_PUSH;
		player.setDeltaMovement(x * push, Math.max(player.getDeltaMovement().y, com.jaymospowers.water.Dives.AIR_DIVE_LIFT), z * push);
		com.jaymospowers.client.water.DivePose.localDive = player.level().getGameTime();
		ClientPlayNetworking.send(new com.jaymospowers.water.Dives.DiveKey());
		sinceDodge = 0;
		return true;
	}

	/** The Dodge key over deep water: off the edge head first with no hop, or the fall turned into a dive (Dives). */
	private static boolean dive(LocalPlayer player) {
		int from = com.jaymospowers.water.Dives.diveFrom(player);
		if (from == com.jaymospowers.water.Dives.NO_DIVE || !ClientPlayNetworking.canSend(com.jaymospowers.water.Dives.DiveKey.TYPE)) {
			return false;
		}
		if (from == com.jaymospowers.water.Dives.EDGE) {
			Vec3 out = Vec3.directionFromRotation(0.0F, player.getYRot());
			player.setDeltaMovement(out.x * com.jaymospowers.water.Dives.LAUNCH_OUT, com.jaymospowers.water.Dives.LAUNCH_UP,
				out.z * com.jaymospowers.water.Dives.LAUNCH_OUT);
		}
		com.jaymospowers.client.water.DivePose.localDive = player.level().getGameTime();
		ClientPlayNetworking.send(new com.jaymospowers.water.Dives.DiveKey());
		return true;
	}

	/**
	 * Andy (2026-11-29): the backflip is "activated with a backward dodge and jumping shortly after initiating the dodge".
	 * Jump going down within {@link com.jaymospowers.freerun.moves.Acrobatics#BACKFLIP_WINDOW} of our backward dash (not
	 * once it has gone on into the roll) throws the backflip ({@code AcrobaticsClient}): the dash ends there and the flip
	 * draws.
	 */
	private static void tickBackflip(Minecraft minecraft, LocalPlayer player) {
		boolean jump = minecraft.options.keyJump.isDown();
		boolean pressed = jump && !jumpWasDown;
		jumpWasDown = jump;
		if (backDashAt == Long.MIN_VALUE) {
			return;
		}
		long since = player.level().getGameTime() - backDashAt;
		if (since > com.jaymospowers.freerun.moves.Acrobatics.BACKFLIP_WINDOW || kind != Dodge.DASH || start == Long.MIN_VALUE) {
			backDashAt = Long.MIN_VALUE;
			return;
		}
		if (pressed && com.jaymospowers.client.freerun.moves.AcrobaticsClient.backflip(player)) {
			backDashAt = Long.MIN_VALUE;
			forgetRoll();
			ended = player.level().getGameTime() + SERVER_BEHIND;
			cooldown = Math.max(cooldown, Dodge.COOLDOWN);
			sinceDodge = 0;
		}
	}

	/**
	 * Our dodge along the ground: its speed tick by tick, whatever the movement keys say; a held dash on into the roll; and a
	 * roll still held as it comes onto its feet on down into prone, sliding on along its way ({@code ProneTransition}'s slide).
	 */
	private static void tickGround(LocalPlayer player, boolean down) {
		if (!down || com.jaymospowers.client.SneakZoom.zoomed(player)) {
			// a dash zoomed into midway (Shift joined a held Alt, a sight raised) doesn't go on into the roll
			holding = false;
		}
		if (start == Long.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		long t = now - start;
		if (kind == Dodge.FLIP && t < Dodge.FLIP_TICKS) {
			return;
		}
		if (t < 0 || t >= Dodge.drawn(kind) || player.isPassenger() || player.isInWater() || com.jaymospowers.core.Crawl.crawling(player)) {
			start = Long.MIN_VALUE;
			holding = false;
			ended = now;
			return;
		}
		if (kind == Dodge.DASH && holding && !stepping && t >= Dodge.ROLL_HOLD_TICKS && !rolled && player.onGround() && Feathers.canSpend(player, Dodge.quick(player, Dodge.COST - Dodge.DASH_COST))
			&& Dodge.spiritCarries(player)) {
			// (Kingdoms' spirit-stands b9) no roll with a mana spirit out: it pulls you on through, upright
			rolled = true;
			pulled = true;
			start = now;
			look = Dodge.LOOK_OURS;
			sendExtend();
			t = 0;
		} else if (kind == Dodge.DASH && holding && !stepping && t >= Dodge.ROLL_HOLD_TICKS && !rolled && player.onGround() && Feathers.canSpend(player, Dodge.quick(player, Dodge.COST - Dodge.DASH_COST))) {
			begin(player, Dodge.ROLL, now);
			// a vampire's held dodge goes as a cloud of bats (Kingdoms' BatCloud): no going on into prone, no tumble in view
			cloud = com.jaymospowers.compat.KingdomsCompat.batCloudUnlocked(player);
			sendExtend();
			t = 0;
		}
		double[] speeds = kind == Dodge.DASH ? pulled ? Dodge.PULL_SPEED : Dodge.DASH_SPEED : Dodge.ROLL_SPEED;
		if (t < speeds.length && (player.onGround() || t < 2)) {
			// (across its way a little of your own motion is kept, so a wall still turns you along it)
			Vec3 motion = player.getDeltaMovement();
			double across = (motion.x * -wayZ + motion.z * wayX) * 0.3;
			double speed = speeds[(int)t] * (stepping && kind == Dodge.DASH ? Dodge.STEP_SHARE : 1.0);
			player.setDeltaMovement(wayX * speed - wayZ * across, motion.y, wayZ * speed + wayX * across);
		}
		if (kind == Dodge.ROLL && t == Dodge.ROLL_TICKS && holding && !cloud && player.onGround() && !FreerunClient.active()
			&& !com.jaymospowers.client.CrawlTaps.prone() && com.jaymospowers.core.Crawl.canCrawl(player)) {
			// (Andy, 2026-11-28, MGSV's prone) still held: straight on down, the roll's way carried on into a slide onto the belly
			holding = false;
			com.jaymospowers.client.CrawlTaps.goProne(player, false);
			player.setDeltaMovement(wayX * Dodge.PRONE_SLIDE_SPEED, player.getDeltaMovement().y, wayZ * Dodge.PRONE_SLIDE_SPEED);
			start = Long.MIN_VALUE;
			ended = now;
		}
	}

	/** Our dodge (or its going on into a roll) starts now, along {@link #wayX}, {@link #wayZ}. */
	private static void begin(LocalPlayer player, int what, long now) {
		kind = what;
		pulled = false;
		cloud = false;
		start = now;
		look = Dodge.LOOK_OURS;
		cooldown = what == Dodge.DASH ? Dodge.nextGap(player, RUN, now) : Dodge.COOLDOWN;
		if (what == Dodge.ROLL) {
			rolled = true;
			// the body is the low one for the roll (Dodge#rollingLow), at once
			Dodge.localRollId = player.getId();
			Dodge.localRollStart = now;
		}
	}

	/** A sprinting jump with a mana spirit out (spirit-stands b9): the spirit throws you into a leap, for the roll's feathers. */
	private static void leap(LocalPlayer player) {
		if (!player.isSprinting() || cooldown > 0 || !Dodge.spiritCarries(player) || player.isPassenger() || player.isInWater()
			|| player.getAbilities().flying || FreerunClient.active() || !Feathers.canSpend(player, Dodge.quick(player, Dodge.COST))) {
			return;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(facing.x * Dodge.LEAP_SPEED, motion.y + Dodge.LEAP_UP, facing.z * Dodge.LEAP_SPEED);
		cooldown = Dodge.COOLDOWN;
		sinceDodge = 0;
		if (ClientPlayNetworking.canSend(Dodge.Leap.TYPE)) {
			ClientPlayNetworking.send(new Dodge.Leap((float)facing.x, (float)facing.z));
		}
	}

	private static void sendExtend() {
		if (ClientPlayNetworking.canSend(Dodge.Extend.TYPE)) {
			ClientPlayNetworking.send(new Dodge.Extend());
		}
	}

	/**
	 * (0.21.22) Andy: "the input should be jump plus alt key or roll bind in mid air". Dodge pressed in the air with a foe's
	 * raised shield close ahead vaults him ({@link com.jaymospowers.combat.ShieldVault}): pushed up and over at once, and
	 * the server told. True if it was a vault (one too big still takes the press, and the server says so).
	 */
	private static boolean vault(LocalPlayer player) {
		if (!com.jaymospowers.combat.ShieldVault.canVault(player)) {
			return false;
		}
		net.minecraft.world.entity.LivingEntity foe = com.jaymospowers.combat.ShieldVault.target(player, 0.0);
		if (foe == null) {
			return false;
		}
		if (!com.jaymospowers.core.TreeLocks.check(player, com.jaymospowers.core.TreeLocks.SHIELD_VAULT)) {
			// (Andy's skill-tree locks) learned: Shield Vault, on Strength's Combat Arts (the press goes to a plain dodge)
			return false;
		}
		if (!com.jaymospowers.combat.ShieldVault.tooBig(player, foe)) {
			Vec3 push = com.jaymospowers.combat.ShieldVault.push(player, foe);
			player.setDeltaMovement(push);
			player.setSprinting(false);
			landingRoll = 0;
		}
		ClientPlayNetworking.send(new com.jaymospowers.combat.ShieldVault.Ask(foe.getId()));
		return true;
	}

	/**
	 * Andy: "its tied to weapon forms but activated by dodging in midair, after a jump". Dodge pressed in the air off a
	 * jump, a weapon in hand and Weapon Forms learnt ({@link Dodge#canFlip}): a somersault the way the movement keys point
	 * (forward with none held), with a little push (and a lift for those {@link Dodge#flipLift} names), for {@link Dodge#FLIP_COST} feathers. It evades like a dodge.
	 */
	private static boolean tryFlip(LocalPlayer player) {
		if (cooldown > 0 || player.isSpectator() || !Dodge.canFlip(player) || FreerunClient.active() || com.jaymospowers.boxing.Boxing.boxing(player)
			|| !Feathers.canSpend(player, Dodge.quick(player, Dodge.FLIP_COST))) {
			return false;
		}
		Input input = player.input.keyPresses;
		float forward = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		if (forward == 0.0F && strafe == 0.0F) {
			forward = 1.0F;
		}
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
		Vec3 dir = new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin).normalize();
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(dir.x * Dodge.FLIP_SPEED + motion.x * Dodge.FLIP_KEEP, Dodge.flipLift(player) > 0.0 ? Math.max(motion.y, 0.0) * 0.5 + Dodge.flipLift(player) : motion.y,
			dir.z * Dodge.FLIP_SPEED + motion.z * Dodge.FLIP_KEEP);
		cooldown = Dodge.nextGap(player, RUN, player.level().getGameTime());
		sinceDodge = 0;
		kind = Dodge.FLIP;
		start = player.level().getGameTime();
		wayX = (float)dir.x;
		wayZ = (float)dir.z;
		holding = false;
		if (ClientPlayNetworking.canSend(Dodge.Flip.TYPE)) {
			ClientPlayNetworking.send(new Dodge.Flip((float)dir.x, (float)dir.z));
		}
		return true;
	}

	/**
	 * Andy (2026-11-30): the landing roll in combat mode, where Alt in the air is the fight's air dash. A fall that would hurt
	 * ({@link #HARD_FALL}), close enough to the ground to roll out of, and no foe of an air combo up beside us: Alt is the roll.
	 */
	public static boolean landingSoon(LocalPlayer player) {
		return !player.onGround() && player.getDeltaMovement().y < 0.0 && player.fallDistance > HARD_FALL && !player.isInWater() && !player.isPassenger()
			&& !player.getAbilities().flying && !player.isFallFlying() && !com.jaymospowers.client.combat.FightingClient.stunned()
			&& com.jaymospowers.client.freerun.moves.AcrobaticsClient.ticksToGround(player) <= LandingRoll.EARLY_TICKS
			&& player.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, player.getBoundingBox().inflate(COMBO_NEAR),
				e -> e != player && Boolean.TRUE.equals(e.getAttached(com.jaymospowers.mortal.AirCombo.STEPPABLE))).isEmpty();
	}

	/** {@code landing}: a landing roll, which goes forward when no movement key is held. */
	private static void tryDodge(LocalPlayer player, boolean landing) {
		if (com.jaymospowers.client.SneakZoom.zoomed(player)) {
			// (Andy, 2026-12-01: "dash should not fire when zoomed") a press kept for the cooldown's end, or a roll as you
			// land, goes nowhere while zoomed in
			buffered = false;
			return;
		}
		if (cooldown > 0 && cooldown <= BUFFER && !landing) {
			buffered = true;
			return;
		}
		if (cooldown > 0 || player.isSpectator() || !Dodge.canDodge(player) || FreerunClient.active()) {
			return;
		}
		// (not while landing: that press is the landing roll, which takes the fall's sting)
		if (!landing && com.jaymospowers.boxing.Boxing.boxing(player)) {
			// boxing: the style's own evade (a slip, a pull, a shoulder roll) in place of the roll
			if (com.jaymospowers.client.boxing.BoxingClient.evade(player)) {
				cooldown = com.jaymospowers.boxing.BoxingEvades.COOLDOWN;
				sinceDodge = 0;
			}
			return;
		}
		if (com.jaymospowers.client.freerun.moves.RunMovesClient.safetyTap(player, landing)) {
			// (ParCool track B) at touchdown with no direction held: the safety tap, not a roll
			cooldown = Dodge.COOLDOWN;
			return;
		}
		if (!Feathers.canSpend(player, Dodge.quick(player, Dodge.STEP_COST))) {
			return;
		}
		Input input = player.input.keyPresses;
		float forward = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		if (forward == 0.0F && strafe == 0.0F) {
			// (Andy, 2026-12-18: "pressing alt wihtout a movement input should always do the quick backdodge ... hold should
			// still roll as now") nothing held: the quick dash back, locked on or not; held, it goes on into the roll back
			// along the same way, then prone. A landing roll still goes forward.
			forward = landing ? 1.0F : -1.0F;
		}
		// the movement keys turned to the world by the player's facing (as vanilla's own input is)
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
		Vec3 dir = new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin).normalize();
		long now = player.level().getGameTime();
		player.setSprinting(false);
		sinceDodge = 0;
		if (start == Long.MIN_VALUE || kind == Dodge.FLIP || now - start >= Dodge.drawn(kind)) {
			// upright since the last one: a roll's ours again
			rolled = false;
		}
		wayX = (float)dir.x;
		wayZ = (float)dir.z;
		holding = keyDown();
		// (Kingdoms' spirit-stands b9) a landing roll with a mana spirit out is its pulled dash, upright
		boolean carried = landing && Dodge.spiritCarries(player);
		begin(player, landing && !carried ? Dodge.ROLL : Dodge.DASH, now);
		pulled = carried;
		if (carried) {
			rolled = true;
		}
		// a swing under way is cut here and now, not when the server's word of it comes back: the dash is drawn clean
		com.jaymospowers.client.combat.FightingClient.cutForDodge(player);
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		// a backward dash: Jump soon after it throws the backflip (tickBackflip)
		backDashAt = !landing && dir.x * facing.x + dir.z * facing.z < Dodge.BACKWARD_COS ? now : Long.MIN_VALUE;
		boolean clash = com.jaymospowers.client.combat.FightingClient.active();
		// (Andy's KingdomCome pick d6) locked on, straight ahead: their short forward step, half a dash's way
		stepping = Dodge.forwardStep(player, !landing, clash, dir.x * facing.x + dir.z * facing.z);
		look = Dodge.look(player, !landing, clash, dir.x * facing.x + dir.z * facing.z);
		if (ClientPlayNetworking.canSend(Dodge.Start.TYPE)) {
			ClientPlayNetworking.send(new Dodge.Start((float)dir.x, (float)dir.z, !landing, clash));
		}
	}

	/** The way combat mode's dash goes by the movement keys held ({@code Fighting.FRONT} and the rest): sideways first, then back. */
	private static int fightWay(net.minecraft.client.player.LocalPlayer player) {
		net.minecraft.world.phys.Vec2 move = player.input.getMoveVector();
		if (move.x > 0.1F) {
			return com.jaymospowers.combat.Fighting.LEFT;
		}
		if (move.x < -0.1F) {
			return com.jaymospowers.combat.Fighting.RIGHT;
		}
		return move.y < -0.1F ? com.jaymospowers.combat.Fighting.BACK : com.jaymospowers.combat.Fighting.FRONT;
	}
}
