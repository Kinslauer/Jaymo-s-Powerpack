package com.jaymospowers.power.gravity;

import com.jaymospowers.core.BurningGround;
import com.jaymospowers.core.Loaded;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Meteor's crater, dug as a bowl (Andy, 2026-12-06: "carve the terrain, a real crater, not just an explosion"): round
 * where it struck, wide and shallow as real craters are, its size the meteor's ({@link #RADIUS_MIN} for a tap to
 * {@link #RADIUS_MAX} for a full charge, {@link #DEPTH_SHARE} of that deep). The ground inside is dug out from the middle
 * outward, a few thousand blocks a tick ({@link #PER_TICK}), while the shockwave runs, so what it leaves hanging is
 * brought down by the sweep after it ({@link GravityMeteorSweep}). The floor is scorched rock, a low lip of thrown-up earth
 * rings it, and once it's dug its floor and lip burn ({@link BurningGround}, more fires the bigger it was) for about ten
 * minutes. The crater stays for good (Andy, 2026-12-06): nothing of it comes back through terrain return.
 * <p>
 * Dug only with {@code mobGriefing} on, never on a kingdom's or settlement's land, and only where the meteor's caller may
 * break blocks (spawn protection, claim mods; checked while they're online).
 */
public final class GravityMeteorCrater {
	// ---- tuning ----
	/** The bowl's radius (blocks) for a tap and for a full charge, and its depth as a share of the radius. */
	static final double RADIUS_MIN = 5.0, RADIUS_MAX = 24.0, DEPTH_SHARE = 0.35;
	/** Above the impact point, ground is cleared up to this share of the radius (higher ground round it is left as a wall). */
	static final double CLEAR_ABOVE_SHARE = 0.6;
	/** The lip: its width (blocks) beyond the bowl, and the share of its columns that get a block of thrown-up earth. */
	static final int LIP = 2;
	static final float LIP_SHARE = 0.6F;
	/** One floor block in this many is magma; the rest is blackstone, basalt and coarse dirt. */
	static final int MAGMA_ONE_IN = 6;
	/** How far down (blocks) under the bowl's bottom its floor is looked for, where the blasts dug deeper. */
	static final int FLOOR_SEARCH = 8;
	/** Fires lit over the crater once it's dug: a tap's, a full charge's. */
	static final int FIRES_MIN = 8, FIRES_MAX = 60;
	/** Blocks changed a tick, over every crater being dug. */
	static final int PER_TICK = 2500;
	/** Within this far (blocks) of a settlement's seat, beyond the bowl, nothing is dug (see SoftBreak). */
	static final double SETTLEMENT_RADIUS = 64.0;

	/** A crater being dug: its columns (offsets from the middle), nearest first, and the blocks of the one being dug. */
	private static final class Dig {
		final ResourceKey<Level> dimension;
		final UUID owner;
		final BlockPos centre;
		final double radius;
		final int depth, fires;
		boolean oresStay;
		final ArrayDeque<int[]> columns = new ArrayDeque<>();
		final ArrayDeque<BlockPos> blocks = new ArrayDeque<>();
		@Nullable BlockPos floor;

		Dig(ResourceKey<Level> dimension, UUID owner, BlockPos centre, double radius, int depth, int fires) {
			this.dimension = dimension;
			this.owner = owner;
			this.centre = centre;
			this.radius = radius;
			this.depth = depth;
			this.fires = fires;
		}
	}

	private static final List<Dig> DIGS = new ArrayList<>();

	private GravityMeteorCrater() {
	}

	/** A meteor of this charge (0 to 1) has struck at {@code at}: its crater starts being dug. */
	static void dig(ServerLevel level, @Nullable ServerPlayer owner, Vec3 at, float charge) {
		dig(level, owner, at, Mth.lerp(charge, RADIUS_MIN, RADIUS_MAX), Math.round(Mth.lerp(charge, FIRES_MIN, FIRES_MAX)), false);
	}

	/** A crater {@code radius} blocks across its half, with this many fires in it; {@code oresStay}: it leaves ores standing (the Dying Star's, the Whole Sky's). */
	public static void dig(ServerLevel level, @Nullable ServerPlayer owner, Vec3 at, double radius, int fires, boolean oresStay) {
		BlockPos centre = BlockPos.containing(at);
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING) || owner != null && !owner.mayBuild()
			|| com.jaymospowers.power.zfighter.ZFighterKingdoms.protectedLand(level, centre, SETTLEMENT_RADIUS + radius)) {
			return;
		}
		Dig dig = new Dig(level.dimension(), owner == null ? new UUID(0L, 0L) : owner.getUUID(), centre, radius,
			Math.max(1, (int)Math.round(radius * DEPTH_SHARE)), fires);
		dig.oresStay = oresStay;
		int reach = Mth.ceil(radius) + LIP;
		List<int[]> columns = new ArrayList<>();
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (dx * dx + dz * dz <= (radius + LIP) * (radius + LIP)) {
					columns.add(new int[] {dx, dz});
				}
			}
		}
		columns.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
		dig.columns.addAll(columns);
		DIGS.add(dig);
	}

	static void tick(MinecraftServer server) {
		int budget = PER_TICK;
		for (Iterator<Dig> it = DIGS.iterator(); it.hasNext() && budget > 0; ) {
			Dig dig = it.next();
			ServerLevel level = server.getLevel(dig.dimension);
			if (level == null) {
				it.remove();
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(dig.owner);
			RandomSource random = level.getRandom();
			while (budget > 0) {
				if (!dig.blocks.isEmpty()) {
					BlockPos pos = dig.blocks.poll();
					budget--;
					BlockState state = level.getBlockState(pos);
					if (!state.isAir() && (!dig.oresStay || !state.is(net.minecraft.tags.BlockTags.ORES)) && breakable(level, pos, state, owner)) {
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
					continue;
				}
				if (dig.floor != null) {
					// the floor: the first ground at or under the bowl's bottom (the blasts may have dug deeper)
					BlockPos.MutableBlockPos pos = dig.floor.mutable();
					dig.floor = null;
					budget--;
					for (int i = 0; i < FLOOR_SEARCH && level.getBlockState(pos).isAir() && pos.getY() > level.getMinY(); i++) {
						pos.move(net.minecraft.core.Direction.DOWN);
					}
					BlockState state = level.getBlockState(pos);
					if (!state.isAir() && (!dig.oresStay || !state.is(net.minecraft.tags.BlockTags.ORES)) && breakable(level, pos, state, owner)) {
						level.setBlock(pos, scorched(random), Block.UPDATE_ALL);
					}
					continue;
				}
				int[] col = dig.columns.poll();
				if (col == null) {
					break;
				}
				int x = dig.centre.getX() + col[0], z = dig.centre.getZ() + col[1];
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				double k = Math.sqrt(col[0] * col[0] + col[1] * col[1]) / dig.radius;
				int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				if (k > 1.0) {
					// the lip: earth thrown up round the edge
					budget--;
					BlockPos at = new BlockPos(x, surface, z);
					BlockPos under = at.below();
					if (random.nextFloat() < LIP_SHARE && level.getBlockState(at).canBeReplaced() && level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP)
						&& (owner == null || com.jaymospowers.power.arsenal.ArsenalDamocles.mayBreak(owner, level, at, level.getBlockState(at)))) {
						level.setBlock(at, random.nextBoolean() ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_ALL);
					}
					continue;
				}
				int bottom = dig.centre.getY() - (int)Math.round(dig.depth * (1.0 - k * k));
				int top = Math.min(surface, dig.centre.getY() + (int)Math.round(dig.radius * CLEAR_ABOVE_SHARE));
				for (int y = top; y > bottom; y--) {
					dig.blocks.add(new BlockPos(x, y, z));
				}
				dig.floor = new BlockPos(x, Math.min(bottom, surface - 1), z);
			}
			if (dig.columns.isEmpty() && dig.blocks.isEmpty() && dig.floor == null) {
				it.remove();
				BurningGround.light(level, dig.centre, dig.radius + LIP, dig.fires, owner);
			}
		}
	}

	/** Whether the crater may take this block: not unbreakable, not holding anything, not water or lava, and the caller could break it. */
	private static boolean breakable(ServerLevel level, BlockPos pos, BlockState state, @Nullable ServerPlayer owner) {
		return state.getDestroySpeed(level, pos) >= 0.0F && !state.hasBlockEntity() && state.getFluidState().isEmpty()
			&& (owner == null || com.jaymospowers.power.arsenal.ArsenalDamocles.mayBreak(owner, level, pos, state));
	}

	private static BlockState scorched(RandomSource random) {
		if (random.nextInt(MAGMA_ONE_IN) == 0) {
			return Blocks.MAGMA_BLOCK.defaultBlockState();
		}
		return switch (random.nextInt(3)) {
			case 0 -> Blocks.BLACKSTONE.defaultBlockState();
			case 1 -> Blocks.BASALT.defaultBlockState();
			default -> Blocks.COARSE_DIRT.defaultBlockState();
		};
	}

	static void clear() {
		DIGS.clear();
	}
}
