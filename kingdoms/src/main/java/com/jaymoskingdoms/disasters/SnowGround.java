package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.sailing.Winds;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Snow on the ground, shaped by the wind (after Hoarfrost by Pocky, MIT: its drifts, snowy crowns and powder; our own code).
 * The snow itself still piles up by Immersive Snow Reloaded and the game, and melts by Jaymo's Kitchen's seasons; this only
 * moves it about:
 * <ul>
 * <li><b>Drifts</b>: while it snows ({@link Snowfall} snow or harder), snow already lying in the lee of a hill, wall or wood
 * ({@link Winds#shelter}) gains layers up to {@link #DRIFT_MOST}, deeper the calmer the spot; on an open crest in a strong
 * wind it's swept back down to {@link #SWEPT}.</li>
 * <li><b>Snowy crowns</b>: brush through leaves, bump into them or land in a tree, and the snow lying on the crown over you
 * slides off and comes down on you (a falling block, so it lands as snow).</li>
 * <li><b>Powder</b>: a blast over snowy ground throws up a cloud of powder ({@link #blast}).</li>
 * <li><b>Lamps</b>: snow within reach of a lamp, torch or fire (block light {@link #LAMP_MELT} or more) melts a layer at a
 * time ({@code SnowLampMixin}); the game itself only melts it right beside one.</li>
 * </ul>
 * Fence posts don't get caps: the game's snow can't sit on a post.
 */
public final class SnowGround {
	/** How often (ticks) each player's surroundings are looked at, how many spots, and how far round them (blocks). */
	static final int EVERY = 10, TRIES = 6;
	static final int REACH = 40;
	/** Drifts: snow grows in a spot getting less than this share of the wind, up to this many layers at the calmest. */
	static final float LEE = 0.6F;
	static final int DRIFT_LEAST = 3, DRIFT_MOST = 7;
	/** The odds a lee spot gains a layer in a look, at a whiteout (less in lighter snow). */
	static final float DRIFT_ODDS = 0.5F;
	/** Swept: from this wind on an open crest, snow deeper than this is blown back down a layer at a time. */
	static final float SWEEP_WIND = 1.0F;
	static final int SWEPT = 2;
	static final float SWEEP_ODDS = 0.25F;
	/** Crowns: how often (ticks) a player's brush with leaves is checked, the least speed (blocks a tick) that counts, and the rest after a shake. */
	static final int BRUSH_EVERY = 4, BRUSH_REST = 30;
	static final double BRUSH_SPEED = 0.08;
	/** How far round the leaves touched (blocks) the crown's snow comes off, and how far up the crown is looked for. */
	static final int SHAKE_REACH = 1, CROWN_UP = 6;
	/** Lamps: snow in this much block light or more melts. */
	public static final int LAMP_MELT = 9;
	/** Powder from a blast: puffs per block of its radius. */
	static final int BLAST_PUFFS = 12;

	private static final Map<ServerPlayer, Long> SHOOK = new WeakHashMap<>();

	private SnowGround() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SnowGround::tick);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		ServerLevel level = server.overworld();
		RandomSource random = level.getRandom();
		for (ServerPlayer p : level.players()) {
			if (!Loaded.under(p)) {
				continue;
			}
			if (p.isSpectator()) {
				continue;
			}
			if (t % EVERY == 0) {
				for (int i = 0; i < TRIES; i++) {
					drift(level, p.getBlockX() + random.nextInt(REACH * 2 + 1) - REACH, p.getBlockZ() + random.nextInt(REACH * 2 + 1) - REACH, random);
				}
			}
			if (t % BRUSH_EVERY == 0) {
				brush(level, p);
			}
		}
	}

	// ---- drifts ------------------------------------------------------------------------------------------------------

	private static void drift(ServerLevel level, int x, int z, RandomSource random) {
		// (made and loaded: hasChunk is also true of a chunk only scheduled, and reading that held the server thread)
		if (!com.jaymoskingdoms.Loaded.made(level, x, z)) {
			return;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, 0, z));
		// a single layer doesn't block movement, so the snow is either at the height map's foot or just under it
		BlockPos at = top;
		BlockState state = level.getBlockState(at);
		if (!state.is(Blocks.SNOW)) {
			at = top.below();
			state = level.getBlockState(at);
			if (!state.is(Blocks.SNOW)) {
				return;
			}
		}
		float grade = Snowfall.grade(level, x + 0.5, at.getY() + 1.0, z + 0.5);
		if (grade < Snowfall.SNOW) {
			return;
		}
		int layers = state.getValue(SnowLayerBlock.LAYERS);
		float shelter = Winds.shelter(level, x + 0.5, at.getY() + 0.5, z + 0.5);
		if (shelter < LEE) {
			int most = Math.round(Mth.lerp(shelter / LEE, DRIFT_MOST, DRIFT_LEAST));
			if (layers < most && random.nextFloat() < DRIFT_ODDS * grade / Snowfall.WHITEOUT) {
				level.setBlock(at, state.setValue(SnowLayerBlock.LAYERS, layers + 1), 2);
			}
		} else if (shelter >= 1.0F && layers > SWEPT && Winds.strength(level, x, z) >= SWEEP_WIND && random.nextFloat() < SWEEP_ODDS) {
			level.setBlock(at, state.setValue(SnowLayerBlock.LAYERS, layers - 1), 2);
			level.sendParticles(ParticleTypes.SNOWFLAKE, x + 0.5, at.getY() + layers / 8.0, z + 0.5, 6, 0.4, 0.1, 0.4, 0.05);
		}
	}

	// ---- snowy crowns ------------------------------------------------------------------------------------------------

	/** {@code p} brushing through or bumping into leaves, or landing in a tree, shakes the snow off the crown over them. */
	private static void brush(ServerLevel level, ServerPlayer p) {
		Vec3 move = p.getDeltaMovement();
		boolean moving = move.horizontalDistance() > BRUSH_SPEED || move.y < -0.3 || p.horizontalCollision;
		if (!moving || level.getGameTime() - SHOOK.getOrDefault(p, Long.MIN_VALUE / 2) < BRUSH_REST) {
			return;
		}
		BlockPos at = p.blockPosition();
		if (level.getBiome(at).value().getPrecipitationAt(at, level.getSeaLevel()) != Biome.Precipitation.SNOW) {
			return;
		}
		AABB box = p.getBoundingBox().inflate(0.35, 0.2, 0.35);
		for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.floor(box.maxX),
			Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			if (level.getBlockState(pos).is(BlockTags.LEAVES)) {
				SHOOK.put(p, level.getGameTime());
				shake(level, pos.immutable());
				return;
			}
		}
	}

	/** The snow on the crowns over {@code leaves} and round it slides off. */
	static void shake(ServerLevel level, BlockPos leaves) {
		for (int dx = -SHAKE_REACH; dx <= SHAKE_REACH; dx++) {
			for (int dz = -SHAKE_REACH; dz <= SHAKE_REACH; dz++) {
				BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(leaves.getX() + dx, leaves.getY(), leaves.getZ() + dz);
				for (int up = 0; up <= CROWN_UP; up++, at.move(0, 1, 0)) {
					BlockState state = level.getBlockState(at);
					if (state.is(Blocks.SNOW) && level.getBlockState(at.below()).is(BlockTags.LEAVES)) {
						FallingBlockEntity.fall(level, at.immutable(), state);
						level.sendParticles(ParticleTypes.SNOWFLAKE, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, 8, 0.35, 0.1, 0.35, 0.02);
						break;
					}
					if (!state.isAir() && !state.is(BlockTags.LEAVES)) {
						break;
					}
				}
			}
		}
	}

	// ---- powder and lamps ---------------------------------------------------------------------------------------------

	/** A blast at {@code center}: over snowy ground it throws up a cloud of powder. */
	public static void blast(Level level, Vec3 center, float radius) {
		if (!(level instanceof ServerLevel server)) {
			return;
		}
		int r = Mth.ceil(Math.min(radius, 8.0F));
		BlockPos foot = BlockPos.containing(center);
		boolean snowy = false;
		for (int dy = -2; dy <= 1 && !snowy; dy++) {
			BlockState s = level.getBlockState(foot.offset(0, dy, 0));
			snowy = s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW);
		}
		if (!snowy && Snowfall.grade(level, center.x, center.y, center.z) < Snowfall.SNOW) {
			return;
		}
		server.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y + 0.5, center.z, BLAST_PUFFS * r, r * 0.5, 0.6, r * 0.5, 0.25);
		server.sendParticles(ParticleTypes.WHITE_ASH, center.x, center.y + 1.0, center.z, BLAST_PUFFS * r / 2, r * 0.6, 1.0, r * 0.6, 0.05);
	}

	/** (From {@code SnowLampMixin}) A random tick of a snow layer: true if a lamp's warmth melted a layer off it. */
	public static boolean lamp(BlockState state, ServerLevel level, BlockPos pos) {
		if (level.getBrightness(LightLayer.BLOCK, pos) < LAMP_MELT) {
			return false;
		}
		int layers = state.getValue(SnowLayerBlock.LAYERS);
		if (layers > 1) {
			level.setBlock(pos, state.setValue(SnowLayerBlock.LAYERS, layers - 1), 2);
		} else {
			level.removeBlock(pos, false);
		}
		return true;
	}
}
