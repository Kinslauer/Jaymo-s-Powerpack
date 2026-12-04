package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Staged scenes (Andy's pick B6, after Fable's and Crimson Desert's stories told by what's left lying about; his answer:
 * abandoned houses, ruined villages, camps and roadsides, about 20 kinds, placed by world generation). Twenty small scenes,
 * all built in code, each telling one story without a word: two of the gone-before ({@link Remains}) at a door barred
 * from outside, a wedding feast left to rot, a duel's two dead ten paces apart, a cart turned over on the road. Each holds a
 * crumb ({@link #KIND}, a scrap of paper written for it the first time anyone opens its chest, {@link #opened}) that says a
 * little more and goes in the journal's Secrets page; about half hold an echo too, for a soul fire lantern
 * ({@link Echoes}).
 * <ul>
 * <li><b>Camps and houses</b> are placed as the land is made ({@link Placer}: rare, on flat dry ground, never where any
 * structure stands).</li>
 * <li><b>Roadside scenes</b> are placed beside a King's Road as it's paved ({@link #roadside}, from {@link Roads}), since
 * the roads are laid after the land is.</li>
 * </ul>
 */
public final class StagedScenes {
	/** The scrap kind of a scene's crumb. */
	static final String KIND = "staged";
	/** On a scene's container once its crumb is written: which scene (for the echo). Saved. */
	static final AttachmentType<String> SCENE = AttachmentRegistry.create(JaymosKingdoms.id("staged_scene"),
		builder -> builder.persistent(Codec.STRING));
	/** A roadside scene beside a paved road chunk: one in this many; it stands this far off the road's middle. */
	static final int ROADSIDE_ODDS = 8, ROADSIDE_OFF = 7;
	/** How far an echo's container is looked for from someone holding a lantern (blocks). */
	static final double ECHO_NEAR = 12.0;
	/** Names a scene's papers are signed with. */
	static final String[] NAMES = {"Aldo", "Bess", "Cora", "Dunstan", "Edda", "Fenn", "Gwen", "Hale", "Ida", "Jory", "Kell", "Lise", "Mabry",
		"Nell", "Orrin", "Pell", "Rosa", "Silas", "Tamsin", "Wat"};

	/** Where a scene stands: beside a road, in a wild camp, or a house left empty. */
	enum Where {
		ROAD, CAMP, HOUSE
	}

	/** The twenty scenes: where each stands, whether it holds an echo, how it's built. */
	enum Scene {
		BROKEN_CART(Where.ROAD, true, StagedScenes::brokenCart),
		ROADSIDE_GRAVE(Where.ROAD, true, StagedScenes::roadsideGrave),
		WAYSIDE_SHRINE(Where.ROAD, false, StagedScenes::waysideShrine),
		TOLL_BARRICADE(Where.ROAD, false, StagedScenes::tollBarricade),
		PILGRIM_REST(Where.ROAD, false, StagedScenes::pilgrimRest),
		LAST_SUPPER(Where.CAMP, true, StagedScenes::lastSupper),
		DESERTER_CAMP(Where.CAMP, false, StagedScenes::deserterCamp),
		HUNTER_LEAN_TO(Where.CAMP, false, StagedScenes::hunterLeanTo),
		LOVERS_TRYST(Where.CAMP, true, StagedScenes::loversTryst),
		BANDIT_CACHE(Where.CAMP, false, StagedScenes::banditCache),
		DUEL_GROUND(Where.CAMP, true, StagedScenes::duelGround),
		WITCH_RING(Where.CAMP, false, StagedScenes::witchRing),
		BARRED_DOOR(Where.HOUSE, true, StagedScenes::barredDoor),
		WEDDING_FEAST(Where.HOUSE, true, StagedScenes::weddingFeast),
		PLAGUE_HOUSE(Where.HOUSE, false, StagedScenes::plagueHouse),
		CELLAR_HIDEOUT(Where.HOUSE, true, StagedScenes::cellarHideout),
		BURNT_HOUSE(Where.HOUSE, true, StagedScenes::burntHouse),
		MISER_HOUSE(Where.HOUSE, false, StagedScenes::miserHouse),
		SCHOLAR_HOUSE(Where.HOUSE, false, StagedScenes::scholarHouse),
		WATCH_HUT(Where.HOUSE, true, StagedScenes::watchHut);

		final Where where;
		final boolean echo;
		final Consumer<B> build;

		Scene(Where where, boolean echo, Consumer<B> build) {
			this.where = where;
			this.echo = echo;
			this.build = build;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		ResourceKey<LootTable> loot() {
			return ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("staged/" + key()));
		}

		static @Nullable Scene of(String key) {
			for (Scene s : values()) {
				if (s.key().equals(key)) {
					return s;
				}
			}
			return null;
		}

		static List<Scene> at(Where where) {
			List<Scene> out = new ArrayList<>();
			for (Scene s : values()) {
				if (s.where == where) {
					out.add(s);
				}
			}
			return out;
		}
	}

	private StagedScenes() {
	}

	static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("staged_scene"), Placer.CODEC);
		Predicate<BiomeSelectionContext> land = BiomeSelectors.foundInOverworld().and(BiomeSelectors.tag(BiomeTags.IS_OCEAN).negate())
			.and(BiomeSelectors.tag(BiomeTags.IS_DEEP_OCEAN).negate()).and(BiomeSelectors.tag(BiomeTags.IS_RIVER).negate())
			.and(BiomeSelectors.tag(BiomeTags.IS_BEACH).negate()).and(BiomeSelectors.tag(BiomeTags.IS_MOUNTAIN).negate());
		for (String where : new String[] {"camp", "house"}) {
			BiomeModifications.addFeature(land, GenerationStep.Decoration.LOCAL_MODIFICATIONS,
				ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("staged_" + where)));
		}
		for (Scene s : Scene.values()) {
			if (s.echo) {
				Echoes.LORE.put("staged_" + s.key(), new Echoes.Lore("staged_" + s.key(), stage -> echo(s, stage)));
			}
		}
		JaymosKingdoms.LOGGER.debug("staged scenes: {}", SCENE);
	}

	// ---- placed --------------------------------------------------------------------------------------------------------

	/** A camp's or a house's scene, as the land is made ({@code where}: "camp" or "house"). */
	public record Placer(String where) implements Feature {
		public static final MapCodec<Placer> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.STRING.fieldOf("where").forGetter(Placer::where)).apply(i, Placer::new));

		@Override
		public MapCodec<Placer> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			if (!level.getChunk(origin).getAllReferences().isEmpty() || RemainsFeature.village(level, origin)) {
				return false;
			}
			List<Scene> kinds = Scene.at(this.where.equals("house") ? Where.HOUSE : Where.CAMP);
			Scene scene = kinds.get(random.nextInt(kinds.size()));
			BlockPos ground = origin.below();
			if (!flat(level, ground, random, false)) {
				return false;
			}
			build(level, ground.above(), Direction.Plane.HORIZONTAL.getRandomDirection(random), random, scene);
			return true;
		}
	}

	/**
	 * From {@link Roads}, as a road is paved through a chunk: now and then a roadside scene a little way off it, at route
	 * point {@code at} (the road running toward {@code toward}), if the ground there is open, flat and nobody's.
	 */
	static void roadside(ServerLevel level, BlockPos at, BlockPos toward, RandomSource random) {
		if (random.nextInt(ROADSIDE_ODDS) != 0) {
			return;
		}
		double dx = toward.getX() - at.getX(), dz = toward.getZ() - at.getZ();
		double len = Math.max(1.0E-3, Math.hypot(dx, dz));
		int side = random.nextBoolean() ? 1 : -1;
		BlockPos spot = new BlockPos((int)Math.floor(at.getX() + 0.5 - dz / len * ROADSIDE_OFF * side), at.getY(),
			(int)Math.floor(at.getZ() + 0.5 + dx / len * ROADSIDE_OFF * side));
		for (int x = -5; x <= 5; x += 10) {
			for (int z = -5; z <= 5; z += 10) {
				if (!level.hasChunkAt(spot.offset(x, 0, z))) {
					return;
				}
			}
		}
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot).below();
		if (!flat(level, ground, random, true)) {
			return;
		}
		// facing the road
		Direction facing = Direction.getApproximateNearest(at.getX() - spot.getX(), 0, at.getZ() - spot.getZ());
		List<Scene> kinds = Scene.at(Where.ROAD);
		build(level, ground.above(), facing.getAxis().isHorizontal() ? facing : Direction.NORTH, random, kinds.get(random.nextInt(kinds.size())));
	}

	/** Whether the ground round {@code ground} is flat, dry, open and natural enough to build a scene on. */
	private static boolean flat(WorldGenLevel level, BlockPos ground, RandomSource random, boolean loaded) {
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				int top = level.getHeight(loaded ? Heightmap.Types.MOTION_BLOCKING_NO_LEAVES : Heightmap.Types.WORLD_SURFACE_WG, ground.getX() + x, ground.getZ() + z) - 1;
				if (Math.abs(top - ground.getY()) > 1) {
					return false;
				}
				BlockState s = level.getBlockState(new BlockPos(ground.getX() + x, top, ground.getZ() + z));
				if (!s.getFluidState().isEmpty() || !(s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.SNOW)
					|| s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.SNOW))) {
					return false;
				}
			}
		}
		return true;
	}

	private static void build(WorldGenLevel level, BlockPos origin, Direction facing, RandomSource random, Scene scene) {
		B b = new B(level, origin, facing, random, scene);
		b.ground();
		scene.build.accept(b);
	}

	// ---- building ----------------------------------------------------------------------------------------------------------

	/**
	 * A scene being built round {@code o} (the first block over the ground), facing {@code f}: places are given as blocks to
	 * the right, up and ahead, and block states as if facing north, turned to suit.
	 */
	static final class B {
		final WorldGenLevel level;
		final BlockPos o;
		final Direction f;
		final RandomSource random;
		/** Null for things built outside a scene ({@link Courts}' signs), which have no crumb. */
		final @Nullable Scene scene;
		final Rotation rot;
		final BlockState floor;

		B(WorldGenLevel level, BlockPos o, Direction f, RandomSource random, @Nullable Scene scene) {
			this.level = level;
			this.o = o;
			this.f = f;
			this.random = random;
			this.scene = scene;
			this.rot = switch (f) {
				case EAST -> Rotation.CLOCKWISE_90;
				case SOUTH -> Rotation.CLOCKWISE_180;
				case WEST -> Rotation.COUNTERCLOCKWISE_90;
				default -> Rotation.NONE;
			};
			BlockState under = level.getBlockState(o.below());
			this.floor = under.is(BlockTags.SAND) ? Blocks.SANDSTONE.defaultBlockState() : under.is(BlockTags.BASE_STONE_OVERWORLD) ? under
				: Blocks.DIRT.defaultBlockState();
		}

		BlockPos at(int right, int up, int ahead) {
			Direction r = this.f.getClockWise();
			return this.o.offset(r.getStepX() * right + this.f.getStepX() * ahead, up, r.getStepZ() * right + this.f.getStepZ() * ahead);
		}

		/** Facing {@code design} (as if the scene faced north), turned to the scene's way. */
		Direction dir(Direction design) {
			return this.rot.rotate(design);
		}

		B put(int right, int up, int ahead, BlockState state) {
			this.level.setBlock(at(right, up, ahead), state.rotate(this.rot), Block.UPDATE_CLIENTS);
			return this;
		}

		B put(int right, int up, int ahead, Block block) {
			return put(right, up, ahead, block.defaultBlockState());
		}

		B fill(int r0, int u0, int a0, int r1, int u1, int a1, BlockState state) {
			for (int r = Math.min(r0, r1); r <= Math.max(r0, r1); r++) {
				for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++) {
					for (int a = Math.min(a0, a1); a <= Math.max(a0, a1); a++) {
						put(r, u, a, state);
					}
				}
			}
			return this;
		}

		/** A level floor under the whole patch, and nothing standing over it. */
		void ground() {
			for (int r = -4; r <= 4; r++) {
				for (int a = -4; a <= 4; a++) {
					BlockPos p = at(r, -1, a);
					if (this.level.getBlockState(p).canBeReplaced()) {
						this.level.setBlock(p, this.floor, Block.UPDATE_CLIENTS);
						BlockPos below = p.below();
						if (this.level.getBlockState(below).canBeReplaced()) {
							this.level.setBlock(below, this.floor, Block.UPDATE_CLIENTS);
						}
					}
					for (int u = 0; u <= 5; u++) {
						BlockPos up = at(r, u, a);
						BlockState s = this.level.getBlockState(up);
						if (!s.isAir()) {
							this.level.setBlock(up, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
		}

		/** One of the gone-before lying here, facing {@code design}. */
		B remains(int right, int ahead, int pose, Direction design) {
			BlockState under = this.level.getBlockState(at(right, -1, ahead));
			int kind = under.is(BlockTags.SAND) ? Remains.DESERT : under.is(BlockTags.SNOW) || under.is(Blocks.SNOW_BLOCK) ? Remains.SNOW : Remains.CLIFF;
			this.level.setBlock(at(right, 0, ahead), Remains.BLOCK.defaultBlockState().setValue(RemainsBlock.KIND, kind).setValue(RemainsBlock.POSE, pose)
				.setValue(RemainsBlock.FACING, dir(design)), Block.UPDATE_CLIENTS);
			return this;
		}

		/** The scene's container (a chest or barrel), whose crumb is written when first opened. */
		B crumb(int right, int up, int ahead, Block box, Direction design) {
			BlockState s = box.defaultBlockState();
			if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
				s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, design);
			} else if (s.hasProperty(BlockStateProperties.FACING)) {
				s = s.setValue(BlockStateProperties.FACING, Direction.UP);
			}
			put(right, up, ahead, s);
			if (this.scene != null) {
				RandomizableContainer.setBlockEntityLootTable(this.level, this.random, at(right, up, ahead), this.scene.loot());
			}
			return this;
		}

		B facing(int right, int up, int ahead, Block block, Direction design) {
			return put(right, up, ahead, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, design));
		}

		B stairs(int right, int up, int ahead, Block block, Direction design, boolean top) {
			return put(right, up, ahead, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, design)
				.setValue(BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM));
		}

		B slab(int right, int up, int ahead, Block block, boolean top) {
			return put(right, up, ahead, block.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, top ? SlabType.TOP : SlabType.BOTTOM));
		}

		B log(int right, int up, int ahead, Block block, Direction.Axis designAxis) {
			return put(right, up, ahead, block.defaultBlockState().setValue(BlockStateProperties.AXIS, designAxis));
		}

		B fire(int right, int ahead) {
			return put(right, 0, ahead, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		}

		B candles(int right, int up, int ahead, Block candle, int n) {
			return put(right, up, ahead, candle.defaultBlockState().setValue(CandleBlock.CANDLES, n).setValue(CandleBlock.LIT, false));
		}

		B bed(int right, int ahead, Block bed, Direction design) {
			// the foot here, the head the way it faces
			BlockPos foot = at(right, 0, ahead);
			Direction d = dir(design);
			this.level.setBlock(foot, bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d).setValue(BlockStateProperties.BED_PART, BedPart.FOOT),
				Block.UPDATE_CLIENTS);
			this.level.setBlock(foot.relative(d), bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d).setValue(BlockStateProperties.BED_PART,
				BedPart.HEAD), Block.UPDATE_CLIENTS);
			return this;
		}

		boolean chance(int in) {
			return this.random.nextInt(in) == 0;
		}

		/**
		 * An empty cottage's shell, {@code half} blocks to each side of its middle (inside), walls of {@code wall}, a door
		 * gap in the front (behind, toward the one coming), windows in the sides, a broken roof: {@code ruin} of every
		 * {@code 6} wall blocks up high fallen.
		 */
		B cottage(int half, Block wall, Block corner, Block floorBlock, Block roof, int ruin) {
			int h = 3;
			for (int r = -half - 1; r <= half + 1; r++) {
				for (int a = -half - 1; a <= half + 1; a++) {
					put(r, -1, a, floorBlock);
					boolean edge = Math.abs(r) == half + 1 || Math.abs(a) == half + 1;
					if (!edge) {
						continue;
					}
					boolean cornerPost = Math.abs(r) == half + 1 && Math.abs(a) == half + 1;
					for (int u = 0; u < h; u++) {
						boolean door = a == -half - 1 && r == 0 && u < 2;
						boolean window = u == 1 && (Math.abs(r) == half + 1 && a == 0 || a == half + 1 && r == 0);
						boolean fallen = u == h - 1 && !cornerPost && this.random.nextInt(6) < ruin;
						if (door || window || fallen) {
							continue;
						}
						put(r, u, a, cornerPost ? corner : wall);
					}
				}
			}
			for (int r = -half - 1; r <= half + 1; r++) {
				for (int a = -half - 1; a <= half + 1; a++) {
					if (this.random.nextInt(3) > 0 && !(Math.abs(r) <= half && Math.abs(a) <= half && this.random.nextInt(6) < ruin)) {
						slab(r, h, a, roof, false);
					}
				}
			}
			put(-half, h - 1, half, Blocks.COBWEB);
			return this;
		}
	}

	private static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

	private static Block block(String id, Block fallback) {
		return BuiltInRegistries.BLOCK.getOptional(JaymosKingdoms.id(id)).orElse(fallback);
	}

	// ---- the twenty -------------------------------------------------------------------------------------------------------

	/** A cart over on its side, its load spilled, the carter beside it. */
	private static void brokenCart(B b) {
		b.fill(-1, 0, -1, -1, 0, 2, Blocks.SPRUCE_PLANKS.defaultBlockState());
		b.slab(0, 0, -1, Blocks.SPRUCE_SLAB, false).slab(0, 0, 2, Blocks.SPRUCE_SLAB, false);
		b.put(-2, 0, 0, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, E));
		b.put(-2, 0, 2, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, E));
		b.put(1, 0, 0, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)).log(2, 0, 1, Blocks.HAY_BLOCK, Direction.Axis.X);
		b.put(1, 0, 2, Blocks.COMPOSTER).put(2, 0, -1, Blocks.FERN);
		b.remains(1, -2, 1, S).put(-1, 1, 3, Blocks.SPRUCE_FENCE);
		b.crumb(0, 0, 3, Blocks.CHEST, S);
	}

	/** A fresh grave by the road, flowers on it, a lamp left burning low. */
	private static void roadsideGrave(B b) {
		b.fill(-1, -1, 0, 1, -1, 2, Blocks.COARSE_DIRT.defaultBlockState()).fill(0, 0, 0, 0, 0, 2, Blocks.ROOTED_DIRT.defaultBlockState());
		b.facing(0, 0, 3, block("gravestone", Blocks.COBBLESTONE_WALL), S);
		b.put(-1, 0, 0, Blocks.POPPY).put(1, 0, 1, Blocks.CORNFLOWER).put(-1, 0, 2, Blocks.OXEYE_DAISY).put(1, 0, -1, Blocks.LANTERN);
		b.crumb(-2, -1, 3, Blocks.BARREL, N).put(-2, 0, 3, Blocks.MOSS_CARPET);
	}

	/** A little roadside shrine: a stone niche, burnt-down candles, gifts left. */
	private static void waysideShrine(B b) {
		b.fill(-1, 0, 2, 1, 2, 2, Blocks.STONE_BRICKS.defaultBlockState()).put(0, 1, 2, Blocks.AIR).put(-1, 3, 2, Blocks.STONE_BRICK_SLAB).put(0, 3, 2, Blocks.STONE_BRICK_SLAB)
			.put(1, 3, 2, Blocks.STONE_BRICK_SLAB);
		b.candles(0, 1, 2, Blocks.DYED_CANDLE.pick(DyeColor.WHITE), 3);
		b.put(-1, 0, 1, Blocks.POTTED_DANDELION).put(1, 0, 1, Blocks.POTTED_POPPY);
		b.crumb(0, 0, 1, Blocks.CHEST, S);
	}

	/** A toll bar across nothing now: a burnt hut, the keeper fallen, the box broken. */
	private static void tollBarricade(B b) {
		for (int r = -3; r <= 3; r++) {
			if (r != 0) {
				b.put(r, 0, -2, Blocks.OAK_FENCE);
			}
		}
		b.log(0, 1, -2, Blocks.STRIPPED_OAK_LOG, Direction.Axis.X);
		b.fill(2, 0, 1, 3, 1, 2, Blocks.DARK_OAK_PLANKS.defaultBlockState()).put(2, 1, 1, Blocks.AIR).put(3, 2, 2, Blocks.DARK_OAK_SLAB);
		b.remains(1, 0, 0, W).put(-2, 0, 1, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		b.crumb(2, 0, 2, Blocks.BARREL, N);
	}

	/** A bench at the roadside, and one who sat down on it and never got up. */
	private static void pilgrimRest(B b) {
		b.stairs(-1, 0, 1, Blocks.OAK_STAIRS, N, false).stairs(0, 0, 1, Blocks.OAK_STAIRS, N, false).stairs(1, 0, 1, Blocks.OAK_STAIRS, N, false);
		b.remains(0, 0, 0, S).put(2, 0, 1, Blocks.OAK_FENCE).put(2, 1, 1, Blocks.LANTERN);
		b.crumb(-2, 0, 1, Blocks.BARREL, N);
	}

	/** A camp left mid-meal: a cold fire, two bedrolls, the pot still on. */
	private static void lastSupper(B b) {
		b.fire(0, 0).put(1, 0, 0, Blocks.CAULDRON);
		b.put(-2, 0, -1, Blocks.CARPET.pick(DyeColor.RED)).put(-2, 0, 0, Blocks.CARPET.pick(DyeColor.RED)).put(2, 0, 2, Blocks.CARPET.pick(DyeColor.BROWN)).put(1, 0, 2, Blocks.CARPET.pick(DyeColor.BROWN));
		b.remains(-2, 1, 2, E).remains(2, -1, 0, N);
		b.crumb(-1, 0, 2, Blocks.BARREL, N);
	}

	/** One man's hidden camp: a lean-to, a fire he was afraid to light, a torn banner. */
	private static void deserterCamp(B b) {
		for (int r = -1; r <= 1; r++) {
			b.stairs(r, 0, 2, Blocks.SPRUCE_STAIRS, S, false).stairs(r, 1, 3, Blocks.SPRUCE_STAIRS, S, false);
		}
		b.put(0, 0, 3, Blocks.SPRUCE_PLANKS).put(1, 0, 0, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		b.put(-2, 0, 1, Blocks.WOOL.pick(DyeColor.RED)).put(-2, 1, 1, Blocks.OAK_FENCE).put(0, 0, 1, Blocks.CARPET.pick(DyeColor.GRAY));
		b.crumb(-1, 0, 1, Blocks.BARREL, N);
	}

	/** A hunter's lean-to, the hides still pegged out, skulls on the posts. */
	private static void hunterLeanTo(B b) {
		for (int r = -1; r <= 1; r++) {
			b.stairs(r, 1, 1, Blocks.OAK_STAIRS, S, false);
		}
		b.put(-1, 0, 1, Blocks.OAK_FENCE).put(1, 0, 1, Blocks.OAK_FENCE).put(0, 0, 2, Blocks.WOOL.pick(DyeColor.BROWN));
		b.put(-3, 0, -1, Blocks.OAK_FENCE).put(-3, 1, -1, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 8));
		b.put(3, 0, -1, Blocks.OAK_FENCE).put(3, 1, -1, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 8));
		b.put(-1, 0, -2, Blocks.CARPET.pick(DyeColor.BROWN)).put(0, 0, -2, Blocks.CARPET.pick(DyeColor.BROWN)).put(1, 0, -1, Blocks.FERN);
		b.remains(0, 0, 1, S);
		b.crumb(1, 0, 2, Blocks.BARREL, N);
	}

	/** A blanket under the open sky, two cups, two candles: where two met who shouldn't have. */
	private static void loversTryst(B b) {
		b.fill(-1, 0, 0, 0, 0, 1, Blocks.CARPET.pick(DyeColor.RED).defaultBlockState());
		b.log(-2, 0, 2, Blocks.OAK_LOG, Direction.Axis.Y).log(1, 0, 2, Blocks.OAK_LOG, Direction.Axis.Y);
		b.candles(-2, 1, 2, Blocks.DYED_CANDLE.pick(DyeColor.RED), 1).candles(1, 1, 2, Blocks.DYED_CANDLE.pick(DyeColor.RED), 1);
		b.put(-2, 0, 0, Blocks.POTTED_ALLIUM).put(2, 0, 0, Blocks.ROSE_BUSH.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
			net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
		b.put(2, 1, 0, Blocks.ROSE_BUSH.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
			net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
		b.crumb(0, 0, 2, Blocks.CHEST, S);
	}

	/** A stump with a box buried under it: a band's share-out. */
	private static void banditCache(B b) {
		b.log(0, 0, 0, Blocks.OAK_LOG, Direction.Axis.Y).put(0, 1, 0, Blocks.MOSS_CARPET);
		b.put(1, 0, 0, Blocks.MOSSY_COBBLESTONE).put(-1, 0, 1, Blocks.MOSSY_COBBLESTONE).put(0, 0, -1, Blocks.FERN);
		b.crumb(1, -1, 0, Blocks.BARREL, N);
		b.put(-2, 0, -2, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
	}

	/** Ten paces of trodden ground, and one dead at each end. */
	private static void duelGround(B b) {
		for (int a = -3; a <= 3; a++) {
			b.put(0, -1, a, Blocks.COARSE_DIRT);
		}
		b.remains(0, -4, 2, N).remains(0, 4, 1, S);
		b.put(2, 0, 0, Blocks.MOSSY_COBBLESTONE).put(2, 1, 0, Blocks.MOSSY_COBBLESTONE_WALL);
		b.crumb(3, 0, 0, Blocks.CHEST, W);
	}

	/** A ring of toadstools and candle stubs round a cold pot, and one in the middle who called something. */
	private static void witchRing(B b) {
		int[][] ring = {{-2, 0}, {2, 0}, {0, -2}, {0, 2}, {-1, -2}, {1, 2}, {-2, 1}, {2, -1}};
		for (int i = 0; i < ring.length; i++) {
			if (i % 2 == 0) {
				b.candles(ring[i][0], 0, ring[i][1], Blocks.DYED_CANDLE.pick(DyeColor.BLACK), 1 + i % 3);
			} else {
				b.put(ring[i][0], 0, ring[i][1], i % 3 == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM);
			}
		}
		b.put(0, 0, 0, Blocks.CAULDRON).remains(1, 1, 0, W);
		b.crumb(3, 0, 3, Blocks.BARREL, N);
	}

	/** A cottage whose door was barred from outside, two inside by it. */
	private static void barredDoor(B b) {
		b.cottage(2, Blocks.COBBLESTONE, Blocks.OAK_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, 1);
		b.put(0, 0, -3, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		b.put(0, 1, -3, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N)
			.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
		// the bar, outside
		b.log(-1, 1, -4, Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X).log(0, 1, -4, Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X)
			.log(1, 1, -4, Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X);
		b.put(-3, 1, 0, Blocks.SPRUCE_PLANKS).put(3, 1, 0, Blocks.SPRUCE_PLANKS).put(0, 1, 3, Blocks.SPRUCE_PLANKS);
		b.remains(-1, -2, 0, S).remains(1, -2, 2, S);
		b.crumb(2, 0, 2, Blocks.CHEST, W);
	}

	/** A long table laid for a wedding, the cake gone to dust, the chairs pushed back. */
	private static void weddingFeast(B b) {
		b.cottage(2, Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.OAK_SLAB, 1);
		for (int a = -1; a <= 1; a++) {
			b.slab(0, 0, a, Blocks.SPRUCE_SLAB, true).put(0, 1, a, Blocks.CARPET.pick(DyeColor.WHITE));
			b.stairs(-1, 0, a, Blocks.OAK_STAIRS, E, false);
			if (a != 0) {
				b.stairs(1, 0, a, Blocks.OAK_STAIRS, W, false);
			}
		}
		b.put(0, 2, 1, Blocks.CAKE).candles(0, 2, -1, Blocks.DYED_CANDLE.pick(DyeColor.WHITE), 2).put(0, 2, 0, Blocks.POTTED_WHITE_TULIP);
		b.put(1, 0, 0, Blocks.AIR).put(2, 0, 2, Blocks.BANNER.pick(DyeColor.WHITE));
		b.crumb(-2, 0, 2, Blocks.CHEST, E);
	}

	/** A house boarded up, a red cross on the door, the sick still in their beds. */
	private static void plagueHouse(B b) {
		b.cottage(2, Blocks.COBBLESTONE, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, 2);
		b.put(-3, 1, 0, Blocks.SPRUCE_PLANKS).put(3, 1, 0, Blocks.SPRUCE_PLANKS).put(0, 1, 3, Blocks.SPRUCE_PLANKS);
		b.put(0, 0, -3, Blocks.SPRUCE_PLANKS).put(0, 1, -3, Blocks.WOOL.pick(DyeColor.RED));
		b.bed(-2, 0, Blocks.BED.pick(DyeColor.WHITE), N).bed(2, 0, Blocks.BED.pick(DyeColor.WHITE), N);
		b.remains(-2, 2, 0, S).remains(0, 1, 1, E);
		b.put(1, 0, 2, Blocks.CAULDRON);
		b.crumb(-1, 0, 2, Blocks.CHEST, S);
	}

	/** A house that looks emptied, and under its floor a hole where a family hid. */
	private static void cellarHideout(B b) {
		b.cottage(2, Blocks.STONE_BRICKS, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.STONE_BRICK_SLAB, 2);
		b.fill(-1, -4, -1, 1, -2, 1, Blocks.AIR.defaultBlockState());
		b.fill(-2, -5, -2, 2, -5, 2, Blocks.COBBLESTONE.defaultBlockState());
		for (int r = -2; r <= 2; r++) {
			for (int a = -2; a <= 2; a++) {
				if (Math.abs(r) == 2 || Math.abs(a) == 2) {
					b.fill(r, -4, a, r, -2, a, Blocks.COBBLESTONE.defaultBlockState());
				}
			}
		}
		b.put(0, -1, 0, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP));
		b.put(0, -2, 1, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		b.put(0, -3, 1, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		b.put(0, -4, 1, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		BlockPos low = b.at(-1, -4, -1);
		b.level.setBlock(low, Remains.BLOCK.defaultBlockState().setValue(RemainsBlock.KIND, Remains.CAVE).setValue(RemainsBlock.POSE, 0)
			.setValue(RemainsBlock.FACING, b.dir(E)), Block.UPDATE_CLIENTS);
		b.level.setBlock(b.at(1, -4, -1), Remains.BLOCK.defaultBlockState().setValue(RemainsBlock.KIND, Remains.CAVE).setValue(RemainsBlock.POSE, 2)
			.setValue(RemainsBlock.FACING, b.dir(W)), Block.UPDATE_CLIENTS);
		b.crumb(-1, -4, 0, Blocks.BARREL, N);
		b.put(1, 0, 1, Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, E));
	}

	/** A house burnt to its walls, one inside under the window. */
	private static void burntHouse(B b) {
		b.cottage(2, Blocks.BLACKSTONE, Blocks.DARK_OAK_LOG, Blocks.COARSE_DIRT, Blocks.DARK_OAK_SLAB, 4);
		for (int i = 0; i < 6; i++) {
			int r = b.random.nextInt(5) - 2, a = b.random.nextInt(5) - 2;
			b.put(r, -1, a, b.random.nextBoolean() ? Blocks.COAL_BLOCK : Blocks.CONCRETE_POWDER.pick(DyeColor.BLACK));
		}
		b.remains(-2, 0, 0, E).put(2, 0, 2, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		b.crumb(1, 0, -2, Blocks.BARREL, N);
	}

	/** A miser's house: one chair, one bowl, and the box under the boards. */
	private static void miserHouse(B b) {
		b.cottage(2, Blocks.COBBLESTONE, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, 1);
		b.slab(0, 0, 1, Blocks.SPRUCE_SLAB, true).stairs(0, 0, 0, Blocks.SPRUCE_STAIRS, S, false).candles(0, 1, 1, Blocks.CANDLE, 1);
		b.remains(1, 0, 0, W);
		b.crumb(-2, -1, 2, Blocks.CHEST, E);
		b.put(-2, 0, 2, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF, Half.BOTTOM));
	}

	/** A scholar's house: books, a cold lamp, a desk, and the scholar at it. */
	private static void scholarHouse(B b) {
		b.cottage(2, Blocks.STONE_BRICKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, 1);
		b.fill(-2, 0, 2, 2, 1, 2, Blocks.BOOKSHELF.defaultBlockState());
		b.facing(0, 0, 0, Blocks.LECTERN, S).candles(1, 0, 0, Blocks.CANDLE, 3).put(-1, 0, 0, Blocks.COBWEB);
		b.remains(0, -1, 0, N);
		b.crumb(2, 0, -1, Blocks.CHEST, W);
	}

	/** A watch hut on its stilts, its bell never rung. */
	private static void watchHut(B b) {
		for (int r = -1; r <= 1; r += 2) {
			for (int a = -1; a <= 1; a += 2) {
				b.fill(r, 0, a, r, 2, a, Blocks.SPRUCE_LOG.defaultBlockState());
			}
		}
		b.fill(-1, 3, -1, 1, 3, 1, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int u = 0; u <= 2; u++) {
			b.put(0, u, -2, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		}
		b.put(0, 3, -1, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, S));
		b.put(-1, 4, 1, Blocks.SPRUCE_FENCE).put(1, 4, 1, Blocks.SPRUCE_FENCE).put(1, 4, -1, Blocks.SPRUCE_FENCE).put(-1, 4, -1, Blocks.SPRUCE_FENCE);
		b.put(0, 4, 1, Blocks.BELL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, N));
		b.level.setBlock(b.at(1, 4, 0), Remains.BLOCK.defaultBlockState().setValue(RemainsBlock.KIND, Remains.CLIFF).setValue(RemainsBlock.POSE, 1)
			.setValue(RemainsBlock.FACING, b.dir(W)), Block.UPDATE_CLIENTS);
		b.crumb(-1, 4, 0, Blocks.BARREL, N);
	}

	// ---- the crumb ---------------------------------------------------------------------------------------------------------

	/** The scene a container belongs to, from its loot table (unopened) or its mark (opened); null if none. */
	static @Nullable Scene sceneOf(BlockEntity be) {
		String marked = be.getAttached(SCENE);
		if (marked != null) {
			return Scene.of(marked);
		}
		if (be instanceof RandomizableContainer rc && rc.getLootTable() != null) {
			var id = rc.getLootTable().identifier();
			if (id.getNamespace().equals(JaymosKingdoms.MOD_ID) && id.getPath().startsWith("staged/")) {
				return Scene.of(id.getPath().substring("staged/".length()));
			}
		}
		return null;
	}

	/** The scene of a container with an echo, for a soul fire lantern ({@link Echoes}); null if none. */
	static @Nullable String echoOf(BlockEntity be) {
		Scene s = sceneOf(be);
		return s != null && s.echo ? "staged_" + s.key() : null;
	}

	/** From {@link Theft}, as {@code player} opens the container at {@code pos}: a scene's gets its crumb the first time. */
	static void opened(ServerPlayer player, ServerLevel level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		if (Scraps.SCRAP == null || be == null || be.getAttached(SCENE) != null || !(be instanceof RandomizableContainer rc) || !(be instanceof Container c)) {
			return;
		}
		Scene scene = sceneOf(be);
		if (scene == null) {
			return;
		}
		rc.unpackLootTable(player);
		be.setAttached(SCENE, scene.key());
		RandomSource random = level.getRandom();
		CompoundTag d = new CompoundTag();
		d.putString("scene", scene.key());
		d.putString("aboutName", NAMES[random.nextInt(NAMES.length)]);
		String other = NAMES[random.nextInt(NAMES.length)];
		d.putString("otherName", other.equals(d.getStringOr("aboutName", "")) ? NAMES[(random.nextInt(NAMES.length - 1) + 1) % NAMES.length] : other);
		d.putLong("pos", pos.asLong());
		ItemStack crumb = Scraps.make(KIND, d);
		for (int i = 0; i < c.getContainerSize(); i++) {
			if (c.getItem(i).isEmpty()) {
				c.setItem(i, crumb);
				break;
			}
		}
		be.setChanged();
	}

	static Component title(CompoundTag d) {
		return Component.translatable("staged.jaymoskingdoms." + d.getStringOr("scene", "") + ".title", d.getStringOr("aboutName", ""), d.getStringOr("otherName", ""));
	}

	static List<Component> text(CompoundTag d) {
		String scene = d.getStringOr("scene", ""), about = d.getStringOr("aboutName", ""), other = d.getStringOr("otherName", "");
		return List.of(Component.translatable("staged.jaymoskingdoms." + scene + ".text.0", about, other),
			Component.translatable("staged.jaymoskingdoms." + scene + ".text.1", about, other));
	}

	/** What a scene's crumb tells goes on the Secrets page, where it was found. */
	static void learn(ServerPlayer player, CompoundTag d) {
		String scene = d.getStringOr("scene", "");
		BlockPos pos = d.contains("pos") ? BlockPos.of(d.getLongOr("pos", 0L)) : null;
		Crumbs.note(player, Crumbs.SECRETS, "staged:" + d.getStringOr("id", ""), title(d),
			Component.translatable("journal.jaymoskingdoms.staged." + scene, d.getStringOr("aboutName", ""), d.getStringOr("otherName", "")), pos);
	}

	// ---- the echoes ---------------------------------------------------------------------------------------------------------

	/** What a scene's echo plays, round its container. */
	private static void echo(Scene s, Echoes.Stage st) {
		CompoundTag none = new CompoundTag();
		String v = Echoes.VILLAGER;
		switch (s) {
			case BROKEN_CART -> {
				int carter = st.add(v, none, List.of(), 0, -2, 0, 4);
				int a = st.add("minecraft:pillager", none, List.of(), -5, 3, 0, -2), c = st.add("minecraft:vindicator", none, List.of(), 5, 3, 0, -2);
				st.walk(carter, 5, 0, 1, 30).walk(a, 20, -1, 0.5, 35).walk(c, 22, 1, 0.5, 35).swing(c, 60).swing(a, 66).fall(carter, 70).swing(a, 85)
					.walk(a, 110, -2, 4, 40).walk(c, 112, 2, 4, 40).fade(a, 160).fade(c, 162).fade(carter, 175).end(195);
			}
			case ROADSIDE_GRAVE -> {
				int m = st.add(v, none, List.of(), -4, -2, 0, 3);
				st.walk(m, 10, 0, 0.5, 40).crouch(m, 55, true).swing(m, 70).swing(m, 90).crouch(m, 120, false).face(m, 128, -6, -4).walk(m, 135, -7, -5, 50)
					.fade(m, 180).end(200);
			}
			case LAST_SUPPER -> {
				int one = st.add(v, none, List.of(), -1.5, 0, 1, 0), two = st.add(v, none, List.of(), 1.5, 0, -1, 0);
				int beast = st.add("minecraft:wolf", none, List.of(), 0, 10, 0, 0);
				st.swing(one, 15).swing(two, 25).face(one, 45, 0, 10).face(two, 47, 0, 10).walk(beast, 50, 0, 3, 30).fall(one, 85).swing(two, 90).fall(two, 100)
					.walk(beast, 120, 4, 12, 40).fade(beast, 165).fade(one, 175).fade(two, 178).end(200);
			}
			case LOVERS_TRYST -> {
				int a = st.add(v, none, List.of(), -6, 0, 0, 0), b = st.add(v, none, List.of(), 6, 0, 0, 0);
				st.walk(a, 10, -0.8, 0, 40).walk(b, 14, 0.8, 0, 40).face(a, 56, 1, 0).face(b, 56, -1, 0).swing(a, 70).swing(b, 84).crouch(a, 100, true)
					.crouch(b, 100, true).crouch(a, 140, false).crouch(b, 142, false).walk(a, 150, -7, 4, 45).walk(b, 154, 7, 4, 45).fade(a, 190).fade(b, 192).end(210);
			}
			case DUEL_GROUND -> {
				int a = st.add(v, none, List.of(), 0, -4, 0, 4), b = st.add(v, none, List.of(), 0, 4, 0, -4);
				st.walk(a, 20, 0, -1, 25).walk(b, 20, 0, 1, 25).face(a, 50, 0, 4).face(b, 50, 0, -4).walk(a, 60, 0, -0.5, 20).walk(b, 60, 0, 0.5, 20).swing(a, 85)
					.swing(b, 86).swing(a, 98).swing(b, 99).fall(a, 112).fall(b, 118).fade(a, 175).fade(b, 178).end(200);
			}
			case BARRED_DOOR -> {
				int in1 = st.add(v, none, List.of(), -1, 0, 0, -4), in2 = st.add(v, none, List.of(), 1, 1, 0, -4);
				int bar = st.add(v, none, List.of(), -4, -8, 0, 4);
				st.walk(bar, 10, 0, -6, 40).swing(bar, 60).crouch(bar, 66, true).crouch(bar, 80, false).walk(bar, 95, -6, -12, 50).fade(bar, 150);
				st.walk(in1, 70, 0, -1.5, 20).swing(in1, 95).swing(in1, 105).swing(in2, 110).crouch(in2, 130, true).fall(in1, 160).fade(in1, 190).fade(in2, 192)
					.end(210);
			}
			case WEDDING_FEAST -> {
				int bride = st.add(v, none, List.of(), -1, 0, 0, 4);
				st.face(bride, 20, 0, -6).face(bride, 70, 0, -6).walk(bride, 90, 0, -3, 30).face(bride, 125, 0, -10).walk(bride, 150, 0, 0, 30).crouch(bride, 185, true)
					.fade(bride, 210).end(230);
			}
			case CELLAR_HIDEOUT -> {
				int r1 = st.add("minecraft:vindicator", none, List.of(), -5, -6, 0, 0), r2 = st.add("minecraft:pillager", none, List.of(), 5, -6, 0, 0);
				st.walk(r1, 10, -1, 0, 40).walk(r2, 14, 1, 1, 40).swing(r1, 60).swing(r2, 70).face(r1, 90, 0, 4).swing(r1, 100).face(r2, 110, -3, 0)
					.walk(r1, 130, -5, -8, 50).walk(r2, 134, 5, -8, 50).fade(r1, 180).fade(r2, 182).end(200);
			}
			case BURNT_HOUSE -> {
				int torch = st.add(v, none, List.of(), -5, -5, 0, 0);
				st.walk(torch, 10, -2, -2, 40).swing(torch, 60).flame(65, st.at(-1, -1), 80).swing(torch, 75).flame(80, st.at(1, 1), 80)
					.walk(torch, 95, -8, -9, 50).fade(torch, 150).smoke(140, st.at(0, 0), 60).end(210);
			}
			default -> {
				// the watch: one stands their post, looks east, and never rings
				int w = st.add(v, none, List.of(), 0, 0, 0, 4);
				st.face(w, 20, 6, 4).face(w, 60, 8, 2).face(w, 100, 6, 4).walk(w, 120, 0, -1, 20).fall(w, 160).fade(w, 200).end(220);
			}
		}
	}
}
