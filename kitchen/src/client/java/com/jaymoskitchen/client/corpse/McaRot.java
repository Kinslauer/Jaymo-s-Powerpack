package com.jaymoskitchen.client.corpse;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.resources.Identifier;

/** Which of MCA's layers is which, for a corpse's rot ({@code McaLayerRotMixin}): told by the layer's class name, MCA being optional. */
public final class McaRot {
	private static final Map<Class<?>, RotPaint.Coat> COATS = new ConcurrentHashMap<>();

	private McaRot() {
	}

	private static RotPaint.Coat coat(Object layer) {
		return COATS.computeIfAbsent(layer.getClass(), c -> switch (c.getSimpleName()) {
			case "ClothingLayer" -> RotPaint.Coat.CLOTH;
			case "HairLayer" -> RotPaint.Coat.HAIR;
			case "FaceLayer" -> RotPaint.Coat.FACE;
			default -> RotPaint.Coat.SKIN;
		});
	}

	/** The texture {@code layer} is drawn with: rotted, on a corpse. */
	public static Identifier texture(Object layer, Model<?> model, Object state, Identifier texture) {
		Identifier rotted = Dressed.layer(model, state, texture, coat(layer));
		if (rotted != texture) {
			Swell.body(model);
		}
		return rotted;
	}

	/** The colour {@code layer} is tinted: a dead face's eyes lose theirs, skin and hair fade to what's painted. */
	public static int tint(Object layer, Object state, int colour) {
		return coat(layer) == RotPaint.Coat.CLOTH ? colour : Dressed.tint(state, colour);
	}
}
