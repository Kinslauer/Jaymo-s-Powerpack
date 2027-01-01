package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.stealth.NpcEyes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lock-on for spectators (Andy, 2026-12-03: "the debug stops running if your crosshair leaves the character, add our
 * lockon for spectate, so you can focus on one"). A spectator presses the lock-on key (Jaymo's Powers' middle mouse,
 * {@code key.jaymospowers.lock_on}; plain middle mouse without Powers) and the NPC nearest the crosshair is locked
 * ({@link NpcEyes.Focus}): the NPC eyes view and the scanner's view ({@link ScanViewClient}) stay on it wherever you look or
 * fly, until you press it again (on another NPC on the crosshair: that one; on nothing: let go), leave spectator, or it's
 * gone or {@code NpcEyes.FOCUS_RANGE} away. A small yellow diamond hangs over the one locked. The camera is yours throughout.
 */
public final class DevFocusClient {
	/** Locked from this far (blocks), this near the crosshair (cosine of the angle); right on the crosshair with this slack (blocks). */
	static final double RANGE = 64.0, PICK_COSINE = 0.96, SLACK = 0.3;
	/** The marker's half size and its height over the head (blocks); its colour. */
	static final double MARK = 0.18, MARK_RISE = 0.5;
	static final int MARK_COLOUR = 0xFFFFE040;
	static final String LOCK_KEY = "key.jaymospowers.lock_on";

	private static int focus = -1;
	private static boolean wasDown;

	private DevFocusClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(DevFocusClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			focus = -1;
			wasDown = false;
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(DevFocusClient::render);
	}

	/** The NPC the dev view is locked onto, or -1. */
	public static int focus() {
		return focus;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			focus = -1;
			return;
		}
		if (!player.isSpectator()) {
			if (focus >= 0) {
				release();
			}
			wasDown = false;
			return;
		}
		if (focus >= 0 && !(minecraft.level.getEntity(focus) instanceof Mob m && m.isAlive())) {
			release();
		}
		boolean down = lockDown(minecraft);
		boolean pressed = down && !wasDown;
		wasDown = down;
		if (!pressed || minecraft.gui.screen() != null || SpectateOrbit.subject(minecraft) != null) {
			return;
		}
		Mob pick = onCrosshair(minecraft, player);
		if (pick == null && focus < 0) {
			pick = nearCrosshair(minecraft, player);
		}
		if (pick != null && pick.getId() != focus) {
			focus = pick.getId();
			ClientPlayNetworking.send(new NpcEyes.Focus(focus));
		} else {
			release();
		}
	}

	private static void release() {
		if (focus >= 0 && ClientPlayNetworking.canSend(NpcEyes.Focus.TYPE)) {
			ClientPlayNetworking.send(new NpcEyes.Focus(-1));
		}
		focus = -1;
	}

	/** The lock-on key held: Powers' binding if it's there, else the middle mouse button. Read as held, so Powers taking its clicks doesn't hide it. */
	private static boolean lockDown(Minecraft minecraft) {
		KeyMapping key = KeyMapping.get(LOCK_KEY);
		if (key != null) {
			return key.isDown();
		}
		return minecraft.options.keyPickItem.isDown();
	}

	/** The NPC right on the crosshair (through walls, as a spectator sees), nearest first. */
	private static @Nullable Mob onCrosshair(Minecraft minecraft, LocalPlayer player) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getViewVector(1.0F).scale(RANGE));
		Mob best = null;
		double bestAt = Double.MAX_VALUE;
		for (Entity e : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(RANGE))) {
			if (!(e instanceof Mob mob) || !mob.isAlive()) {
				continue;
			}
			var hit = mob.getBoundingBox().inflate(SLACK).clip(eye, end);
			if (hit.isPresent() && hit.get().distanceToSqr(eye) < bestAt) {
				best = mob;
				bestAt = hit.get().distanceToSqr(eye);
			}
		}
		return best;
	}

	/** The NPC nearest the crosshair within {@link #PICK_COSINE}. */
	private static @Nullable Mob nearCrosshair(Minecraft minecraft, LocalPlayer player) {
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		Mob best = null;
		double bestFacing = PICK_COSINE;
		for (Entity e : minecraft.level.getEntities(player, new AABB(eye, eye).inflate(RANGE))) {
			if (!(e instanceof Mob mob) || !mob.isAlive()) {
				continue;
			}
			double facing = mob.getBoundingBox().getCenter().subtract(eye).normalize().dot(look);
			if (facing > bestFacing) {
				best = mob;
				bestFacing = facing;
			}
		}
		return best;
	}

	/** A small yellow diamond over the one locked. */
	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (focus < 0 || minecraft.level == null || !(minecraft.level.getEntity(focus) instanceof Mob mob)) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 c = mob.getPosition(partial).add(0.0, mob.getBbHeight() + MARK_RISE, 0.0).subtract(context.levelState().cameraRenderState.pos);
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			Vec3 top = c.add(0.0, MARK, 0.0), bottom = c.add(0.0, -MARK, 0.0);
			Vec3[] rim = {c.add(MARK, 0.0, 0.0), c.add(0.0, 0.0, MARK), c.add(-MARK, 0.0, 0.0), c.add(0.0, 0.0, -MARK)};
			for (int i = 0; i < rim.length; i++) {
				line(buffer, pose, top, rim[i]);
				line(buffer, pose, bottom, rim[i]);
				line(buffer, pose, rim[i], rim[(i + 1) % rim.length]);
			}
		});
	}

	private static void line(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		double length = d.length();
		float nx = (float) (d.x / length), ny = (float) (d.y / length), nz = (float) (d.z / length);
		buffer.addVertex(pose, (float) from.x, (float) from.y, (float) from.z).setColor(MARK_COLOUR).setNormal(pose, nx, ny, nz).setLineWidth(2.0F);
		buffer.addVertex(pose, (float) to.x, (float) to.y, (float) to.z).setColor(MARK_COLOUR).setNormal(pose, nx, ny, nz).setLineWidth(2.0F);
	}
}
