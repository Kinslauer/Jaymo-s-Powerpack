package com.jaymoskingdoms;

import com.jaymoskingdoms.creatures.PeakHarpies;
import com.jaymoskingdoms.mixin.SinglePoolElementAccessor;
import com.jaymoskingdoms.mixin.StructureTemplateAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Herders under the harpies' peaks roof their pens (Mythos track k3; Andy, 2026-12-09: "built with roofs"). A village
 * that generates near the peak harpies' haunts ({@link PeakHarpies#HAUNTS}, within {@link #NEAR} blocks of the pen) gets
 * a roof over every animal pen: a slab roof {@link #CLEAR} blocks over the pen's fence line, the size of the pen, on
 * posts of the pen's own fence at its corners and every {@link #POST_EVERY} blocks along its sides. The slabs are the
 * fence's own wood (spruce for a stone or nether fence). Only air is built into, so nothing of the village is broken.
 * <p>
 * A pen is a jigsaw piece of a village whose template's name says so ({@link #PEN}: vanilla's {@code *_animal_pen_*},
 * and any mod's {@code pen}, {@code corral} or {@code paddock}). Its fence line is read from the piece's template, not
 * from the world, so every chunk the pen crosses builds the same roof and the part in its own chunk only, whichever
 * order the chunks are made in. Run from {@code StructureStartMixin} after a chunk's pieces are placed.
 */
public final class PenRoofs {
	/** A pen is this near the harpies' heights (blocks) when one of the biomes sampled round it is theirs. */
	static final int NEAR = 128, NEAR_STEP = 64, NEAR_POINTS = 8;
	/** The roof's height over the fences' footing (the animals stand in the two blocks under it, a man under it too). */
	static final int CLEAR = 3;
	/** Posts along a side, this many blocks apart. */
	static final int POST_EVERY = 4;
	static final Pattern PEN = Pattern.compile("(animal_pen|(^|[/_])pens?($|[_\\d])|corral|paddock)");

	private PenRoofs() {
	}

	public static void build(WorldGenLevel level, Structure structure, List<StructurePiece> pieces, BoundingBox chunk) {
		if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES || level.getServer() == null) {
			return;
		}
		Holder<Structure> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(structure);
		if (!Seats.village(holder) && !holder.unwrapKey().map(k -> k.identifier().getPath().contains("village")).orElse(false)) {
			return;
		}
		for (StructurePiece piece : pieces) {
			if (!piece.getBoundingBox().intersects(chunk) || !(piece instanceof PoolElementStructurePiece pool)
				|| !(pool.getElement() instanceof SinglePoolElement element)) {
				continue;
			}
			Identifier id = ((SinglePoolElementAccessor) element).jaymoskingdoms$template().left().orElse(null);
			if (id == null || !PEN.matcher(id.getPath()).find()) {
				continue;
			}
			BlockPos middle = piece.getBoundingBox().getCenter();
			if (!nearHaunts(level.getLevel(), middle)) {
				continue;
			}
			StructureTemplate template = level.getServer().getStructureTemplateManager().get(id).orElse(null);
			if (template != null) {
				roof(level, pool, template, chunk);
			}
		}
	}

	/** One of the biomes at and round {@code at} is the harpies'. */
	static boolean nearHaunts(ServerLevel level, BlockPos at) {
		int qy = QuartPos.fromBlock(at.getY());
		if (level.getUncachedNoiseBiome(QuartPos.fromBlock(at.getX()), qy, QuartPos.fromBlock(at.getZ())).is(PeakHarpies.HAUNTS)) {
			return true;
		}
		for (int r = NEAR_STEP; r <= NEAR; r += NEAR_STEP) {
			for (int i = 0; i < NEAR_POINTS; i++) {
				double angle = Math.PI * 2.0 * i / NEAR_POINTS;
				int x = at.getX() + (int) Math.round(Math.cos(angle) * r), z = at.getZ() + (int) Math.round(Math.sin(angle) * r);
				if (level.getUncachedNoiseBiome(QuartPos.fromBlock(x), qy, QuartPos.fromBlock(z)).is(PeakHarpies.HAUNTS)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Roofs the pen, building only the part in {@code chunk}. */
	private static void roof(WorldGenLevel level, PoolElementStructurePiece piece, StructureTemplate template, BoundingBox chunk) {
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(piece.getRotation());
		BlockPos origin = piece.getPosition();
		List<BlockPos> fences = new ArrayList<>();
		BlockState fence = null;
		for (StructureTemplate.Palette palette : ((StructureTemplateAccessor) template).jaymoskingdoms$palettes()) {
			for (StructureTemplate.StructureBlockInfo info : palette.blocks()) {
				if (info.state().getBlock() instanceof FenceBlock) {
					fences.add(StructureTemplate.calculateRelativePosition(settings, info.pos()).offset(origin));
					if (fence == null) {
						fence = info.state().getBlock().defaultBlockState();
					}
				}
			}
			break;
		}
		if (fences.size() < 4 || fence == null) {
			return;
		}
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, footing = Integer.MAX_VALUE;
		for (BlockPos p : fences) {
			minX = Math.min(minX, p.getX());
			maxX = Math.max(maxX, p.getX());
			minZ = Math.min(minZ, p.getZ());
			maxZ = Math.max(maxZ, p.getZ());
			footing = Math.min(footing, p.getY());
		}
		if (maxX - minX < 2 || maxZ - minZ < 2) {
			return;
		}
		int roofY = footing + CLEAR;
		BlockState slab = slabFor(fence);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		// posts: the pen's own fences at the corners and along the sides, carried up to the roof
		for (BlockPos p : fences) {
			boolean onSide = p.getX() == minX || p.getX() == maxX || p.getZ() == minZ || p.getZ() == maxZ;
			boolean post = (p.getX() == minX || p.getX() == maxX) && (p.getZ() == minZ || p.getZ() == maxZ)
				|| onSide && ((p.getX() - minX) % POST_EVERY == 0 && (p.getZ() == minZ || p.getZ() == maxZ)
				|| (p.getZ() - minZ) % POST_EVERY == 0 && (p.getX() == minX || p.getX() == maxX));
			if (!post || !chunk.isInside(p)) {
				continue;
			}
			for (int y = p.getY() + 1; y < roofY; y++) {
				at.set(p.getX(), y, p.getZ());
				if (level.getBlockState(at).isAir()) {
					level.setBlock(at, fence, Block.UPDATE_CLIENTS);
				}
			}
		}
		for (int x = Math.max(minX, chunk.minX()); x <= Math.min(maxX, chunk.maxX()); x++) {
			for (int z = Math.max(minZ, chunk.minZ()); z <= Math.min(maxZ, chunk.maxZ()); z++) {
				at.set(x, roofY, z);
				if (level.getBlockState(at).isAir()) {
					level.setBlock(at, slab, Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** The slab of the fence's wood ("oak_fence" gives "oak_slab"), else spruce. */
	static BlockState slabFor(BlockState fence) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(fence.getBlock());
		if (fence.is(BlockTags.WOODEN_FENCES) && id.getPath().endsWith("_fence")) {
			Identifier slab = Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace("_fence", "_slab"));
			@Nullable Block block = BuiltInRegistries.BLOCK.getOptional(slab).orElse(null);
			if (block != null) {
				return block.defaultBlockState();
			}
		}
		return Blocks.SPRUCE_SLAB.defaultBlockState();
	}
}
