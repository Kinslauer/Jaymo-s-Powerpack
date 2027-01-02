package com.jaymoskitchen.client.ragdoll;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A GeckoLib body that lies limp, gets up from that or lies dead, on the ground as its model is made ({@link GeoSettle}): its wings, tail, feet and
 * whatever else its ragdoll doesn't know of were drawn in the ground. So were the wings of one that's awake and hovers low: those are held off the
 * ground too, and the rest of it is left alone. Drawing only: the ragdoll lies and falls as it did, and what hovers hovers as it did.
 */
public final class GeoGround {
	/** What's known of a body that's drawn limp or getting up: see {@link #extract}. */
	private static final RenderStateDataKey<Who> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:geo_ground");
	/** It's done less and less from this far from the camera to that far (blocks), and not beyond. */
	private static final float FAR_FROM = 40.0F, FAR = 48.0F;
	/** One that hovers: that much nearer, and done less and less from one block over the ground up to this (blocks). */
	private static final float NEARER = 24.0F, HOVERS = 2.0F;
	private static final BlockPos.MutableBlockPos UNDER = new BlockPos.MutableBlockPos();
	/** How far a bone turns in a tick at the most (radians), and how far what hangs lifts the whole in one (blocks). */
	private static final float TURNS = 0.21F, LIFTS = 0.1F;
	/** How long it takes to come in on a body seen to go down (ticks), and after how long out of sight it's simply there. */
	private static final float COMES = 5.0F, AWAY = 3.0F;
	/** How fast a bone turns at the most as the body gets up, and how much faster from one tick to the next (radians a tick): its rise begins in another pose than it lay in. */
	private static final float PACE = 0.52F, GATHERS = 0.21F;
	/** How fast a limp one's does: its ragdoll may turn a leg right over from one tick to the next. */
	private static final float LIMP = 0.87F;
	/** From how far over its middle the ground is looked for, and how far under it (blocks). */
	private static final double OVER = 1.0, DOWN = 6.0;
	/** At how many spots each way, how far apart (blocks), and how often under one that lies still (ticks). */
	private static final int SPOTS = 8, AGAIN = 20;
	/** Ground that goes up by more than this from one spot to the next is a wall (blocks). */
	private static final double STEP = 0.6;
	private static final float NEAREST = 0.35F, WIDEST = 1.5F;
	/** From this much of its rise on, a body getting up is left to its feet. */
	private static final float UP_FROM = 0.6F;

	private static final Map<BakedGeoModel, Body> BODIES = new WeakHashMap<>();
	private static final Map<Entity, Who> WHO = new WeakHashMap<>();

	/** What's known of a model: its bones, each after the one it hangs on, and the corners of its boxes as they stand in their bone (blocks). */
	private static final class Body {
		final GeoBone[] bones;
		final int[] parent, from;
		final float[] size, points;
		/** How high the middle of it stands, and how far it reaches from there (blocks). */
		final float middle, reach;

		Body(BakedGeoModel model) {
			List<GeoBone> all = new ArrayList<>();
			for (GeoBone bone : model.topLevelBones()) {
				gather(bone, all);
			}
			bones = all.toArray(new GeoBone[0]);
			parent = new int[bones.length];
			from = new int[bones.length + 1];
			size = new float[bones.length];
			Map<GeoBone, Integer> at = new IdentityHashMap<>();
			float[] out = new float[64];
			int n = 0;
			float whole = 0.0F, high = 0.0F;
			PoseStack stack = new PoseStack();
			Vector3f v = new Vector3f();
			for (int i = 0; i < bones.length; i++) {
				at.put(bones[i], i);
				parent[i] = bones[i].parent() == null ? -1 : at.getOrDefault(bones[i].parent(), -1);
				from[i] = n;
				if (bones[i] instanceof CuboidGeoBone boxes) {
					for (GeoCube cube : boxes.cubes) {
						stack.pushPose();
						cube.translateToPivotPoint(stack);
						cube.rotate(stack);
						cube.translateAwayFromPivotPoint(stack);
						Matrix4f turned = stack.last().pose();
						int first = n;
						for (GeoQuad quad : cube.quads()) {
							if (quad == null) {
								continue;
							}
							for (GeoVertex vertex : quad.vertices()) {
								turned.transformPosition(vertex.posX(), vertex.posY(), vertex.posZ(), v);
								if (!known(out, first, n, v)) {
									if (out.length < (n + 1) * 3) {
										out = Arrays.copyOf(out, out.length * 2);
									}
									out[n * 3] = v.x;
									out[n * 3 + 1] = v.y;
									out[n * 3 + 2] = v.z;
									n++;
								}
							}
						}
						stack.popPose();
						float big = (float) Math.abs(cube.size().x * cube.size().y * cube.size().z);
						size[i] += big;
						for (int c = first; c < n; c++) {
							high += out[c * 3 + 1] * big / (n - first);
						}
						whole += n == first ? 0.0F : big;
					}
				}
			}
			from[bones.length] = n;
			points = Arrays.copyOf(out, n * 3);
			middle = whole > 0.0F ? high / whole : 0.0F;
			float far = 0.0F;
			for (int c = 0; c < points.length; c += 3) {
				far = Math.max(far, v.set(points[c], points[c + 1] - middle, points[c + 2]).length());
			}
			reach = far;
		}

