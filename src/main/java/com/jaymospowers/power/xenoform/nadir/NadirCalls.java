package com.jaymospowers.power.xenoform.nadir;

import com.jaymospowers.core.Roads;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Nadir's two roads of the sky-turn ({@link NadirStar}, sneak + C), as the pulled light lands in the hand. Light, Dawn
 * Call (the sun): the undead near you catch fire and the folk's fear eases. Dark, Night Call (the moon): the dead near
 * you rise from the ground, set on nobody of yours, and the folk shrink from you. A light road pulling the moon, or a
 * dark road pulling the sun, calls nothing.
 */
final class NadirCalls {
	/** How far the call reaches (blocks), how long the undead burn (ticks). */
	static final double RANGE = 16.0;
	static final int BURN_TICKS = 10 * 20;
	/** Night Call: how many dead rise at most, how far from you, how long the folk keep fleeing (ticks), how fast. */
	static final int RISEN = 3;
	static final double RISE_NEAR = 3.0, RISE_FAR = 7.0;
	static final int FLEE_TICKS = 6 * 20, FLEE_EVERY = 10;
	static final double FLEE_STEP = 10.0;
	static final float FLEE_SPEED = 0.9F;
	/** The dawn's gold and the night's cold (colours of the rings). */
	static final int DAWN = 0xFFD27A, NIGHT = 0x5A4A9A;

	/** Folk fleeing a player: villager id to the game time it stops and who from. */
	private record Flight(UUID from, long until) {
	}

	private static final Map<UUID, Flight> FLEEING = new HashMap<>();
	/** The dead Night Call raised: their target is cleared whenever it is a player or one of the undead. */
	private static final java.util.List<Mob> RISEN_DEAD = new java.util.ArrayList<>();
	/** Marks the dead Night Call raised (added once they're in the world, so their own arrival doesn't count). */
	static final String RISEN_TAG = "jaymospowers_nadir_risen";

	private NadirCalls() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NadirCalls::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RISEN_DEAD.clear();
			FLEEING.clear();
		});
		// the risen dead aren't kept: any reloaded later (after a restart, or a chunk coming back) crumble away
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(RISEN_TAG) && !(entity instanceof Mob mob && RISEN_DEAD.contains(mob))) {
				entity.discard();
			}
		});
	}

	/** The pulled light has come into {@code player}'s hand: {@code sun} is the sun (day), else the moon (night). */
	static void call(ServerPlayer player, boolean sun) {
		boolean dark = Roads.dark(player, Roads.NADIR);
		if (sun && !dark) {
			dawn(player);
		} else if (!sun && dark) {
			night(player);
		}
	}

	/** Dawn Call: undead within range burn, and villagers near stop panicking. */
	private static void dawn(ServerPlayer player) {
		ServerLevel level = player.level();
		MagicFx.ring(level, player.position(), (float) RANGE, DAWN);
		AABB box = player.getBoundingBox().inflate(RANGE);
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box,
			e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= RANGE * RANGE)) {
			if (body.is(EntityTypeTags.UNDEAD) && !player.isAlliedTo(body)) {
				body.setRemainingFireTicks(Math.max(body.getRemainingFireTicks(), BURN_TICKS));
			} else if (body instanceof Villager villager) {
				// the fear drains out of them: with no memory of what hurt or threatens them the brain drops out of panic
				villager.getBrain().eraseMemory(MemoryModuleType.HURT_BY);
				villager.getBrain().eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
				villager.getBrain().eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
				villager.getBrain().setActiveActivityIfPossible(net.minecraft.world.entity.schedule.Activity.IDLE);
				FLEEING.remove(villager.getUUID());
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + 1.2, villager.getZ(), 4, 0.3, 0.4, 0.3, 0.0);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** Night Call: a few of the dead rise from the ground near the player, and villagers within range flee them. */
	private static void night(ServerPlayer player) {
		ServerLevel level = player.level();
		MagicFx.ring(level, player.position(), (float) RANGE, NIGHT);
		long now = level.getGameTime();
		for (AbstractVillager villager : level.getEntitiesOfClass(AbstractVillager.class, player.getBoundingBox().inflate(RANGE),
			v -> v.isAlive() && v.distanceToSqr(player) <= RANGE * RANGE)) {
			FLEEING.put(villager.getUUID(), new Flight(player.getUUID(), now + FLEE_TICKS));
		}
		int count = 1 + level.getRandom().nextInt(RISEN);
		for (int i = 0; i < count; i++) {
			rise(player, level, level.getRandom().nextBoolean() ? EntityTypes.ZOMBIE : EntityTypes.SKELETON);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.4F, 1.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2F, 0.6F);
	}

	/** One of the dead climbs out of the ground near {@code player}; it is never left set on a player or on the undead. */
	private static void rise(ServerPlayer player, ServerLevel level, EntityType<? extends Mob> type) {
		double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
		double reach = RISE_NEAR + level.getRandom().nextDouble() * (RISE_FAR - RISE_NEAR);
		BlockPos at = BlockPos.containing(player.getX() + Math.cos(angle) * reach, player.getY(), player.getZ() + Math.sin(angle) * reach);
		for (int dy = 3; dy >= -3; dy--) {
			BlockPos feet = at.above(dy);
			if (level.getBlockState(feet.below()).isSolidRender() && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
				&& level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
				Mob dead = type.spawn(level, feet, EntitySpawnReason.MOB_SUMMONED);
				if (dead != null) {
					dead.setTarget(null);
					RISEN_DEAD.add(dead);
					dead.addTag(RISEN_TAG);
					level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
						level.getBlockState(feet.below())), dead.getX(), dead.getY(), dead.getZ(), 20, 0.4, 0.1, 0.4, 0.1);
					level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), SoundEvents.SKELETON_AMBIENT, SoundSource.HOSTILE, 0.8F, 0.6F);
				}
				return;
			}
		}
	}

	/** While Night Call holds: the folk it reached keep walking away from the player, every few ticks. */
	private static void tick(MinecraftServer server) {
		if (!RISEN_DEAD.isEmpty() && server.getTickCount() % 2 == 0) {
			RISEN_DEAD.removeIf(dead -> !dead.isAlive() || dead.isRemoved());
			for (Mob dead : RISEN_DEAD) {
				LivingEntity target = dead.getTarget();
				if (target instanceof Player || target != null && target.is(EntityTypeTags.UNDEAD)) {
					dead.setTarget(null);
				}
			}
		}
		if (FLEEING.isEmpty() || server.getTickCount() % FLEE_EVERY != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Flight>> it = FLEEING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Flight> entry = it.next();
			ServerPlayer from = server.getPlayerList().getPlayer(entry.getValue().from());
			AbstractVillager villager = null;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(entry.getKey()) instanceof AbstractVillager found) {
					villager = found;
					break;
				}
			}
			if (from == null || villager == null || !villager.isAlive() || villager.level() != from.level() || villager.level().getGameTime() >= entry.getValue().until()) {
				it.remove();
				continue;
			}
			Vec3 away = villager.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() < 1.0E-4) {
				away = new Vec3(1.0, 0.0, 0.0);
			}
			Vec3 to = villager.position().add(away.normalize().scale(FLEE_STEP));
			if (villager instanceof Villager brained) {
				brained.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, FLEE_SPEED, 1));
			} else {
				villager.getNavigation().moveTo(to.x, to.y, to.z, FLEE_SPEED);
			}
		}
	}
}
