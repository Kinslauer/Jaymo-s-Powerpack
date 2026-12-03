package com.jaymoskingdoms.disasters;

import java.util.Map;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * The world shaken indoors in a quake (Andy's Disasterpiece picks, q-world; our own code). Round each player in one, bells
 * swing and ring by themselves, things slide off shelves and drop out of item frames, water slops out of cauldrons, and
 * in a severe one (doing damage) window glass shatters and old stonework cracks. Lanterns swinging and the view rolling
 * are the clients' ({@code QuakeSway}, {@code CalamitiesClient}).
 */
public final class QuakeWorld {
	/** How often (ticks) bells, shelves and frames round a player are shaken, and how far round (blocks). */
	static final int EVERY = 10;
	static final double REACH = 14.0;
	/** How often (ticks) the blocks round a player are looked through for cauldrons, glass and stonework, and how far round. */
	static final int SCAN_EVERY = 20, SCAN = 8;
	/** The odds, each time, at full shaking: a bell rings, a shelf sheds a thing, a frame drops its thing, a cauldron slops. */
	static final float BELL = 0.3F, SHELF = 0.15F, FRAME = 0.12F, SLOP = 0.25F;
	/** By magnitude, the odds each time that a pane or block of glass shatters, and that stone brick cracks. */
	static final float[] GLASS = {0.0F, 0.0F, 0.0F, 0.01F, 0.02F, 0.04F}, CRACK = {0.0F, 0.0F, 0.0F, 0.004F, 0.008F, 0.015F};
	/** Stonework and what it cracks into. */
	static final Map<Block, Block> CRACKED = Map.of(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.DEEPSLATE_BRICKS,
		Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES, Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS,
		Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);

	private QuakeWorld() {
	}

	/** The jolt before a quake: every bell round {@code p} rings once. */
	static void jolt(ServerLevel level, ServerPlayer p, RandomSource random) {
		blockEntities(level, p, random, 1.0F, 0.0F);
	}

	/** One tick of a quake of magnitude {@code m} round {@code p}, shaking {@code here} (0..1) there. */
	static void shake(ServerLevel level, ServerPlayer p, int m, float here, RandomSource random, long now, boolean damage) {
		long t = now + p.getId();
		if (t % EVERY == 0) {
			blockEntities(level, p, random, BELL * here, SHELF * here);
			frames(level, p, random, FRAME * here);
		}
		if (t % SCAN_EVERY == 0) {
			scan(level, p.blockPosition(), m, here, random, damage);
		}
	}

	/** The bells and shelves in the chunks round {@code p}: each bell rings with odds {@code bell}, each shelf sheds a thing
	 * with odds {@code shelf}. */
	private static void blockEntities(ServerLevel level, ServerPlayer p, RandomSource random, float bell, float shelf) {
		int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
		double reach = REACH * REACH;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : java.util.List.copyOf(chunk.getBlockEntities().values())) {
					BlockPos pos = be.getBlockPos();
					if (pos.distToCenterSqr(p.position()) > reach) {
						continue;
					}
					BlockState state = be.getBlockState();
					if (be instanceof BellBlockEntity && state.getBlock() instanceof BellBlock b && random.nextFloat() < bell) {
						b.attemptToRing(level, pos, state.getValue(BellBlock.FACING));
					} else if (be instanceof ShelfBlockEntity s && random.nextFloat() < shelf) {
						shed(level, s, pos, state, random);
					}
				}
			}
		}
	}

	/** A thing slides off the shelf at {@code pos} to the floor in front of it. */
	private static void shed(ServerLevel level, ShelfBlockEntity shelf, BlockPos pos, BlockState state, RandomSource random) {
		var items = shelf.getItems();
		int start = random.nextInt(items.size());
		for (int i = 0; i < items.size(); i++) {
			int slot = (start + i) % items.size();
			if (items.get(slot).isEmpty()) {
				continue;
			}
			ItemStack thing = shelf.removeItem(slot, items.get(slot).getCount());
			shelf.setChanged();
			level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
			Direction front = state.hasProperty(ShelfBlock.FACING) ? state.getValue(ShelfBlock.FACING) : Direction.UP;
			Vec3 at = Vec3.atCenterOf(pos).add(front.getStepX() * 0.7, 0.0, front.getStepZ() * 0.7);
			ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, thing);
			dropped.setDeltaMovement(front.getStepX() * 0.1, 0.05, front.getStepZ() * 0.1);
			level.addFreshEntity(dropped);
			level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 0.8F + random.nextFloat() * 0.3F);
			return;
		}
	}

	/** The item frames round {@code p}: each drops its thing with odds {@code odds}. */
	private static void frames(ServerLevel level, ServerPlayer p, RandomSource random, float odds) {
		for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, p.getBoundingBox().inflate(REACH), f -> !f.getItem().isEmpty())) {
			if (random.nextFloat() >= odds) {
				continue;
			}
			ItemStack thing = frame.getItem().copy();
			frame.setItem(ItemStack.EMPTY);
			Direction facing = frame.getDirection();
			ItemEntity dropped = new ItemEntity(level, frame.getX() + facing.getStepX() * 0.2, frame.getY(), frame.getZ() + facing.getStepZ() * 0.2, thing);
			dropped.setDeltaMovement(facing.getStepX() * 0.08, 0.02, facing.getStepZ() * 0.08);
			level.addFreshEntity(dropped);
			frame.playSound(frame.getRemoveItemSound(), 1.0F, 1.0F);
		}
	}

	/** The blocks round {@code at}: water cauldrons slop; doing damage, glass shatters and stone brick cracks. */
	private static void scan(ServerLevel level, BlockPos at, int m, float here, RandomSource random, boolean damage) {
		float glass = GLASS[m] * here, crack = CRACK[m] * here, slop = SLOP * here;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = -SCAN; dy <= SCAN; dy++) {
			for (int dx = -SCAN; dx <= SCAN; dx++) {
				for (int dz = -SCAN; dz <= SCAN; dz++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					BlockState state = level.getBlockState(p);
					if (state.isAir()) {
						continue;
					}
					if (state.is(Blocks.WATER_CAULDRON)) {
						if (random.nextFloat() < slop) {
							LayeredCauldronBlock.lowerFillLevel(state, level, p);
							level.sendParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 12, 0.4, 0.1, 0.4, 0.15);
							level.playSound(null, p, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.4F, 1.2F);
						}
					} else if (!damage) {
						continue;
					} else if (glass > 0.0F && (state.is(ConventionalBlockTags.GLASS_BLOCKS) || state.is(ConventionalBlockTags.GLASS_PANES))
						&& !state.is(Disasters.STORM_PROOF)) {
						if (random.nextFloat() < glass) {
							BlockBudget.destroy(BlockBudget.Of.QUAKE, level, p.immutable(), false);
						}
					} else if (crack > 0.0F && CRACKED.containsKey(state.getBlock()) && random.nextFloat() < crack) {
						BlockBudget.set(BlockBudget.Of.QUAKE, level, p.immutable(), CRACKED.get(state.getBlock()).defaultBlockState());
					}
				}
			}
		}
	}
}
