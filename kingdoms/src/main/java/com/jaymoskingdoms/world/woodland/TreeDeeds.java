package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.PackAdvancements;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The woodcraft advancements ({@code jaymoskingdoms:woods/*}), after Sable Trees' (Snissac, MIT; our own names and
 * deeds): felling a tree, one that fell toward its notch, an old two-by-two trunk, a tree of yours knocking over
 * {@link #DOMINOES} more, riding a log down the water, crossing a gap on a fallen tree, living through a falling tree's
 * blow on a heart or less, digging a stump's roots out, a stump made a chopping block, and two kept quiet: a blast
 * throwing a fallen tree, and lightning felling one near you.
 */
public final class TreeDeeds {
	/** How often (ticks) players are looked at for the riding and crossing deeds. */
	static final int EVERY = 10;
	/** Felled trees knocked over by your felling this soon after it, this near, count toward {@link #DOMINOES}. */
	static final int CHAIN_TICKS = 400;
	static final double CHAIN_REACH = 48.0;
	static final int DOMINOES = 2;
	/** A fallen tree you stand on is a bridge with this much air (blocks) under it there. */
	static final int GAP = 3;
	/** Living through a tree's blow on this much health or less. */
	static final float CLOSE_SHAVE = 2.0F;
	/** Being this near when a blast throws a tree, or lightning fells one. */
	static final double WITNESS = 32.0;

	/** Each player's last felling: where, when, and how many trees it has knocked over since. */
	private record Fell(BlockPos at, long tick, int knocked) {
	}

	private static final Map<UUID, Fell> FELLS = new HashMap<>();

	private TreeDeeds() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				look(server);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && player.isAlive() && player.getHealth() <= CLOSE_SHAVE && byTree(source)) {
				award(player, "close_shave");
			}
		});
	}

	private static void award(ServerPlayer player, String name) {
		PackAdvancements.awardOwn(player, "woods/" + name, "done");
	}

	/** {@code player} cut a tree through at {@code cut}: {@code ring} logs wide there, toward its notch if {@code notched}. */
	static void felled(ServerPlayer player, BlockPos cut, int ring, boolean notched) {
		award(player, "root");
		if (notched) {
			award(player, "notch");
		}
		if (ring >= 4) {
			award(player, "old_giant");
		}
		FELLS.put(player.getUUID(), new Fell(cut.immutable(), player.level().getGameTime(), 0));
	}

	/** A tree a player brought down knocked over the one standing at {@code foot}: the nearest recent feller is credited. */
	static void knocked(ServerLevel level, BlockPos foot) {
		ServerPlayer best = null;
		double bestD = CHAIN_REACH * CHAIN_REACH;
		for (ServerPlayer p : level.players()) {
			Fell f = FELLS.get(p.getUUID());
			if (f == null || level.getGameTime() - f.tick() > CHAIN_TICKS) {
				continue;
			}
			double d = f.at().distSqr(foot);
			if (d <= bestD) {
				bestD = d;
				best = p;
			}
		}
		if (best == null) {
			return;
		}
		Fell f = FELLS.get(best.getUUID());
		Fell now = new Fell(f.at(), f.tick(), f.knocked() + 1);
		FELLS.put(best.getUUID(), now);
		if (now.knocked() >= DOMINOES) {
			award(best, "dominoes");
		}
	}

	/** Lightning felled the tree at {@code foot}: those near saw it. */
	static void struck(ServerLevel level, BlockPos foot) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(Vec3.atCenterOf(foot)) <= WITNESS * WITNESS) {
				award(p, "struck");
			}
		}
	}

	/** A blast at {@code center} threw a fallen tree: those near saw it. */
	static void thrown(ServerLevel level, Vec3 center) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(center) <= WITNESS * WITNESS) {
				award(p, "blown");
			}
		}
	}

	/** {@code player} dug a stump's roots out. */
	static void roots(ServerPlayer player) {
		award(player, "roots");
	}

	/** {@code player} levelled a stump into a chopping block. */
	static void stumpTable(ServerPlayer player) {
		award(player, "stump_table");
	}

	/** Whether {@code source} is a falling tree's blow: ours, or Felled's crushing. */
	private static boolean byTree(DamageSource source) {
		if (source.getDirectEntity() instanceof FallingTree) {
			return true;
		}
		return source.typeHolder().unwrapKey().map(k -> k.identifier().getNamespace().equals("felled")).orElse(false)
			|| source.is(DamageTypes.FALLING_BLOCK) && source.getDirectEntity() != null
				&& source.getDirectEntity().getClass().getName().startsWith("com.raiiiden.");
	}

	/** Players riding a fallen tree on the water, or standing on one over a gap. */
	private static void look(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator() || !player.onGround()) {
				continue;
			}
			BlockPos under = BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ());
			Entity felled = felledUnder(level, player);
			boolean onTree = felled != null || SettledTrees.settled(level, under) || ourTreeUnder(level, player);
			if (!onTree) {
				continue;
			}
			if (felled != null && level.getFluidState(BlockPos.containing(player.getX(), player.getY() - 1.0, player.getZ())).is(FluidTags.WATER)) {
				award(player, "river_rider");
			}
			BlockPos below = BlockPos.containing(player.getX(), player.getY() - 1.2, player.getZ());
			boolean gap = true;
			for (int i = 0; i < GAP; i++) {
				var s = level.getBlockState(below.below(i));
				if (!s.isAir() && !s.getFluidState().is(FluidTags.WATER) && !s.is(BlockTags.LEAVES)) {
					gap = false;
					break;
				}
			}
			if (gap) {
				award(player, "fallen_bridge");
			}
		}
	}

	/** The Felled tree {@code player} stands on, or null. */
	private static Entity felledUnder(ServerLevel level, ServerPlayer player) {
		AABB feet = player.getBoundingBox().move(0.0, -0.25, 0.0).deflate(0.05, 0.0, 0.05);
		List<Entity> trees = FelledCompat.trees(level);
		for (Entity tree : trees) {
			if (tree.distanceToSqr(player) < 40.0 * 40.0 && tree.getBoundingBox().intersects(feet)) {
				return tree;
			}
		}
		return null;
	}

	/** Whether {@code player} stands on one of our lying trees. */
	private static boolean ourTreeUnder(ServerLevel level, ServerPlayer player) {
		AABB feet = player.getBoundingBox().move(0.0, -0.25, 0.0);
		return !level.getEntitiesOfClass(FallingTree.class, feet, t -> t.isAlive() && t.solid()).isEmpty();
	}
}
