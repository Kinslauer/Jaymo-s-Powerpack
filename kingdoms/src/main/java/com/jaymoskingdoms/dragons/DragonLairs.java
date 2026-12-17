package com.jaymoskingdoms.dragons;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Dragon lairs (otherworld-6, lore "Dragon lairs"): where a wild wind dragon lays. A lair is a domed chamber deep under a
 * dragon's country ({@code jaymoskingdoms:dragon_lair}), far from its perch and its nest: the lesser dragon of the surface
 * biome's breath keeps it as a grown guard that stays on its feet (a flier would have nowhere to fly), over a clutch (a
 * barrel in the middle holding {@link #CLUTCH_START} of its kind's eggs, {@link DragonEggs}: they hatch as those do) and a
 * hoard (a chest, {@code chests/dragon_hoard}, and gold about the floor). A narrow tunnel climbs from it toward the surface.
 * The surface nest ({@link DragonNests}) stays a hoard only and never holds eggs.
 * <p>
 * Feedback and stewardship: a living guard tends its clutch and lays a new egg in it every {@link #LAY_TICKS} while it
 * holds fewer than {@link #CLUTCH_MAX} ({@link #tend}), so whoever takes an egg and spares the guard finds another later,
 * and one who fells the guard has the clutch and hoard as they stand and nothing more laid.
 */
public final class DragonLairs {
	// ---- tuning ----
	/** The chamber's floor is looked for between these heights, and must lie this far under the ground's top (blocks). */
	static final int FLOOR_LOWEST = -40, FLOOR_HIGHEST = 12, COVER = 22;
	/** The chamber's half width and height; the tunnel's length (blocks), radius and rise (blocks up per block along). */
	static final int CHAMBER_R = 9, CHAMBER_H = 7, TUNNEL_LEN = 30;
	static final double TUNNEL_R = 1.8, TUNNEL_RISE = 0.45;
	/** The eggs in a new clutch, the most a clutch holds, and how long (ticks, a week) a living guard takes to lay another. */
	static final int CLUTCH_START = 2, CLUTCH_MAX = 4;
	static final long LAY_TICKS = 24000L * 7;
	/** How near (blocks) a grown male of its kind must come to a guard before it lays again. */
	static final double MATE_RANGE = 16.0;
	/** Gold blocks in the hoard on the floor; how far the guard strays from its clutch before it is walked back; how often it tends (ticks). */
	static final int GOLD_PILES = 5, LEASH = 20, TEND_EVERY = 100;

	public static StructureType<LairStructure> LAIR;
	public static StructurePieceType LAIR_PIECE;
	static final ResourceKey<LootTable> HOARD = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/dragon_hoard"));

	private DragonLairs() {
	}

	static void register() {
		LAIR = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("dragon_lair"), () -> LairStructure.CODEC);
		LAIR_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("dragon_lair"),
			(StructurePieceType.ContextlessType) LairPiece::new);
	}

	/** The breath of the lair under a surface biome, as the nests' colours go: badlands and desert fire, snow frost, swamps acid, the rest storm. */
	static WindDragon.Element elementUnder(Holder<Biome> biome) {
		if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS) || biome.is(Biomes.DESERT)) {
			return WindDragon.Element.FIRE;
		}
		if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_TAIGA) || biome.is(Biomes.ICE_SPIKES) || biome.is(Biomes.SNOWY_SLOPES)
			|| biome.is(Biomes.GROVE)) {
			return WindDragon.Element.FROST;
		}
		if (biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)) {
			return WindDragon.Element.ACID;
		}
		return WindDragon.Element.STORM;
	}

	private static String species(WindDragon.Element element) {
		return switch (element) {
			case FIRE -> "notus";
			case FROST -> "boreas";
			case ACID -> "zephyrus";
			default -> "eurus";
		};
	}

	private static EntityType<? extends WindDragon> guardType(WindDragon.Element element) {
		return switch (element) {
			case FIRE -> Dragons.NOTUS_DRAGON;
			case FROST -> Dragons.BOREAS_DRAGON;
			case ACID -> Dragons.ZEPHYRUS_DRAGON;
			default -> Dragons.EURUS_DRAGON;
		};
	}

	// ---- the guard ----

	/**
	 * A guard's tending (every {@link #TEND_EVERY} ticks): it is walked back if it has strayed from its clutch, and it lays
	 * an egg in the clutch's barrel when a grown male of its kind has come within {@link #MATE_RANGE} since its last egg,
	 * {@link #LAY_TICKS} have passed since that egg and the barrel holds fewer than {@link #CLUTCH_MAX} of its kind's eggs.
	 */
	static void tend(ServerLevel level, WindDragon guard, BlockPos clutch) {
		if (guard.isTamed()) {
			return;
		}
		if (guard.getTarget() == null && guard.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(clutch)) > LEASH * LEASH && guard.getNavigation().isDone()) {
			guard.getNavigation().moveTo(clutch.getX() + 0.5, clutch.getY(), clutch.getZ() + 0.5, 1.0);
		}
		long now = level.getGameTime();
		if (guard.laidAt <= 0L) {
			guard.laidAt = now;
			return;
		}
		if (!guard.courted) {
			// she lays again only after a grown male of her kind has come to her (Andy, 2026-12-06)
			if (!level.getEntitiesOfClass(WindDragon.class, guard.getBoundingBox().inflate(MATE_RANGE),
					d -> d != guard && d.lair == null && !d.isBaby() && d.isMale() && d.species().equals(guard.species())).isEmpty()) {
				guard.courted = true;
				level.sendParticles(ParticleTypes.HEART, guard.getX(), guard.getY() + 2.5, guard.getZ(), 10, 1.0, 0.5, 1.0, 0.0);
			}
			return;
		}
		if (now - guard.laidAt < LAY_TICKS || !Loaded.made(level, clutch) || !(level.getBlockEntity(clutch) instanceof BarrelBlockEntity barrel)) {
			return;
		}
		guard.laidAt = now;
		guard.courted = false;
		ItemStack egg = DragonEggs.egg(guard.species());
		int eggs = 0, empty = -1;
		for (int i = 0; i < barrel.getContainerSize(); i++) {
			ItemStack held = barrel.getItem(i);
			if (held.is(egg.getItem())) {
				eggs++;
			} else if (held.isEmpty() && empty < 0) {
				empty = i;
			}
		}
		if (eggs < CLUTCH_MAX && empty >= 0 && !egg.isEmpty()) {
			barrel.setItem(empty, egg);
			level.playSound(null, clutch, SoundEvents.TURTLE_EGG_CRACK, SoundSource.NEUTRAL, 1.0F, 0.6F);
			level.sendParticles(ParticleTypes.POOF, clutch.getX() + 0.5, clutch.getY() + 1.1, clutch.getZ() + 0.5, 8, 0.3, 0.2, 0.3, 0.02);
		}
	}

	// ---- the structure ----

	public static final class LairStructure extends Structure {
		public static final MapCodec<LairStructure> CODEC = simpleCodec(LairStructure::new);

		public LairStructure(StructureSettings settings) {
			super(settings);
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			int x = context.chunkPos().getMiddleBlockX(), z = context.chunkPos().getMiddleBlockZ();
			int ground = context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			int lowest = Math.max(FLOOR_LOWEST, context.heightAccessor().getMinY() + 10);
			int top = Math.min(FLOOR_HIGHEST, ground - COVER - CHAMBER_H);
			if (top < lowest) {
				return Optional.empty();
			}
			int floorY = top - context.random().nextInt(Math.min(12, top - lowest + 1));
			Holder<Biome> biome = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(ground), QuartPos.fromBlock(z));
			WindDragon.Element element = elementUnder(biome);
			BlockPos floor = new BlockPos(x, floorY, z);
			long seed = context.random().nextLong();
			// (the structure is found by the surface, the chamber is built far below it)
			return Optional.of(new GenerationStub(new BlockPos(x, ground, z), builder -> builder.addPiece(new LairPiece(floor, element, seed))));
		}

		@Override
		public StructureType<?> type() {
			return LAIR;
		}
	}

	public static final class LairPiece extends StructurePiece {
		private final BlockPos floor;
		private final WindDragon.Element element;
		private final long seed;

		LairPiece(BlockPos floor, WindDragon.Element element, long seed) {
			super(LAIR_PIECE, 0, new BoundingBox(floor.getX() - CHAMBER_R - TUNNEL_LEN - 4, floor.getY() - 4, floor.getZ() - CHAMBER_R - TUNNEL_LEN - 4,
				floor.getX() + CHAMBER_R + TUNNEL_LEN + 4, floor.getY() + CHAMBER_H + (int) (TUNNEL_LEN * TUNNEL_RISE) + 6,
				floor.getZ() + CHAMBER_R + TUNNEL_LEN + 4));
			this.floor = floor;
			this.element = element;
			this.seed = seed;
		}

		LairPiece(CompoundTag tag) {
			super(LAIR_PIECE, tag);
			this.floor = BlockPos.of(tag.getLongOr("floor", 0L));
			this.element = WindDragon.Element.valueOf(tag.getStringOr("element", "STORM"));
			this.seed = tag.getLongOr("seed", 0L);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putLong("floor", this.floor.asLong());
			tag.putString("element", this.element.name());
			tag.putLong("seed", this.seed);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource chunkRandom, BoundingBox box,
				ChunkPos chunk, BlockPos reference) {
			RandomSource random = RandomSource.create(this.seed);
			int cx = this.floor.getX(), cy = this.floor.getY(), cz = this.floor.getZ();
			double mid = cy + CHAMBER_H * 0.45;
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int x = cx - CHAMBER_R - 2; x <= cx + CHAMBER_R + 2; x++) {
				for (int z = cz - CHAMBER_R - 2; z <= cz + CHAMBER_R + 2; z++) {
					for (int y = cy - 2; y <= cy + CHAMBER_H + 2; y++) {
						p.set(x, y, z);
						if (!box.isInside(p)) {
							continue;
						}
						double dx = (x - cx) / (double) CHAMBER_R, dz = (z - cz) / (double) CHAMBER_R;
						double dy = (y - mid) / (CHAMBER_H * 0.6);
						double r = Math.sqrt(dx * dx + dz * dz + dy * dy);
						if (y >= cy && r <= 1.0) {
							dig(level, p);
						} else if (y == cy - 1 && dx * dx + dz * dz <= 1.0) {
							level.setBlock(p, floorBlock(random), Block.UPDATE_CLIENTS);
						} else if (r <= 1.0 + 1.6 / CHAMBER_R && !level.getFluidState(p).isEmpty()) {
							// (water or lava against the dome becomes stone, so it does not run in)
							level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			// the tunnel, climbing toward the surface
			double yaw = random.nextDouble() * Math.PI * 2.0;
			for (int s = CHAMBER_R - 3; s <= TUNNEL_LEN + CHAMBER_R; s++) {
				bore(level, box, cx + Math.cos(yaw) * s, cy + 1.5 + (s - CHAMBER_R + 3) * TUNNEL_RISE, cz + Math.sin(yaw) * s);
			}
			// the clutch: a barrel in the middle with its eggs, on a low bed of hay
			BlockPos clutch = this.floor;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					this.put(level, box, clutch.offset(dx, -1, dz), Blocks.HAY_BLOCK.defaultBlockState());
				}
			}
			this.put(level, box, clutch, Blocks.BARREL.defaultBlockState());
			if (box.isInside(clutch) && level.getBlockEntity(clutch) instanceof Container barrel) {
				for (int i = 0; i < CLUTCH_START; i++) {
					barrel.setItem(i, DragonEggs.egg(species(this.element)));
				}
			}
			// the hoard: a chest against the wall and gold about the floor
			double a = random.nextDouble() * Math.PI * 2.0;
			BlockPos chest = BlockPos.containing(cx + Math.cos(a) * (CHAMBER_R - 2.5), cy, cz + Math.sin(a) * (CHAMBER_R - 2.5));
			this.createChest(level, box, random, chest, HOARD, Blocks.CHEST.defaultBlockState());
			for (int i = 0; i < GOLD_PILES; i++) {
				double b = random.nextDouble() * Math.PI * 2.0, d = 3.0 + random.nextDouble() * (CHAMBER_R - 5.0);
				BlockPos at = BlockPos.containing(cx + Math.cos(b) * d, cy, cz + Math.sin(b) * d);
				if (box.isInside(at) && level.getBlockState(at).isAir() && !at.equals(chest)) {
					level.setBlock(at, (random.nextInt(3) == 0 ? Blocks.GOLD_BLOCK : Blocks.RAW_GOLD_BLOCK).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
			// the guard, where the chunk that holds the clutch is made
			if (box.isInside(clutch.above(2))) {
				EntityType<? extends WindDragon> type = guardType(this.element);
				WindDragon guard = type == null ? null : type.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
				if (guard != null) {
					guard.snapTo(cx + 0.5, cy + 1.0, cz + 2.5, random.nextFloat() * 360.0F, 0.0F);
					guard.finalizeSpawn(level, level.getCurrentDifficultyAt(clutch), EntitySpawnReason.STRUCTURE, null);
					guard.lair = clutch;
					guard.nested = true;
					guard.setPersistenceRequired();
					level.addFreshEntity(guard);
				}
			}
		}

		private BlockState floorBlock(RandomSource random) {
			return (switch (this.element) {
				case FIRE -> random.nextInt(8) == 0 ? Blocks.MAGMA_BLOCK : random.nextBoolean() ? Blocks.BLACKSTONE : Blocks.SMOOTH_BASALT;
				case FROST -> random.nextInt(8) == 0 ? Blocks.BLUE_ICE : random.nextBoolean() ? Blocks.SNOW_BLOCK : Blocks.PACKED_ICE;
				case ACID -> random.nextInt(3) == 0 ? Blocks.ROOTED_DIRT : random.nextBoolean() ? Blocks.MOSS_BLOCK : Blocks.MUD;
				default -> random.nextBoolean() ? Blocks.SAND : Blocks.TUFF;
			}).defaultBlockState();
		}

		private static void dig(WorldGenLevel level, BlockPos p) {
			BlockState s = level.getBlockState(p);
			if (!s.is(Blocks.BEDROCK) && !s.hasBlockEntity()) {
				level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		private static void bore(WorldGenLevel level, BoundingBox box, double tx, double ty, double tz) {
			int r = (int) Math.ceil(TUNNEL_R) + 1;
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int x = (int) Math.floor(tx) - r; x <= tx + r; x++) {
				for (int y = (int) Math.floor(ty) - r; y <= ty + r; y++) {
					for (int z = (int) Math.floor(tz) - r; z <= tz + r; z++) {
						p.set(x, y, z);
						if (!box.isInside(p)) {
							continue;
						}
						double d = Math.sqrt((x + 0.5 - tx) * (x + 0.5 - tx) + (y + 0.5 - ty) * (y + 0.5 - ty) * 1.4 + (z + 0.5 - tz) * (z + 0.5 - tz));
						if (d <= TUNNEL_R) {
							dig(level, p);
						} else if (d <= TUNNEL_R + 1.0 && !level.getFluidState(p).isEmpty()) {
							level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
		}

		private void put(WorldGenLevel level, BoundingBox box, BlockPos p, BlockState state) {
			if (box.isInside(p)) {
				level.setBlock(p, state, Block.UPDATE_CLIENTS);
			}
		}
	}
}
