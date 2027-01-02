package com.jaymospowers.client.power.chrono;

import com.jaymospowers.power.chrono.ChronoDecoys;
import com.jaymospowers.power.chrono.ChronoSkipBehind;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A Chrono's afterimage decoys ({@link ChronoDecoys}), and the golden afterimage the skipped second leaves
 * ({@link ChronoSkipBehind}), drawn as translucent copies of the Chrono standing where the
 * server says, in the stride the Chrono has now, a little paler as they run out. Only the world's own frames of the
 * Chrono are used; when there is none (your own, in first person) one is extracted for the purpose.
 */
public final class ChronoDecoyClient {
	/** How opaque a copy is (0-255 share), the pulse on it, and its tint. */
	static final float ALPHA = 0.5F, PULSE = 0.15F;
	static final int TINT = 0xBFE8FF;
	/** Copies fade over their last this many ticks. */
	static final float FADE_TICKS = 20.0F;
	/** Your own copies closer than this to the camera (blocks) are skipped. */
	static final double NEAR_CAMERA = 1.2;
	/** Copies this far from the camera (blocks) are not drawn. */
	static final double VIEW_DISTANCE = 64.0;
	private static final int FULL_BRIGHT = 0xF000F0;

	private record Copies(List<Vec3> spots, List<Float> yaws, long until) {
	}

	private static final Int2ObjectMap<Copies> BY_OWNER = new Int2ObjectOpenHashMap<>();
	/** The skipped second's afterimages ({@link ChronoSkipBehind}): golden, standing where the Chrono was. */
	static final int SKIP_TINT = 0xFFC860;
	private static final Int2ObjectMap<Copies> SKIPS = new Int2ObjectOpenHashMap<>();
	/** The near miss's grey afterimages (combat.NearMiss, Andy's Spirit of Fight pick m5): drawn as the skipped second's are. */
	static final int NEAR_MISS_TINT = 0xC8C8C8;
	private static final Int2ObjectMap<Copies> NEAR_MISSES = new Int2ObjectOpenHashMap<>();

