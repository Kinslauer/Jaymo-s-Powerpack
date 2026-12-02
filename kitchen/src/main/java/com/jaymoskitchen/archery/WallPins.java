package com.jaymoskitchen.archery;

import com.jaymoskitchen.corpse.Corpses;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's Visceral pick (2026-12-01): "a shot against a wall pins the body there". An arrow, a crossbow's bolt or a thrown
 * spear or trident (anything flying as an arrow does) that kills something standing with a wall close behind it, along the
 * shot's flight, nails the body to that wall: the corpse hangs there from the shaft ({@link Corpses#PINNED_TAG}, as
 * Kingdoms' Archer's pins) until someone pulls it down. A shot needs at least {@link #PIN_DAMAGE} to carry a body back.
 * Players' bodies aren't pinned (they go down first).
 */
public final class WallPins {
	/** A shot at least this hard, and a wall no further than this behind the body (blocks). */
	static final float PIN_DAMAGE = 7.0F;
	static final double PIN_REACH = 1.2;

	private record Pin(Vec3 at, String tag) {
	}

	/** Bodies nailed up as they die, held to their wall until they've died (and their corpse took the pin). */
	private static final Map<LivingEntity, Pin> PINNING = new HashMap<>();

	private WallPins() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getDirectEntity() instanceof AbstractArrow shot && entity.level() instanceof ServerLevel level) {
				pin(level, entity, shot, amount);
			}
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Iterator<Map.Entry<LivingEntity, Pin>> it = PINNING.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<LivingEntity, Pin> entry = it.next();
				LivingEntity body = entry.getKey();
				if (body.isRemoved()) {
					it.remove();
				} else if (body.isAlive()) {
					// it lived after all: nothing to hang
					body.removeTag(entry.getValue().tag());
					it.remove();
				} else {
					Vec3 at = entry.getValue().at();
					body.setPos(at.x, at.y, at.z);
					body.setDeltaMovement(Vec3.ZERO);
				}
			}
		});
	}

	private static void pin(ServerLevel level, LivingEntity target, AbstractArrow shot, float amount) {
		if (target instanceof Player || PINNING.containsKey(target) || amount < PIN_DAMAGE || amount < target.getHealth() + target.getAbsorptionAmount()
			|| !target.onGround() || target.isPassenger() || target.getBbHeight() > 3.0F) {
			return;
		}
		for (String tag : target.entityTags()) {
			if (tag.startsWith(Corpses.PINNED_TAG)) {
				// (pinned already: a Kingdoms Archer's shot)
				return;
			}
		}
		Vec3 dir = shot.getDeltaMovement().multiply(1.0, 0.0, 1.0);
		if (dir.lengthSqr() < 1.0E-4) {
			return;
		}
		dir = dir.normalize();
		Vec3 from = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ());
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(target.getBbWidth() * 0.5 + PIN_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, target));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		// facing out of the wall, back toward the shooter; flush against it, its feet where they were
		float yaw = (float) Math.toDegrees(Math.atan2(dir.x, -dir.z));
		double half = target.getBbWidth() * 0.5 + 0.05;
		Vec3 at = new Vec3(hit.getLocation().x - dir.x * half, target.getY(), hit.getLocation().z - dir.z * half);
		String tag = Corpses.PINNED_TAG + Math.round(yaw);
		target.addTag(tag);
		target.setPos(at.x, at.y, at.z);
		target.setDeltaMovement(Vec3.ZERO);
		PINNING.put(target, new Pin(at, tag));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
	}
}
