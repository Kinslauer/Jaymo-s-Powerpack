package com.jaymospowers.power.darktide;

import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ring of water needles (stylish combat patch 5, pick {@code dt-needles}), the katana's ranged poke: Sneak + X with a
 * katana in hand. A tap fires a volley of {@link #VOLLEY} needles of dark water, one every {@link #VOLLEY_EVERY} ticks, at
 * your lock-on target (or whatever is under the crosshair); held past {@link #HOLD_TICKS}, the ring stays up round you while
 * the key is down and each blow of your string sends one ({@link #blow}). Each needle does {@link #DAMAGE}; the volley
 * costs {@link #VOLLEY_FLOW} Flow, a needle off the ring {@link #RING_FLOW}. Small on purpose: Arsenal's blades are the
 * thrown weapons.
 */
final class DarktideNeedles {
	// ===== the knobs ================================================================================================
	static final int VOLLEY = 5, VOLLEY_EVERY = 3, HOLD_TICKS = 8;
	static final float DAMAGE = 2.0F, VOLLEY_FLOW = 10.0F, RING_FLOW = 2.0F;
	static final double RANGE = 20.0, RING_RADIUS = 1.1;
	static final int COOLDOWN = 30;
	// ================================================================================================================

	/** One player's needles: when the key went down (-1 not down), whether the ring is up, and the volley still to go. */
	private static final class State {
		long downAt = -1L;
		long lastTapAt = -100L;
		boolean ring;
		int volleyLeft;
		long nextAt;
		long readyAt;
	}

	/** Heavy Rain Swords: black sheet overhead raining pinning needles. */
	private static final class RainSheet {
		final UUID owner;
		final ServerLevel level;
		final Vec3 center;
		int ticksLeft;

		RainSheet(UUID owner, ServerLevel level, Vec3 center, int ticksLeft) {
			this.owner = owner;
			this.level = level;
			this.center = center;
			this.ticksLeft = ticksLeft;
		}
	}

	/** Storm Swords: closing ring of needles around a target. */
	private static final class StormRing {
		final UUID owner;
		final ServerLevel level;
		final int targetId;
		int ticksLeft;

		StormRing(UUID owner, ServerLevel level, int targetId, int ticksLeft) {
			this.owner = owner;
			this.level = level;
			this.targetId = targetId;
			this.ticksLeft = ticksLeft;
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final java.util.List<RainSheet> RAINS = new java.util.ArrayList<>();
	private static final java.util.List<StormRing> STORMS = new java.util.ArrayList<>();
	/** Needles in flight: whose, at whom, and when they land. */
	private record Needle(UUID owner, ServerLevel level, int target, long at) {
	}

	private static final ArrayDeque<Needle> FLYING = new ArrayDeque<>();

	private DarktideNeedles() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DarktideNeedles::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STATES.clear();
			FLYING.clear();
			RAINS.clear();
			STORMS.clear();
		});
	}

	static void forget(UUID id) {
		STATES.remove(id);
	}

	/** The skill key (X) went {@code down} or up: Sneak+X Rain Needles, double-tap X Storm Needles, tap volley, hold ring. */
	static boolean key(ServerPlayer player, boolean down) {
		State state = STATES.get(player.getUUID());
		if (!down) {
			if (state == null || state.downAt < 0L) {
				return false;
			}
			if (!state.ring) {
				long now = player.level().getGameTime();
				if (now - state.lastTapAt <= 10) {
					stormRing(player);
					state.lastTapAt = -100L;
				} else {
					volley(player, state);
					state.lastTapAt = now;
				}
			}
			state.downAt = -1L;
			state.ring = false;
			return true;
		}
		if (DarktideWeapons.kit(player) != DarktideWeapons.Kit.KATANA) {
			return false;
		}
		if (player.isShiftKeyDown()) {
			rainDownpour(player);
			return true;
		}
		state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		state.downAt = player.level().getGameTime();
		return true;
	}

	/** Heavy Rain Swords (Sneak + X): opens a dark water sheet overhead that pins and slows foes beneath. */
	private static void rainDownpour(ServerPlayer player) {
		if (!DarktidePower.spend(player, 20.0F)) {
			return;
		}
		LivingEntity target = target(player);
		Vec3 at = target != null ? target.position() : player.getEyePosition().add(player.getLookAngle().scale(10.0));
		RAINS.add(new RainSheet(player.getUUID(), player.level(), at, 40));
		MagicFx.ring(player.level(), at.add(0.0, 5.0, 0.0), null, 3.6F, DarktideLooks.DEEP, 40);
		player.level().playSound(null, at.x, at.y + 4.0, at.z, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.PLAYERS, 0.9F, 0.6F);
		com.jaymospowers.combat.Flourish.note(player, "darktide:rain_needles", 10);
	}

	/** Storm Swords (double-tap X): rings needles around target then drives them inward, popping airborne foes higher. */
	private static void stormRing(ServerPlayer player) {
		LivingEntity target = target(player);
		if (target == null || !DarktidePower.spendFlowQuietly(player, 14.0F)) {
			return;
		}
		STORMS.add(new StormRing(player.getUUID(), player.level(), target.getId(), 12));
		player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.6F);
		com.jaymospowers.combat.Flourish.note(player, "darktide:storm_needles", 10);
	}

	/** A blow of {@code player}'s string started: with the ring up, it sends a needle. */
	static void blow(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state != null && state.ring && DarktidePower.spendFlowQuietly(player, RING_FLOW)) {
			fire(player);
		}
	}

	private static void volley(ServerPlayer player, State state) {
		long now = player.level().getGameTime();
		if (now < state.readyAt || state.volleyLeft > 0 || !DarktidePower.spend(player, VOLLEY_FLOW)) {
			return;
		}
		state.readyAt = now + COOLDOWN;
		state.volleyLeft = VOLLEY;
		state.nextAt = now;
		DarktidePower.stir(player);
	}

	private static void tick(MinecraftServer server) {
		for (Map.Entry<UUID, State> entry : STATES.entrySet()) {
			State state = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive()) {
				state.downAt = -1L;
				state.ring = false;
				state.volleyLeft = 0;
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			if (state.downAt >= 0L && !state.ring && now - state.downAt >= HOLD_TICKS) {
				state.ring = true;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.6F);
			}
			if (state.ring && (DarktideWeapons.kit(player) != DarktideWeapons.Kit.KATANA)) {
				state.ring = false;
			}
			if (state.ring && now % 4 == 0) {
				ring(level, player, now);
			}
			if (state.volleyLeft > 0 && now >= state.nextAt) {
				state.volleyLeft--;
				state.nextAt = now + VOLLEY_EVERY;
				fire(player);
			}
		}
		while (!FLYING.isEmpty() && FLYING.peekFirst().level.getGameTime() >= FLYING.peekFirst().at) {
			land(server, FLYING.pollFirst());
		}
		// Tick Rain Sheets (Heavy Rain Swords)
		for (var it = RAINS.iterator(); it.hasNext(); ) {
			RainSheet rain = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(rain.owner);
			if (owner == null || owner.level() != rain.level || --rain.ticksLeft < 0) {
				it.remove();
				continue;
			}
			if (rain.ticksLeft % 4 == 0) {
				var rng = rain.level.getRandom();
				for (int i = 0; i < 3; i++) {
					double dx = (rng.nextDouble() - 0.5) * 6.0;
					double dz = (rng.nextDouble() - 0.5) * 6.0;
					Vec3 top = rain.center.add(dx, 5.2, dz);
					Vec3 bot = rain.center.add(dx, 0.2, dz);
					MagicFx.shard(rain.level, top, bot, 0.85F, DarktideLooks.DEEP, 4);
				}
				for (LivingEntity foe : rain.level.getEntitiesOfClass(LivingEntity.class,
					new net.minecraft.world.phys.AABB(rain.center, rain.center).inflate(3.5, 4.0, 3.5),
					e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(owner, e) && !owner.isAlliedTo(e))) {
					DarktideMoves.hit(owner, foe, DAMAGE * 0.75F);
					foe.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 25, 2), owner);
					foe.setDeltaMovement(foe.getDeltaMovement().scale(0.25));
					foe.needsSync = true;
				}
			}
		}
		// Tick Storm Rings (Storm Swords)
		for (var it = STORMS.iterator(); it.hasNext(); ) {
			StormRing storm = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(storm.owner);
			if (owner == null || owner.level() != storm.level || !(storm.level.getEntity(storm.targetId) instanceof LivingEntity target) || !target.isAlive()) {
				it.remove();
				continue;
			}
			Vec3 center = target.getBoundingBox().getCenter();
			if (storm.ticksLeft > 0) {
				if (storm.ticksLeft % 3 == 0) {
					for (int i = 0; i < 6; i++) {
						double a = i * Math.PI / 3.0 + storm.ticksLeft * 0.2;
						Vec3 p = center.add(Math.cos(a) * 2.0, 0.0, Math.sin(a) * 2.0);
						MagicFx.shard(storm.level, p, center, 0.8F, DarktideLooks.PALE, 4);
					}
				}
				storm.ticksLeft--;
			} else {
				it.remove();
				DarktideMoves.hit(owner, target, DAMAGE * 3.5F);
				if (!target.onGround()) {
					com.jaymospowers.fight.AirFight.shotJuggle(owner, target);
				}
				MagicFx.ring(storm.level, center, null, 2.0F, DarktideLooks.DEEP, 8);
				storm.level.playSound(null, center.x, center.y, center.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 1.5F);
			}
		}
	}

	/** The ring round {@code player}: needles of water turning slowly at shoulder height. */
	private static void ring(ServerLevel level, ServerPlayer player, long now) {
		for (int i = 0; i < VOLLEY; i++) {
			double a = Math.PI * 2.0 * i / VOLLEY + now * 0.08;
			double nextA = a + 0.35;
			Vec3 at = player.position().add(Math.cos(a) * RING_RADIUS, player.getBbHeight() * 0.7, Math.sin(a) * RING_RADIUS);
			Vec3 next = player.position().add(Math.cos(nextA) * RING_RADIUS, player.getBbHeight() * 0.7, Math.sin(nextA) * RING_RADIUS);
			MagicFx.shard(level, at, next, 0.7F, DarktideLooks.DEEP, 5);
			level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.6F), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** One needle from the ring at the lock-on target, else what's under the crosshair, else straight out. */
	private static void fire(ServerPlayer player) {
		ServerLevel level = player.level();
		double a = level.getRandom().nextDouble() * Math.PI * 2.0;
		Vec3 from = player.position().add(Math.cos(a) * RING_RADIUS, player.getBbHeight() * 0.7, Math.sin(a) * RING_RADIUS);
		LivingEntity target = target(player);
		Vec3 to = target != null ? target.getBoundingBox().getCenter() : player.getEyePosition().add(player.getLookAngle().scale(RANGE));
		BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			to = wall.getLocation();
			target = null;
		}
		int travelTicks = Math.max(3, 1 + (int)(from.distanceTo(to) / 4.0));
		MagicFx.shard(level, from, to, 0.9F, DarktideLooks.DEEP, travelTicks);
		MagicFx.stroke(level, from, to, null, 0.06F, DarktideLooks.PALE, 6);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.35F, 1.9F);
		if (target != null) {
			// it flies at about four blocks a tick
			FLYING.add(new Needle(player.getUUID(), level, target.getId(), level.getGameTime() + travelTicks));
		}
	}

	private static @Nullable LivingEntity target(ServerPlayer player) {
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceToSqr(player) <= RANGE * RANGE && !DarktideMoves.friendly(player, locked)) {
			return locked;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(player, living), RANGE * RANGE);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	private static void land(MinecraftServer server, Needle needle) {
		ServerPlayer player = server.getPlayerList().getPlayer(needle.owner);
		if (player == null || player.level() != needle.level || !(needle.level.getEntity(needle.target) instanceof LivingEntity target) || !target.isAlive()) {
			return;
		}
		DarktideMoves.hit(player, target, DAMAGE);
		Vec3 at = target.getBoundingBox().getCenter();
		needle.level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.7F), at.x, at.y, at.z, 5, 0.15, 0.15, 0.15, 0.1);
	}
}
