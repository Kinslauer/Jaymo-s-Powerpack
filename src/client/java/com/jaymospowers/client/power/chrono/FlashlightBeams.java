package com.jaymospowers.client.power.chrono;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.chrono.future.FutureFlashlights;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A flashlight's beam you can see (Andy, 2026-12-18: the flashlights "dont work how they should"; his pick: a real beam, a
 * visible shaft of light, a bright spot where it lands up to {@link #REACH} blocks off, and the lit cone round it, which
 * is Illuminated's own LambDynamicLights cone). Drawn for everyone holding one switched on (players, the dead, the
 * survivors and troopers, {@code FutureFlashlights}): a faint widening shaft from the hand along the look, fading out
 * toward where it lands, and a soft pool of light on the block it hits.
 * <p>
 * From the hand that holds it; a flashlight in the off hand under a gun in the main hand rides the gun, so the shaft
 * starts at the muzzle side and goes where the gun points (his pick: it "shines where the gun points"). In first person
 * the shaft starts just below and to the side of the eye. At most {@link #MOST} beams within {@link #SEEN} blocks; on
 * low-end mode only the pool is drawn.
 * <p>
 * Per frame: one block ray per beam ({@link #REACH} blocks) and two small triangle fans; nothing per tick.
 */
public final class FlashlightBeams {
	/** How far the light reaches (blocks); beams are drawn within this of the camera, this many at most. */
	static final double REACH = 30.0, SEEN = 64.0;
	static final int MOST = 16;
	/** The shaft: its width at the lens and its spread (radius gained per block), sides, and its brightest alpha. */
	static final double LENS = 0.06, SPREAD = 0.17;
	static final int SIDES = 12, SHAFT_ALPHA = 0x2C;
	/** The pool where it lands: its radius per block of reach (the shaft's end) and its brightest alpha. */
	static final double POOL = 1.15;
	static final int POOL_ALPHA = 0x5A;
	/** A warm white. */
	static final int COLOUR = 0xFFF4DC;
	/** Where the lens sits off the eye: down, to the side, forward (blocks); first person the same, nearer. */
	static final double DOWN = 0.5, SIDE = 0.32, FORWARD = 0.45, FP_DOWN = 0.22, FP_SIDE = 0.28, FP_FORWARD = 0.35;

	private static final Identifier ON = Identifier.fromNamespaceAndPath("illuminated", "on");

	private FlashlightBeams() {
	}

	public static void init() {
		if (!FutureFlashlights.LOADED) {
			return;
		}
		LevelRenderEvents.COLLECT_SUBMITS.register(FlashlightBeams::render);
	}

	@SuppressWarnings("unchecked")
	private static boolean lit(ItemStack stack) {
		if (!FutureFlashlights.is(stack)) {
			return false;
		}
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(ON);
		return type != null && Boolean.TRUE.equals(stack.get((DataComponentType<Boolean>) type));
	}

	private static boolean gun(ItemStack stack) {
		return !stack.isEmpty() && "tacz".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
	}

	private record Beam(Vec3 from, Vec3 to, Vec3 normal, boolean landed) {
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		List<Beam> beams = new ArrayList<>();
		for (Entity e : minecraft.level.entitiesForRendering()) {
			if (beams.size() >= MOST || !(e instanceof LivingEntity who) || !who.isAlive() || e.distanceToSqr(camera) > SEEN * SEEN) {
				continue;
			}
			boolean main = lit(who.getMainHandItem()), off = lit(who.getOffhandItem());
			if (!main && !off) {
				continue;
			}
			// which side the light is on: the hand holding it, or the gun's when it rides under one
			HumanoidArm arm = main || gun(who.getMainHandItem()) ? who.getMainArm() : who.getMainArm().getOpposite();
			double side = arm == HumanoidArm.RIGHT ? 1.0 : -1.0;
			Vec3 look = who.getViewVector(partial);
			Vec3 eye = who.getEyePosition(partial);
			boolean me = who == minecraft.player && firstPerson;
			Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
			right = right.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
			Vec3 from = me
				? camera.add(look.scale(FP_FORWARD)).add(right.scale(FP_SIDE * side)).add(0.0, -FP_DOWN, 0.0)
				: eye.add(look.scale(FORWARD)).add(right.scale(SIDE * side)).add(0.0, -DOWN, 0.0);
			Vec3 end = eye.add(look.scale(REACH));
			BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who));
			boolean landed = hit.getType() != HitResult.Type.MISS;
			Vec3 to = landed ? hit.getLocation() : end;
			Vec3 normal = landed ? Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()) : look.scale(-1.0);
			beams.add(new Beam(from.subtract(camera), to.subtract(camera), normal, landed));
		}
		if (beams.isEmpty()) {
			return;
		}
		boolean low = LowEndMode.on();
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			for (Beam beam : beams) {
				double length = beam.from().distanceTo(beam.to());
				double radius = LENS + SPREAD * length;
				if (!low) {
					shaft(buffer, pose, beam.from(), beam.to(), LENS, radius, length);
				}
				if (beam.landed()) {
					// the pool: brighter the nearer, a little off the surface
					float near = (float)Mth.clamp(1.0 - length / REACH, 0.15, 1.0);
					pool(buffer, pose, beam.to().add(beam.normal().scale(0.02)), beam.normal(), radius * POOL, Math.round(POOL_ALPHA * near));
				}
			}
		});
	}

	/** A cone from {@code a} (radius {@code r0}) to {@code b} (radius {@code r1}), bright at the lens and gone at the end. */
	private static void shaft(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, double r0, double r1, double length) {
		Vec3 dir = b.subtract(a);
		if (dir.lengthSqr() < 1.0E-6) {
			return;
		}
		dir = dir.normalize();
		Vec3 u = (Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
		Vec3 w = dir.cross(u).normalize();
		// fainter for a short beam into a wall, so a light pointed at your feet doesn't wash the screen
		int near = ARGB.color(Math.round(SHAFT_ALPHA * (float)Mth.clamp(length / 6.0, 0.3, 1.0)), COLOUR);
		int far = ARGB.color(0, COLOUR);
		for (int k = 0; k < SIDES; k++) {
			double t0 = k * Mth.TWO_PI / SIDES, t1 = (k + 1) * Mth.TWO_PI / SIDES;
			Vec3 n0 = u.scale(Math.cos(t0)).add(w.scale(Math.sin(t0)));
			Vec3 n1 = u.scale(Math.cos(t1)).add(w.scale(Math.sin(t1)));
			Vec3 a0 = a.add(n0.scale(r0)), a1 = a.add(n1.scale(r0)), b0 = b.add(n0.scale(r1)), b1 = b.add(n1.scale(r1));
			quad(buffer, pose, a0, b0, b1, a1, near, far, far, near);
			quad(buffer, pose, a1, b1, b0, a0, near, far, far, near);
		}
	}

	/** A soft disc of light at {@code at} facing {@code normal}: bright in the middle, gone at the rim. */
	private static void pool(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 normal, double radius, int alpha) {
		Vec3 u = (Math.abs(normal.y) < 0.95 ? normal.cross(new Vec3(0.0, 1.0, 0.0)) : normal.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
		Vec3 w = normal.cross(u).normalize();
		int mid = ARGB.color(alpha, COLOUR), rim = ARGB.color(0, COLOUR);
		for (int k = 0; k < SIDES; k++) {
			double t0 = k * Mth.TWO_PI / SIDES, t1 = (k + 1) * Mth.TWO_PI / SIDES;
			Vec3 e0 = at.add(u.scale(Math.cos(t0) * radius)).add(w.scale(Math.sin(t0) * radius));
			Vec3 e1 = at.add(u.scale(Math.cos(t1) * radius)).add(w.scale(Math.sin(t1) * radius));
			quad(buffer, pose, at, e0, e1, at, mid, rim, rim, mid);
			quad(buffer, pose, at, e1, e0, at, mid, rim, rim, mid);
		}
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd) {
		buffer.addVertex(pose, (float)a.x, (float)a.y, (float)a.z).setColor(ca);
		buffer.addVertex(pose, (float)b.x, (float)b.y, (float)b.z).setColor(cb);
		buffer.addVertex(pose, (float)c.x, (float)c.y, (float)c.z).setColor(cc);
		buffer.addVertex(pose, (float)d.x, (float)d.y, (float)d.z).setColor(cd);
	}
}
