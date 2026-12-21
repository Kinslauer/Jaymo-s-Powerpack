package com.jaymospowers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiFunction;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen's torn ends ({@code com.jaymoskitchen.client.gore.torn}, ported from Limb by Limb), reached by name: Powers
 * builds against an older Kitchen. Where the Kitchen has none (an older one), every call does nothing and the bodies keep
 * their flat cross-sections ({@link Dismembered.CutKind}).
 */
final class TornLink {
	/** The overlay the Kitchen's second pass (the torn ends' insides) is drawn with: Gouges leaves those boxes alone. */
	static final int GORE_OVERLAY = 0x7EED7EED;
	/** In {@link #begin}'s mask: the torso carries a torn collar. */
	static final int COLLAR = 256;

	private static final @Nullable MethodHandle SET, KIND, BEGIN, PLANNED, SUBMIT_GORE, SPINE;

	static {
		MethodHandle set = null, kind = null, begin = null, planned = null, submitGore = null, spine = null;
		try {
			Class<?> bridge = Class.forName("com.jaymoskitchen.client.gore.torn.TornBridge");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			set = lookup.findStatic(bridge, "set", MethodType.methodType(void.class, Object.class, int.class, boolean.class, int.class, int.class,
				int.class, String.class, boolean.class));
			kind = lookup.findStatic(bridge, "kind", MethodType.methodType(void.class, Object.class, String.class));
			begin = lookup.findStatic(bridge, "begin", MethodType.methodType(int.class, Object.class, Object.class));
			planned = lookup.findStatic(bridge, "planned", MethodType.methodType(int.class, Object.class, Object.class));
			submitGore = lookup.findStatic(bridge, "submitGore", MethodType.methodType(void.class, Object.class, Object.class, PoseStack.class,
				Object.class, int.class, int.class));
			// MCA draws its villagers with another model than their renderer's: the Kitchen tears the one really drawn
			BiFunction<Object, Object, @Nullable Object> active = (renderer, state) -> renderer instanceof LivingEntityRenderer<?, ?, ?> living
				&& state instanceof LivingEntityRenderState livingState ? Dismembered.McaRef.activeModel(living, livingState, living.getModel()) : null;
			lookup.findStatic(bridge, "activeModel", MethodType.methodType(void.class, BiFunction.class)).invoke(active);
			try {
				spine = lookup.findStatic(bridge, "spine", MethodType.methodType(void.class, Object.class, int.class, int.class, int.class, double.class,
					double.class, double.class));
			} catch (ReflectiveOperationException e) {
				// a Kitchen with torn ends but no spines: heads come off without them
				spine = null;
			}
		} catch (Throwable e) {
			set = kind = begin = planned = submitGore = spine = null;
		}
		SET = set;
		KIND = kind;
		BEGIN = begin;
		PLANNED = planned;
		SUBMIT_GORE = submitGore;
		SPINE = spine;
	}

	private TornLink() {
	}

	/** What's torn on the body drawn with {@code state} (see the Kitchen's {@code TornBridge#set}); nothing torn clears it. */
	static void set(Object state, int stumps, boolean neck, int severed, int clean, int seed, String kind, boolean gore) {
		if (SET != null) {
			try {
				SET.invokeExact(state, stumps, neck, severed, clean, seed, kind, gore);
			} catch (Throwable e) {
				// (nothing torn this time)
			}
		}
	}

	/**
	 * Whether the severed head drawn with {@code state} (after {@link #set}) has its spine hanging from it (the Kitchen's
	 * {@code TornBridge#spine}): {@code spine} 0 none, 1 hanging, 2 still coming out; {@code key} the head's entity id,
	 * {@code blood} its blood (RGB, -1 for none), {@code x}, {@code y}, {@code z} where its entity is.
	 */
	static void spine(Object state, int key, int spine, int blood, double x, double y, double z) {
		if (SPINE != null) {
			try {
				SPINE.invokeExact(state, key, spine, blood, x, y, z);
			} catch (Throwable e) {
				// (drawn without it)
			}
		}
	}

	/** Nothing torn on {@code state}. */
	static void clear(Object state) {
		set(state, 0, false, 0, 0, 0, "flesh", false);
	}

	/** The kind already-torn {@code state} (a corpse's, set by the Kitchen) tears in. */
	static void kind(Object state, String kind) {
		if (KIND != null) {
			try {
				KIND.invokeExact(state, kind);
			} catch (Throwable e) {
				// (left as the Kitchen read it)
			}
		}
	}

	/** The parts {@code model} draws torn for {@code state} this draw (part bits, and {@link #COLLAR}); they stay shown and full length. */
	static int begin(Model<?> model, Object state) {
		if (BEGIN == null) {
			return 0;
		}
		try {
			return (int) BEGIN.invokeExact((Object) model, state);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** The same as {@link #begin}, setting nothing: for the cross-sections drawn on a copy of {@code model}. */
	static int planned(Model<?> model, Object state) {
		if (PLANNED == null) {
			return 0;
		}
		try {
			return (int) PLANNED.invokeExact((Object) model, state);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Marks {@code model} as {@code state}'s own and submits its torn ends' insides (a body drawn without its renderer's layers). */
	static void submitGore(Model<?> model, Object state, PoseStack poseStack, Object collector, int light, int outline) {
		if (SUBMIT_GORE != null) {
			try {
				SUBMIT_GORE.invokeExact((Object) model, state, poseStack, collector, light, outline);
			} catch (Throwable e) {
				// (drawn without them)
			}
		}
	}
}
