package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PrivateWords;
import com.jaymoskingdoms.client.hud.HudZones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link PrivateWords}: the moments a word in private begins.
 * <ul>
 * <li><b>Catching your eye</b>: a short screen stop. Your view is drawn round onto them (you can still move, and turn
 * away after), the edges of the screen dim for a breath, a sting sounds, and a startled "!" pops over their head
 * ({@link SpeechBubbles#exclaim}).</li>
 * <li><b>The arm grab</b> (a lure): black bars slide in and the HUD clears, and the camera swings from your eyes round
 * onto their face over your shoulder, quick or slow as the server says; the talk card opens on the shot and the talk's
 * own film takes it from there.</li>
 * <li><b>Unwrapping a gift</b>: bars, and a close shot from in front of you onto your hands as the cloth comes off,
 * drifting in.</li>
 * </ul>
 */
public final class PrivateWordsClient {
	/** The screen stop: how long your view is drawn to them (ticks), how much of the way a tick, and how long the edges dim. */
	static final int STOP_TICKS = 10, DIM_TICKS = 16;
	static final float PULL = 0.35F;
	/** The dimmed edges: how deep in from each side (share of the screen's height) and how dark at most (0-255). */
	static final float DIM_SHARE = 0.18F;
	static final int DIM_ALPHA = 0x70, DIM_BANDS = 8;
	/** The grab: the bars (share of the screen's height, eased a tick), and how long the shot holds after the swing if no talk opens (ticks). */
	static final float BAR_SHARE = 0.11F, BAR_EASE = 0.3F;
	static final int HOLD_AFTER = 40;
	/** The over-the-shoulder shot the swing ends on: back from your eyes, out to the side, up (blocks). */
	static final double SHOULDER_BACK = 1.4, SHOULDER_SIDE = 0.55, SHOULDER_UP = 0.15;
	static final double WALL_MARGIN = 0.3;
	private static final Identifier[] HIDDEN = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
		VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
		VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS};

	/** Who caught your eye, and how long the pull and the dimming have left. */
	private static int eyeOf = -1, pull, dim;
	/** The grab: who, its ticks in, its swing's length; whether it runs; the view before. */
	private static int grabber = -1, grabTick, grabTicks;
	private static boolean grabbing;
	/** The unwrapping shot: its ticks in and its length (0: not now). */
	private static int unwrapTick, unwrapTicks;
	private static float bars, barsO;
	private static @Nullable CameraType viewBefore;

	private PrivateWordsClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PrivateWords.Look.TYPE, (payload, context) -> look(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
		for (Identifier id : HIDDEN) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (!grabbing && unwrapTicks == 0) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.addLast(JaymosKingdoms.id("private_words"), (HudElement)PrivateWordsClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stopGrab(client);
			unwrapTicks = 0;
			eyeOf = -1;
			pull = 0;
			dim = 0;
			bars = barsO = 0.0F;
		});
	}

	private static void look(Minecraft minecraft, PrivateWords.Look look) {
		if (minecraft.player == null || minecraft.level == null) {
			return;
		}
		if (look.kind() == PrivateWords.Look.EYE) {
			eyeOf = look.entityId();
			pull = STOP_TICKS;
			dim = DIM_TICKS;
			SpeechBubbles.exclaim(look.entityId());
			// (a sting: a bright bell over a low one)
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.6F, 0.6F));
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 0.8F, 0.35F));
		} else if (look.kind() == PrivateWords.Look.UNWRAP) {
			if (!grabbing && unwrapTicks == 0) {
				viewBefore = minecraft.options.getCameraType();
			}
			unwrapTick = 0;
			unwrapTicks = Math.max(1, look.ticks());
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 0.8F, 0.7F));
		} else if (look.kind() == PrivateWords.Look.GRAB_ARM) {
			if (!grabbing) {
				viewBefore = minecraft.options.getCameraType();
			}
			grabbing = true;
			grabber = look.entityId();
			grabTick = 0;
			grabTicks = Math.max(1, look.ticks());
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F, 0.5F));
		}
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		if (dim > 0) {
			dim--;
		}
		if (pull > 0 && self != null) {
			pull--;
			Entity them = minecraft.level == null ? null : minecraft.level.getEntity(eyeOf);
			if (them != null && minecraft.gui.screen() == null) {
				// (the screen stop: your eyes go to them)
				Vec3 to = them.getEyePosition().subtract(self.getEyePosition());
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				float pitch = (float)(-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
				self.setYRot(self.getYRot() + Mth.wrapDegrees(yaw - self.getYRot()) * PULL);
				self.setXRot(self.getXRot() + (pitch - self.getXRot()) * PULL);
				self.setYHeadRot(self.getYRot());
			}
		}
		if (grabbing) {
			grabTick++;
			Entity them = self == null || minecraft.level == null ? null : minecraft.level.getEntity(grabber);
			// (the talk card opening, after the swing, hands the shot to the talk's own film)
			if (self == null || them == null || grabTick > grabTicks + HOLD_AFTER || grabTick > grabTicks && minecraft.gui.screen() != null) {
				stopGrab(minecraft);
			} else {
				if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
					minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				}
				// (turned to face them, as one whose arm is taken)
				Vec3 to = them.getEyePosition().subtract(self.getEyePosition());
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				self.setYRot(self.getYRot() + Mth.wrapDegrees(yaw - self.getYRot()) * 0.5F);
				self.setYHeadRot(self.getYRot());
			}
		}
		if (unwrapTicks > 0) {
			unwrapTick++;
			if (unwrapTick == unwrapTicks / 2) {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.3F, 0.5F));
			}
			if (self == null || unwrapTick >= unwrapTicks) {
				unwrapTicks = 0;
				if (!grabbing && viewBefore != null) {
					minecraft.options.setCameraType(viewBefore);
					viewBefore = null;
				}
			} else if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
		}
		boolean filming = grabbing || unwrapTicks > 0;
		bars += ((filming ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!filming && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	private static void stopGrab(Minecraft minecraft) {
		if (grabbing && viewBefore != null) {
			minecraft.options.setCameraType(viewBefore);
		}
		grabbing = false;
		grabber = -1;
		viewBefore = null;
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}) while your arm is held, or null. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (unwrapTicks > 0 && self != null && minecraft.getCameraEntity() == self) {
			// in front of you, a little to the side and low, onto your hands, drifting in
			float t = smooth((unwrapTick + partialTicks) / unwrapTicks);
			Vec3 feet = self.getPosition(partialTicks);
			Vec3 ahead = Vec3.directionFromRotation(0.0F, self.getViewYRot(partialTicks));
			Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x);
			Vec3 hands = feet.add(ahead.scale(0.35)).add(0.0, 1.05, 0.0);
			Vec3 want = hands.add(ahead.scale(1.5 - 0.4 * t)).add(side.scale(0.6)).add(0.0, 0.35, 0.0);
			Vec3 pos = clipped(self, hands, want);
			Vec3 dir = hands.subtract(pos).normalize();
			return new double[] {pos.x, pos.y, pos.z, Math.toDegrees(Math.atan2(-dir.x, dir.z)), Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)))};
		}
		if (!grabbing || self == null || minecraft.level == null || minecraft.getCameraEntity() != self) {
			return null;
		}
		Entity them = minecraft.level.getEntity(grabber);
		if (them == null) {
			return null;
		}
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 face = them.getEyePosition(partialTicks);
		Vec3 flat = new Vec3(face.x - eyes.x, 0.0, face.z - eyes.z);
		Vec3 axis = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : flat.normalize();
		Vec3 side = new Vec3(-axis.z, 0.0, axis.x);
		// from your own eyes, looking where you were, swung round and back to over your shoulder onto their face
		float t = smooth(Math.min(1.0F, (grabTick + partialTicks) / grabTicks));
		Vec3 shoulder = eyes.subtract(axis.scale(SHOULDER_BACK)).add(side.scale(SHOULDER_SIDE)).add(0.0, SHOULDER_UP, 0.0);
		Vec3 pos = clipped(self, eyes, eyes.lerp(shoulder, t));
		Vec3 lookAhead = eyes.add(Vec3.directionFromRotation(self.getXRot(), self.getYRot()).scale(4.0));
		Vec3 look = lookAhead.lerp(face, t);
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? axis : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z));
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double length = back.length();
		return length > WALL_MARGIN ? from.add(back.scale((length - WALL_MARGIN) / length)) : from;
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (dim > 0) {
			// the screen stop's dimmed edges: darkest at the rim, in a few bands, fading as it ends
			float partial = delta.getGameTimeDeltaPartialTick(false);
			float k = Mth.clamp((dim - partial) / DIM_TICKS, 0.0F, 1.0F);
			float strength = (float)Math.sin(k * Math.PI);
			int deep = Math.round(height * DIM_SHARE);
			for (int b = 0; b < DIM_BANDS; b++) {
				int alpha = Math.round(DIM_ALPHA * strength * (DIM_BANDS - b) / DIM_BANDS / 2.0F);
				int in = deep * b / DIM_BANDS, out = deep * (b + 1) / DIM_BANDS;
				int color = alpha << 24;
				graphics.fill(0, in, width, out, color);
				graphics.fill(0, height - out, width, height - in, color);
				graphics.fill(in, out, out, height - out, color);
				graphics.fill(width - out, out, width - in, height - out, color);
			}
		}
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown > 0.0F) {
			if (grabbing || unwrapTicks > 0) {
				HudZones.hideFor(100);
			}
			int bar = Math.round(height * BAR_SHARE * shown);
			graphics.fill(0, 0, width, bar, 0xFF000000);
			graphics.fill(0, height - bar, width, height, 0xFF000000);
		}
	}
}
