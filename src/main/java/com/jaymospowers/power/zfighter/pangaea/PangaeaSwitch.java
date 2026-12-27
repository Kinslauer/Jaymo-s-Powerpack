package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.mixin.PangaeaChunkMapAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntitiesAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntityManagerAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaLevelAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaSectionsAccessor;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Puts the joined land in the Overworld's place, and the old land back. What's somebody's is found first ({@link PangaeaLived});
 * then everyone leaves the Overworld for as long as it takes its chunks to be put away; then, in one tick and with everything
 * written down, the disk is looked at in the other place ({@link PangaeaJoined}); then everyone comes back to where they stood.
 * <p>
 * A chunk that something holds loaded through all this can't be changed under it, so it counts as kept.
 */
final class PangaeaSwitch {
	/** How long the Overworld has to put its chunks away before what's left counts as held (ticks). */
	private static final int PATIENCE = 1200;
	/** And how long at least, so chunks just left are gone too. */
	private static final int LEAST = 40;
	/** What's kept has this much of its own country round it, untouched (chunks). */
	private static final int WIDER = 2;

	private static @Nullable PangaeaSwitch going;

	private final boolean back;
	private final List<World> worlds;
	private final Map<UUID, Vec3> stood = new HashMap<>();
	private @Nullable CompletableFuture<LongOpenHashSet> finding;
	private LongOpenHashSet kept = new LongOpenHashSet();
	private int waited;

	private PangaeaSwitch(boolean back, List<World> worlds) {
		this.back = back;
		this.worlds = worlds;
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			PangaeaSwitch now = going;
			if (now != null && now.tick(server)) {
				going = null;
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> going = null);
	}

	static boolean busy() {
		return going != null;
	}

	/** The lands join, {@code worlds} with the Overworld. */
	static void join(MinecraftServer server, List<World> worlds) {
		PangaeaSwitch next = new PangaeaSwitch(false, List.copyOf(worlds));
		next.finding = PangaeaLived.find(server);
		going = next;
	}

	/** The old land comes back. What was built on the joined land stays on the disk, set aside. */
	static void undo() {
		going = new PangaeaSwitch(true, List.of());
	}

	/** Whether it's done. */
	private boolean tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (this.finding != null) {
			if (!this.finding.isDone()) {
				return false;
			}
			try {
				this.kept = PangaeaKept.widened(this.finding.join(), WIDER);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.error("The lands can't join: what's lived in couldn't be found", e);
				return true;
			}
			this.finding = null;
			for (long chunk : ((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$visible().keySet()) {
				net.minecraft.world.level.chunk.LevelChunk there = level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
				if (there != null && there.getInhabitedTime() >= PangaeaLived.LIVED) {
					this.kept.add(chunk);
				}
			}
		}
		ServerLevel aside = server.getLevel(Pangaea.TRIAL);
		for (ServerPlayer player : List.copyOf(level.players())) {
			this.stood.putIfAbsent(player.getUUID(), player.position());
			player.stopRiding();
			player.teleportTo(aside, 0.5, 200.0, 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		}
		for (UUID id : this.stood.keySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null && player.level() == aside) {
				// (held up there till it's done)
				player.setDeltaMovement(Vec3.ZERO);
				player.resetFallDistance();
				player.teleportTo(aside, 0.5, 200.0, 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
			}
		}
		this.waited++;
		LongOpenHashSet held = this.held(level);
		if (this.waited < LEAST || !held.isEmpty() && this.waited < PATIENCE) {
			return false;
		}
		if (this.back && !held.isEmpty()) {
			JaymosPowers.LOGGER.error("The old land can't come back while {} chunks of the joined land are held loaded, such as {}", held.size(),
				new ChunkPos(ChunkPos.getX(held.iterator().nextLong()), ChunkPos.getZ(held.iterator().nextLong())));
			this.home(server, level, false);
			return true;
		}
		boolean done = this.turn(server, level, held);
		this.home(server, level, done);
		return true;
	}

	/** The chunks still loaded that the land would change under. */
	private LongOpenHashSet held(ServerLevel level) {
		PangaeaChunkMapAccessor map = (PangaeaChunkMapAccessor) level.getChunkSource().chunkMap;
		LongOpenHashSet out = new LongOpenHashSet(map.jaymospowers$visible().keySet());
		out.addAll(map.jaymospowers$unloading().keySet());
		PangaeaJoined joined = PangaeaJoined.now();
		out.removeIf(this.back ? chunk -> joined == null || !joined.remade(chunk) : this.kept::contains);
		return out;
	}

	private boolean turn(MinecraftServer server, ServerLevel level, LongOpenHashSet held) {
		// all of it down on the disk, and nothing left waiting to be written, before the disk is looked at in another place
		if (!server.saveEverything(true, true, true)) {
			JaymosPowers.LOGGER.error("The lands were left as they are: the world couldn't be saved first");
			return false;
		}
		PangaeaJoined last = PangaeaJoined.last();
		PangaeaJoined next;
		if (this.back) {
			next = last.over();
		} else {
			this.kept.addAll(held);
			this.kept.trim();
			BlockPos middle = this.stood.isEmpty() ? level.getRespawnData().pos() : BlockPos.containing(this.stood.values().iterator().next());
			int round = last == null ? 1 : last.round() + 1;
			next = new PangaeaJoined(round, true, level.getSeed() + 6007L * round, middle.getX(), middle.getZ(), this.worlds, new PangaeaKept(this.kept));
		}
		try {
			PangaeaJoined.set(server, next);
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("The lands were left as they are: it couldn't be written down", e);
			return false;
		}
		forget(level, next);
		JaymosPowers.LOGGER.info("The Overworld is {}: {} chunks kept ({} of them because they were held), after {} ticks", this.back ? "the old land again" : "the joined land",
			next.kept().chunks().size(), held.size(), this.waited);
		return true;
	}

	/** What the level remembers of chunks that lie elsewhere on the disk now. */
	private static void forget(ServerLevel level, PangaeaJoined joined) {
		((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$kinds().clear();
		PangaeaSectionsAccessor places = (PangaeaSectionsAccessor) level.getPoiManager();
		for (LongIterator it = places.jaymospowers$sections().keySet().iterator(); it.hasNext();) {
			long section = it.nextLong();
			if (joined.remade(ChunkPos.pack(SectionPos.x(section), SectionPos.z(section)))) {
				it.remove();
			}
		}
		places.jaymospowers$read().removeIf(joined::remade);
		if (((PangaeaEntityManagerAccessor) ((PangaeaLevelAccessor) level).jaymospowers$entities()).jaymospowers$storage() instanceof PangaeaEntitiesAccessor entities) {
			entities.jaymospowers$empty().clear();
		}
	}

	/** Everyone back where they stood: on top of the ground there, if it isn't the ground they left. */
	private void home(MinecraftServer server, ServerLevel level, boolean changed) {
		for (Map.Entry<UUID, Vec3> was : this.stood.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(was.getKey());
			if (player == null) {
				continue;
			}
			Vec3 at = was.getValue();
			PangaeaJoined joined = PangaeaJoined.last();
			BlockPos pos = BlockPos.containing(at);
			if (changed && joined != null && joined.remade(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4))) {
				level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
				at = new Vec3(at.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) + 1.0, at.z);
			}
			player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
			player.resetFallDistance();
		}
	}
}
