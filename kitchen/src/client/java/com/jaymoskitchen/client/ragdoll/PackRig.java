package com.jaymoskitchen.client.ragdoll;

import java.lang.reflect.Field;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;

/**
 * Whether a resource pack has rebuilt a creature's model through Entity Model Features (Fresh Animations' iron golem,
 * wolf and most other vanilla animals). Andy: "a few models are broken like the iron golem and wolf". Such a model
 * keeps vanilla's part names only as handles. Fresh Animations' wolf hangs its head, mane and tail off {@code body}, and
 * its golem's {@code right_leg} carries both legs. So the ragdoll's limbs, turned by vanilla's names, twist the wrong
 * boxes and leave the body in pieces. On such a model the body is still laid down whole (the corpse's pose stack), and
 * its parts are left to the pack. Humanoid models are left out: their ragdolls are drawn on our own player layers or
 * on vanilla-shaped humanoids. Asked by reflection (Kitchen doesn't build against Entity Model Features), once.
 */
public final class PackRig {
	private static final String ROOT = "traben.entity_model_features.models.parts.EMFModelPartRoot";
	private static boolean looked;
	private static Class<?> rootClass;
	private static Field custom;

	private PackRig() {
	}

	/** Whether {@code model} is a non-humanoid model a resource pack rebuilt in its own shape. */
	public static boolean of(Model<?> model) {
		if (model instanceof HumanoidModel<?>) {
			return false;
		}
		if (!looked) {
			looked = true;
			try {
				rootClass = Class.forName(ROOT);
				custom = rootClass.getField("containsCustomModel");
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				// (no Entity Model Features, or a version without the field)
				rootClass = null;
				custom = null;
			}
		}
		if (custom == null) {
			return false;
		}
		Object root = model.root();
		if (!rootClass.isInstance(root)) {
			return false;
		}
		try {
			return custom.getBoolean(root);
		} catch (ReflectiveOperationException | RuntimeException e) {
			custom = null;
			return false;
		}
	}
}
