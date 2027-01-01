package com.jaymospowers.client.finisher;

import com.jaymospowers.client.EmfCompat;
import com.jaymospowers.client.KneelLegs;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.PosedCopy;
import com.jaymospowers.core.finisher.ExecutionLock;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.scene.AmbushScenes;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.web.WebHanging;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Two bodies acting one move out together ({@link Scene}): whoever does it and whoever it's done to are both drawn where the
 * scene has them on its {@link Stage}, whatever spot they really stand on, each eased into it from where they were and out
 * of it again. Nothing is sent for it but the stage and the move; both are drawn off the same clock, so they can't drift
 * apart. With nobody in a scene, a body drawn costs one look at an empty list.
 */
public final class ScenePose {
	/** Game ticks eased in from how they stood or lay, and back out to it at the end; how long a foe brought down is held. The second of two has further to come. */
	static final float IN = 4.5F, MATE_IN = 9.0F, OUT = 4.0F, HELD = 3.0F, LET_GO = 5.0F;
	/** How fast your own body keeps up with where you're drawn (blocks a tick), so the view goes with it. */
	static final double DRIFT = 0.6, CLIMB = 1.2;
	/** The hand, down the arm from the shoulder (pixels). */
	static final float HAND = 10.0F;

	/** A scene going on near by, as of this tick. */
	private record Playing(int executor, int foe, Stage stage, Scene scene) {
		/** Whoever's with the executor, or -1. */
		int mate() {
			return this.stage.mate();
		}

		boolean has(int id) {
			return this.executor == id || this.foe == id || id >= 0 && mate() == id;
		}

		Scene.Actor actor(int id) {
			return id == this.executor ? this.scene.me : id == this.foe ? this.scene.foe : this.scene.mate;
		}

		/** The way a body faces before its own turns: the foe back at the others. */
		float facing(int id) {
			return this.stage.yaw() + (id == this.foe ? 180.0F : 0.0F);
		}
	}

	/** This frame's share of a scene: where its feet would be (from where it really is, blocks), how it's turned, and its limbs. */
	record Act(float[] key, float x, float y, float z, float yaw, float weight, float pivot, boolean wild) {
		Act(float[] key, float x, float y, float z, float yaw, float weight) {
			this(key, x, y, z, yaw, weight, Scene.MIDDLE, false);
		}
	}

	/** A scene shown on the Executions page: set only round one of its two figures' draws. */
	public record Demo(Scene scene, float time, boolean foe) {
		static final int ID = -61_283;
		/** The page's stage faces across the page, its middle this far ahead of the mark. */
		static final float YAW = 62.0F, AHEAD = 1.25F;
		public static @Nullable Demo shown;
	}

	/** How someone stuck flat to a wall is: the last of {@link AmbushScenes}' haul, its feet at their own. */
	private static final float[] FLAT = flat();

	private static float[] flat() {
		Scene scene = AmbushScenes.of("A_STICK");
		float[] key = scene.foe.sample(scene.length, new float[Scene.CHANNELS]);
		key[Scene.UP] = 0.0F;
		return key;
	}

	public static final RenderStateDataKey<Act> KEY = RenderStateDataKey.create(() -> "jaymospowers:scene");

	private static List<Playing> playing = List.of();
	/** Foes a scene has just brought down (ids), till this game time: laid out already, so nobody is drawn falling over again. */
	private static final Map<Integer, Long> LAID = new HashMap<>();
	private static final int LAID_TICKS = 14;

	private ScenePose() {
	}

