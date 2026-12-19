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
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockRotProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.ProcessorRule;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleProcessor;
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
	/** The most the ground may rise or fall across a homestead; across each of a city's buildings. */
	static final int MAX_SLOPE = 8, CITY_SLOPE = 20;
	/** A city's buildings stand within this of its middle (blocks): the game finds a structure's pieces only so far out. */
	static final int CITY_REACH = 124;
	/** A mill's stream: a river this near (blocks) the mill's middle, looked for on two rings. */
	static final int STREAM_NEAR = 24, STREAM_FAR = 48;
	/** A coast's sea or shore: this near (blocks) a coastal site's middle, looked for on two rings. */
	static final int COAST_NEAR = 96, COAST_FAR = 176;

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
			Identifier.CODEC.listOf().optionalFieldOf("templates", List.of()).forGetter(s -> s.templates),
			Codec.INT.listOf().optionalFieldOf("ground", List.of()).forGetter(s -> s.ground),
			Codec.BOOL.optionalFieldOf("river", false).forGetter(s -> s.river),
			Codec.BOOL.optionalFieldOf("wet", false).forGetter(s -> s.wet),
			Part.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(s -> s.parts),
			Codec.FLOAT.optionalFieldOf("integrity", 1.0F).forGetter(s -> s.integrity),
			Codec.BOOL.optionalFieldOf("coast", false).forGetter(s -> s.coast),
			Codec.BOOL.optionalFieldOf("underfill", false).forGetter(s -> s.underfill),
			Codec.BOOL.optionalFieldOf("together", false).forGetter(s -> s.together)
		).apply(i, Site::new));

		/** The templates one is drawn from; how high the ground stands in each (its own y). */
		final List<Identifier> templates;
		final List<Integer> ground;
		/** Wants a stream close by; may stand in shallow water (a swamp's: {@link HauntedManors}). */
		final boolean river, wet;

		/** In place of templates: every building of a city, each at its offset, all turned together ({@link JungleCities}); the first is its heart. */
		final List<Part> parts;
		/** Below 1: a ruin, each block standing with this chance, and its stone mossed and cracked. */
		final float integrity;
		/** Wants the sea or a shore close by ({@link HighCitadels}); its land's own ground is cut to a skin, filled under as it's placed (a hill). */
		final boolean coast, underfill;
		/** Its parts are one build cut in pieces ({@link CrownCastles}: a castle and its town): all stand on the heart's floor, side by side as cut. */
		final boolean together;

		public Site(StructureSettings settings, List<Identifier> templates, List<Integer> ground, boolean river, boolean wet, List<Part> parts,
			float integrity, boolean coast, boolean underfill, boolean together) {
			super(settings);
			this.templates = List.copyOf(templates);
			this.ground = List.copyOf(ground);
			this.river = river;
			this.wet = wet;
			this.parts = List.copyOf(parts);
			this.integrity = integrity;
			this.coast = coast;
			this.underfill = underfill;
			this.together = together;
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			if (!this.parts.isEmpty()) {
				return this.city(context);
			}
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
			BoundingBox foot = template.getBoundingBox(settings(rotation, size, 1.0F), corner);
			int floor = level(context, foot, this.wet, this.underfill ? CITY_SLOPE : MAX_SLOPE);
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
			if (this.coast && !ring(context, mx, y, mz, COAST_NEAR, COAST_FAR, BiomeTags.IS_OCEAN, BiomeTags.IS_BEACH)) {
				return Optional.empty();
			}
			BlockPos origin = corner.atY(floor - 1 - ground);
			StructurePiecesBuilder pieces = new StructurePiecesBuilder();
			pieces.addPiece(new Piece(manager, id, origin, rotation, this.integrity, this.underfill));
			return Optional.of(new GenerationStub(new BlockPos(mx, floor, mz), com.mojang.datafixers.util.Either.right(pieces)));
		}

		/**
		 * Every part of a city at its offset from the chunk's middle, all turned the same way; each on its own ground (level
		 * and dry enough under each, or nothing: the beard cuts and fills the rest). Parts reach at most {@link #CITY_REACH}
		 * from the middle, so every chunk they cover still finds the city.
		 */
		private Optional<GenerationStub> city(GenerationContext context) {
			RandomSource random = context.random();
			Rotation rotation = Rotation.getRandom(random);
			StructureTemplateManager manager = context.structureTemplateManager();
			ChunkPos chunk = context.chunkPos();
			int mx = chunk.getMiddleBlockX(), mz = chunk.getMiddleBlockZ();
			int y = context.chunkGenerator().getFirstOccupiedHeight(mx, mz, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			Holder<Biome> here = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(mx), QuartPos.fromBlock(y), QuartPos.fromBlock(mz));
			if (here.is(BiomeTags.IS_RIVER) || here.is(BiomeTags.IS_OCEAN) || here.is(BiomeTags.IS_BEACH)) {
				return Optional.empty();
			}
			if (this.coast && !ring(context, mx, y, mz, COAST_NEAR, COAST_FAR, BiomeTags.IS_OCEAN, BiomeTags.IS_BEACH)) {
				return Optional.empty();
			}
			List<Part> all = this.parts;
			StructurePiecesBuilder pieces = new StructurePiecesBuilder();
			int middleFloor = y;
			// (one build cut in pieces: every piece on one floor, the ground under the whole of it level enough)
			int shared = Integer.MIN_VALUE;
			if (this.together) {
				BoundingBox whole = null;
				for (Part part : all) {
					StructureTemplate template = manager.get(part.template()).orElse(null);
					if (template == null) {
						return Optional.empty();
					}
					Vec3i size = template.getSize();
					BlockPos off = new BlockPos(part.dx(), 0, part.dz()).rotate(rotation);
					BoundingBox foot = template.getBoundingBox(settings(rotation, size, 1.0F),
						new BlockPos(mx + off.getX() - size.getX() / 2, 0, mz + off.getZ() - size.getZ() / 2));
					whole = whole == null ? foot : BoundingBox.encapsulatingBoxes(List.of(whole, foot)).orElse(whole);
				}
				shared = level(context, whole, this.wet, this.underfill ? CITY_SLOPE : MAX_SLOPE);
				if (shared == Integer.MIN_VALUE) {
					return Optional.empty();
				}
			}
			for (Part part : all) {
				StructureTemplate template = manager.get(part.template()).orElse(null);
				if (template == null) {
					return Optional.empty();
				}
				Vec3i size = template.getSize();
				BlockPos off = new BlockPos(part.dx(), 0, part.dz()).rotate(rotation);
				int cx = mx + off.getX(), cz = mz + off.getZ();
				BlockPos corner = new BlockPos(cx - size.getX() / 2, 0, cz - size.getZ() / 2);
				BoundingBox foot = template.getBoundingBox(settings(rotation, size, 1.0F), corner);
				if (Math.abs(foot.minX() - mx) > CITY_REACH || Math.abs(foot.maxX() - mx) > CITY_REACH || Math.abs(foot.minZ() - mz) > CITY_REACH
					|| Math.abs(foot.maxZ() - mz) > CITY_REACH) {
					return Optional.empty();
				}
				int floor = this.together ? shared : level(context, foot, this.wet, CITY_SLOPE);
				if (floor == Integer.MIN_VALUE) {
					return Optional.empty();
				}
				if (part == all.getFirst()) {
					middleFloor = floor;
				}
				pieces.addPiece(new Piece(manager, part.template(), corner.atY(floor - 1 - part.ground()), rotation, this.integrity, this.underfill));
			}
			return Optional.of(new GenerationStub(new BlockPos(mx, middleFloor, mz), com.mojang.datafixers.util.Either.right(pieces)));
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	/** One more building of a site: its template, how high the ground stands in it, its middle's offset from the site's. */
	record Part(Identifier template, int ground, int dx, int dz) {
		static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("template").forGetter(Part::template),
			Codec.INT.fieldOf("ground").forGetter(Part::ground),
			Codec.INT.fieldOf("dx").forGetter(Part::dx),
			Codec.INT.fieldOf("dz").forGetter(Part::dz)).apply(i, Part::new));
	}

	private static int level(Structure.GenerationContext context, BoundingBox foot, boolean wet) {
		return level(context, foot, wet, MAX_SLOPE);
	}

	/** The ground's middle height (first free block) under {@code foot}, if within {@code slope} of level and dry (or {@code wet}); else MIN_VALUE. */
	private static int level(Structure.GenerationContext context, BoundingBox foot, boolean wet, int slope) {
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
		if (heights.isEmpty() || heights.getLast() - heights.getFirst() > slope) {
			return Integer.MIN_VALUE;
		}
		return heights.get(heights.size() / 2);
	}

	/** Whether a river runs within {@link #STREAM_FAR} of the mill's middle (eight points on each of two rings). */
	private static boolean stream(Structure.GenerationContext context, int mx, int y, int mz) {
		return ring(context, mx, y, mz, STREAM_NEAR, STREAM_FAR, BiomeTags.IS_RIVER, BiomeTags.IS_RIVER);
	}

	/** Whether land of either tag lies on one of two rings ({@code near}, {@code far} blocks) round the middle, eight points each. */
	private static boolean ring(Structure.GenerationContext context, int mx, int y, int mz, int near, int far, TagKey<Biome> one, TagKey<Biome> other) {
		for (int r : new int[] {near, far}) {
			for (int k = 0; k < 8; k++) {
				double a = Math.PI / 4.0 * k;
				int x = mx + (int)Math.round(Math.cos(a) * r), z = mz + (int)Math.round(Math.sin(a) * r);
				Holder<Biome> b = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
				if (b.is(one) || b.is(other)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Turned about the template's middle, so the homestead stays on its chunk whichever way it faces. */
	private static StructurePlaceSettings settings(Rotation rotation, Vec3i size, float integrity) {
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setMirror(Mirror.NONE)
			.setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2))
			.addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
			.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
			.setFinalizeEntities(true);
		if (integrity < 1.0F) {
			// (a ruin: some of every stone mossed or cracked, and blocks fallen here and there)
			settings.addProcessor(new RuleProcessor(List.of(
				new ProcessorRule(new RandomBlockMatchTest(Blocks.STONE_BRICKS, 0.3F), AlwaysTrueTest.INSTANCE, Blocks.MOSSY_STONE_BRICKS.defaultBlockState()),
				new ProcessorRule(new RandomBlockMatchTest(Blocks.STONE_BRICKS, 0.2F), AlwaysTrueTest.INSTANCE, Blocks.CRACKED_STONE_BRICKS.defaultBlockState()),
				new ProcessorRule(new RandomBlockMatchTest(Blocks.COBBLESTONE, 0.4F), AlwaysTrueTest.INSTANCE, Blocks.MOSSY_COBBLESTONE.defaultBlockState()),
				new ProcessorRule(new RandomBlockMatchTest(Blocks.MUD_BRICKS, 0.3F), AlwaysTrueTest.INSTANCE, Blocks.PACKED_MUD.defaultBlockState()),
				new ProcessorRule(new RandomBlockMatchTest(Blocks.SMOOTH_SANDSTONE, 0.3F), AlwaysTrueTest.INSTANCE, Blocks.SANDSTONE.defaultBlockState()))));
			settings.addProcessor(new BlockRotProcessor(integrity));
		}
		return settings;
	}

	/** The homestead itself: its template as cut (its household and animals are the template's own entities). */
	public static final class Piece extends TemplateStructurePiece {
		private final float integrity;
		/** The template's ground is a skin: every column is filled with stone from the box's floor up to it. */
		private final boolean underfill;

		Piece(StructureTemplateManager manager, Identifier id, BlockPos origin, Rotation rotation, float integrity, boolean underfill) {
			super(PIECE, 0, manager, id, id.toString(), settings(rotation, manager.getOrCreate(id).getSize(), integrity), origin);
			this.integrity = integrity;
			this.underfill = underfill;
		}

		Piece(StructureTemplateManager manager, CompoundTag tag) {
			super(PIECE, tag, manager, id -> settings(Rotation.values()[Math.floorMod(tag.getIntOr("rotation", 0), Rotation.values().length)],
				manager.getOrCreate(id).getSize(), tag.getFloatOr("integrity", 1.0F)));
			this.integrity = tag.getFloatOr("integrity", 1.0F);
			this.underfill = tag.getBooleanOr("underfill", false);
		}

		/** The template it was cut from ({@code ns:path}). */
		String id() {
			return this.templateName;
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			super.addAdditionalSaveData(context, tag);
			tag.putInt("rotation", this.placeSettings.getRotation().ordinal());
			tag.putFloat("integrity", this.integrity);
			tag.putBoolean("underfill", this.underfill);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			super.postProcess(level, structures, generator, random, chunkBox, chunk, reference);
			if (!this.underfill) {
				return;
			}
			// (the beard cleared the box: each column's open air from its floor up to the template's skin is filled, so a hill stands solid)
			BoundingBox box = this.getBoundingBox();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			BlockState stone = Blocks.STONE.defaultBlockState();
			for (int x = Math.max(box.minX(), chunkBox.minX()); x <= Math.min(box.maxX(), chunkBox.maxX()); x++) {
				for (int z = Math.max(box.minZ(), chunkBox.minZ()); z <= Math.min(box.maxZ(), chunkBox.maxZ()); z++) {
					int skin = Integer.MIN_VALUE;
					for (int y = box.minY(); y <= box.maxY(); y++) {
						BlockState here = level.getBlockState(at.set(x, y, z));
						if (!here.isAir() && here.getFluidState().isEmpty() && !here.canBeReplaced()) {
							skin = y;
							break;
						}
					}
					for (int y = box.minY(); y < skin; y++) {
						level.setBlock(at.set(x, y, z), stone, Block.UPDATE_CLIENTS);
					}
				}
			}
		}

		@Override
		protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox chunkBox) {
		}
	}
}
