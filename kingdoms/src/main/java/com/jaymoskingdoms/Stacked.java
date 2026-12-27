package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.528) One Dimension worlds (One Dimension + CustomChunks, CodxIO; shipped unchanged): the Aether, the Overworld and
 * the Nether stacked as height bands of one level, the Overworld's, top to bottom. In such a world every band answers
 * {@code level.dimension() == OVERWORLD}, and {@code server.getLevel(NETHER)} is still the old, separate Nether that
 * nobody walks in any more. So code that asks "which realm" asks here, by height; code that goes to a realm gets the
 * level that holds it ({@link #level}) and moves that realm's own heights by {@link #shift}.
 * <p>
 * Read through CustomChunks' public API by reflection, so nothing changes (and nothing is loaded) without it. Every answer
 * falls back to the plain vanilla one: an ordinary world, or CustomChunks missing, behaves exactly as before. The same as
 * Jaymo's Powers' {@code compat.Stacked} (which also keeps ground heights to the Overworld's band, for every mod).
 */
public final class Stacked {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("customchunks");
	private static boolean ready;
	private static Method dimensionAt, stacksOf, bandOf, bandShift, bandMin, bandMax, enter, leave, bandGenerator, bandRandomState, bandHeight, bandStructures;
	/** CustomChunks' {@code BandSpawning.spawning()}: the band whose mobs are being spawned now, or null if it can't be read. */
	private static @Nullable Method spawningBand;
	/** CustomChunks' own "searching this band" mark ({@code StackedChunkGenerator.SEARCHING}), or null if it can't be read. */
	private static @Nullable ThreadLocal<Object> searching;

	private Stacked() {
	}

	private static boolean api() {
		if (!LOADED) {
			return false;
		}
		if (!ready) {
			ready = true;
			try {
				Class<?> layout = Class.forName("codx.customchunks.StackLayout");
				Class<?> stacks = Class.forName("codx.customchunks.Stacks");
				Class<?> stack = Class.forName("codx.customchunks.Stack");
				Class<?> band = Class.forName("codx.customchunks.Band");
				dimensionAt = layout.getMethod("dimensionAt", Level.class, int.class);
				stacksOf = stacks.getMethod("of", ServerLevel.class);
				bandOf = stack.getMethod("bandOf", ResourceKey.class);
				bandShift = band.getMethod("shift");
				bandMin = band.getMethod("minY");
				bandMax = band.getMethod("maxYExclusive");
				Class<?> context = Class.forName("codx.customchunks.BandContext");
				enter = context.getMethod("enter", Level.class, int.class);
				leave = context.getMethod("leave", Object.class);
				bandGenerator = band.getMethod("generator");
				bandRandomState = band.getMethod("randomState");
				bandHeight = band.getMethod("localHeight");
				bandStructures = band.getMethod("structureState");
				try {
					java.lang.reflect.Field mark = Class.forName("codx.customchunks.gen.StackedChunkGenerator").getDeclaredField("SEARCHING");
					mark.setAccessible(true);
					@SuppressWarnings("unchecked")
					ThreadLocal<Object> local = (ThreadLocal<Object>) mark.get(null);
					searching = local;
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					searching = null;
				}
				try {
					spawningBand = Class.forName("codx.customchunks.BandSpawning").getMethod("spawning");
				} catch (ReflectiveOperationException | LinkageError e) {
					spawningBand = null;
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				dimensionAt = null;
			}
		}
		return dimensionAt != null;
	}

	/** The Wroth: our Overworld's double, stacked with realms of its own over and under it as ours is ({@code WrothStack}). */
	private static final ResourceKey<Level> WROTH = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "wroth"));

	/** Whether {@code level} is one that may be a stack: the Overworld or the Wroth. Its own land is the band named as it is. */
	private static boolean mayStack(Level level) {
		return level.dimension() == Level.OVERWORLD || level.dimension() == WROTH;
	}

	/** The realm at height y of this level: the band's own dimension in a stacked world, else the level's (client or server). */
	@SuppressWarnings("unchecked")
	public static ResourceKey<Level> realm(Level level, double y) {
		if (api()) {
			try {
				Object key = dimensionAt.invoke(null, level, (int) Math.floor(y));
				if (key != null) {
					return (ResourceKey<Level>) key;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// fall through to the plain answer
			}
		}
		return level.dimension();
	}

	/** The realm this entity is in. */
	public static ResourceKey<Level> realm(Entity entity) {
		return realm(entity.level(), entity.getY());
	}

	/** Whether this entity is in that realm (its own dimension, or that band of a stacked world). */
	public static boolean in(Entity entity, ResourceKey<Level> realm) {
		return realm(entity) == realm;
	}

	/** Whether this spot of the level is in that realm. */
	public static boolean at(Level level, BlockPos pos, ResourceKey<Level> realm) {
		return realm(level, pos.getY()) == realm;
	}

	/** The band of the stacked Overworld that holds this realm, or null (no stack, or the realm isn't in it). */
	private static Object band(MinecraftServer server, ResourceKey<Level> realm) {
		return server == null ? null : band(server.overworld(), realm);
	}

	/** The band of {@code level}'s own stack that holds this realm, or null (no stack, or the realm isn't in it). */
	private static Object band(ServerLevel level, ResourceKey<Level> realm) {
		if (!api() || level == null) {
			return null;
		}
		try {
			Optional<?> stack = (Optional<?>) stacksOf.invoke(null, level);
			return stack.isPresent() ? bandOf.invoke(stack.get(), realm) : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static int read(Object band, Method method, int fallback) {
		try {
			return (Integer) method.invoke(band);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return fallback;
		}
	}

	/** The stack's bands as last read: the server they were read for, the Overworld band's lowest height, the Cloud Sea's, the Aether's. */
	private static MinecraftServer bandsOf;
	private static int overworldFrom, cloudFrom, aetherFrom, netherFrom;

	/** Jaymo's Powers' Cloud Sea: the band of open sky and cloud between the Overworld and the Aether (the steam towns' home). */
	public static final ResourceKey<Level> CLOUD_SEA = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "cloud_sea"));
	/** {@link #band}'s answer for the Cloud Sea. */
	public static final int CLOUD = 2;
	/** Jaymo's Powers' Beneath: Enderscape's islands, the band under the Nether. */
	public static final ResourceKey<Level> BENEATH = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "the_beneath"));

	/**
	 * Which band of the world the factions live in holds height {@code y}: 1 the Aether's, {@link #CLOUD} the Cloud Sea's,
	 * 0 the Overworld's, -1 the Nether's, -2 the Beneath's. Always 0 in a world that isn't stacked. What stands in different bands has no road
	 * between it.
	 */
	public static int band(MinecraftServer server, int y) {
		if (server != bandsOf) {
			bandsOf = server;
			ResourceKey<Level> aether = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
				net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "aether"));
			aetherFrom = joined(server, aether) ? minY(server, aether) : Integer.MAX_VALUE;
			cloudFrom = joined(server, CLOUD_SEA) ? minY(server, CLOUD_SEA) : Integer.MAX_VALUE;
			overworldFrom = joined(server, Level.NETHER) ? minY(server, Level.OVERWORLD) : Integer.MIN_VALUE;
			netherFrom = joined(server, BENEATH) ? minY(server, Level.NETHER) : Integer.MIN_VALUE;
		}
		return y >= aetherFrom ? 1 : y >= cloudFrom ? CLOUD : y >= overworldFrom ? 0 : y >= netherFrom ? -1 : -2;
	}

	/**
	 * The height of the first open block over the top of this column (as {@link Level#getHeight} answers it), counting only
	 * the band that holds {@code y} when that band is the Cloud Sea: over the clouds an Aether island may hang, and the
	 * level's own heightmap would answer with the island's top. Anywhere else the level's own answer.
	 */
	public static int top(ServerLevel level, net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z, int y) {
		MinecraftServer server = level.getServer();
		if (band(server, y) != CLOUD) {
			return level.getHeight(type, x, z);
		}
		int low = minY(server, CLOUD_SEA), high = maxY(server, CLOUD_SEA);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, high, z);
		for (int h = high; h >= low; h--) {
			at.setY(h);
			if (type.isOpaque().test(level.getBlockState(at))) {
				return h + 1;
			}
		}
		return low;
	}

	/** Whether this realm is a band of the stacked Overworld (so you reach it by walking, digging or flying, not a jump). */
	public static boolean joined(MinecraftServer server, ResourceKey<Level> realm) {
		return realm != Level.OVERWORLD && band(server, realm) != null;
	}

	/** The level that holds this realm: the stacked Overworld when the realm is one of its bands, else its own (may be null). */
	public static ServerLevel level(MinecraftServer server, ResourceKey<Level> realm) {
		return band(server, realm) != null ? server.overworld() : server.getLevel(realm);
	}

	/** Added to a height in the realm's own terms gives the height in {@link #level}; 0 unless the realm is a band. */
	public static int shift(MinecraftServer server, ResourceKey<Level> realm) {
		Object band = band(server, realm);
		return band == null ? 0 : read(band, bandShift, 0);
	}

	/** The lowest height of this realm in {@link #level}. */
	public static int minY(MinecraftServer server, ResourceKey<Level> realm) {
		Object band = band(server, realm);
		if (band != null) {
			return read(band, bandMin, server.overworld().getMinY());
		}
		ServerLevel level = server.getLevel(realm);
		return level == null ? 0 : level.getMinY();
	}

	/** The highest block height of this realm in {@link #level}. */
	public static int maxY(MinecraftServer server, ResourceKey<Level> realm) {
		Object band = band(server, realm);
		if (band != null) {
			return read(band, bandMax, server.overworld().getMaxY() + 1) - 1;
		}
		ServerLevel level = server.getLevel(realm);
		return level == null ? 0 : level.getMaxY();
	}

	/**
	 * How the ground of a realm is made: its generator, the random state it reads, the heights it works in, and what to
	 * add to one of its heights to get the height in the level ({@link #shift}), and where its structures may start.
	 */
	public record Ground(ChunkGenerator generator, RandomState randomState, LevelHeightAccessor heights, int shift,
		ChunkGeneratorStructureState structures) {
	}

	/**
	 * The Overworld's ground in {@code level} (in the Wroth, the Wroth's own). A stacked level's own generator answers "how high is the ground here" with
	 * the top band that has any, which over the Overworld is the Cloud Sea's overcast or an Aether island: a town raised
	 * from that answer is built in the clouds. So in a stacked world this is the Overworld band's own generator, read in its
	 * own heights (add {@code shift} to place anything in the level); anywhere else the level's own, shift 0.
	 */
	public static Ground overworldGround(ServerLevel level) {
		return ground(level, level.dimension());
	}

	/** {@link #overworldGround}, for any realm's band (the Nether's, the Aether's); a level with no stack gives its own. */
	public static Ground ground(ServerLevel level, ResourceKey<Level> realm) {
		Object band = mayStack(level) ? band(level, realm) : null;
		if (band != null) {
			try {
				return new Ground((ChunkGenerator) bandGenerator.invoke(band), (RandomState) bandRandomState.invoke(band),
					(LevelHeightAccessor) bandHeight.invoke(band), read(band, bandShift, 0), (ChunkGeneratorStructureState) bandStructures.invoke(band));
			} catch (ReflectiveOperationException | RuntimeException e) {
				// fall through to the level's own
			}
		}
		return new Ground(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level, 0,
			level.getChunkSource().getGeneratorState());
	}

	/** {@link #overworldBand}'s answers, by level (weakly held, so a world left behind lets its level go). */
	private static final Map<ServerLevel, Optional<Ground>> BANDS = Collections.synchronizedMap(new WeakHashMap<>());

	/**
	 * The Overworld band's ground when {@code level} is a stacked Overworld (the Wroth's own when it's the stacked Wroth), else
	 * null (an ordinary world, or any other level). Kept per level: other mods' worldgen code (Moog's Paths, mixin/moogspaths) asks for it many times a chunk,
	 * from worker threads too.
	 */
	public static @Nullable Ground overworldBand(ServerLevel level) {
		Optional<Ground> kept = BANDS.get(level);
		if (kept == null) {
			boolean stacked = mayStack(level) && band(level, level.dimension()) != null;
			kept = stacked ? Optional.of(overworldGround(level)) : Optional.empty();
			if (stacked && level.dimension() == Level.OVERWORLD) {
				overworldTop = maxY(level.getServer(), Level.OVERWORLD);
			}
			if (stacked || !LOADED || level.getServer().isReady()) {
				// (asked while the worlds are still being made, a stack that isn't there yet may still come)
				BANDS.put(level, kept);
			}
		}
		return kept.orElse(null);
	}

	/** The top of the Overworld in a stacked world ({@link #overworldTop()}). */
	private static volatile int overworldTop = Integer.MAX_VALUE;

	/** The highest block of the Overworld where other realms are stacked over it; no height is over it in an ordinary world. */
	public static int overworldTop() {
		return overworldTop;
	}

	/** The stack is read as soon as a server's worlds are there, before its first land is made, and forgotten when it stops. */
	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents.LOAD.register((server, level) -> {
			if (level.dimension() == Level.OVERWORLD) {
				overworldBand(level);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> overworldBand(server.overworld()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> overworldTop = Integer.MAX_VALUE);
	}

	/** Works {@link #overworldTop()} out from {@code level}'s own bands (a player's game, which has no stack of its own to ask). */
	public static void readTop(Level level) {
		if (!LOADED || !mayStack(level)) {
			return;
		}
		int top = Integer.MAX_VALUE;
		boolean found = false;
		for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
			boolean here = realm(level, y) == level.dimension();
			if (found && !here) {
				top = y - 1;
				break;
			}
			found |= here;
		}
		overworldTop = top;
	}

	/**
	 * The Overworld's sea level in {@code level} (the first height above the sea's top block), in the level's own heights.
	 * A stacked level's own {@code getSeaLevel} is its top band's, hundreds of blocks up in the sky, so anything that asks
	 * it where the sea is looks for water there; this is the Overworld band's. An ordinary world gives the level's own.
	 */
	public static int seaLevel(ServerLevel level) {
		Ground band = overworldBand(level);
		if (band == null) {
			// (not getSeaLevel, which asks here: SeaLevelMixin)
			return level.getChunkSource().getGenerator().getSeaLevel();
		}
		// (the band's generator can still answer with the sea as it was before the higher sea: HighSea#top)
		return Math.max(band.generator().getSeaLevel(), com.jaymoskingdoms.seas.HighSea.top()) + band.shift();
	}

	/**
	 * What {@code level} should answer when it's asked for its sea level ({@code given} is its own answer, right in an ordinary world):
	 * in a stacked one the Overworld's, or while CustomChunks spawns the mobs of one band, that band's own.
	 */
	public static int seaLevelAsked(ServerLevel level, int given) {
		if (!LOADED || overworldBand(level) == null) {
			return given;
		}
		try {
			Object band = spawningBand == null ? null : spawningBand.invoke(null);
			if (band != null && band != band(level, level.dimension())) {
				return ((ChunkGenerator) bandGenerator.invoke(band)).getSeaLevel() + read(band, bandShift, 0);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// fall through to the Overworld's
		}
		return seaLevel(level);
	}

	/**
	 * Runs {@code body} the way CustomChunks runs its own structure search (/locate) for the Overworld's band: while it
	 * runs, the level's structure checks ("can a village start in this chunk?") are worked out by that band's generator.
	 * Outside it they use the stacked level's, which has no ground under the clouds and so finds no structure anywhere.
	 * An ordinary world just runs it.
	 */
	public static <T> T searchingOverworld(ServerLevel level, java.util.function.Supplier<T> body) {
		return searching(level, level.dimension(), body);
	}

	/** {@link #searchingOverworld}, for any realm's band. */
	public static <T> T searching(ServerLevel level, ResourceKey<Level> realm, java.util.function.Supplier<T> body) {
		Object band = mayStack(level) ? band(level, realm) : null;
		ThreadLocal<Object> mark = searching;
		if (band == null || mark == null) {
			return body.get();
		}
		Object was = mark.get();
		mark.set(band);
		try {
			return body.get();
		} finally {
			mark.set(was);
		}
	}

	/**
	 * Runs {@code body} as if in the band at height y of this level (CustomChunks' band context), so the game's answers inside
	 * it (ground heights, the sky, the dimension's rules) are that band's: for code that works in a realm outside any entity's
	 * tick, such as a server-tick sweep building something in the Aether. Just runs it in an ordinary world.
	 */
	public static void within(Level level, int y, Runnable body) {
		Object token = null;
		if (api()) {
			try {
				token = enter.invoke(null, level, y);
			} catch (ReflectiveOperationException | RuntimeException e) {
				token = null;
			}
		}
		try {
			body.run();
		} finally {
			if (token != null) {
				try {
					leave.invoke(null, token);
				} catch (ReflectiveOperationException | RuntimeException e) {
					// the band context is CustomChunks' own; nothing more to undo here
				}
			}
		}
	}

	/** The players in this realm: the level's own players, or in a stacked world those standing in its band. */
	public static List<ServerPlayer> players(MinecraftServer server, ResourceKey<Level> realm) {
		ServerLevel level = level(server, realm);
		if (level == null) {
			return List.of();
		}
		if (!joined(server, realm) && realm != Level.OVERWORLD) {
			return level.players();
		}
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (in(player, realm)) {
				out.add(player);
			}
		}
		return out;
	}
}
