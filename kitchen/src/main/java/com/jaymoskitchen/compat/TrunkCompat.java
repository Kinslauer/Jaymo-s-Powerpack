package com.jaymoskitchen.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Fallen trunks for saws: Jaymo's Kingdoms' {@code TrunkSaw.log} (by reflection), the log of a lying tree (its own,
 * settled or Felled's) in a block, taken off it when asked. Without Kingdoms there are none.
 */
public final class TrunkCompat {
	private static boolean looked;
	private static @Nullable MethodHandle log;

	private TrunkCompat() {
	}

	/** The log of a fallen trunk in {@code pos}, sawn off it with {@code take}; null if there's none. */
	public static @Nullable BlockState log(ServerLevel level, BlockPos pos, boolean take) {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
				try {
					log = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.world.woodland.TrunkSaw"), "log",
						MethodType.methodType(BlockState.class, ServerLevel.class, BlockPos.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					log = null;
				}
			}
		}
		if (log == null) {
			return null;
		}
		try {
			return (BlockState)log.invoke(level, pos, take);
		} catch (Throwable e) {
			log = null;
			return null;
		}
	}
}
