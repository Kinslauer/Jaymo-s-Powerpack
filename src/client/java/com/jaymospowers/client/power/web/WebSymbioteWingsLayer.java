package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebSymbioteWings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The symbiote's wings (see {@link WebSymbioteWings}), drawn for everyone off the back of a host whose wings are spread:
 * two great bat-like spans, a black ribbed frame (a leading arm that rises to a wrist, four ribs fanning from it, spikes
 * at the joints; {@link WebTubes}) with a translucent raw-red membrane stretched between ribs and scalloped at its
 * trailing edge ({@code textures/entity/web_symbiote_wings.png}, {@code tools/gen_web_extras.py}). Every strain's are
 * the same red. They spread and fold over {@link #SPREAD_TICKS}, sweep down on every flap
 * ({@link WebSymbioteWings#FLAPPED}) and flutter a little in a glide. All the numbers are model pixels (+X out from the
 * spine, +Y down, +Z behind), the right wing's; the left is its mirror.
 */
final class WebSymbioteWingsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/web_symbiote_wings.png");
	/** How far the wings are spread (0 folded, 1 out), and the beat since the last flap (0-1, or absent). */
	static final RenderStateDataKey<Float> SPREAD = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_wings");
	static final RenderStateDataKey<Float> FLAP = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_wings_flap");

	/** Ticks to spread or fold. */
	static final float SPREAD_TICKS = 12.0F;
	/** How far a flap sweeps (radians), how much the outer wingtips lag behind the shoulder stroke, and glide flutter. */
	static final float FLAP_SWEEP = 0.72F, FLAP_LAG = 0.28F, FLUTTER = 0.055F;
	/** The membrane's trailing edge is pulled in toward the wrist this much between ribs. */
	static final double SCALLOP = 0.26;
	/** Upward/forward 3D airfoil camber at the mid-rib knuckle (model pixels). */
	private static final double CAMBER_Y = -4.2, CAMBER_Z = -3.8;
	/** The wings are drawn this much bigger on the big body. */
	static final float BIG_BODY_SCALE = 1.9F;

	// the joints, spread (S shoulder, E elbow, W wrist, F1-F5 curved rib tips from outermost in, B hip) and folded (on the back)
	private static final Vec3 S = new Vec3(3.2, 2.5, 2.8);
	private static final Vec3[] OPEN = {
		new Vec3(19, -15, 6.5),   // E elbow
		new Vec3(40, -30, 8.5),   // W wrist
		new Vec3(68, -14, 15.0),  // F1 primary tip
		new Vec3(60, 8, 18.5),    // F2 outer finger
		new Vec3(46, 26, 19.0),   // F3 mid finger
		new Vec3(30, 38, 17.0),   // F4 inner finger
		new Vec3(15, 42, 13.5),   // F5 trailing finger
		new Vec3(3.2, 24, 4.0)    // B hip anchor
	};
	private static final Vec3[] SHUT = {
		new Vec3(6.5, -5, 5.5),
		new Vec3(5.5, -16, 6.5),
		new Vec3(5.5, -12, 8.0),
		new Vec3(5.5, -3, 8.5),
		new Vec3(5.0, 5, 8.5),
		new Vec3(4.5, 11, 7.5),
		new Vec3(4.0, 15, 6.0),
		new Vec3(3.2, 12, 4.0)
	};
	private static final int E = 0, W = 1, F1 = 2, F2 = 3, F3 = 4, F4 = 5, F5 = 6, B = 7;

	/** Each entity's spread now (a float's bits) and the nanotime it was last moved at. */
	private static final Map<Integer, long[]> SPREADS = new HashMap<>();

	WebSymbioteWingsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	/** From the avatar renderer's extractRenderState: the wings' spread and beat for this player. */
	static void extract(Entity entity, AvatarRenderState state) {
		boolean out = entity instanceof Player player && WebSymbioteWings.out(player);
		int id = entity.getId();
		long now = System.nanoTime();
		long[] spread = SPREADS.get(id);
		if (spread == null) {
			if (!out) {
				state.setData(SPREAD, null);
				state.setData(FLAP, null);
				return;
			}
			spread = new long[] {0L, now};
			SPREADS.put(id, spread);
		}
		float dt = Mth.clamp((now - spread[1]) / 1.0E9F * 20.0F, 0.0F, 3.0F);
		spread[1] = now;
		float open = Mth.clamp(Float.intBitsToFloat((int) spread[0]) + (out ? dt : -dt) / SPREAD_TICKS, 0.0F, 1.0F);
		spread[0] = Float.floatToIntBits(open);
		if (open <= 0.0F && !out) {
			SPREADS.remove(id);
			state.setData(SPREAD, null);
			state.setData(FLAP, null);
			return;
		}
		state.setData(SPREAD, open);
		Long flapped = entity.getAttached(WebSymbioteWings.FLAPPED);
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float age = flapped == null ? -1.0F : entity.level().getGameTime() + partial - flapped;
		state.setData(FLAP, age >= 0.0F && age < WebSymbioteWings.FLAP_ANIM_TICKS ? age / WebSymbioteWings.FLAP_ANIM_TICKS : null);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Float spread = state.getData(SPREAD);
		if (spread == null || spread < 0.02F || state.isInvisible) {
			return;
		}
		float ease = spread * spread * (3.0F - 2.0F * spread);
		Float beat = state.getData(FLAP);
		float angle = beat != null ? FLAP_SWEEP * Mth.cos(beat * Mth.TWO_PI)
			: FLUTTER * Mth.sin(state.ageInTicks * 0.2F);
		float tipLag = beat != null ? FLAP_LAG * Mth.sin(beat * Mth.TWO_PI)
			: FLUTTER * 0.65F * Mth.cos(state.ageInTicks * 0.2F);
		boolean big = WebSuitGrowth.bigBody(state);
		PlayerModel parent = this.getParentModel();
		poseStack.pushPose();
		parent.root().translateAndRotate(poseStack);
		parent.body.translateAndRotate(poseStack);
		// (the red strain's slender body is no wider than its host: its wings stay their own size)
		if (big && !WebSuitGrowth.slender(state)) {
			poseStack.scale(BIG_BODY_SCALE, BIG_BODY_SCALE, BIG_BODY_SCALE);
		}
		Vec3[][] wings = {pose(ease, angle, tipLag, 1.0), pose(ease, angle, tipLag, -1.0)};
		int light = state.lightCoords;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebTubes.TEXTURE), (pose, buffer) -> {
			for (Vec3[] wing : wings) {
				bones(buffer, pose, wing, ease, light);
			}
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentCull(TEXTURE), (pose, buffer) -> {
			for (Vec3[] wing : wings) {
				membrane(buffer, pose, wing, ease, light);
			}
		});
		poseStack.popPose();
	}

	/**
	 * The joints of one wing now (side +1 right, -1 left): spread to {@code ease}, swept by {@code angle} with outer
	 * wingtip lag {@code tipLag}; index 0 is the shoulder.
	 */
	private static Vec3[] pose(float ease, float angle, float tipLag, double side) {
		Vec3[] out = new Vec3[OPEN.length + 1];
		out[0] = mirror(S, side);
		float sin = Mth.sin(angle), cos = Mth.cos(angle);
		for (int i = 0; i < OPEN.length; i++) {
			Vec3 p = SHUT[i].lerp(OPEN[i], ease);
			// outer wingtips whip slightly behind the shoulder stroke for organic bat/dragon wing flight
			float localAngle = i >= F1 && i <= F5 ? angle + tipLag * (1.0F - (i - F1) * 0.14F) : angle;
			float s = i >= F1 && i <= F5 ? Mth.sin(localAngle) : sin;
			float c = i >= F1 && i <= F5 ? Mth.cos(localAngle) : cos;
			double dx = p.x - S.x, dy = p.y - S.y;
			double zLift = i >= F1 && i <= F5 ? tipLag * (3.5 - (i - F1) * 0.5) * ease : 0.0;
			Vec3 swept = new Vec3(S.x + dx * c + dy * s, S.y + dy * c - dx * s, p.z + zLift);
			out[i + 1] = mirror(swept, side);
		}
		return out;
	}

	private static Vec3 mirror(Vec3 p, double side) {
		return new Vec3(p.x * side, p.y, p.z);
	}

	/** Curved mid-rib knuckle between the wrist and a finger tip, bowed upward and forward for 3D airfoil camber. */
	private static Vec3 knuckle(Vec3 wrist, Vec3 tip, float ease, double weight) {
		return wrist.lerp(tip, 0.48).add(0.0, CAMBER_Y * ease * weight, CAMBER_Z * ease * weight);
	}

	/** The frame: the muscular leading arm, five arched 2-segment finger ribs from the wrist, and predatory joint claws. */
	private static void bones(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] w, float ease, int light) {
		Vec3 shoulder = w[0], elbow = w[1 + E], wrist = w[1 + W];
		double side = Math.signum(elbow.x);
		// thick muscular leading edge arm
		tube(buffer, pose, shoulder, elbow, 2.5, 1.9, WebTubes.BLACK, light);
		tube(buffer, pose, elbow, wrist, 1.9, 1.4, WebTubes.BLACK, light);
		// five arched ribs with mid-knuckles
		for (int i = F1; i <= F5; i++) {
			Vec3 tip = w[1 + i];
			double weight = 1.0 - (i - F1) * 0.12;
			Vec3 mid = knuckle(wrist, tip, ease, weight);
			double rBase = 1.4 - (i - F1) * 0.12;
			double rMid = 0.85 - (i - F1) * 0.07;
			tube(buffer, pose, wrist, mid, rBase, rMid, WebTubes.BLACK, light);
			tube(buffer, pose, mid, tip, rMid, 0.32, WebTubes.BLACK, light);
		}
		// trailing edge tendon running from the innermost finger down to the hip
		Vec3 hip = w[1 + B];
		Vec3 hipMid = w[1 + F5].lerp(hip, 0.5).add(0.0, 1.5 * ease, -1.2 * ease);
		tube(buffer, pose, w[1 + F5], hipMid, 0.85, 0.65, WebTubes.BLACK, light);
		tube(buffer, pose, hipMid, hip, 0.65, 0.55, WebTubes.BLACK, light);
		// predatory joint spurs: double wrist thumb-claw, elbow barb, shoulder crest, and rib tip spines
		spike(buffer, pose, shoulder, new Vec3(0.45 * side, -0.9, 0.4), 5.5 * ease, 1.5, light);
		spike(buffer, pose, elbow, new Vec3(0.25 * side, -1.0, 0.5), 8.5 * ease, 2.0, light);
		spike(buffer, pose, wrist, new Vec3(0.35 * side, -1.0, -0.25), 13.5 * ease, 2.2, light);
		spike(buffer, pose, wrist, new Vec3(0.65 * side, -0.85, 0.35), 8.5 * ease, 1.4, light);
		for (int i = F1; i <= F5; i++) {
			Vec3 tip = w[1 + i];
			Vec3 mid = knuckle(wrist, tip, ease, 1.0 - (i - F1) * 0.12);
			spike(buffer, pose, tip, tip.subtract(mid), (5.0 - (i - F1) * 0.5) * ease, 0.55, light);
		}
	}

	private static void tube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, double ra, double rb, int swatch, int light) {
		WebTubes.cord(buffer, pose, a.scale(1.0 / 16.0), b.scale(1.0 / 16.0), ra / 16.0, rb / 16.0, swatch, light);
	}

	private static void spike(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 dir, double length, double radius, int light) {
		if (length < 0.2 || dir.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 tip = at.add(dir.normalize().scale(length));
		WebTubes.prism(buffer, pose, at.scale(1.0 / 16.0), tip.scale(1.0 / 16.0), null, radius / 16.0, radius / 16.0, 0.0, 0.0, WebTubes.SHEEN, light);
	}

	/** The membrane: cambered two-stage scalloped bays across all five ribs, plus inner shoulder-to-hip sail. */
	private static void membrane(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] w, float ease, int light) {
		Vec3 shoulder = w[0], elbow = w[1 + E], wrist = w[1 + W], hip = w[1 + B];
		boolean left = shoulder.x < 0.0;
		Vec3[] tips = new Vec3[5];
		Vec3[] mids = new Vec3[5];
		for (int i = 0; i < 5; i++) {
			tips[i] = w[1 + F1 + i];
			mids[i] = knuckle(wrist, tips[i], ease, 1.0 - i * 0.12);
		}
		for (int i = 0; i < 4; i++) {
			Vec3 sc = scallop(tips[i], tips[i + 1], wrist);
			// upper cambered bay (wrist -> mid_i -> mid_next)
			tri(buffer, pose, wrist, mids[i], mids[i + 1], left, light);
			// lower scalloped bay (mids -> tips + recessed scallop midpoint)
			tri(buffer, pose, mids[i], tips[i], sc, left, light);
			tri(buffer, pose, mids[i], sc, mids[i + 1], left, light);
			tri(buffer, pose, mids[i + 1], sc, tips[i + 1], left, light);
		}
		// inner sail connecting elbow, wrist, innermost rib, and hip
		Vec3 hipSc = scallop(tips[4], hip, shoulder);
		tri(buffer, pose, elbow, wrist, mids[4], left, light);
		tri(buffer, pose, shoulder, elbow, mids[4], left, light);
		tri(buffer, pose, shoulder, mids[4], hipSc, left, light);
		tri(buffer, pose, mids[4], tips[4], hipSc, left, light);
		tri(buffer, pose, shoulder, hipSc, hip, left, light);
	}

	/** The point halfway between two rib tips, pulled in toward the wrist. */
	private static Vec3 scallop(Vec3 a, Vec3 b, Vec3 wrist) {
		Vec3 mid = a.add(b).scale(0.5);
		return mid.add(wrist.subtract(mid).scale(SCALLOP));
	}

	/** One panel, both ways round so it shows from either side (the render type leaves out the one turned away, or they'd flicker through each other); its picture laid on by where it sits in the open wing. */
	private static void tri(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, boolean left, int light) {
		Vec3 normal = b.subtract(a).cross(c.subtract(a));
		normal = normal.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : normal.normalize();
		Vec3 back = normal.reverse();
		vertex(buffer, pose, a, left, normal, light);
		vertex(buffer, pose, b, left, normal, light);
		vertex(buffer, pose, c, left, normal, light);
		vertex(buffer, pose, c, left, normal, light);
		vertex(buffer, pose, c, left, back, light);
		vertex(buffer, pose, b, left, back, light);
		vertex(buffer, pose, a, left, back, light);
		vertex(buffer, pose, a, left, back, light);
	}

	/**
	 * A vertex, its picture coordinates from where it is now seen as the open wing's plane (so a spread wing shows the
	 * texture as drawn, and a folding one stretches it): u = x / 72, v = (y + 34) / 80, matching gen_web_extras.py.
	 */
	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, boolean left, Vec3 n, int light) {
		float x = (float)(left ? -p.x : p.x);
		float u = Mth.clamp(x / 72.0F, 0.0F, 1.0F);
		float v = Mth.clamp(((float)p.y + 34.0F) / 80.0F, 0.0F, 1.0F);
		WebTubes.vertex(buffer, pose, p.scale(1.0 / 16.0), u, v, n, light);
	}

	/** The nanotime-keyed spreads of entities that are gone are dropped now and then. */
	static void forgetAll() {
		SPREADS.clear();
	}
}
