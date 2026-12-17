package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.blood.BloodWriting;
import com.jaymoskitchen.butchery.Butchery;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Writing in blood on this client ({@link BloodWriting}): with a bottle of blood in hand, or bloodied bare hands, held use
 * on a block paints a pixel where the crosshair points each tick, joined to the last so a moving crosshair draws a line,
 * and sends them to the server to spend and pass on. Bare hands pressed on fresh blood on the ground come away bloody.
 * Pixels others write arrive as {@link BloodWriting.Dots} and are painted here too.
 */
final class Writing {
	/** How thick a written pixel is painted. */
	static final float INK = 0.9F;

	private static Vec3 last;
	private static Direction lastFace;
	private static int handsPixels, handsColor;
	private static long handsUntil;
	private static boolean wasDown;
	private static final float[] POINTS = new float[BloodWriting.MOST_POINTS * 3];
	private static final byte[] FACES = new byte[BloodWriting.MOST_POINTS];
	private static int queued;

	private Writing() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BloodWriting.Dots.TYPE, (payload, context) -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null || !BloodSettings.on()) {
				return;
			}
			for (int i = 0; i < payload.faces().length; i++) {
				Brush.dot(level, Direction.from3DDataValue(payload.faces()[i]), new Vec3(payload.points()[i * 3], payload.points()[i * 3 + 1],
					payload.points()[i * 3 + 2]), payload.color(), INK, false);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BloodWriting.HandsNow.TYPE, (payload, context) -> {
			ClientLevel level = Minecraft.getInstance().level;
			handsPixels = payload.pixels();
			handsColor = payload.color();
			handsUntil = level == null ? 0L : level.getGameTime() + payload.ticks();
		});
	}

	static void tick(Minecraft minecraft, ClientLevel level) {
		boolean down = minecraft.options.keyUse.isDown() && minecraft.gui.screen() == null && minecraft.player != null && !minecraft.player.isSpectator();
		boolean pressed = down && !wasDown;
		wasDown = down;
		if (!down) {
			stop();
			return;
		}
		ItemStack held = minecraft.player.getMainHandItem();
		boolean bottle = held.is(Butchery.BLOOD_BOTTLE);
		boolean hands = held.isEmpty() && handsPixels > 0 && level.getGameTime() < handsUntil;
		HitResult hit = minecraft.hitResult;
		if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
			stop();
			return;
		}
		if (pressed && held.isEmpty() && !hands && block.getDirection() == Direction.UP) {
			// bare hands pressed on fresh blood come away bloody
			int wet = Stains.wetAt(level, block.getBlockPos(), block.getLocation());
			if (wet >= 0) {
				ClientPlayNetworking.send(new BloodWriting.Dip(wet));
				handsPixels = BloodWriting.HANDS_PIXELS;
				handsColor = wet;
				handsUntil = level.getGameTime() + BloodWriting.HANDS_TICKS;
				stop();
				return;
			}
		}
		if (!bottle && !hands) {
			stop();
			return;
		}
		int color = bottle ? com.jaymoskitchen.KitchenBlood.RED : handsColor;
		Direction face = block.getDirection();
		Vec3 at = block.getLocation();
		double pixel = 1.0 / StainSheet.TILE;
		if (last != null && lastFace == face && last.distanceTo(at) < 1.0) {
			// joined to the last pixel, a pixel at a time
			int steps = (int) Math.ceil(last.distanceTo(at) / pixel);
			for (int k = 1; k <= steps; k++) {
				write(level, face, last.lerp(at, k / (double) steps), color);
			}
		} else {
			write(level, face, at, color);
		}
		last = at;
		lastFace = face;
		if (hands) {
			handsPixels = Math.max(0, handsPixels - 1);
		}
		send();
	}

	private static void write(ClientLevel level, Direction face, Vec3 at, int color) {
		if (!Brush.dot(level, face, at, color, INK, false)) {
			return;
		}
		if (queued == BloodWriting.MOST_POINTS) {
			send();
		}
		POINTS[queued * 3] = (float) at.x;
		POINTS[queued * 3 + 1] = (float) at.y;
		POINTS[queued * 3 + 2] = (float) at.z;
		FACES[queued++] = (byte) face.get3DDataValue();
	}

	private static void send() {
		if (queued > 0) {
			ClientPlayNetworking.send(new BloodWriting.Write(java.util.Arrays.copyOf(POINTS, queued * 3), java.util.Arrays.copyOf(FACES, queued)));
			queued = 0;
		}
	}

	private static void stop() {
		send();
		last = null;
		lastFace = null;
	}
}
