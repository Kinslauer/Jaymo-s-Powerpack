package com.jaymoskingdoms.client.sailing;

import com.jaymoskingdoms.ShipLife;
import com.jaymoskingdoms.sailing.Ship;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How a ship's crew is drawn aboard her. They ride her only to keep their stations ({@link Ship#SEAT}), so they stand
 * rather than sit as if mounted (those sat at something, {@link ShipLife#DOING}, do sit), and their legs swing as their
 * station moves, as they would walking.
 */
public final class DeckStance {
	/** Each crewman's last station (x, y, z), the tick it was read, and their stride (position, speed). */
	private static final Map<LivingEntity, double[]> STRIDES = new WeakHashMap<>();

	private DeckStance() {
	}

	/** {@code entity} rides a ship as her crew, on their feet (or lying asleep), not sat. */
	public static boolean onFoot(Entity entity) {
		if (!(entity.getVehicle() instanceof Ship)) {
			return false;
		}
		int doing = entity.getAttachedOrElse(ShipLife.DOING, 0);
		return doing != ShipLife.SIT && doing != ShipLife.EAT && doing != ShipLife.MEND;
	}

	/** The legs of one walking her deck, on the state they're drawn from. */
	public static void stride(LivingEntity entity, LivingEntityRenderState state) {
		Vec3 seat = entity.getAttached(Ship.SEAT);
		if (seat == null) {
			return;
		}
		double[] s = STRIDES.computeIfAbsent(entity, e -> new double[] {seat.x, seat.y, seat.z, entity.tickCount, 0.0, 0.0});
		if (entity.tickCount != (int)s[3]) {
			// once a tick, as vanilla's walk animation: speed eases toward how far they went
			double moved = Math.sqrt((seat.x - s[0]) * (seat.x - s[0]) + (seat.z - s[2]) * (seat.z - s[2]));
			s[5] += (Math.min(1.0, moved * 4.0) - s[5]) * 0.4;
			s[4] += s[5];
			s[0] = seat.x;
			s[1] = seat.y;
			s[2] = seat.z;
			s[3] = entity.tickCount;
		}
		if (s[5] > 0.01) {
			state.walkAnimationPos = (float)s[4];
			state.walkAnimationSpeed = (float)Mth.clamp(s[5], 0.0, 1.0);
		}
	}
}
