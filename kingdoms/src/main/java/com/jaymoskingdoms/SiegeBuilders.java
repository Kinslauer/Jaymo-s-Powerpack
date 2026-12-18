package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-18): "You should be able to hire the same house builders ... to build for you too." A town's builders
 * ({@link Builders}, the crew that puts up commissioned houses: {@link HouseOrders}) put up a player's siege engine
 * ({@link SiegeEngine}): asked through the builders' menu, a coin a part still to go ({@link #PART_FEE}, into the town's
 * treasury), for the player's nearest unfinished engine within {@link #REACH} blocks of whoever they asked. One of the
 * crew walks out to it and puts up a part every {@link #ACT_TICKS} from a chest beside the outline, else from the
 * owner's pack while they're near ({@link SiegeEngine#raiseFrom}). One engine a town at a time.
 */
final class SiegeBuilders {
	/** The fee for each part still to go up (milli). */
	static final long PART_FEE = Money.UNIT;
	/** An engine this far from the one asked (blocks) can be built. */
	static final double REACH = 96.0;
	/** A part goes up this often (ticks) once the builder's at it. */
	static final int ACT_TICKS = 40;
	/** The builder works from this near (blocks), walks this fast, repaths this often, and after this long stuck is set down there. */
	static final double WORK_REACH = 3.5, WALK_SPEED = 0.75;
	static final int REPATH_TICKS = 20, STUCK_TICKS = 200, LEG = 20;
	/** A builder lately hurt is left to flee (ticks). */
	static final int FLEE_TICKS = 100;

	/** Each town's engine job, and which of its crew is on it. */
	private static final Map<Integer, UUID> JOBS = new HashMap<>();
	private static final Map<Integer, Walk> ON = new HashMap<>();

	private static final class Walk {
		final UUID builder;
		double best = Double.MAX_VALUE;
		long improvedAt, repathAt, actAt;

		Walk(UUID builder, long now) {
			this.builder = builder;
			this.improvedAt = now;
		}
	}

	private SiegeBuilders() {
	}

	/** Wraps the builders' brain (after {@link Construction#register}). */
	static void register() {
		Builders.Brain next = Builders.brain();
		Builders.setBrain((level, builder) -> {
			if (!tick(level, builder)) {
				next.tick(level, builder);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			ON.clear();
		});
	}

	/** An engine the town's builders were hired for, ticking: its job is (still) on. */
	static void wanted(SiegeEngine engine, int faction) {
		JOBS.putIfAbsent(faction, engine.getUUID());
	}

	static void done(SiegeEngine engine, int faction) {
		if (engine.getUUID().equals(JOBS.get(faction))) {
			JOBS.remove(faction);
			ON.remove(faction);
		}
	}

	// ---- the builders' menu -------------------------------------------------------------------------------------------

	/** {@code player}'s nearest unfinished engine near {@code speaker} that no town is building yet, or null. */
	static @Nullable SiegeEngine engineOf(ServerLevel level, ServerPlayer player, LivingEntity speaker) {
		SiegeEngine best = null;
		for (SiegeEngine e : level.getEntitiesOfClass(SiegeEngine.class, speaker.getBoundingBox().inflate(REACH),
			e -> !e.finished() && e.hiredBy() < 0 && player.getUUID().equals(e.owner()))) {
			if (best == null || e.distanceToSqr(speaker) < best.distanceToSqr(speaker)) {
				best = e;
			}
		}
		return best;
	}

	static long fee(SiegeEngine engine) {
		return (long) (engine.parts().size() - engine.built()) * PART_FEE;
	}

	/** The choice on the builders' menu ({@link HouseOrders#menu}): greyed out with no engine to build or a job already on. */
	static Menus.Choice choice(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f) {
		SiegeEngine engine = engineOf(level, player, speaker);
		boolean free = !JOBS.containsKey(f.id());
		Component label = engine == null ? Component.translatable("house_orders.jaymoskingdoms.menu.engine.none")
			: Component.translatable("house_orders.jaymoskingdoms.menu.engine", Money.text(f, fee(engine)));
		return Menus.Choice.of(label, engine != null && free, p -> hire(level, p, speaker, f));
	}

	private static void hire(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f) {
		SiegeEngine engine = engineOf(level, player, speaker);
		if (engine == null || JOBS.containsKey(f.id())) {
			return;
		}
		long fee = fee(engine);
		if (!Money.charge(player, f, fee)) {
			player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.engine.poor", Money.text(f, fee)).withStyle(ChatFormatting.GRAY));
			return;
		}
		MinecraftServer server = level.getServer();
		long coins = fee / Money.UNIT;
		if (coins > 0L) {
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + coins));
		}
		engine.hire(f.id());
		JOBS.put(f.id(), engine.getUUID());
		player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.engine.hired", f.name()).withStyle(ChatFormatting.GRAY));
	}

	// ---- the builder at work ------------------------------------------------------------------------------------------

	/** One builder's tick: true if he's on the town's engine job, false to leave him to the rest of the brain. */
	static boolean tick(ServerLevel level, Worker b) {
		int f = b.factionId();
		UUID id = JOBS.get(f);
		if (id == null || b.isCarrying()) {
			return false;
		}
		Walk walk = ON.get(f);
		long now = level.getGameTime();
		if (walk != null && !walk.builder.equals(b.mob().getUUID())) {
			// someone else of the crew is on it, unless he's gone
			if (level.getEntity(walk.builder) instanceof PathfinderMob other && other.isAlive()) {
				return false;
			}
			walk = null;
		}
		if (!(level.getEntity(id) instanceof SiegeEngine engine) || engine.finished() || engine.hiredBy() != f) {
			JOBS.remove(f);
			ON.remove(f);
			return false;
		}
		if (b.mob().getLastHurtByMob() != null && b.ticksAlive() - b.mob().getLastHurtByMobTimestamp() < FLEE_TICKS) {
			return false;
		}
		if (walk == null) {
			walk = new Walk(b.mob().getUUID(), now);
			ON.put(f, walk);
		}
		BlockPos at = engine.blockPosition();
		b.setSite(at);
		b.setTask("building a siege engine");
		if (!approach(level, b, walk, engine, now) || now < walk.actAt) {
			return true;
		}
		walk.actAt = now + ACT_TICKS;
		Player owner = engine.owner() == null ? null : level.getPlayerByUUID(engine.owner());
		if (engine.raiseFrom(level, b.mob(), owner)) {
			b.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		} else {
			b.setTask("waiting for siege engine materials");
		}
		return true;
	}

	/** Walks toward the engine; true once within reach. Stuck too long: a puff of smoke, and he's there. */
	private static boolean approach(ServerLevel level, Worker b, Walk walk, SiegeEngine engine, long now) {
		PathfinderMob mob = b.mob();
		double dx = engine.getX() - mob.getX(), dz = engine.getZ() - mob.getZ();
		double across = Math.sqrt(dx * dx + dz * dz) - engine.getBbWidth() * 0.5;
		if (across <= WORK_REACH && Math.abs(engine.getY() - mob.getY()) <= 3.0) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(engine);
			return true;
		}
		if (across < walk.best - 0.5) {
			walk.best = across;
			walk.improvedAt = now;
		}
		if (now - walk.improvedAt > STUCK_TICKS) {
			BlockPos to = Construction.standable(level, engine.blockPosition().relative(engine.getDirection().getOpposite(), 2), 4);
			level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 1.0, mob.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
			mob.getNavigation().stop();
			mob.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
			level.sendParticles(ParticleTypes.POOF, to.getX() + 0.5, to.getY() + 1.0, to.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
			walk.best = Double.MAX_VALUE;
			walk.improvedAt = now;
			return false;
		}
		if (now >= walk.repathAt || mob.getNavigation().isDone()) {
			walk.repathAt = now + REPATH_TICKS;
			double flat = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
			BlockPos leg = flat > LEG ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(mob.getX() + dx / flat * LEG, mob.getY(), mob.getZ() + dz / flat * LEG)) : engine.blockPosition();
			mob.getNavigation().moveTo(leg.getX() + 0.5, leg.getY(), leg.getZ() + 0.5, WALK_SPEED);
		}
		return false;
	}
}
