package com.jaymoskitchen.client.gore.torn;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiFunction;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * For Jaymo's Powers, which reaches the Kitchen by name (it builds against an older Kitchen): what it tears on the bodies
 * it draws, and where. Plain types only, so its method handles can call straight in.
 */
public final class TornBridge {
	private TornBridge() {
	}

	/**
	 * What's torn on the body drawn with {@code state}: the limbs drawn as torn stumps ({@code stumps}, part bits), its head
	 * gone ({@code neck}), or the part a severed piece is ({@code severed}); the parts a blade took ({@code clean}); the
	 * variant; what it's made of (a cut face's kind's name, as {@link TornKind} names them); whether gore is shown. Nothing
	 * torn clears it.
	 */
	public static void set(Object state, int stumps, boolean neck, int severed, int clean, int seed, String kind, boolean gore) {
		if (!(state instanceof EntityRenderState render)) {
			return;
		}
		if (stumps == 0 && !neck && severed == 0) {
			render.setData(TornDraw.STATE, null);
			return;
		}
		render.setData(TornDraw.STATE, new TornState(stumps, neck, severed, clean, seed, TornKind.named(kind), gore));
	}

	/**
	 * Whether the severed head drawn with {@code state} (set first with {@link #set}) has its spine hanging from it
	 * ({@link Spines}): {@code spine} 0 for none, 1 hanging, 2 still coming out of the body; {@code key} the head's entity id,
	 * {@code blood} its blood (RGB, -1 for none), {@code x}, {@code y}, {@code z} where its entity is this frame.
	 */
	public static void spine(Object state, int key, int spine, int blood, double x, double y, double z) {
		if (!(state instanceof EntityRenderState render)) {
			return;
		}
		if (spine == 0) {
			render.setData(Spines.TRACK, null);
			return;
		}
		Spines.Track track = Spines.track(key, spine == 2);
		track.at(x, y, z);
		track.blood(blood);
		render.setData(Spines.TRACK, track);
	}

	/** Gives the torn ends already on {@code state} (a corpse's, set by the Kitchen) the kind {@code kind}. */
	public static void kind(Object state, String kind) {
		if (state instanceof EntityRenderState render) {
			TornState torn = render.getData(TornDraw.STATE);
			if (torn != null) {
				render.setData(TornDraw.STATE, new TornState(torn.stumps(), torn.neck(), torn.severed(), torn.clean(), torn.seed(),
					TornKind.named(kind), torn.gore()));
			}
		}
	}

	/** {@link TornDraw#begin}: the parts drawn torn by {@code model} for {@code state} this draw ({@link TornDraw#COLLAR} for a collar). */
	public static int begin(Object model, Object state) {
		return model instanceof Model<?> m ? TornDraw.begin(m, state) : 0;
	}

	/** {@link TornDraw#planned}: the same, without setting anything (for the cross-sections drawn on a copy of the model). */
	public static int planned(Object model, Object state) {
		return model instanceof Model<?> m ? TornDraw.planned(m, state) : 0;
	}

	/** {@link TornDraw#submitGore}, for a body drawn without its renderer's layers. */
	public static void submitGore(Object model, Object state, PoseStack poseStack, Object collector, int light, int outline) {
		if (model instanceof Model<?> m && state instanceof EntityRenderState render && collector instanceof SubmitNodeCollector nodes) {
			TornDraw.submitGore(m, render, poseStack, nodes, light, outline);
		}
	}

	/** Which model a renderer really draws a body with ({@code (renderer, state) -> model}, null for its own). */
	public static void activeModel(BiFunction<Object, Object, @Nullable Object> active) {
		TornDraw.activeModel = active;
	}
}