		private static boolean known(float[] out, int first, int n, Vector3f v) {
			for (int c = first; c < n; c++) {
				if (Math.abs(out[c * 3] - v.x) + Math.abs(out[c * 3 + 1] - v.y) + Math.abs(out[c * 3 + 2] - v.z) < 1.0E-4F) {
					return true;
				}
			}
			return false;
		}

		private static void gather(GeoBone bone, List<GeoBone> all) {
			all.add(bone);
			for (GeoBone child : bone.children()) {
				gather(child, all);
			}
		}
	}

	/** A body drawn so, by who it is: how much of its rise is left to do this for (1 to 0), and its {@link Kept} once it has been drawn. */
	private static final class Who {
		float ends;
		/** It's getting up; it doesn't hover of itself. */
		boolean rises, falls;
		/** It goes down on its belly or its back, not on its side; it's awake, and hovers low. */
		boolean flat, hovers;
		/** It lies dead: a corpse's own stand-in, which isn't in the world. */
		boolean dead;
		@Nullable Kept<?> kept;
	}

	/** One body as it's drawn: made when it's first seen, and its own bone updater, so a frame makes nothing new. */
	private static final class Kept<R extends GeoRenderState> implements RenderPassInfo.BoneUpdater<R>, GeoSettle.Ground {
		final BakedGeoModel model;
		final Body body;
		final GeoSettle settle = new GeoSettle();
		/** Each bone as it stands, how what it hangs on is turned, and whether all that hangs on it is gone. */
		final Matrix4f[] stands;
		final Quaternionf[] faces;
		final boolean[] lost;
		/** How each bone was last drawn on what it hangs on, but for what's done for the ground, and how fast it turned (radians a tick). */
		final Quaternionf[] drawn;
		final float[] pace;
		final Matrix4f up = new Matrix4f();
		final Quaternionf q = new Quaternionf(), to = new Quaternionf();
		final Vector3f v = new Vector3f(), way = new Vector3f();
		/** When it was last drawn, how long it has been drawn and how long this frame is (ticks). */
		double last = Double.NaN;
		float age, passed;
		/** How high its middle was then, and how far it has come down since (blocks): what's on the ground already may stay there. */
		double wasY = Double.NaN;
		float fall;
		/** How much is to be done. */
		float share;
		boolean lies, rises, flat, hovers;
		/** How much of its rise is left. */
		float ends;
		/** How high the ground is at each spot around it, the first of them, how far apart they are, from where and when they were looked at, and whether there's any near. */
		final double[] heights = new double[SPOTS * SPOTS];
		int atX, atZ;
		float apart = Float.NaN;
		double atY = Double.NaN;
		long looked = Long.MIN_VALUE;
		boolean found;
		/** Where it's seen from. */
		Vec3 eye = Vec3.ZERO;
		/** It's simply there, not seen to come. */
		boolean fresh = true;

		Kept(BakedGeoModel model) {
			this.model = model;
			this.body = BODIES.computeIfAbsent(model, Body::new);
			this.stands = new Matrix4f[body.bones.length];
			this.faces = new Quaternionf[body.bones.length];
			this.lost = new boolean[body.bones.length];
			this.drawn = new Quaternionf[body.bones.length];
			this.pace = new float[body.bones.length];
			Arrays.setAll(stands, i -> new Matrix4f());
			Arrays.setAll(faces, i -> new Quaternionf());
			Arrays.setAll(drawn, i -> new Quaternionf());
			settle.room(body.bones.length, body.points.length / 3);
		}

