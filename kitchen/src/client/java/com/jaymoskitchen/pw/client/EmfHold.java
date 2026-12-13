package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.JaymosPowers;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Keeps Entity Model Features (LGPL-3.0, by Traben; not compiled against, reached by reflection) paused for a player while
 * one of our poses or clips is on them, as Powers' {@code EmfCompat#hold} does. EMF runs Fresh Animations: Player
 * Extension on the player model, and it animates the model again as it is drawn, after our poses and Player Animation
 * Library's clips are laid on: unpaused, its arms came back over them. Dege (clip 2026-12-12 22-30-20): "the third person
 * block animations dont seem to work". In F5 a raised guard showed only the game's plain held-item block, the same on
 * the high, middle and low lines, and the stance didn't show either. EMF's own pause for Player Animation Library can be
 * lifted by Touch'n Motion (its EMF Compat Core lifts EMF's pauses for a player it holds a pose for); this per-player pause
 * nothing else lifts.
 */
final class EmfHold {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("entity_model_features");
	/** The players we paused EMF for ourselves, by entity id. */
	private static final IntOpenHashSet HELD = new IntOpenHashSet();
	private static boolean looked, broken;
	private static @Nullable Method pause, resume;
	private static @Nullable Field paused;

	private EmfHold() {
	}

	/** Pauses EMF for entity {@code id} while {@code posed}, and lifts our pause once it isn't. A pause someone else put on is theirs to lift. */
	static void hold(int id, boolean posed) {
		if (!LOADED || broken || posed == HELD.contains(id) || !look()) {
			return;
		}
		Entity entity = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
		if (entity == null) {
			HELD.remove(id);
			return;
		}
		try {
			if (!posed) {
				resume.invoke(null, entity);
				HELD.remove(id);
			} else if (!(paused.get(null) instanceof Collection<?> all && all.contains(entity.getUUID()))) {
				pause.invoke(null, entity);
				HELD.add(id);
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			broken = true;
			JaymosPowers.LOGGER.warn("Couldn't pause Entity Model Features for a posed player; Fresh Animations may cover our poses", e);
		}
	}

	private static boolean look() {
		if (looked) {
			return !broken;
		}
		looked = true;
		try {
			Class<?> api = Class.forName("traben.entity_model_features.EMFAnimationApi");
			pause = single(api, "pauseAllCustomAnimationsForEntity");
			resume = single(api, "resumeAllCustomAnimationsForEntity");
			paused = Class.forName("traben.entity_model_features.utils.EMFAnimationPauseHandler").getField("entitiesPaused");
			if (pause == null || resume == null || !Modifier.isStatic(paused.getModifiers())) {
				throw new NoSuchMethodException("EMFAnimationApi's per-entity pause");
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			broken = true;
			JaymosPowers.LOGGER.warn("Couldn't find Entity Model Features' animation pause; Fresh Animations may cover our poses", e);
		}
		return !broken;
	}

	/** The public static one-argument method {@code name} of {@code type}, or null. */
	private static @Nullable Method single(Class<?> type, String name) {
		for (Method method : type.getMethods()) {
			if (method.getName().equals(name) && method.getParameterCount() == 1 && Modifier.isStatic(method.getModifiers())) {
				return method;
			}
		}
		return null;
	}
}
