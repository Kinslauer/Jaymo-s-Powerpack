package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

/**
 * The arrival square in the future, kept the way an op left it. {@code /future start save [radius]} snapshots the
 * blocks and fixtures (item frames, armour stands, paintings) around the arrival point into the world's future folder;
 * whenever someone leaps into an empty future, the square is put back exactly as saved (stray mobs and the old fixtures
 * there are cleared first; dropped items, a player's corpse, vehicles and Butterfingers machines are left be). Until a
 * snapshot exists, the map's own signs and billboards there are taken down. Either waits until the square's entities
 * have loaded, so the fixtures already there are seen and not doubled.
 */
public final class FutureStart {
	/** The square's half-width around the arrival point, unless the save says otherwise. */
	static final int RADIUS = 24, MIN_RADIUS = 8, MAX_RADIUS = 64;
	/** Its height: the map's spawn sits at y 70. */
	static final int MIN_Y = 58, MAX_Y = 112;
	static final String FILE = "start.nbt";
	/** How long (server ticks) a restore waits for the square's entities to load before it's given up for this arrival. */
	static final int WAIT_MAX = 200;

	/** The server tick by which a waiting restore gives up, or -1 when none waits. */
	private static long waitUntil = -1;

	private FutureStart() {
	}

	static Path file(ServerLevel level) {
		return LosPerrito.dimensionFolder(level.getServer()).resolve(FILE);
	}

	static BoundingBox box(int radius) {
		return new BoundingBox(LosPerrito.spawnX() - radius, MIN_Y, LosPerrito.spawnZ() - radius,
			LosPerrito.spawnX() + radius, MAX_Y, LosPerrito.spawnZ() + radius);
	}

	/** {@code /future start save}: snapshot the square (stray mobs and dropped items aren't kept). */
	static int save(ServerLevel level, int radius) throws IOException {
		BoundingBox box = box(radius);
		prepare(level, box);
		for (Entity entity : entities(level, box)) {
			if (entity instanceof Enemy || entity instanceof ItemEntity) {
				entity.discard();
			}
		}
		StructureTemplate template = new StructureTemplate();
		BlockPos origin = new BlockPos(box.minX(), box.minY(), box.minZ());
		template.fillFromWorld(level, origin, new Vec3i(box.getXSpan(), box.getYSpan(), box.getZSpan()), true, List.of());
		CompoundTag tag = new CompoundTag();
		tag.putInt("radius", radius);
		tag.put("template", template.save(new CompoundTag()));
		Path file = file(level);
		Files.createDirectories(file.getParent());
		NbtIo.writeCompressed(tag, file);
		return box.getXSpan() * box.getYSpan() * box.getZSpan();
	}

	/** {@code /future start clear}: forget the snapshot. */
	static boolean clear(ServerLevel level) throws IOException {
		return Files.deleteIfExists(file(level));
	}

	/**
	 * Before the first arrival into an empty future: put the square back as saved, or take the map's signs down, now if
	 * its entities are in, else once they are ({@link #tick}).
	 */
	static void restore(ServerLevel level) {
		BoundingBox box = box(savedRadius(level));
		prepare(level, box);
		if (entitiesLoaded(level, box)) {
			waitUntil = -1;
			apply(level);
		} else {
			waitUntil = level.getServer().getTickCount() + WAIT_MAX;
		}
	}

	/** Every server tick: a waiting restore goes ahead once the square's entities are in. */
	static void tick(net.minecraft.server.MinecraftServer server) {
		if (waitUntil < 0) {
			return;
		}
		ServerLevel level = server.getLevel(Future.FUTURE);
		if (level == null) {
			waitUntil = -1;
			return;
		}
		if (entitiesLoaded(level, box(savedRadius(level)))) {
			waitUntil = -1;
			apply(level);
		} else if (server.getTickCount() > waitUntil) {
			waitUntil = -1;
			JaymosPowers.LOGGER.warn("The future's arrival square never finished loading its entities; not restored this time");
		}
	}

	private static int savedRadius(ServerLevel level) {
		Path file = file(level);
		if (!Files.isRegularFile(file)) {
			return RADIUS;
		}
		try {
			return Math.clamp(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getIntOr("radius", RADIUS), MIN_RADIUS, MAX_RADIUS);
		} catch (IOException | RuntimeException e) {
			return RADIUS;
		}
	}

	private static boolean entitiesLoaded(ServerLevel level, BoundingBox box) {
		for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
			for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
				if (!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.pack(cx, cz))) {
					return false;
				}
			}
		}
		return true;
	}

	private static void apply(ServerLevel level) {
		Path file = file(level);
		if (!Files.isRegularFile(file)) {
			stripSigns(level, box(RADIUS));
			return;
		}
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			int radius = Math.clamp(tag.getIntOr("radius", RADIUS), MIN_RADIUS, MAX_RADIUS);
			BoundingBox box = box(radius);
			StructureTemplate template = new StructureTemplate();
			template.load(level.holderLookup(Registries.BLOCK), tag.getCompoundOrEmpty("template"));
			prepare(level, box);
			for (Entity entity : entities(level, box)) {
				if (!kept(entity)) {
					entity.discard();
				}
			}
			BlockPos origin = new BlockPos(box.minX(), box.minY(), box.minZ());
			template.placeInWorld(level, origin, origin, new StructurePlaceSettings().setKnownShape(true), level.getRandom(), Block.UPDATE_CLIENTS);
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't restore the future's arrival square from {}", file, e);
		}
	}

	/** Load the square's chunks and let them decay first, so the ruins pass never runs over the saved square. */
	private static void prepare(ServerLevel level, BoundingBox box) {
		for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
			for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
				LevelChunk chunk = level.getChunk(cx, cz);
				if (!FutureRuins.done(chunk)) {
					FutureRuins.ruin(level, chunk);
				}
			}
		}
	}

	/** What a restore leaves where it lies: someone's things (dropped items, a player's corpse, vehicles, bought machines). */
	private static boolean kept(Entity entity) {
		return entity instanceof ItemEntity || entity instanceof net.minecraft.world.entity.vehicle.VehicleEntity
			|| com.jaymospowers.power.web.KitchenCompat.isPlayerCorpse(entity)
			|| com.jaymospowers.compat.ButterfingersFuture.NAMESPACE.equals(
				net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace());
	}

	private static List<Entity> entities(ServerLevel level, BoundingBox box) {
		return level.getEntitiesOfClass(Entity.class, AABB.of(box), entity -> !(entity instanceof Player));
	}

	/** No snapshot yet: the map's signs, hanging signs and map-art billboards around the arrival point come down. */
	private static void stripSigns(ServerLevel level, BoundingBox box) {
		prepare(level, box);
		List<BlockPos> signs = new ArrayList<>();
		for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
			for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
				for (BlockEntity entity : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (entity instanceof SignBlockEntity && box.isInside(entity.getBlockPos())) {
						signs.add(entity.getBlockPos());
					}
				}
			}
		}
		for (BlockPos pos : signs) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (Entity entity : entities(level, box)) {
			if (entity instanceof ItemFrame frame && frame.getFramedMapId(frame.getItem()) != null) {
				entity.discard();
			}
		}
	}
}
