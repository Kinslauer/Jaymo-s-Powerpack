package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Hand querns (Andy's village mill picks m3, m8 and w4, on the suggestion): Kitchen's hand grindstone, a stone with a handle
 * turned round and round.
 * <ul>
 * <li><b>At home</b> (m3): a household grinds a little of the town's spare wheat itself, a routine of its own
 * ({@link Routines.Kind#QUERN}): the wheat carried home from the storehouse in hand, poured in, the handle turned a good while,
 * and the flour carried to the chest by the bed (the storehouse, with none). A home that has no quern gets one the first time:
 * set against a wall near the bed, indoors, clear of the door.</li>
 * <li><b>In camp</b> (m8): a camp has only a quern, by its cook fire ({@link #camp}). At supper what wheat the larder holds is
 * ground there by one of the band and baked on the fire's stones into loaves for the larder ({@link CampSuppers}).</li>
 * </ul>
 */
final class Querns {
	/** A home's quern is looked for (and set down) this near the bed (blocks); a camp's this near its fire. */
	static final int HOME_REACH = 6, CAMP_REACH = 5;
	/** Wheat carried home for a grinding (at most), and the town keeps {@link Millers#WHEAT_KEEP} back. */
	static final int CARRY = 4;
	/** Kitchen's hand grindstone: turns of the handle for a flour. */
	static final int TURNS_EACH = 6;
	/** A camp grinds wheat for a loaf in threes (Kitchen's bread is three flour). */
	static final int LOAF = 3;

	private Querns() {
	}

	/** Kitchen's hand grindstone (null without Kitchen). */
	static @Nullable Block quern() {
		return SteamGoods.block(SteamGoods.KITCHEN, "hand_grindstone");
	}

	// ---- at home ------------------------------------------------------------------------------------------------------------

	/** {@code v}'s home quern: the one near their bed, else one set down there now; null with no home, no room or no Kitchen. */
	static @Nullable BlockPos home(ServerLevel level, Villager v) {
		Block quern = quern();
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (quern == null || home == null || home.dimension() != level.dimension() || !Loaded.made(level, home.pos().offset(-HOME_REACH, 0, -HOME_REACH), home.pos().offset(HOME_REACH, 0, HOME_REACH))) {
			return null;
		}
		BlockPos bed = home.pos();
		BlockPos had = find(level, bed, quern, HOME_REACH);
		return had != null ? had : place(level, bed, quern);
	}

	private static @Nullable BlockPos find(ServerLevel level, BlockPos at, Block block, int reach) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			if (level.getBlockState(p).is(block) && (best == null || p.distSqr(at) < best.distSqr(at))) {
				best = p.immutable();
			}
		}
		return best;
	}

	/** A quern set down indoors near {@code bed}: on a floor, against a wall, two clear above, not by a door. */
	private static @Nullable BlockPos place(ServerLevel level, BlockPos bed, Block quern) {
		BlockPos best = null;
		Direction facing = Direction.NORTH;
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-4, -1, -4), bed.offset(4, 1, 4))) {
			if (best != null && p.distSqr(bed) >= best.distSqr(bed) || p.distSqr(bed) < 2) {
				continue;
			}
			Direction wall = wall(level, p);
			if (wall != null && open(level, p) && !level.canSeeSky(p.above()) && !Placed.any(level, p.below())) {
				best = p.immutable();
				facing = wall.getOpposite();
			}
		}
		if (best == null) {
			return null;
		}
		BlockState state = quern.defaultBlockState();
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		}
		level.setBlock(best, state, Block.UPDATE_ALL);
		level.playSound(null, best, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
		return best;
	}

	/** Air here and above, a full floor below, and no door beside it (a quern mustn't block the way in). */
	private static boolean open(ServerLevel level, BlockPos p) {
		if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()
			|| !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
			return false;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(p.relative(d)).getBlock() instanceof DoorBlock || level.getBlockState(p.relative(d, 2)).getBlock() instanceof DoorBlock) {
				return false;
			}
		}
		return true;
	}

	/** The side of {@code p} a solid wall stands on, or null. */
	private static @Nullable Direction wall(ServerLevel level, BlockPos p) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = p.relative(d);
			if (level.getBlockState(n).isCollisionShapeFullBlock(level, n) && level.getBlockState(n.above()).isCollisionShapeFullBlock(level, n.above())) {
				return d;
			}
		}
		return null;
	}

	/** Wheat for a grinding at home, from the town's spare: empty if there's none to spare. */
	static ItemStack wheat(ServerLevel level, Faction f) {
		if (!Storage.loaded(level, f)) {
			return ItemStack.EMPTY;
		}
		int spare = Storage.count(level, f, Items.WHEAT) - Millers.WHEAT_KEEP;
		return spare > 0 ? Storage.take(level, f, Items.WHEAT, Math.min(CARRY, spare)) : ItemStack.EMPTY;
	}

	/** What's in the quern at {@code at} waiting to be ground. */
	static ItemStack input(ServerLevel level, BlockPos at) {
		return level.getBlockEntity(at) instanceof Container c && c.getContainerSize() > 1 ? c.getItem(0) : ItemStack.EMPTY;
	}

	/** {@code wheat} poured into the quern; what didn't fit goes to the town's stores (or is dropped by them). */
	static void load(ServerLevel level, @Nullable Faction f, Mob who, BlockPos at, ItemStack wheat) {
		if (wheat.isEmpty()) {
			return;
		}
		ItemStack left = wheat;
		if (level.getBlockEntity(at) instanceof net.minecraft.world.WorldlyContainer c && c.canPlaceItemThroughFace(0, wheat, Direction.UP)) {
			ItemStack in = c.getItem(0);
			int moved = Math.min(in.isEmpty() ? wheat.getMaxStackSize() : in.getMaxStackSize() - in.getCount(), wheat.getCount());
			if (moved > 0) {
				c.setItem(0, in.isEmpty() ? wheat.copyWithCount(moved) : in.copyWithCount(in.getCount() + moved));
				c.setChanged();
				left = wheat.copyWithCount(wheat.getCount() - moved);
			}
			level.playSound(null, at, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6F, 0.8F);
		}
		if (!left.isEmpty()) {
			ItemStack rest = f != null ? Storage.put(level, f, left) : left;
			if (!rest.isEmpty()) {
				who.spawnAtLocation(level, rest);
			}
		}
	}

	/** A turn of the handle (Kitchen plays the grinding); true if there was something to grind. */
	static boolean turn(ServerLevel level, Mob who, BlockPos at) {
		BlockEntity be = KitchenMills.at(level, at);
		if (be == null || !KitchenMills.handTurn(be)) {
			return false;
		}
		who.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		who.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5);
		return true;
	}

	/** The flour ground in the quern, taken out. */
	static ItemStack takeFlour(ServerLevel level, BlockPos at) {
		if (!(level.getBlockEntity(at) instanceof Container c) || c.getContainerSize() < 2 || c.getItem(1).isEmpty()) {
			return ItemStack.EMPTY;
		}
		ItemStack out = c.removeItem(1, c.getItem(1).getCount());
		c.setChanged();
		return out;
	}

	// ---- in camp ------------------------------------------------------------------------------------------------------------

	/** (m8) The quern by a camp's fire, set on the ground beside it if there's none. Null with no room or no Kitchen. */
	static @Nullable BlockPos camp(ServerLevel level, BlockPos fire) {
		Block quern = quern();
		if (quern == null) {
			return null;
		}
		BlockPos had = find(level, fire, quern, CAMP_REACH);
		if (had != null) {
			return had;
		}
		for (int r = 2; r <= 3; r++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				for (int dy = 1; dy >= -1; dy--) {
					BlockPos p = fire.relative(d, r).relative(d.getClockWise()).above(dy);
					if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
						&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && !Placed.any(level, p.below())) {
						BlockState state = quern.defaultBlockState();
						if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
							state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, d.getOpposite());
						}
						level.setBlock(p, state, Block.UPDATE_ALL);
						return p.immutable();
					}
				}
			}
		}
		return null;
	}

	/**
	 * (m8) At supper, the camp larder's wheat ground at {@code quern} and baked on the fire into loaves (a loaf for every
	 * {@link #LOAF}), put back in the larder. How many loaves.
	 */
	static int campBake(ServerLevel level, BlockPos fire) {
		int wheat = CampLarder.count(level, fire, s -> s.is(Items.WHEAT));
		int loaves = Math.min(wheat / LOAF, 4);
		for (int i = 0; i < loaves * LOAF; i++) {
			CampLarder.take(level, fire, s -> s.is(Items.WHEAT));
		}
		if (loaves > 0) {
			CampLarder.put(level, fire, new ItemStack(Items.BREAD, loaves));
		}
		return loaves;
	}
}
