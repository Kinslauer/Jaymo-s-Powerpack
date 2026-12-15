package com.jaymoskitchen.blood;

import com.jaymoskitchen.KMth;

import com.jaymoskitchen.KitchenBlood;
import com.jaymoskitchen.OptionalItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

/**
 * Blood that lands, for Kitchen without Jaymo's Powers (Vanilla+). Andy (2026-12-14), on Splattered's blood: "take whatever
 * we dont have". Powers already stains the ground, walls and ceilings, leaves footprints and pools; Kitchen alone sent no
 * blood at all. Now a hit throws drops away from whatever struck, and Kitchen's own blood (hangings, grates, gutting, gibs,
 * the chopper) goes out as drops too. The server sends one small packet ({@link Splat}) to the players near; the drops,
 * the stains they leave, footprints, drips and pools are all the client's ({@code client.splat}). With Powers this stays
 * off, and Powers' own blood runs.
 */
public final class Splatter {
	/** Whether Kitchen's own blood runs: only without Powers. */
	public static final boolean ON = !FabricLoader.getInstance().isModLoaded(OptionalItems.POWERS);
	/** How far off (blocks) a player is still sent blood. */
	static final double RANGE = 48.0;
	/** Drops a hit throws: the fewest, the most, and how many for each heart of damage. */
	static final int HIT_MIN = 2, HIT_MAX = 24;
	static final float HIT_PER_HEART = 3.0F;
	/** How fast a hit's drops fly (blocks a tick), and how much that varies. */
	static final float HIT_SPEED = 0.32F, HIT_SPREAD = 0.14F;

	private Splatter() {
	}

	public static void init() {
		if (!ON) {
			return;
		}
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F) {
				hit(victim, source, taken);
			}
		});
	}

	/** {@code victim} took {@code taken} from {@code source}: blood flies off it, away from what struck. */
	static void hit(LivingEntity victim, DamageSource source, float taken) {
		if (!(victim.level() instanceof ServerLevel level) || victim instanceof ArmorStand) {
			return;
		}
		// a blow or a shot: not fire, drowning, hunger or poison
		Entity by = source.getDirectEntity() != null ? source.getDirectEntity() : source.getEntity();
		if (by == null || by == victim) {
			return;
		}
		int color = KitchenBlood.of(victim);
		if (color == KitchenBlood.NONE) {
			return;
		}
		Vec3 away = victim.position().subtract(by.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize();
		Vec3 aim = away.scale(HIT_SPEED).add(0.0, 0.12, 0.0);
		int count = KMth.clamp(Math.round(taken / 2.0F * HIT_PER_HEART), HIT_MIN, HIT_MAX);
		float w = victim.getBbWidth() * 0.3F;
		send(level, new Splat(victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), w, victim.getBbHeight() * 0.2F, w,
			(float) aim.x, (float) aim.y, (float) aim.z, HIT_SPREAD, count, color));
	}

	/**
	 * Kitchen's blood as {@code sendParticles} would throw it ({@code count} at {@code x, y, z}, spread {@code dx, dy, dz},
	 * {@code speed}), as drops of {@code color} that land.
	 */
	public static void send(ServerLevel level, int color, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
		if (!ON || color == KitchenBlood.NONE || count <= 0) {
			return;
		}
		send(level, new Splat(x, y, z, (float) dx, (float) dy, (float) dz, 0.0F, 0.0F, 0.0F, (float) Math.max(0.0, speed), count, color));
	}

	private static void send(ServerLevel level, Splat splat) {
		for (ServerPlayer player : PlayerLookup.around(level, new Vec3(splat.x(), splat.y(), splat.z()), RANGE)) {
			ServerPlayNetworking.send(player, splat);
		}
	}
}
