package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.balance.PersonGait;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.model.monster.witch.WitchModel;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * People that the game walks (guards, townsfolk, zombies, skeletons, villagers, illagers) put their feet down and leave them
 * there ({@link PersonGait}). Only a leg that is just where the game's own walk swings it is changed: a stance, a run,
 * a climb or any other pose keeps its legs, and the arms and the rest of the body stay as the game has them.
 */
final class WalkDraw {
	/** How far the game swings a person's legs at a full walk (radians), and one in a robe's. */
	private static final float SWINGS = 1.4F, ROBED = 0.7F;
	/** How far we do (share of the leg): in a robe no further than it has room for. */
	private static final double REACHES = 0.4, REACHES_ROBED = 0.3;
	/** How much of a knee's fold one in a robe has. */
	private static final float FOLDS_ROBED = 0.5F;
	/** No leg is ours that's further than this (radians) from where the game's walk has it. */
	private static final float OFF = 0.03F;
	/** A body may be drawn with its hips this much further out or in than its model was made (pixels: one grown strong, a goblin's), both alike. */
	private static final float WIDER = 2.5F, ALIKE = 0.1F;
	/** So much of a thigh's top may be in the trunk (pixels): less and it would show a gap. */
	private static final float TOPS = 0.8F;
	/** How much of it comes in, or goes out, in a tick as the body comes down on its feet or goes off them. */
	private static final float COMES = 0.34F;

	/** Where a foot stood counts for so many ticks. */
	private static final int STOOD = 2;

	/** One body's. */
	static final class Walk {
		final PersonGait gait = new PersonGait();
		private float swings, weight = 1.0F, weightO = 1.0F;
		private int tick = Integer.MIN_VALUE, known;
		private double pixel;
		private boolean baby;
		/** How long its model's legs are, half how thick, and how far its hips are from its middle (pixels), once it has been drawn. */
		private float length, half, hip;
		/** The same as its model was made, how much longer and thicker its legs are drawn than that, and how much bigger the whole of it is than the game would have it. */
		private float made, thick, tall = 1.0F, wide = 1.0F, grown = 1.0F, scaled = 1.0F;
		/** The model the body itself is drawn with in this frame: what's worn on it, and faces and hair, don't say whose its legs are. */
		private @Nullable Model<?> body;
		/** This frame it's only looked at, for how big it's drawn: now and then, and of one that stands or doesn't walk our way too. */
		private boolean looks;
		/** This frame's: each foot's way from under its hip on the model's own axes, its height (pixels) and its knee's fold; how much shows; and whether the legs are ours. */
		private final float[] x = new float[2], z = new float[2], high = new float[2], fold = new float[2];
		private float shows;
		/** How far each leg leans and how far that lets its hip down; and how far the whole body is let down for it (pixels): a trunk left up there would show a gap over the leg. */
		private final float[] turn = new float[2], stands = new float[2];
		private float sinks;
		/** Whether the legs are ours, whether they were the game's walk's when last drawn, and how much they are ours meanwhile (another pose takes them over, and gives them back, bit by bit). */
		private boolean ours, swung = true;
		private float mine = 1.0F, mineO = 1.0F;
		/** The legs as we left them, to know them by if they come again in the same picture. */
		private final ModelPart[] last = new ModelPart[2];
		private final float[] lastX = new float[2], lastY = new float[2], lastZ = new float[2];
		/** Where a fighter's stance keeps each foot as it stands (the world), and how many ticks ago it said so. */
		private final double[] stoodX = new double[2], stoodZ = new double[2];
		private int stood = STOOD + 1;

		/** The walk of a body whose model has legs so long, half so thick and its hips so far out (pixels), a pixel so big (blocks). */
		void legs(float length, float half, float hip, double pixel, boolean robed) {
			this.length = length;
			this.half = half;
			this.hip = hip;
			this.pixel = pixel;
			this.swings = robed ? ROBED : SWINGS;
			this.gait.legs(length * pixel, hip * pixel, robed ? REACHES_ROBED : REACHES, pixel);
			this.gait.soles(half * pixel);
		}

