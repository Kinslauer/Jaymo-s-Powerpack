package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.nanite.form.SuitColors;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Gear made of nanites flowing on and off instead of popping in (Andy's nanite pick D8): how far each piece has poured,
 * by entity and piece, running up while it's on and back down once it's off, over the same half second the nanite body
 * takes to fuse into skin (C1). While a piece pours, violet motes stream off the body.
 */
public final class NanoPour {
	/** A piece's pour, on or off (ticks): C1's fuse. */
	public static final float TICKS = 10.0F;
	/** Motes a tick while a piece is pouring. */
	private static final int MOTES = 2;
	/** Entries left unused this long are dropped (ticks). */
	private static final long FORGET = 200L;

	/** {how far (0-1), when it was last stepped (game ticks, partial), the last whole tick motes were sent}. */
	private static final Map<Long, double[]> POURS = new HashMap<>();

	private NanoPour() {
	}

	/**
	 * How far {@code piece} of {@code entity} has poured on now (0 gone, 1 whole), stepping it toward {@code on}. A piece
	 * first seen already on is whole, so gear worn as you come into view doesn't pour again.
	 */
	public static float step(Entity entity, int piece, boolean on, float partialTicks) {
		double now = entity.level().getGameTime() + partialTicks;
		long key = (long) entity.getId() << 8 | (piece & 0xFF);
		double[] pour = POURS.get(key);
		if (pour == null) {
			if (!on) {
				return 0.0F;
			}
			pour = new double[] {1.0, now, Math.floor(now)};
			POURS.put(key, pour);
			if (POURS.size() > 1024) {
				POURS.values().removeIf(other -> now - other[1] > FORGET);
			}
			return 1.0F;
		}
		double dt = Math.max(0.0, now - pour[1]);
		pour[1] = now;
		pour[0] = Mth.clamp(pour[0] + (on ? dt : -dt) / TICKS, 0.0, 1.0);
		float p = (float) pour[0];
		if (p > 0.0F && p < 1.0F && Math.floor(now) > pour[2]) {
			pour[2] = Math.floor(now);
			motes(entity);
		}
		if (p <= 0.0F && !on) {
			POURS.remove(key);
		}
		return p;
	}

	/** Eased for drawing: a speck that swells and settles (0 nothing, 1 whole). */
	public static float size(float p) {
		float q = Mth.clamp(p, 0.0F, 1.0F);
		return 1.0F - (1.0F - q) * (1.0F - q) * (1.0F - q);
	}

	private static void motes(Entity entity) {
		var random = entity.level().getRandom();
		for (int i = 0; i < MOTES; i++) {
			double x = entity.getX() + (random.nextDouble() - 0.5) * entity.getBbWidth();
			double y = entity.getY() + entity.getBbHeight() * (0.3 + random.nextDouble() * 0.6);
			double z = entity.getZ() + (random.nextDouble() - 0.5) * entity.getBbWidth();
			entity.level().addParticle(MagicFx.mote(SuitColors.OWN_LIGHTS, 0.35F), x, y, z,
				(random.nextDouble() - 0.5) * 0.04, 0.01, (random.nextDouble() - 0.5) * 0.04);
		}
	}
}