	public static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(ScenePose::tick);
	}

	/** Who's in a scene, looked up once a tick; and your own body carried along under where you're drawn. */
	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			playing = List.of();
			LAID.clear();
			return;
		}
		long now = minecraft.level.getGameTime();
		if (!LAID.isEmpty()) {
			LAID.values().removeIf(until -> until < now);
		}
		List<Playing> found = null;
		for (Player player : minecraft.level.players()) {
			// (or whoever has hold of them: no mob does one of these but to a player)
			Integer holder = player.getAttached(ExecutionLock.HELD);
			Entity by = holder != null && minecraft.level.getEntity(holder) instanceof Mob mob ? mob : player;
			Stage stage = Stage.of(by);
			Finishers.Finish finish = stage == null ? null : Finishers.of(by);
			Scene scene = finish == null ? null : Stage.scene(finish.type());
			if (scene != null) {
				if (found == null) {
					found = new ArrayList<>();
				}
				found.add(new Playing(by.getId(), finish.target(), stage, scene));
				LAID.put(finish.target(), now + LAID_TICKS);
			}
		}
		for (Playing p : playing) {
			// (a mob's, its player dead and let go of: it still has the end of it to play)
			if (minecraft.level.getEntity(p.executor()) instanceof Mob mob && Stage.of(mob) != null && Finishers.of(mob) != null) {
				if (found == null) {
					found = new ArrayList<>();
				}
				if (found.stream().noneMatch(q -> q.executor() == mob.getId())) {
					found.add(p);
				}
			}
		}
		playing = found == null ? List.of() : found;
		LocalPlayer self = minecraft.player;
		Playing own = self == null ? null : of(self.getId());
		if (own == null || own.foe() == self.getId()) {
			return;
		}
		Finishers.Finish finish = Finishers.of(self);
		if (finish == null) {
			return;
		}
		Vec3 to = own.stage().spot(own.stage().key(own.actor(self.getId()), finish.at(minecraft.level.getGameTime(), 1.0F)));
		double dx = to.x - self.getX(), dz = to.z - self.getZ(), off = Math.sqrt(dx * dx + dz * dz), step = Math.min(DRIFT, off);
		// (rooted, so this is all that moves them)
		self.setSprinting(false);
		// (one that goes from a perch to the floor, or off a ceiling and back, takes them up and down with it too)
		double up = (finish.type().ambush() || finish.type().wild()) && own.stage().air() > 0.0F ? Mth.clamp(to.y - self.getY(), -CLIMB, CLIMB) : self.getDeltaMovement().y;
		self.setDeltaMovement(off < 1.0E-3 ? 0.0 : dx / off * step, up, off < 1.0E-3 ? 0.0 : dz / off * step);
	}

	private static @Nullable Playing of(int id) {
		for (Playing p : playing) {
			if (p.has(id)) {
				return p;
			}
		}
		return null;
	}

	/** Calls {@code each} for every mob that's doing one of these to somebody near by. */
	public static void mobs(java.util.function.Consumer<Mob> each) {
		for (Playing p : playing) {
			if (Minecraft.getInstance().level != null && Minecraft.getInstance().level.getEntity(p.executor()) instanceof Mob mob) {
				each.accept(mob);
			}
		}
	}

	/** Whether {@code entity} is being drawn by a scene, and its pose now: {ahead..}, or null. */
	private static float @Nullable [] key(Entity entity, Playing p, float partialTicks) {
		Entity executor = entity.getId() == p.executor() ? entity : entity.level().getEntity(p.executor());
		Finishers.Finish finish = executor == null ? null : Finishers.of(executor);
		if (finish == null) {
			return null;
		}
		float t = finish.at(entity.level().getGameTime(), partialTicks);
		return t < 0.0F || t >= p.scene().length ? null : p.stage().key(p.actor(entity.getId()), t);
	}

	/** How much of the scene is on {@code entity} at {@code t} (the move's own ticks; {@code pace} of them a game tick). */
	private static float weight(Entity entity, Playing p, float t, float pace) {
		float in = PoseBlend.smooth(Mth.clamp(t / ((entity.getId() == p.mate() ? MATE_IN : IN) * pace), 0.0F, 1.0F));
		if (entity.getId() != p.foe()) {
			return in * PoseBlend.smooth(Mth.clamp((p.scene().length - t) / (OUT * pace), 0.0F, 1.0F));
		}
		if (KitchenCompat.limpMob(entity)) {
			// (gone limp: the body is its own again, lying where the scene put it)
			return 0.0F;
		}
		if (!entity.isAlive()) {
			// (dead, and its corpse not here yet: it lies as it landed till then, not stood up to topple over)
			return in;
		}
		if (p.scene().held) {
			// (stuck up there, and drawn so from here on: FLAT)
			return in;
		}
		return in * (1.0F - PoseBlend.smooth(Mth.clamp((t - p.scene().kill - HELD * pace) / (LET_GO * pace), 0.0F, 1.0F)));
	}

	/** Whether a scene has this body, now drawn from {@code state}. */
	public static boolean on(LivingEntityRenderState state) {
		return state.getData(KEY) != null;
	}

	/** Whether {@code entity} is in a scene just now (either side of it). */
	public static boolean in(Entity entity) {
		return !playing.isEmpty() && of(entity.getId()) != null;
	}

	/** Whether a scene is bringing {@code entity} down, or just has: lying the moment it's downed, not falling to it. */
	public static boolean laid(Entity entity) {
		return !LAID.isEmpty() && LAID.containsKey(entity.getId());
	}

	/** The middle of whoever {@code executor}'s scene is done to, as the scene has them ({@code t} its own ticks), or null. */
	static @Nullable Vec3 foeMiddle(Entity executor, float t) {
		Playing p = playing.isEmpty() ? null : of(executor.getId());
		return p == null ? null : p.stage().spot(p.stage().key(p.scene().foe, t)).add(0.0, Scene.MIDDLE, 0.0);
	}

	/** As {@link #foeMiddle}, the one doing it. */
	static @Nullable Vec3 meMiddle(Entity executor, float t) {
		Playing p = playing.isEmpty() ? null : of(executor.getId());
		return p == null ? null : p.stage().spot(p.stage().key(p.actor(executor.getId()), t)).add(0.0, Scene.MIDDLE, 0.0);
	}

	/** Where {@code entity}'s feet would be as the scene has it, or null if it's in none. */
	public static @Nullable Vec3 spot(Entity entity, float partialTicks) {
		Playing p = playing.isEmpty() ? null : of(entity.getId());
		float[] key = p == null ? null : key(entity, p, partialTicks);
		return key == null ? null : p.stage().spot(key);
	}

	/** The middle of {@code entity}'s body as the scene has it, or null if it's in none. */
	public static @Nullable Vec3 middle(Entity entity, float partialTicks) {
		Vec3 spot = spot(entity, partialTicks);
		return spot == null ? null : spot.add(0.0, Scene.MIDDLE, 0.0);
	}

	/** The stage {@code executor}'s scene is on, or null. */
	static @Nullable Stage stage(Entity executor) {
		Playing p = playing.isEmpty() ? null : of(executor.getId());
		return p == null ? null : p.stage();
	}

	/** From the renderer's extractRenderState, after everything else has had its say. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Act act = null;
		Demo demo = Demo.shown;
		if (demo != null) {
			float[] key = (demo.foe() ? demo.scene().foe : demo.scene().me).sample(demo.time(), new float[Scene.CHANNELS]);
			float[] at = Scene.place(key, 1.2F, 1.5F, 0.0F, 0.0F);
			double r = Math.toRadians(Demo.YAW), ahead = at[0] - Demo.AHEAD;
			act = new Act(key, (float) (-Math.sin(r) * ahead - Math.cos(r) * at[2]), at[1], (float) (Math.cos(r) * ahead - Math.sin(r) * at[2]),
				Demo.YAW + at[3] + (demo.foe() ? 180.0F : 0.0F), 1.0F);
		} else if (!playing.isEmpty()) {
			Playing p = of(entity.getId());
			float[] key = p == null ? null : key(entity, p, partialTicks);
			if (key != null) {
				Finishers.Finish finish = Finishers.of(entity.getId() == p.executor() ? entity : entity.level().getEntity(p.executor()));
				float weight = weight(entity, p, finish.at(entity.level().getGameTime(), partialTicks), finish.pace());
				if (weight > 0.0F) {
					Vec3 at = p.stage().spot(key);
					boolean wild = p.scene().wild() && entity.getId() == p.foe();
					act = new Act(key, (float) (at.x - state.x), (float) (at.y - state.y), (float) (at.z - state.z),
						p.facing(entity.getId()) + key[Scene.ORBIT], weight, wild ? p.scene().pivot < 0.0F ? entity.getBbHeight() * 0.5F / entity.getScale() : p.scene().pivot : Scene.MIDDLE, wild);
				}
			}
		}
		Float out = act == null && demo == null ? entity.getAttached(WebHanging.FLAT) : null;
		if (out != null) {
			// stuck flat to a wall: as the scene that puts them there leaves them
			act = new Act(FLAT, (float) (Math.sin(Math.toRadians(out)) * Stage.OFF_WALL), 0.0F, (float) (-Math.cos(Math.toRadians(out)) * Stage.OFF_WALL), out + 180.0F, 1.0F);
		}
		state.setData(KEY, act);
		if (act == null) {
			return;
		}
		if (act.wild()) {
			// (its legs, its wings and its temper are its own)
			return;
		}
		state.walkAnimationSpeed = 0.0F;
		if (state instanceof ArmedEntityRenderState armed) {
			armed.rightArmPose = HumanoidModel.ArmPose.EMPTY;
			armed.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		}
		if (state instanceof HumanoidRenderState humanoid) {
			humanoid.isUsingItem = false;
			humanoid.ticksUsingItem = 0.0F;
			humanoid.isCrouching = false;
		}
		if (state instanceof IllagerRenderState illager) {
			illager.armPose = AbstractIllager.IllagerArmPose.NEUTRAL;
			illager.isAggressive = false;
		}
	}

	/** The body's place and turn in the scene, from its renderer's own origin (its feet, in its own scale). */
	private static Matrix4f placed(Act act, float scale) {
		float[] k = act.key();
		// (lying, a bigger body's middle is as much further off the floor)
		float up = (act.y() + (act.wild() ? 0.0F : Math.min(0.0F, k[Scene.UP]) * (scale - 1.0F))) / scale;
		return new Matrix4f().translate(act.x() / scale, up + act.pivot(), act.z() / scale)
			.rotateY((180.0F - act.yaw() - k[Scene.TURN]) * Mth.DEG_TO_RAD)
			.rotateX(-k[Scene.FLIP] * Mth.DEG_TO_RAD)
			.rotateZ(-k[Scene.ROLL] * Mth.DEG_TO_RAD)
			.translate(0.0F, -act.pivot(), 0.0F);
	}

	/**
	 * Once the renderer (and every pose of ours and anyone's) has turned the body its own way from {@code before}: put where
	 * the scene has it instead, or as much of the way there as it has eased in.
	 */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, PoseStack.Pose before, float entityScale) {
		Act act = state.getData(KEY);
		if (act == null) {
			return;
		}
		Matrix4f scene = placed(act, Math.max(entityScale, 0.01F));
		if (act.weight() < 1.0F) {
			Matrix4f own = new Matrix4f(before.pose()).invert().mul(poseStack.last().pose());
			Vector3f at = own.getTranslation(new Vector3f()).lerp(scene.getTranslation(new Vector3f()), act.weight());
			Quaternionf turn = own.getUnnormalizedRotation(new Quaternionf()).normalize()
				.slerp(scene.getUnnormalizedRotation(new Quaternionf()).normalize(), act.weight());
			scene = new Matrix4f().translation(at).rotate(turn);
		}
		poseStack.last().set(before);
		poseStack.translate(scene.m30(), scene.m31(), scene.m32());
		poseStack.rotate(scene.getUnnormalizedRotation(new Quaternionf()).normalize());
	}

	/** Last of all the poses: the limbs as the scene has them, each part back on its own joint first. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof LivingEntityRenderState state)) {
			return;
		}
		Act act = state.getData(KEY);
		if (act == null || act.wild() || EmfCompat.foreignRig(model) || model instanceof HumanoidModel<?> copy && PosedCopy.of(copy)) {
			return;
		}
		float w = act.weight();
		ModelPart[] parts = model instanceof HumanoidModel<?> h
			? new ModelPart[] {h.head, h.body, h.rightArm, h.leftArm, h.rightLeg, h.leftLeg} : PoseBlend.parts(model);
		if (parts == null) {
			return;
		}
		for (ModelPart part : parts) {
			PartPose own = part.getInitialPose();
			part.x = Mth.lerp(w, part.x, own.x());
			part.y = Mth.lerp(w, part.y, own.y());
			part.z = Mth.lerp(w, part.z, own.z());
		}
		pose(parts, act.key(), w);
		float[] k = act.key();
		KneelLegs.only(state, k[Scene.RK] * Mth.DEG_TO_RAD, k[Scene.LK] * Mth.DEG_TO_RAD, w);
		if (model instanceof HumanoidModel<?> h) {
			PoseBlend.bend(h, k[Scene.BEND] * Mth.DEG_TO_RAD * w, k[Scene.TWIST] * Mth.DEG_TO_RAD * w, 0.0F, 0.0F, 0.0F);
		}
	}

	/** {head, body, right arm, left arm, right leg, left leg} turned {@code w} of the way to the scene's {@code k}. */
	private static void pose(ModelPart[] parts, float[] k, float w) {
		turn(parts[0], k[Scene.HEAD], 0.0F, 0.0F, w);
		turn(parts[1], 0.0F, 0.0F, 0.0F, w);
		turn(parts[2], k[Scene.RAX], -k[Scene.RAI], k[Scene.RAO], w);
		turn(parts[3], k[Scene.LAX], k[Scene.LAI], -k[Scene.LAO], w);
		turn(parts[4], k[Scene.RLX], 0.0F, k[Scene.RLO], w);
		turn(parts[5], k[Scene.LLX], 0.0F, -k[Scene.LLO], w);
	}

	private static void turn(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x * Mth.DEG_TO_RAD);
		part.yRot = Mth.lerp(w, part.yRot, y * Mth.DEG_TO_RAD);
		part.zRot = Mth.lerp(w, part.zRot, z * Mth.DEG_TO_RAD);
	}

	/** A GeckoLib body built like a person: its bones turned the same way (they have no knees or hips to bend). */
	public static void geo(com.geckolib.renderer.base.RenderPassInfo<?> info) {
		if (!((Object) info.renderState() instanceof LivingEntityRenderState state)) {
			return;
		}
		Act act = state.getData(KEY);
		if (act == null || act.wild()) {
			return;
		}
		com.jaymospowers.client.wounds.DownedPose.geoLimbs(info, parts -> pose(parts, act.key(), act.weight()));
	}

	/** Where {@code player}'s right or left hand is in the scene they're doing, or null if they're doing none. */
	public static @Nullable Vec3 hand(LivingEntity player, boolean right, float partialTicks) {
		Playing p = playing.isEmpty() ? null : of(player.getId());
		float[] k = p == null || p.executor() != player.getId() ? null : key(player, p, partialTicks);
		if (k == null) {
			return null;
		}
		float side = right ? 1.0F : -1.0F;
		// (in the model's own pixels: y down, the right arm at -x)
		Quaternionf arm = new Quaternionf().rotationZYX(side * k[right ? Scene.RAO : Scene.LAO] * Mth.DEG_TO_RAD,
			-side * k[right ? Scene.RAI : Scene.LAI] * Mth.DEG_TO_RAD, k[right ? Scene.RAX : Scene.LAX] * Mth.DEG_TO_RAD);
		return world(player, p, k, arm.transform(new Vector3f(-side, HAND, 0.0F)).add(-5.0F * side, 2.0F, 0.0F));
	}

	/** How far {@code player}'s own scene has gone (its ticks), or -1 if they're doing none. */
	public static float time(LivingEntity player, float partialTicks) {
		Playing p = playing.isEmpty() ? null : of(player.getId());
		Finishers.Finish finish = p == null || p.executor() != player.getId() ? null : Finishers.of(player);
		return finish == null ? -1.0F : finish.at(player.level().getGameTime(), partialTicks);
	}

	/**
	 * A point of {@code entity}'s torso as its scene has it, in the world, or null if it's in none: {@code x} to its left,
	 * {@code y} down from the neck, {@code z} behind it (model pixels).
	 */
	public static @Nullable Vec3 torso(LivingEntity entity, float x, float y, float z, float partialTicks) {
		Playing p = playing.isEmpty() ? null : of(entity.getId());
		float[] k = p == null ? null : key(entity, p, partialTicks);
		return k == null ? null : world(entity, p, k, new Vector3f(x, y, z));
	}

	/** The other way about: where a point in the world is from {@code entity}'s torso as its scene has it (as {@link #torso}), or null. */
	public static @Nullable Vec3 local(LivingEntity entity, Vec3 point, float partialTicks) {
		Playing p = playing.isEmpty() ? null : of(entity.getId());
		float[] k = p == null ? null : key(entity, p, partialTicks);
		if (k == null) {
			return null;
		}
		Vec3 off = point.subtract(p.stage().spot(k)).scale(1.0 / entity.getScale());
		Vector3f at = placed(turned(entity, p, k), entity.getScale()).invert().transformPosition(off.toVector3f());
		at.set(-at.x * 16.0F, (1.501F - at.y) * 16.0F - 12.0F, at.z * 16.0F);
		hips(k).conjugate().transform(at).add(0.0F, 12.0F, 0.0F);
		return new Vec3(at.x, at.y, at.z);
	}

	private static Act turned(Entity entity, Playing p, float[] k) {
		return new Act(k, 0.0F, 0.0F, 0.0F, p.facing(entity.getId()) + k[Scene.ORBIT], 1.0F);
	}

	private static Quaternionf hips(float[] k) {
		return new Quaternionf().rotationZYX(0.0F, k[Scene.TWIST] * Mth.DEG_TO_RAD, k[Scene.BEND] * Mth.DEG_TO_RAD);
	}

	/** A point of the torso (pixels, before the hips bend it) in the world. */
	private static Vec3 world(LivingEntity entity, Playing p, float[] k, Vector3f at) {
		hips(k).transform(at.sub(0.0F, 12.0F, 0.0F)).add(0.0F, 12.0F, 0.0F);
		float scale = entity.getScale();
		Vector3f out = placed(turned(entity, p, k), scale).transformPosition(new Vector3f(-at.x / 16.0F, 1.501F - at.y / 16.0F, at.z / 16.0F)).mul(scale);
		return p.stage().spot(k).add(out.x, out.y, out.z);
	}
}
