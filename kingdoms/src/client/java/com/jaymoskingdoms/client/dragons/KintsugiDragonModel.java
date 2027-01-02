package com.jaymoskingdoms.client.dragons;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Eurus and Aeolus: eanncrod's Kintsugi wyvern (Blockbench Workshop, CC BY 4.0, credits in textures/entity/bb/CREDITS.txt),
 * Aeolus grey-white with his gold seams, Eurus storm-dark with his glowing cyan ({@code tools/gen_kintsugi_dragons.py}). Its
 * wing boards are left off for a pair of grown ones ({@link GrownWings}, {@code wings/kintsugi.json}).
 * <p>
 * A wyvern: on the ground it leans forward onto the wrists of its wings, its feet always set on the ground however it leans,
 * and steps with its legs and wings in turn. It rears back to roar or to warn someone off. In the air it lies along its
 * flight with its legs trailing, rising and sinking against its stroke, pitched with its climb. Sitting it settles low;
 * crashed it lies knocked down; a blow plays its flinch, and dying its own death (the renderer's sideways flip is off).
 */
final class KintsugiDragonModel extends EntityModel<WindDragonRenderer.State> implements PartDragonFeet.Walker {
	/** Where the ground is in a ModelPart's space (pixels): a mob's model is drawn 1.501 blocks over its feet. */
	static final float GROUND = 24.016F;
	/** How far it leans onto its wrists stood, and sat (radians). */
	static final float LEAN = 0.50F, SIT_LEAN = 0.34F;
	/** How far its legs fold to sit (radians). */
	static final float SIT_FOLD = 1.2F;
	/** In the air: how far it lies forward beating and gliding (radians), how much higher its middle is than stood up straight, and how far it bobs (pixels). */
	static final float FLY_TILT = 0.95F, GLIDE_TILT = 1.05F, FLY_UP = 20.0F, BOB = 3.5F;
	/** How much of its body's stroke is left gliding. */
	static final float GLIDE_BEAT = 0.15F;
	/** How much of its own idle it breathes with: it stands up straight in all of it. */
	static final float IDLE = 0.35F;
	/** How far a leg swings in its stride (radians). */
	static final float STRIDE = 0.42F;
	/** How far through its death it lies on its side, held so crashed. */
	static final float CRASH_AT = 0.6F;
	/** How far (radians) the whole neck is lowered for a rider. */
	static final float NECK_DOWN = 70.0F * Mth.DEG_TO_RAD;

	/** How its one-piece feet stand: as they're built. */
	private static final Quaternionf[] FLAT = {new Quaternionf(), new Quaternionf()};
	/** How far behind its middle the lowest of its tail lies (pixels). */
	private static final float TAIL_BACK = 130.0F;
	/** How high it lifts a foot, of its leg's height: a leg of one piece goes up into its body, where its wing's skin is hung. */
	private static final float LIFT = 0.1F;

	private final BbModel bb;
	private final ModelPart top, body, neck, head, jaw, legL, legR, tail;
	private final ModelPart[] bones, neckMiddle, neckChain;
	/** The legs' corners and the body's, in their own space: the lowest foot stands on the ground, or the body lies on it. */
	private final Vector3f[] feetL, feetR, belly;
	private final PartFeet.Leg[] legs;
	private final ModelPart[] tailChain;
	private final Vector3f[][] tailCorners;
	private PartFeet.Stood @Nullable [] stood;
	private final Vector3f[] soles = new Vector3f[2];

	KintsugiDragonModel() {
		this(BbModel.load(JaymosKingdoms.MOD_ID, "kintsugi"));
	}

	private KintsugiDragonModel(BbModel bb) {
		super(bb.root);
		this.bb = bb;
		this.top = bb.part("root");
		this.body = bb.part("body");
		this.neck = bb.part("neck");
		this.head = bb.part("head");
		this.jaw = bb.part("jaw");
		this.legL = bb.part("leftLeg");
		this.legR = bb.part("rightLeg");
		this.tail = bb.part("tail");
		this.bones = new ModelPart[] {bb.part("bone1"), bb.part("bone2"), bb.part("bone3"), bb.part("bone4")};
		this.neckMiddle = new ModelPart[] {bb.part("neck1"), bb.part("neck3"), bb.part("neck4"), bb.part("neck6"), bb.part("neck7")};
		this.neckChain = new ModelPart[] {this.neck, this.neckMiddle[0], this.neckMiddle[1], this.neckMiddle[2], this.neckMiddle[3], this.neckMiddle[4], this.head};
		this.feetL = corners("leftLeg");
		this.feetR = corners("rightLeg");
		this.belly = corners("body");
		this.legs = new PartFeet.Leg[] {new PartFeet.Leg(new ModelPart[] {this.legL}, this.feetL), new PartFeet.Leg(new ModelPart[] {this.legR}, this.feetR)};
		this.tailChain = new ModelPart[] {this.tail, this.bones[0], this.bones[1], this.bones[2], this.bones[3], bb.part("bone5")};
		this.tailCorners = new Vector3f[][] {corners("tail"), corners("bone1"), corners("bone2"), corners("bone3"), corners("bone4"), corners("bone5")};
	}

	private Matrix4f bodyNow() {
		return PartFeet.in(PartFeet.in(new Matrix4f(), this.top), this.body);
	}

	@Override
	public PartFeet.Stood[] stood() {
		if (this.stood == null) {
			this.setupAnim(new WindDragonRenderer.State());
			Matrix4f body = this.bodyNow();
			PartFeet.Stood[] now = new PartFeet.Stood[2];
			for (int i = 0; i < 2; i++) {
				now[i] = PartFeet.stood(body, this.legs[i]);
				this.soles[i] = PartFeet.sole(PartFeet.in(body, this.legs[i].parts()[0]), this.legs[i].corners());
			}
			this.stood = now;
		}
		return this.stood;
	}

	@Override
	public float swing() {
		return STRIDE;
	}

	@Override
	public float lift() {
		return LIFT;
	}

	@Override
	public float tail() {
		return TAIL_BACK;
	}

	private Vector3f[] corners(String bone) {
		Set<Vector3f> out = new LinkedHashSet<>();
		for (float[] quad : this.bb.quads(bone)) {
			for (int v = 0; v < 4; v++) {
				out.add(new Vector3f(quad[v * 5], quad[v * 5 + 1], quad[v * 5 + 2]));
			}
		}
		return out.toArray(Vector3f[]::new);
	}

	@Override
	public void setupAnim(WindDragonRenderer.State s) {
		super.setupAnim(s);
		float seconds = s.ageInTicks / 20.0F;
		float fly = s.fly, ground = 1.0F - fly, crash = s.crash * ground, sit = ease(s.sit) * (1.0F - crash) * ground;
		float stood = ground * (1.0F - crash), rear = s.wings == null ? 0.0F : ease(s.wings.open()) * stood * (1.0F - sit);

		float dead = Mth.clamp(s.deathTime / 20.0F, 0.0F, 1.0F);
		if (dead > 0.0F) {
			this.bb.play("wyvern_death", dead * this.bb.length("wyvern_death"), 1.0F);
			this.plant(1.0F, Math.min(dead / CRASH_AT, 1.0F));
			return;
		}
		if (s.hurt > 0.0F) {
			this.bb.play("wyvern_flinch", (1.0F - s.hurt) * this.bb.length("wyvern_flinch"), s.hurt);
		}

		// on its feet: leant onto its wrists, breathing, its tail swaying; reared back a little to roar
		if (stood > 0.0F) {
			float lean = Mth.lerp(sit, LEAN * (1.0F - 0.75F * rear), SIT_LEAN);
			float step = s.stride, walk = s.step * (1.0F - sit), breath = Mth.sin(seconds * Mth.TWO_PI / 4.0F), sway = seconds * Mth.TWO_PI / 8.0F;
			this.bb.play("wyvern_idle", seconds % this.bb.length("wyvern_idle"), IDLE * stood);
			if (s.roar >= 0.0F) {
				this.bb.play("wyvern_roar", s.roar / 20.0F, rear);
			}
			this.top.xRot += (lean + 0.015F * breath) * stood;
			this.top.zRot += walk * 0.05F * Mth.sin(step) * stood;
			float swing = walk * Mth.sin(step) * STRIDE, fold = sit * SIT_FOLD;
			this.legL.xRot += (-lean + swing - fold) * stood;
			this.legR.xRot += (-lean - swing - fold) * stood;
			this.neck.xRot -= lean * 0.35F * stood;
			this.head.xRot += (-lean * 0.25F + 0.03F * breath) * stood;
			for (ModelPart part : this.neckMiddle) {
				part.xRot -= lean * 0.06F * stood;
			}
			// reared or settled, its tail lifts to lie along the ground, not under it
			float up = LEAN - lean;
			this.tail.xRot += (-0.32F * lean + up * 1.75F) * stood;
			this.bones[0].xRot -= 0.10F * lean * stood;
			this.bones[1].xRot += up * 0.35F * stood;
			this.tail.yRot += (0.10F * Mth.sin(sway) + walk * 0.10F * Mth.sin(step)) * stood;
			this.bones[1].yRot += (0.10F * Mth.sin(sway - 0.8F) + walk * 0.12F * Mth.sin(step - 0.8F)) * stood;
			this.bones[3].yRot += 0.10F * Mth.sin(sway - 1.6F) * stood;
		}
		if (crash > 0.0F) {
			this.bb.play("wyvern_death", CRASH_AT * this.bb.length("wyvern_death"), crash);
		}

		// in the air: lying along its flight, rocked by its stroke, each length of its tail a little after the last
		if (fly > 0.0F) {
			float beat = s.flap, hard = Mth.lerp(s.glide, 1.0F, GLIDE_BEAT), tilt = Mth.lerp(s.glide, FLY_TILT, GLIDE_TILT);
			this.top.xRot += (tilt - 0.05F * Mth.sin(beat) * hard + s.pitch) * fly;
			this.top.y -= (FLY_UP + BOB * Mth.cos(beat + 0.4F) * hard) * fly;
			this.legL.xRot += (0.30F + 0.05F * Mth.sin(beat)) * fly;
			this.legR.xRot += (0.38F + 0.05F * Mth.sin(beat + 0.5F)) * fly;
			this.neck.xRot -= tilt * 0.46F * fly;
			this.head.xRot -= tilt * 0.34F * fly;
			for (ModelPart part : this.neckMiddle) {
				part.xRot -= tilt * 0.11F * fly;
			}
			this.tail.xRot += (-0.20F * tilt + 0.06F * Mth.sin(beat - 0.8F) * hard) * fly;
			for (int i = 0; i < this.bones.length; i++) {
				this.bones[i].xRot += ((i < 2 ? -0.10F : i == 2 ? -0.06F : 0.0F) + 0.05F * Mth.sin(beat - 1.3F - 0.5F * i) * hard) * fly;
			}
			this.bones[1].yRot += 0.06F * Mth.sin(seconds * 1.3F) * fly;
		}
		if (ground > 0.0F) {
			this.plant(ground, s.crash);
		}
		float own = stood * (1.0F - sit);
		if (s.feet != null && ground > 0.0F) {
			PartDragonFeet.Now feet = s.feet;
			this.top.y += feet.gait().sink * 16.0F * own;
			Matrix4f body = this.bodyNow();
			PartDragonFeet.legs(body, this.legs, this.soles, FLAT, feet.gait(), own, 1.0F);
			PartFeet.lift(body, this.tailChain, this.tailCorners, feet.behind(), ground);
		}

		// being climbed onto from its head, it lowers its neck for the rider
		if (s.neckDown > 0.0F) {
			for (ModelPart part : this.neckChain) {
				part.xRot += s.neckDown * NECK_DOWN / this.neckChain.length;
			}
		}
		// the head looks about; the jaw drops to breathe and to roar
		float headYaw = Mth.clamp(s.yRot, -60.0F, 60.0F) * Mth.DEG_TO_RAD, headPitch = Mth.clamp(s.xRot, -40.0F, 60.0F) * Mth.DEG_TO_RAD;
		this.neck.yRot += headYaw * 0.4F;
		this.head.yRot += headYaw * 0.4F;
		this.head.xRot += headPitch * 0.5F * ground;
		this.jaw.xRot += s.breath * 0.7F + Mth.sin(s.ageInTicks * 0.6F) * 0.05F * s.breath + 0.1F * rear;
		if (s.isBaby) {
			float size = DragonBoarding.youngHead(s.wings);
			this.head.xScale = this.head.yScale = this.head.zScale = size;
		}
	}

	private static float ease(float x) {
		return x * x * (3.0F - 2.0F * x);
	}

	/** Lowers or lifts it, {@code share} of the way, so its lowest foot is on the ground, or its body once it's {@code lying} down. */
	private void plant(float share, float lying) {
		PoseStack at = new PoseStack();
		this.top.translateAndRotate(at);
		this.body.translateAndRotate(at);
		float low = lowest(at, this.belly);
		if (lying < 1.0F) {
			low = Mth.lerp(lying, Math.max(lowest(at, this.legL, this.feetL), lowest(at, this.legR, this.feetR)), low);
		}
		this.top.y += (GROUND - low) * share;
	}

	private static float lowest(PoseStack at, ModelPart leg, Vector3f[] corners) {
		at.pushPose();
		leg.translateAndRotate(at);
		float low = lowest(at, corners);
		at.popPose();
		return low;
	}

	private static float lowest(PoseStack at, Vector3f[] corners) {
		Matrix4f m = at.last().pose();
		float low = -Float.MAX_VALUE;
		for (Vector3f p : corners) {
			low = Math.max(low, m.m01() * p.x + m.m11() * p.y + m.m21() * p.z + m.m31() * 16.0F);
		}
		return low;
	}

	@Override
	public void toWings(PoseStack pose) {
		this.top.translateAndRotate(pose);
		this.body.translateAndRotate(pose);
	}
}
