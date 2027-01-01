package com.jaymospowers.client.fight;

import com.jaymospowers.client.CrawlTaps;
import com.jaymospowers.client.HeldKeys;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.SneakZoom;
import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.client.freerun.moves.AcrobaticsClient;
import com.jaymospowers.client.freerun.moves.RunMovesClient;
import com.jaymospowers.client.power.chrono.ChronoFlickerClient;
import com.jaymospowers.client.power.chrono.ChronoFlowClient;
import com.jaymospowers.client.water.DivePose;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.fight.Dodge;
import com.jaymospowers.fight.Evade;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.freerun.LandingRoll;
import com.jaymospowers.freerun.moves.Acrobatics;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.stamina.Feathers;
import com.jaymospowers.water.Dives;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Your side of the dodge and the dash ({@link Dodge}): the Dodge key (Left Alt). On the ground it goes the way the movement
 * keys point (back with none held) at once, and the server is told. Let go before {@link Dodge#ROLL_HOLD_TICKS} it's the
 * step; held, it goes on into the roll, once till you're upright; still held as the roll comes onto its feet, down into
 * prone. A press in the last {@link #BUFFER} ticks of the wait, or while a stroke is about to give way, is kept and goes as
 * it can. A boxer's fists throw their style's own evade in place of the step ({@link Evade}). In the air in combat mode it's the dash, once a jump. Jump just after a backward step is the backflip.
 *
 * <p>The same key is also the zoom's with Sneak ({@link SneakZoom}), and in the air or in their own moments the dives', the
 * tricks', Chrono's and a felled body's roll back up, each asked in turn before the dodge.
 *
 * <p>With the {@code dodge} module off (here or on the server) nothing on the ground answers the key, nor the dives and the
 * landing roll that are dodges in the air; with {@code dash} off, combat mode's press in the air is as it is out of it.
 */
public final class DodgeClient {
	/** A press this close to when it can go (ticks) is kept, and goes then. */
	private static final int BUFFER = 4;
	/** A fall past this hurts (blocks): in combat mode, about to land from one, the key is the landing roll's and not the dash's. */
	private static final double HARD_FALL = 2.5;
	/** The server's copy of a dodge of ours starts at most about this much after ours (ticks). */
	private static final int SERVER_BEHIND = 10;
	/** Leaving the ground faster than this upward (blocks a tick) is a jump, not a step off an edge. */
	private static final double JUMP_RISE = 0.1;

	private static @Nullable KeyMapping dodgeKey;
	private static final ArrayDeque<Long> RUN = new ArrayDeque<>();
	private static int cooldown, landingRoll, buffered;
	/** Our own dodge: its kind, when it started (client game time; MIN_VALUE: none), its way and look. Drawn at once ({@link EvadePose}). */
	static int kind = Dodge.STEP;
	static long start = Long.MIN_VALUE;
	static float wayX, wayZ;
	static boolean acrobatic;
	/** Client game time our own last dodge was over: the server's copy of it, a little behind ours, isn't drawn after. */
	static long ended = Long.MIN_VALUE;
	/** The roll under way is a vampire's cloud of bats (Kingdoms' {@code BatCloud}). */
	static boolean cloud;
	/** Rolled since we were last upright; the key's still held from this dodge's press; it's the spirit's pull; it's the short step. */
	private static boolean rolled, holding, pulled, stepping;
	private static long backStepAt = Long.MIN_VALUE;
	private static boolean jumpWasDown, keyWasDown, wasOnGround = true;
	/** Air dashes used since last touching ground; ticks till the next. */
	private static int airDashed;
	private static int airWait;

	private DodgeClient() {
	}

	/** Forgets our last own roll, so the next drawn for us is the server's copy (a leap off a mount ends in one the server throws). */
	public static void forgetRoll() {
		start = Long.MIN_VALUE;
		holding = false;
		buffered = 0;
	}

	/**
	 * The Dodge key is held, read off the keyboard itself as well as the key mapping: with Shift down something between the
	 * key event and the mapping drops Alt. A Dodge key bound to a mouse button counts held as well.
	 */
	public static boolean keyDown() {
		KeyMapping key = dodgeKey;
		return key != null && (key.isDown() || HeldKeys.down(KeyMappingHelper.getBoundKeyOf(key)));
	}

	/** The Dodge key's mapping, or null before {@link #init}. */
	public static @Nullable KeyMapping key() {
		return dodgeKey;
	}

	public static void init() {
		dodgeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.dodge", InputConstants.KEY_LALT, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(DodgeClient::tick);
		ClientPlayNetworking.registerGlobalReceiver(Dodge.Refused.TYPE, (payload, context) -> {
			if (start != Long.MIN_VALUE) {
				forgetRoll();
				Dodge.localRollStart = Long.MIN_VALUE / 2;
				backStepAt = Long.MIN_VALUE;
			}
		});
	}

	/** Whether the dodge answers here and on the server. */
	private static boolean dodges() {
		return FightModules.DODGE && ClientPlayNetworking.canSend(Dodge.Start.TYPE);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		cooldown = Math.max(0, cooldown - 1);
		airWait = Math.max(0, airWait - 1);
		boolean down = keyDown();
		if (player == null || minecraft.gui.screen() != null) {
			landingRoll = 0;
			keyWasDown = down;
			holding = false;
			buffered = 0;
			if (player == null) {
				start = ended = Long.MIN_VALUE;
			}
			return;
		}
		boolean ground = player.onGround();
		if (ground || player.isInWater() || player.isPassenger()) {
			AcrobaticsClient.grounded();
			airDashed = 0;
		} else if (wasOnGround && player.getDeltaMovement().y > JUMP_RISE) {
			leap(player);
		}
		wasOnGround = ground;
		boolean clicked = false;
		while (dodgeKey != null && dodgeKey.consumeClick()) {
			clicked = true;
		}
		// one press, one move: the key going down (or a tap quicker than a tick), never its repeats while held; none of it while
		// the key is the zoom's (Sneak held, a fishing line out, zoomed in by anything)
		boolean pressed = (down || clicked) && !keyWasDown && !SneakZoom.ownsAlt();
		keyWasDown = down;
		if (pressed) {
			landingRoll = 0;
			press(player);
		}
		if (landingRoll > 0) {
			if (player.onGround()) {
				landingRoll = 0;
				dodge(player, true);
			} else if (player.isInWater() || player.getAbilities().flying) {
				landingRoll = 0;
			} else {
				landingRoll--;
			}
		}
		if (buffered > 0) {
			buffered--;
			if (cooldown <= 0 && SwingAnim.yields(player)) {
				buffered = 0;
				dodge(player, false);
			}
		}
		tickBackflip(minecraft, player);
		tickMove(player, down);
	}

	/** The key went down: whose press it is, in turn. */
	private static void press(LocalPlayer player) {
		// felled by a leg blow, it gets you back on your feet; otherwise lying prone it does nothing (Andy, 2026-11-28)
		if (CrawlTaps.rollUp(player) || Crawl.crawling(player)) {
			return;
		}
		if (ChronoFlow.stunned(player)) {
			// in a Time Flow stun it's the escape and nothing else
			if (ClientPlayNetworking.canSend(ChronoFlow.Escape.TYPE)) {
				ClientPlayNetworking.send(new ChronoFlow.Escape());
			}
			return;
		}
		if (ChronoFlowClient.slip(player)) {
			return;
		}
		boolean dodges = dodges(), air = !player.onGround();
		if (dodges && FightModeClient.active() && landingSoon(player)) {
			landingRoll = LandingRoll.EARLY_TICKS;
			return;
		}
		if (air && FightModeClient.active() && FightModules.DASH && ClientPlayNetworking.canSend(Dodge.AirDash.TYPE) && Dodge.canAirDash(player)) {
			airDash(player);
			return;
		}
		if (ChronoFlickerClient.step(player) || dodges && dive(player) || air && AcrobaticsClient.trick(player) || !dodges) {
			return;
		}
		if (air && player.getDeltaMovement().y < 0.0) {
			// falling: held until you land
			landingRoll = LandingRoll.EARLY_TICKS;
		} else {
			dodge(player, false);
		}
	}

	// ---------------------------------------------------------------- which way

	/** The movement keys held, turned to the world by where you face; {@code forward} (1 ahead, -1 back) with none held. */
	private static Vec3 way(LocalPlayer player, float forward) {
		Input input = player.input.keyPresses;
		float ahead = (input.forward() ? 1.0F : 0.0F) - (input.backward() ? 1.0F : 0.0F);
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		return turned(player, ahead == 0.0F && strafe == 0.0F ? forward : ahead, strafe);
	}

	private static Vec3 turned(LocalPlayer player, float ahead, float strafe) {
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
		return new Vec3(strafe * cos - ahead * sin, 0.0, ahead * cos + strafe * sin).normalize();
	}

	// ---------------------------------------------------------------- on the ground

	/** A step, or the roll out of a {@code landing} (which goes ahead with no key held). */
	private static void dodge(LocalPlayer player, boolean landing) {
		if (SneakZoom.zoomed(player) || !dodges() || !Dodge.canDodge(player) || player.isPassenger() || FreerunClient.active()) {
			return;
		}
		if (!landing && (cooldown > 0 || !SwingAnim.yields(player))) {
			// too soon, or a blade already thrown: kept a moment, in case it can go
			if (cooldown <= BUFFER && buffered == 0) {
				buffered = BUFFER;
			}
			return;
		}
		if (cooldown > 0 || !SwingAnim.yields(player)) {
			return;
		}
		if (RunMovesClient.safetyTap(player, landing)) {
			// at touchdown with no direction held: the safety tap, not a roll
			cooldown = Dodge.COOLDOWN;
			return;
		}
		// (Andy, 2026-12-18: "pressing alt wihtout a movement input should always do the quick backdodge ... hold should still roll as now")
		Vec3 way = way(player, landing ? 1.0F : -1.0F), asked = way;
		Evade evade = landing ? null : Evade.thrown(player, way);
		if (!Feathers.canSpend(player, evade != null ? Evade.cost(player) : Dodge.SHORT_COST)) {
			return;
		}
		if (evade != null) {
			way = evade.way(player.getYRot());
		}
		double ahead = way.dot(Vec3.directionFromRotation(0.0F, player.getYRot()));
		long now = player.level().getGameTime();
		if (start == Long.MIN_VALUE || now - start >= Dodge.drawn(kind)) {
			rolled = false;
		}
		player.setSprinting(false);
		boolean carried = landing && Dodge.spiritCarries(player);
		begin(player, evade != null ? evade.kind() : landing && !carried ? Dodge.ROLL : Dodge.STEP, way, now);
		cooldown = evade != null ? Evade.COOLDOWN : landing ? Dodge.COOLDOWN : Dodge.nextGap(player, RUN, now);
		holding = keyDown();
		pulled = carried;
		rolled |= landing;
		stepping = evade == null && !landing && Dodge.shortStep(player, ahead);
		backStepAt = evade == null && !landing && ahead < Dodge.BACKWARD_COS ? now : Long.MIN_VALUE;
		ClientPlayNetworking.send(new Dodge.Start((float) asked.x, (float) asked.z, landing));
	}

	/** Our dodge starts now, along {@code way}: a stroke and the guard are cut here, not when the server's word is back. */
	private static void begin(LocalPlayer player, int what, Vec3 way, long now) {
		kind = what;
		start = now;
		wayX = (float) way.x;
		wayZ = (float) way.z;
		acrobatic = what == Dodge.STEP && !Dodge.spiritCarries(player) && Dodge.acrobatic(player);
		pulled = cloud = stepping = false;
		buffered = 0;
		SwingAnim.cut(player);
		if (what == Dodge.ROLL) {
			rolled = true;
			Dodge.localRollId = player.getId();
			Dodge.localRollStart = now;
		}
	}

	/** Our dodge under way: its speed tick by tick, whatever the movement keys say; a held step on into the roll; a held roll on into prone. */
	private static void tickMove(LocalPlayer player, boolean down) {
		if (!down || SneakZoom.zoomed(player)) {
			holding = false;
		}
		if (start == Long.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		long t = now - start;
		if (t < 0 || t >= Dodge.drawn(kind) || player.isPassenger() || player.isInWater() || Crawl.crawling(player)) {
			start = Long.MIN_VALUE;
			holding = false;
			ended = now;
			return;
		}
		Vec3 motion = player.getDeltaMovement();
		if (kind == Dodge.AIR) {
			if (t < Dodge.AIR_TICKS) {
				player.setDeltaMovement(wayX * Dodge.AIR_SPEED, Math.min(motion.y, Dodge.AIR_RISE), wayZ * Dodge.AIR_SPEED);
			} else if (t == Dodge.AIR_TICKS) {
				player.setDeltaMovement(motion.x * Dodge.AIR_KEEP, motion.y, motion.z * Dodge.AIR_KEEP);
			}
			return;
		}
		Evade evade = Evade.of(kind);
		if ((kind == Dodge.STEP || evade != null) && holding && !stepping && !rolled && t >= Dodge.ROLL_HOLD_TICKS && player.onGround() && !Dodge.locked(player) && SwingAnim.yields(player)
			&& Feathers.canSpend(player, Dodge.ROLL_COST - (evade != null ? Evade.cost(player) : Dodge.STEP_COST))) {
			boolean spirit = Dodge.spiritCarries(player);
			begin(player, spirit ? Dodge.STEP : Dodge.ROLL, new Vec3(wayX, 0.0, wayZ), now);
			rolled = true;
			pulled = spirit;
			cloud = !spirit && KingdomsCompat.batCloudUnlocked(player);
			cooldown = Dodge.COOLDOWN;
			backStepAt = Long.MIN_VALUE;
			ClientPlayNetworking.send(new Dodge.Extend());
			t = 0;
			evade = null;
		}
		if (evade != null && SwingAnim.swinging(player)) {
			return; // (a punch thrown out of it takes the body back)
		}
		double[] speeds = evade != null ? evade.speed : kind == Dodge.ROLL ? Dodge.ROLL_SPEED : pulled ? Dodge.PULL_SPEED : Dodge.STEP_SPEED;
		if (t < speeds.length && (player.onGround() || t < 2)) {
			// (across its way a little of your own motion is kept, so a wall still turns you along it)
			double across = (motion.x * -wayZ + motion.z * wayX) * 0.3;
			double speed = speeds[(int) t] * (stepping ? Dodge.SHORT_SHARE : 1.0);
			player.setDeltaMovement(wayX * speed - wayZ * across, motion.y, wayZ * speed + wayX * across);
		}
		if (kind == Dodge.ROLL && t == Dodge.ROLL_TICKS && holding && !cloud && player.onGround() && !FreerunClient.active() && !CrawlTaps.prone()
			&& Crawl.canCrawl(player)) {
			// still held: straight on down, the roll's way carried on into a slide onto the belly
			holding = false;
			CrawlTaps.goProne(player, false);
			player.setDeltaMovement(wayX * Dodge.PRONE_SLIDE_SPEED, player.getDeltaMovement().y, wayZ * Dodge.PRONE_SLIDE_SPEED);
			start = Long.MIN_VALUE;
			ended = now;
		}
	}

	/** Jump within {@link Acrobatics#BACKFLIP_WINDOW} of our backward step throws the backflip, and nothing else does. */
	private static void tickBackflip(Minecraft minecraft, LocalPlayer player) {
		boolean jump = minecraft.options.keyJump.isDown();
		boolean pressed = jump && !jumpWasDown;
		jumpWasDown = jump;
		if (backStepAt == Long.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		if (now - backStepAt > Acrobatics.BACKFLIP_WINDOW || kind != Dodge.STEP || start == Long.MIN_VALUE) {
			backStepAt = Long.MIN_VALUE;
		} else if (pressed && AcrobaticsClient.backflip(player)) {
			backStepAt = Long.MIN_VALUE;
			forgetRoll();
			ended = now + SERVER_BEHIND;
			cooldown = Math.max(cooldown, Dodge.COOLDOWN);
		}
	}

	/** A sprinting jump with a mana spirit out (Kingdoms): it throws you into a longer leap, for the roll's stamina. */
	private static void leap(LocalPlayer player) {
		if (!player.isSprinting() || cooldown > 0 || !dodges() || !Dodge.spiritCarries(player) || Dodge.locked(player) || player.getAbilities().flying || FreerunClient.active()
			|| !Feathers.canSpend(player, Dodge.ROLL_COST)) {
			return;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		player.setDeltaMovement(facing.x * Dodge.LEAP_SPEED, player.getDeltaMovement().y + Dodge.LEAP_UP, facing.z * Dodge.LEAP_SPEED);
		cooldown = Dodge.COOLDOWN;
		ClientPlayNetworking.send(new Dodge.Leap());
	}

	// ---------------------------------------------------------------- in the air

	/** The dash, once a jump (twice in Arsenal Footwork): sideways first, then back, else ahead. */
	private static void airDash(LocalPlayer player) {
		boolean quick = Dodge.quickFeet.test(player);
		int maxAir = quick ? 2 : 1;
		if (airDashed >= maxAir || (!quick && airWait > 0) || SneakZoom.zoomed(player) || FreerunClient.active() || !SwingAnim.yields(player)) {
			return;
		}
		Input input = player.input.keyPresses;
		float strafe = (input.left() ? 1.0F : 0.0F) - (input.right() ? 1.0F : 0.0F);
		Vec3 way = turned(player, strafe != 0.0F ? 0.0F : input.backward() && !input.forward() ? -1.0F : 1.0F, strafe);
		SwingAnim anim = SwingAnim.of(player);
		airWait = quick ? Dodge.QUICK_GAP : anim != null && anim.state != 0 ? Dodge.AIR_STRING_COOLDOWN : Dodge.AIR_COOLDOWN;
		airDashed++;
		holding = false;
		backStepAt = Long.MIN_VALUE;
		begin(player, Dodge.AIR, way, player.level().getGameTime());
		ClientPlayNetworking.send(new Dodge.AirDash((float) way.x, (float) way.z));
	}

	/** A fall that would hurt, close enough to the ground to roll out of. */
	private static boolean landingSoon(LocalPlayer player) {
		return !player.onGround() && player.getDeltaMovement().y < 0.0 && player.fallDistance > HARD_FALL && !player.isInWater() && !player.isPassenger()
			&& !player.getAbilities().flying && !player.isFallFlying() && AcrobaticsClient.ticksToGround(player) <= LandingRoll.EARLY_TICKS;
	}

	/** Over deep water: off the edge head first with no hop, or the fall turned into a dive. */
	private static boolean dive(LocalPlayer player) {
		int from = Dives.diveFrom(player);
		if (from == Dives.NO_DIVE || !ClientPlayNetworking.canSend(Dives.DiveKey.TYPE)) {
			return false;
		}
		if (from == Dives.EDGE) {
			Vec3 out = Vec3.directionFromRotation(0.0F, player.getYRot());
			player.setDeltaMovement(out.x * Dives.LAUNCH_OUT, Dives.LAUNCH_UP, out.z * Dives.LAUNCH_OUT);
		}
		DivePose.localDive = player.level().getGameTime();
		ClientPlayNetworking.send(new Dives.DiveKey());
		return true;
	}
}
