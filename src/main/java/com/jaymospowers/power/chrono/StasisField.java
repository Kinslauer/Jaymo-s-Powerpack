package com.jaymospowers.power.chrono;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A bubble of stopped time, fixed where it was cast. Mobs inside skip their whole {@code aiStep} (AI, movement and
 * gravity; see {@code LivingEntityMixin}), so nothing is written to their save data. Projectiles inside are parked:
 * their velocity is stored, then zeroed, and gravity is switched off until the field ends.
 *
 * <p>Hits on a frozen mob are banked ({@link StasisBank}) and all land, one a tick, when the field lets it go.
 *
 * <p>Other players are stopped too (never the caster): the server holds them where they were caught (they can still
 * look around), and they can't attack, mine, build, use or interact until time resumes (see {@link #registerLocks}).
 */
final class StasisField {
	static final double RADIUS = 6.0;
	/** Time stops for 3 s on a fresh power (Rewind's window), growing with each ability unlocked to 6 s. */
	static final int DURATION = ChronoPower.REWIND_TICKS, DURATION_MASTERED = 120;
	/** Released knockback is capped to this speed (blocks/tick), so stacked hits can't fling a mob across the map. */
	private static final double MAX_RELEASE_SPEED = 1.4;
	private static final ParticleOptions GOLD_DUST = MagicFx.wisp(0xF2C14E, 1.1F);
	private static final ParticleOptions AMBER_DUST = MagicFx.wisp(0xFFB347, 0.8F);

	/** Everything frozen by any field, with how many fields hold it. Server thread only. */
	private static final Map<Entity, Frozen> FROZEN = new IdentityHashMap<>();

	final ServerLevel level;
	final Vec3 center;
	/** The caster, who moves freely in their own stopped time. */
	final java.util.UUID owner;
	/** Its owner's particle style ({@link ChronoFx#style}). */
	final int fx;
	final int duration;
	/** How far it reaches: {@link #RADIUS}, wider by its caster's Ability Power when it was cast. */
	private final double radius;
	/** Which road it was cast on: light, Still Moment (only those set on the caster stop); dark, Withering Hour (everyone near stops and withers). */
	private final boolean dark;
	int ticksLeft;
	private int age;
	private final List<Entity> held = new ArrayList<>();

	StasisField(ServerLevel level, Vec3 center, java.util.UUID owner, int duration, int fx) {
		this.fx = fx;
		this.level = level;
		this.center = center;
		this.owner = owner;
		this.duration = duration;
		this.ticksLeft = duration;
		this.radius = com.jaymospowers.core.AbilityPower.size(level, owner, RADIUS);
		this.dark = level.getPlayerByUUID(owner) instanceof net.minecraft.server.level.ServerPlayer caster
			&& com.jaymospowers.core.Roads.dark(caster, ChronoPower.INSTANCE);
	}

	/** How long a field of this player's lasts. */
	static int duration(net.minecraft.world.entity.player.Player player) {
		return net.minecraft.util.Mth.lerpInt(com.jaymospowers.core.Mastery.unlocked(player) / (float)com.jaymospowers.core.Mastery.ALL,
			DURATION, DURATION_MASTERED);
	}

