package com.jaymospowers.client.power.nanite.cloud;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.look.Pixels;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.InsideLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The glider with an elytra inside: the elytra itself in cubes, its two wings spread out the way it flies
 * (swept back a little, tips raised), a cube for each pixel of its picture: the elytra of your cape if you have one
 * (picked the way the game picks it), else the elytra's own.
 */
final class ElytraShape {
	private ElytraShape() {
	}

	private static final float PX = 1.0F / 16.0F;
	/** Bigger than a worn one: each of its pixels a cube this many pixels across. */
	private static final float SCALE = 1.25F;
	/** Swept back, and the tips raised (per pixel out from the middle). */
	private static final float SWEEP_COS = 0.906F;
	private static final float SWEEP_SIN = 0.423F;
	private static final float DIHEDRAL = 0.15F;
	/** Where the wings' front edge is at the middle (pixels ahead of your feet), and how high they ride. */
	private static final float LEAD = 9.0F;
	private static final float RIDE = 1.5F;
	/** The elytra's own picture (no cape). */
	static final Identifier OWN = Identifier.withDefaultNamespace("textures/entity/equipment/wings/elytra.png");

	private static final Map<Identifier, FormShape> CACHE = new LinkedHashMap<>(8, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(final Map.Entry<Identifier, FormShape> eldest) {
			return this.size() > 8;
		}
	};

	/** This player's elytra glider, or null if there's no elytra inside them that still flies. */
	static @Nullable FormShape forPlayer(final PlayerFrame frame) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !(minecraft.level.getEntity(frame.entityId) instanceof AbstractClientPlayer player)) {
			return null;
		}
		final ItemStack elytra = InsideLook.of(player).get(InsideKind.ELYTRA);
		if (elytra.isEmpty() || elytra.isDamageableItem() && elytra.nextDamageWillBreak()) {
			return null;
		}
		return of(texture(player));
	}

	/** The picture its wings wear: the way the game picks it for a worn elytra. */
	private static Identifier texture(final AbstractClientPlayer player) {
		final PlayerSkin skin = player.getSkin();
		if (skin.elytra() != null) {
			return skin.elytra().texturePath();
		}
		if (skin.cape() != null && player.isModelPartShown(PlayerModelPart.CAPE)) {
			return skin.cape().texturePath();
		}
		return OWN;
	}

	static @Nullable FormShape of(final Identifier texture) {
		synchronized (CACHE) {
			final FormShape known = CACHE.get(texture);
			if (known != null) {
				return known;
			}
		}
		final Pixels.Image image = Pixels.read(texture);
		if (image == null || image.width() < 46) {
			// (a cape not downloaded yet: the elytra's own for now, and the cape's next time)
			return texture.equals(OWN) ? null : of(OWN);
		}
		final float k = image.width() / 64.0F;
		final List<float[]> spots = new ArrayList<>();
		final List<Integer> colors = new ArrayList<>();
		// a wing: the outside of the worn elytra's wing (10 pixels across, 20 long), from its root out to its tip; the other
		// is its mirror image, as on a worn one
		for (int side = -1; side <= 1; side += 2) {
			for (int v = 0; v < 20; v++) {
				for (int u = 0; u < 10; u++) {
					final int argb = image.at(Math.min(image.width() - 1, (int) ((36 + u) * k)), Math.min(image.height() - 1, (int) ((2 + v) * k)));
					if ((argb >>> 24) < 26) {
						continue;
					}
					final float out = (v + 0.5F) * SCALE;
					final float back = (9.5F - u) * SCALE;
					final float x = side * (0.75F + out * SWEEP_COS);
					final float z = LEAD - back - out * SWEEP_SIN;
					final float y = RIDE + out * DIHEDRAL;
					// two layers: the picture on top, a little darker underneath
					spots.add(new float[] {x * PX, (y + 0.5F) * PX, z * PX});
					colors.add(0xFF000000 | argb & 0xFFFFFF);
					spots.add(new float[] {x * PX, (y - 0.5F) * PX, z * PX});
					colors.add(darker(argb));
				}
			}
		}
		if (spots.isEmpty()) {
			return null;
		}
		final int count = spots.size();
		final float[] flat = new float[count * 3];
		final float[] halves = new float[count * 3];
		final int[] faces = new int[count * 6];
		for (int s = 0; s < count; s++) {
			System.arraycopy(spots.get(s), 0, flat, s * 3, 3);
			halves[s * 3] = SCALE * 0.5F * PX;
			halves[s * 3 + 1] = 0.5F * PX;
			halves[s * 3 + 2] = SCALE * 0.5F * PX;
			java.util.Arrays.fill(faces, s * 6, s * 6 + 6, colors.get(s));
		}
		// (cubes the wings don't need tuck away at the middle, where the wings meet)
		final FormShape shape = new FormShape(flat, 0.5F * PX, new int[count], faces, 0.0F, RIDE * PX, (LEAD - 3.0F) * PX, true, true, true,
			halves, null);
		synchronized (CACHE) {
			CACHE.put(texture, shape);
		}
		return shape;
	}

	private static int darker(final int argb) {
		final int r = (argb >> 16 & 0xFF) * 3 / 4;
		final int g = (argb >> 8 & 0xFF) * 3 / 4;
		final int b = (argb & 0xFF) * 3 / 4;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
