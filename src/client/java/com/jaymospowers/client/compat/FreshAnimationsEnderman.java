package com.jaymospowers.client.compat;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Endermen keep the game's own model, not Fresh Animations' (Andy, 2026-12-01: with Fresh Animations on, an enderman
 * was a big head over a short body, its arms and legs floating loose below; with the resource pack off it looked right).
 * Fresh Animations 1.11.1's jointed enderman doesn't come out whole through Entity Model Features on 26.3, so its name
 * goes into EMF's own list of switched-off models ({@code modelsNamesDisabled}, what EMF's settings screen fills) every
 * launch, before the resource packs load. Every other Fresh Animations model stays. Take this out once a Fresh
 * Animations update draws the enderman whole.
 */
public final class FreshAnimationsEnderman {
	/** EMF's name for the enderman's model: the {@code .jem} file name, without a namespace for the game's own mobs. */
	static final String MODEL = "enderman";

	private FreshAnimationsEnderman() {
	}

	public static void init() {
		if (FabricLoader.getInstance().isModLoaded("entity_model_features")) {
			Emf.disable(MODEL);
		}
	}

	/** Kept apart so EMF's classes are only loaded when EMF is there. */
	private static final class Emf {
		static void disable(String model) {
			traben.entity_model_features.EMF.config().getConfig().modelsNamesDisabled.add(model);
		}
	}
}
