package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Dynamite;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Animals flee danger (Andy's blast effects picks, c-flee; our own take on Creeper's Dislikes' idea, which is All Rights
 * Reserved, so none of its code). Herds and pets bolt away, as from a predator, from a creeper hissing to go off, lit TNT, a
 * lit stick of dynamite, a block falling near them, the bang of any blast (TNT, a creeper, a cannon's or a mangonel's hit)
 * and a lightning strike. They run for {@link #FLEE_TICKS} or so, then calm down and go back to grazing. This extends
 * {@link BlastFright}, where villagers run and horses shy ({@code equestrian.Equestrian#blast}): a ridden horse is the
 * rider's to settle, so it's left to that, and a pet told to sit stays sat (it flinches, it doesn't bolt). A hostile beast
 * (a hoglin) is not afraid.
 */
public final class AnimalFright {
	/** How far a blast startles (blocks), at least, plus this much for each point of its strength, at most {@link #BLAST_MOST}. */
	static final double BLAST_BASE = 10.0, BLAST_PER = 4.0, BLAST_MOST = 48.0;
	/** How far a lightning strike startles, and a hissing creeper, lit TNT or dynamite, or a falling block. */
	static final double BOLT = 24.0, THREAT = 10.0, FALLING = 5.0;
	/** How long a startled animal runs (ticks), and how fast (its walking speed times this). */
	static final int FLEE_TICKS = 80;
	static final double SPEED = 1.6;
	/** How far away it looks for somewhere to run (blocks across, up and down). */
	static final int AWAY = 14, AWAY_UP = 6;
	/** How often the dangers near players are looked for, and how far round each player (ticks, blocks). */
	static final int LOOK_EVERY = 10;
	static final double LOOK_REACH = 40.0;

	/** A fright: what it runs from, and until when. */
	private record Flight(Vec3 from, long until) {
	}

	private static final Map<Animal, Flight> FLEEING = new WeakHashMap<>();

	private AnimalFright() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AnimalFright::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FLEEING.clear());
	}

	/** A blast of {@code strength} (an explosion's radius, a shot's burst) went off at {@code at}: the animals who hear it bolt. */
	public static void blast(ServerLevel level, Vec3 at, double strength) {
		startle(level, at, Math.min(BLAST_MOST, BLAST_BASE + BLAST_PER * strength));
	}

	/** Lightning struck at {@code at}. */
	public static void bolt(ServerLevel level, Vec3 at) {
		startle(level, at, BOLT);
	}

	/** Every animal within {@code range} of {@code at} runs from it (the nearest for longest). */
	public static void startle(ServerLevel level, Vec3 at, double range) {
		long now = level.getGameTime();
		for (Animal animal : level.getEntitiesOfClass(Animal.class, new AABB(at, at).inflate(range), AnimalFright::frightens)) {
			double d = animal.position().distanceTo(at);
			if (d > range) {
				continue;
			}
			long until = now + (long) (FLEE_TICKS * (0.5 + 0.5 * (1.0 - d / range)));
			Flight was = FLEEING.get(animal);
			if (was == null || was.until() < until) {
				FLEEING.put(animal, new Flight(at, until));
				run(animal, at, (int) (until - now));
			}
		}
	}

	/** Whether {@code animal} can be frightened off: not hostile, not a ridden horse, not a pet told to sit. */
	static boolean frightens(Animal animal) {
		if (!animal.isAlive() || animal instanceof Enemy || animal.isNoAi() || animal.isPassenger()) {
			return false;
		}
		if (animal instanceof AbstractHorse horse && horse.isVehicle()) {
			return false;
		}
		return !(animal instanceof TamableAnimal pet && pet.isOrderedToSit());
	}

	/** Sends {@code animal} running from {@code from}, for {@code ticks}. */
	private static void run(Animal animal, Vec3 from, int ticks) {
		// those that think with a brain (goats, camels, armadillos) panic their own way
		if (animal.getBrain().checkMemory(MemoryModuleType.IS_PANICKING, MemoryStatus.REGISTERED)) {
			animal.getBrain().setMemoryWithExpiry(MemoryModuleType.IS_PANICKING, true, ticks);
		}
		Vec3 to = DefaultRandomPos.getPosAway(animal, AWAY, AWAY_UP, from);
		if (to != null) {
			animal.getNavigation().moveTo(to.x, to.y, to.z, SPEED);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			for (ServerPlayer player : level.players()) {
				// the dangers about: a hissing creeper, lit TNT or dynamite, a falling block
				for (Entity e : level.getEntities((Entity) null, player.getBoundingBox().inflate(LOOK_REACH), AnimalFright::danger)) {
					startle(level, e.position(), e instanceof FallingBlockEntity ? FALLING : THREAT);
				}
			}
		}
		// keep the frightened running till their fright is over
		for (Iterator<Map.Entry<Animal, Flight>> it = FLEEING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Animal, Flight> e = it.next();
			Animal animal = e.getKey();
			Flight f = e.getValue();
			long now = animal.level().getGameTime();
			if (!animal.isAlive() || now >= f.until() || !frightens(animal)) {
				it.remove();
				continue;
			}
			if (animal.getNavigation().isDone()) {
				run(animal, f.from(), (int) (f.until() - now));
			}
		}
	}

	/** Whether {@code e} is a danger animals run from. */
	private static boolean danger(Entity e) {
		if (e instanceof Creeper creeper) {
			return creeper.isAlive() && (creeper.getSwellDir() > 0 || creeper.isIgnited());
		}
		return e instanceof PrimedTnt || e instanceof Dynamite || e instanceof FallingBlockEntity;
	}
}
