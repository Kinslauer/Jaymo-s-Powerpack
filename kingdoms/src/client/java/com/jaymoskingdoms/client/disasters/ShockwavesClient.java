package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.disasters.Shockwaves;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The shockwave's ring, seen and felt (Andy's Disasterpiece picks, x-wave; our own code, no shader): a pale band of
 * dust and bent air, a few blocks high, hugging the ground as it rolls out from the blast ({@link Shockwaves}), thinning
 * as it goes. When its front reaches you: a white flash (less indoors), a jolt through the ground ({@link CalamitiesClient#thump})
 * and its boom, late, as a far blast's is. The ringing ears are the server's ({@code Deafened}).
 */
public final class ShockwavesClient {
	private static final Identifier WHITE = JaymosKingdoms.id("textures/astronomy/white.png");
	private static final int FULL_BRIGHT = 15728880;
	/** The band's height at full strength (blocks), the dust skirt trailing it, and its colour. */
	static final float HEIGHT = 5.0F, SKIRT = 7.0F;
	static final int RGB = 0xE8E2D6;
	/** How thick it's drawn at full strength (0-1). */
	static final float THICK = 0.55F;
	/** Segments round it: about one every this many blocks, at least and at most so many. */
	static final float SEGMENT = 3.0F;
	static final int SEGMENTS_LEAST = 24, SEGMENTS_MOST = 180;
	/** The flash at full strength (0-1 of a white screen), how fast it fades a tick; the jolt (degrees of rattle). */
	static final float FLASH = 0.75F, FLASH_FADE = 0.06F, JOLT = 2.2F;

	/** A ring rolling out: where, how far, how strong, the tick it began (this side's game time), and whether it's reached us yet. */
	private static final class Wave {
		final Vec3 at;
		final float reach, strength;
		final long start;
		boolean felt;

		Wave(Vec3 at, float reach, float strength, long start) {
			this.at = at;
			this.reach = reach;
			this.strength = strength;
			this.start = start;
		}
	}

	private static final List<Wave> WAVES = new ArrayList<>();
	private static float flash, flashBefore;
	/** Powers' {@code FlashSettings#flashShare}, once looked up (null: Powers isn't here). */
	private static java.lang.reflect.Method flashShare;
	private static boolean flashShareLooked;

	private ShockwavesClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Shockwaves.Ring.TYPE, (ring, context) -> context.client().execute(() -> {
			ClientLevel level = context.client().level;
			if (level != null) {
				WAVES.add(new Wave(new Vec3(ring.x(), ring.y(), ring.z()), ring.reach(), ring.strength(), level.getGameTime()));
			}
		}));
		ClientTickEvents.END_CLIENT_TICK.register(ShockwavesClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(ShockwavesClient::render);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("shockwave_flash"), ShockwavesClient::drawFlash);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			WAVES.clear();
			flash = flashBefore = 0.0F;
		});
	}

	/** How long (ticks) a plant takes to stand back up after a ring has flattened it, and how fast it whips as it does. */
	static final float RECOVER = 14.0F, WHIP = 0.3F;

	/**
	 * (x-bend, {@link PlantBend}) Adds to {@code lean} (x then z, degrees) the push of every ring whose front has reached
	 * (x, z): {@code most} degrees away from the blast at full strength as the front goes by, whipping back and settling.
	 */
	static void push(double x, double z, float time, float most, float[] lean) {
		for (Wave w : WAVES) {
			double dx = x - w.at.x, dz = z - w.at.z, d = Math.sqrt(dx * dx + dz * dz);
			if (d > w.reach || d < 1.0E-3) {
				continue;
			}
			float since = (float)((radius(w, time) - d) / Shockwaves.SPEED);
			if (since < 0.0F || since > RECOVER * 5.0F) {
				continue;
			}
			float k = most * (float)(w.strength * (1.0 - d / w.reach)) * (float)Math.exp(-since / RECOVER) * Mth.cos(since * WHIP);
			lean[0] += (float)(dx / d) * k;
			lean[1] += (float)(dz / d) * k;
		}
	}

	/** Whether a ring is coming or has just gone by within {@code extra} blocks of (x, z) (plants there should be ready to bend). */
	static boolean near(double x, double z, float time, double extra) {
		for (Wave w : WAVES) {
			double d = Math.sqrt((x - w.at.x) * (x - w.at.x) + (z - w.at.z) * (z - w.at.z));
			if (d <= w.reach + extra && radius(w, time) < d + extra + Shockwaves.SPEED * RECOVER * 5.0F) {
				return true;
			}
		}
		return false;
	}

	private static float radius(Wave w, float time) {
		return (float)((time - w.start) * Shockwaves.SPEED);
	}

	private static void tick(Minecraft minecraft) {
		flashBefore = flash;
		flash = Math.max(0.0F, flash - FLASH_FADE);
		ClientLevel level = minecraft.level;
		if (level == null || WAVES.isEmpty()) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		long now = level.getGameTime();
		for (Wave w : WAVES) {
			if (w.felt) {
				continue;
			}
			double d = eye.distanceTo(w.at);
			if (d > w.reach) {
				w.felt = true;
			} else if (radius(w, now) >= d) {
				w.felt = true;
				float share = (float)(w.strength * (1.0 - d / w.reach));
				if (!level.canSeeSky(BlockPos.containing(eye))) {
					share *= Shockwaves.INDOORS;
				}
				flash = Math.max(flash, FLASH * share);
				CalamitiesClient.thump = Math.max(CalamitiesClient.thump, JOLT * share);
				level.playLocalSound(eye.x, eye.y, eye.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 0.6F + 2.0F * share, 0.35F, false);
			}
		}
		WAVES.removeIf(w -> w.felt && radius(w, now) > w.reach + SKIRT);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || WAVES.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PoseStack poseStack = context.poseStack();
		for (Wave w : WAVES) {
			float r = radius(w, time);
			if (r <= 0.5F || r > w.reach + SKIRT) {
				continue;
			}
			float fade = Mth.clamp(1.0F - r / w.reach, 0.0F, 1.0F);
			float alpha = THICK * w.strength * fade;
			if (alpha <= 0.01F) {
				continue;
			}
			float height = 1.0F + HEIGHT * w.strength * (0.4F + 0.6F * fade);
			int n = Mth.clamp(Mth.ceil(r * Mth.TWO_PI / SEGMENT), SEGMENTS_LEAST, SEGMENTS_MOST);
			float[] gx = new float[n + 1], gz = new float[n + 1], gy = new float[n + 1], sy = new float[n + 1];
			boolean[] there = new boolean[n + 1];
			float inner = Math.max(0.0F, r - SKIRT);
			for (int i = 0; i <= n; i++) {
				double a = i * Mth.TWO_PI / n;
				double x = w.at.x + Math.cos(a) * r, z = w.at.z + Math.sin(a) * r;
				double ix = w.at.x + Math.cos(a) * inner, iz = w.at.z + Math.sin(a) * inner;
				int bx = Mth.floor(x), bz = Mth.floor(z);
				there[i] = level.hasChunk(bx >> 4, bz >> 4) && level.hasChunk(Mth.floor(ix) >> 4, Mth.floor(iz) >> 4);
				gx[i] = (float)(x - camera.x);
				gz[i] = (float)(z - camera.z);
				gy[i] = there[i] ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - (float)camera.y : 0.0F;
				sy[i] = there[i] ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(ix), Mth.floor(iz)) - (float)camera.y : 0.0F;
			}
			int base = ARGB.color(Math.round(alpha * 255.0F), RGB), clear = ARGB.color(0, RGB);
			float cosInner = inner / Math.max(r, 1.0E-3F);
			poseStack.pushPose();
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WHITE), (pose, buffer) -> {
				for (int i = 0; i < n; i++) {
					if (!there[i] || !there[i + 1]) {
						continue;
					}
					// the band: thick at the ground, gone at its top
					vertex(buffer, pose, gx[i], gy[i] - 0.5F, gz[i], base, 0.0F, 1.0F);
					vertex(buffer, pose, gx[i + 1], gy[i + 1] - 0.5F, gz[i + 1], base, 1.0F, 1.0F);
					vertex(buffer, pose, gx[i + 1], gy[i + 1] + height, gz[i + 1], clear, 1.0F, 0.0F);
					vertex(buffer, pose, gx[i], gy[i] + height, gz[i], clear, 0.0F, 0.0F);
					// the dust skirt it drags behind it over the ground
					float ix0 = (float)((gx[i] + camera.x - w.at.x) * cosInner + w.at.x - camera.x);
					float iz0 = (float)((gz[i] + camera.z - w.at.z) * cosInner + w.at.z - camera.z);
					float ix1 = (float)((gx[i + 1] + camera.x - w.at.x) * cosInner + w.at.x - camera.x);
					float iz1 = (float)((gz[i + 1] + camera.z - w.at.z) * cosInner + w.at.z - camera.z);
					vertex(buffer, pose, ix0, sy[i] + 0.15F, iz0, clear, 0.0F, 0.0F);
					vertex(buffer, pose, ix1, sy[i + 1] + 0.15F, iz1, clear, 1.0F, 0.0F);
					vertex(buffer, pose, gx[i + 1], gy[i + 1] + 0.6F, gz[i + 1], base, 1.0F, 1.0F);
					vertex(buffer, pose, gx[i], gy[i] + 0.6F, gz[i], base, 0.0F, 1.0F);
				}
			});
			poseStack.popPose();
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour, float u, float v) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	private static void drawFlash(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float a = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), flashBefore, flash);
		if (a <= 0.005F) {
			return;
		}
		a = tamed(Math.min(1.0F, a));
		if (a <= 0.005F) {
			return;
		}
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.color(Math.round(a * 255.0F), 0xFFFFFF));
	}

	/**
	 * The flash as this player has chosen to see it (Andy's accessibility pick b1, 2026-12-19): Jaymo's Powers' Flashes
	 * setting, by reflection ({@code FlashSettings#flashShare}: as is, at most two-thirds on Soft, none on Off); as is
	 * without Powers.
	 */
	private static float tamed(float share) {
		if (flashShare == null && !flashShareLooked) {
			flashShareLooked = true;
			try {
				flashShare = Class.forName("com.jaymospowers.client.FlashSettings").getMethod("flashShare", float.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				flashShare = null;
			}
		}
		if (flashShare == null) {
			return share;
		}
		try {
			return (float)flashShare.invoke(null, share);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return share;
		}
	}
}
