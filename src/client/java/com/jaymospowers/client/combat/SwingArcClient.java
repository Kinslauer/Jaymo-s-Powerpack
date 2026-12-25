package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.HeavyHold;
import com.jaymospowers.combat.strings.SwingArc;
import com.jaymospowers.combat.strings.SwingPath;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Your own blow drawn across the first-person view (Andy, 2026-12-23: "please animate the weapons on a visible swinging arc
 * in front of you, the damage is either instant or unreadably fast right now"; his picks a1, a2, a5, a6). While a blow of the
 * string is under way ({@link SwingArc}) the weapon leaves the body's arm and is drawn by the hands pass along its path:
 * <ul>
 * <li>it winds up to where its arc starts over the first third of the wait ({@link #COCK_SHARE}), and holds there (a held
 * heavy holds there until it's let go);</li>
 * <li>then comes across the middle of the view: a sweep round from its start side to the far side, crossing the crosshair
 * as the blow lands on what stands there; a chop from overhead down through the crosshair; a thrust straight out to full
 * reach;</li>
 * <li>follows through past the far edge, then eases back to the hand's rest.</li>
 * </ul>
 * A faint smear trails the tip while it moves fast ({@link #drawTrail}; off in low-end mode: at most a few hundred
 * two-pixel fills a frame for the third of a second it shows). A pair's other blade, and a shield, drop low out of
 * the way while the blade comes across (Andy's note on pick s2: "animate it so it doesnt get in the way").
 * <p>
 * The blade is laid along the arc from the game's own hold of a sword in the right hand (models/item/handheld.json
 * {@code firstperson_righthand}): the grip near the sprite's bottom left corner, the point at the top right. A weapon with
 * a model of its own turns with it the same way.
 */
public final class SwingArcClient {
	// ===== the knobs (blocks and degrees, from your eye: x right, y up, the view down -z) ===========================
	/** Share of the wait to the hit spent winding up to the arc's start (Andy's pick a3: "the wind-up taking the first third"). */
	static final float COCK_SHARE = 1.0F / 3.0F;
	/** A chop's and a thrust's time to come through, each side of the hit (ticks); a sweep's is {@link SwingArc#LEAD}. */
	static final float STRIKE_HALF = 2.0F;
	/** The follow-through past the far side, then the way back to rest (ticks). */
	static final float FOLLOW = 3.0F, RETURN = 4.0F;
	/** How far round a sweep is drawn each side (degrees), and a chop's over the top and down. */
	static final float SWEEP_VIEW = 55.0F, CHOP_VIEW = 62.0F;
	/** How far past its end the follow-through carries (a share of the arc). */
	static final float FOLLOW_SHARE = 0.3F;
	/** The shoulder the blade turns about (right hand), and how far out the hand is from it. */
	static final Vector3f SHOULDER = new Vector3f(0.25F, -0.22F, 0.05F);
	static final float ARM = 0.45F;
	/** How far ahead the point aims (the crosshair's distance it crosses at), and a sweep's slope (degrees, down below 0). */
	static final float AIM = 2.6F, SWEEP_PITCH = 0.0F;
	/** A thrust: the hand drawn back, and how far it goes out at full reach. */
	static final float THRUST_BACK = 0.03F, THRUST_OUT = 0.5F;
	/** How far a shield or the other blade drops out of the way (blocks down, toward you), at most. */
	static final float DIP_DOWN = 0.45F, DIP_BACK = 0.1F;
	/** The trail: how long behind the tip it reaches (ticks), its look, and the tip's distance from the grip (blocks). */
	static final float TRAIL_TICKS = 1.6F, TIP = 0.7F;
	static final int TRAIL_STEPS = 8, TRAIL_ALPHA = 70, TRAIL_RGB = 0xF2F4F8;
	// ================================================================================================================

	/** The game's hold of a handheld item in the right hand, first person: its turn, its shift (blocks) and size. The left
	 * hand's is its mirror (ItemTransform.apply: the shift's x, and the turn about y and z, the other way). */
	private static final Quaternionf HOLD = new Quaternionf().rotationXYZ(0.0F, -90.0F * Mth.DEG_TO_RAD, 25.0F * Mth.DEG_TO_RAD);
	private static final Quaternionf HOLD_LEFT = new Quaternionf().rotationXYZ(0.0F, 90.0F * Mth.DEG_TO_RAD, -25.0F * Mth.DEG_TO_RAD);
	/** The hands pass's own view angle (Camera.BASE_HUD_FOV: the hands don't follow the FOV setting). */
	private static final float HANDS_FOV = 70.0F;
	private static final float HOLD_SCALE = 0.68F;
	private static final Vector3f HOLD_SHIFT = new Vector3f(1.13F / 16.0F, 3.2F / 16.0F, 1.13F / 16.0F);
	/** The grip on the sprite (centred: the sprite runs -0.5 to 0.5), the way to its point, and its flat's facing. */
	private static final Vector3f GRIP = new Vector3f(-0.3F, -0.3F, 0.0F);
	private static final Vector3f ALONG = new Vector3f(1.0F, 1.0F, 0.0F).normalize(), FLAT = new Vector3f(0.0F, 0.0F, 1.0F);
	/** The game's own resting place of a held item, right hand (FirstPersonHandsAndItemsRenderer's ITEM_POS). */
	private static final Vector3f REST = new Vector3f(0.56F, -0.52F, -0.72F);

	private SwingArcClient() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("swing_arc_trail"), SwingArcClient::drawTrail);
	}

	/** Where in the blow it is: the arc's share gone ({@code u}, 0 its start, 1 its end), and how far from rest it's drawn. */
	record Phase(SwingArc.Arc arc, float u, float blend) {
	}

	private static boolean asking;

	/**
	 * Whether the local player's blow is drawn across the view just now. While First-person Model draws your body it answers
	 * every read of your held items by asking this first (FirstPersonModelMountedHandsMixin), and this reads them itself: the
	 * read inside it says no, so it gets the real item instead of asking for ever (the game crashed on a blow in first person).
	 */
	public static boolean active(@Nullable LocalPlayer player) {
		if (player == null || asking) {
			return false;
		}
		asking = true;
		try {
			return phase(player, partial()) != null;
		} finally {
			asking = false;
		}
	}

	private static float partial() {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
	}

	static @Nullable Phase phase(LocalPlayer player, float partial) {
		SwingArc.Arc arc = player.getAttached(SwingArc.ARC);
		Minecraft game = Minecraft.getInstance();
		if (arc == null || !game.options.getCameraType().isFirstPerson() || !CombatStance.on(player) || player.getMainHandItem().isEmpty()
			|| com.jaymospowers.boxing.Boxing.fists(player)) {
			return null;
		}
		return at(arc, player.level().getGameTime() + partial - arc.start(), held(player));
	}

	/** Whether a heavy is held back (the attack key still down): the blade waits at its arc's start. */
	private static boolean held(LocalPlayer player) {
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		return hold != null && hold.released() < 0L;
	}

	/** The blow's phase {@code t} ticks after it started ({@code held}: a heavy still held back), or null once it's over. */
	static @Nullable Phase at(SwingArc.Arc arc, float t, boolean held) {
		if (t < 0.0F) {
			return null;
		}
		float hit = Math.max(1.0F, arc.hitAt() - arc.start());
		float half = arc.path() == SwingPath.Shape.SWEEP ? SwingArc.LEAD : STRIKE_HALF;
		float from = Math.max(0.0F, hit - half);
		float cock = Math.max(0.5F, Math.min(from, hit * COCK_SHARE));
		if (held || t < cock) {
			return new Phase(arc, 0.0F, ease(Math.min(1.0F, t / cock)));
		}
		if (t < from) {
			return new Phase(arc, 0.0F, 1.0F);
		}
		float through = hit + half;
		if (t < through) {
			return new Phase(arc, (t - from) / (2.0F * half), 1.0F);
		}
		if (t < through + FOLLOW) {
			float k = (t - through) / FOLLOW;
			return new Phase(arc, 1.0F + FOLLOW_SHARE * k * (2.0F - k), 1.0F);
		}
		if (t < through + FOLLOW + RETURN) {
			return new Phase(arc, 1.0F + FOLLOW_SHARE, 1.0F - ease((t - through - FOLLOW) / RETURN));
		}
		return null;
	}

	private static float ease(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** The grip's place ({@code grip}), the blade's way ({@code along}) and its flat's facing ({@code flat}) at {@code u}, right hand. */
	static void lay(SwingArc.Arc arc, float u, Vector3f grip, Vector3f along, Vector3f flat) {
		switch (arc.path()) {
			case SWEEP -> {
				// round from its start side (+1: from your right) across to the far side, the middle at u 0.5
				float a = arc.way() * SWEEP_VIEW * (1.0F - 2.0F * u) * Mth.DEG_TO_RAD;
				float p = SWEEP_PITCH * Mth.DEG_TO_RAD;
				Vector3f aim = new Vector3f(Mth.sin(a) * Mth.cos(p), Mth.sin(p), -Mth.cos(a) * Mth.cos(p)).mul(AIM);
				float hand = a * 0.6F;
				grip.set(SHOULDER).add(Mth.sin(hand) * ARM, 0.0F, -Mth.cos(hand) * ARM);
				along.set(aim).sub(grip).normalize();
				flat.set(0.0F, 1.0F, 0.0F);
			}
			case CHOP -> {
				// from over the top down through the crosshair, and on down
				float b = CHOP_VIEW * (1.0F - 2.0F * u) * Mth.DEG_TO_RAD;
				Vector3f aim = new Vector3f(0.0F, Mth.sin(b), -Mth.cos(b)).mul(AIM);
				float hand = b * 0.7F;
				grip.set(SHOULDER).add(-0.12F, Mth.sin(hand) * ARM + 0.08F, -Mth.cos(hand) * ARM);
				along.set(aim).sub(grip).normalize();
				flat.set(1.0F, 0.0F, 0.0F);
			}
			case THRUST -> {
				// drawn back, then straight out at the crosshair, full reach at u 0.5
				float out = Mth.clamp(u * 2.0F, 0.0F, 1.0F);
				out = out * (2.0F - out);
				grip.set(SHOULDER).add(-0.14F, 0.12F, -ARM * 0.6F + THRUST_BACK - THRUST_OUT * out);
				along.set(0.0F, -0.05F, -AIM).sub(grip).normalize();
				flat.set(0.0F, 1.0F, 0.0F);
			}
		}
	}

	/**
	 * Draws the blade on {@code pose} (the hands pass's, before an item's own hold) where its blow has it, for the item in
	 * {@code hand}; true if it was drawn so (the game's own hold is then skipped). The other hand's shield or blade drops low.
	 */
	public static boolean pose(LocalPlayer player, InteractionHand hand, PoseStack pose) {
		Phase phase = phase(player, partial());
		if (phase == null) {
			return false;
		}
		boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
		float side = right ? 1.0F : -1.0F;
		if (hand != swinging(player)) {
			// (out of the blade's way while it comes across)
			float dip = phase.blend;
			pose.translate(side * REST.x, REST.y - DIP_DOWN * dip, REST.z + DIP_BACK * dip);
			return true;
		}
		Vector3f grip = new Vector3f(), along = new Vector3f(), flat = new Vector3f();
		lay(phase.arc, phase.u, grip, along, flat);
		if (side < 0.0F) {
			grip.x = -grip.x;
			along.x = -along.x;
			flat.x = -flat.x;
		}
		// the turn taking the hold's blade (way and flat) onto the arc's
		Quaternionf hold = side > 0.0F ? HOLD : HOLD_LEFT;
		Vector3f from = new Vector3f(ALONG).rotate(hold), fromFlat = new Vector3f(FLAT).rotate(hold);
		Quaternionf turn = frame(along, flat).mul(frame(from, fromFlat).transpose()).getNormalizedRotation(new Quaternionf());
		Vector3f held = new Vector3f(GRIP).mul(HOLD_SCALE).rotate(hold).add(side * HOLD_SHIFT.x, HOLD_SHIFT.y, HOLD_SHIFT.z);
		Vector3f place = new Vector3f(grip).sub(new Vector3f(held).rotate(turn));
		Vector3f rest = new Vector3f(side * REST.x, REST.y, REST.z);
		place.lerp(rest, 1.0F - phase.blend);
		pose.translate(place.x, place.y, place.z);
		pose.rotate(new Quaternionf().slerp(turn, phase.blend));
		return true;
	}

	/** The hand whose weapon comes across: the main hand's, or a pair's off hand on its turn. */
	private static InteractionHand swinging(LocalPlayer player) {
		if (com.jaymospowers.combat.DualWield.pair(player)) {
			com.jaymospowers.client.power.wind.CombatAnimCompat.Attack attack = com.jaymospowers.client.power.wind.CombatAnimCompat.attack(player);
			if (attack != null && attack.mirrored() == (player.getMainArm() == HumanoidArm.RIGHT)) {
				return InteractionHand.OFF_HAND;
			}
		}
		return InteractionHand.MAIN_HAND;
	}

	/** The turn whose columns are {@code way}, {@code facing} (made square to it) and the third. */
	private static Matrix3f frame(Vector3f way, Vector3f facing) {
		Vector3f x = new Vector3f(way).normalize();
		Vector3f y = new Vector3f(facing).sub(new Vector3f(x).mul(facing.dot(x)));
		if (y.lengthSquared() < 1.0E-6F) {
			y.set(Math.abs(x.y) < 0.9F ? 0.0F : 1.0F, Math.abs(x.y) < 0.9F ? 1.0F : 0.0F, 0.0F);
			y.sub(new Vector3f(x).mul(y.dot(x)));
		}
		y.normalize();
		Vector3f z = new Vector3f(x).cross(y);
		return new Matrix3f(x, y, z);
	}

	/** The faint smear behind the point while it comes across (pick a2), gone by the follow-through. */
	private static void drawTrail(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft game = Minecraft.getInstance();
		LocalPlayer player = game.player;
		if (player == null || com.jaymospowers.client.LowEndMode.on()) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(true);
		Phase now = phase(player, partial);
		if (now == null || now.blend < 1.0F || now.u <= 0.0F || now.u > 1.0F + FOLLOW_SHARE * 0.5F) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float tan = (float) Math.tan(Math.toRadians(HANDS_FOV) / 2.0);
		float side = player.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		if (swinging(player) == InteractionHand.OFF_HAND) {
			side = -side;
		}
		float t = player.level().getGameTime() + partial - now.arc.start();
		boolean held = held(player);
		float[] last = null;
		for (int i = TRAIL_STEPS; i >= 0; i--) {
			Phase at = at(now.arc, t - TRAIL_TICKS * i / TRAIL_STEPS, held);
			if (at == null || at.blend < 1.0F || at.u <= 0.0F) {
				last = null;
				continue;
			}
			Vector3f grip = new Vector3f(), along = new Vector3f(), flat = new Vector3f();
			lay(at.arc, Math.min(at.u, 1.0F + FOLLOW_SHARE), grip, along, flat);
			Vector3f tip = grip.add(along.mul(TIP));
			tip.x *= side;
			if (tip.z > -0.05F) {
				last = null;
				continue;
			}
			float[] p = {w / 2.0F * (1.0F + tip.x / -tip.z / (tan * w / h)), h / 2.0F * (1.0F - tip.y / -tip.z / tan)};
			if (last != null) {
				int alpha = Math.round(TRAIL_ALPHA * (1.0F - (float) i / TRAIL_STEPS));
				line(graphics, Math.round(last[0]), Math.round(last[1]), Math.round(p[0]), Math.round(p[1]), alpha << 24 | TRAIL_RGB);
			}
			last = p;
		}
	}

	private static void line(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int argb) {
		int n = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		for (int j = 0; j <= n; j += 2) {
			int x = x0 + (x1 - x0) * j / n, y = y0 + (y1 - y0) * j / n;
			graphics.fill(x, y, x + 2, y + 2, argb);
		}
	}
}