		/** The ground around {@code x, y, z} (its middle): looked for again when it has moved on, and now and then. */
		void look(ClientLevel level, double x, double y, double z, float scale) {
			if (Float.isNaN(apart)) {
				apart = Mth.clamp(body.reach * scale / (SPOTS / 2 - 1), NEAREST, WIDEST);
			}
			long tick = level.getGameTime();
			int i = Mth.floor(x / apart) - SPOTS / 2 + 1, k = Mth.floor(z / apart) - SPOTS / 2 + 1;
			if (i == atX && k == atZ && Math.abs(y - atY) < 0.25 && tick >= looked && tick - looked < AGAIN) {
				return;
			}
			atX = i;
			atZ = k;
			atY = y;
			looked = tick;
			double middle = under(level, x, y + OVER, z);
			if (Double.isNaN(middle)) {
				// (its middle close under a ceiling, or deep in the ground)
				middle = under(level, x, y + OVER * 0.3, z);
			}
			found = middle > y - DOWN;
			// from the middle four outward, each against the one before it on the way
			for (int out = 0; out < SPOTS / 2 && found; out++) {
				for (int n = 0; n < SPOTS * SPOTS; n++) {
					int a = n % SPOTS, b = n / SPOTS;
					if (Math.max(ring(a), ring(b)) == out) {
						double in = out == 0 ? middle : heights[inward(b, out) * SPOTS + inward(a, out)];
						double spot = under(level, (i + a) * (double) apart, y + OVER, (k + b) * (double) apart);
						// (a wall beside it isn't ground)
						heights[n] = Double.isNaN(spot) || spot > in + STEP ? in : spot;
					}
				}
			}
		}

		private static int ring(int a) {
			return a < SPOTS / 2 ? SPOTS / 2 - 1 - a : a - SPOTS / 2;
		}

		private static int inward(int a, int out) {
			return ring(a) < out ? a : a < SPOTS / 2 ? a + 1 : a - 1;
		}

		/** NaN if that's in a block; as far down as was looked if there's none. */
		private static double under(ClientLevel level, double x, double y, double z) {
			BlockHitResult hit = level.clip(new ClipContext(new Vec3(x, y, z), new Vec3(x, y - OVER - DOWN, z), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, CollisionContext.empty()));
			return hit.getType() == HitResult.Type.MISS ? y - OVER - DOWN : hit.isInside() ? Double.NaN : hit.getLocation().y;
		}

		/** From the camera: evenly between the spots that were looked at. */
		@Override
		public float at(float x, float z) {
			float i = Mth.clamp((float) ((eye.x + x) / apart - atX), 0.0F, SPOTS - 1.001F), k = Mth.clamp((float) ((eye.z + z) / apart - atZ), 0.0F, SPOTS - 1.001F);
			int a = (int) i, b = (int) k, n = b * SPOTS + a;
			float s = i - a, t = k - b;
			return (float) ((heights[n] * (1.0F - s) + heights[n + 1] * s) * (1.0F - t) + (heights[n + SPOTS] * (1.0F - s) + heights[n + SPOTS + 1] * s) * t - eye.y);
		}

