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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.jspecify.annotations.Nullable;

/**
 * The joined land: what's left when a falling world isn't stopped and the Overworld is struck. Every world that was lost before
 * it, the Nether and the Aether come together with it into one land (docs/Incursions-Plan.md).
 * <p>
 * So far it's only a place of its own to look over ({@link #TRIAL}), which an operator can go to with {@code /pangaea walk}.
 * Nothing in play leads there, and no world is changed by it.
 */
public final class Pangaea {
	/** The joined land of every world, lost or not, by itself: for looking it over. */
	public static final ResourceKey<Level> TRIAL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("pangaea_trial"));

	private static volatile @Nullable MinecraftServer server;
	private static volatile @Nullable PangaeaLand trial;

	private Pangaea() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("pangaea"), PangaeaGenerator.CODEC);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> PangaeaCommand.register(dispatcher));
		ServerLifecycleEvents.SERVER_STARTING.register(starting -> {
			server = starting;
			trial = null;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			trial = null;
		});
	}

	/** The land laid in this level, or null if it has none. */
	static @Nullable PangaeaLand land(Level level) {
		return level.dimension() == TRIAL ? trial() : null;
	}

	/** The trial land, worked out the first time it's asked for (chunk threads ask too). */
	static @Nullable PangaeaLand trial() {
		PangaeaLand known = trial;
		MinecraftServer running = server;
		if (known != null || running == null) {
			return known;
		}
		synchronized (Pangaea.class) {
			if (trial == null) {
				Registry<Biome> biomes = running.registryAccess().lookupOrThrow(Registries.BIOME);
				Holder<Biome> deep = biomes.getOrThrow(Biomes.DEEP_OCEAN);
				Holder<Biome> fell = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, JaymosPowers.id("falling_world")));
				Stacked.Ground own = Stacked.overworldGround(running.overworld());
				trial = new PangaeaLand(new PangaeaPlan(running.overworld().getSeed(), 0, 0, List.of(World.values())), PangaeaSource.of(running),
					own.generator().getSeaLevel(), deep, fell);
			}
			return trial;
		}
	}
}
