package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The element arts' motes in flight ({@link ElementArts}): a water orb, a shard of stone, a blade of air. Each is magic, not a
 * thrown thing: it is drawn each tick where it is ({@code draw}, through {@link Fx}), flies straight (falling a little if it
 * is heavy), and ends on the first foe of its caster it meets ({@code hit}) or on a wall or the end of its flight ({@code end}).
 */
final class ArtFlights {
	/** How wide a mote is when it looks for a foe in its path (blocks). */
	static final double CATCH = 0.5;

	/** One mote in flight. */
	private static final class Flight {
		final ServerLevel level;
		final UUID caster;
		Vec3 at, heading;
		final double drop;
		int left;
		final Consumer<Vec3> draw;
		final BiConsumer<LivingEntity, Vec3> hit;
		final Consumer<Vec3> end;

		Flight(ServerLevel level, UUID caster, Vec3 at, Vec3 heading, double drop, int left, Consumer<Vec3> draw, BiConsumer<LivingEntity, Vec3> hit,
			Consumer<Vec3> end) {
			this.level = level;
			this.caster = caster;
			this.at = at;
			this.heading = heading;
			this.drop = drop;
			this.left = left;
			this.draw = draw;
			this.hit = hit;
			this.end = end;
		}
	}

	private static final List<Flight> FLIGHTS = new ArrayList<>();

	private ArtFlights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FLIGHTS.clear());
	}

	static void clear() {
		FLIGHTS.clear();
	}

	/**
	 * Sends a mote from {@code from} along {@code heading} (blocks a tick) for {@code ticks}, falling {@code drop} a tick.
	 * {@code hit} gets the foe it meets and where; {@code end} gets where it stopped otherwise.
	 */
	static void fly(ServerLevel level, Player caster, Vec3 from, Vec3 heading, double drop, int ticks, Consumer<Vec3> draw,
		BiConsumer<LivingEntity, Vec3> hit, Consumer<Vec3> end) {
		FLIGHTS.add(new Flight(level, caster.getUUID(), from, heading, drop, ticks, draw, hit, end));
	}

	private static void tick() {
		if (FLIGHTS.isEmpty()) {
			return;
		}
		List<Flight> now = new ArrayList<>(FLIGHTS);
		for (Flight f : now) {
			if (!step(f)) {
				FLIGHTS.remove(f);
			}
		}
	}

	/** One tick of {@code f}: false once it is spent. */
	private static boolean step(Flight f) {
		Player caster = f.level.getPlayerByUUID(f.caster);
		if (caster == null || !caster.isAlive() || caster.level() != f.level) {
			return false;
		}
		Vec3 next = f.at.add(f.heading);
		BlockHitResult wall = f.level.clip(new ClipContext(f.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
		Vec3 stop = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(caster, f.at, stop, new AABB(f.at, stop).inflate(CATCH),
			e -> e instanceof LivingEntity l && ElementArts.foe(caster, l) && l.isPickable(), 64.0);
		f.draw.accept(f.at);
		if (hit != null && hit.getEntity() instanceof LivingEntity target) {
			f.hit.accept(target, hit.getLocation());
			return false;
		}
		if (wall.getType() != HitResult.Type.MISS || --f.left <= 0) {
			f.end.accept(stop);
			return false;
		}
		f.at = next;
		f.heading = f.heading.add(0.0, -f.drop, 0.0);
		return true;
	}

	/** Every mote of {@code caster}'s, gone (they left, or the world stopped). */
	static void drop(UUID caster) {
		for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext();) {
			if (it.next().caster.equals(caster)) {
				it.remove();
			}
		}
	}
}
