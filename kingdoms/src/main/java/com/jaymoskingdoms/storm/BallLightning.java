package com.jaymoskingdoms.storm;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.internals.SpellExecution;
import org.jspecify.annotations.Nullable;

/**
 * Ball lightning ({@link BallLightningEntity}): the Stormbringer Staff's active spell {@code jaymoskingdoms:ball_lightning_staff}
 * sends one drifting where you look, at most {@link #MAX_STAFF_BALLS} at once (a new one pushes the oldest out); the Caged
 * Ball Lightning relic's passive {@code jaymoskingdoms:ball_lightning} may let one loose at a foe a lightning spell hits, one
 * at a time. Each strikes with its own zap and discharge spells, so their numbers are data. Ported from Stormcaller's
 * BallLightning (MIT, Drehverschluss); its config values are the constants below. Spell Engine only.
 */
public final class BallLightning {
	public static final String STAFF_SPELL = "ball_lightning_staff", RELIC_SPELL = "ball_lightning";
	/** Blocks a second, lifetime and time between pulses (seconds), reach, foes a pulse, and how far ahead it appears. */
	static final float SPEED = 2.0F, DURATION = 10.0F, PULSE = 0.5F, RANGE = 4.0F, SPAWN_DISTANCE = 1.5F;
	static final int MAX_TARGETS = 3, MAX_STAFF_BALLS = 3;
	/** How far the staff aims. */
	static final double STAFF_AIM = 48.0;

	public static EntityType<BallLightningEntity> TYPE;
	private static final Map<UUID, BallLightningEntity> RELIC = new HashMap<>();
	private static final Map<UUID, Deque<BallLightningEntity>> STAFF = new HashMap<>();

	private BallLightning() {
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, StormSpells.id("ball_lightning"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<BallLightningEntity>of(BallLightningEntity::new, MobCategory.MISC)
			.sized(0.8F, 0.8F).fireImmune().noSave().clientTrackingRange(8).updateInterval(2).build(key));
		SpellHandlers.registerCustomDelivery(StormSpells.id(RELIC_SPELL), BallLightning::deliverRelic);
		SpellHandlers.registerCustomDelivery(StormSpells.id(STAFF_SPELL), BallLightning::deliverStaff);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RELIC.clear();
			STAFF.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				endAll(player.getUUID());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> endAll(handler.player.getUUID()));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> endAll(player.getUUID()));
	}

	private static List<BallLightningEntity> staffBalls(UUID player) {
		Deque<BallLightningEntity> balls = STAFF.get(player);
		if (balls == null) {
			return List.of();
		}
		balls.removeIf(Entity::isRemoved);
		return List.copyOf(balls);
	}

	private static void endAll(UUID player) {
		BallLightningEntity ball = RELIC.get(player);
		if (ball != null && ball.level() instanceof ServerLevel level) {
			ball.end(level, false);
		}
		for (BallLightningEntity staffBall : staffBalls(player)) {
			if (staffBall.level() instanceof ServerLevel level) {
				staffBall.end(level, false);
			}
		}
	}

	static void forget(BallLightningEntity ball) {
		UUID owner = ball.owner();
		if (owner == null) {
			return;
		}
		RELIC.remove(owner, ball);
		Deque<BallLightningEntity> balls = STAFF.get(owner);
		if (balls != null) {
			balls.remove(ball);
			if (balls.isEmpty()) {
				STAFF.remove(owner);
			}
		}
	}

	static @Nullable Holder<Spell> zapSpell(Level level, boolean staff) {
		return spell(level, staff ? "ball_lightning_staff_zap" : "ball_lightning_zap");
	}

	static @Nullable Holder<Spell> dischargeSpell(Level level, boolean staff) {
		return spell(level, staff ? "ball_lightning_staff_discharge" : "ball_lightning_discharge");
	}

	private static @Nullable Holder<Spell> spell(Level level, String path) {
		return SpellRegistry.from(level).get(StormSpells.id(path)).map(holder -> (Holder<Spell>)holder).orElse(null);
	}

	private static boolean deliverRelic(Level world, Holder<Spell> spell, LivingEntity caster, List<SpellExecution.DeliveryTarget> targets,
		SpellExecution.ImpactContext context, @Nullable Vec3 targetLocation) {
		if (!(world instanceof ServerLevel level) || !(caster instanceof ServerPlayer player)) {
			return false;
		}
		BallLightningEntity live = RELIC.get(player.getUUID());
		if (live != null && !live.isRemoved()) {
			return false;
		}
		Entity target = targets.isEmpty() ? null : targets.get(0).entity();
		BallLightningEntity ball = spawn(level, player, false, target != null ? target.getBoundingBox().getCenter() : targetLocation);
		if (ball == null) {
			return false;
		}
		RELIC.put(player.getUUID(), ball);
		return true;
	}

	private static boolean deliverStaff(Level world, Holder<Spell> spell, LivingEntity caster, List<SpellExecution.DeliveryTarget> targets,
		SpellExecution.ImpactContext context, @Nullable Vec3 targetLocation) {
		if (!(world instanceof ServerLevel level) || !(caster instanceof ServerPlayer player)) {
			return false;
		}
		Vec3 eye = player.getEyePosition(), far = eye.add(player.getLookAngle().scale(STAFF_AIM));
		BlockHitResult look = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		List<BallLightningEntity> live = staffBalls(player.getUUID());
		// the oldest make room for the new one
		for (int i = 0; i <= live.size() - MAX_STAFF_BALLS; i++) {
			live.get(i).end(level, true);
		}
		BallLightningEntity ball = spawn(level, player, true, look.getType() == HitResult.Type.MISS ? far : look.getLocation());
		if (ball == null) {
			return false;
		}
		STAFF.computeIfAbsent(player.getUUID(), uuid -> new ArrayDeque<>()).addLast(ball);
		return true;
	}

	private static @Nullable BallLightningEntity spawn(ServerLevel level, ServerPlayer player, boolean staff, @Nullable Vec3 aim) {
		Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.65, 0.0);
		Vec3 direction = aim != null ? aim.subtract(chest) : player.getLookAngle();
		if (direction.lengthSqr() < 1.0E-4) {
			direction = player.getLookAngle();
		}
		direction = direction.normalize();
		Vec3 spawn = chest.add(direction.scale(SPAWN_DISTANCE));
		boolean stuck = false;
		BlockHitResult hit = level.clip(new ClipContext(chest, spawn.add(direction.scale(BallLightningEntity.RADIUS)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.MISS) {
			spawn = chest.add(direction.scale(Math.max(0.0, hit.getLocation().distanceTo(chest) - BallLightningEntity.RADIUS)));
			stuck = true;
		}
		BallLightningEntity ball = TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (ball == null) {
			return null;
		}
		ball.setPos(spawn.x, spawn.y - ball.getBbHeight() * 0.5, spawn.z);
		ball.setup(player, staff, direction, SPEED / 20.0, Math.round(DURATION * 20.0F), Math.round(PULSE * 20.0F), RANGE, MAX_TARGETS, stuck);
		if (!level.addFreshEntity(ball)) {
			return null;
		}
		StormFx.flash(level, spawn, 0.6F);
		level.playSound(null, spawn.x, spawn.y, spawn.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.3F, 1.8F);
		return ball;
	}
}
