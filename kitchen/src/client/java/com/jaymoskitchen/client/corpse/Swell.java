package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.client.mixin.ModelPartAccessor;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Wear;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-31, on Red Dead Redemption 2's dead): "body decomposition and corpse bloating". A rotting body's shape
 * changes with its skin ({@link RotPaint}): its trunk swells ({@link CorpseEntity#swell}) till it bursts, then what's left
 * dries and shrinks onto the bones ({@link Wear#drying}), so the skeleton it leaves is about the size of the body that was
 * there. Set on the body's render state; the model's own parts are scaled about their middles right after it's posed
 * ({@code RagdollModelMixin}) and put back once it's drawn, as {@link Severed}'s are. Whatever is drawn on the same pose
 * (clothes, armour) swells with it; only the body itself ({@link #body}) shrinks, so armour comes to hang loose.
 */
public final class Swell {
	/** How a body is out of shape: how swollen, how dried (0 to 1 each). */
	record Shape(float swell, float dry) {
	}

	static final RenderStateDataKey<Shape> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:swell");
	/** At its fullest a trunk is this much thicker through its thin side and across its wide one, and its limbs and neck this much. */
	private static final float THIN_SIDE = 0.7F, WIDE_SIDE = 0.2F, LIMBS = 0.12F;
	/** Dried right out, limbs keep this share of their thickness, and the trunk this. */
	private static final float LIMB_DRY = 0.66F, TRUNK_DRY = 0.74F, HEAD_DRY = 0.94F;

	/** The models that are bodies (skin, hide, and the clothes MCA draws tight on them), not armour worn over one. */
	private static final Set<Model<?>> BODIES = Collections.newSetFromMap(new WeakHashMap<>());
	private static final List<ModelPart> CHANGED = new ArrayList<>();
	private static final List<float[]> WAS = new ArrayList<>();

	private Swell() {
	}

	/** {@code model} is a body itself: it shrinks as it dries. */
	public static void body(Model<?> model) {
		BODIES.add(model);
	}

	/** Sets how {@code corpse} is out of shape on {@code state}, which {@code model} is drawn with (null: its models are told of elsewhere). */
	static void mark(CorpseEntity corpse, EntityRenderState state, @Nullable Model<?> model) {
		boolean plain = StreamerSafe.on() || Wear.flag(corpse.wear(), Wear.FRAME_BIT);
		float swell = plain ? 0.0F : corpse.swell(), dry = plain ? 0.0F : Wear.drying(corpse.rotShare());
		state.setData(KEY, swell < 0.01F && dry < 0.01F ? null : new Shape(swell, dry));
		if (model != null) {
			body(model);
		}
	}

	public static void apply(Model<?> model, Object state) {
		Shape shape = state instanceof EntityRenderState renderState ? renderState.getData(KEY) : null;
		if (shape != null) {
			shape(model.root(), shape.swell(), BODIES.contains(model) ? shape.dry() : 0.0F);
		}
	}

	static void shape(ModelPart root, float swell, float dry) {
		ModelPart trunk = Severed.trunk(root);
		if (trunk != null) {
			// a trunk its legs and head hang from would carry them along: it hardly swells
			boolean carries = false;
			for (int i = 0; i < 5 && !carries; i++) {
				for (String name : Severed.names(i)) {
					carries |= trunk.hasChild(name);
				}
			}
			float share = carries ? 0.3F : 1.0F, thin = 1.0F + THIN_SIDE * swell * share, wide = 1.0F + WIDE_SIDE * swell * share;
			float shrunk = 1.0F - (1.0F - TRUNK_DRY) * dry * share;
			scale(trunk, thin * shrunk, wide * shrunk);
		}
		for (int i = 0; i < 5; i++) {
			ModelPart part = Severed.part(root, i);
			if (part != null) {
				float by = (1.0F + LIMBS * swell) * (1.0F - (1.0F - (i == 0 ? HEAD_DRY : LIMB_DRY)) * dry);
				ModelPart upper = half(part, "jaymoskitchen_upper"), lower = half(part, "jaymoskitchen_lower");
				if (upper != null && lower != null) {
					// bent at the knee or elbow (LimbSplitter): each half by its own length, or the lower one would be cut short
					scale(upper, by, by);
					scale(lower, by, by);
				} else {
					scale(part, by, by);
				}
			}
		}
		if (dry > 0.0F) {
			// MCA's chest is a part of its own beside the trunk: it goes flat with it
			for (String name : CHEST) {
				ModelPart chest = root.hasChild(name) ? root.getChild(name) : null;
				if (chest != null) {
					CHANGED.add(chest);
					WAS.add(new float[] {chest.x, chest.y, chest.z, chest.xScale, chest.yScale, chest.zScale});
					chest.xScale *= 1.0F - (1.0F - TRUNK_DRY) * dry;
					chest.yScale *= 1.0F - dry;
					chest.zScale *= 1.0F - dry;
				}
			}
		}
	}

	private static final String[] CHEST = {"breasts", "breastplate"};

	/** One of a bent limb's two halves while it's drawn as them, else null. */
	private static @Nullable ModelPart half(ModelPart limb, String name) {
		ModelPart half = limb.hasChild(name) ? limb.getChild(name) : null;
		return half != null && half.visible ? half : null;
	}

	/** {@code part} made {@code thin} times as thick through its thinnest side and {@code wide} across the next, its length kept, about its box's middle. */
	private static void scale(ModelPart part, float thin, float wide) {
		ModelPart.Cube box = null;
		float most = 0.0F;
		for (ModelPart.Cube cube : ((ModelPartAccessor) (Object) part).jaymoskitchen$cubes()) {
			float volume = (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
			if (volume > most) {
				most = volume;
				box = cube;
			}
		}
		if (box == null) {
			// only a pivot for other parts: nothing of its own to swell
			return;
		}
		float x = box.maxX - box.minX, y = box.maxY - box.minY, z = box.maxZ - box.minZ;
		float longest = Math.max(x, Math.max(y, z)), thinnest = Math.min(x, Math.min(y, z));
		float sx = by(x, longest, thinnest, thin, wide), sy = by(y, longest, thinnest, thin, wide), sz = by(z, longest, thinnest, thin, wide);
		CHANGED.add(part);
		WAS.add(new float[] {part.x, part.y, part.z, part.xScale, part.yScale, part.zScale});
		Vector3f shift = new Vector3f((box.minX + box.maxX) * 0.5F * part.xScale * (1.0F - sx), (box.minY + box.maxY) * 0.5F * part.yScale * (1.0F - sy),
			(box.minZ + box.maxZ) * 0.5F * part.zScale * (1.0F - sz)).rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
		part.x += shift.x;
		part.y += shift.y;
		part.z += shift.z;
		part.xScale *= sx;
		part.yScale *= sy;
		part.zScale *= sz;
	}

	/** A side's scale: the longest keeps its length (a cube, a head, is scaled all round). */
	private static float by(float side, float longest, float thinnest, float thin, float wide) {
		if (longest - thinnest < 0.5F) {
			return wide;
		}
		return side == longest ? 1.0F : side == thinnest ? thin : wide;
	}

	/** The last model's parts put back as they were. */
	public static void restore() {
		for (int i = CHANGED.size() - 1; i >= 0; i--) {
			ModelPart part = CHANGED.get(i);
			float[] was = WAS.get(i);
			part.x = was[0];
			part.y = was[1];
			part.z = was[2];
			part.xScale = was[3];
			part.yScale = was[4];
			part.zScale = was[5];
		}
		CHANGED.clear();
		WAS.clear();
	}
}
