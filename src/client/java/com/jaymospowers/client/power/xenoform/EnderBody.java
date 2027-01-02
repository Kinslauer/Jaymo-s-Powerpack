package com.jaymospowers.client.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.wind.WindPose;
import com.jaymospowers.client.wings.SkinWings;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.monster.dragon.EnderDragonModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The ender dragon's own body, small enough for a player to be, for the Xenoform Wyrm and its Ultimate, the Elder Wyrm: the game's
 * boxes ({@link EnderDragonModel}) stood on the ground on its four legs, its neck and tail joined up link by link, and
 * {@link SkinWings} in place of its flat ones. The Wyrm has the insignia's green mark on its chest; the Elder a crown of horns,
 * long spikes down its back and tail, a barb at the tail's end, and glowing cracks in its wings.
 *
 * <p>Everything hangs off {@code torso}, which has the dragon's own pixels ({@link #K} of a model pixel each, feet at model y 24) and
 * isn't on the man's body, so poses laid over a man's body after this don't move it. On the ground the wings are shut along its
 * sides, but for a stretch now and then, a landing, and a fall, which flares them.
 */
public final class EnderBody {
	/** How much of the dragon's size. */
	public static final float K = 0.22F;
	/** How high the body stands over the ground (dragon pixels), how far that sinks when sneaking, landing, walking and, on top of that, running, and how far behind the man's middle it is. */
	private static final float STAND = 47.0F, CROUCH = 9.0F, LAND = 7.0F, WALK_LOW = 3.0F, RUN_LOW = 8.0F, BACK = -18.0F;
	/**
	 * Where Wind's cruise tilt pivots (WindPose.rotate: half the box's height over the feet), found in model space: the
	 * player renderer draws the model at this scale (AvatarRenderer.scale) from this far over the feet (blocks).
	 */
	private static final float PLAYER_SCALE = 0.9375F, MODEL_ORIGIN = 1.501F;
	/** A sneaking player is drawn 2 pixels of the world lower (AvatarRenderer.getRenderOffset): this many model pixels. */
	private static final float CROUCH_SINK = 2.0F / PLAYER_SCALE;
	/** Cruising (Wind's pose), the body dives and climbs after the look by this much of it (degrees at most, share). */
	private static final float DIVE_MAX = 60.0F, DIVE_FOLLOW = 0.7F;
	/** WindPose's air brake leans the body back this much (degrees); copied from it so it can be cancelled. */
	private static final float CRUISE_BRAKE_LEAN = 25.0F;
	/** The walk speed it bobs in full at. */
	private static final float WALK_FULL = 0.3F;
	/** The legs: where the knee is from the hip and the ankle from the knee (down, behind), and where the ankle rests from the hip (behind; down from the body's height, its foot flat on the ground). */
	private static final float[] FORE_BONES = {20.0F, -1.0F, 23.0F, 0.0F}, HIND_BONES = {32.0F, -4.0F, 31.0F, 4.0F};
	/** How far the body rises and falls in a round of a bound (pixels). */
	private static final float BOUND_BOB = 1.5F;
	/** A foot lifted more than so much (pixels) holds its toes up off the ground, by this at the most (radians): hanging, they dragged. */
	private static final float TOES = 0.15F, TOES_FROM = 3.0F;
	private static final float FORE_REST = -3.0F, HIND_REST = 12.0F, FORE_ANKLE = -4.0F, HIND_ANKLE = -2.0F;
	/** Each leg's ({@link WyrmSteps}' order): where its ankle rests, how high it lifts its foot in a step; and, falling, where it reaches down to and how far short of standing. */
	private static final float[] REST = {FORE_REST, FORE_REST, HIND_REST, HIND_REST}, LIFT = {9.0F, 9.0F, 10.0F, 10.0F}, FALL = {-10.0F, -10.0F, 9.0F, 9.0F},
		FALL_SHORT = {6.0F, 6.0F, 0.0F, 0.0F};
	/** Flying, the legs are tucked up: each joint's angle, fore then hind (radians). */
	private static final float[] TUCK = {1.15F, -2.0F, 1.35F, 1.35F, 0.25F, 0.95F};
	private static final int NECK = 5, TAIL = 12;
	/** The Elder's spikes: along its back (where, how long), and on every other link of its tail (how long). */
	private static final float[][] SPIKES = {{-8.0F, 15.0F}, {3.0F, 18.0F}, {14.0F, 20.0F}, {25.0F, 18.0F}, {36.0F, 15.0F}};
	private static final float[] TAIL_SPIKES = {11.0F, 9.0F, 8.0F, 7.0F};
	/** How far each link of the neck rises over level, standing, biting and flying, and the head dips (radians). */
	private static final float[] NECK_UP = {0.55F, 0.95F, 0.95F, 0.55F, 0.05F}, NECK_BITE = {0.45F, 0.55F, 0.35F, 0.05F, -0.15F},
		NECK_FLY = {0.10F, 0.16F, 0.14F, 0.08F, 0.0F};
	private static final float HEAD_DIP = 0.18F, HEAD_FLY = 0.05F;
	/** Of the look, each link of the neck takes this much on top of the last (to the side, up and down), and the head the rest. */
	private static final float NECK_YAW = 0.12F, NECK_PITCH = 0.08F;
	/** How far the head follows where the player looks (degrees at most: to the side, up and down). */
	private static final float LOOK_YAW = 80.0F, LOOK_PITCH = 60.0F;
	/** A bite opens the jaw this far (radians) and throws the head this far forward (dragon pixels). */
	private static final float JAW_OPEN = 0.8F, JAW_REST = 0.08F, BITE_THRUST = 5.0F;
	/** How far the tail's lift may drop it and raise it (radians). */
	private static final float TAIL_DROOP = 0.35F, TAIL_RISE = 0.5F;
	/** A beat of the wings bobs the body this far (dragon pixels). */
	private static final float BEAT_BOB = 7.0F;
	/** Gliding, the wings beat this hard and the arms are held so. */
	private static final double GLIDE_POWER = 0.28;
	private static final double[] GLIDE_ARM = {14.0, 52.0, 8.0, 18.0}, ARM = {16.0, 20.0, 6.0, -16.0};
	/** Falling without flying, the wings open this far; a landing, this far. */
	private static final float FALL_OPEN = 0.8F, LAND_OPEN = 0.5F;
	/** Standing, it stretches its wings every so many ticks, for so many, opening them this far. */
	private static final float STRETCH_EVERY = 1100.0F, STRETCH = 56.0F, STRETCH_OPEN = 0.72F;
	/** The wings are drawn in full within this many blocks. */
	private static final double NEAR = 24.0;
	private static final float TWO_PI = (float)Math.PI * 2.0F;

