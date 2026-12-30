package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.HomeMap;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.mixin.PangaeaChunkMapAccessor;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Landed;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * A world lost on the Far Shore after the lands have joined comes down on them as a new piece (Andy's pick), only ever where nobody has
 * been: on one of the Overworld's own pieces no part of which has been made yet, or, with none of those left, in the sea off the coast,
 * where it makes land. The Maw's two come the same way on lands that joined without them, and so do the Spared's two halves once it's lost. So nothing anybody built, or has so much as seen, is touched, and no ground has to be made twice.
 */
final class PangaeaLanding {
	private static final int LOOKS_EVERY = 100;
	/** After one that couldn't come down, this long till it's tried again (looking saves the whole world first). */
	private static final int WAITS = 24000;
	private static int notBefore;
	/** Which chunks have been made is being read off the disk, for this world. */
	private static @Nullable CompletableFuture<LongArrayList> reading;
	private static @Nullable World coming;

	private PangaeaLanding() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			reading = null;
			coming = null;
			notBefore = 0;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOKS_EVERY == 0) {
				tick(server);
			}
		});
	}

	/** The next world that's lost out there, or cut out of the Maw, and hasn't come down yet, or null. */
	static @Nullable World next(MinecraftServer server, PangaeaJoined joined) {
		for (World world : World.values()) {
			if (world.shore() != null && LostWorlds.is(server, world.shore().dest()) && !joined.worlds().contains(world) && joined.landed().stream().noneMatch(l -> l.world() == world)) {
				return world;
			}
			// (the Spared's two halves, one and then the other)
			if (world.half() && LostWorlds.is(server, PangaeaSource.LOSABLE.get(world)) && !joined.worlds().contains(world) && joined.landed().stream().noneMatch(l -> l.world() == world)) {
				return world;
			}
			// (the Maw's two never were anybody's to lose: they come as soon as there's a cut of them, on lands that joined without)
			if (world.maw() && PangaeaCuts.of(world) != null && !joined.worlds().contains(world) && joined.landed().stream().noneMatch(l -> l.world() == world)) {
				return world;
			}
		}
		return null;
	}

	private static void tick(MinecraftServer server) {
		PangaeaJoined joined = PangaeaJoined.now();
		if (joined == null || PangaeaSwitch.busy()) {
			reading = null;
			return;
		}
		if (reading == null) {
			if (server.getTickCount() < notBefore) {
				return;
			}
			coming = next(server, joined);
			if (coming != null) {
				// (all of it down on the disk first, so nothing made a moment ago is missed)
				server.saveEverything(true, true, true);
				Path folder = DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("region_pangaea" + joined.round());
				reading = CompletableFuture.supplyAsync(() -> PangaeaLived.onDisk(folder), Util.ioPool());
			}
			return;
		}
		if (!reading.isDone() || coming == null) {
			return;
		}
		LongArrayList made;
		try {
			made = reading.join();
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("{} can't come down yet: what's been made couldn't be read", coming, e);
			reading = null;
			notBefore = server.getTickCount() + WAITS;
			return;
		}
		reading = null;
		ServerLevel level = server.overworld();
		PangaeaLand land = Pangaea.land(level);
		if (land == null) {
			return;
		}
		made.addAll(((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$visible().keySet());
		made.addAll(joined.kept().chunks());
		int[] cell = where(land.plan(), made, coming);
		if (cell != null) {
			land(server, joined, new Landed(coming, cell[0], cell[1]));
		} else {
			notBefore = server.getTickCount() + WAITS;
		}
	}

	/** The first piece for it that has none of the chunks in {@code made}, or null. */
	static int @Nullable [] where(PangaeaPlan plan, LongArrayList made, World world) {
		LongOpenHashSet known = new LongOpenHashSet();
		for (LongIterator it = made.iterator(); it.hasNext();) {
			long chunk = it.nextLong();
			int x = ChunkPos.getX(chunk) << 4, z = ChunkPos.getZ(chunk) << 4;
			// (a corner of a chunk is as good as all of it)
			for (int i = 0; i < 4; i++) {
				Spot spot = plan.at(x + (i & 1) * 15, z + (i >> 1) * 15);
				known.add(PangaeaPlan.key(spot.cellX(), spot.cellZ()));
			}
		}
		List<int[]> wild = plan.wild();
		List<int[]> free = wild.stream().filter(c -> !known.contains(PangaeaPlan.key(c[0], c[1]))).toList();
		if (world.maw()) {
			// the ruins and the city side by side, if one of them is there already and there's room by it
			for (int[] cell : free) {
				for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					World by = plan.pieces().get(PangaeaPlan.key(cell[0] + side[0], cell[1] + side[1]));
					if (by != null && by != world && by.maw()) {
						return cell;
					}
				}
			}
		}
		if (world.half()) {
			// the west of it to the west of the east of it, if there's room; the east of it where there's room on that side for the rest
			int[] east = plan.of(World.SPARED_EAST);
			for (int[] cell : free) {
				if (world == World.SPARED_WEST ? east != null && cell[0] == east[0] - 1 && cell[1] == east[1]
					: free.stream().anyMatch(c -> c[0] == cell[0] - 1 && c[1] == cell[1])) {
					return cell;
				}
			}
		}
		return free.isEmpty() ? null : free.getFirst();
	}

	private static void land(MinecraftServer server, PangaeaJoined joined, Landed one) {
		try {
			PangaeaJoined.set(server, joined.with(one));
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("{} couldn't come down: it couldn't be written down", one.world(), e);
			notBefore = server.getTickCount() + WAITS;
			return;
		}
		HomeMap.again(server);
		PangaeaLand land = Pangaea.land(server.overworld());
		if (land == null) {
			return;
		}
		double[] heart = land.plan().heart(one.cellX(), one.cellZ());
		JaymosPowers.LOGGER.info("{} came down on the joined land at {}, {}", one.world(), (int) heart[0], (int) heart[1]);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean here = player.level() == server.overworld();
			double x = heart[0] - player.getX(), z = heart[1] - player.getZ();
			int way = Math.floorMod((int) Math.round(Mth.atan2(x, -z) / (Math.PI / 4.0)), 8);
			player.sendSystemMessage((here ? Component.translatable("message.jaymospowers.pangaea.landed." + way, PangaeaHolds.name(one.world()))
				: Component.translatable("message.jaymospowers.pangaea.landed", PangaeaHolds.name(one.world()))).withStyle(ChatFormatting.RED));
			if (here) {
				player.level().playSound(null, player.getX() + Mth.clamp(x, -24.0, 24.0), player.getY() + 8.0, player.getZ() + Mth.clamp(z, -24.0, 24.0), SoundEvents.GENERIC_EXPLODE.value(),
					SoundSource.AMBIENT, 8.0F, 0.5F);
			}
		}
	}
}
