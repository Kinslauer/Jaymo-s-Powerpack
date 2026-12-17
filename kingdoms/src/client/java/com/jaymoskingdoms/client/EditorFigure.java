package com.jaymoskingdoms.client;

import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.236) The figure of your own character on MCA's open editor screen, which isn't in the world: so it's drawn with
 * your heritage's skin ({@code McaVerdantSkinMixin}) and its skin picker kept to your heritage ({@code McaEditorSkinMixin}).
 */
public final class EditorFigure {
	private static @Nullable Entity figure;
	/**
	 * (Andy 2026-12-17, "the starting man and woman selection screen has glitchy models, they pop in and out") the life
	 * story's stand-ins that are not the current one: the gender page draws a man and a woman in the same frame, and both
	 * are drawn later than they're set up, so both must count as the figure of you, each found by its own id.
	 */
	private static final java.util.List<Entity> others = new java.util.ArrayList<>(2);

	private EditorFigure() {
	}

	public static @Nullable Entity current() {
		return figure;
	}

	public static void set(@Nullable Entity entity) {
		figure = entity;
	}

	/** Whether {@code entity} is a figure of you: the current one, or one of the story's other stand-ins. */
	public static boolean is(@Nullable Entity entity) {
		return entity != null && (entity == figure || others.contains(entity));
	}

	/** (2026-12-17) Counts {@code entity} as a figure of you too, until {@link #forget}. */
	public static void also(Entity entity) {
		if (!others.contains(entity)) {
			others.add(entity);
		}
	}

	/** (2026-12-17) No longer counts {@code entity} as a figure of you (and lets it go if it's the current one). */
	public static void forget(@Nullable Entity entity) {
		others.remove(entity);
		if (entity != null && figure == entity) {
			figure = null;
		}
	}

	/** The figure, if {@code id} is its entity id (the editor's draws ask for it by id). */
	public static @Nullable Entity byId(int id) {
		Entity f = figure;
		if (f != null && f.getId() == id) {
			return f;
		}
		for (Entity o : others) {
			if (o.getId() == id) {
				return o;
			}
		}
		return null;
	}
}
