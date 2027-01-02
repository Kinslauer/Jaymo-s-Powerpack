package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer's tower (Andy, 2026-12-03: "a workshop somewhere in the world"; picked: Moog's Voyager Structures'
 * cartographer tower, "yes one per world"). The first time it's asked for, a site is sought {@link #SITE_MIN}-{@link #SITE_MAX}
 * blocks from the world's spawn, on dry land in the Overworld and clear of any town, and Moog's own tower is placed there a
 * chunk a tick, as world generation would place it ({@link GrandSeats#generate}), and entered in its chunks as a structure.
 * Then it's fitted out as his: the crafting table in the ground-floor bench room becomes a Future Workbench, the upstairs
 * cartography table a Rig Forge, and the mapmaker who comes with the tower is sent off. Jaymo's Powers keeps a copy of him at
 * {@link #post} by day ({@code TinkererVisits}), hands out {@link #chart}s to it on the road, and wakes the "Fresh off the bench"
 * start at {@link #wake}. Without Moog's Voyager Structures there is no tower.
 */
public final class TinkererTower {
	// ================================================================================================================
	// Tuning
	// ================================================================================================================
	/** Moog's tower. */
	public static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath("mvs", "cartographer_tower");
	/** How far from the world's spawn it may stand (blocks). */
	public static final int SITE_MIN = 400, SITE_MAX = 800;
	/** How far it keeps from any town (blocks). */
	public static final double TOWN_CLEAR = 128.0;
	/** How long a tick may spend looking for a site (ms), and how long the life-story start may (ms). */
	public static final long LOOK_MS = 15L, LOOK_NOW_MS = 4000L;
	/** Ticks of looking without a site before it gives up until it's asked for again (an ocean world, say). */
	public static final int LOOK_TICKS = 1200;
	/** How long the mapmaker who comes with it is looked for, to be sent off (ticks). */
	public static final int CLEAR_TICKS = 400;
	/** In the tower's own blocks (before it's turned): his post, beside his bench in the ground-floor bench room. */
	static final BlockPos POST = new BlockPos(10, 2, 13);
	/** Where the "Fresh off the bench" start wakes (the bench room's floor). */
	static final BlockPos WAKE = new BlockPos(11, 2, 10);
	/** The crafting table that becomes his Future Workbench. */
	static final BlockPos BENCH = new BlockPos(9, 2, 14);
	/** The upstairs cartography table that becomes his Rig Forge. */
	static final BlockPos FORGE = new BlockPos(8, 23, 10);
	static final Identifier FUTURE_WORKBENCH = Identifier.fromNamespaceAndPath("jaymospowers", "future_workbench");
	static final Identifier RIG_FORGE = Identifier.fromNamespaceAndPath("jaymospowers", "rig_forge");

	/** The world's tower: the chunk it starts in, whether it's all placed, and its spots (in the level) once it is. */
	public record Tower(long chunk, boolean done, BlockPos post, BlockPos wake, BlockPos centre) {
		static final Codec<Tower> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("chunk").forGetter(Tower::chunk),
			Codec.BOOL.fieldOf("done").forGetter(Tower::done),
			BlockPos.CODEC.fieldOf("post").forGetter(Tower::post),
			BlockPos.CODEC.fieldOf("wake").forGetter(Tower::wake),
			BlockPos.CODEC.fieldOf("centre").forGetter(Tower::centre)
		).apply(i, Tower::new));
	}

	/** On the Overworld: the world's one tower (none until one is asked for). */
	public static final AttachmentType<Tower> TOWER = AttachmentRegistry.create(JaymosKingdoms.id("tinkerer_tower"),
		builder -> builder.persistent(Tower.CODEC));

	/** A tower being placed: its start, its chunks, and how many are done. */
	private record Job(StructureStart start, List<ChunkPos> chunks, int[] next) {
	}

	private static boolean wanted;
	private static @Nullable Job job;
	private static @Nullable BoundingBox clearing;
	private static long clearUntil;
	private static int looked;

	private TinkererTower() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TinkererTower::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			wanted = false;
			job = null;
			clearing = null;
		});
	}

	// ---- for Jaymo's Powers (by reflection) ----------------------------------------------------------------------------

	/** Where his copy stands at the tower, once it's built; null before. */
	public static @Nullable BlockPos post(MinecraftServer server) {
		Tower t = tower(server);
		return t != null && t.done() ? t.post() : null;
	}

	/** Sets the building going, if the tower isn't up (he's on the road, and will want to point the way to it). */
	public static void want(MinecraftServer server) {
		Tower t = tower(server);
		if (t == null || !t.done()) {
			wanted = true;
		}
	}

	/** The "Fresh off the bench" start: the tower is built now if it isn't (a moment's wait), and where to wake in it; null with no tower. */
	public static @Nullable BlockPos wake(MinecraftServer server) {
		ServerLevel level = server.overworld();
		Tower t = tower(server);
		if (t == null || !t.done()) {
			if (job == null && !resume(level) && !look(level, LOOK_NOW_MS)) {
				return null;
			}
			while (job != null) {
				placeNext(level);
			}
			t = tower(server);
		}
		return t != null && t.done() ? t.wake() : null;
	}

	/** A chart to the tower for {@code player} (named, marked); empty until it's built. */
	public static ItemStack chart(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Tower t = tower(server);
		if (t == null || !t.done()) {
			wanted = true;
			return ItemStack.EMPTY;
		}
		ServerLevel level = server.overworld();
		ItemStack map = MapItem.create(level, t.centre().getX(), t.centre().getZ(), (byte) 2, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, t.centre(), "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.tinkerer_chart"));
		return map;
	}

	// ---- the building ----------------------------------------------------------------------------------------------

	private static @Nullable Tower tower(MinecraftServer server) {
		return server.overworld().getAttached(TOWER);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (job != null) {
			if (landReady(level, job)) {
				placeNext(level);
			}
		} else if (wanted) {
			Tower t = tower(server);
			if (t != null && t.done()) {
				wanted = false;
			} else if (!resume(level) && !look(level, LOOK_MS) && ++looked > LOOK_TICKS) {
				JaymosKingdoms.LOGGER.info("No site found for the Tinkerer's tower; looking again when he's next asked for it");
				wanted = false;
				looked = 0;
			}
		}
		if (clearing != null && server.getTickCount() % 20 == 0) {
			clear(level, clearing);
			if (level.getGameTime() > clearUntil) {
				clearing = null;
			}
		}
	}

	private static Holder.@Nullable Reference<Structure> structure(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ResourceKey.create(Registries.STRUCTURE, STRUCTURE)).orElse(null);
	}

	/** A site chosen before a restart: the same start again (it's made from the world's seed), and placed from the first chunk. */
	private static boolean resume(ServerLevel level) {
		Tower t = tower(level.getServer());
		Holder.Reference<Structure> holder = structure(level);
		if (t == null || t.done() || holder == null) {
			return false;
		}
		StructureStart start = GrandSeats.generate(level, holder, ChunkPos.unpack(t.chunk()));
		if (start == null) {
			level.removeAttached(TOWER);
			return false;
		}
		begin(start);
		return true;
	}

	/** Tries sites for up to {@code ms}; true once one is taken (and its placing begun). */
	private static boolean look(ServerLevel level, long ms) {
		Holder.Reference<Structure> holder = structure(level);
		if (holder == null) {
			wanted = false;
			return false;
		}
		BlockPos spawn = level.getRespawnData().pos();
		RandomSource random = level.getRandom();
		long until = System.nanoTime() + ms * 1_000_000L;
		do {
			double angle = random.nextDouble() * Math.PI * 2.0, distance = SITE_MIN + random.nextDouble() * (SITE_MAX - SITE_MIN);
			ChunkPos chunk = ChunkPos.containing(BlockPos.containing(spawn.getX() + Math.cos(angle) * distance, 0, spawn.getZ() + Math.sin(angle) * distance));
			StructureStart start = GrandSeats.generate(level, holder, chunk);
			if (start == null || !EpicTowns.surface(level, start)) {
				continue;
			}
			BlockPos centre = start.getBoundingBox().getCenter();
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, centre);
			if (!level.getFluidState(top.below()).isEmpty() || Factions.near(level.getServer(), centre, TOWN_CLEAR) != null) {
				continue;
			}
			level.setAttached(TOWER, new Tower(chunk.pack(), false, BlockPos.ZERO, BlockPos.ZERO, centre));
			begin(start);
			JaymosKingdoms.LOGGER.info("The Tinkerer's tower is going up at {}", centre.toShortString());
			return true;
		} while (System.nanoTime() < until);
		return false;
	}

	private static void begin(StructureStart start) {
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> chunks = new ArrayList<>();
		for (int cx = SectionPos.blockToSectionCoord(box.minX()); cx <= SectionPos.blockToSectionCoord(box.maxX()); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(box.minZ()); cz <= SectionPos.blockToSectionCoord(box.maxZ()); cz++) {
				chunks.add(new ChunkPos(cx, cz));
			}
		}
		job = new Job(start, chunks, new int[] {0});
	}

	/** The next chunk of {@code j} and those round it are made; they're asked for if not, off the server thread, and another tick finds them there. */
	private static boolean landReady(ServerLevel level, Job j) {
		if (j.next()[0] >= j.chunks().size()) {
			return true;
		}
		ChunkPos chunk = j.chunks().get(j.next()[0]);
		if (Loaded.made(level, chunk.getMinBlockX() - 16, chunk.getMinBlockZ() - 16, chunk.getMaxBlockX() + 16, chunk.getMaxBlockZ() + 16)) {
			return true;
		}
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, 1);
		return false;
	}

	/** Places the next chunk of the tower (as world generation would) and enters it there; after the last, fits it out. */
	private static void placeNext(ServerLevel level) {
		Job j = job;
		Holder.Reference<Structure> holder = structure(level);
		Tower t = tower(level.getServer());
		if (j == null || holder == null || t == null) {
			job = null;
			return;
		}
		int i = j.next()[0]++;
		if (i < j.chunks().size()) {
			ChunkPos chunk = j.chunks().get(i);
			ChunkGenerator generator = level.getChunkSource().getGenerator();
			ChunkAccess access = level.getChunk(chunk.x(), chunk.z());
			j.start().placeInChunk(level, level.structureManager(), generator, level.getRandom(),
				new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(), chunk.getMaxBlockZ()),
				chunk);
			if (chunk.pack() == t.chunk()) {
				access.setStartForStructure(holder.value(), j.start());
			}
			access.addReferenceForStructure(holder.value(), t.chunk());
			access.markUnsaved();
			return;
		}
		job = null;
		finish(level, j.start(), t);
	}

	/** Fits the placed tower out as his and saves its spots. */
	private static void finish(ServerLevel level, StructureStart start, Tower t) {
		StructurePiece first = start.getPieces().getFirst();
		BlockPos centre = start.getBoundingBox().getCenter();
		BlockPos post = centre, wake = centre;
		if (first instanceof PoolElementStructurePiece base) {
			post = at(base, POST);
			wake = at(base, WAKE);
			swap(level, at(base, BENCH), FUTURE_WORKBENCH);
			swap(level, at(base, FORGE), RIG_FORGE);
		}
		level.setAttached(TOWER, new Tower(t.chunk(), true, post, wake, centre));
		clearing = start.getBoundingBox();
		clearUntil = level.getGameTime() + CLEAR_TICKS;
		clear(level, clearing);
		wanted = false;
		JaymosKingdoms.LOGGER.info("The Tinkerer's tower stands at {} (his post {})", centre.toShortString(), post.toShortString());
	}

	/** {@code local} (in the tower's own blocks) in the level: turned as the piece was, from where it was set. */
	private static BlockPos at(PoolElementStructurePiece base, BlockPos local) {
		return StructureTemplate.transform(local, Mirror.NONE, base.getRotation(), BlockPos.ZERO).offset(base.getPosition());
	}

	private static void swap(ServerLevel level, BlockPos pos, Identifier block) {
		Block b = BuiltInRegistries.BLOCK.getOptional(block).orElse(null);
		if (b == null || b == Blocks.AIR) {
			return;
		}
		BlockState state = b.defaultBlockState();
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}

	/** The mapmaker the tower comes with (Moog's villager piece), or any villager of the world's who isn't him, is sent off. */
	private static void clear(ServerLevel level, BoundingBox box) {
		for (Entity e : level.getEntitiesOfClass(AbstractVillager.class, AABB.of(box).inflate(2.0),
			v -> v.isAlive() && !v.entityTags().contains("jaymospowers_scientist") && !v.hasCustomName())) {
			e.discard();
		}
	}

	/** Whether the tower stands (for status). */
	public static Optional<BlockPos> standing(MinecraftServer server) {
		Tower t = tower(server);
		return t != null && t.done() ? Optional.of(t.centre()) : Optional.empty();
	}
}
