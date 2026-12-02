package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Rustling Leaves (by Pocky; MIT, shipped unchanged, build.gradle) simulates the falling leaves itself and stops
 * vanilla's flat ones. So when something moves through a canopy ({@link LeafRustle}), the leaves shaken loose are its
 * leaves: a few come out of the block, the underside first where it's open, pushed the way the body moved, and then
 * glide, pile up and blow about like the rest. Its leaf spawner (the one its hits on leaves use) is reached by
 * reflection, so the mod isn't needed to build or run.
 */
final class RustlingLeavesShake {
	/** Its leaves shaken loose per rustle: this many for a small body, up to one more for a big one. */
	static final int LEAVES = 1;

	private static boolean looked, broken;
	private static Object spawner;
	private static MethodHandle simulation, shake;

	private RustlingLeavesShake() {
	}

	/**
	 * Shakes some of its leaves out of the leaves block at {@code pos}; false when the mod isn't here or not running (then
	 * vanilla's falling leaves are shaken loose instead).
	 */
	static boolean shake(Level level, BlockPos pos, BlockState state, Entity entity, float size) {
		if (!ready()) {
			return false;
		}
		try {
			Object running = simulation.invoke();
			if (running == null) {
				return false;
			}
			double dx = entity.getX() - entity.xo, dz = entity.getZ() - entity.zo;
			double flat = Math.sqrt(dx * dx + dz * dz);
			float pushX = flat > 1.0E-4 ? (float)(dx / flat) : 0.0F, pushZ = flat > 1.0E-4 ? (float)(dz / flat) : 0.0F;
			int count = LEAVES + (level.getRandom().nextFloat() < size - 0.5F ? 1 : 0);
			shake.invoke(spawner, level, running, pos, state, Direction.DOWN, pushX, pushZ, count);
			return true;
		} catch (Throwable e) {
			broken = true;
			JaymosPowers.LOGGER.warn("Shaking Rustling Leaves' leaves loose failed; vanilla's fall from now on", e);
			return false;
		}
	}

	private static boolean ready() {
		if (looked) {
			return !broken;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("rustling_leaves")) {
			broken = true;
			return false;
		}
		try {
			Class<?> manager = Class.forName("com.pockyl.rustling_leaves.client.LeafManager");
			Class<?> leafSimulation = Class.forName("com.pockyl.rustling_leaves.sim.LeafSimulation");
			Class<?> leafSpawner = Class.forName("com.pockyl.rustling_leaves.sim.LeafSpawner");
			Field field = manager.getDeclaredField("SPAWNER");
			field.setAccessible(true);
			spawner = field.get(null);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			simulation = lookup.findStatic(manager, "simulation", MethodType.methodType(leafSimulation));
			shake = lookup.findVirtual(leafSpawner, "shake", MethodType.methodType(void.class, Level.class, leafSimulation, BlockPos.class,
				BlockState.class, Direction.class, float.class, float.class, int.class));
			return true;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			broken = true;
			JaymosPowers.LOGGER.warn("Rustling Leaves is installed, but its leaf spawner could not be found", e);
			return false;
		}
	}
}
