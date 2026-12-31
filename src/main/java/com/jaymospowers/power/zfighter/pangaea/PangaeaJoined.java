package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Whether the Overworld is the joined land, and what of it was kept. It has a file of its own in the world's folder and is read
 * as the server starts, before any chunk is: a chunk's place on the disk hangs on it ({@code mixin/PangaeaRegionsMixin}).
 * <p>
 * The old land is never written over. Chunks that weren't kept are read and written in folders of their own beside the old
 * ones ({@code region_pangaea1}, a new number each time the lands join), so putting the old land back is only a matter of
 * looking in the old place again.
 *
 * @param round which joining of this world this is, from 1
 * @param landed the worlds that came down on it since, and where
 * @param on    whether it's the joined land now, or has been put back
 */
record PangaeaJoined(int round, boolean on, long seed, int x, int z, List<World> worlds, PangaeaKept kept, List<PangaeaPlan.Landed> landed) {
	private static final String FILE = "pangaea.dat";
	/** The last joining of the world that's running, over or not; null if there never was one. Read by the disk's threads too. */
	private static volatile @Nullable PangaeaJoined last;

	static @Nullable PangaeaJoined last() {
		return last;
	}

	/** The joining that holds now, or null. */
	static @Nullable PangaeaJoined now() {
		PangaeaJoined joined = last;
		return joined != null && joined.on ? joined : null;
	}

	/** What holds from here on; home's ball in deep space is as wide as it makes it. */
	private static void now(@Nullable PangaeaJoined joined) {
		last = joined;
		com.jaymospowers.power.zfighter.SpaceFlight.joined(joined != null && joined.on);
	}

	/** Whether this chunk of the Overworld is joined land, not the old. */
	boolean remade(long chunk) {
		return !this.kept.has(chunk);
	}

	PangaeaJoined over() {
		return new PangaeaJoined(this.round, false, this.seed, this.x, this.z, this.worlds, this.kept, this.landed);
	}

	/** The same, with {@code one} come down on it. */
	PangaeaJoined with(PangaeaPlan.Landed one) {
		List<PangaeaPlan.Landed> all = new ArrayList<>(this.landed);
		all.add(one);
		return new PangaeaJoined(this.round, this.on, this.seed, this.x, this.z, this.worlds, this.kept, List.copyOf(all));
	}

	static void set(MinecraftServer server, PangaeaJoined joined) throws IOException {
		Path file = file(server);
		CompoundTag tag = new CompoundTag();
		tag.putInt("round", joined.round);
		tag.putBoolean("on", joined.on);
		tag.putLong("seed", joined.seed);
		tag.putInt("x", joined.x);
		tag.putInt("z", joined.z);
		tag.putString("worlds", String.join(" ", joined.worlds.stream().map(World::name).toList()));
		tag.putString("landed", String.join(" ", joined.landed.stream().map(l -> l.world().name() + "," + l.cellX() + "," + l.cellZ()).toList()));
		tag.putLongArray("kept", joined.kept.chunks().toLongArray());
		Files.createDirectories(file.getParent());
		Path fresh = file.resolveSibling(FILE + "_new");
		NbtIo.writeCompressed(tag, fresh);
		Files.move(fresh, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		now(joined);
	}

	/** Reads what this world has, as its server starts. Without it the joined land would be read as the old: so if it can't be, the server stops. */
	static void read(MinecraftServer server) {
		now(null);
		Path file = file(server);
		if (!Files.isRegularFile(file)) {
			return;
		}
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			List<World> worlds = new ArrayList<>();
			for (String name : tag.getStringOr("worlds", "").split(" ")) {
				Arrays.stream(World.values()).filter(world -> world.name().equals(name)).forEach(worlds::add);
			}
			List<PangaeaPlan.Landed> landed = new ArrayList<>();
			for (String one : tag.getStringOr("landed", "").split(" ")) {
				String[] parts = one.split(",");
				if (parts.length == 3) {
					Arrays.stream(World.values()).filter(world -> world.name().equals(parts[0])).forEach(world -> landed.add(new PangaeaPlan.Landed(world, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]))));
				}
			}
			now(new PangaeaJoined(tag.getIntOr("round", 1), tag.getBooleanOr("on", false), tag.getLongOr("seed", 0L), tag.getIntOr("x", 0), tag.getIntOr("z", 0),
				List.copyOf(worlds), new PangaeaKept(new LongOpenHashSet(tag.getLongArray("kept").orElseGet(() -> new long[0]))), List.copyOf(landed)));
		} catch (IOException e) {
			throw new IllegalStateException("This world's joined land (" + file + ") can't be read; a copy of the world from before is needed", e);
		}
	}

	static void forget() {
		now(null);
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve(FILE);
	}

	/** Where {@code chunk} of a level is on the disk: 0 in the level's own folder, or the number of the joining whose folder it's in. */
	static int folder(net.minecraft.resources.ResourceKey<Level> level, long chunk) {
		PangaeaJoined joined = last;
		return joined != null && joined.on && level == Level.OVERWORLD && joined.remade(chunk) ? joined.round : 0;
	}
}
