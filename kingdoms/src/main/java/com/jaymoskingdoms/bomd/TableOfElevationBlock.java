package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Table of Elevation (Bosses of Mass Destruction's {@code LevitationBlock} and {@code LevitationBlockEntity};
 * LGPL-3.0, miyo6032): a table with a crystal floating over it. A player standing in the column seven blocks across over
 * or under one, from the world's floor to its roof, may fly as in creative; stepping out, they fall. The old mod found tables with its own chunk block cache; here
 * they're points of interest.
 */
public final class TableOfElevationBlock extends Block {
	/** How far out from the table the column reaches (each way; the old mod's default). */
	public static final int RADIUS = 3;
	static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 2, 16), Block.box(2, 2, 2, 14, 14, 14));
	/** Marks a player whose flight a table gave, so only that flight is taken back (it outlasts a logout). */
	static final String FLIGHT_TAG = "jaymoskingdoms.table_flight";

	public TableOfElevationBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(2) == 0) {
			level.addParticle(Fx.mote(0x5AA0FF, 0.5F), pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.4, pos.getY() + 1.1,
				pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.4, 0.0, 0.02, 0.0);
		}
	}

	/** Each half second: lets those in a table's column fly, and takes the flight back from those who've left it. */
	static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level)) {
				continue;
			}
			boolean within = !player.isSpectator() && inColumn(level, player);
			boolean had = player.entityTags().contains(FLIGHT_TAG);
			if (within && !had) {
				player.addTag(FLIGHT_TAG);
				if (!player.getAbilities().mayfly) {
					player.getAbilities().mayfly = true;
					player.onUpdateAbilities();
				}
			} else if (!within && had) {
				player.removeTag(FLIGHT_TAG);
				if (!player.isCreative() && !player.isSpectator()) {
					player.getAbilities().mayfly = false;
					player.getAbilities().flying = false;
					player.onUpdateAbilities();
				}
			}
			if (within && player.getAbilities().flying) {
				level.sendParticles(Fx.mote(0x5AA0FF, 0.4F), player.getX(), player.getY() + 0.5, player.getZ(), 3, 0.5, 0.5, 0.5, 0.0);
			}
		}
	}

	/** Whether a table stands within {@link #RADIUS} of {@code player} across, at any height. */
	private static boolean inColumn(ServerLevel level, ServerPlayer player) {
		BlockPos at = player.blockPosition();
		return com.jaymoskingdoms.Loaded.poiReady(level, at, RADIUS + 1) && level.getPoiManager().getInSquare(t -> t.is(NetherArena.TABLE), at, RADIUS + 1, PoiManager.Occupancy.ANY)
			.anyMatch(r -> Math.abs(r.getPos().getX() - at.getX()) <= RADIUS && Math.abs(r.getPos().getZ() - at.getZ()) <= RADIUS);
	}
}
