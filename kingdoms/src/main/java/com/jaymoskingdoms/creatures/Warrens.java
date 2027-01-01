package com.jaymoskingdoms.creatures;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * A digger warren: a chamber under a mound with a couple of diggers in it (one may be a hauler; a stake-whittler, and in
 * some an elder, besides), and round it, hidden in the ground, pits with
 * stakes at the bottom, each lidded by a trap cover ({@link TrapCoverBlock}) dressed as the ground it replaced. A digger
 * waits in a nook dug into the side of each pit ({@link Digger#lurk}) and is on whoever falls in at once; the lid giving
 * brings the rest. A careful walker sneaks; a watchful one sees the lid is out of place. (GTNH patch 6, Andy: "diggers can
 * use these too") The stakes are whittled punji stakes ({@link PunjiBlock}), and a bolt-hole tunnel runs out of the
 * chamber with stakes set along it for whoever follows a digger down it.
 */
public final class Warrens {
	/** Diggers in a warren's chamber (each pit has its own besides), pits round it, how far out the pits ring (blocks), and how deep each is. */
	static final int DIGGERS_LEAST = 1, DIGGERS_MOST = 2, PITS = 7, RING = 6, DEPTH = 3;
	/** The chance the second digger in a chamber is a hauler, and that a warren has an elder (every warren has a stake-whittler). */
	static final float HAULER_CHANCE = 0.5F, ELDER_CHANCE = 0.35F;
	/** How far (blocks) the diggers hear a lid give way. */
	static final double ALARM = 24.0;
	/** The bolt-hole: how far it runs out of the chamber's side (blocks), and where along it stakes are set. */
	static final int TUNNEL = 5;
	/** How far from its middle a warren digs, reads the ground and moves the blocks beside: its furthest pit, the nook in that pit's wall, and a little over. */
	static final int REACH = RING + 2 + 4;
	static final int[] TUNNEL_STAKES = {3, 5};

	private Warrens() {
	}

	/** Digs a warren at {@code middle}'s surface; true if it was dug. */
	static boolean dig(ServerLevel level, BlockPos middle) {
		RandomSource random = level.getRandom();
		BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, middle);
		BlockPos floor = top.below(3);
		if (!level.getFluidState(top).isEmpty() || !level.getBlockState(top.below()).isSolid()) {
			return false;
		}
		// the chamber: 3x3, two high, with the mound above (a mouth to the sky)
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int dy = 0; dy < 2; dy++) {
					level.setBlock(floor.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		for (int y = floor.getY() + 2; y <= top.getY() - 1; y++) {
			level.setBlock(new BlockPos(top.getX(), y, top.getZ()), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		level.setBlock(top.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		BlockPos chest = floor.offset(1, 0, 1);
		level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(chest) instanceof ChestBlockEntity box) {
			box.setItem(random.nextInt(box.getContainerSize()), new ItemStack(Items.IRON_NUGGET, 4 + random.nextInt(9)));
			box.setItem(random.nextInt(box.getContainerSize()), new ItemStack(Items.BONE, 2 + random.nextInt(4)));
			box.setItem(random.nextInt(box.getContainerSize()), new ItemStack(Items.COAL, 3 + random.nextInt(5)));
		}
		int n = DIGGERS_LEAST + random.nextInt(DIGGERS_MOST - DIGGERS_LEAST + 1);
		for (int i = 0; i < n; i++) {
			chamber(level, floor, random, i == 1 && random.nextFloat() < HAULER_CHANCE ? Digger.HAULER : Digger.COMMON);
		}
		if (random.nextFloat() < ELDER_CHANCE) {
			chamber(level, floor, random, Digger.ELDER);
		}
		chamber(level, floor, random, Digger.TRAPPER);
		for (int i = 0; i < PITS; i++) {
			double angle = (i + random.nextDouble() * 0.6) * Math.PI * 2.0 / PITS;
			int r = RING + random.nextInt(3);
			pit(level, top.offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r)));
		}
		boltHole(level, floor, random);
		return true;
	}

	/**
	 * A digger of {@code kind} ({@link Digger#COMMON}, {@link Digger#HAULER}, {@link Digger#ELDER}, {@link Digger#TRAPPER},
	 * {@link Digger#KIT}) at {@code at}, calling {@code home} its home. {@code kept} keeps it from drifting away (a chamber's
	 * keeper) rather than one that comes and goes.
	 */
	public static void digger(ServerLevel level, BlockPos at, BlockPos home, int kind, boolean kept) {
		Digger d = Creatures.DIGGER.create(level, EntitySpawnReason.EVENT);
		if (d != null) {
			d.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			if (kept) {
				d.setPersistenceRequired();
			}
			d.home(home);
			d.setKind(kind);
			level.addFreshEntity(d);
		}
	}

	/** A digger of {@code kind} at home in the chamber on {@code floor}. */
	private static void chamber(ServerLevel level, BlockPos floor, RandomSource random, int kind) {
		Digger d = Creatures.DIGGER.create(level, EntitySpawnReason.EVENT);
		if (d != null) {
			// (down in the chamber, not out on the mound)
			d.snapTo(floor.getX() + 0.5 - random.nextInt(2), floor.getY(), floor.getZ() + 0.5 - random.nextInt(2), random.nextFloat() * 360.0F, 0.0F);
			d.setPersistenceRequired();
			d.home(floor);
			d.setKind(kind);
			level.addFreshEntity(d);
		}
	}

	/** A short tunnel out of one side of the chamber, two high, stakes set along it; dug only where the ground is sound. */
	private static void boltHole(ServerLevel level, BlockPos floor, RandomSource random) {
		Direction way = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		for (int i = 2; i <= TUNNEL; i++) {
			BlockPos at = floor.relative(way, i), roof = at.above(2);
			if (!sound(level, roof) || level.getBlockState(roof).getBlock() instanceof FallingBlock || !sound(level, at.below())) {
				return;
			}
			// nothing kept is dug out, and no water or lava waits beside the way
			for (BlockPos cell : new BlockPos[] {at, at.above()}) {
				if (level.getBlockEntity(cell) != null || !level.getFluidState(cell).isEmpty()) {
					return;
				}
				for (Direction side : Direction.values()) {
					if (!level.getFluidState(cell.relative(side)).isEmpty()) {
						return;
					}
				}
			}
		}
		for (int i = 2; i <= TUNNEL; i++) {
			BlockPos at = floor.relative(way, i);
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		for (int i : TUNNEL_STAKES) {
			level.setBlock(floor.relative(way, i), Creatures.PUNJI.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** A pit at {@code near}'s column: stakes at the bottom, a digger in a nook beside them, a lid like the ground on top. */
	private static void pit(ServerLevel level, BlockPos near) {
		pitAt(level, level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, near).below());
	}

	/**
	 * The same pit with {@code top} as the block its lid takes the place of (the ground at the surface, or the floor of a
	 * shaft's corridor): nothing is dug if that block isn't solid with air over it, or the ground under won't hold stakes.
	 */
	public static void pitAt(ServerLevel level, BlockPos top) {
		if (!level.getBlockState(top).isSolid() || !level.getFluidState(top.above()).isEmpty() || !level.getBlockState(top.above()).isAir()) {
			return;
		}
		for (int d = 0; d < DEPTH; d++) {
			if (!level.getBlockState(top.below(d)).isSolid()) {
				return;
			}
		}
		// the lid is dressed as the ground it takes the place of (or, failing that, the ground beside it): no pit where it can't be
		TrapCoverBlock.Ground look = TrapCoverBlock.Ground.of(level.getBlockState(top));
		BlockState lid = look != null ? Creatures.TRAP_COVER.defaultBlockState().setValue(TrapCoverBlock.LOOK, look) : TrapCoverBlock.matching(level, top);
		if (lid == null) {
			return;
		}
		for (int d = 1; d < DEPTH; d++) {
			level.setBlock(top.below(d), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		// punji stakes where the ground under will hold them, else a pointed stone
		BlockPos stakes = top.below(DEPTH);
		boolean holds = level.getBlockState(stakes.below()).isFaceSturdy(level, stakes.below(), Direction.UP);
		level.setBlock(stakes, holds ? Creatures.PUNJI.defaultBlockState() : Blocks.POINTED_DRIPSTONE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(top, lid, Block.UPDATE_ALL);
		lurker(level, top);
	}

	/**
	 * A nook two high in one wall of the pit under {@code top}, its floor level with the stakes, and a digger waiting in it.
	 * Dug only where the ground is sound: solid all round, and a roof that will not fall in.
	 */
	private static void lurker(ServerLevel level, BlockPos top) {
		for (Direction side : Direction.Plane.HORIZONTAL.shuffledCopy(level.getRandom())) {
			BlockPos nook = top.below(DEPTH).relative(side), roof = nook.above(2);
			if (!sound(level, roof) || level.getBlockState(roof).getBlock() instanceof FallingBlock || !sound(level, nook) || !sound(level, nook.above())
				|| !sound(level, nook.below()) || !sound(level, nook.relative(side)) || !sound(level, nook.above().relative(side))
				|| !sound(level, nook.relative(side.getClockWise())) || !sound(level, nook.relative(side.getCounterClockWise()))
				|| !sound(level, nook.above().relative(side.getClockWise())) || !sound(level, nook.above().relative(side.getCounterClockWise()))) {
				continue;
			}
			level.setBlock(nook, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(nook.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			Digger d = Creatures.DIGGER.create(level, EntitySpawnReason.EVENT);
			if (d != null) {
				d.snapTo(nook.getX() + 0.5, nook.getY(), nook.getZ() + 0.5, side.getOpposite().toYRot(), 0.0F);
				d.setPersistenceRequired();
				d.lurk(nook);
				level.addFreshEntity(d);
			}
			return;
		}
	}

	private static boolean sound(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isSolid() && state.getFluidState().isEmpty() && !state.hasBlockEntity();
	}

	/** A lid gave way under {@code victim}: the diggers about come for them. */
	static void alarm(ServerLevel level, BlockPos at, LivingEntity victim) {
		// (a kit only hides)
		for (Digger d : level.getEntitiesOfClass(Digger.class, new net.minecraft.world.phys.AABB(at).inflate(ALARM), x -> x.isAlive() && x.kind() != Digger.KIT)) {
			d.embolden();
			d.setTarget(victim);
		}
	}
}