	/** A stopped player can't act: no attacking, mining, building, using items or interacting. */
	static void registerLocks() {
		// (also everyone a Time Stop holds, see ChronoTimeStop)
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
			locked(player) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) ->
			locked(player) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) ->
			locked(player) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, world, hand) ->
			locked(player) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
			locked(player) ? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS);
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !locked(player));
	}

	/** A player who can't act: held in a stasis field, or by a Time Stop. */
	private static boolean locked(net.minecraft.world.entity.player.Player player) {
		return isFrozen(player) || ChronoTimeStop.held(player);
	}

	/** True for a mob that a stasis field is holding still (server side). */
	static boolean isFrozen(Entity entity) {
		return FROZEN.containsKey(entity);
	}

	/** Server stopping: restore every projectile and forget everything. */
	static void releaseAll() {
		for (Map.Entry<Entity, Frozen> e : new ArrayList<>(FROZEN.entrySet())) {
			e.getValue().restore(e.getKey());
		}
		FROZEN.clear();
	}

	void start() {
		level.playSound(null, center.x, center.y, center.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0F, 0.5F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.8F);
		ChronoFx.particles(level, fx, MagicFx.LIGHT, center.x, center.y + 1.0, center.z, 40, 0.6, 0.6, 0.6, 0.25);
		capture();
		shell(48);
	}

	/** One tick. Returns false once the field has ended (and released everything). */
	boolean tick() {
		age++;
		if (--ticksLeft <= 0) {
			end();
			return false;
		}
		if (age % 2 == 0) {
			capture();
		}
		for (int i = held.size() - 1; i >= 0; i--) {
			Entity entity = held.get(i);
			Frozen frozen = FROZEN.get(entity);
			if (entity.isRemoved() || frozen == null) {
				held.remove(i);
				drop(entity);
				continue;
			}
			frozen.hold(entity);
			if (age % 10 == i % 10) {
				ChronoFx.particles(level, fx, MagicFx.CRACKLE, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(),
					2, entity.getBbWidth() * 0.4, entity.getBbHeight() * 0.3, entity.getBbWidth() * 0.4, 0.0);
			}
		}
		if (age % 2 == 0) {
			shell(22);
		}
		if (age % 10 == 0) {
			// tick... tock...
			boolean tick = (age / 10) % 2 == 1;
			level.playSound(null, center.x, center.y, center.z, SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.9F, tick ? 1.9F : 1.4F);
		}
		return true;
	}

	/** Ends the field now, letting everything it holds go. */
	void end() {
		for (Entity entity : held) {
			drop(entity);
		}
		held.clear();
		ticksLeft = 0;
		level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 1.4F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.5F, 1.6F);
		shell(60);
	}

	private void capture() {
		AABB box = new AABB(center, center).inflate(radius);
		// (Awakening pick: your side gets caught too) an enemy player in the field pulls the caster's teammates near it in too
		java.util.Set<Entity> side = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
		if (level.getPlayerByUUID(owner) instanceof net.minecraft.server.level.ServerPlayer caster) {
			for (net.minecraft.server.level.ServerPlayer p : level.players()) {
				if (p != caster && !p.isSpectator() && p.position().distanceToSqr(center) <= radius * radius
					&& !com.jaymospowers.core.TeamTime.allied(caster, p)) {
					double reach = radius + com.jaymospowers.core.TeamTime.RANGE;
					for (net.minecraft.server.level.ServerPlayer mate : level.players()) {
						if (mate != caster && !mate.isSpectator() && mate.isAlive() && mate.position().distanceToSqr(center) <= reach * reach
							&& com.jaymospowers.core.TeamTime.allied(caster, mate)) {
							side.add(mate);
						}
					}
					break;
				}
			}
		}
		List<Entity> caught = new ArrayList<>(level.getEntities((Entity) null, box, e -> freezable(e) && !e.getUUID().equals(owner)));
		caught.addAll(side);
		if (!dark && level.getPlayerByUUID(owner) instanceof net.minecraft.server.level.ServerPlayer caster) {
			// light road, Still Moment: only those set on the caster stop, and what they've thrown or shot
			caught.removeIf(entity -> !setOnCaster(caster, entity));
		}
		for (Entity entity : caught) {
			if (!side.contains(entity) && entity.position().distanceToSqr(center) > radius * radius || held.contains(entity)) {
				continue;
			}
			Frozen frozen = FROZEN.get(entity);
			if (frozen == null) {
				frozen = Frozen.of(entity);
				FROZEN.put(entity, frozen);
				ChronoFx.particles(level, fx, MagicFx.EMBER, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(),
					4, entity.getBbWidth() * 0.4, entity.getBbHeight() * 0.4, entity.getBbWidth() * 0.4, 0.0);
			}
			if (dark && entity instanceof LivingEntity living && frozen.holders == 0
				&& !(level.getPlayerByUUID(owner) instanceof net.minecraft.world.entity.player.Player caster && com.jaymospowers.core.Roads.friend(caster, living))) {
				// dark road, Withering Hour: the stopped age while it lasts
				living.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER, Math.max(1, ticksLeft), 0, false, true),
					level.getPlayerByUUID(owner));
			}
			frozen.holders++;
			held.add(entity);
			com.jaymospowers.core.trials.PowerTrials.reach(level.getPlayerByUUID(owner), "chrono.stasis_many", held.size());
		}
	}

	/** Whether {@code entity} is set on {@code caster}, or is a projectile thrown or shot by something that is. */
	private static boolean setOnCaster(net.minecraft.world.entity.player.Player caster, Entity entity) {
		if (entity instanceof Projectile projectile) {
			return projectile.getOwner() instanceof LivingEntity thrower && com.jaymospowers.core.Roads.setOn(caster, thrower);
		}
		return entity instanceof LivingEntity living && com.jaymospowers.core.Roads.setOn(caster, living);
	}

	private static boolean freezable(Entity entity) {
		if (!entity.isAlive()) {
			return false;
		}
		if (entity instanceof Mob) {
			return !(entity instanceof EnderDragon) && !(entity instanceof WitherBoss);
		}
		if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
			return !player.isSpectator();
		}
		if (entity instanceof Projectile) {
			// only projectiles in flight (arrows stuck in the ground have no motion)
			return !(entity instanceof FishingHook) && !(entity instanceof FireworkRocketEntity)
				&& entity.getDeltaMovement().lengthSqr() > 1.0E-4;
		}
		return false;
	}

	private static void drop(Entity entity) {
		Frozen frozen = FROZEN.get(entity);
		if (frozen != null && --frozen.holders <= 0) {
			FROZEN.remove(entity);
			if (!entity.isRemoved()) {
				frozen.restore(entity);
			}
			// (power parity 5) the blows it was dealt in the field land now
			StasisBank.released(entity);
		}
	}

	/** A golden sphere shell, slowly turning (Fibonacci points with a time-based twist), plus the 12 hour marks. */
	private void shell(int points) {
		double twist = age * 0.07;
		double golden = Math.PI * (3.0 - Math.sqrt(5.0));
		for (int i = 0; i < points; i++) {
			double y = 1.0 - (i + 0.5) / points * 2.0;
			double r = Math.sqrt(1.0 - y * y);
			double a = golden * i + twist + (age % 4) * 0.4;
			double px = center.x + Math.cos(a) * r * radius;
			double py = center.y + 1.0 + y * radius;
			double pz = center.z + Math.sin(a) * r * radius;
			ChronoFx.particles(level, fx, i % 7 == 0 ? AMBER_DUST : GOLD_DUST, px, py, pz, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (age % 10 == 0) {
			for (int h = 0; h < 12; h++) {
				double a = h / 12.0 * Math.PI * 2.0 - twist * 0.25;
				ChronoFx.particles(level, fx, h % 3 == 0 ? MagicFx.LIGHT : MagicFx.EMBER,
					center.x + Math.sin(a) * radius, center.y + 1.0, center.z - Math.cos(a) * radius, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
	}

	/** What a frozen entity looked like before, to put it back. */
	private static final class Frozen {
		final boolean projectile;
		final Vec3 position;
		final Vec3 velocity;
		final boolean noGravity;
		int holders;

		private Frozen(boolean projectile, Vec3 position, Vec3 velocity, boolean noGravity) {
			this.projectile = projectile;
			this.position = position;
			this.velocity = velocity;
			this.noGravity = noGravity;
		}

		static Frozen of(Entity entity) {
			boolean projectile = !(entity instanceof LivingEntity);
			Frozen frozen = new Frozen(projectile, entity.position(), entity.getDeltaMovement(), entity.isNoGravity());
			entity.setDeltaMovement(Vec3.ZERO);
			if (projectile) {
				entity.setNoGravity(true);
			}
			entity.needsSync = true;
			return frozen;
		}

		/** Every tick while frozen. Mobs are already held still by the mixin; projectiles are parked in place. */
		void hold(Entity entity) {
			if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
				// players move themselves, so pull them back to where time stopped (keeping where they look)
				if (player.position().distanceToSqr(position) > 1.0E-4) {
					player.connection.teleport(position.x, position.y, position.z, player.getYRot(), player.getXRot());
				}
				player.setDeltaMovement(Vec3.ZERO);
				player.resetFallDistance();
			} else if (projectile) {
				entity.setPos(position.x, position.y, position.z);
				if (entity.getDeltaMovement().lengthSqr() > 0.0) {
					entity.setDeltaMovement(Vec3.ZERO);
					entity.needsSync = true;
				}
			} else if (entity instanceof Creeper creeper && creeper.getSwellDir() > 0) {
				creeper.setSwellDir(-1);
			}
		}

		void restore(Entity entity) {
			if (projectile) {
				entity.setNoGravity(noGravity);
				entity.setDeltaMovement(velocity);
			} else {
				// release the knockback the mob took while frozen
				Vec3 pending = entity.getDeltaMovement();
				if (pending.length() > MAX_RELEASE_SPEED) {
					entity.setDeltaMovement(pending.normalize().scale(MAX_RELEASE_SPEED));
				}
			}
			entity.needsSync = true;
		}
	}
}
