package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.ZFighterMoonStart;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The home world in the Pale Moon's sky (Andy's Z Fighter beat sheet Y1, wave 6 q6: "Yes, always"). From anywhere on the
 * moon the Overworld hangs big in the black sky at {@link ZFighterMoonStart#HOME_DIR}, drawn in the star map's blocky pixel
 * style ({@link ZFighterSpaceArt}: its blue seas and green land) and lit on the side the sun is on, its night side dark.
 * Drawn over the world as the hud's first layer, where its direction falls on the screen (so a start's opening, whose last
 * shot holds on it, shows it too); behind a hill or a roof it
 * isn't drawn (its line to the sky is checked a few times a second).
 */
public final class MoonHomeSky {
	/** How far (blocks) its line must run clear to be seen, how often that's checked (ticks), and how fast it fades. */
	static final double SEE_RANGE = 160.0;
	static final int SEE_TICKS = 5;
	static final float FADE = 0.15F;

	private static float seen;
	private static boolean open;
	private static long clock;

	private MoonHomeSky() {
	}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosPowers.id("moon_home_sky"), MoonHomeSky::draw);
		ClientTickEvents.END_CLIENT_TICK.register(MoonHomeSky::tick);
	}

	private static boolean onMoon(Minecraft minecraft) {
		return minecraft.level != null && minecraft.player != null && minecraft.level.dimension() == ZFighterSpace.DESTS[ZFighterSpace.MOON].level();
	}

	private static void tick(Minecraft minecraft) {
		clock++;
		if (!onMoon(minecraft)) {
			seen = 0.0F;
			return;
		}
		if (clock % SEE_TICKS == 0) {
			Vec3 eye = minecraft.gameRenderer.mainCamera().position();
			open = minecraft.level.clip(new ClipContext(eye, eye.add(ZFighterMoonStart.HOME_DIR.scale(SEE_RANGE)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, minecraft.player)).getType() == HitResult.Type.MISS;
		}
		seen = Mth.clamp(seen + (open ? FADE : -FADE), 0.0F, 1.0F);
	}

	/** Where the sun is in the moon's sky: east (+x) at dawn, overhead at noon, by the moon's own eight-day day ({@link Solar#dayTime}). */
	private static Vec3 sun(ClientLevel level, float partial) {
		long time = Solar.dayTime(level);
		double turn = Math.PI * 2.0 * ((time - 6000L + partial) / 24000.0);
		return new Vec3(-Math.sin(turn), Math.cos(turn), 0.0);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!onMoon(minecraft) || seen < 0.5F || minecraft.gui.screen() != null) {
			return;
		}
		Camera camera = minecraft.gameRenderer.mainCamera();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (tan <= 0.0 || width <= 0 || height <= 0) {
			return;
		}
		double aspect = width / (double)height;
		Vec3 forward = vec(camera.forwardVector()), left = vec(camera.leftVector()), up = vec(camera.upVector());
		Vec3 dir = ZFighterMoonStart.HOME_DIR;
		double depth = dir.dot(forward);
		if (depth < 0.05) {
			return;
		}
		double nx = -dir.dot(left) / depth / (tan * aspect), ny = dir.dot(up) / depth / tan;
		float r = (float)(Math.tan(Math.toRadians(ZFighterMoonStart.HOME_SIZE)) / depth / tan * height / 2.0);
		float cx = (float)(width / 2.0 * (1.0 + nx)), cy = (float)(height / 2.0 * (1.0 - ny));
		if (cx + r < 0 || cx - r > width || cy + r < 0 || cy - r > height) {
			return;
		}
		// the sun's side, as it falls across the screen
		Vec3 sun = sun(minecraft.level, delta.getGameTimeDeltaPartialTick(false));
		float lx = (float)-sun.dot(left), ly = (float)-sun.dot(up);
		ZFighterSpaceArt.world(graphics, ZFighterSpace.HOME_INDEX, cx, cy, r, cx + lx * r * 3.0F, cy + ly * r * 3.0F);
	}

	private static Vec3 vec(org.joml.Vector3fc v) {
		return new Vec3(v.x(), v.y(), v.z());
	}
}
