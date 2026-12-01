package com.jaymospowers.client.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.halcyon.Halcyon;
import com.jaymospowers.aether.halcyon.HalcyonBody;
import com.jaymospowers.aether.halcyon.HalcyonNet;
import com.jaymospowers.aether.halcyon.Malgrin;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws Halcyon (body with its swim wave, fins, flukes, the saddle once she's free), Malgrin rooted on her back, and the
 * strike rings Malgrin telegraphs. Everything is CPU quads from {@link VoxelMesh} through the plain entity cutout
 * pipeline, so shader packs treat her like any other mob. Malgrin is drawn here, in the whale's frame, so the two never
 * drift apart; Malgrin's own renderer draws nothing.
 */
public final class HalcyonRenderer extends EntityRenderer<Halcyon, HalcyonRenderer.State> {
	static final Identifier ATLAS = JaymosPowers.id("textures/entity/halcyon/voxel_atlas.png");
	private static final RenderType TYPE = RenderTypes.entityCutout(ATLAS);
	/** The swim wave's strength. */
	private static final float SWIM = 0.9F;
	/** The fins: how far they swing out from hanging straight down (radians; 1.57 is level), and how far back they sweep. */
	private static final float FIN_OUT = 1.25F, FIN_SWEEP = 0.45F;
	/** The tentacles' roots on Malgrin's body: x, y, z, side. */
	private static final float[][] ARM_ROOTS = {{2.6F, 2.4F, -0.2F, 1.0F}, {-2.6F, 2.4F, -0.2F, -1.0F}, {1.9F, 1.4F, -1.2F, 1.0F}, {-1.9F, 1.4F, -1.2F, -1.0F}};

	/** Rings waiting to be drawn, from {@link HalcyonNet.Telegraph}. */
	static final List<Ring> RINGS = new ArrayList<>();
	private static VoxelMesh unitRing;
	private static boolean built;

	public HalcyonRenderer(Context ctx) {
		super(ctx);
		this.shadowRadius = 0.0F;
	}

	static void ensureBuilt() {
		if (!built) {
			built = true;
			HalcyonModel.build();
			MalgrinModel.build();
			unitRing = VoxelMesh.build((x, y, z) -> {
				if (y != 0) {
					return 0;
				}
				float d = (float) Math.sqrt((x + 0.5F) * (x + 0.5F) + (z + 0.5F) * (z + 0.5F)) / 40.0F;
				return d <= 1.0F && d > 0.88F ? 28 : 0;
			}, -41, 0, -41, 41, 1, 41, 0.025F, 0.0F, 0.0F, 0.0F);
		}
	}

	static void onTelegraph(HalcyonNet.Telegraph t) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null) {
			long now = level.getGameTime();
			RINGS.add(new Ring(t.whale(), t.lx(), t.ly(), t.lz(), t.radius(), now, now + t.ticks()));
		}
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Halcyon whale, float partial) {
		// she's 100 blocks long and her fins reach out past her sides; Malgrin stands on her back
		return super.getBoundingBoxForCulling(whale, partial).inflate(HalcyonBody.HALF + 6.0, 22.0 * HalcyonBody.SCALE, HalcyonBody.HALF + 6.0);
	}

	@Override
	public void extractRenderState(Halcyon w, State s, float partial) {
		super.extractRenderState(w, s, partial);
		ensureBuilt();
		s.time = (w.level().getGameTime() + partial) / 20.0F;
		s.yaw = Mth.rotLerp(partial, w.yRotO, w.getYRot());
		s.pitch = Mth.lerp(partial, w.xRotO, w.getXRot());
		s.roll = Mth.lerp(partial, w.clientRollO, w.clientRoll);
		s.corruption = w.corruption();
		s.malgrin = null;
		for (Malgrin m : w.level().getEntitiesOfClass(Malgrin.class, w.getBoundingBox().inflate(40.0))) {
			if (m.whale() == w && m.isAlive()) {
				MalgrinState ms = new MalgrinState();
				ms.relYaw = Mth.rotLerp(partial, m.yRotO, m.getYRot()) - s.yaw;
				ms.phase = m.phase();
				ms.stateTicks = m.stateTicks() + partial;
				ms.hurtFlash = m.hurtFlash();
				ms.attack = m.attack();
				ms.attackTicks = m.attackTicks() + partial;
				ms.bigEyeOpen = m.bigEyeOpen();
				for (int i = 0; i < 8; i++) {
					ms.eyes[i] = m.eyeAlive(i);
				}
				s.malgrin = ms;
				break;
			}
		}
		s.rings.clear();
		long now = w.level().getGameTime();
		for (Iterator<Ring> it = RINGS.iterator(); it.hasNext(); ) {
			Ring r = it.next();
			if (now > r.end) {
				it.remove();
			} else if (r.whale == w.getId()) {
				float progress = Mth.clamp((now - r.start + partial) / (float) (r.end - r.start), 0.0F, 1.0F);
				s.rings.add(new float[]{r.lx, r.ly, r.lz, r.radius, progress});
			}
		}
	}

	@Override
	public void submit(State s, PoseStack ps, SubmitNodeCollector collector, CameraRenderState camera) {
		ps.pushPose();
		double r = Math.toRadians(s.yaw);
		float fx = (float) -Math.sin(r);
		float fz = (float) Math.cos(r);
		// model +x along her (nose forward), +z across her; then pitch nose up/down and roll
		ps.mulPose(new Matrix4f(fx, 0.0F, fz, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, -fz, 0.0F, fx, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F));
		ps.mulPose(new Matrix4f().rotateZ((float) Math.toRadians(-s.pitch)).rotateX((float) Math.toRadians(s.roll)));
		final State st = s;
		collector.submitCustomGeometry(ps, TYPE, (pose, vc) -> drawWhale(st, pose, vc));
		ps.popPose();
		super.submit(s, ps, collector, camera);
	}

	private static void drawWhale(State s, PoseStack.Pose root, com.mojang.blaze3d.vertex.VertexConsumer vc) {
		float t = s.time;
		VoxelMesh.Look look = new VoxelMesh.Look();
		look.corruption = s.corruption;
		look.lights = Mth.lerp(s.corruption, 1.0F, 0.35F);
		look.light = s.lightCoords;
		PoseStack ps = new PoseStack();
		ps.last().set(root);

		final float k0 = HalcyonBody.SCALE;
		HalcyonModel.body.draw(ps.last(), vc, look, (x, y, z) -> wave(x, t));
		// the fins are built hanging down (-y); swung out to her sides, a little below level, and swept back. Each side
		// turns the other way, so the left one goes out to +z and the right one to -z (the old turn tucked both under her)
		float flap = Mth.sin(t * 1.4F + 1.2F) * 0.16F;
		ps.pushPose();
		ps.mulPose(new Matrix4f().translate(12.0F * k0, -3.0F * k0, 6.0F * k0).rotateY(-FIN_SWEEP).rotateX(-(FIN_OUT + flap)));
		HalcyonModel.finLeft.draw(ps.last(), vc, look, null);
		ps.popPose();
		ps.pushPose();
		ps.mulPose(new Matrix4f().translate(12.0F * k0, -3.0F * k0, -6.0F * k0).rotateY(FIN_SWEEP).rotateX(FIN_OUT + flap));
		HalcyonModel.finRight.draw(ps.last(), vc, look, null);
		ps.popPose();
		float tx = -24.5F * k0;
		float disp = wave(tx, t);
		float slope = SWIM * 0.16F * Mth.cos(tx * 0.16F / k0 - t * 1.4F) * 1.6F;
		ps.pushPose();
		ps.mulPose(new Matrix4f().translate(tx, HalcyonBody.centerY(tx) + disp, 0.0F).rotateZ((float) Math.atan(slope) * 1.6F));
		HalcyonModel.flukes.draw(ps.last(), vc, look, null);
		ps.popPose();
		if (s.corruption < 0.5F) {
			float top = HalcyonBody.deckHeight((float) HalcyonBody.SADDLE.x, 0.0F);
			ps.pushPose();
			ps.mulPose(new Matrix4f().translate((float) HalcyonBody.SADDLE.x - 0.5F, top, -0.5F));
			VoxelMesh.Look clean = new VoxelMesh.Look();
			clean.light = s.lightCoords;
			HalcyonModel.saddle.draw(ps.last(), vc, clean, null);
			ps.popPose();
		}
		if (s.malgrin != null) {
			drawMalgrin(s.malgrin, ps, vc, t, s.lightCoords);
		}
		for (float[] ring : s.rings) {
			VoxelMesh.Look glow = new VoxelMesh.Look();
			glow.glow = 0.4F + ring[4];
			ps.pushPose();
			ps.mulPose(new Matrix4f().translate(ring[0], ring[1] + 0.06F, ring[2]).scale(ring[3], 4.0F, ring[3]));
			unitRing.draw(ps.last(), vc, glow, null);
			ps.popPose();
			float inner = Math.max(0.3F, ring[3] * ring[4]);
			ps.pushPose();
			ps.mulPose(new Matrix4f().translate(ring[0], ring[1] + 0.08F, ring[2]).scale(inner, 4.0F, inner));
			unitRing.draw(ps.last(), vc, glow, null);
			ps.popPose();
		}
	}

	/** The swim wave: how far (blocks) her body at x is lifted, rising toward the tail. */
	private static float wave(float x, float t) {
		float k0 = HalcyonBody.SCALE;
		float k = Mth.clamp((x - 8.0F * k0) / (-33.0F * k0), 0.0F, 1.0F);
		float tailWeight = k * k * (3.0F - 2.0F * k);
		return SWIM * Mth.sin(x * 0.16F / k0 - t * 1.4F) * tailWeight * 1.6F * k0;
	}

	private static void drawMalgrin(MalgrinState mg, PoseStack ps, com.mojang.blaze3d.vertex.VertexConsumer vc, float time, int light) {
		float top = HalcyonBody.deckHeight((float) HalcyonBody.PARASITE_ROOT.x, 0.0F);
		double rel = Math.toRadians(mg.relYaw);
		float lx = (float) Math.cos(rel);
		float lz = (float) Math.sin(rel);
		Matrix4f facing = new Matrix4f(lz, 0.0F, -lx, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, lx, 0.0F, lz, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
		int phase = mg.phase;
		float st = mg.stateTicks;
		float rise = phase == 0 ? 0.25F : (phase == 1 ? Mth.clamp(st / 120.0F, 0.25F, 1.0F) : 1.0F);
		float wither = phase == 5 ? Mth.clamp(st / 140.0F, 0.0F, 1.0F) : 0.0F;
		float sway = Mth.sin(time * 0.9F) * 0.05F;
		float scale = (0.4F + 0.6F * rise) * (1.0F - wither * 0.55F);
		float shake = phase == 5 ? Mth.sin(time * 40.0F) * 0.08F * (1.0F - wither) : 0.0F;
		ps.pushPose();
		ps.mulPose(new Matrix4f()
			.translate((float) HalcyonBody.PARASITE_ROOT.x, top - (1.0F - rise) * 6.0F - wither * 3.0F, 0.0F)
			.mul(facing)
			.rotateZ(sway + shake)
			.rotateX(wither * 0.5F)
			.scale(scale));
		VoxelMesh.Look look = new VoxelMesh.Look();
		look.corruption = 1.0F;
		look.light = light;
		look.flash = mg.hurtFlash > 0 ? mg.hurtFlash / 6.0F * 0.8F : 0.0F;
		look.glow = phase == 4 ? 0.5F + 0.3F * Mth.sin(time * 6.0F) : 0.0F;
		MalgrinModel.body.draw(ps.last(), vc, look, null);

		float jawOpen = 0.08F + 0.06F * Mth.sin(time * 2.0F);
		if (mg.attack != 0) {
			jawOpen = 0.35F;
		}
		if (phase == 5) {
			jawOpen = 0.6F + 0.2F * Mth.sin(time * 9.0F);
		}
		ps.pushPose();
		ps.mulPose(new Matrix4f().translate(0.0F, MalgrinModel.JAW_HINGE_Y, MalgrinModel.JAW_HINGE_Z).rotateX(jawOpen));
		MalgrinModel.jaw.draw(ps.last(), vc, look, null);
		ps.popPose();

		for (int i = 0; i < 8; i++) {
			if (mg.eyes[i]) {
				Vec3 e = Malgrin.EYES[i];
				float cycle = (time * 0.33F + i * 0.37F) % 1.0F;
				float blink = cycle > 0.96F ? 0.15F : 1.0F;
				VoxelMesh.Look eye = new VoxelMesh.Look();
				eye.corruption = 1.0F;
				eye.flash = look.flash;
				eye.glow = phase == 2 ? 1.0F + 0.35F * Mth.sin(time * 5.0F + i) : 0.7F;
				ps.pushPose();
				ps.mulPose(new Matrix4f().translate((float) e.x, (float) e.y, (float) e.z - 0.05F).scale(1.0F, blink, 1.0F));
				MalgrinModel.smallEye.draw(ps.last(), vc, eye, null);
				ps.popPose();
			}
		}

		Vec3 be = Malgrin.BIG_EYE;
		boolean open = mg.bigEyeOpen || mg.attack == 2;
		float lid = open ? 1.0F : (phase == 1 ? Mth.clamp((st - 90.0F) / 20.0F, 0.05F, 1.0F) : 0.08F);
		if (phase == 5) {
			lid = Math.max(0.05F, 1.0F - wither);
		}
		VoxelMesh.Look bigEye = new VoxelMesh.Look();
		bigEye.corruption = 1.0F;
		bigEye.flash = look.flash;
		bigEye.glow = open ? 1.0F : 0.0F;
		ps.pushPose();
		ps.mulPose(new Matrix4f().translate((float) be.x, (float) be.y, (float) be.z - 0.35F).scale(1.0F, lid, 1.0F));
		MalgrinModel.bigEye.draw(ps.last(), vc, bigEye, null);
		ps.popPose();

		boolean slam = mg.attack == 1;
		float slamT = slam ? mg.attackTicks / 32.0F : 0.0F;
		for (int a = 0; a < ARM_ROOTS.length; a++) {
			float[] armRoot = ARM_ROOTS[a];
			float side = armRoot[3];
			Matrix4f m = new Matrix4f().translate(armRoot[0], armRoot[1], armRoot[2]);
			m.rotateZ(-side * (1.05F + 0.15F * Mth.sin(time * 0.8F + a)));
			m.rotateX(a >= 2 ? -0.5F : 0.15F);
			boolean striking = slam && a == 0;
			for (int seg = 0; seg < MalgrinModel.SEGMENTS.length; seg++) {
				float wave = Mth.sin(time * 1.7F - seg * 0.55F + a * 1.9F) * 0.22F;
				float curl = side * (0.1F + seg * 0.012F) + wave * side;
				if (striking) {
					float up = slamT < 0.8F ? slamT / 0.8F : 1.0F - (slamT - 0.8F) / 0.2F * 2.2F;
					curl = side * (-0.06F * up + (slamT > 0.8F ? 0.25F : 0.0F));
				}
				if (wither > 0.0F) {
					curl += side * wither * 0.25F;
				}
				m.rotateZ(curl).rotateX(wave * 0.5F);
				ps.pushPose();
				ps.mulPose(m);
				MalgrinModel.SEGMENTS[seg].draw(ps.last(), vc, look, null);
				ps.popPose();
				m.translate(0.0F, 1.15F, 0.0F);
			}
		}
		ps.popPose();
	}

	record Ring(int whale, float lx, float ly, float lz, float radius, long start, long end) {
	}

	static final class MalgrinState {
		float relYaw, stateTicks, attackTicks;
		int phase, hurtFlash, attack;
		boolean bigEyeOpen;
		final boolean[] eyes = new boolean[8];
	}

	public static final class State extends EntityRenderState {
		float time, yaw, pitch, roll, corruption;
		MalgrinState malgrin;
		final List<float[]> rings = new ArrayList<>();
	}
}
