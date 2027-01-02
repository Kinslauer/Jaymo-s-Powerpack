package com.jaymospowers.client.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.anim.BodyRig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The blade's trail through a stroke (Cleave's weapon trails, adapted: DH1120's Cleave, MIT): the edge's path over the
 * last {@link #LIFETIME} ticks, a pale ribbon from where the edge starts to the tip that fades behind the blade. Worked
 * out from the same clip and rig the body is drawn with, every frame, for everyone in a stroke. A bare fist leaves none, and a stroke that came of a
 * timed link leaves a gold one.
 */
final class SwingTrails {
	/** How long a stretch of trail lasts (ticks), and how far before and after the live blade it's drawn. */
	static final float LIFETIME = 4.0F, LEAD = 1.0F, TAIL = 2.0F;
	/** Its colour and how strong it is at its newest. */
	static final int COLOUR = 0xE8F0FF;
	static final float ALPHA = 0.55F;
	private static final Identifier TEXTURE = JaymosPowers.id("textures/fx/stroke.png");

	/** A timed link's stroke: gold, and stronger. */
	static final int TIMED_COLOUR = 0xFFC23A;
	static final float TIMED_ALPHA = 0.85F;

	private record Sample(float time, Vec3 from, Vec3 to, boolean timed) {
	}

	private static final Int2ObjectOpenHashMap<ArrayDeque<Sample>> TRAILS = new Int2ObjectOpenHashMap<>();
	private static final BodyRig RIG = new BodyRig();
	private static final Vec3[] EDGE = new Vec3[2];

	private SwingTrails() {
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(SwingTrails::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) {
			TRAILS.clear();
			return;
		}
		float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		for (Player player : client.level.players()) {
			record(player, partial);
		}
		if (TRAILS.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poses = context.poseStack();
		TRAILS.int2ObjectEntrySet().removeIf(e -> {
			ArrayDeque<Sample> samples = e.getValue();
			if (!(client.level.getEntity(e.getIntKey()) instanceof Player player)) {
				return true;
			}
			float now = player.tickCount + partial;
			while (!samples.isEmpty() && now - samples.peekFirst().time > LIFETIME) {
				samples.pollFirst();
			}
			if (samples.isEmpty()) {
				return true;
			}
			draw(context, poses, samples.toArray(Sample[]::new), now, camera);
			return false;
		});
	}

	private static void record(Player player, float partial) {
		SwingAnim anim = SwingAnim.of(player);
		if (anim == null || !anim.striking() || anim.style == com.jaymospowers.fight.Style.FIST || anim.kicking()) {
			return;
		}
		float time = player.tickCount + partial;
		float into = anim.strokeTime(anim.drawn(time));
		boolean plunging = anim.move == anim.style.plunge;
		if (into < anim.move.liveFrom() - LEAD || (!plunging && into > anim.move.liveTo() + TAIL)) {
			return;
		}
		ArrayDeque<Sample> samples = TRAILS.computeIfAbsent(player.getId(), id -> new ArrayDeque<>());
		if (!samples.isEmpty() && time <= samples.peekLast().time + 1.0E-4F) {
			return;
		}
		float[] pose = anim.sample(time, player.walkAnimation.position(partial));
		if (pose == null) {
			return;
		}
		int hand = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		float headYaw = Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot) - bodyYaw;
		RIG.second = anim.pair ? anim.second : null;
		RIG.standing().apply(pose, hand, headYaw, player.getXRot(partial), 0.0F, player.onGround(), player.isCrouching(), player.isPassenger(), false,
			anim.grip, !player.getOffhandItem().isEmpty());
		if (anim.offStroke()) {
			RIG.strikeWithOther();
		}
		RIG.blade(player.getPosition(partial), bodyYaw, player.getScale(), anim.style.edgeFrom, anim.edgeTo, EDGE);
		samples.addLast(new Sample(time, EDGE[0], EDGE[1], anim.timed));
	}

	private static void draw(LevelRenderContext context, PoseStack poses, Sample[] samples, float now, Vec3 camera) {
		if (samples.length < 2) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.beaconBeam(TEXTURE, true), (pose, buffer) -> {
			for (int i = 0; i < samples.length - 1; i++) {
				Sample a = samples[i], b = samples[i + 1];
				int ca = colour(now - a.time, a.timed), cb = colour(now - b.time, b.timed);
				float ua = (now - a.time) / LIFETIME, ub = (now - b.time) / LIFETIME;
				Vec3 a0 = a.from.subtract(camera), a1 = a.to.subtract(camera), b0 = b.from.subtract(camera), b1 = b.to.subtract(camera);
				vertex(buffer, pose, a0, ca & 0x00FFFFFF, ua, 0.0F);
				vertex(buffer, pose, a1, ca, ua, 1.0F);
				vertex(buffer, pose, b1, cb, ub, 1.0F);
				vertex(buffer, pose, b0, cb & 0x00FFFFFF, ub, 0.0F);
				// and from the other side
				vertex(buffer, pose, b0, cb & 0x00FFFFFF, ub, 0.0F);
				vertex(buffer, pose, b1, cb, ub, 1.0F);
				vertex(buffer, pose, a1, ca, ua, 1.0F);
				vertex(buffer, pose, a0, ca & 0x00FFFFFF, ua, 0.0F);
			}
		});
	}

	private static int colour(float age, boolean timed) {
		float fade = Mth.clamp(1.0F - age / LIFETIME, 0.0F, 1.0F);
		return (int) ((timed ? TIMED_ALPHA : ALPHA) * fade * fade * 255.0F) << 24 | (timed ? TIMED_COLOUR : COLOUR);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, int colour, float u, float v) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
