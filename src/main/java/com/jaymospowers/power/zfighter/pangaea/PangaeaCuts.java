package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Aftermath;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.power.zfighter.perrito.Perrito;
import com.jaymospowers.power.zfighter.perrito.PerritoMap;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * Cuts the Maw's two pieces ({@link PangaeaCut}) out of it: a stretch of its ruins far from the broken world, and the thick of Los
 * Perrito. It begins when the Overworld is struck, so they're ready by the time the lands join three days later; one that isn't,
 * or a joined land from before there were any, has its piece come down later on ground nobody has walked ({@link PangaeaLanding}).
 * It makes a few chunks at a time and holds none of them, so nobody has to notice.
 */
final class PangaeaCuts {
	/** The corner of the ruins' cut (chunks): far out to the west, on the other side of the broken world from the city. */
	private static final int RUINS_X = -230, RUINS_Z = -PangaeaCut.WIDE / 2;
	/** How many chunks are asked for at once, and how many are kept each tick. */
	private static final int AHEAD = 6, KEPT = 2;
	private static final int LOOKS_EVERY = 100;
	private static final TicketType CUTTING = new TicketType(200L, TicketType.FLAG_LOADING);

	private static final Map<World, PangaeaCut> READY = Collections.synchronizedMap(new EnumMap<>(World.class));
	/** An operator asked for them. */
	private static boolean asked;
	private static @Nullable Job job;
	/** A cut that failed isn't tried again until the server next starts. */
	private static boolean failed;

	/** One of them being cut (package-private for the tests). */
	static final class Job {
		final World world;
		final int x, z;
		final int[] lows = new int[PangaeaCut.WIDE * PangaeaCut.WIDE];
		final Deque<Integer> left = new ArrayDeque<>();
		final List<Integer> asked = new ArrayList<>();
		int kept;

		Job(World world, int x, int z) {
			this.world = world;
			this.x = x;
			this.z = z;
			for (int i = 0; i < this.lows.length; i++) {
				this.left.add(i);
			}
		}

		ChunkPos at(int i) {
			return new ChunkPos(this.x + i % PangaeaCut.WIDE, this.z + i / PangaeaCut.WIDE);
		}
	}

	private PangaeaCuts() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			forget();
			for (World world : World.values()) {
				PangaeaCut cut = world.maw() ? PangaeaCut.read(server, world) : null;
				if (cut != null) {
					READY.put(world, cut);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
		ServerTickEvents.END_SERVER_TICK.register(PangaeaCuts::tick);
	}

	private static void forget() {
		READY.clear();
		job = null;
		asked = false;
		failed = false;
	}

	/** The cut of {@code world}, or null while it isn't whole. Asked on the chunk threads too. */
	static @Nullable PangaeaCut of(World world) {
		return READY.get(world);
	}

	/** A cut is whole: the next land that's worked out has it. */
	static void put(PangaeaCut cut) {
		READY.put(cut.world(), cut);
		Pangaea.again();
	}

	/** Where in the Maw {@code world}'s piece is cut from (the corner, chunks), or null while there's nothing there to cut. */
	static int @Nullable [] corner(World world) {
		if (world == World.MAW) {
			return new int[] {RUINS_X, RUINS_Z};
		}
		PerritoMap.Place place = PerritoMap.place();
		return place == null ? null : new int[] {place.cutX(), place.cutZ()};
	}

	/** (An operator) Begins on them now. */
	static void ask() {
		asked = true;
		failed = false;
	}

	/** How they stand, for an operator. */
	static String said() {
		List<String> out = new ArrayList<>();
		Job now = job;
		for (World world : World.values()) {
			if (world.maw()) {
				out.add(world.name().toLowerCase(java.util.Locale.ROOT) + ": " + (READY.containsKey(world) ? "ready" : now != null && now.world == world ? now.kept * 100 / now.lows.length + "%"
					: world == World.PERRITO && PerritoMap.place() == null ? "waiting for the city (" + PerritoMap.stage() + " " + PerritoMap.percent() + "%)" : "not begun"));
			}
		}
		return String.join(", ", out);
	}

	/** Whether the pieces will be wanted: the Overworld has been struck, or the lands have joined. */
	private static boolean wanted(MinecraftServer server) {
		return asked || !(server instanceof GameTestServer) && (PangaeaJoined.now() != null || PangaeaJoined.last() == null && Aftermath.struck(server));
	}

	private static void tick(MinecraftServer server) {
		if (job == null) {
			if (failed || server.getTickCount() % LOOKS_EVERY != 0 || READY.size() == 2 || server.getPlayerList().getPlayers().isEmpty() && !asked || !wanted(server)) {
				return;
			}
			if (!READY.containsKey(World.PERRITO) && PerritoMap.place() == null) {
				Perrito.want(server);
			}
			for (World world : World.values()) {
				int[] corner = world.maw() && !READY.containsKey(world) ? corner(world) : null;
				if (corner != null && server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level()) != null) {
					job = new Job(world, corner[0], corner[1]);
					break;
				}
			}
			return;
		}
		ServerLevel maw = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
		if (maw == null || PangaeaSwitch.busy()) {
			return;
		}
		try {
			if (step(server, maw, job)) {
				PangaeaCut cut = PangaeaCut.done(server, job.world, job.x, job.z, job.lows);
				put(cut);
				JaymosPowers.LOGGER.info("The joined land's piece of {} is cut, its streets at {}", job.world, cut.street());
				job = null;
			}
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.error("The joined land's piece of {} couldn't be cut", job.world, e);
			job = null;
			failed = true;
		}
	}

	/** The next few chunks; whether that was the last of them. */
	static boolean step(MinecraftServer server, ServerLevel maw, Job job) throws IOException {
		java.nio.file.Files.createDirectories(PangaeaCut.folder(server, job.world));
		while (job.asked.size() < AHEAD && !job.left.isEmpty()) {
			job.asked.add(job.left.poll());
			hold(maw, job.at(job.asked.getLast()));
		}
		int kept = 0;
		for (var it = job.asked.iterator(); it.hasNext() && kept < KEPT;) {
			int i = it.next();
			ChunkPos pos = job.at(i);
			LevelChunk chunk = maw.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk != null) {
				job.lows[i] = PangaeaCut.keep(PangaeaCut.folder(server, job.world), chunk);
				job.kept++;
				kept++;
				it.remove();
			} else if (server.getTickCount() % 100 == 0) {
				hold(maw, pos);
			}
		}
		return job.left.isEmpty() && job.asked.isEmpty();
	}

	private static void hold(ServerLevel maw, ChunkPos pos) {
		maw.getChunkSource().addTicketWithRadius(CUTTING, pos, 0);
	}
}