	private ChronoDecoyClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ChronoDecoys.Sync.TYPE, (payload, context) -> context.client().execute(() -> {
			ClientLevel level = context.client().level;
			if (level == null || payload.spots().isEmpty()) {
				BY_OWNER.remove(payload.owner());
			} else {
				BY_OWNER.put(payload.owner(), new Copies(payload.spots(), payload.yaws(), level.getGameTime() + payload.life()));
			}
		}));
		ClientPlayNetworking.registerGlobalReceiver(ChronoSkipBehind.Ghost.TYPE, (payload, context) -> context.client().execute(() -> {
			ClientLevel level = context.client().level;
			if (level != null) {
				SKIPS.put(payload.owner(), new Copies(payload.spots(), payload.yaws(), level.getGameTime() + payload.life()));
			}
		}));
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			render(context, BY_OWNER, TINT);
			render(context, SKIPS, SKIP_TINT);
			render(context, NEAR_MISSES, NEAR_MISS_TINT);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BY_OWNER.clear();
			SKIPS.clear();
			NEAR_MISSES.clear();
		});
	}

	private static void render(LevelRenderContext context, Int2ObjectMap<Copies> byOwner, int rgb) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || byOwner.isEmpty()) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float time = level.getGameTime() + partialTick;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		PoseStack poseStack = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();
		var dispatcher = minecraft.getEntityRenderDispatcher();
		for (var it = byOwner.int2ObjectEntrySet().iterator(); it.hasNext();) {
			var entry = it.next();
			Copies copies = entry.getValue();
			Entity entity = level.getEntity(entry.getIntKey());
			if (entity instanceof LivingEntity body && !(body instanceof Player) && body.isAlive() && time <= copies.until()) {
				// somebody else, taken back ({@code ChronoTakeBack}): whatever draws them draws the copies too, tinted
				bodies(context, body, copies, partialTick, time, camera, rgb);
				continue;
			}
			if (!(entity instanceof Player owner) || !owner.isAlive() || time > copies.until()) {
				if (time > copies.until() + 40 || !(entity instanceof Player)) {
					it.remove();
				}
				continue;
			}
			AvatarRenderState state = frame(context, entry.getIntKey());
			if (state == null && dispatcher.extractEntity(owner, partialTick) instanceof AvatarRenderState extracted) {
				state = extracted;
			}
			if (state == null) {
				continue;
			}
			float fade = Mth.clamp((copies.until() - time) / FADE_TICKS, 0.0F, 1.0F);
			float alpha = ALPHA * fade * (1.0F - PULSE + PULSE * Mth.sin(time * 0.4F));
			AvatarRenderer<?> renderer = dispatcher.getRenderer(state);
			int tint = ARGB.color(Math.round(alpha * 255.0F), rgb);
			for (int i = 0; i < copies.spots().size(); i++) {
				Vec3 at = copies.spots().get(i);
				if (at.distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE
					|| firstPerson && owner == minecraft.player && at.add(0.0, 1.0, 0.0).distanceToSqr(camera) < NEAR_CAMERA * NEAR_CAMERA) {
					continue;
				}
				draw(renderer, state, poseStack, collector, camera, at, copies.yaws().get(i), 0.0F, tint);
			}
		}
	}

	private static void bodies(LevelRenderContext context, LivingEntity body, Copies copies, float partialTick, float time, Vec3 camera, int rgb) {
		var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
		float fade = Mth.clamp((copies.until() - time) / FADE_TICKS, 0.0F, 1.0F);
		GhostCollector out = new GhostCollector(context.submitNodeCollector(), ARGB.color(Math.round(ALPHA * fade * 255.0F), rgb));
		for (int i = 0; i < copies.spots().size(); i++) {
			Vec3 at = copies.spots().get(i);
			if (at.distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE || !(dispatcher.extractEntity(body, partialTick) instanceof LivingEntityRenderState state)) {
				continue;
			}
			state.bodyRot = copies.yaws().get(i);
			state.lightCoords = FULL_BRIGHT;
			dispatcher.submit(state, context.levelState().cameraRenderState, at.x - camera.x, at.y - camera.y, at.z - camera.z, context.poseStack(), out);
		}
	}

	static void draw(AvatarRenderer<?> renderer, AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			Vec3 camera, Vec3 at, float yaw, float lean, int tint) {
		PlayerModel model = renderer.getModel();
		Identifier texture = renderer.getTextureLocation(state);
		poseStack.pushPose();
		// as LivingEntityRenderer.submit lays the body out
		poseStack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
		poseStack.scale(state.scale, state.scale, state.scale);
		poseStack.rotateDegrees(Axis.YP, 180.0F - yaw);
		poseStack.rotateDegrees(Axis.XP, -lean);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.scale(0.9375F, 0.9375F, 0.9375F);
		poseStack.translate(0.0F, -1.501F, 0.0F);
		if (!com.jaymospowers.client.power.xenoform.XenoformClient.submitGhost(state, poseStack, collector, FULL_BRIGHT, tint)) {
			collector.submitModel(model, state, poseStack, RenderTypes.entityTranslucent(texture), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint,
				null, EntityRenderState.NO_OUTLINE);
			// in the gear the Chrono has on, as the streak's afterimages are
			ChronoStreak.layers(renderer, state, poseStack, new GhostCollector(collector, tint));
		}
		poseStack.popPose();
	}

	/** The world's frame of the entity with this id this frame, if it was drawn. */
	private static AvatarRenderState frame(LevelRenderContext context, int id) {
		for (EntityRenderState state : context.levelState().entityRenderStates) {
			if (state instanceof AvatarRenderState avatar && avatar.id == id) {
				return avatar;
			}
		}
		return null;
	}
}
