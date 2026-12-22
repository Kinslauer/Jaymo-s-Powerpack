package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.jaymospowers.power.nanite.mob.NaniteAbilities;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.WoolMix;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A nanite sheep's wool, in everyone's game: the color of the ground right under its four hooves. Each hoof is
 * followed as it swings (the way the game swings a walking sheep's legs), the pixels of the block right under it are read
 * (a few for each hoof, where it stands on them), and they're mixed into one color the way eyes see color (see WoolMix:
 * no muddy browns from colors that aren't brown). The wool drifts toward that mix, taking about half a second to catch up.
 * Hiding (see NaniteAbilities.HIDING), it takes on the most common color all round it (the grass it's in, not the grass and
 * the flowers mixed), and fast. A sheep someone
 * dyed keeps their color. (Shearing gives the dye nearest it: see NaniteAbilities.sheep.)
 */
public final class SheepWool {
	private SheepWool() {
	}

	/** Each nanite sheep's wool now, in OKLab (see WoolMix), by its entity's number. */
	private static final Map<Integer, float[]> WOOL = new HashMap<>();
	private static @Nullable ClientLevel lastLevel;
	/** How far from you a sheep's wool is worked out (blocks). */
	private static final double RANGE = 64.0;
	/** How much of the way the wool goes toward the mix each tick, walking and hiding. */
	private static final float DRIFT = 0.12F;
	private static final float DRIFT_HIDING = 0.3F;
	/** Wool is a little lighter than the ground it matches (it's fluffy, and catches the light), except when it's hiding. */
	private static final float FLUFF = 0.16F;
	/** Each leg: across (model pixels, toward its left), where its top is along the body (model pixels, toward its back), its swing's phase. */
	private static final float[][] LEGS = {{-3.0F, 7.0F, 0.0F}, {3.0F, 7.0F, Mth.PI}, {-3.0F, -5.0F, Mth.PI}, {3.0F, -5.0F, 0.0F}};
	private static final float LEG_LENGTH = 12.0F;
	/** Where the pixels are read under each hoof (model pixels from its middle; a hoof is 4 across). */
	private static final float[][] TOES = {{-1.25F, -1.25F}, {1.25F, -1.25F}, {-1.25F, 1.25F}, {1.25F, 1.25F}};
	/** Hiding: how far round it the ground and plants are read (blocks), and how far apart. */
	private static final double AROUND = 1.0;
	private static final double AROUND_STEP = 0.5;

	public static void tick(final Minecraft minecraft) {
		final ClientLevel level = minecraft.level;
		final LocalPlayer player = minecraft.player;
		if (level != lastLevel) {
			WOOL.clear();
			lastLevel = level;
		}
		if (level == null || player == null || minecraft.isPaused()) {
			return;
		}
		final Set<Integer> seen = new HashSet<>();
		for (Sheep sheep : level.getEntitiesOfClass(Sheep.class, player.getBoundingBox().inflate(RANGE), one -> NaniteMobs.is(one) && !dyed(one))) {
			seen.add(sheep.getId());
			final boolean hiding = hiding(sheep);
			final float[] mix = hiding ? around(level, sheep) : underfoot(level, sheep);
			final float[] wool = WOOL.get(sheep.getId());
			if (mix == null) {
				continue; // (nothing to read under it: in the air, or in water; it keeps the color it had)
			}
			if (!hiding) {
				mix[0] += (1.0F - mix[0]) * FLUFF;
			}
			if (wool == null) {
				WOOL.put(sheep.getId(), mix); // (just seen: it already is the color)
			} else {
				final float drift = hiding ? DRIFT_HIDING : DRIFT;
				for (int i = 0; i < 3; i++) {
					wool[i] += (mix[i] - wool[i]) * drift;
				}
			}
		}
		WOOL.keySet().retainAll(seen);
	}

	/** The wool color to draw (ARGB), or null to leave the game's own (not a nanite sheep, dyed, or not worked out yet). */
	public static @Nullable Integer color(final Sheep sheep) {
		final float[] wool = WOOL.get(sheep.getId());
		return wool == null || dyed(sheep) ? null : 0xFF000000 | WoolMix.rgb(wool);
	}

	/** Is this nanite sheep hiding right now (it holds still, head down, see NaniteAbilities.HIDING)? */
	public static boolean hiding(final Entity sheep) {
		return sheep.getAttached(NaniteAbilities.HIDING) != null;
	}

	private static boolean dyed(final Sheep sheep) {
		return Boolean.TRUE.equals(sheep.getAttached(NaniteAbilities.OWN_COLOR));
	}

	/** The pixels right under its four hooves, where each one is in its swing, mixed. */
	private static float @Nullable [] underfoot(final ClientLevel level, final Sheep sheep) {
		final WoolMix mix = new WoolMix();
		final float size = sheep.isBaby() ? 0.5F : 1.0F;
		// the model is drawn mirrored across and turned to face the way the sheep's body faces (as the game draws it)
		final double turn = Math.toRadians(180.0 - sheep.yBodyRot);
		final double cos = Math.cos(turn);
		final double sin = Math.sin(turn);
		final float position = sheep.walkAnimation.position();
		final float speed = Math.min(1.0F, sheep.walkAnimation.speed());
		for (float[] leg : LEGS) {
			final float swing = Mth.cos(position * 0.6662F + leg[2]) * 1.4F * speed;
			final float along = leg[1] + LEG_LENGTH * Mth.sin(swing);
			for (float[] toe : TOES) {
				final double across = -(leg[0] + toe[0]) * size / 16.0;
				final double back = (along + toe[1]) * size / 16.0;
				final double x = sheep.getX() + across * cos + back * sin;
				final double z = sheep.getZ() - across * sin + back * cos;
				mix.add(ground(level, x, sheep.getY(), z));
			}
		}
		return mix.lab();
	}

	/** Hiding: the most common color of the ground and the plants all round it. */
	private static float @Nullable [] around(final ClientLevel level, final Sheep sheep) {
		final WoolMix mix = new WoolMix();
		for (double dx = -AROUND; dx <= AROUND + 1.0E-6; dx += AROUND_STEP) {
			for (double dz = -AROUND; dz <= AROUND + 1.0E-6; dz += AROUND_STEP) {
				final double x = sheep.getX() + dx;
				final double z = sheep.getZ() + dz;
				mix.add(ground(level, x, sheep.getY(), z));
				// a plant there (grass, flowers, ferns): a couple of its pixels, partway up it
				final BlockPos at = BlockPos.containing(x, sheep.getY() + 0.1, z);
				final BlockState plant = level.getBlockState(at);
				if (!plant.isAir() && plant.getCollisionShape(level, at).isEmpty() && plant.getFluidState().isEmpty()) {
					mix.add(ChameleonLook.pixel(plant, at, Direction.SOUTH, x - at.getX(), 0.35), 1.2F);
					mix.add(ChameleonLook.pixel(plant, at, Direction.SOUTH, x - at.getX(), 0.65), 1.2F);
				}
			}
		}
		return mix.common();
	}

	/** The pixel of the ground right under a point (0: nothing there to read, or see-through there). */
	private static int ground(final ClientLevel level, final double x, final double y, final double z) {
		final BlockPos pos = BlockPos.containing(x, y - 0.01, z);
		final BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty()) {
			return 0;
		}
		return ChameleonLook.pixel(state, pos, Direction.UP, x - pos.getX(), z - pos.getZ());
	}

	/** (For the tests) a sheep's wool right now (0xRRGGBB), or -1 if it isn't worked out. */
	public static int now(final Sheep sheep) {
		final float[] wool = WOOL.get(sheep.getId());
		return wool == null ? -1 : WoolMix.rgb(wool);
	}
}
