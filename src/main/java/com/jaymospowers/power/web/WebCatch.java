package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.gear.ThrownGear;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Catching what's thrown (Andy's "Silk and fire" picks). Yank (B) at a bomb, a potion or lit TNT in the air ({@link #CAUGHT}, by
 * tag) webs it, swings it once round you at the end of the line, and throws it back where you're looking (at whoever you're
 * locked on to, if you are). It's yours from then on, so it won't burst on you. A fuse never runs out on the line.
 */
public final class WebCatch {
	/** What the web catches: things that burst where they land. */
	public static final TagKey<EntityType<?>> CAUGHT = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("web_catch"));
	/** How near the crosshair's line it must be (blocks), and how far off it may be. */
	static final double AIM = 1.8, RANGE = 24.0;
	/** Once round (ticks): the first of them reel it in; how far out it swings (blocks), and how high over the feet. */
	static final int ROUND = 15, REEL = 4;
	static final double RADIUS = 2.4, HEIGHT = 1.7;
	/** How fast it goes back (blocks a tick), and the least fuse TNT leaves the line with (ticks). */
	static final double THROW = 1.7;
	static final int FUSE = 26;

	private record Held(int entity, Vec3 from, double angle, int turn, long start, boolean floated) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();

	private WebCatch() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
	}

	/** Whether {@code entity} is in the air and something a web can catch. */
	static boolean catches(ServerPlayer player, Entity entity) {
		if (!entity.isAlive() || !entity.getType().builtInRegistryHolder().is(CAUGHT) || entity instanceof ThrownGear gear && gear.flying()) {
			return false;
		}
		// (your own bomb just leaving your hand isn't one to catch)
		return !(entity instanceof Projectile shot && shot.getOwner() == player && entity.tickCount < 10) && HELD.values().stream().noneMatch(h -> h.entity() == entity.getId());
	}

	/** The one nearest the crosshair's line within reach, not behind a wall. */
	static @Nullable Entity aim(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		Entity best = null;
		double nearest = AIM;
		for (Entity entity : player.level().getEntities(player, player.getBoundingBox().expandTowards(look.scale(range)).inflate(AIM), e -> catches(player, e))) {
			Vec3 middle = entity.getBoundingBox().getCenter();
			double along = middle.subtract(eye).dot(look);
			double off = middle.distanceTo(eye.add(look.scale(Math.max(0.0, along))));
			if (along > 0.0 && along <= range && off < nearest && WebAnchors.clip(player, eye, middle).getType() == HitResult.Type.MISS) {
				nearest = off;
				best = entity;
			}
		}
		return best;
	}

	/** Yank pressed: something thrown is in sights, and the web takes it. False if there's nothing to catch. */
	static boolean grab(ServerPlayer player, double scale) {
		if (HELD.containsKey(player.getUUID())) {
			return false;
		}
		Entity entity = aim(player, RANGE * scale);
		return entity != null && hold(player, entity);
	}

	static boolean hold(ServerPlayer player, Entity entity) {
		if (!WebStamina.pay(player, WebStamina.YANK)) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 to = entity.position().subtract(player.position());
		int turn = to.dot(Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F)) >= 0.0 ? 1 : -1;
		HELD.put(player.getUUID(), new Held(entity.getId(), entity.position(), Math.atan2(to.z, to.x), turn, level.getGameTime(), entity.isNoGravity()));
		entity.setNoGravity(true);
		entity.setDeltaMovement(Vec3.ZERO);
		if (entity instanceof Projectile shot) {
			shot.setOwner(player);
		}
		WebPower.showLine(player, new WebLine(WebLine.YANK, entity.getBoundingBox().getCenter(), entity.getId()), ROUND);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.5F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, entity.getX(), entity.getY(), entity.getZ(), 8, 0.15, 0.15, 0.15, 0.02);
		return true;
	}

	/** Every tick, per web slinger: round it goes, and off. */
	static void tick(ServerPlayer player) {
		Held held = HELD.get(player.getUUID());
		if (held == null) {
			return;
		}
		ServerLevel level = player.level();
		Entity entity = level.getEntity(held.entity());
		if (entity == null || !entity.isAlive()) {
			HELD.remove(player.getUUID());
			return;
		}
		long t = level.getGameTime() - held.start();
		if (!player.isAlive()) {
			HELD.remove(player.getUUID());
			entity.setNoGravity(held.floated());
			return;
		}
		if (entity instanceof PrimedTnt tnt) {
			// (held off going up while it's on the line)
			tnt.setFuse(Math.max(tnt.getFuse(), FUSE));
		}
		if (t >= ROUND) {
			HELD.remove(player.getUUID());
			release(level, player, entity, held.floated());
			return;
		}
		double share = (t + 1.0) / ROUND;
		// quicker as it comes round, and round to in front of you by the end
		double ahead = Math.toRadians(player.getYRot() + 90.0);
		double round = held.angle() + held.turn() * sweep(held.angle(), ahead, held.turn()) * share * (0.6 + 0.4 * share);
		Vec3 ring = player.position().add(Math.cos(round) * RADIUS, HEIGHT, Math.sin(round) * RADIUS);
		Vec3 at = t < REEL ? held.from().lerp(ring, (t + 1.0) / REEL) : ring;
		entity.setPos(at.x, at.y, at.z);
		entity.setDeltaMovement(Vec3.ZERO);
		entity.needsSync = true;
		if (t == ROUND / 2) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
		}
	}

	/** How far round (radians) from {@code from} to {@code to} going {@code turn}: always more than half a turn, so it's seen to swing. */
	static double sweep(double from, double to, int turn) {
		double way = (to - from) * turn % (Math.PI * 2.0);
		if (way < 0.0) {
			way += Math.PI * 2.0;
		}
		return way < Math.PI ? way + Math.PI * 2.0 : way;
	}

	/** Off the line, where {@code player} looks or at whoever they're locked on to. */
	private static void release(ServerLevel level, ServerPlayer player, Entity entity, boolean floated) {
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		Vec3 from = eye.add(look.scale(1.2)).subtract(0.0, 0.2, 0.0);
		if (!level.noCollision(entity, new AABB(from, from).inflate(entity.getBbWidth() * 0.5))) {
			from = eye.subtract(0.0, 0.3, 0.0);
		}
		Entity foe = LockOn.target(player);
		Vec3 at;
		if (foe != null && foe.isAlive()) {
			at = foe.getBoundingBox().getCenter();
		} else {
			BlockHitResult hit = WebAnchors.clip(player, eye, eye.add(look.scale(48.0)));
			at = hit.getLocation();
		}
		entity.setPos(from.x, from.y, from.z);
		entity.setNoGravity(floated);
		Vec3 way = at.subtract(from);
		double far = way.length();
		// (thrown a little high, to come down where it's aimed)
		Vec3 velocity = (far < 1.0E-3 ? look : way.scale(1.0 / far)).scale(THROW).add(0.0, floated ? 0.0 : Math.min(0.35, far * 0.011), 0.0);
		entity.setDeltaMovement(velocity);
		entity.needsSync = true;
		entity.syncVelocity = true;
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 0.8F);
		com.jaymospowers.core.trials.PowerTrials.count(player, "web.yank", 1);
	}

	/** Whether {@code player} has something swinging on the line. */
	static boolean swinging(ServerPlayer player) {
		return HELD.containsKey(player.getUUID());
	}

	static void forget(ServerPlayer player) {
		Held held = HELD.remove(player.getUUID());
		if (held != null && player.level().getEntity(held.entity()) instanceof Entity entity) {
			entity.setNoGravity(held.floated());
		}
	}
}