	private final HumanoidModel<AvatarRenderState> man;
	private final ModelPart torso, skull, jaw;
	/** Fore right, fore left, hind right, hind left: each its thigh, shin and foot. */
	private final ModelPart[][] legs = new ModelPart[4][];
	private final ModelPart[] neck = new ModelPart[NECK], tail = new ModelPart[TAIL];
	private final SkinWings shape;
	private final Identifier wings;
	private final @Nullable Identifier cracks;
	/** Radians of wing beat to a tick. */
	private final float beat;
	/** Each one's feet, by who it is; and those it's posed by now. */
	private final Int2ObjectOpenHashMap<WyrmSteps> steps = new Int2ObjectOpenHashMap<>();
	private WyrmSteps feet = new WyrmSteps();

	/**
	 * {@code man}'s own body, made from {@link #mesh}. {@code wings} names their shape and painting, {@code beat} is how long
	 * each beat takes (seconds); {@code cracked} if the wings' cracks glow.
	 */
	public EnderBody(HumanoidModel<AvatarRenderState> man, String wings, float beat, boolean cracked) {
		this.man = man;
		this.torso = man.root().getChild("torso");
		ModelPart link = this.torso;
		for (int i = 0; i < NECK; i++) {
			this.neck[i] = link = link.getChild("neck" + i);
		}
		this.skull = link.getChild("skull");
		this.jaw = this.skull.getChild("jaw");
		link = this.torso;
		for (int i = 0; i < TAIL; i++) {
			this.tail[i] = link = link.getChild("tail" + i);
		}
		for (int i = 0; i < 4; i++) {
			String leg = ((i & 1) == 1 ? "left_" : "right_") + (i < 2 ? "front_" : "hind_");
			ModelPart thigh = this.torso.getChild(leg + "leg"), shin = thigh.getChild(leg + "leg_tip");
			this.legs[i] = new ModelPart[] {thigh, shin, shin.getChild(leg + "foot")};
		}
		this.shape = SkinWings.load(wings);
		this.wings = JaymosPowers.id("textures/entity/xenoform_" + wings + "_wings.png");
		this.cracks = cracked ? JaymosPowers.id("textures/entity/xenoform_" + wings + "_wings_glow.png") : null;
		this.beat = TWO_PI / (20.0F * beat);
		// drawn with nobody in it (the dial's hologram), and measured (the change-in film), it stands still
		stand();
		// (storePose leaves the scale out)
		this.man.root().getAllParts().forEach(part -> part.setInitialPose(
			new PartPose(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, part.xScale, part.yScale, part.zScale)));
		hideMan();
	}

