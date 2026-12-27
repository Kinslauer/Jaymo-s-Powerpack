package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Solmeri's two outriders in a world's own sky (Andy's pick: "space and sky"): the ones that guard their raid ship as she
 * crosses the dark fly round her when she hangs over a kingdom too, opposite each other, leaning into the turn. Kingdoms calls
 * {@link #escort} for her every tick; when it stops, or she goes, they climb away. Enough blows bring one down for good.
 */
public final class SkyRiders {
	// ---- tuning ----
	static final int RIDERS = 2;
	/** How far round her they fly (blocks, and clear of her at least this much), how fast (blocks a tick), and how far they rise and fall. */
	static final double ROUND = 40.0, CLEAR = 12.0, SPEED = 0.8, SWELL = 5.0;
	/** How they lean into the turn (degrees). */
	static final float LEAN = 24.0F;
	/** What one takes before it's lost, and how much copper it leaves. */
	static final float HEALTH = 60.0F;
	static final int SCRAP = 5;
	/** Not asked for this long (ticks), they go. */
	static final int FORGOTTEN = 40;

	private static final class Escort {
		final PodEntity[] riders = new PodEntity[RIDERS];
		final float[] hurt = new float[RIDERS];
		final boolean[] lost = new boolean[RIDERS];
		double turn;
		int asked;
	}

	private static final Map<UUID, Escort> ESCORTS = new HashMap<>();

	private SkyRiders() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ESCORTS.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Iterator<Escort> it = ESCORTS.values().iterator(); it.hasNext();) {
				Escort escort = it.next();
				if (server.getTickCount() - escort.asked < FORGOTTEN) {
					continue;
				}
				for (PodEntity rider : escort.riders) {
					if (rider != null && !rider.isRemoved() && rider.level() instanceof ServerLevel level) {
						ZFighterPatrol.takeOff(level, rider);
					}
				}
				it.remove();
			}
		});
	}

	/** One tick of {@code ship}'s outriders, put out if she has none yet (called from Jaymo's Kingdoms). */
	public static void escort(ServerLevel level, Entity ship) {
		Escort escort = ESCORTS.computeIfAbsent(ship.getUUID(), id -> new Escort());
		escort.asked = level.getServer().getTickCount();
		double round = Math.max(ROUND, ship.getBoundingBox().getXsize() * 0.5 + CLEAR);
		escort.turn += SPEED / round;
		for (int i = 0; i < RIDERS; i++) {
			if (escort.lost[i]) {
				continue;
			}
			double a = escort.turn + Math.PI * 2.0 * i / RIDERS;
			Vec3 at = new Vec3(ship.getX() + Math.cos(a) * round, ship.getY() + ship.getBbHeight() * 0.45 + Math.sin(a * 2.0) * SWELL, ship.getZ() + Math.sin(a) * round);
			PodEntity rider = escort.riders[i];
			if (rider == null || rider.isRemoved()) {
				if (!level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(at))) {
					continue;
				}
				rider = ZFighterPatrol.pod(level, at);
				rider.setLook(PodLook.OUTRIDER);
				rider.addTag(ZFighterPatrol.FLYING_TAG);
				rider.setHovering(true);
				rider.setBurn(PodEntity.BURNING);
				escort.riders[i] = rider;
			}
			Vec3 way = at.subtract(rider.position());
			if (way.lengthSqr() < 1.0E-6) {
				way = new Vec3(-Math.sin(a), 0.0, Math.cos(a));
			}
			rider.setPos(at.x, at.y, at.z);
			rider.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
			// (round to its right: its right side down)
			rider.tilt((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), -LEAN);
			if (escort.hurt[i] > HEALTH * 0.5F) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 2, 0.3, 0.2, 0.3, 0.01);
			}
		}
	}

	/** One of {@code ship}'s outriders, or null: lost, or not out. */
	public static @Nullable PodEntity rider(Entity ship, int i) {
		Escort escort = ESCORTS.get(ship.getUUID());
		return escort == null || escort.riders[i] == null || escort.riders[i].isRemoved() ? null : escort.riders[i];
	}

	/** A blow on {@code rider}. */
	public static void hurt(ServerLevel level, PodEntity rider, float damage) {
		for (Escort escort : ESCORTS.values()) {
			for (int i = 0; i < RIDERS; i++) {
				if (escort.riders[i] != rider || escort.lost[i]) {
					continue;
				}
				escort.hurt[i] += damage;
				Vec3 at = rider.position().add(0.0, 1.0, 0.0);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.COPPER_HIT, SoundSource.HOSTILE, 1.5F, 0.7F);
				if (escort.hurt[i] < HEALTH) {
					return;
				}
				escort.lost[i] = true;
				MagicFx.blast(level, at, 4.0F, MagicFx.EMBER_COLOR);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3.0F, 0.8F);
				level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.COPPER_INGOT, SCRAP)));
				rider.discard();
				return;
			}
		}
	}
}
