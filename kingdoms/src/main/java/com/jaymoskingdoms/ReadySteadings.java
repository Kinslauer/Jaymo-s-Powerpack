package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Ready-made homesteads cut whole from PaleoTech's maps (Andy's grand castle picks w3 to w5, 2026-12-19; credits and
 * changes in {@code PALEOTECH-HOMESTEADS-CREDITS.md}): the ranch out of Rustic Farm in badlands and savanna, the windmill
 * on its hill out of Blooming Breeze in meadows and flower fields, and the mill out of Mountain Mill in the mountains'
 * spruce woods, by a stream. Each comes with its household (its villagers stand in the template, by their beds) and
 * the ranch with its horses and camels; the {@code homesteads_by_towns} tag gives them a town to trade with within a
 * day's ride (the roads run there: {@link PlacementReasons}) and makes them {@link Steadings}, so they live a
 * farmstead's day and go to market ({@link SteadingTrips}). A mill's miller grinds for the towns
 * ({@link #grind}): they bring the nearest town's spare wheat home from market, and take it back as flour.
 * <p>One structure type for the lot ({@code jaymoskingdoms:ready_steading}): the json names its templates (one is
 * drawn), how high its ground stands in them ({@code ground}), and whether it wants a stream close by ({@code river}).
 * The site is the middle of a chunk, on ground level and dry enough for it ({@link #MAX_SLOPE}); the beard levels the
 * rest.
 */
final class ReadySteadings {
	static final Identifier ID = JaymosKingdoms.id("ready_steading");
	/** The most the ground may rise or fall across a homestead. */
	static final int MAX_SLOPE = 8;
	/** A mill's stream: a river this near (blocks) the mill's middle, looked for on two rings. */
	static final int STREAM_NEAR = 24, STREAM_FAR = 48;

	public static StructureType<Site> TYPE;
	public static StructurePieceType PIECE;

	private ReadySteadings() {
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, () -> Site.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("ready_steading_piece"),
			(StructurePieceType.StructureTemplateType) Piece::new);
	}

	// ---- the miller's grinding --------------------------------------------------------------------------------------

	/**
	 * A ready-made mill's miller ({@link Millers#is}) grinds the grain the household brought home before taking the flour
	 * to market, where the town pays for it as for any goods (that's the miller's living): every wheat in {@code home}'s
	 * chests becomes flour. What the chests can't hold goes in the miller's pockets.
	 */
	static void grind(ServerLevel level, Faction home, Villager miller, Item flour) {
		ItemStack wheat = Storage.take(level, home, Items.WHEAT, Integer.MAX_VALUE);
		if (wheat.isEmpty()) {
			return;
		}
		int made = wheat.getCount();
		while (made > 0) {
			int n = Math.min(made, flour.getDefaultMaxStackSize());
			ItemStack left = Storage.put(level, home, new ItemStack(flour, n));
			if (!left.isEmpty()) {
				NpcPockets.give(level, miller, left);
			}
			made -= n;
		}
	}

	/** Whether {@code v} is a ready-made mill's miller, and the flour they grind (null: Kitchen isn't there, no flour). */
	static @Nullable Item millersFlour(Villager v) {
		return Millers.is(v) ? KitchenCompat.item("flour") : null;
	}

	// ---- the structure ----------------------------------------------------------------------------------------------

	public static final class Site extends Structure {
		public static final MapCodec<Site> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			Identifier.CODEC.listOf().fieldOf("templates").forGetter(s -> s.templates),
			Codec.INT.listOf().fieldOf("ground").forGetter(s -> s.ground),
			Codec.BOOL.optionalFieldOf("river", false).forGetter(s -> s.river),
			Codec.BOOL.optionalFieldOf("wet", false).forGetter(s -> s.wet)
		).apply(i, Site::new));

		/** The templates one is drawn from; how high the ground stands in each (its own y). */
		final List<Identifier> templates;
		final List<Integer> ground;
		/** Wants a stream close by; may stand in shallow water (a swamp's: {@link HauntedManors}). */
		final boolean river, wet;

		public Site(StructureSettings settings, List<Identifier> templates, List<Integer> ground, boolean river, boolean wet) {
			super(settings);
			this.templates = List.copyOf(templates);
			this.ground = List.copyOf(ground);
			this.river = river;
			this.wet = wet;
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			if (this.templates.isEmpty()) {
				return Optional.empty();
			}
			RandomSource random = context.random();
			int which = random.nextInt(this.templates.size());
			Identifier id = this.templates.get(which);
			int ground = which < this.ground.size() ? this.ground.get(which) : 0;
			Rotation rotation = Rotation.getRandom(random);
			StructureTemplateManager manager = context.structureTemplateManager();
			StructureTemplate template = manager.get(id).orElse(null);
			if (template == null) {
				return Optional.empty();
			}
			Vec3i size = template.getSize();
			ChunkPos chunk = context.chunkPos();
			int mx = chunk.getMiddleBlockX(), mz = chunk.getMiddleBlockZ();
			BlockPos corner = new BlockPos(mx - size.getX() / 2, 0, mz - size.getZ() / 2);
			BoundingBox foot = template.getBoundingBox(settings(rotation, size), corner);
			int floor = level(context, foot, this.wet);
			if (floor == Integer.MIN_VALUE) {
				return Optional.empty();
			}
			int y = context.chunkGenerator().getFirstOccupiedHeight(mx, mz, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			Holder<Biome> here = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(mx), QuartPos.fromBlock(y), QuartPos.fromBlock(mz));
			if (here.is(BiomeTags.IS_RIVER) || here.is(BiomeTags.IS_OCEAN) || here.is(BiomeTags.IS_BEACH)) {
				return Optional.empty();
			}
			if (this.river && !stream(context, mx, y, mz)) {
				return Optional.empty();
			}
			BlockPos origin = corner.atY(floor - 1 - ground);
			StructurePiecesBuilder pieces = new StructurePiecesBuilder();
			pieces.addPiece(new Piece(manager, id, origin, rotation));
			return Optional.of(new GenerationStub(new BlockPos(mx, floor, mz), com.mojang.datafixers.util.Either.right(pieces)));
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	/** The ground's middle height (first free block) under {@code foot}, if level enough and dry (or {@code wet}); else MIN_VALUE. */
	private static int level(Structure.GenerationContext context, BoundingBox foot, boolean wet) {
		ChunkGenerator generator = context.chunkGenerator();
		List<Integer> heights = new ArrayList<>();
		int step = Math.max(6, Math.max(foot.getXSpan(), foot.getZSpan()) / 6);
		for (int x = foot.minX(); x <= foot.maxX(); x += step) {
			for (int z = foot.minZ(); z <= foot.maxZ(); z += step) {
				int h = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
				if (!wet && !generator.getBaseColumn(x, z, context.heightAccessor(), context.randomState()).getBlock(h - 1).getFluidState().isEmpty()) {
					return Integer.MIN_VALUE;
				}
				heights.add(h);
			}
		}
		heights.sort(Integer::compare);
		if (heights.isEmpty() || heights.getLast() - heights.getFirst() > MAX_SLOPE) {
			return Integer.MIN_VALUE;
		}
		return heights.get(heights.size() / 2);
	}

	/** Whether a river runs within {@link #STREAM_FAR} of the mill's middle (eight points on each of two rings). */
	private static boolean stream(Structure.GenerationContext context, int mx, int y, int mz) {
		for (int r : new int[] {STREAM_NEAR, STREAM_FAR}) {
			for (int k = 0; k < 8; k++) {
				double a = Math.PI / 4.0 * k;
				int x = mx + (int)Math.round(Math.cos(a) * r), z = mz + (int)Math.round(Math.sin(a) * r);
				if (context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)).is(BiomeTags.IS_RIVER)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Turned about the template's middle, so the homestead stays on its chunk whichever way it faces. */
	private static StructurePlaceSettings settings(Rotation rotation, Vec3i size) {
		return new StructurePlaceSettings().setRotation(rotation).setMirror(Mirror.NONE)
			.setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2))
			.addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
			.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
			.setFinalizeEntities(true);
	}

	/** The homestead itself: its template as cut (its household and animals are the template's own entities). */
	public static final class Piece extends TemplateStructurePiece {
		Piece(StructureTemplateManager manager, Identifier id, BlockPos origin, Rotation rotation) {
			super(PIECE, 0, manager, id, id.toString(), settings(rotation, manager.getOrCreate(id).getSize()), origin);
		}

		Piece(StructureTemplateManager manager, CompoundTag tag) {
			super(PIECE, tag, manager, id -> settings(Rotation.values()[Math.floorMod(tag.getIntOr("rotation", 0), Rotation.values().length)],
				manager.getOrCreate(id).getSize()));
		}

		/** The template it was cut from ({@code ns:path}). */
		String id() {
			return this.templateName;
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			super.addAdditionalSaveData(context, tag);
			tag.putInt("rotation", this.placeSettings.getRotation().ordinal());
		}

		@Override
		protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox chunkBox) {
		}
	}
}
