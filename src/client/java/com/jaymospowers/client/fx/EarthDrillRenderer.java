package com.jaymospowers.client.fx;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.core.EarthDrill;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Deepbore, seen by everyone near ({@link EarthDrill}): clods torn up out of the ground and packed into a drill of stone and earth with two
 * great blades wound round it, turning; coming down on its mark, or up out of the ground with the Worldmaw inside it; and falling to pieces.
 *
 * <p>Cost a frame, at the most: about 500 quads, and about half that in low-end mode.
 */
public final class EarthDrillRenderer {
	private static final double VIEW_DISTANCE = 200.0;
	private static final int[] SOIL = {0x7A5C3A, 0x8A8680, 0x6B4A2E, 0x5F5C5A, 0x967650};

	private EarthDrillRenderer() {
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(EarthDrillRenderer::render);
	}

	/** Whether {@code entity} is under the ground just now, inside the drill, and so not drawn ({@code EarthDrillHiddenMixin}). */
	public static boolean hidden(Entity entity) {
		if (!(entity instanceof Player player)) {
			return false;
		}
		EarthDrill.Bore bore = player.getAttached(EarthDrill.BORE);
		return bore != null && bore.under(player.level().getGameTime() - bore.start());
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Player player : level.players()) {
			EarthDrill.Bore bore = player.getAttached(EarthDrill.BORE);
			if (bore == null) {
				continue;
			}
			float t = level.getGameTime() - bore.start() + partial;
			if (t < 0.0F || t > EarthDrill.OVER || bore.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE && bore.from().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			// their own eyes are inside it: the pieces alone, or they would see nothing
			boolean inside = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
			boolean low = LowEndMode.on();
			context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
				if (bore.body()) {
					body(buffer, pose, bore, camera, t, low, inside);
				} else {
					called(buffer, pose, bore, camera, t, low);
				}
			});
		}
	}

	/** The Sorcerer's: gathered high up, and down. */
	private static void called(VertexConsumer buffer, PoseStack.Pose pose, EarthDrill.Bore bore, Vec3 camera, float t, boolean low) {
		Vec3 at = bore.at().subtract(camera);
		double size = bore.size();
		if (t < EarthDrill.GATHER) {
			float made = t / EarthDrill.GATHER;
			// each clod leaves the ground in its turn and winds up into it
			int clods = low ? 16 : 34;
			for (int k = 0; k < clods; k++) {
				float gone = Mth.clamp((made - 0.55F * k / clods) / 0.45F, 0.0F, 1.0F);
				if (gone <= 0.0F || gone >= 1.0F) {
					continue;
				}
				double r = Mth.lerp(gone, 5.0 + 9.0 * Flat.hash(bore.seed(), k, 0), EarthDrill.WIDE * 0.6) * size;
				float a = Flat.hash(bore.seed(), k, 1) * Mth.TWO_PI + gone * 5.0F;
				Flat.cube(buffer, pose, at.add(Math.cos(a) * r, gone * gone * (EarthDrill.HIGH + 6.0), Math.sin(a) * r), 0.45F + 0.5F * Flat.hash(bore.seed(), k, 2), a, SOIL[k % SOIL.length]);
			}
			drill(buffer, pose, at.add(0.0, EarthDrill.HIGH, 0.0), 1.0, size * Mth.clamp((made - 0.2F) / 0.8F, 0.0F, 1.0F), t * (0.1F + 0.5F * made), low);
			return;
		}
		if (t < EarthDrill.STRUCK) {
			float share = (t - EarthDrill.GATHER) / EarthDrill.FALL;
			drill(buffer, pose, at.add(0.0, Mth.lerp(share * share, EarthDrill.HIGH, -3.0), 0.0), 1.0, size, t * 0.7F, low);
			return;
		}
		float after = t - EarthDrill.STRUCK, crumbled = Mth.clamp((after - EarthDrill.GRIND) / EarthDrill.FADE, 0.0F, 1.0F);
		if (crumbled < 1.0F) {
			drill(buffer, pose, at.add(0.0, -3.0 - Math.min(after, EarthDrill.GRIND) * 0.28 - crumbled * 6.0, 0.0), 1.0, size * (1.0F - 0.5F * crumbled), t * 0.9F * (1.0F - crumbled * 0.3F), low);
		}
		thrown(buffer, pose, bore, at, after, low);
	}

	/** The Worldmaw's: down where it stood, a mound that runs along the ground, and up. */
	private static void body(VertexConsumer buffer, PoseStack.Pose pose, EarthDrill.Bore bore, Vec3 camera, float t, boolean low, boolean inside) {
		double size = bore.size(), tall = EarthDrill.TALL * size;
		if (t < EarthDrill.UNDER) {
			float share = t / EarthDrill.UNDER;
			if (!inside) {
				double small = size * 0.45;
				drill(buffer, pose, bore.from().subtract(camera).add(0.0, -EarthDrill.TALL * small * share * share, 0.0), 1.0, small * Math.min(1.0, share * 3.0), t * 0.8F, low);
			}
			return;
		}
		Vec3 at = bore.at().subtract(camera);
		if (t < EarthDrill.STRUCK) {
			float share = Mth.clamp((t - EarthDrill.UNDER) / (EarthDrill.GATHER - EarthDrill.UNDER), 0.0F, 1.0F);
			Vec3 way = bore.from().lerp(bore.at(), share).subtract(camera);
			// under its mark the ground swells
			float swell = 0.6F + 0.9F * Mth.clamp((t - EarthDrill.GATHER) / EarthDrill.FALL, 0.0F, 1.0F);
			for (int k = 0; k < (low ? 7 : 13); k++) {
				float a = k * 2.4F + t * 0.2F;
				double r = 1.7 * Math.sqrt(k / 13.0) * swell;
				Flat.cube(buffer, pose, way.add(Math.cos(a) * r, 0.1 + 0.5 * swell * Math.abs(Mth.sin(t * 0.9F + k)) * (1.0 - k / 16.0), Math.sin(a) * r), 0.5F * swell, a, SOIL[k % SOIL.length]);
			}
			return;
		}
		float after = t - EarthDrill.STRUCK;
		if (!inside && after < 26.0F) {
			double up = after < 6.0F ? 1.0 - Math.pow(1.0 - after / 6.0, 2.0) : 1.0 - Math.pow((after - 6.0) / 20.0, 2.0);
			drill(buffer, pose, at.add(0.0, tall * up, 0.0), -1.0, size, t * 0.9F, low);
		}
		thrown(buffer, pose, bore, at, after, low);
	}

	/** What the breaking through throws up, and lets fall. */
	private static void thrown(VertexConsumer buffer, PoseStack.Pose pose, EarthDrill.Bore bore, Vec3 at, float after, boolean low) {
		for (int k = 0; k < (low ? 14 : 30); k++) {
			// three spurts: as it breaks through, and as it goes on grinding
			float age = after - (k % 3) * 11.0F;
			if (age < 0.0F) {
				continue;
			}
			double out = (0.25 + 0.4 * Flat.hash(bore.seed(), k, 3)) * bore.size(), up = 0.8 + 0.7 * Flat.hash(bore.seed(), k, 4), high = up * age - 0.04 * age * age;
			if (high < -2.0) {
				continue;
			}
			float a = Flat.hash(bore.seed(), k, 5) * Mth.TWO_PI;
			Flat.cube(buffer, pose, at.add(Math.cos(a) * (2.0 + out * age), high, Math.sin(a) * (2.0 + out * age)), 0.35F + 0.55F * Flat.hash(bore.seed(), k, 6), a + age * 0.2F, SOIL[k % SOIL.length]);
		}
	}

	/**
	 * The drill itself, its point at {@code tip}: a cone of courses of stone, a collar over it, and two blades wound round. {@code way}: 1 with
	 * its body above the point (it bores down), -1 with it below.
	 */
	private static void drill(VertexConsumer buffer, PoseStack.Pose pose, Vec3 tip, double way, double size, float turn, boolean low) {
		if (size <= 0.02) {
			return;
		}
		int courses = low ? 5 : 9, sides = low ? 8 : 12;
		for (int j = 0; j < courses; j++) {
			double a = j / (double)courses, b = (j + 1) / (double)courses;
			for (int i = 0; i < sides; i++) {
				float left = turn + i * Mth.TWO_PI / sides, right = turn + (i + 1) * Mth.TWO_PI / sides;
				int color = Flat.shade(SOIL[(i * 3 + j * 2) % SOIL.length], 0.7F + 0.3F * Mth.abs(Mth.cos(left)));
				Flat.both(buffer, pose, on(tip, way, size, a, left, 0.0), color, on(tip, way, size, a, right, 0.0), color, on(tip, way, size, b, right, 0.0), color, on(tip, way, size, b, left, 0.0), color);
			}
		}
		// its back
		for (int i = 0; i < sides; i++) {
			float left = turn + i * Mth.TWO_PI / sides, right = turn + (i + 1) * Mth.TWO_PI / sides;
			int color = Flat.shade(SOIL[i % SOIL.length], 0.6F);
			Vec3 middle = tip.add(0.0, way * EarthDrill.TALL * size, 0.0);
			Flat.both(buffer, pose, on(tip, way, size, 1.0, left, 0.0), color, on(tip, way, size, 1.0, right, 0.0), color, middle, color, middle, color);
		}
		int steps = low ? 18 : 36;
		int edge = Flat.shade(0xC9C2B4, 1.0F), root = Flat.shade(0x5A5148, 1.0F);
		for (int blade = 0; blade < 2; blade++) {
			for (int j = 0; j < steps; j++) {
				double a = j / (double)steps, b = (j + 1) / (double)steps;
				float ta = turn + blade * Mth.PI + (float)a * 14.0F, tb = turn + blade * Mth.PI + (float)b * 14.0F;
				Flat.both(buffer, pose, on(tip, way, size, a, ta, 0.0), root, on(tip, way, size, a, ta, 0.9), edge, on(tip, way, size, b, tb, 0.9), edge, on(tip, way, size, b, tb, 0.0), root);
			}
		}
	}

	/** A point on its side, {@code share} of the way from the point to the back, {@code out} blocks (at full width) off it. */
	private static Vec3 on(Vec3 tip, double way, double size, double share, float angle, double out) {
		double width = share < 0.72 ? share / 0.72 : 1.0, r = (EarthDrill.WIDE * width + out * Math.min(1.0, share * 3.0)) * size;
		return tip.add(Math.cos(angle) * r, way * share * EarthDrill.TALL * size, Math.sin(angle) * r);
	}
}
