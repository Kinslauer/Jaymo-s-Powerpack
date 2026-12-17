package com.jaymospowers.client;

import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Ledge;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The local player's ledge grab and climb (see {@link Ledge} for the rules and the numbers). Holding forward and Jump
 * while rising at a wall catches its edge once the eyes come level with it; the body then hangs still (the vanilla
 * travel is skipped, {@code LedgePlayerMixin}). A fresh press of Jump pulls up and over along a fixed path (straight up
 * beside the wall, then across onto the top); Sneak, Back, looking away, the grip giving out or the server refusing
 * lets go. The moves go through {@code move()}, so the server sees ordinary, collision-free movement.
 *
 * <p>(0.15.108) Forward alone (no Jump held) is enough to catch an edge. Going prone while hanging ({@link #proneClimb},
 * from {@code CrawlTaps}), or Jump under a gap too low to stand in, pulls you up and in onto your belly: the crawl begins
 * as the climb does (the body drops to 0.6 high, lifted so the eyes stay put), rises to the top and slides in, and you
 * stay prone after it.
 *
 * <p>(0.19.40) The crouch grab: on the ground, facing a single block with a one-high gap over it
 * ({@link Ledge#crouchSpot}), you take its edge and go straight into that prone climb, with no hang first.
 * (0.19.51) Andy: "i want a gap like this accessible from crouch, not sneak". It comes from the crouch stance (the wheel's
 * low crouch) only, never a press of Sneak or the wheel's plain sneak: crouched, walk into the block (or drop into the
 * crouch facing it, or press forward from the knee) and you pull up and in on your belly.
 *
 * <p>(0.20.63) Andy: "shift scrolling infront of a ledge or single block opening will grab onto it when you get to crouch
 * height". The crouch grab is the wheel's alone now ({@link #scrollGrab}): Sneak + a scroll down facing the block. Walking
 * into it, settling into the crouch or pushing forward from the knee no longer does it. It also climbs anything short of
 * two blocks: up onto it, or over a fence or wall.
 *
 * <p>(ParCool track A) Hanging, A or D shimmies along the edge ({@link #shimmy}), and Jump + Back is the castaway, a kick
 * off backwards ({@link #castaway}); Back alone still lets go, after a short wait for the Jump.
 */
public final class LedgeClient {
	private enum Phase { NONE, HANG, CLIMB }

	private static Phase phase = Phase.NONE;
	private static Ledge.@Nullable Spot spot;
	/** (Andy, 2026-12-12) On a ship's rail under sail: carries the hold's points along with her (null on blocks). */
	private static java.util.function.@Nullable UnaryOperator<Vec3> carried;
	/** Where the edge was caught (the hang settles from here). */
	private static Vec3 caughtAt = Vec3.ZERO;
	private static int ticks;
	/** (0.15.108) The climb under way is the prone one, onto the belly into a low gap. */
	private static boolean prone;
	/** How long the climb under way takes (ticks), the player's Agility counted ({@link Ledge#climbTicks}). */
	private static int climbFor;
	private static int cooldown;
	/** (0.21.12) Use was down last tick (a fresh right-click grabs). */
	private static boolean useWas;
	/** The server has the hold (its synced copy arrived). */
	private static boolean confirmed;
	/** Jump was let go since the grab: the next press climbs. */
	private static boolean jumpReleased;
	/** (0.14.3) Caught at the top of a freerun climb ({@link #catchFromClimb}): holding forward pulls up and over, no Jump needed. */
	private static boolean autoClimb;
	/** (0.15.12) Caught by sneaking off an edge: the body goes out from the edge, then down. Shift was down for it: it lets go only once released and pressed again. */
	private static boolean edge, shiftLatch;
	/** (0.15.12) Sneak + Back from a hang: a drop that looks for a ledge this far (blocks) under the one let go of, for this many ticks. */
	private static final int DROP_TICKS = 10;
	private static final double DROP_MAX = 3.2;
	private static int dropLeft;
	private static double dropTop;
	/** (ParCool track A) Ticks Back has been held while hanging (it waits {@link Ledge#CASTAWAY_WAIT_TICKS} for Jump). */
	private static int backTicks;

	private LedgeClient() {
	}

	static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(LedgeClient::swallowClicks);
		ClientTickEvents.END_CLIENT_TICK.register(LedgeClient::tick);
	}

	/** The local player is on a ledge (hanging or climbing). */
	public static boolean active() {
		return phase != Phase.NONE;
	}

	/** How far through the climb the local player is (0-1) at {@code partialTick}, or -1 while hanging (or not on a ledge). */
	public static float localProgress(float partialTick) {
		return phase == Phase.CLIMB ? Mth.clamp((ticks + partialTick) / climbTicks(), 0.0F, 1.0F) : -1.0F;
	}

	/** (0.15.108) The local player is hanging (caught and not yet climbing). */
	public static boolean hanging() {
		return phase == Phase.HANG;
	}

	private static int climbTicks() {
		return climbFor > 0 ? climbFor : prone ? Ledge.PRONE_CLIMB_TICKS : Ledge.CLIMB_TICKS;
	}

	/**
	 * (0.15.108) Going prone while hanging: pull up and in onto the belly when the gap above the edge has room to lie in.
	 * Returns whether the climb began (the crawl starts with it).
	 */
	static boolean proneClimb(LocalPlayer player) {
		Ledge.Spot at = spot;
		if (phase != Phase.HANG || at == null || at.onBelly() == null || !confirmed || !Crawl.canCrawl(player)) {
			return false;
		}
		startClimb(player, at, true);
		return true;
	}

	private static void startClimb(LocalPlayer player, Ledge.Spot at, boolean flat) {
		phase = Phase.CLIMB;
		prone = flat;
		ticks = 0;
		climbFor = Ledge.climbTicks(player, flat);
		Ledge.localHold = new Ledge.Hold(at.face().get2DDataValue(), player.level().getGameTime(), true, flat, climbFor);
		ClientPlayNetworking.send(new Ledge.Act(true, flat));
		if (flat) {
			CrawlTaps.goProne(player, false);
		}
	}

	/** Both hands are on the edge: no swings, no item use (vanilla's and Better Combat's both start from these clicks). */
	private static void swallowClicks(Minecraft minecraft) {
		// (0.21.12) a fresh right-click with an empty hand at a ledge you can see over takes hold of it
		boolean use = minecraft.options.keyUse.isDown();
		boolean freshUse = use && !useWas;
		useWas = use;
		if (freshUse && phase == Phase.NONE && minecraft.player != null && minecraft.gui.screen() == null) {
			clickGrab(minecraft, minecraft.player);
		}
		// (0.14.3) and while both hands hold a wall or a bar (freerunning)
		if (phase == Phase.NONE && !com.jaymospowers.client.freerun.FreerunClient.holding()
			&& !com.jaymospowers.client.freerun.WallSlideClient.sliding()
			&& !com.jaymospowers.client.freerun.WeaponStabClient.stabbing()) {
			return;
		}
		while (minecraft.options.keyAttack.consumeClick()) {
			// (dropped)
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// (dropped)
		}
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			reset();
			return;
		}
		if (cooldown > 0) {
			cooldown--;
		}
		Input input = player.input.keyPresses;
		if (dropLeft > 0) {
			tickDrop(player);
		}
		switch (phase) {
			case NONE -> tryGrab(player, input);
			case HANG -> tickHang(player, input);
			case CLIMB -> tickClimb(player);
		}
	}

	/**
	 * (0.20.63) From {@code StanceScroll}: Sneak + a scroll down to (or on from) the crouch, on the ground facing a block
	 * 0.7 to just under 2 blocks high ({@link Ledge#crouchSpot}): take its edge and climb at once, up onto it, in on the
	 * belly under a one-high gap, or over a fence or wall. Returns whether it did (the notch is the climb's, not the
	 * stance's). Not mid-sprint (that's a slide) or while freerunning.
	 */
	/**
	 * (0.21.12) Andy: "you should be able to grab a ledge that you can see over manually with right click and an empty
	 * hand, im stuck right now in the nether". A fresh press of Use with nothing in the main hand, on the ground or in the
	 * air, facing a ledge ({@link Ledge#find}: its edge 1.1 blocks over the feet up to a little over the eyes) catches it
	 * and hangs there, as a jump would; then Jump climbs as usual. Lower than that, the same press climbs what Sneak +
	 * scroll would ({@link Ledge#crouchSpot}, on the ground). Not when the crosshair is on a mob or on something a click
	 * works (a door, a chest, a button...), which keeps the click.
	 */
	private static void clickGrab(Minecraft minecraft, LocalPlayer player) {
		if (cooldown > 0 || !player.getMainHandItem().isEmpty()
			|| !Ledge.canHang(player, true) || CrawlTaps.prone() || com.jaymospowers.client.freerun.FreerunClient.active() || clickTaken(minecraft, player)) {
			return;
		}
		Ledge.Spot found = Ledge.find(player);
		if (found != null) {
			grab(player, found);
		} else if (!scrollGrab(player)) {
			return;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// (the click was the grab's)
		}
	}

	/**
	 * Right-click held with an empty hand and no menu open: on a ledge it pulls up as Jump does (Andy: "right click will
	 * do the same thing reliably"), so a held click grabs and climbs, and a tap only hangs.
	 */
	private static boolean useHeld(LocalPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.options.keyUse.isDown() && player.getMainHandItem().isEmpty() && minecraft.gui.screen() == null;
	}

	/** (0.21.12) The crosshair is on something a right-click is for: a mob, or a block with a menu or a switch. */
	public static boolean clickTaken(Minecraft minecraft, LocalPlayer player) {
		net.minecraft.world.phys.HitResult hit = minecraft.hitResult;
		if (hit instanceof net.minecraft.world.phys.EntityHitResult) {
			return true;
		}
		if (hit instanceof net.minecraft.world.phys.BlockHitResult block && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			net.minecraft.world.level.block.state.BlockState state = player.level().getBlockState(block.getBlockPos());
			return state.hasBlockEntity() || state.is(net.minecraft.tags.BlockTags.DOORS) || state.is(net.minecraft.tags.BlockTags.TRAPDOORS)
				|| state.is(net.minecraft.tags.BlockTags.BUTTONS) || state.is(net.minecraft.tags.BlockTags.FENCE_GATES)
				|| state.getBlock() instanceof net.minecraft.world.level.block.LeverBlock
				|| state.getBlock() instanceof net.minecraft.world.level.block.BedBlock;
		}
		return false;
	}

	public static boolean scrollGrab(LocalPlayer player) {
		// treading water by a low bank (its top under the reach of a hang, Ledge#find): this climbs out too, standing only
		boolean wet = player.isInWater();
		if (phase != Phase.NONE || cooldown > 0 || !player.onGround() && !wet || player.isSprinting() || !Ledge.canHang(player, true)
			|| !wet && !Crawl.canCrawl(player) || CrawlTaps.prone() || com.jaymospowers.client.freerun.FreerunClient.active()) {
			return false;
		}
		Ledge.Spot found = Ledge.crouchSpot(player);
		if (found == null || !found.stand() && (wet || found.onBelly() == null)) {
			return false;
		}
		grab(player, found);
		startClimb(player, found, !found.stand());
		return true;
	}

	/**
	 * Forward held, in the air and rising or at the top of the jump, facing a ledge ({@link Ledge#find}): catch it. And
	 * swimming up out of the water: Andy, 2026-12-11 ("i had trouble climbing into the boat"): forward and Jump held at the
	 * surface, eyes out of the water, catch the edge of a boat's deck, a jetty or a bank (its top 1.1 blocks over the
	 * feet up to a little over the eyes, as from a jump) and, still holding forward, pull up and over onto it. Edges under
	 * the water aren't caught.
	 */
	private static void tryGrab(LocalPlayer player, Input input) {
		boolean swimUp = player.isInWater() && input.jump() && !player.isUnderWater() && !player.isSwimming();
		// Andy's picks (2026-12-12): Space pressed or held catches the edge you face as forward does, unless a side is
		// held without forward (that Jump kicks off a wall, FreerunClient)
		boolean reach = input.forward() || input.jump() && !input.left() && !input.right();
		if (cooldown > 0 || !reach || input.shift() || input.backward() || player.onGround()
			|| player.getDeltaMovement().y < Ledge.GRAB_MIN_VY || !Ledge.canHang(player, swimUp) || com.jaymospowers.client.freerun.FreerunClient.active()) {
			return;
		}
		Ledge.Spot found = Ledge.find(player);
		if (found == null || swimUp && !player.level().getFluidState(BlockPos.containing(player.getX(), found.top() + 0.05, player.getZ())).isEmpty()) {
			return;
		}
		grab(player, found);
		// (out of the water: holding forward climbs on up once the hold settles, as at the top of a freerun climb)
		autoClimb = swimUp;
	}

	/**
	 * (0.15.12) Falling after a drop from a hang (Sneak + Back): the first ledge 1 to 3 blocks under the one let go of, in
	 * reach as the body passes it, is caught.
	 */
	private static void tickDrop(LocalPlayer player) {
		dropLeft--;
		if (phase != Phase.NONE || player.onGround() || player.isInWater() || !Ledge.canHang(player)) {
			dropLeft = 0;
			return;
		}
		Ledge.Spot found = Ledge.find(player);
		if (found != null && found.top() <= dropTop - 0.9 && found.top() >= dropTop - DROP_MAX) {
			dropLeft = 0;
			grab(player, found);
		}
	}

	/**
	 * (0.15.12) Sneaking off an edge with Climber (see {@code FreerunClient}): hang from the edge just left, below it, turned
	 * round to face its wall. {@code found} is {@link Ledge#edgeSpot}.
	 */
	public static void catchEdge(LocalPlayer player, Ledge.Spot found) {
		if (phase != Phase.NONE || !Ledge.canHang(player)) {
			return;
		}
		grab(player, found);
		edge = true;
		shiftLatch = true;
		player.setYRot(found.face().toYRot());
		player.yRotO = player.getYRot();
		player.setYHeadRot(player.getYRot());
		player.yHeadRotO = player.getYRot();
	}

	/**
	 * (0.14.3) A freerunner's climb (Climber, {@code FreerunClient}) reached the top of its wall: the edge is caught
	 * there, and (forward still held) they pull up and over once the hang settles. The cling has already ended.
	 */
	public static void catchFromClimb(LocalPlayer player, Ledge.Spot found) {
		if (phase != Phase.NONE || !Ledge.canHang(player)) {
			return;
		}
		grab(player, found);
		autoClimb = true;
	}

	private static void grab(LocalPlayer player, Ledge.Spot found) {
		autoClimb = false;
		edge = false;
		shiftLatch = false;
		prone = false;
		backTicks = 0;
		spot = found;
		phase = Phase.HANG;
		ticks = 0;
		confirmed = false;
		jumpReleased = false;
		caughtAt = player.position();
		carried = found.moving() ? com.jaymospowers.freerun.FreerunWalls.carrier.apply(player, found.hang()) : null;
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		Ledge.localId = player.getId();
		Ledge.localHold = new Ledge.Hold(found.face().get2DDataValue(), player.level().getGameTime(), false);
		ClientPlayNetworking.send(new Ledge.Grab(found.pos(), found.face().get2DDataValue(), found.vault(), found.moving()));
	}

	private static void tickHang(LocalPlayer player, Input input) {
		Ledge.Spot at = spot;
		ticks++;
		boolean held = player.hasAttached(Ledge.HOLD);
		confirmed |= held;
		jumpReleased |= !input.jump();
		if (!input.shift()) {
			shiftLatch = false;
		}
		if (at != null && input.shift() && input.backward() && !shiftLatch) {
			// (0.15.12) Sneak + Back: drop, and catch a ledge 1 to 3 blocks lower if there is one
			double top = at.top();
			letGo(player);
			player.setDeltaMovement(0.0, 0.0, 0.0);
			cooldown = 0;
			dropLeft = DROP_TICKS;
			dropTop = top;
			return;
		}
		// (ParCool track A) Back waits a moment for Jump (the castaway) before it lets go
		backTicks = input.backward() ? backTicks + 1 : 0;
		if (at != null && input.backward() && input.jump() && jumpReleased && !input.shift() && confirmed && ticks >= Ledge.GRAB_SETTLE_TICKS) {
			castaway(player, at);
			return;
		}
		if (at != null && backTicks > Ledge.CASTAWAY_WAIT_TICKS && !input.shift() && confirmed
			&& com.jaymospowers.client.freerun.FreerunClient.climbDownFrom(player, at.face())) {
			// (Parkour animations, track 2) Back held, not a castaway: down onto the wall below, to climb on down it
			end();
			if (ClientPlayNetworking.canSend(Ledge.Act.TYPE)) {
				ClientPlayNetworking.send(new Ledge.Act(false));
			}
			return;
		}
		float away = Math.abs(Mth.wrapDegrees(player.getYRot() - (at == null ? 0.0F : at.face().toYRot())));
		if (at == null || !Ledge.canHang(player, true) || !(at.moving() ? Ledge.heldAfloat(player) : Ledge.holdable(player.level(), at.pos()))
			|| input.shift() && !shiftLatch || backTicks > Ledge.CASTAWAY_WAIT_TICKS
			|| away > Ledge.LOOK_AWAY_DEGREES || ticks > Ledge.HANG_MAX_TICKS || confirmed && !held || !confirmed && ticks > Ledge.CONFIRM_TICKS) {
			letGo(player);
			return;
		}
		if (input.backward()) {
			// (waiting to see whether this is a castaway)
			return;
		}
		if ((input.jump() && jumpReleased || useHeld(player) || autoClimb && confirmed && input.forward()) && ticks >= Ledge.GRAB_SETTLE_TICKS) {
			if (at.stand()) {
				startClimb(player, at, false);
			} else if (confirmed && Crawl.canCrawl(player)) {
				// (0.15.108) no room to stand up there: in on the belly
				startClimb(player, at, true);
			}
		}
		if (phase == Phase.HANG && confirmed && ticks >= Ledge.GRAB_SETTLE_TICKS && input.left() != input.right() && !at.moving()) {
			shimmy(player, at, input.left());
		}
	}

	/**
	 * (ParCool track A) Andy's pick from ParCool's moves: "ledge shimmy". A or D while hanging moves you hand over hand
	 * along the edge ({@link Ledge#SHIMMY_SPEED}), stopping where it ends, steps up or down, or something is in the way
	 * ({@link Ledge#shimmySpot}). The server hears each new block taken hold of.
	 */
	private static void shimmy(LocalPlayer player, Ledge.Spot at, boolean left) {
		Direction side = left ? at.face().getCounterClockWise() : at.face().getClockWise();
		Ledge.Spot next = Ledge.shimmySpot(player, at, side, Ledge.SHIMMY_SPEED * com.jaymospowers.core.Agility.factor(player));
		if (next == null) {
			return;
		}
		if (!next.pos().equals(at.pos())) {
			ClientPlayNetworking.send(new Ledge.Shimmy(next.pos(), false));
		}
		spot = next;
		// (the settle is over: travel holds the body at the new hang)
		edge = false;
	}

	/**
	 * (ParCool track A) Andy's pick: "castaway". Jump + Back while hanging kicks you off backwards, out from the wall
	 * and up ({@link Ledge#CASTAWAY_OUT}, {@link Ledge#CASTAWAY_UP}), as the vertical wall run's eject does.
	 */
	private static void castaway(LocalPlayer player, Ledge.Spot at) {
		Direction face = at.face();
		ClientPlayNetworking.send(new Ledge.Shimmy(at.pos(), true));
		end();
		cooldown = Ledge.REGRAB_COOLDOWN_TICKS;
		player.setDeltaMovement(-face.getStepX() * Ledge.CASTAWAY_OUT, Ledge.CASTAWAY_UP, -face.getStepZ() * Ledge.CASTAWAY_OUT);
	}

	private static void tickClimb(LocalPlayer player) {
		ticks++;
		if (!player.isAlive() || player.isPassenger() || com.jaymospowers.core.Carry.isCarried(player)
			|| com.jaymospowers.core.Carry.isThrown(player)) {
			letGo(player);
			return;
		}
		if (ticks >= climbTicks()) {
			// standing on top; Andy (2026-11-23): "there also should be no cooldown between lifting yourself up blocks", so the
			// next edge can be caught at once (letting go still waits, so the edge dropped from isn't caught again)
			end();
			cooldown = 0;
			if (ClientPlayNetworking.canSend(Ledge.Act.TYPE)) {
				ClientPlayNetworking.send(new Ledge.Act(false));
			}
		}
	}

	/**
	 * In place of the player's travel while on a ledge (the hold's own movement, client-authoritative): settle into the
	 * hang and stay there, or follow the climb's path.
	 */
	public static void travel(LocalPlayer player) {
		Ledge.Spot at = spot;
		if (at == null) {
			return;
		}
		Vec3 target;
		if (phase == Phase.HANG) {
			float t = Math.min(1.0F, (ticks + 1.0F) / Ledge.GRAB_SETTLE_TICKS);
			if (edge) {
				// out from the edge first, then down it
				Vec3 hang = at.hang();
				target = t < 0.5F ? new Vec3(Mth.lerp(smooth(t * 2.0F), caughtAt.x, hang.x), caughtAt.y, Mth.lerp(smooth(t * 2.0F), caughtAt.z, hang.z))
					: new Vec3(hang.x, Mth.lerp(smooth(t * 2.0F - 1.0F), caughtAt.y, hang.y), hang.z);
			} else {
				target = caughtAt.lerp(at.hang(), smooth(t));
			}
		} else if (prone) {
			// (the first tick still has the standing body: it only moves once the crawl has made it 0.6 high)
			target = ticks < 1 || at.onBelly() == null ? at.hang() : pronePath(at, Math.min(1.0F, (ticks + 1.0F) / climbTicks()));
		} else {
			float p = Math.min(1.0F, (ticks + 1.0F) / climbTicks());
			target = climbPath(at, p);
		}
		if (carried != null) {
			// (on a ship's rail under sail: where that point of hers is now)
			target = carried.apply(target);
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.move(MoverType.SELF, target.subtract(player.position()));
		if (phase == Phase.CLIMB && ticks + 1 >= climbTicks()) {
			// set down on the top
			player.move(MoverType.SELF, new Vec3(0.0, -0.05, 0.0));
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
	}

	/** The climb: straight up beside the wall until the feet clear the edge, then across onto the top. */
	private static Vec3 climbPath(Ledge.Spot at, float p) {
		Vec3 hang = at.hang();
		Vec3 top = at.onTop();
		float rise = Ledge.CLIMB_RISE_SHARE;
		if (p < rise) {
			double y = Mth.lerp(smooth(p / rise), hang.y, top.y);
			return new Vec3(hang.x, y, hang.z);
		}
		float q = smooth((p - rise) / (1.0F - rise));
		return new Vec3(Mth.lerp(q, hang.x, top.x), top.y, Mth.lerp(q, hang.z, top.z));
	}

	/**
	 * (0.15.108) The prone climb: the flat body (eyes where the hanging ones were) rises beside the wall to the top, then
	 * slides in across it onto the belly.
	 */
	private static Vec3 pronePath(Ledge.Spot at, float p) {
		Vec3 hang = at.hang();
		Vec3 belly = at.onBelly();
		double from = Math.min(hang.y + Ledge.PRONE_EYE_KEEP, belly.y);
		float rise = Ledge.PRONE_RISE_SHARE;
		if (p < rise) {
			return new Vec3(hang.x, Mth.lerp(smooth(p / rise), from, belly.y), hang.z);
		}
		float q = smooth((p - rise) / (1.0F - rise));
		return new Vec3(Mth.lerp(q, hang.x, belly.x), belly.y, Mth.lerp(q, hang.z, belly.z));
	}

	private static float smooth(float t) {
		float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	private static void letGo(LocalPlayer player) {
		Ledge.Spot at = spot;
		end();
		cooldown = Ledge.REGRAB_COOLDOWN_TICKS;
		if (at != null) {
			Direction face = at.face();
			if (com.jaymospowers.core.Carry.isThrown(player)) {
				// knocked off by a hit: thrown clear of the wall, limp
				player.setDeltaMovement(-face.getStepX() * Ledge.KNOCKED_PUSH, Ledge.KNOCKED_LIFT, -face.getStepZ() * Ledge.KNOCKED_PUSH);
			} else {
				player.setDeltaMovement(-face.getStepX() * Ledge.LET_GO_PUSH, 0.0, -face.getStepZ() * Ledge.LET_GO_PUSH);
			}
		}
		if (ClientPlayNetworking.canSend(Ledge.Act.TYPE)) {
			ClientPlayNetworking.send(new Ledge.Act(false));
		}
	}

	private static void end() {
		phase = Phase.NONE;
		edge = false;
		prone = false;
		autoClimb = false;
		spot = null;
		carried = null;
		ticks = 0;
		Ledge.localHold = null;
		Ledge.localId = -1;
	}

	private static void reset() {
		end();
		dropLeft = 0;
		cooldown = 0;
		confirmed = false;
	}
}
