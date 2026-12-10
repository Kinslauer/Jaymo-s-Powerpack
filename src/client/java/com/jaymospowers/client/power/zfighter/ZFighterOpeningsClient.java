package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterOpenings;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Plays a start's opening ({@link ZFighterOpenings}): bars in, the camera through each cut, then flown home into your eyes
 * while the bars fade, and you're in control the moment it lands. Meanwhile every key is let go each tick (you can't walk,
 * swing or use) and your view is held where the film will leave it; the keys still held are picked up again at the end.
 */
public final class ZFighterOpeningsClient {
	/** Each bar's height (share of the screen), as the scenes' bars. */
	static final float BAR = 0.1F;

	private static @Nullable List<ZFighterOpenings.Cut> cuts;
	private static int tick = -1, total, back;
	private static float yaw, pitch;
	/** Where the camera was as the last cut ended (x, y, z, yaw, pitch), for the flight home. */
	private static double[] last = new double[5];

	private ZFighterOpeningsClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ZFighterOpenings.Film.TYPE, (film, context) -> start(film));
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (tick >= 0 && !minecraft.isPaused()) {
				hold(minecraft);
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (tick >= 0 && !minecraft.isPaused() && ++tick >= total) {
				stop();
			}
		});
		HudElementRegistry.addLast(JaymosPowers.id("zfighter_opening_bars"), (HudElement)ZFighterOpeningsClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			tick = -1;
			cuts = null;
		});
	}

	private static void start(ZFighterOpenings.Film film) {
		cuts = film.cuts();
		back = Math.max(1, film.back());
		yaw = film.yaw();
		pitch = film.pitch();
		total = back;
		for (ZFighterOpenings.Cut cut : cuts) {
			total += Math.max(1, cut.ticks());
		}
		tick = 0;
	}

	private static void stop() {
		tick = -1;
		cuts = null;
		// the keys still held down count again
		KeyMapping.setAll();
	}

	/** Whether an opening has the camera (the plain FOV, and the scenes wait under it). */
	public static boolean filming() {
		return tick >= 0;
	}

	/** Every key let go, and the view held where the film will hand it back. */
	private static void hold(Minecraft minecraft) {
		KeyMapping.releaseAll();
		LocalPlayer self = minecraft.player;
		if (self != null) {
			self.setYRot(yaw);
			self.yRotO = yaw;
			self.setYHeadRot(yaw);
			self.setXRot(pitch);
			self.xRotO = pitch;
		}
	}

	/**
	 * Where the camera is this frame ({x, y, z, yaw, pitch, detached}), or null when no opening plays. Detached (1) while
	 * it's away from your eyes; 0 once it's home.
	 */
	public static double @Nullable [] camera(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		List<ZFighterOpenings.Cut> film = cuts;
		if (tick < 0 || film == null || self == null) {
			return null;
		}
		float t = tick + partialTicks;
		for (ZFighterOpenings.Cut cut : film) {
			int length = Math.max(1, cut.ticks());
			if (t < length) {
				double[] at = frame(minecraft, cut, t / length, partialTicks);
				last = at;
				return new double[] {at[0], at[1], at[2], at[3], at[4], 1.0};
			}
			t -= length;
		}
		// home into the eyes
		ZFighterOpenings.Cut end = film.get(film.size() - 1);
		double[] from = frame(minecraft, end, 1.0F, partialTicks);
		float k = smooth(t / back);
		Vec3 eye = self.getEyePosition(partialTicks);
		double x = Mth.lerp(k, from[0], eye.x), y = Mth.lerp(k, from[1], eye.y), z = Mth.lerp(k, from[2], eye.z);
		float camYaw = (float)from[3] + Mth.wrapDegrees(yaw - (float)from[3]) * k;
		float camPitch = Mth.lerp(k, (float)from[4], pitch);
		return new double[] {x, y, z, camYaw, camPitch, k < 0.97F ? 1.0 : 0.0};
	}

	/** The camera {@code share} of the way through {@code cut}: eased from its start to its end, looking at its mark. */
	private static double[] frame(Minecraft minecraft, ZFighterOpenings.Cut cut, float share, float partialTicks) {
		float k = smooth(share);
		Vec3 at = cut.from().lerp(cut.to(), k);
		Entity who = cut.entity() < 0 || minecraft.level == null ? null : minecraft.level.getEntity(cut.entity());
		Vec3 look = who != null ? who.getPosition(partialTicks).add(0.0, who.getBbHeight() * 0.5, 0.0) : cut.look();
		Vec3 to = look.subtract(at);
		float camYaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float camPitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		return new double[] {at.x, at.y, at.z, camYaw, Mth.clamp(camPitch, -89.0F, 89.0F)};
	}

	private static float smooth(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (tick < 0) {
			return;
		}
		// full through the cuts; fading as the camera comes home
		float t = tick + delta.getGameTimeDeltaPartialTick(false);
		float shown = 1.0F - smooth((t - (total - back)) / back);
		if (shown <= 0.0F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