		@Override
		public void run(RenderPassInfo<R> info, BoneSnapshots bones) {
			Body b = body;
			GeoSettle s = settle;
			Matrix4f model = info.getModelRenderMatrixPose().pose();
			if (model.determinant3x3() <= 0.0F) {
				return;
			}
			for (int i = 0; i < b.bones.length; i++) {
				GeoBone bone = b.bones[i];
				BoneSnapshot is = bones.get(bone);
				int on = b.parent[i];
				Matrix4f stand = stands[i].set(on < 0 ? model : stands[on]);
				stand.getUnnormalizedRotation(faces[i]);
				if (on >= 0) {
					// (the trunk itself goes where the rise has it: turned another way there it would hang over the ground)
					pace(i, bone, is);
				}
				float x = bone.pivotX() / 16.0F, y = bone.pivotY() / 16.0F, z = bone.pivotZ() / 16.0F;
				stand.translate(x - is.getTranslateX() / 16.0F, y + is.getTranslateY() / 16.0F, z + is.getTranslateZ() / 16.0F);
				s.joint[i * 3] = stand.m30();
				s.joint[i * 3 + 1] = stand.m31();
				s.joint[i * 3 + 2] = stand.m32();
				stand.rotateZYX(bone.baseRotZ() + is.getRotZ(), bone.baseRotY() + is.getRotY(), bone.baseRotX() + is.getRotX());
				stand.scale(is.getScaleX(), is.getScaleY(), is.getScaleZ()).translate(-x, -y, -z);
				boolean none = on >= 0 && lost[on] || Math.abs(stand.determinant3x3()) < 1.0E-9F;
				lost[i] = none || is.areChildrenHidden();
				s.hidden[i] = none || is.isHidden();
				for (int a = 0; a < 3; a++) {
					stand.getColumn(a, way).normalize();
					s.axes[i * 9 + a * 3] = none ? 0.0F : way.x;
					s.axes[i * 9 + a * 3 + 1] = none ? 0.0F : way.y;
					s.axes[i * 9 + a * 3 + 2] = none ? 0.0F : way.z;
				}
				s.parent[i] = on;
				s.size[i] = b.size[i];
				s.from[i] = b.from[i];
				for (int c = b.from[i] * 3; c < b.from[i + 1] * 3; c += 3) {
					stand.transformPosition(b.points[c], b.points[c + 1], b.points[c + 2], v);
					s.points[c] = v.x;
					s.points[c + 1] = v.y;
					s.points[c + 2] = v.z;
				}
			}
			s.from[b.bones.length] = b.from[b.bones.length];
			s.settle(this, share, fresh ? 9.0F : TURNS * passed, fresh ? 99.0F : LIFTS * passed, fall, lies, flat);
			fresh = false;
			if (hovers) {
				// (it's where it means to be)
				s.lift = 0.0F;
			}
			if (s.lift != 0.0F) {
				// up in the world, as the model's own space has it
				model.invert(up).transformDirection(v.set(0.0F, s.lift * 16.0F, 0.0F));
			}
			for (int i = 0; i < b.bones.length; i++) {
				int on = b.parent[i];
				BoneSnapshot is = bones.get(b.bones[i]);
				if (on < 0 && s.lift != 0.0F) {
					is.setTranslation(is.getTranslateX() - v.x, is.getTranslateY() + v.y, is.getTranslateZ() + v.z);
				}
				if (Math.abs(s.turn[i].w) < 0.9999999F && !lost[i]) {
					// its turn is about the world's axes: as what it hangs on has them, which is turned as well
					GeoBone bone = b.bones[i];
					to.rotationZYX(bone.baseRotZ() + is.getRotZ(), bone.baseRotY() + is.getRotY(), bone.baseRotX() + is.getRotX());
					q.set(faces[i]);
					if (on >= 0) {
						q.premul(s.whole[on]);
					}
					to.premul(q).premul(s.turn[i]).premul(q.conjugate());
					to.getEulerAnglesZYX(angles);
					is.setRotation(angles.x - bone.baseRotX(), angles.y - bone.baseRotY(), angles.z - bone.baseRotZ());
				}
			}
		}

		/** Bone {@code i} turns no faster than it can be followed, from how it was last drawn: limp ({@link #LIMP}), and getting up, when it gathers way ({@link #PACE}). */
		private void pace(int i, GeoBone bone, BoneSnapshot is) {
			to.rotationZYX(bone.baseRotZ() + is.getRotZ(), bone.baseRotY() + is.getRotY(), bone.baseRotX() + is.getRotX());
			if (!to.isFinite()) {
				return;
			}
			if (fresh) {
				pace[i] = 0.0F;
				drawn[i].set(to);
				return;
			}
			float off = apart(to, drawn[i]), turns = rises && ends > 0.0F ? Math.min(PACE, pace[i] + GATHERS * passed) * passed / ends : rises || hovers ? Float.MAX_VALUE : LIMP * passed;
			if (off > turns) {
				drawn[i].slerp(to, turns / off);
				to.set(drawn[i]);
				to.getEulerAnglesZYX(angles);
				is.setRotation(angles.x - bone.baseRotX(), angles.y - bone.baseRotY(), angles.z - bone.baseRotZ());
				off = turns;
			} else {
				drawn[i].set(to);
			}
			if (passed > 0.0F) {
				pace[i] = Math.min(PACE, off / passed);
			}
		}

