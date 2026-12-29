package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.jspecify.annotations.Nullable;

/**
 * The joined land: what's left when a falling world isn't stopped and the Overworld is struck. Every world that was lost before
 * it, the Nether and the Aether come together with it into one land (docs/Pangaea-Plan.md).
 * <p>
 * So far only an operator can bring it about: as a place of its own to look over ({@link #TRIAL}, {@code /pangaea walk}), or in the
 * place of the Overworld ({@link PangaeaSwitch}, {@code /pangaea join}). Nothing in play leads to either.
 */
public final class Pangaea {
	/** The joined land of every world, lost or not, by itself: for looking it over. */
	public static final ResourceKey<Level> TRIAL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("pangaea_trial"));

	private static volatile @Nullable MinecraftServer server;
	private static volatile @Nullable PangaeaLand trial;
	/** The land laid in the Overworld's place, and the joining it was worked out for. */
	private static volatile @Nullable Laid laid;

	private record Laid(PangaeaJoined joined, PangaeaLand land) {
	}

	private Pangaea() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("pangaea"), PangaeaGenerator.CODEC);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> PangaeaCommand.register(dispatcher));
		ServerLifecycleEvents.SERVER_STARTING.register(starting -> {
			server = starting;
			trial = null;
			laid = null;
			PangaeaJoined.read(starting);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			trial = null;
			laid = null;
			PangaeaJoined.forget();
		});
		PangaeaSwitch.init();
		PangaeaHolds.init();
		DeadMansBargain.init();
		PangaeaLanding.init();
		PangaeaCuts.init();
		PangaeaSky.init();
	}

	/**
	 * The three days since a falling world struck the Overworld are over, and the lands join (Andy's picks): everyone in it is thrown
	 * out into the dark and watches it happen. The Nether, the Aether, the world that fell (the Wroth itself, if it was that) and
	 * every world lost before go in. False if they have joined before, or are joining: it never happens twice. Called by Jaymo's
	 * Kingdoms ({@code disasters.Doomsday}).
	 */
	public static boolean fall(MinecraftServer running) {
		if (PangaeaJoined.last() != null || PangaeaSwitch.busy()) {
			return false;
		}
		PangaeaSwitch.join(running, going(running, com.jaymospowers.power.zfighter.incursion.Aftermath.wroth(running), false), true);
		return true;
	}

	/** Whether the Overworld is the joined land now: nothing can fall on it again. */
	public static boolean joined() {
		return PangaeaJoined.now() != null;
	}

	/** The worlds that would go in now; {@code all}: lost or not. */
	static List<World> going(MinecraftServer running, boolean wroth, boolean all) {
		List<World> worlds = new java.util.ArrayList<>(List.of(World.NETHER, World.AETHER, wroth ? World.WROTH : World.FELL));
		PangaeaSource.LOSABLE.forEach((world, index) -> {
			if (all || com.jaymospowers.power.zfighter.incursion.LostWorlds.is(running, index)) {
				worlds.add(world);
			}
		});
		if (all) {
			worlds.add(World.WROTH);
		}
		// the Maw was broken long ago, and has nothing left to be struck: what's left of it goes in with the rest, if it's been cut
		for (World world : World.values()) {
			if (world.maw() && PangaeaCuts.of(world) != null) {
				worlds.add(world);
			}
		}
		return worlds;
	}

	/** The land laid in this level, or null if it has none. */
	static @Nullable PangaeaLand land(Level level) {
		return level.dimension() == TRIAL ? trial() : level.dimension() == Level.OVERWORLD ? laid() : null;
	}

	/** The joined land, if {@code chunk} of this level is to be made as it: null in every other level, and where the old land was kept. */
	public static @Nullable PangaeaLand joined(ResourceKey<Level> level, ChunkPos chunk) {
		PangaeaJoined joined = level == Level.OVERWORLD ? PangaeaJoined.now() : null;
		return joined != null && joined.remade(chunk.pack()) ? laid() : null;
	}

	/** The land in the Overworld's place, worked out the first time it's asked for (chunk threads ask too), or null. */
	private static @Nullable PangaeaLand laid() {
		PangaeaJoined joined = PangaeaJoined.now();
		MinecraftServer running = server;
		if (joined == null || running == null) {
			return null;
		}
		Laid known = laid;
		if (known != null && known.joined == joined) {
			return known.land;
		}
		synchronized (Pangaea.class) {
			if (laid == null || laid.joined != joined) {
				Stacked.Ground own = Stacked.overworldGround(running.overworld());
				laid = new Laid(joined, make(running, new PangaeaPlan(joined.seed(), joined.x(), joined.z(), joined.worlds(), joined.landed()), joined.kept(), own.shift(),
					Stacked.own(running.overworld())));
			}
			return laid.land;
		}
	}

	/** The trial land is worked out afresh: there's more to go in it than there was. (What of it has been made stays as it is.) */
	static void again() {
		trial = null;
	}

	/** The trial land, worked out the first time it's asked for. */
	static @Nullable PangaeaLand trial() {
		PangaeaLand known = trial;
		MinecraftServer running = server;
		if (known != null || running == null) {
			return known;
		}
		synchronized (Pangaea.class) {
			if (trial == null) {
				trial = make(running, new PangaeaPlan(running.overworld().getSeed(), 0, 0, List.of(World.values())), null, 0, new int[] {-64, 320});
			}
			return trial;
		}
	}

	private static PangaeaLand make(MinecraftServer running, PangaeaPlan plan, @Nullable PangaeaKept kept, int up, int[] heights) {
		Registry<Biome> biomes = running.registryAccess().lookupOrThrow(Registries.BIOME);
		Holder<Biome> deep = biomes.getOrThrow(Biomes.DEEP_OCEAN);
		Holder<Biome> fell = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, JaymosPowers.id("falling_world")));
		return new PangaeaLand(plan, PangaeaSource.of(running, up), kept, PangaeaSource.sea(Stacked.overworldGround(running.overworld())), up, heights, deep, fell);
	}
}
