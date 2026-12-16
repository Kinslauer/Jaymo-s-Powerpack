package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;

/**
 * Pairing (Andy's nanite suit pick c3, 2026-12-16): a host's nanites that get onto a machine take it over for a while.
 * <ul>
 * <li>Onto someone's Octo Core arms or Rig (a nanite dart that lands, a suit piece their Octo arms tore off, the loose cubes
 * they picked up): for 20 s it stops obeying them and turns on them ({@code rig/RigOctoChip#pair}).</li>
 * <li>Onto an iron golem (or a clockwork one: any golem but a snow golem), by a dart, a back leg's strike or the barrage: it
 * shuts down for {@link #GOLEM_TICKS}, standing still with its fists down.</li>
 * </ul>
 */
public final class NanitePairing {
	/** How long a golem stays shut down (ticks): ten seconds. */
	public static final int GOLEM_TICKS = 200;

	/** Golem -> game time it starts again (its target is cleared until then). */
	private static final Map<UUID, Long> SHUT = new HashMap<>();

	private NanitePairing() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NanitePairing::tick);
	}

	/** {@code owner}'s nanites got onto {@code target} (a dart, a torn piece): pairs a Rig, shuts down a golem. */
	public static void touched(final ServerPlayer owner, final LivingEntity target) {
		if (target instanceof ServerPlayer wearer) {
			com.jaymospowers.rig.RigOctoChip.pair(wearer, owner);
		} else {
			golem(target);
		}
	}

	/** Whether {@code entity} is a golem pairing can shut down (an iron golem, or any other golem but a snow golem). */
	public static boolean isGolem(final LivingEntity entity) {
		if (entity instanceof IronGolem) {
			return true;
		}
		final String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
		return id.contains("golem") && !id.contains("snow");
	}

	/** Nanites touched {@code entity}: a golem shuts down for {@link #GOLEM_TICKS}; true if it was one. */
	public static boolean golem(final LivingEntity entity) {
		if (!isGolem(entity) || !(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GOLEM_TICKS, 255, false, false, true));
		entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, GOLEM_TICKS, 255, false, false, true));
		if (entity instanceof Mob mob) {
			mob.setTarget(null);
		}
		if (SHUT.put(entity.getUUID(), level.getGameTime() + GOLEM_TICKS) == null) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(),
				14, 0.4, 0.5, 0.4, 0.04);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, 0.8F, 0.6F);
		}
		return true;
	}

	/** Whether {@code entity} is shut down by nanites now. */
	public static boolean shutDown(final LivingEntity entity) {
		final Long until = SHUT.get(entity.getUUID());
		return until != null && entity.level().getGameTime() < until;
	}

	private static void tick(final MinecraftServer server) {
		if (SHUT.isEmpty()) {
			return;
		}
		final long now = server.overworld().getGameTime();
		SHUT.entrySet().removeIf(e -> now >= e.getValue());
		for (ServerLevel level : server.getAllLevels()) {
			for (UUID id : SHUT.keySet()) {
				if (level.getEntity(id) instanceof Mob mob && mob.getTarget() != null) {
					// shut down: it can't pick a fight
					mob.setTarget(null);
				}
			}
		}
	}
}
