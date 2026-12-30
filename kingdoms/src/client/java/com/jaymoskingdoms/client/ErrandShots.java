package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ErrandsAfield;
import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@code ErrandsAfield}'s films (Andy's beat sheet, 2026-12-02, the older quest kinds):
 * <ul>
 * <li><b>The oath</b> ({@code KNEEL}): you kneel before a ruler (held still, crouched), seen side-on from a few blocks
 * off with the two of you in the frame, black bars top and bottom.</li>
 * <li><b>A shot from somewhere</b> ({@code FROM}): the camera at a given spot (the pier a ship casts off from, the head of
 * the column you lead out) looking at someone, for a moment; you can still move.</li>
 * <li><b>The hush</b> ({@code HUSH}): the night's birds and crickets fall quiet (the ambient sounds stop, and keep
 * stopping, for a while).</li>
 * <li><b>The silence</b> ({@code SILENCE}, Andy's pick "Silence before it comes", 2026-12-30): music and wind drop out too.</li>
 * </ul>
 * The field of view never changes.
 */
public final class ErrandShots {
	/** The kneel's camera: off to the side (blocks), up a little; the bars (share of the screen's height). */
	static final double SIDE = 4.5, UP = 0.5, WALL_MARGIN = 0.3;
	static final float BAR_SHARE = 0.1F;
	static final int EASE = 8;

	private static int kind = -1, entity = -1, tick, ticks;
	private static Vec3 at = Vec3.ZERO;
	private static int hush, silence;
	/** What a silence stops: nothing that would warn you of something (steps, blows, voices) is among them. */
	private static final SoundSource[] SILENCED = {SoundSource.MUSIC, SoundSource.AMBIENT, SoundSource.WEATHER};

	private ErrandShots() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ErrandsAfield.Film.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			if (payload.kind() == ErrandsAfield.Film.HUSH) {
				hush = Math.max(hush, payload.ticks());
				minecraft.getSoundManager().stop(null, SoundSource.AMBIENT);
				return;
			}
			if (payload.kind() == ErrandsAfield.Film.SILENCE) {
				silence = Math.max(silence, payload.ticks());
				return;
			}
			kind = payload.kind();
			entity = payload.entityId();
			at = new Vec3(payload.x(), payload.y(), payload.z());
			tick = 0;
			ticks = Math.max(EASE * 2 + 1, payload.ticks());
			if (kind == ErrandsAfield.Film.KNEEL) {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 0.5F, 0.4F));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.isPaused()) {
				return;
			}
			if (ticks > 0 && ++tick >= ticks) {
				ticks = 0;
				kind = -1;
			}
			if (silence > 0) {
				silence--;
				for (SoundSource source : SILENCED) {
					minecraft.getSoundManager().stop(null, source);
				}
			}
			if (hush > 0) {
				hush--;
				if (hush % 20 == 0) {
					minecraft.getSoundManager().stop(null, SoundSource.AMBIENT);
				}
			}
		});
		HudElementRegistry.addLast(JaymosKingdoms.id("errand_shots"), (HudElement)ErrandShots::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ticks = 0;
			kind = -1;
			hush = 0;
			silence = 0;
		});
	}

	/** You're kneeling for an oath: held still and crouched (ClashInputMixin). */
	public static boolean kneeling() {
		return ticks > 0 && kind == ErrandsAfield.Film.KNEEL;
	}

	private static float amount(float partialTicks) {
		if (ticks <= 0) {
			return 0.0F;
		}
		float t = tick + partialTicks;
		return Mth.clamp(Math.min(t / EASE, (ticks - t) / EASE), 0.0F, 1.0F);
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when no film is on. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (ticks <= 0 || self == null || minecraft.level == null || minecraft.getCameraEntity() != self || minecraft.gui.screen() != null) {
			return null;
		}
		Entity them = entity >= 0 ? minecraft.level.getEntity(entity) : null;
		Vec3 pos, focus;
		if (kind == ErrandsAfield.Film.KNEEL) {
			if (them == null) {
				return null;
			}
			// side-on, the two of you in the frame: the one sworn to, and you on your knee
			Vec3 mine = self.getPosition(partialTicks).add(0.0, 1.0, 0.0);
			Vec3 theirs = them.getEyePosition(partialTicks).subtract(0.0, 0.3, 0.0);
			Vec3 middle = mine.lerp(theirs, 0.5);
			Vec3 flat = new Vec3(theirs.x - mine.x, 0.0, theirs.z - mine.z);
			Vec3 axis = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : flat.normalize();
			Vec3 side = new Vec3(-axis.z, 0.0, axis.x);
			focus = middle;
			pos = clipped(self, middle, middle.add(side.scale(SIDE)).add(0.0, UP, 0.0));
		} else if (kind == ErrandsAfield.Film.FROM) {
			focus = them != null ? them.getEyePosition(partialTicks) : self.getEyePosition(partialTicks);
			pos = at;
		} else {
			return null;
		}
		Vec3 dir = focus.subtract(pos);
		if (dir.lengthSqr() < 1.0E-6) {
			return null;
		}
		dir = dir.normalize();
		return new double[] {pos.x, pos.y, pos.z, Math.toDegrees(Math.atan2(-dir.x, dir.z)), Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)))};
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
		float k = amount(delta.getGameTimeDeltaPartialTick(false));
		if (k <= 0.0F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR_SHARE * k);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