		private static float apart(Quaternionf a, Quaternionf b) {
			return 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(a.dot(b))));
		}

		private final Vector3f angles = new Vector3f();
	}

	private GeoGround() {
	}

	/** Once a mob's render state is filled in, its ragdoll and its rise with it: whether this is one to lay on the ground. */
	public static void extract(Entity entity, EntityRenderState state) {
		RisePose.Frame rise = state.getData(RisePose.KEY);
		boolean limp = state.getData(LimpMobs.PLACE) != null, dead = !limp && rise == null && entity.level().getEntity(entity.getId()) != entity;
		float hovers = limp || rise != null || dead || !entity.isNoGravity() ? 0.0F : hovers(entity);
		if (!limp && rise == null && !dead && hovers <= 0.0F) {
			if (state.getData(KEY) != null) {
				state.setData(KEY, null);
			}
			return;
		}
		Who who = WHO.computeIfAbsent(entity, e -> new Who());
		float done = limp || dead || hovers > 0.0F ? 0.0F : Mth.clamp((rise.up() - UP_FROM) / (1.0F - UP_FROM), 0.0F, 1.0F);
		who.hovers = hovers > 0.0F;
		who.ends = who.hovers ? hovers : 1.0F - done * done * (3.0F - 2.0F * done);
		who.dead = dead;
		who.rises = !limp && !dead && !who.hovers;
		who.falls = !entity.isNoGravity();
		who.flat = RagdollRig.flat(entity.getBbWidth(), entity.getBbHeight());
		state.setData(KEY, who);
	}

	/** How much one that hovers is to be kept off the ground: 1 close over it, 0 with none near. */
	private static float hovers(Entity entity) {
		int from = Mth.floor(entity.getY() - 1.0E-3);
		for (int y = from; y > from - 1 - (int) HOVERS; y--) {
			UNDER.set(entity.getBlockX(), y, entity.getBlockZ());
			if (!entity.level().getBlockState(UNDER).getCollisionShape(entity.level(), UNDER).isEmpty()) {
				return Mth.clamp(HOVERS - (float) (entity.getY() - y - 1.0), 0.0F, 1.0F);
			}
		}
		return 0.0F;
	}

	/** With the body placed and after all else that poses its bones: to lay it on the ground. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void apply(RenderPassInfo<?> info) {
		Who who = (Object) info.renderState() instanceof EntityRenderState state ? state.getData(KEY) : null;
		ClientLevel level = Minecraft.getInstance().level;
		if (who == null || level == null || !info.willRender() || info.cameraState() == null || info.model().isMissingno()
			|| who.dead && ((EntityRenderState) (Object) info.renderState()).getData(RagdollPose.KEY) == null) {
			return;
		}
		Kept<?> kept = who.kept;
		if (kept == null || kept.model != info.model()) {
			who.kept = kept = new Kept<>(info.model());
			kept.age = who.dead ? COMES : 0.0F;
		}
		Vector3f middle = info.poseStack().last().pose().transformPosition(kept.v.set(0.0F, kept.body.middle, 0.0F));
		float far = Mth.clamp((FAR - middle.length() - (who.hovers ? NEARER : 0.0F)) / (FAR - FAR_FROM), 0.0F, 1.0F);
		if (far <= 0.0F || kept.body.points.length == 0) {
			return;
		}
		Vec3 eye = kept.eye = info.cameraState().pos;
		kept.look(level, eye.x + middle.x, eye.y + middle.y, eye.z + middle.z, (float) Math.cbrt(Math.abs(info.poseStack().last().pose().determinant3x3())));
		float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double now = level.getGameTime() + (double) partial, passed = now - kept.last;
		kept.last = now;
		if (!(Math.abs(passed) <= AWAY)) {
			// (a body just knocked down has come in from nothing; one that was out of sight lies as it does)
			kept.fresh = true;
			passed = 0.0;
		}
		kept.passed = (float) Math.max(0.0, passed);
		kept.age += kept.passed;
		kept.fall = kept.passed > 0.0F ? (float) Math.max(0.0, kept.wasY - eye.y - middle.y) : 0.0F;
		kept.wasY = eye.y + middle.y;
		kept.share = kept.found ? far * who.ends * Math.min(1.0F, kept.age / COMES) : 0.0F;
		kept.lies = who.falls;
		kept.flat = who.flat;
		kept.hovers = who.hovers;
		kept.rises = who.rises;
		kept.ends = who.ends;
		info.addBoneUpdater((Kept) kept);
	}
}