	/** The mesh: a man with only arms (for the first-person hand, in dragon hide), and the dragon. {@code elder} for its horns, spikes and barb. */
	public static ModelPart mesh(boolean elder) {
		return EnderDragonModel.createBodyLayer().apply(dragon -> build(dragon.getRoot(), elder)).bakeRoot();
	}

	private static MeshDefinition build(PartDefinition dragon, boolean elder) {
		MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO).addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		for (String side : new String[] {"right_", "left_"}) {
			boolean left = side.equals("left_");
			root.addOrReplaceChild(side + "leg", CubeListBuilder.create(), PartPose.offset(left ? 1.9F : -1.9F, 12.0F, 0.0F));
			// on the hide of the dragon's own foreleg
			root.addOrReplaceChild(side + "arm", CubeListBuilder.create().texOffs(112, 112).mirror(left)
				.addBox(left ? -1.0F : -3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.5F)), PartPose.offset(left ? 5.0F : -5.0F, 2.0F, 0.0F));
		}
		PartDefinition body = dragon.getChild("body");
		// its flat wings come off
		for (String wing : new String[] {"right_wing", "left_wing"}) {
			body.clearChild(wing).clearRecursively();
		}
		PartDefinition torso = root.addOrReplaceChild("torso", body.transformed(pose -> PartPose.offset(0.0F, 24.0F - K * STAND, K * BACK).withScale(K)));
		PartDefinition link = torso;
		for (int i = 0; i < NECK; i++) {
			// each link turns about its near end
			link = link.addOrReplaceChild("neck" + i, CubeListBuilder.create(), i == 0 ? PartPose.offset(0.0F, -3.0F, -13.0F) : PartPose.offset(0.0F, 0.0F, -10.0F));
			link.addOrReplaceChild("link", dragon.getChild("neck" + i).transformed(pose -> PartPose.offset(0.0F, 0.0F, -5.0F)));
		}
		PartDefinition skull = link.addOrReplaceChild("skull", dragon.getChild("head").transformed(pose -> PartPose.offset(0.0F, 0.0F, -10.0F)));
		PartDefinition[] tail = new PartDefinition[TAIL];
		link = torso;
		for (int i = 0; i < TAIL; i++) {
			PartPose at = i == 0 ? PartPose.offset(0.0F, -9.0F, 45.0F) : PartPose.offset(0.0F, 0.0F, 10.0F);
			tail[i] = link = link.addOrReplaceChild("tail" + i, dragon.getChild("tail" + i).transformed(pose -> at));
		}
		if (elder) {
			crown(skull);
			for (int i = 0; i < SPIKES.length; i++) {
				horn(torso, "spike" + i, WyrmHide.SPINE, 0.0F, -15.0F, SPIKES[i][0], 0.0F, -1.0F, 0.55F, SPIKES[i][1], 2.6F, 0.0F, 0.05F, 0.12F);
			}
			for (int i = 0; i < TAIL_SPIKES.length; i++) {
				horn(tail[1 + 2 * i], "spike", WyrmHide.SPINE, 0.0F, -4.5F, 0.0F, 0.0F, -1.0F, 0.7F, TAIL_SPIKES[i], 1.9F, 0.0F, 0.05F, 0.12F);
			}
			horn(tail[TAIL - 1], "barb", WyrmHide.HORN, 0.0F, 0.0F, 4.0F, 0.0F, -0.05F, 1.0F, 20.0F, 3.4F, 0.0F, 0.0F, 0.0F);
			for (int side = -1; side <= 1; side += 2) {
				horn(tail[TAIL - 1], side < 0 ? "right_barb" : "left_barb", WyrmHide.HORN, side * 3.0F, 0.0F, 5.0F, side, 0.0F, 0.35F, 13.0F, 2.2F, side * -0.12F, 0.0F, 0.3F);
			}
		} else {
			// the insignia: two bars and a post, proud of the chest
			torso.addOrReplaceChild("mark", CubeListBuilder.create().texOffs(WyrmHide.MARK[0], WyrmHide.MARK[1]).addBox(-5.0F, -4.0F, -17.0F, 10.0F, 2.6F, 1.5F)
				.addBox(-1.9F, -1.4F, -17.0F, 3.8F, 6.4F, 1.5F).addBox(-5.0F, 5.0F, -17.0F, 10.0F, 2.6F, 1.5F), PartPose.ZERO);
		}
		return mesh;
	}

	/** Three horns swept back off each side of the head and one between them. */
	private static void crown(PartDefinition skull) {
		PartDefinition crown = skull.addOrReplaceChild("crown", CubeListBuilder.create(), PartPose.ZERO);
		for (int q = -1; q <= 1; q += 2) {
			String side = q < 0 ? "right_" : "left_";
			horn(crown, side + "high", WyrmHide.HORN, q * 5.5F, -7.0F, 3.0F, q * 0.45F, -0.75F, 1.0F, 22.0F, 2.7F, 0.0F, 0.10F, 0.12F);
			horn(crown, side + "side", WyrmHide.HORN, q * 7.0F, -2.0F, 2.0F, q * 0.9F, -0.25F, 1.0F, 15.0F, 2.1F, q * -0.08F, 0.0F, 0.15F);
			horn(crown, side + "low", WyrmHide.HORN, q * 6.5F, 3.0F, -1.0F, q * 0.8F, 0.35F, 1.0F, 9.0F, 1.5F, q * -0.1F, -0.1F, 0.1F);
		}
		horn(crown, "middle", WyrmHide.HORN, 0.0F, -7.5F, 2.0F, 0.0F, -0.9F, 1.0F, 17.0F, 2.2F, 0.0F, 0.14F, 0.1F);
	}

	/** A horn in four lengths, each thinner and bent a little further than the last: from a point, its way, its length and half its width, and the bend. */
	private static void horn(PartDefinition on, String name, int[] patch, float x, float y, float z, float wx, float wy, float wz, float length, float wide,
		float bx, float by, float bz) {
		PartDefinition horn = on.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.offset(x, y, z));
		Vector3f at = new Vector3f(), way = new Vector3f(wx, wy, wz).normalize();
		float step = length / 4.0F;
		for (int i = 0; i < 4; i++) {
			float w = wide * (1.0F - (i + 0.5F) / 4.0F);
			horn.addOrReplaceChild("length" + i, CubeListBuilder.create().texOffs(patch[0], patch[1]).addBox(-w, -w, -0.2F * w, 2.0F * w, 2.0F * w, step + 0.4F * w),
				PartPose.offsetAndRotation(at.x, at.y, at.z, (float)Math.asin(-way.y), (float)Mth.atan2(way.x, way.z), 0.0F));
			at.add(way.x * step, way.y * step, way.z * step);
			way.add(bx, by, bz).normalize();
		}
	}

	/** The skin the body is drawn in, that one lit, and its eyes' glow. */
	public static Identifier hide() {
		return WyrmHide.get();
	}

	public static Identifier lit() {
		return WyrmHide.LIT;
	}

	public static Identifier eyes() {
		return WyrmHide.EYES;
	}

	private void hideMan() {
		this.man.head.visible = this.man.hat.visible = this.man.body.visible = false;
		this.man.rightArm.visible = this.man.leftArm.visible = this.man.rightLeg.visible = this.man.leftLeg.visible = false;
	}

	/** What moves the body, read from the frame: see {@link #pose}. */
	private record Now(float age, float breath, float fly, float glide, float walk, float cycle, float beat) {
		static Now of(EnderBody body, AvatarRenderState state, XenoMotion.Read m) {
			XenoformFlightPose.Flight flight = state.getData(XenoformFlightPose.KEY);
			float fly = flight == null ? 0.0F : XenoformFlightPose.smooth(flight.wings());
			float glide = flight == null ? 0.0F : XenoformFlightPose.smooth(flight.fold());
			return new Now(state.ageInTicks, m.breath(), fly, glide, Mth.clamp(state.walkAnimationSpeed / WALK_FULL, 0.0F, 1.0F) * (1.0F - fly),
				body.feet.cycle, state.ageInTicks * body.beat % TWO_PI);
		}
	}

	private void stand() {
		this.feet.stand(REST);
		pose(new Now(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F), XenoMotion.Read.STILL, 24.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
	}

	/** Poses the dragon; its man is hidden, his body only the insignia's anchor. After the model's own {@code setupAnim}. */
	public void pose(AvatarRenderState state) {
		hideMan();
		XenoMotion.Read m = XenoMotion.read(state);
		walk(state, m);
		Now now = Now.of(this, state, m);
		Float cruiseData = state.getData(WindPose.KEY);
		float cruise = cruiseData == null || state.deathTime > 0.0F ? 0.0F : cruiseData;
		// Wind's cruise tilt (WindPose.rotate) lays an upright body flat about the middle of the box; a dragon already lies level,
		// so it tips back by the same angle about the same point, and follows the look's pitch instead
		float tilt = 0.0F;
		if (cruise > 0.0F) {
			Float brakeData = state.getData(WindPose.BRAKE_KEY);
			float brake = brakeData == null ? 0.0F : brakeData;
			float laid = cruise * (1.0F - 0.75F * brake) * (-90.0F - state.xRot) + brake * CRUISE_BRAKE_LEAN;
			tilt = (laid + Mth.clamp(state.xRot, -DIVE_MAX, DIVE_MAX) * cruise * DIVE_FOLLOW) * Mth.DEG_TO_RAD;
		}
		// the pivot, in model pixels: half the box's height over the feet (WindPose's), through the renderer's scale
		float middle = (MODEL_ORIGIN - state.boundingBoxHeight / Math.max(state.scale, 0.01F) * 0.5F / PLAYER_SCALE) * 16.0F;
		pose(now, m, middle, tilt, Mth.clamp(state.yRot, -LOOK_YAW, LOOK_YAW) * Mth.DEG_TO_RAD * (1.0F - cruise),
			Mth.clamp(state.xRot, -LOOK_PITCH, LOOK_PITCH) * Mth.DEG_TO_RAD * (1.0F - DIVE_FOLLOW * cruise),
			Mth.sin(Mth.clamp(state.swingAnimation, 0.0F, 1.0F) * (float)Math.PI), m.crouching() ? 1.0F : 0.0F);
	}

	/** Its feet on to where they are by now: the first time it's asked in a frame. */
	private void walk(AvatarRenderState state, XenoMotion.Read m) {
		WyrmSteps feet = this.steps.get(state.id);
		if (feet == null) {
			if (this.steps.size() >= 32) {
				this.steps.clear();
			}
			this.steps.put(state.id, feet = new WyrmSteps());
			feet.stand(REST);
		}
		this.feet = feet;
		XenoformFlightPose.Flight flight = state.getData(XenoformFlightPose.KEY);
		feet.step(state.ageInTicks, state.x, state.z, state.bodyRot * Mth.DEG_TO_RAD, K * PLAYER_SCALE * Math.max(state.scale, 0.01F) / 16.0F,
			m.ground() && (flight == null || flight.wings() < 0.5F), REST, LIFT, FALL, FALL_SHORT);
	}

	private void pose(Now now, XenoMotion.Read m, float middle, float tilt, float yaw, float pitch, float bite, float crouch) {
		float fly = now.fly, walk = now.walk, step = now.cycle * TWO_PI, slow = now.age * TWO_PI / 80.0F;

		// ---- the body: over its feet, bobbing twice a step or once a bound, or on the wings' beat ----
		float ground = 24.0F - crouch * CROUCH_SINK;
		float high = STAND + 0.8F * now.breath - CROUCH * crouch - LAND * m.land() + walk * (1.2F * Mth.cos(2.0F * step) * (1.0F - this.feet.run) - WALK_LOW - RUN_LOW * this.feet.run) + BOUND_BOB * this.feet.leap * (1.0F - fly)
			- BEAT_BOB * Mth.cos(now.beat + 0.4F) * fly * (1.0F - 0.7F * now.glide);
		float up = ground - K * high - middle, behind = K * BACK, cos = Mth.cos(tilt), sin = Mth.sin(tilt);
		float level = Mth.lerp(now.glide, -0.06F, 0.02F) * fly;
		this.torso.y = middle + up * cos - behind * sin;
		this.torso.z = up * sin + behind * cos;
		this.torso.setRotation(tilt + level, 0.0F, 0.04F * Mth.sin(step) * walk);
		ModelPart anchor = this.man.body;
		anchor.setPos(this.torso.x, this.torso.y, this.torso.z);
		anchor.setRotation(this.torso.xRot, this.torso.yRot, this.torso.zRot);

		// ---- the legs: each foot that's down held where it stands as the body goes over it ----
		for (int i = 0; i < 4; i++) {
			boolean fore = i < 2, left = (i & 1) == 1;
			float raised = this.feet.high[i];
			ModelPart[] leg = this.legs[i];
			reach(leg, this.feet.along[i], high + (fore ? FORE_ANKLE : HIND_ANKLE) - raised, fore, -TOES * XenoformFlightPose.smooth(Mth.clamp((raised - TOES_FROM) / (LIFT[i] - TOES_FROM), 0.0F, 1.0F)));
			if (fly > 0.0F) {
				float swing = 0.06F * Mth.sin(now.beat - 0.8F + (left ? 0.0F : 0.4F));
				int at = fore ? 0 : 3;
				leg[0].xRot = Mth.lerp(fly, leg[0].xRot, TUCK[at] + swing);
				leg[1].xRot = Mth.lerp(fly, leg[1].xRot, TUCK[at + 1]);
				leg[2].xRot = Mth.lerp(fly, leg[2].xRot, TUCK[at + 2]);
			}
		}

		// ---- the neck: an S up from the chest, or straight out ahead; it follows the look link by link, and a bite throws it forward ----
		Quaternionf from = new Quaternionf().rotationX(level);
		for (int i = 0; i < NECK; i++) {
			float rise = Mth.lerp(fly, Mth.lerp(bite, NECK_UP[i], NECK_BITE[i]), NECK_FLY[i])
				+ Mth.lerp(fly, 0.03F * Mth.sin(slow - 0.5F * i), 0.05F * Mth.sin(now.beat - 0.5F * i));
			float side = 0.05F * Mth.sin(slow - 0.6F * i) * (1.0F - 0.7F * fly);
			from = turn(this.neck[i], from, side + yaw * NECK_YAW * (i + 1), pitch * NECK_PITCH * (i + 1) - rise);
		}
		turn(this.skull, from, yaw, pitch + Mth.lerp(fly, HEAD_DIP + 0.03F * now.breath, HEAD_FLY));
		this.skull.z = -10.0F - BITE_THRUST * bite;
		this.jaw.xRot = JAW_REST + 0.04F * Math.max(0.0F, now.breath) + JAW_OPEN * bite;

		// ---- the tail: trailing along the ground, or streaming out behind; each link follows a turn a little later than the last ----
		float lag = m.trail() - m.turn(), lift = Mth.clamp(XenoFormModels.tailLift(m), -TAIL_DROOP, TAIL_RISE);
		from = new Quaternionf().rotationX(level);
		for (int i = 0; i < TAIL; i++) {
			float rest = i < 4 ? -0.16F - 0.08F * i : i < 8 ? -0.34F + 0.07F * (i - 4) : 0.06F + 0.05F * (i - 8);
			float rise = Mth.lerp(fly, rest, -0.02F + 0.10F * Mth.sin(now.beat - 1.2F - 0.45F * i) * (1.0F - 0.6F * now.glide)) + lift * 0.8F * Math.min(1.0F, i / 5.0F);
			float side = Mth.lerp(fly, 0.10F, 0.05F) * Mth.sin(slow - 0.5F * i) * Math.min(1.0F, i / 4.0F) + 0.16F * Mth.sin(step - 0.5F * i) * walk
				- m.trail() * 0.5F * Math.min(1.0F, (i + 1) / 6.0F) - lag * 0.9F * i / (TAIL - 1);
			from = turn(this.tail[i], from, side, rise);
		}
	}

	/** Turns {@code part} to face {@code yaw} and {@code pitch} from the body, whichever way the part it hangs on ({@code on}) faces; what it faces now. */
	private static Quaternionf turn(ModelPart part, Quaternionf on, float yaw, float pitch) {
		Quaternionf to = new Quaternionf().rotationZYX(0.0F, yaw, pitch);
		Vector3f by = new Quaternionf(on).conjugate().mul(to).getEulerAnglesZYX(new Vector3f());
		part.setRotation(by.x, by.y, by.z);
		return to;
	}

	/** A leg from its hip to an ankle {@code z} behind and {@code y} below it: a foreleg's knee bends back, a hind leg's forward; the foot is {@code toe} off level. */
	private static void reach(ModelPart[] leg, float z, float y, boolean fore, float toe) {
		float[] bones = fore ? FORE_BONES : HIND_BONES;
		float a = (float)Math.hypot(bones[0], bones[1]), b = (float)Math.hypot(bones[2], bones[3]);
		float far = Math.min((float)Math.hypot(z, y), a + b - 0.3F);
		float bend = (float)Math.acos(Mth.clamp((a * a - b * b + far * far) / (2.0F * far * a), -1.0F, 1.0F));
		float toward = (float)Mth.atan2(z, y), upper = toward + (fore ? bend : -bend);
		float lower = (float)Mth.atan2(far * Mth.sin(toward) - a * Mth.sin(upper), far * Mth.cos(toward) - a * Mth.cos(upper));
		// the boxes' own joints are a little off the line of each bone
		upper -= (float)Mth.atan2(bones[1], bones[0]);
		lower -= (float)Mth.atan2(bones[3], bones[2]);
		leg[0].xRot = upper;
		leg[1].xRot = lower - upper;
		leg[2].xRot = toe - lower;
	}

	/**
	 * Its wings, hung on the torso: the body itself is the model's, drawn by whoever draws that. The rival band's are darkened as
	 * their bodies are, and a change about to end glows over them too.
	 */
	public void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		// posed now, as it will be drawn
		this.man.setupAnim(state);
		XenoMotion.Read m = XenoMotion.read(state);
		Now now = Now.of(this, state, m);
		float air = m.air() * (1.0F - now.fly);
		float still = (1.0F - now.fly) * (1.0F - air) * (1.0F - now.walk) * (m.crouching() ? 0.0F : 1.0F);
		float open = Mth.clamp(Math.max(Math.max(now.fly, FALL_OPEN * Math.max(0.0F, m.fall()) * air), Math.max(LAND_OPEN * m.land(), still * stretch(state.id, now.age))), 0.0F, 1.0F);
		// lying open it barely stirs; flying it beats, and less the faster it goes
		double power = Mth.lerp((double)now.fly, 0.15, Mth.lerp((double)now.glide, 1.0, GLIDE_POWER));
		double[] arm = ARM;
		if (now.glide > 0.0F) {
			arm = new double[4];
			for (int i = 0; i < 4; i++) {
				arm[i] = Mth.lerp((double)now.glide, ARM[i], GLIDE_ARM[i]);
			}
		}
		SkinWings.Mesh pair = this.shape.held(new SkinWings.Hold(open, power, now.beat, now.breath, arm), state.distanceToCameraSq < NEAR * NEAR);
		poseStack.pushPose();
		this.man.root().translateAndRotate(poseStack);
		this.torso.translateAndRotate(poseStack);
		pair.draw(poseStack, collector, RenderTypes.entityCutout(this.wings), light, LivingEntityRenderer.getOverlayCoords(state, 0.0F),
			Boolean.TRUE.equals(state.getData(XenoformClient.DARK)) ? XenoformLayer.DARK_TINT : -1);
		if (this.cracks != null) {
			int lit = (int)(255.0F * (0.6F + 0.25F * Mth.sin(now.age * 0.1F)));
			XenoMorph.Morph morph = state.getData(XenoformClient.MORPH);
			if (morph != null) {
				lit = Math.max(lit, (int)(255.0F * morph.flare()));
			}
			pair.glow(poseStack, collector.order(1), RenderTypes.eyes(this.cracks), light, lit << 24 | 0xFFFFFF);
		}
		if (Boolean.TRUE.equals(state.getData(XenoformClient.ENDING))) {
			pair.glow(poseStack, collector.order(1), RenderTypes.eyes(this.wings), light, XenoformLayer.glow(now.age));
		}
		poseStack.popPose();
	}

	/** How far it's stretching its wings just now, standing with them shut (0 mostly): each in its own time. */
	private static float stretch(int id, float age) {
		float at = (age + Math.floorMod(id * 7919, (int)STRETCH_EVERY)) % STRETCH_EVERY;
		return at >= STRETCH ? 0.0F : STRETCH_OPEN * XenoformFlightPose.smooth(at / 16.0F) * (1.0F - XenoformFlightPose.smooth((at - STRETCH + 20.0F) / 20.0F));
	}
}
