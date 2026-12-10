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
 * without them. Set on the body's render state by {@code CorpseRenderer}; the parts are hidden by name right after the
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

	private Severed() {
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
		for (int i = 0; i < NAMES.length; i++) {
			if ((missing & 1 << i) != 0) {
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

	public static void restore() {
		if (!HIDDEN.isEmpty()) {
			for (ModelPart part : HIDDEN) {
				part.visible = true;
			}
			HIDDEN.clear();
		}
	}

	private static @Nullable ModelPart find(ModelPart root, String name) {
		if (root.hasChild(name)) {
			return root.getChild(name);
		}
		try {
			return LOOKUPS.computeIfAbsent(root, ModelPart::createPartLookup).apply(name);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
