package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * What's changed in a past day reaches today (Andy's pick, 2026-12-29: "Where the ground is still the same as it was that day, your
 * change shows up now too. You could wreck your own base, for good"). It's noted while the day is open, and happens once the last
 * visitor has left it ({@link #end}): every day from that one on has the change, up to the first where something else had been done
 * there; if there's none, so has today.
 * <ul>
 * <li>A chest or machine with something in it today is never touched, and what's put in one there doesn't come along: only signs,
 * banners and heads keep what they say.</li>
 * <li>New blocks of gold and the like ({@link #STAYS}) stay in the past, or a trip would double them.</li>
 * <li>Today's land is changed as it can be loaded, a little at a time; what's still to be done outlives a restart ({@code due.dat}).</li>
 * </ul>
 */
public final class PastChanges {
	private static final TagKey<Block> STAYS = TagKey.create(Registries.BLOCK, JaymosPowers.id("past_stays_past"));
	// ---- tuning ----
	/** The most blocks one visit can change that reach further than the visit. */
	private static final int MOST = 60_000;
	/** How often today's land is seen to (ticks), how many blocks at a time, how often a block somebody stands in is tried, and how many chunks are fetched ahead. */
	private static final int EVERY = 2, AT_ONCE = 192, TRIES = 300, AHEAD = 6;

	/** A block that was {@code was} as the day was opened, and is {@code now}; {@code holder}: what it holds or says. */
	private static final class Change {
		final BlockState was;
		BlockState now;
		@Nullable CompoundTag holder;

		Change(BlockState was, BlockState now) {
			this.was = was;
			this.now = now;
		}
	}

	/** What today's chunk is still to be given; heights are the Overworld level's own. */
	private static final class Due {
		final long chunk;
		final List<PastStore.Change> changes;
		int tries;

		Due(long chunk, List<PastStore.Change> changes) {
			this.chunk = chunk;
			this.changes = changes;
		}
	}

	private static final List<Map<Long, Map<BlockPos, Change>>> OPEN = List.of(new HashMap<>(), new HashMap<>());
	private static final int[] MANY = new int[2];
	private static final Deque<Due> DUE = new ArrayDeque<>();
	private static boolean unsaved;

	private PastChanges() {
	}

	static void init() {
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			int slot = PastVisits.LEVELS.indexOf(level.dimension());
			if (slot >= 0) {
				holders(level, chunk, OPEN.get(slot).get(chunk.getPos().pack()));
			}
		});
	}

	/** The block at {@code pos} in {@code chunk} is about to be {@code to} (called for every one that's set, so most leave at once). */
	public static void changing(LevelChunk chunk, BlockPos pos, BlockState to) {
		if (!PastVisits.any() || !(chunk.getLevel() instanceof ServerLevel level)) {
			return;
		}
		int slot = PastVisits.LEVELS.indexOf(level.dimension());
		if (slot < 0 || !level.getServer().isSameThread() || !PastDays.found(chunk.getPos().pack(), PastVisits.day(slot))) {
			return;
		}
		Map<BlockPos, Change> here = OPEN.get(slot).computeIfAbsent(chunk.getPos().pack(), k -> new HashMap<>());
		Change known = here.get(pos);
		if (known != null) {
			known.now = to;
			known.holder = null;
		} else if (MANY[slot] < MOST) {
			BlockState was = chunk.getBlockState(pos);
			if (was != to) {
				MANY[slot]++;
				here.put(pos.immutable(), new Change(was, to));
			}
		}
	}

	/** How many blocks that stood in {@code level}, a day gone by, have been wrecked there: gone, or something else now. */
	public static int wrecked(ServerLevel level) {
		int slot = PastVisits.LEVELS.indexOf(level.dimension()), many = 0;
		if (slot >= 0) {
			for (Map<BlockPos, Change> chunk : OPEN.get(slot).values()) {
				for (Change change : chunk.values()) {
					many += !change.was.isAir() && change.was.getFluidState().isEmpty() && counts(change.was, change.now) ? 1 : 0;
				}
			}
		}
		return many;
	}

	/** Whether {@code was} turning into {@code now} was somebody's doing, and is more than one block's own workings. */
	static boolean counts(BlockState was, BlockState now) {
		if (now.is(Blocks.MOVING_PISTON) || was.is(Blocks.MOVING_PISTON) || was.is(now.getBlock())) {
			return false;
		}
		FluidState then = was.getFluidState(), fluid = now.getFluidState();
		// (a bucket poured or filled; what flows from it flows by itself today)
		return !PastDays.weather(was, now) || fluid.isSource() != then.isSource();
	}

	private static void holders(ServerLevel level, LevelChunk chunk, @Nullable Map<BlockPos, Change> here) {
		if (here == null) {
			return;
		}
		for (Map.Entry<BlockPos, Change> one : here.entrySet()) {
			BlockEntity holder = one.getValue().now.hasBlockEntity() ? chunk.getBlockEntities().get(one.getKey()) : null;
			if (holder != null) {
				one.getValue().holder = holder.saveWithFullMetadata(level.registryAccess());
			}
		}
	}

	/** What had been done in a day by some moment: each block that had been changed, as it was then. */
	record Mark(Map<BlockPos, BlockState> then) {
	}

	static Mark mark(int slot) {
		Map<BlockPos, BlockState> then = new HashMap<>();
		OPEN.get(slot).values().forEach(here -> here.forEach((pos, change) -> then.put(pos, change.now)));
		return new Mark(then);
	}

	/** Whatever has been done since {@code before} within {@code wide} of {@code round} is undone. */
	static void undo(ServerLevel level, int slot, Mark before, BlockPos round, int wide) {
		Map<BlockPos, BlockState> back = new HashMap<>();
		OPEN.get(slot).values().forEach(here -> here.forEach((pos, change) -> {
			BlockState then = before.then.getOrDefault(pos, change.was);
			if (change.now != then && pos.distManhattan(round) <= wide * 2) {
				back.put(pos, then);
			}
		}));
		back.forEach((pos, then) -> level.setBlock(pos, then, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
	}

	/** The block at {@code pos} was only put there for a while: it stays in its day. */
	static void unnote(ServerLevel level, BlockPos pos) {
		int slot = PastVisits.LEVELS.indexOf(level.dimension());
		Map<BlockPos, Change> here = slot < 0 ? null : OPEN.get(slot).get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
		if (here != null && here.remove(pos) != null) {
			MANY[slot]--;
		}
	}

	/** As if nothing had been done there: the day in world {@code slot} goes back to how it was. */
	static void forget(int slot) {
		OPEN.get(slot).clear();
		MANY[slot] = 0;
	}

	/** The last visitor has left {@code day}: what they did there reaches the days after it. */
	static void end(int slot, int day, ServerLevel past, ServerLevel home, boolean stopping) {
		int up = PastLand.shift(home) << 4, today = PastDays.today();
		for (Map.Entry<Long, Map<BlockPos, Change>> one : OPEN.get(slot).entrySet()) {
			long chunk = one.getKey();
			LevelChunk loaded = past.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
			if (loaded != null) {
				holders(past, loaded, one.getValue());
			}
			Map<Integer, List<PastStore.Change>> sections = new HashMap<>();
			one.getValue().forEach((pos, change) -> {
				if (counts(change.was, change.now)) {
					CompoundTag holder = change.holder;
					if (holder != null) {
						holder = holder.copy();
						holder.putInt("y", pos.getY() + up);
					}
					sections.computeIfAbsent(SectionPos.blockToSectionCoord(pos.getY() + up), k -> new ArrayList<>())
						.add(new PastStore.Change(pos.above(up), change.was, change.now, holder));
				}
			});
			sections.forEach((section, changes) -> {
				var reach = PastDays.change(chunk, section, day, changes);
				if (stopping) {
					// (nothing is left to do it later)
					due(chunk, reach.join());
				} else {
					reach.thenAcceptAsync(all -> due(chunk, all), home.getServer());
				}
			});
		}
		forget(slot);
		JaymosPowers.LOGGER.info("Day {} is left; what was done there goes on to day {}", day, today);
	}

	private static void due(long chunk, List<PastStore.Change> changes) {
		if (!changes.isEmpty()) {
			DUE.add(new Due(chunk, new ArrayList<>(changes)));
			unsaved = true;
		}
	}

	// ---------------------------------------------------------------- today

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		if (DUE.isEmpty()) {
			if (unsaved) {
				save();
			}
			return;
		}
		if (unsaved && server.getTickCount() % 20 == 0) {
			save();
		}
		ServerLevel home = server.overworld();
		Due due = null;
		LevelChunk chunk = null;
		int ahead = 0;
		for (Due next : DUE) {
			int x = ChunkPos.getX(next.chunk), z = ChunkPos.getZ(next.chunk);
			if (chunk == null) {
				due = next;
				chunk = home.getChunkSource().getChunkNow(x, z);
			}
			if (server.getTickCount() % 20 == 0) {
				home.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, new ChunkPos(x, z), 1);
			}
			if (++ahead >= AHEAD) {
				break;
			}
		}
		if (chunk == null) {
			return;
		}
		List<PastStore.Change> done = new ArrayList<>();
		int left = AT_ONCE;
		for (Iterator<PastStore.Change> it = due.changes.iterator(); it.hasNext() && left-- > 0;) {
			PastStore.Change change = it.next();
			if (reaches(home, chunk, change)) {
				if (due.tries < TRIES && !change.now().getCollisionShape(home, change.pos()).isEmpty()
					&& !home.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(change.pos())).isEmpty()) {
					continue;
				}
				PastDays.keep(home, chunk, change.pos().getY());
				home.setBlock(change.pos(), change.now(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
				if (change.holder() != null) {
					says(home, change);
				}
				home.sendParticles(ParticleTypes.REVERSE_PORTAL, change.pos().getX() + 0.5, change.pos().getY() + 0.5, change.pos().getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
				done.add(change);
			}
			it.remove();
		}
		// (what hangs on them hears of it once they're all there: a door is two)
		for (PastStore.Change change : done) {
			BlockState now = home.getBlockState(change.pos());
			now.updateNeighbourShapes(home, change.pos(), Block.UPDATE_CLIENTS);
			home.updateNeighborsAt(change.pos(), now.getBlock());
			if (!now.getFluidState().isEmpty()) {
				home.scheduleTick(change.pos(), now.getFluidState().getType(), now.getFluidState().getType().getTickDelay(home));
			}
		}
		due.tries++;
		unsaved |= !done.isEmpty();
		DUE.remove(due);
		if (!due.changes.isEmpty()) {
			DUE.add(due);
		} else {
			unsaved = true;
		}
	}

	/** Whether {@code change} can still be made today. Either way the days before today have a copy of their own from here on. */
	private static boolean reaches(ServerLevel home, LevelChunk chunk, PastStore.Change change) {
		PastDays.keep(home, chunk, change.pos().getY());
		if (!PastDays.weather(change.was(), chunk.getBlockState(change.pos())) || change.now().is(STAYS)) {
			return false;
		}
		BlockEntity holder = chunk.getBlockEntities().get(change.pos());
		return holder == null || holder instanceof SignBlockEntity || holder instanceof BannerBlockEntity || holder instanceof SkullBlockEntity || change.was().is(BlockTags.BEDS)
			|| holder instanceof Container box && box.isEmpty();
	}

	private static void says(ServerLevel home, PastStore.Change change) {
		BlockEntity there = BlockEntity.loadStatic(change.pos(), change.now(), change.holder(), home.registryAccess());
		if (there instanceof SignBlockEntity || there instanceof BannerBlockEntity || there instanceof SkullBlockEntity) {
			home.setBlockEntity(there);
			home.getChunkSource().blockChanged(change.pos());
		}
	}

	// ---------------------------------------------------------------- what's still to be done

	private static Path file() {
		return PastDays.folder().resolve("due.dat");
	}

	static void open() {
		DUE.clear();
		unsaved = false;
		if (!Files.isRegularFile(file())) {
			return;
		}
		try {
			for (var one : NbtIo.readCompressed(file(), NbtAccounter.unlimitedHeap()).getListOrEmpty("due")) {
				if (one instanceof CompoundTag tag) {
					List<PastStore.Change> changes = new ArrayList<>();
					for (var each : tag.getListOrEmpty("changes")) {
						if (each instanceof CompoundTag change) {
							changes.add(new PastStore.Change(BlockPos.of(change.getLongOr("at", 0L)), NbtUtils.readBlockState(BuiltInRegistries.BLOCK, change.getCompoundOrEmpty("was")),
								NbtUtils.readBlockState(BuiltInRegistries.BLOCK, change.getCompoundOrEmpty("now")), change.getCompound("holder").orElse(null)));
						}
					}
					DUE.add(new Due(tag.getLongOr("chunk", 0L), changes));
				}
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("What was still to reach today from the past can't be read", e);
		}
	}

	static void shut() {
		if (unsaved) {
			save();
		}
		DUE.clear();
		forget(0);
		forget(1);
	}

	private static void save() {
		unsaved = false;
		try {
			if (DUE.isEmpty()) {
				Files.deleteIfExists(file());
				return;
			}
			ListTag all = new ListTag();
			for (Due due : DUE) {
				ListTag changes = new ListTag();
				for (PastStore.Change change : due.changes) {
					CompoundTag tag = new CompoundTag();
					tag.putLong("at", change.pos().asLong());
					tag.put("was", NbtUtils.writeBlockState(change.was()));
					tag.put("now", NbtUtils.writeBlockState(change.now()));
					if (change.holder() != null) {
						tag.put("holder", change.holder());
					}
					changes.add(tag);
				}
				CompoundTag tag = new CompoundTag();
				tag.putLong("chunk", due.chunk);
				tag.put("changes", changes);
				all.add(tag);
			}
			CompoundTag tag = new CompoundTag();
			tag.put("due", all);
			Path fresh = file().resolveSibling("due.new");
			NbtIo.writeCompressed(tag, fresh);
			Files.move(fresh, file(), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't note what's still to reach today from the past", e);
		}
	}

	/** Whether everything has reached today that was going to. */
	static boolean settled() {
		return DUE.isEmpty();
	}
}
