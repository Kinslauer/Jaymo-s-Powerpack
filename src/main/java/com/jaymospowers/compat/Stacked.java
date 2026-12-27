package com.jaymospowers.compat;

import com.jaymospowers.core.Loaded;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * (0.20.30) One Dimension worlds (One Dimension + CustomChunks, CodxIO; shipped unchanged): the Aether, the Overworld and
 * the Nether stacked as height bands of one level, the Overworld's, top to bottom. In such a world every band answers
 * {@code level.dimension() == OVERWORLD}, and {@code server.getLevel(NETHER)} is still the old, separate Nether that
 * nobody walks in any more. So code that asks "which realm" asks here, by height; code that goes to a realm gets the
 * level that holds it ({@link #level}) and moves that realm's own heights by {@link #shift}.
 * <p>
 * Read through CustomChunks' public API by reflection, so nothing changes (and nothing is loaded) without it. Every answer
 * falls back to the plain vanilla one: an ordinary world, or CustomChunks missing, behaves exactly as before.
 */
public final class Stacked {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("customchunks");
	private static boolean ready;
	private static Method dimensionAt, contextDimension, stacksOf, bandOf, bandShift, bandMin, bandMax, enter, leave, surface;
	private static Method bandGenerator, bandRandomState, bandHeight, bandStructures;
	/** CustomChunks' {@code BandSpawning.spawning()}: the band whose mobs are being spawned now, or null if it can't be read. */
	private static Method spawningBand;
	/**
	 * The heights of the bands met while spawning, so each chunk's pass doesn't read them again by reflection. A band's
	 * heights never change (its type and shift are final). Held weakly, so an old world's bands go with it.
	 */
	private static volatile SpawningBounds[] spawningBounds = new SpawningBounds[0];
	private static final int SPAWNING_BOUNDS_MOST = 16;
	/** CustomChunks' own "searching this band" mark ({@code StackedChunkGenerator.SEARCHING}), or null if it can't be read. */
	private static ThreadLocal<Object> searching;
	/** Set while {@link #surface} runs, so its own chunk reads never come back through the heightmap hook. */
	private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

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
				contextDimension = Class.forName("codx.customchunks.BandContext").getMethod("dimension", Level.class);
				surface = Class.forName("codx.customchunks.gen.BandChunks").getMethod("surface", ChunkAccess.class, int.class, int.class,
					Heightmap.Types.class, int.class, int.class);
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

	/**
	 * The heights of the band whose mobs CustomChunks is spawning right now ({min, max exclusive}), or null: not a stacked
	 * world, or not inside its band-by-band spawning.
	 */
	public static int[] spawningBand() {
		if (!api() || spawningBand == null) {
			return null;
		}
		try {
			Object band = spawningBand.invoke(null);
			return band == null ? null : spawningBounds(band);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** A band's heights ({min, max exclusive}), read once per band; shared, so callers must not change the array. */
	private static int[] spawningBounds(Object band) {
		SpawningBounds[] known = spawningBounds;
		for (SpawningBounds bounds : known) {
			if (bounds.band().get() == band) {
				return bounds.heights();
			}
		}
		int[] heights = {read(band, bandMin, Integer.MIN_VALUE), read(band, bandMax, Integer.MAX_VALUE)};
		if (heights[0] == Integer.MIN_VALUE || heights[1] == Integer.MAX_VALUE) {
			return heights; // unreadable: asked again next time, as before
		}
		// copy on write: drop bands that are gone, keep the newest, so readers on any thread see a whole array
		List<SpawningBounds> kept = new ArrayList<>(known.length + 1);
		for (SpawningBounds bounds : known) {
			if (bounds.band().get() != null) {
				kept.add(bounds);
			}
		}
		while (kept.size() >= SPAWNING_BOUNDS_MOST) {
			kept.remove(0);
		}
		kept.add(new SpawningBounds(new WeakReference<>(band), heights));
		spawningBounds = kept.toArray(new SpawningBounds[0]);
		return heights;
	}

	private record SpawningBounds(WeakReference<Object> band, int[] heights) {
	}

	/** Whether this entity is in that realm (its own dimension, or that band of a stacked world). */
	public static boolean in(Entity entity, ResourceKey<Level> realm) {
		return realm(entity) == realm;
	}

	/** Whether this spot of the level is in that realm. */
	public static boolean at(Level level, BlockPos pos, ResourceKey<Level> realm) {
		return realm(level, pos.getY()) == realm;
	}

	/**
	 * {@link #in} for checks run on every entity every tick, without CustomChunks' reflective lookup each time: the
	 * realm's band heights are read once per server and kept. Not for the Overworld itself (use {@link #in}). On a client
	 * level, or if the band can't be read, it asks {@link #in}.
	 */
	public static boolean inQuick(Entity entity, ResourceKey<Level> realm) {
		return near(entity, realm, 0);
	}

	/**
	 * Whether this entity is in that realm or within {@code margin} blocks above or below its band: its own level is
	 * that realm, or it is in a stacked level (the Overworld, the Wroth) within the band's heights widened by the margin. For skipping work
	 * that only matters in one realm, where a few extra blocks at the edge don't hurt. As {@link #inQuick} otherwise.
	 */
	public static boolean near(Entity entity, ResourceKey<Level> realm, int margin) {
		Level level = entity.level();
		if (level.dimension() == realm) {
			return true;
		}
		if (!(level instanceof ServerLevel serverLevel) || realm == Level.OVERWORLD) {
			return in(entity, realm);
		}
		if (!mayStack(level)) {
			return false;
		}
		int[] heights = bandHeights(serverLevel, realm);
		if (heights == UNREADABLE) {
			return in(entity, realm);
		}
		if (heights == NO_BAND) {
			return false;
		}
		int y = entity.getBlockY();
		return y >= heights[0] - margin && y < heights[1] + margin;
	}

	/** A realm that isn't a band of the level (or no stack at all). */
	private static final int[] NO_BAND = new int[0];
	/** A band whose heights couldn't be read: ask CustomChunks each time instead. */
	private static final int[] UNREADABLE = new int[0];
	/** By level, then by realm. */
	private static final java.util.Map<ResourceKey<Level>, java.util.Map<ResourceKey<Level>, int[]>> BANDS = new java.util.concurrent.ConcurrentHashMap<>();
	/** The server {@link #BANDS} is for; weak, so a closed singleplayer world's server isn't kept in memory by it. */
	private static volatile java.lang.ref.WeakReference<MinecraftServer> bandsFor = new java.lang.ref.WeakReference<>(null);

	/** The realm's band heights in {@code level} ({min, max exclusive}), NO_BAND or UNREADABLE; kept per server. */
	private static int[] bandHeights(ServerLevel level, ResourceKey<Level> realm) {
		MinecraftServer server = level.getServer();
		if (bandsFor.get() != server) {
			BANDS.clear();
			bandsFor = new java.lang.ref.WeakReference<>(server);
		}
		java.util.Map<ResourceKey<Level>, int[]> bands = BANDS.computeIfAbsent(level.dimension(), key -> new java.util.concurrent.ConcurrentHashMap<>());
		int[] heights = bands.get(realm);
		if (heights != null) {
			return heights;
		}
		if (server.overworld() == null) {
			// still starting: nothing to read yet, and nothing kept
			return UNREADABLE;
		}
		Object band = band(level, realm);
		if (band == null) {
			heights = NO_BAND;
		} else {
			int min = read(band, bandMin, Integer.MIN_VALUE);
			int max = read(band, bandMax, Integer.MIN_VALUE);
			heights = min == Integer.MIN_VALUE || max == Integer.MIN_VALUE ? UNREADABLE : new int[] {min, max};
		}
		bands.put(realm, heights);
		return heights;
	}

	/** Whether {@code level} is a stack that has {@code realm} as another of its bands, over or under its own land. */
	public static boolean holds(ServerLevel level, ResourceKey<Level> realm) {
		return mayStack(level) && realm != level.dimension() && bandHeights(level, realm).length > 0;
	}

	/** The heights of {@code level}'s own land ({min, max exclusive}): its own band's in a stack, else all of it. */
	public static int[] own(ServerLevel level) {
		int[] heights = mayStack(level) ? bandHeights(level, level.dimension()) : NO_BAND;
		return heights.length > 0 ? heights : new int[] {level.getMinY(), level.getMaxY() + 1};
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

	/** Whether this realm is a band of the stacked Overworld (so you reach it by walking, digging or flying, not a jump). */
	public static boolean joined(MinecraftServer server, ResourceKey<Level> realm) {
		return realm != Level.OVERWORLD && band(server, realm) != null;
	}

	/** Band bounds ({min, max exclusive}), or null when absent or unreadable, so sleeping never uses vanilla fallbacks. */
	static int[] sleepRange(ServerLevel level, ResourceKey<Level> realm) {
		Object band = band(level, realm);
		if (band == null) {
			return null;
		}
		int min = read(band, bandMin, Integer.MIN_VALUE);
		int max = read(band, bandMax, Integer.MAX_VALUE);
		return min == Integer.MIN_VALUE || max == Integer.MAX_VALUE || min >= max ? null : new int[] {min, max};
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
	 * The ground height at (x, z) for {@code Level.getHeight(type, x, z)} in a stacked world (StackedHeightMixin), or null to
	 * leave it to the game. A stacked level's heightmaps see the whole column, so with the Aether's islands over the Overworld
	 * every "top of the ground" would be an island's top. This answers the top of the band being ticked (a mob in the Nether
	 * band gets the Nether's), and outside one (server ticks, commands, our own sweeps) the level's own land's, which is what nearly
	 * every caller means. Server only; the client keeps the game's answer.
	 */
	public static Integer surface(Level level, Heightmap.Types type, int x, int z) {
		if (!api() || level.isClientSide() || !(level instanceof ServerLevel server) || BUSY.get()) {
			return null;
		}
		BUSY.set(true);
		try {
			Optional<?> stack = (Optional<?>) stacksOf.invoke(null, server);
			if (stack.isEmpty()) {
				return null;
			}
			@SuppressWarnings("unchecked")
			ResourceKey<Level> realm = (ResourceKey<Level>) contextDimension.invoke(null, level);
			Object band = realm == null ? null : bandOf.invoke(stack.get(), realm);
			if (band == null) {
				band = bandOf.invoke(stack.get(), level.dimension());
			}
			if (band == null) {
				return null;
			}
			if (!Loaded.made(level, x, z)) {
				return null;
			}
			ChunkAccess chunk = level.getChunk(x >> 4, z >> 4);
			return (Integer) surface.invoke(null, chunk, read(band, bandMin, level.getMinY()), read(band, bandMax, level.getMaxY() + 1), type, x, z);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		} finally {
			BUSY.set(false);
		}
	}

	/**
	 * How the ground of a realm is made: its generator, the random state it reads, the heights it works in, what to add to
	 * one of its heights to get the height in the level ({@link #shift}), and where its structures may start.
	 */
	public record Ground(ChunkGenerator generator, RandomState randomState, LevelHeightAccessor heights, int shift,
		ChunkGeneratorStructureState structures) {
	}

	/**
	 * The Overworld's ground in {@code level} (in the Wroth, the Wroth's own). A stacked level's own generator answers "how high is the ground here" with
	 * the top band that has any (the Cloud Sea's overcast, an Aether island), and its own structure state has no placements
	 * at all. So in a stacked world this is the Overworld band's own, read in its own heights (add {@code shift} to place
	 * anything in the level); anywhere else the level's own, shift 0. The same as Kingdoms' {@code Stacked.overworldGround}.
	 */
	public static Ground overworldGround(ServerLevel level) {
		return ground(level, level.dimension());
	}

	/**
	 * The Overworld's sea level in {@code level} (or the Wroth's, in it), in the level's own heights: in a stacked world the Overworld band's own
	 * (the level's generator gives the top band's, the Cloud Sea's -64), shifted into place; anywhere else, and on the
	 * client, the level's own. Kept per server once worked out. Safe off the server thread too (Flowing Fluids asks it from
	 * world generation): the server and its sea level are kept together in one record.
	 */
	public static int seaLevel(Level level) {
		if (!(level instanceof ServerLevel server) || !mayStack(level)) {
			return level.getSeaLevel();
		}
		MinecraftServer owner = server.getServer();
		Sea kept = SEAS.get(level.dimension());
		if (kept == null || kept.server().get() != owner) {
			if (band(server, level.dimension()) == null) {
				// not stacked, or the stack isn't readable yet: the level's own, and not kept, so a stack read later still counts
				return level.getSeaLevel();
			}
			Ground ground = overworldGround(server);
			kept = new Sea(new java.lang.ref.WeakReference<>(owner), ground.generator().getSeaLevel() + ground.shift());
			SEAS.put(level.dimension(), kept);
		}
		return kept.level();
	}

	/** A level's own sea level worked out for a server, held weakly so a closed singleplayer world's server can go. */
	private record Sea(java.lang.ref.WeakReference<MinecraftServer> server, int level) {
	}

	private static final java.util.Map<ResourceKey<Level>, Sea> SEAS = new java.util.concurrent.ConcurrentHashMap<>();

	/** {@link #overworldGround}, for any realm's band (the Nether's, for its castles): the level's own when it isn't stacked. */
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

	/**
	 * Runs {@code body} the way CustomChunks runs its own structure search (/locate) for the Overworld's band: while it
	 * runs, the level's structure checks are worked out by that band's generator. An ordinary world just runs it.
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
