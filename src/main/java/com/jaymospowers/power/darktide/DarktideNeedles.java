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
		boolean ring;
		int volleyLeft;
		long nextAt;
		long readyAt;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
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
		});
	}

	static void forget(UUID id) {
		STATES.remove(id);
	}

	/** The skill key (X) went {@code down} or up: plain X with a katana fires needles (tap volley, hold ring). */
	static boolean key(ServerPlayer player, boolean down) {
		State state = STATES.get(player.getUUID());
		if (!down) {
			if (state == null || state.downAt < 0L) {
				return false;
			}
			if (!state.ring) {
				volley(player, state);
			}
			state.downAt = -1L;
			state.ring = false;
			return true;
		}
		if (DarktideWeapons.kit(player) != DarktideWeapons.Kit.KATANA) {
			return false;
		}
		state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
		state.downAt = player.level().getGameTime();
		return true;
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