		/** The body as it's drawn now, if that isn't how it was: {@code state}'s own size, and its legs' places and thickness. */
		private void fits(LivingEntityRenderState state, ModelPart right, ModelPart left) {
			PartPose rest = right.getInitialPose();
			float grown = Mth.clamp(state.scale / Math.max(0.01F, this.scaled), 0.5F, 2.0F), hip = (left.x - right.x) * 0.5F;
			float tall = right.yScale / rest.yScale(), wide = right.zScale / rest.zScale();
			if (Math.abs(grown - this.grown) < 0.002F && Math.abs(hip - this.hip) < 0.01F && Math.abs(tall - this.tall) < 0.002F && Math.abs(wide - this.wide) < 0.002F || tall < 0.1F || wide < 0.1F) {
				return;
			}
			double pixel = this.pixel / this.grown * grown;
			float more = hip - this.hip;
			this.grown = grown;
			this.tall = tall;
			this.wide = wide;
			this.legs(this.made * tall, this.thick * wide, hip, pixel, this.swings == ROBED);
			this.x[0] += more;
			this.x[1] -= more;
			this.leans();
		}

		private boolean is(ModelPart leg, int i) {
			return this.last[i] == leg && leg.xRot == this.lastX[i] && leg.yRot == this.lastY[i] && leg.y == this.lastZ[i];
		}

		/** One tick: {@code feet} if it goes on them. */
		void tick(boolean feet, double x0, double z0, double x1, double z1, float yaw) {
			this.weightO = this.weight;
			this.weight = Mth.clamp(this.weight + (feet ? COMES : -COMES), 0.0F, 1.0F);
			this.mineO = this.mine;
			this.mine = Mth.clamp(this.mine + (this.swung ? COMES : -COMES), 0.0F, 1.0F);
			if (this.weight <= 0.0F && this.weightO <= 0.0F) {
				this.gait.leave();
			} else {
				if (this.stood++ < STOOD && this.gait.closed() && (x0 != x1 || z0 != z1)) {
					for (int i = 0; i < 2; i++) {
						if (Math.hypot(this.stoodX[i] - x0, this.stoodZ[i] - z0) < this.length * this.pixel) {
							this.gait.stood(i, this.stoodX[i], this.stoodZ[i]);
						}
					}
				}
				this.gait.tick(x0, z0, x1, z1, yaw);
			}
		}

		/** A frame {@code partial} of the way through the last tick, the body at {@code atX}, {@code atZ} turned {@code yaw}. */
		void frame(float partial, double atX, double atZ, float yaw) {
			double sin = Mth.sin(yaw * Mth.DEG_TO_RAD), cos = Mth.cos(yaw * Mth.DEG_TO_RAD);
			for (int i = 0; i < 2; i++) {
				this.gait.foot(i, partial, FOOT);
				double offX = FOOT[0] - atX, offZ = FOOT[1] - atZ;
				// (the model's own x goes to its left, and its z behind it)
				this.x[i] = (float) ((offX * cos + offZ * sin) / this.pixel) + (i == 0 ? this.hip : -this.hip);
				this.z[i] = (float) ((offX * sin - offZ * cos) / this.pixel);
				this.high[i] = (float) (FOOT[2] / this.pixel);
				this.fold[i] = (float) FOOT[3] * (this.swings == ROBED ? FOLDS_ROBED : 1.0F);
			}
			this.leans();
			this.shows = Mth.lerp(partial, this.weightO, this.weight) * Mth.lerp(partial, this.mineO, this.mine);
			this.ours = false;
		}

		/** How far each leg leans to its foot, and the body comes down for that. */
		private void leans() {
			this.sinks = 0.0F;
			for (int i = 0; i < 2; i++) {
				float off = Mth.sqrt(this.x[i] * this.x[i] + this.z[i] * this.z[i]);
				float edge = off < 1.0E-4F ? this.half : this.half * (Math.abs(this.x[i]) + Math.abs(this.z[i])) / off;
				this.turn[i] = (float) Math.asin(Math.min(0.95F, (off - edge) / Mth.sqrt(this.length * this.length + edge * edge))) + (float) Mth.atan2(edge, this.length);
				this.stands[i] = this.length * (1.0F - Mth.cos(this.turn[i])) - edge * Mth.sin(this.turn[i]);
				// (one in the air has the body come down for it as it comes down itself)
				this.sinks = Math.max(this.sinks, this.stands[i] * Math.max(0.0F, 1.0F - this.high[i]));
			}
		}
	}

