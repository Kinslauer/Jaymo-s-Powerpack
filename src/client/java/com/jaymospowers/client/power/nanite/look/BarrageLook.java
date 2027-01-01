package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.form.PunchRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The nanite barrage as everyone sees it (Andy 2026-12-10, pick b7): many blurred amethyst fists and the streaks of the arms
 * behind them pounding out ahead, a shockwave ring where the last blow goes off; both arms of the body jabbing away in turn
 * ({@link #pose}). Also the long punch of nanite folk who aren't players, whose bodies aren't drawn as nanite cubes: a strand
 * of glowing cubes from the shoulder with a fist at its end (a player's is their own arm of cubes, GrappleLook).
 */
public final class BarrageLook {
	private BarrageLook() {
	}

	/** Fists in the air at once, how long each takes to fly out (ticks), how far they go (blocks), the cubes' size (half, blocks). */
	static final int FISTS = 12;
	static final float FLIGHT = 3.0F, FAR = 3.2F, FIST = 0.085F, BEAD = 0.045F, BEAD_EVERY = 0.2F;
	/** How long the last blow's ring spreads (ticks), and how far (blocks). */
	static final float RING_TICKS = 10.0F, RING_FAR = 2.2F;
	/** Barrages farther off than this aren't drawn (blocks). */
	static final double SEEN = 64.0;

	/** Both arms jabbing out ahead in turn, fast (a barrage's {@code clock}: ticks). */
	public static void pose(final HumanoidModel<?> model, final HumanoidRenderState state, final float clock) {
		final float pitch = state.xRot * Mth.DEG_TO_RAD;
		final float right = (float) Math.abs(Math.sin(clock * 2.1F));
		final float left = (float) Math.abs(Math.cos(clock * 2.1F));
		model.rightArm.xRot = -Mth.HALF_PI + pitch - 0.25F * (1.0F - right);
		model.rightArm.yRot = model.head.yRot - 0.15F + 0.1F * right;
		model.rightArm.zRot = 0.0F;
		model.leftArm.xRot = -Mth.HALF_PI + pitch - 0.25F * (1.0F - left);
		model.leftArm.yRot = model.head.yRot + 0.15F - 0.1F * left;
		model.leftArm.zRot = 0.0F;
	}

	/** Every barrage in sight, the rings of their last blows, and nanite folk's long punches. */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 camera = minecraft.gameRenderer.mainCamera().position();
		final long now = minecraft.level.getGameTime();
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity body) || entity.distanceToSqr(camera) > SEEN * SEEN || entity.isInvisible()) {
				continue;
			}
			final PunchRules.Rush rush = PunchRules.rush(body);
			final boolean pounding = rush != null && now >= rush.start() && now < rush.end();
			final boolean ringing = rush != null && rush.ringAt() >= 0L && now - rush.ringAt() < RING_TICKS;
			final PunchRules.Punch punch = body instanceof Player ? null : PunchRules.punching(body, partial);
			if (!pounding && !ringing && punch == null) {
				continue;
			}
			final PoseStack poseStack = context.poseStack();
			poseStack.pushPose();
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final Matrix4f m = pose.pose();
				if (pounding) {
					fists(m, buffer, body, camera, now, partial, false);
				}
				if (ringing) {
					final float age = (now - rush.ringAt() + partial) / RING_TICKS;
					final Vec3 n = body.getViewVector(partial);
					final Vector3f c = m.transformPosition((float) (rush.ring().x - camera.x), (float) (rush.ring().y - camera.y), (float) (rush.ring().z - camera.z), new Vector3f());
					final Vector3f nn = m.transformDirection((float) n.x, (float) n.y, (float) n.z, new Vector3f()).normalize();
					Glow.ring(buffer, c.x, c.y, c.z, nn.x, nn.y, nn.z, 0.2F + RING_FAR * age, 0.25F * (1.0F - age) + 0.05F,
						Glow.color(0.9F * (1.0F - age), 0.7F), 32);
				}
			});
			if (pounding || punch != null) {
				// the cubes themselves in plain see-through amethyst: light added over a bright floor would turn them white
				context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, buffer) -> {
					if (pounding) {
						fists(pose.pose(), buffer, body, camera, now, partial, true);
					}
					if (punch != null) {
						strand(pose.pose(), buffer, body, punch, camera, now, partial);
					}
				});
			}
			poseStack.popPose();
		}
	}

	/** The flurry: fists flying out along the aim from about the shoulders ({@code solid}), each with its arm's streak of light behind it (not). */
	private static void fists(final Matrix4f m, final com.mojang.blaze3d.vertex.VertexConsumer buffer, final LivingEntity body, final Vec3 camera,
		final long now, final float partial, final boolean solid) {
		final Vec3 look = body.getViewVector(partial);
		Vec3 side = look.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		final Vec3 up = side.cross(look).normalize();
		final Vec3 eye = body.getEyePosition(partial).subtract(camera);
		final float clock = now + partial;
		for (int k = 0; k < FISTS; k++) {
			final float t = Mth.frac(clock / FLIGHT + k / (float) FISTS);
			// each fist's own line out (from its shoulder, spread a little), fixed for its flight
			final int flight = Mth.floor(clock / FLIGHT + k / (float) FISTS);
			final long seed = flight * 341873128712L + k * 132897987541L + body.getId();
			final double across = ((seed >>> 7) % 1000) / 1000.0 - 0.5;
			final double high = ((seed >>> 17) % 1000) / 1000.0 - 0.5;
			final double shoulder = k % 2 == 0 ? 0.32 : -0.32;
			final Vec3 from = eye.add(side.scale(shoulder)).add(up.scale(-0.3));
			final Vec3 aim = eye.add(look.scale(FAR)).add(side.scale(across * 1.1)).add(up.scale(high * 0.9));
			final Vec3 fist = from.add(aim.subtract(from).scale(0.15 + 0.85 * t));
			final Vec3 tail = from.add(aim.subtract(from).scale(Math.max(0.0, 0.15 + 0.85 * t - 0.55)));
			final float fade = 1.0F - t * 0.6F;
			final Vector3f f = m.transformPosition((float) fist.x, (float) fist.y, (float) fist.z, new Vector3f());
			final Vector3f b = m.transformPosition((float) tail.x, (float) tail.y, (float) tail.z, new Vector3f());
			if (solid) {
				Glow.box(buffer, f.x, f.y, f.z, axes(m, side, up, look, FIST), Glow.color(0.85F * fade, 0.15F));
			} else {
				Glow.streak(buffer, f.x, f.y, f.z, b.x, b.y, b.z, 0.12F, Glow.color(0.45F * fade, 0.3F), Glow.clear(Glow.color(0.2F, 0.2F)));
			}
		}
	}

	/** A nanite body's long punch: beads of glowing cubes along the arm from its shoulder, the fist at the end. */
	private static void strand(final Matrix4f m, final com.mojang.blaze3d.vertex.VertexConsumer buffer, final LivingEntity body,
		final PunchRules.Punch punch, final Vec3 camera, final long now, final float partial) {
		final float out = PunchRules.out(punch, now, partial);
		final Vec3 look = punch.end().subtract(body.getEyePosition(partial));
		final double length = look.length();
		if (out <= 0.0F || length < 1.0E-3) {
			return;
		}
		final Vec3 dir = look.scale(1.0 / length);
		Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		final Vec3 up = side.cross(dir).normalize();
		final Vec3 from = body.getEyePosition(partial).add(side.scale(0.33)).add(up.scale(-0.35)).subtract(camera);
		final Vec3 to = punch.end().subtract(camera);
		final Vec3 hand = from.add(to.subtract(from).scale(out));
		final double span = hand.distanceTo(from);
		for (double d = 0.0; d < span; d += BEAD_EVERY) {
			final Vec3 p = from.add(hand.subtract(from).scale(d / span));
			final Vector3f v = m.transformPosition((float) p.x, (float) p.y, (float) p.z, new Vector3f());
			Glow.box(buffer, v.x, v.y, v.z, axes(m, side, up, dir, BEAD), Glow.color(0.7F, 0.1F));
		}
		final Vector3f f = m.transformPosition((float) hand.x, (float) hand.y, (float) hand.z, new Vector3f());
		Glow.box(buffer, f.x, f.y, f.z, axes(m, side, up, dir, FIST * 1.3F), Glow.color(0.9F, 0.2F));
	}

	/** A cube's half-axes, lined up with the punch, in the drawing's space. */
	private static float[] axes(final Matrix4f m, final Vec3 side, final Vec3 up, final Vec3 ahead, final float half) {
		final Vector3f a = m.transformDirection((float) side.x * half, (float) side.y * half, (float) side.z * half, new Vector3f());
		final Vector3f b = m.transformDirection((float) up.x * half, (float) up.y * half, (float) up.z * half, new Vector3f());
		final Vector3f c = m.transformDirection((float) ahead.x * half, (float) ahead.y * half, (float) ahead.z * half, new Vector3f());
		return new float[] {a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z};
	}
}
