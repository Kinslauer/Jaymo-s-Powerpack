package com.jaymoskingdoms.speed;

import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Whether anything a creature could be standing in would do something to it (fire, water, a cobweb, a pressure plate).
 * Every creature walks through the blocks it touches every tick to tell each it's there, and nearly all do nothing. Where
 * no block kind in the 16-block cubes round it does, the walk is skipped.
 * <p>
 * What a cube holds is read from its list of block kinds (its palette), and kept until that list changes. The list can
 * hold a kind that's gone again, never miss one that's there, so a doubt only means the game's own walk.
 */
public final class InsideBlocks {
	/** A cube's last answer, kept on it. */
	public interface Cube {
		/** The answer kept for exactly this list of block kinds ({@code list}, {@code size} long): 1 something there acts, 0 nothing does, -1 none kept. */
		int jaymoskingdoms$acts(Object list, int size);

		void jaymoskingdoms$keep(Object list, int size, boolean acts);
	}

	/** One stretch of what a creature moved this tick (the game's own Entity.Movement, which only Entity may name). */
	public interface Step {
		Vec3 from();

		Vec3 to();
	}

	/** Cubes looked at for one creature at most: more, and the game's own walk is no dearer. */
	private static final int MOST_CUBES = 8;
	private static final Class<?>[] INSIDE = {BlockState.class, Level.class, BlockPos.class, Entity.class, InsideBlockEffectApplier.class, boolean.class};
	private static final MethodHandle DATA, PALETTE;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(PalettedContainer.class, MethodHandles.lookup());
			Class<?> data = PalettedContainer.class.getDeclaredField("data").getType();
			DATA = lookup.findGetter(PalettedContainer.class, "data", data).asType(java.lang.invoke.MethodType.methodType(Object.class, PalettedContainer.class));
			PALETTE = MethodHandles.privateLookupIn(data, MethodHandles.lookup()).findGetter(data, "palette", Palette.class)
				.asType(java.lang.invoke.MethodType.methodType(Palette.class, Object.class));
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	/** Every block kind asked about so far (server thread only). */
	private static final Reference2BooleanOpenHashMap<Block> ACTS = new Reference2BooleanOpenHashMap<>();
	/** Creatures that themselves want to hear of every block they're in (players' advancements). */
	private static final ClassValue<Boolean> LISTENS = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> kind) {
			for (Class<?> c = kind; c != null && c != Entity.class; c = c.getSuperclass()) {
				for (Method m : c.getDeclaredMethods()) {
					if (m.getName().equals("onInsideBlock")) {
						return true;
					}
				}
			}
			return false;
		}
	};

	private InsideBlocks() {
	}

	/** Nothing in the cubes {@code body} (all it swept through this tick) touches does anything to {@code entity}. */
	public static boolean nothingActs(ServerLevel level, Entity entity, AABB body) {
		if (LISTENS.get(entity.getClass()) || !level.getServer().isSameThread()) {
			return false;
		}
		int x0 = SectionPos.posToSectionCoord(body.minX), x1 = SectionPos.posToSectionCoord(body.maxX);
		int y0 = SectionPos.posToSectionCoord(body.minY), y1 = SectionPos.posToSectionCoord(body.maxY);
		int z0 = SectionPos.posToSectionCoord(body.minZ), z1 = SectionPos.posToSectionCoord(body.maxZ);
		if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MOST_CUBES) {
			return false;
		}
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) {
					return false;
				}
				for (int y = y0; y <= y1; y++) {
					// (above and below the world there's only air)
					if (y >= level.getMinSectionY() && y <= level.getMaxSectionY() && acts(chunk.getSection(chunk.getSectionIndexFromSectionY(y)))) {
						return false;
					}
				}
			}
		}
		return true;
	}

	static boolean acts(LevelChunkSection section) {
		if (section.hasOnlyAir()) {
			return false;
		}
		if (section.hasFluid()) {
			return true;
		}
		Palette<?> list;
		try {
			list = (Palette<?>) PALETTE.invokeExact((Object) DATA.invokeExact((PalettedContainer<?>) section.getStates()));
		} catch (Throwable e) {
			throw new IllegalStateException("Couldn't read a chunk's block kinds", e);
		}
		int size = list.getSize();
		Cube cube = (Cube) section;
		int kept = cube.jaymoskingdoms$acts(list, size);
		if (kept >= 0) {
			return kept == 1;
		}
		boolean acts = section.getStates().maybeHas(InsideBlocks::acts);
		cube.jaymoskingdoms$keep(list, size, acts);
		return acts;
	}

	/** Whether {@code state} may do something to whoever is in it. */
	public static boolean acts(BlockState state) {
		if (!state.getFluidState().isEmpty()) {
			return true;
		}
		Block block = state.getBlock();
		if (ACTS.containsKey(block)) {
			return ACTS.getBoolean(block);
		}
		// (leaves drag and doors swing open from hooks on every block at once, Powers' and Spooky Doors', not from their own
		// classes: another mod's hook like those has to be named here too)
		boolean acts = block instanceof LeavesBlock || block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
			|| hasItsOwn(block.getClass());
		ACTS.put(block, acts);
		return acts;
	}

	private static boolean hasItsOwn(Class<?> kind) {
		for (Class<?> c = kind; c != null && c != BlockBehaviour.class; c = c.getSuperclass()) {
			for (Method m : c.getDeclaredMethods()) {
				if (m.getName().equals("entityInside") && List.of(m.getParameterTypes()).equals(List.of(INSIDE))) {
					return true;
				}
			}
		}
		return false;
	}
}