	private static final double[] FOOT = new double[4];
	/** Whether a model is one of MCA's people's. */
	private static final ClassValue<Boolean> TOWNSFOLK = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			for (Class<?> c = type; c != null; c = c.getSuperclass()) {
				if (c.getName().startsWith("net.conczin.mca.")) {
					return true;
				}
			}
			return false;
		}
	};
	private static final Map<LivingEntity, Walk> WALKS = new WeakHashMap<>();
	static final RenderStateDataKey<Walk> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:person_walk");

	private WalkDraw() {
	}

	/** How far the game swings its legs, or 0 if it has another walk than a person's. */
	private static float swings(LivingEntity entity) {
		if (entity instanceof Player || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof LivingEntityRenderer<?, ?, ?> renderer)) {
			return 0.0F;
		}
		return swings(renderer.getModel());
	}

	static float swings(Model<?> model) {
		return model instanceof EndermanModel<?> ? 0.0F : model instanceof HumanoidModel<?> ? SWINGS : model instanceof IllagerModel<?> || model instanceof VillagerModel || model instanceof WitchModel ? ROBED : 0.0F;
	}

	/** Once a body's render state is filled in. */
	static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Walk walk = WALKS.get(entity);
		if (walk == null) {
			WALKS.put(entity, walk = new Walk());
		}
		walk.body = null;
		walk.scaled = entity.getScale();
		walk.looks = false;
		if (walk.tick != entity.tickCount) {
			boolean on = entity.tickCount == walk.tick + 1;
			walk.tick = entity.tickCount;
			if (--walk.known < 0 || walk.baby != entity.isBaby()) {
				walk.known = 20;
				float swings = swings(entity);
				if (walk.baby != entity.isBaby() || swings != walk.swings) {
					// (grown up, it has another model)
					walk.baby = entity.isBaby();
					walk.length = 0.0F;
					walk.tall = walk.wide = walk.grown = 1.0F;
				}
				walk.swings = swings;
				walk.pixel = swings == 0.0F ? 0.0 : BalanceDraw.whole(entity, entity.getDimensions(net.minecraft.world.entity.Pose.STANDING).height()) * walk.grown;
				if (walk.length > 0.0F) {
					walk.legs(walk.length, walk.half, walk.hip, walk.pixel, swings == ROBED);
				}
			}
			if (walk.swings != 0.0F && walk.length > 0.0F) {
				if (!on) {
					walk.gait.leave();
				}
				walk.tick(entity.onGround() && !entity.isPassenger() && !entity.isSleeping() && !entity.isInWater(), entity.xo, entity.zo, entity.getX(), entity.getZ(), entity.yBodyRot);
				BalanceClient.Track track = BalanceClient.get(entity);
				if (track != null && track.share(1.0F) >= 1.0F) {
					// (the balance has its legs: the walk is to go on from where that leaves the feet)
					for (int i = 0; i < 2; i++) {
						boolean down = track.body.foot(i, FOOT);
						walk.gait.met(i, FOOT[0], FOOT[1], down);
					}
					walk.gait.onwards(entity.getX(), entity.getZ());
				}
			}
		}
		if (state.deathTime <= 0.0F && walk.known == 20 && (walk.swings == 0.0F ? entity instanceof Player : walk.length > 0.0F && walk.gait.closed())) {
			walk.looks = true;
			walk.ours = false;
			walk.shows = walk.sinks = 0.0F;
			state.setData(KEY, walk);
			return;
		}
		if (walk.swings == 0.0F || walk.length > 0.0F && (walk.gait.closed() || walk.weight <= 0.0F && walk.weightO <= 0.0F) || state.deathTime > 0.0F) {
			BalanceDraw.clear(state, KEY);
			return;
		}
		if (walk.length > 0.0F) {
			walk.frame(partialTicks, Mth.lerp((double) partialTicks, entity.xo, entity.getX()), Mth.lerp((double) partialTicks, entity.zo, entity.getZ()), state.bodyRot);
		}
		state.setData(KEY, walk);
	}

	/** Whether the legs of {@code state}'s body are its walk's in this frame: nothing else is to hold its feet. */
	static boolean walks(EntityRenderState state) {
		Walk walk = walk(state);
		return walk != null && !walk.looks && walk.length > 0.0F && walk.shows > 0.0F;
	}

	/** {@code entity} stands, and foot {@code i} (0 the right) is kept at {@code x}, {@code z} in the world: its walk sets off from there. */
	static void stood(LivingEntity entity, int i, double x, double z) {
		Walk walk = WALKS.get(entity);
		if (walk != null) {
			walk.stoodX[i] = x;
			walk.stoodZ[i] = z;
			walk.stood = 0;
		}
	}

	private static @Nullable Walk walk(Object renderState) {
		return renderState instanceof EntityRenderState state ? state.getData(KEY) : null;
	}

	/** After a renderer has turned the body (the stack at its feet, y up): it comes down as its legs spread, as much of it as the balance, which has {@code share}, leaves. */
	static void rotate(LivingEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float share) {
		Walk walk = walk(state);
		if (walk != null && walk.length > 0.0F && walk.shows > 0.0F && walk.sinks > 0.0F && share < 1.0F && state.getData(RagdollPose.KEY) == null && state.getData(RisePose.KEY) == null) {
			poseStack.translate(0.0F, (float) (-walk.sinks * walk.shows * (1.0F - share) * walk.pixel / Math.max(0.01F, state.scale)), 0.0F);
		}
	}

	/** After the model has animated: its legs, if they are the game's walk's. */
	static void apply(Model<?> model, LivingEntityRenderState state) {
		Walk walk = walk(state);
		if (walk == null || state.getData(RagdollPose.KEY) != null || state.getData(RisePose.KEY) != null) {
			return;
		}
		ModelPart root = model.root();
		if (!root.hasChild("right_leg") || !root.hasChild("left_leg") || model instanceof HumanoidModel<?> copy && PosedAlready.of(copy)) {
			// (a face, hair, a horn; or a copy of the body's pose, which has our legs already)
			return;
		}
		if (walk.body == null) {
			walk.body = model;
		}
		if (PackRig.of(model)) {
			walk.swung &= walk.body != model;
			return;
		}
		ModelPart right = root.getChild("right_leg"), left = root.getChild("left_leg");
		if (walk.looks) {
			if (walk.body != model) {
				return;
			}
			if (walk.swings == 0.0F) {
				walk.grown = Mth.clamp(state.scale / Math.max(0.01F, walk.scaled), 0.5F, 2.0F);
				walk.tall = Mth.clamp(right.yScale / right.getInitialPose().yScale(), 0.3F, 3.0F);
			} else if (alike(right, left)) {
				walk.fits(state, right, left);
			}
			return;
		}
		if (walk.length <= 0.0F) {
			// (the body itself is the first to be drawn)
			measure(walk, right);
			if (walk.length > 0.0F && alike(right, left)) {
				walk.fits(state, right, left);
			}
			return;
		}
		float game = Mth.cos(state.walkAnimationPos * BeastClient.ROUND) * walk.swings * Math.min(1.0F, state.walkAnimationSpeed);
		if (walk.is(right, 0) && walk.is(left, 1)) {
			// (drawn again without having been animated again)
			return;
		}
		if (walk.body == model) {
			if (TOWNSFOLK.get(model.getClass())) {
				// (MCA swings its people's legs at a pace of its own, by how tall each is: any one swing of the two, no wider than that, is its walk)
				float most = walk.swings * Math.min(1.0F, state.walkAnimationSpeed) + OFF;
				game = Mth.clamp(right.xRot - right.getInitialPose().xRot(), -most, most);
			}
			walk.swung = swung(right, game) && swung(left, -game) && alike(right, left);
			if (walk.swung) {
				walk.fits(state, right, left);
			}
		}
		if (walk.shows <= 0.0F) {
			return;
		}
		walk.ours = true;
		int used = Scratch.open();
		try {
			leg(right, walk, 0);
			leg(left, walk, 1);
		} finally {
			Scratch.close(used);
		}
	}

	private static boolean swung(ModelPart leg, float game) {
		PartPose rest = leg.getInitialPose();
		return Math.abs(leg.xRot - rest.xRot() - game) < OFF && Math.abs(leg.yRot - rest.yRot()) < OFF && Math.abs(leg.zRot - rest.zRot()) < OFF
			// (one drawn shorter hangs from lower down)
			&& (leg.y == rest.y() || leg.yScale != rest.yScale()) && Math.abs(leg.z - rest.z()) < 0.2F;
	}

	/** Whether both legs hang where a body's do, as far out on the one side as on the other. */
	private static boolean alike(ModelPart right, ModelPart left) {
		PartPose rightRest = right.getInitialPose(), leftRest = left.getInitialPose();
		float out = rightRest.x() - right.x, outLeft = left.x - leftRest.x();
		return Math.abs(out - outLeft) < ALIKE && Math.abs(out) < WIDER && Math.abs(right.y - rightRest.y() - left.y + leftRest.y()) < ALIKE;
	}

	private static void measure(Walk walk, ModelPart leg) {
		float[] box = {Float.MAX_VALUE, -Float.MAX_VALUE, 0.0F};
		leg.visit(new com.mojang.blaze3d.vertex.PoseStack(), (pose, path, index, cube) -> {
			if (path.isEmpty()) {
				box[0] = Math.min(box[0], cube.minZ);
				box[1] = Math.max(box[1], cube.maxZ);
				box[2] = Math.max(box[2], cube.maxY);
			}
		});
		if (box[2] <= 0.0F || box[1] <= box[0]) {
			walk.swings = 0.0F;
			walk.known = Integer.MAX_VALUE;
			return;
		}
		walk.made = box[2];
		walk.thick = (box[1] - box[0]) * 0.5F;
		walk.legs(box[2], (box[1] - box[0]) * 0.5F, Math.abs(leg.getInitialPose().x()), walk.pixel, walk.swings == ROBED);
	}

	/**
	 * A leg so that the edge it stands on, heel or toe, is where its foot belongs: leaning that far, its hip let down or its knee
	 * folded so that the sole just reaches.
	 */
	private static void leg(ModelPart leg, Walk walk, int i) {
		float x = walk.x[i], z = walk.z[i], off = Mth.sqrt(x * x + z * z), length = walk.length, share = walk.shows;
		float ahead = off < 1.0E-4F ? 0.0F : 1.0F / off, wayX = x * ahead, wayZ = z * ahead;
		float turn = walk.turn[i];
		float fold = LimbFolds.works() ? walk.fold[i] : 0.0F, knee = Math.min(LimbFolds.KNEE * walk.tall, length);
		float stands = walk.stands[i];
		// how far down it comes: the thigh half the fold forward of that, the shin half of it back
		float thigh = turn * -wayZ, lower;
		if (fold > 0.0F) {
			// (forward is the model's -z: only that part of the lean goes with the knee's own)
			float a = thigh + fold * 0.5F, b = thigh - fold * 0.5F, aside = Mth.cos(turn * wayX);
			float down = (knee * Mth.cos(a) + (length - knee) * Mth.cos(b)) * aside + walk.half * (Mth.sin(Math.abs(b)) + Mth.sin(Math.abs(turn * wayX)));
			// (as its thigh comes up the back of its square top does too: the hip goes down out of the trunk, as far as the fold leaves it room over the ground)
			float top = walk.half * (Mth.sin(Math.abs(a)) * aside + Mth.sin(Math.abs(turn * wayX)));
			lower = Math.min(Math.max(stands * Math.max(0.0F, 1.0F - fold * 5.0F), walk.sinks + top - TOPS), length - down - walk.high[i]);
		} else {
			lower = stands - walk.high[i];
		}
		// about the level line across the way it leans
		Quaternionf to = Scratch.turn().rotationAxis(turn, wayZ == 0.0F && wayX == 0.0F ? 1.0F : wayZ, 0.0F, -wayX).rotateX(-fold * 0.5F);
		if (share < 1.0F) {
			Quaternionf was = BalanceDraw.turn(leg);
			to = was.slerp(to, share);
		}
		BalanceDraw.turn(leg, to);
		// (the body has come down by so much already)
		leg.y += (lower - walk.sinks) * share;
		walk.last[i] = leg;
		walk.lastX[i] = leg.xRot;
		walk.lastY[i] = leg.yRot;
		walk.lastZ[i] = leg.y;
	}

	/** How much bigger {@code entity} is drawn than the game would have it (one grown strong), as it was last seen. */
	static float grown(LivingEntity entity) {
		Walk walk = WALKS.get(entity);
		return walk == null ? 1.0F : walk.grown;
	}

	/** How long its legs are drawn, against its model's own (a goblin's are shorter). */
	static float tall(LivingEntity entity) {
		Walk walk = WALKS.get(entity);
		return walk == null ? 1.0F : walk.tall;
	}

	/** How far {@code entity}'s leg {@code i} was turned at the hip when last drawn (radians, as the model's xRot), or {@code game} if it isn't ours. */
	static float turned(LivingEntity entity, int i, float game) {
		Walk walk = WALKS.get(entity);
		return walk == null || !walk.ours || walk.gait.closed() ? game
			: Mth.lerp(walk.shows, game, (float) Math.asin(Mth.clamp(walk.z[i] / walk.length, -0.95F, 0.95F)) - walk.fold[i] * 0.5F);
	}

	/** How far a knee is folded that the balance has {@code share} of. */
	static float knee(Object renderState, int i, float share) {
		Walk walk = walk(renderState);
		return walk == null || !walk.ours ? 0.0F : walk.fold[i] * walk.shows * (1.0F - share);
	}

	/** Right before the model is drawn: the knees of one that isn't balancing. */
	static void fold(Model<?> model, Object renderState) {
		Walk walk = walk(renderState);
		if (walk == null || !walk.ours) {
			return;
		}
		ModelPart root = model.root();
		float share = walk.shows;
		if (!root.hasChild("right_leg") || !root.hasChild("left_leg")) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			if (walk.fold[i] * share > 0.01F) {
				LimbFolds.knee(root.getChild(i == 0 ? "right_leg" : "left_leg"), walk.fold[i] * share);
				RobeHem.bent(i, walk.fold[i] * share);
			}
		}
	}
}
