package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.Storms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Flying into a cloud (Andy's pick from BetterWeather Renewed's in-cloud fog, our own code): with the camera inside one of
 * the cloud decks ({@link CloudDecks}) or a storm cell's cloud ({@link StormsClient}), the world closes in to a few blocks
 * of white, or of a storm's dark grey, eased in and out as you go in and come out. The decks thin toward their edges, so
 * skimming one is a haze and the middle of a storm's base a wall. {@code CalamityFogMixin} lays it on the game's fog.
 */
public final class CloudFog {
	/** How far you see in the thickest cloud and in a deck's thinnest (blocks), and how far past a deck's slices it reaches. */
	public static final float SIGHT = 10.0F, THIN_SIGHT = 48.0F, EDGE = 3.0F;
	/** A storm's cloud: how far below and above its base the cloud runs (blocks), and its colour against a deck's white. */
	static final float STORM_BELOW = 6.0F, STORM_DEPTH = 30.0F, STORM_GREY = 0.45F;
	/** How much of the way to the new fog it goes each tick. */
	static final float EASE = 0.15F;

	/** How deep in cloud the camera is (0 to 1), and how grey that cloud is (0 white, 1 a storm's grey), eased. */
	public static float thick, grey;

	private CloudFog() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(CloudFog::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || level.dimension() != Level.OVERWORLD) {
			thick = grey = 0.0F;
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		float deck = 0.0F;
		for (int d = 0; d < CloudDecks.BASE.length; d++) {
			float base = CloudDecks.BASE[d];
			if (Float.isNaN(base)) {
				continue;
			}
			// thickest at the middle of the deck's slices, fading out a few blocks past either face
			float half = CloudDecks.DEPTH[d] * 0.5F + EDGE, mid = base + CloudDecks.DEPTH[d] * 0.5F;
			float in = 1.0F - Mth.clamp((float)Math.abs(eye.y - mid) / half, 0.0F, 1.0F);
			deck = Math.max(deck, in * Math.min(1.0F, CloudDecks.DENSITY[d] * 1.6F));
		}
		float storm = 0.0F;
		for (Storm s : Storms.CLIENT) {
			float over = s.over(eye.x, eye.z);
			if (over <= 0.0F) {
				continue;
			}
			// the base, lowered over a supercell's core; a thunderstorm's tower runs higher over its middle
			double dx = eye.x - s.x, dz = eye.z - s.z;
			float middle = 1.0F - (float)Math.min(1.0, Math.sqrt(dx * dx + dz * dz) / s.radius);
			float bottom = StormsClient.CLOUD_Y - STORM_BELOW - (s.kind == Storm.SUPERCELL ? 25.0F * middle : 0.0F);
			float top = StormsClient.CLOUD_Y + STORM_DEPTH + StormsClient.TOWER[s.kind] * s.strength()
				* Mth.clamp((middle - (1.0F - StormsClient.TOWER_SPREAD)) / StormsClient.TOWER_SPREAD, 0.0F, 1.0F);
			if (eye.y < bottom - EDGE || eye.y > top + EDGE) {
				continue;
			}
			float edge = (float)Math.min(eye.y - (bottom - EDGE), top + EDGE - eye.y) / EDGE;
			storm = Math.max(storm, over * Mth.clamp(edge, 0.0F, 1.0F));
		}
		float to = Math.max(deck, storm);
		float greyTo = to > 0.0F ? storm / to : grey;
		thick += (to - thick) * EASE;
		grey += (greyTo - grey) * EASE;
		if (thick < 0.002F) {
			thick = 0.0F;
		}
	}

	/** The fog colour (red, green, blue) for the cloud the camera is in, lit as the clouds are. */
	public static float[] colour() {
		float light = Mth.clamp(CloudDecks.LIGHT_NOW, 0.08F, 1.0F);
		float shade = Mth.lerp(grey, 0.92F, STORM_GREY) * light;
		return new float[] {shade, shade, Math.min(1.0F, shade * 1.03F)};
	}

	/** How far you see in it. */
	public static float sight() {
		return Mth.lerp(thick, THIN_SIGHT, SIGHT);
	}
}
