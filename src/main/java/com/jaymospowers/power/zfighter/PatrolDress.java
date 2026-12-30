package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol's uniforms, one for each rank. They are Kingdoms' ({@code PatrolUniforms}, called by reflection): without it, or
 * without MCA, nobody is dressed and nothing here does anything.
 */
public final class PatrolDress {
	private static @Nullable Method dress, worn;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> uniforms = Class.forName("com.jaymoskingdoms.PatrolUniforms");
				dress = uniforms.getMethod("dress", LivingEntity.class, int.class);
				worn = uniforms.getMethod("worn", LivingEntity.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				// (an older Kingdoms: they wear what they have)
				dress = null;
				worn = null;
			}
		}
	}

	private PatrolDress() {
	}

	/** {@code who} is put in the uniform of {@code rank} (0 Rookie to 4 Commander). */
	public static void issue(LivingEntity who, int rank) {
		if (dress != null) {
			try {
				dress.invoke(null, who, rank);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't dress {} for the Patrol", who, e);
			}
		}
	}

	/** The rank of the uniform {@code who} has on, or -1 for none. */
	public static int worn(LivingEntity who) {
		if (worn != null) {
			try {
				return (int)worn.invoke(null, who);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't tell what {} wears", who, e);
			}
		}
		return -1;
	}

	/** {@code player}, an officer in the uniform of another rank than theirs, changes into their own. One in other clothes keeps them. */
	static void keepUp(Player player, int rank) {
		int on = worn(player);
		if (on >= 0 && on != rank) {
			issue(player, rank);
		}
	}
}
