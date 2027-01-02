package com.jaymoskitchen.client.corpse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * (0.4.37) A body that lost parts before it died (a head, an arm, a leg: see {@code CorpseEntity#missing}) is drawn
 * without them (a limb that can tear is drawn as its torn stump instead: {@code client.gore.torn.TornDraw}). Set on the body's render state by {@code CorpseRenderer}; the parts are hidden by name right after the
 * model animates and shown again once it's drawn (see {@code ModelFeatureRendererMixin}), so a model shared by many
 * bodies is never left missing anything. After the game's own names come Jaymo's Kingdoms' Blockbench mobs' (a zombie
 * knight's "hi_head", "arm_right"; a revenant's "neck", "armR0").
 */
public final class Severed {
	public static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:missing_parts");
	/** By bit (head, right arm, left arm, right leg, left leg): the model parts that make it up. */
	private static final String[][] NAMES = {
		{"head", "hat", "nose", "hi_head", "neck"}, {"right_arm", "right_sleeve", "arm_right", "armR0", "right_front_leg"},
		{"left_arm", "left_sleeve", "arm_left", "armL0", "left_front_leg"}, {"right_leg", "right_pants", "leg_right", "legR0", "right_hind_leg"},
		{"left_leg", "left_pants", "leg_left", "legL0", "left_hind_leg"}};
	/** A blaze's twelve rods and a breeze's ring of them, fallen free as it died (CorpseEntity#PART_RODS). */
	private static final String[] RODS = {"part0", "part1", "part2", "part3", "part4", "part5", "part6", "part7", "part8", "part9",
		"part10", "part11", "rods"};
	private static final Map<ModelPart, Function<String, ModelPart>> LOOKUPS = new WeakHashMap<>();
	private static final List<ModelPart> HIDDEN = new ArrayList<>();
	/** Parts the model had hidden that are drawn for this draw (an illager's own arms, unfolded). */
	private static final List<ModelPart> SHOWN = new ArrayList<>();

	private Severed() {
	}

	/** The model's own part for part bit {@code index} (0 head ... 4 left leg): the first of its names it has, or null. */
	public static @Nullable ModelPart part(ModelPart root, int index) {
		for (String name : NAMES[index]) {
			ModelPart found = find(root, name);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** The names a model's trunk goes by, in the order looked for. */
	private static final String[] TRUNKS = {"body", "torso", "Body", "Torso", "tulow", "chest"};

	/** The model's trunk: the first of its names it has that draws a box, or null. */
	static @Nullable ModelPart trunk(ModelPart root) {
		for (String name : TRUNKS) {
			ModelPart found = find(root, name);
			if (found != null && !((com.jaymoskitchen.client.mixin.ModelPartAccessor) (Object) found).jaymoskitchen$cubes().isEmpty()) {
				return found;
			}
		}
		return null;
	}

	/** The model part names of part bit {@code index} (0 head, 1 right arm, 2 left arm, 3 right leg, 4 left leg). */
	static String[] names(int index) {
		return NAMES[index];
	}

	public static @Nullable Integer of(int missing) {
		return missing == 0 ? null : missing;
	}

	/**
	 * What a body is drawn without: the parts it lost ({@code missing}) and the parts it has faded from ({@code hidden}); with
	 * streamer safe on, only the fading (the body isn't drawn torn).
	 */
	public static @Nullable Integer of(int missing, int hidden) {
		return of(StreamerSafe.on() ? hidden : missing | hidden);
	}

	public static void hide(Model<?> model, Object state) {
		if (!(state instanceof EntityRenderState renderState)) {
			return;
		}
		Integer missing = renderState.getData(KEY);
		if (missing == null) {
			return;
		}
		ModelPart root = model.root();
		// a lost limb drawn as its torn stump stays shown: its box draws the stump (see TornDraw)
		int torn = com.jaymoskitchen.client.gore.torn.TornDraw.begin(model, state);
		if ((missing & 0b110) != 0) {
			// (first: it shows both arms, and the lost one is hidden below)
			unfoldArms(root);
		}
		for (int i = 0; i < NAMES.length; i++) {
			if ((missing & 1 << i) != 0 && (torn & 1 << i) == 0) {
				hide(root, NAMES[i]);
			}
		}
		if ((missing & com.jaymoskitchen.corpse.CorpseEntity.PART_RODS) != 0) {
			hide(root, RODS);
		}
	}

	private static void hide(ModelPart root, String[] names) {
		for (String name : names) {
			ModelPart part = find(root, name);
			if (part != null && part.visible) {
				part.visible = false;
				HIDDEN.add(part);
			}
		}
	}

	/**
	 * Andy (2026-12-11), on pillagers: "an arm came off but the body still had both arms". An illager draws its arms folded
	 * across its chest as one more part ({@code arms}) and hides its own two while they are: a body that lost an arm can't
	 * fold them, so the folded pair is hidden and the arm it kept hangs at its side.
	 */
	private static void unfoldArms(ModelPart root) {
		ModelPart folded = root.hasChild("arms") ? root.getChild("arms") : null;
		if (folded == null || !folded.visible) {
			return;
		}
		folded.visible = false;
		HIDDEN.add(folded);
		for (String name : new String[] {"right_arm", "left_arm"}) {
			ModelPart arm = root.hasChild(name) ? root.getChild(name) : null;
			if (arm != null && !arm.visible && !HIDDEN.contains(arm)) {
				arm.visible = true;
				SHOWN.add(arm);
			}
		}
	}

	public static void restore() {
		if (!HIDDEN.isEmpty()) {
			for (ModelPart part : HIDDEN) {
				part.visible = true;
			}
			HIDDEN.clear();
		}
		if (!SHOWN.isEmpty()) {
			for (ModelPart part : SHOWN) {
				part.visible = false;
			}
			SHOWN.clear();
		}
	}

	private static @Nullable ModelPart find(ModelPart root, String name) {
		if (root.hasChild(name)) {
			return root.getChild(name);
		}
		try {
			if (root.getClass().getName().startsWith("traben.entity_model_features.")) {
				// a resource pack's model (Entity Model Features) swaps its parts' children as it changes variant: a lookup
				// kept from an earlier draw would find parts no longer drawn
				return root.createPartLookup().apply(name);
			}
			return LOOKUPS.computeIfAbsent(root, ModelPart::createPartLookup).apply(name);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
