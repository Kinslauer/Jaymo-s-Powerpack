package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Spared (Andy's divided land picks, 2026-12-29; {@code docs/Divided-Land-Plan.md}): one of the other Overworlds of Jaymo's
 * Powers ({@code power.zfighter.others.Others}), our own hills and rivers gone another way. A world came down on them too, and somebody gifted
 * went up and broke it. What was left of it fell in a line from north to south ({@link SparedLine}). East of the line they keep a list
 * of everybody with a gift, the Roll. West of it they've two rules: hurt nobody, and help when you can. They've been at war for six years.
 * <p>
 * It's a level of its own, made only where somebody goes, and nothing of ours runs in it while nobody's there.
 */
public final class Spared {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosKingdoms.id("spared"));

	/** Which law holds somewhere: the Roll, east of the line, or the two rules, west of it. */
	public enum Side {
		EAST, WEST;

		public Side other() {
			return this == EAST ? WEST : EAST;
		}
	}

	private Spared() {
	}

	public static void register() {
		SparedSites.register();
		SparedBook.init();
		SparedFolk.register();
		SparedGate.register();
		SparedRoad.register();
		SparedFoundry.register();
		SparedParley.register();
		SparedRoll.register();
		SparedStill.register();
		SparedFaces.register();
		SparedPrison.register();
		ServerLivingEntityEvents.AFTER_DEATH.register(SparedLaw::slew);
		ServerLifecycleEvents.SERVER_STARTED.register(SparedPlan::begin);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SparedPlan.end();
			SparedLine.clear();
			SparedFolk.clear();
			SparedGate.clear();
			SparedRoad.clear();
			SparedFoundry.clear();
			SparedParley.clear();
			SparedFaces.clear();
			SparedEnd.clear();
			SparedPrison.clear();
			SparedWay.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(Spared::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = level(server);
		if (level == null) {
			return;
		}
		SparedKnown.tick(server);
		SparedPrison.tick(server);
		if (level.players().isEmpty()) {
			SparedFolk.home();
			SparedGate.home();
			SparedFoundry.home();
			SparedWay.clear();
			return;
		}
		level.players().forEach(SparedBook::came);
		SparedPlan.keep(level);
		SparedPlan.Country land = SparedPlan.now();
		if (land != null) {
			SparedFolk.tick(level, land);
			SparedLaw.tick(level, land);
			SparedGate.tick(level, land);
			SparedRoad.tick(level, land);
			SparedFoundry.tick(level, land);
			SparedParley.tick(level, land);
			if (!SparedEnd.open(level)) {
				SparedRoll.tick(level, land);
			}
			SparedEnd.tick(level, land);
			SparedPrison.gate(level, land);
			SparedWay.tick(level, land);
		}
	}

	public static @Nullable ServerLevel level(MinecraftServer server) {
		return server.getLevel(LEVEL);
	}

	public static boolean in(Level level) {
		return level.dimension() == LEVEL;
	}

	/** Whose law holds where {@code entity} is, or null anywhere but there. */
	public static @Nullable Side law(Entity entity) {
		return in(entity.level()) ? SparedPlan.side(entity.getX(), entity.getZ()) : null;
	}
}
