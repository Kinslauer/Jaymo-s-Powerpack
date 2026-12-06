package com.jaymospowers.client.power.darktide;

import com.jaymospowers.client.EmotePose;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktideState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The mirror shade ({@code DarktideMirror}), drawn by every client for every Darktide user it stands beside
 * ({@link DarktideState#MIRROR}): a dark, half-clear copy of them in their own pose, at their side
 * ({@link DarktideState#MIRROR_SIDE}, {@link DarktideState#MIRROR_BACK}) where they were {@link #LAG} ticks ago, so it
 * moves a beat behind. It rises out of the ground over {@link #RISE_TICKS}.
 */
public final class DarktideMirrorClient {
	static final int LAG = 6, RISE_TICKS = 10;
	static final float ALPHA = 0.6F;
	private static final int LIGHT = 0x500050;

	/** Each owner's recent spots and turns, newest last, and how long the shade has stood. */
	private static final class Trail {
		final ArrayDeque<Vec3> spots = new ArrayDeque<>();
		final ArrayDeque<Float> yaws = new ArrayDeque<>();
		int up;
	}

	private static final Int2ObjectMap<Trail> TRAILS = new Int2ObjectOpenHashMap<>();

	private DarktideMirrorClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DarktideMirrorClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(DarktideMirrorClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TRAILS.clear());
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			TRAILS.clear();
			return;
		}
		TRAILS.int2ObjectEntrySet().removeIf(e -> !(level.getEntity(e.getIntKey()) instanceof Player p) || !Boolean.TRUE.equals(p.getAttached(DarktideState.MIRROR)));
		for (Player player : level.players()) {
			if (!Boolean.TRUE.equals(player.getAttached(DarktideState.MIRROR))) {
				continue;
			}
			Trail trail = TRAILS.computeIfAbsent(player.getId(), id -> new Trail());
			Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
			Vec3 right = new Vec3(-look.z, 0.0, look.x);
			trail.spots.addLast(player.position().add(right.scale(DarktideState.MIRROR_SIDE)).subtract(look.scale(DarktideState.MIRROR_BACK)));
			trail.yaws.addLast(player.yBodyRot);
			while (trail.spots.size() > LAG + 1) {
				trail.spots.removeFirst();
				trail.yaws.removeFirst();
			}
			trail.up++;
		}
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || TRAILS.isEmpty()) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		var dispatcher = minecraft.getEntityRenderDispatcher();
		for (var entry : TRAILS.int2ObjectEntrySet()) {
			Trail trail = entry.getValue();
			if (!(level.getEntity(entry.getIntKey()) instanceof Player owner) || trail.spots.isEmpty()) {
				continue;
			}
			AvatarRenderState state = null;
			for (EntityRenderState s : context.levelState().entityRenderStates) {
				if (s instanceof AvatarRenderState avatar && avatar.id == owner.getId()) {
					state = avatar;
					break;
				}
			}
			if (state == null && dispatcher.extractEntity(owner, partialTick) instanceof AvatarRenderState extracted) {
				state = extracted;
			}
			if (state == null) {
				continue;
			}
			// Mirror Shade mimics the owner's active taunts and emotes a beat behind without mutating the owner's state
			if (EmotePose.on(state) && dispatcher.extractEntity(owner, partialTick) instanceof AvatarRenderState mirrorState) {
				EmotePose.extract(owner, mirrorState, partialTick);
				lagEmote(mirrorState);
				state = mirrorState;
			}
			Vec3 at = trail.spots.peekFirst();
			float yaw = trail.yaws.peekFirst();
			float rise = Mth.clamp((trail.up + partialTick) / RISE_TICKS, 0.0F, 1.0F);
			AvatarRenderer<?> renderer = dispatcher.getRenderer(state);
			int tint = ARGB.color(Math.round(ALPHA * rise * 255.0F), DarktideLooks.MIRROR);
			poseStack.pushPose();
			// as LivingEntityRenderer.submit lays the body out, sunk into the ground while it rises
			poseStack.translate(at.x - camera.x, at.y - camera.y - (1.0F - rise) * 1.8F, at.z - camera.z);
			poseStack.scale(state.scale, state.scale, state.scale);
			poseStack.rotateDegrees(Axis.YP, 180.0F - yaw);
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			poseStack.scale(0.9375F, 0.9375F, 0.9375F);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			context.submitNodeCollector().submitModel(renderer.getModel(), state, poseStack, RenderTypes.entityTranslucent(renderer.getTextureLocation(state)),
				LIGHT, OverlayTexture.NO_OVERLAY, tint, null, EntityRenderState.NO_OUTLINE);
			poseStack.popPose();
		}
	}

	/** Shifts active emote/taunt timers back by {@link #LAG} ticks so the Mirror Shade mirrors them a beat behind. */
	private static void lagEmote(AvatarRenderState state) {
		lagFloat(state, EmotePose.KEY);
		lagFloat(state, EmotePose.BECKON);
		lagFloat(state, EmotePose.CLAP);
		lagFloat(state, EmotePose.WHISTLE);
		lagFloat(state, EmotePose.GESTURE_T);
	}

	private static void lagFloat(AvatarRenderState state, net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Float> key) {
		Float t = state.getData(key);
		if (t != null) {
			state.setData(key, Math.max(0.0F, t - LAG));
		}
	}
}
