package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebSymbioteStrain;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Registry of ported symbiote Blockbench models (Sev Champion / AiroSheanX64, with author permission), mapped onto
 * our three strains ({@link WebSymbioteStrain#BLACK}, {@link WebSymbioteStrain#RED}, {@link WebSymbioteStrain#WHITE})
 * and individually selectable for testing and customization from Symbiote Settings.
 */
public enum SymbioteModelSpec {
	/** Classic hulking symbiote brute — default big body for the Black strain. */
	GUARDIAN("guardian", Mode.ANIMATED_BODY, 1.0F, true, true),
	/** Tall, jagged killer symbiote with weapon morph animations — default big/slender body for the Red strain. */
	PREDATOR("predator", Mode.ANIMATED_BODY, 1.0F, true, true),
	/** Spiky negative symbiote — default big body for the purified White strain. */
	RAVOK("ravok", Mode.ATTACHED_OVERLAY, 1.04F, true, true),
	/** Tactical armored symbiote suit — player-scale articulated overlay. */
	AGENT("agent", Mode.ATTACHED_OVERLAY, 1.02F, true, true),
	/** Compact negative humanoid overlay — alternate slim White suit. */
	NEGATIVE("negative", Mode.ATTACHED_OVERLAY, 1.02F, true, true),
	/** Dark knightly living-plate symbiote armor — player-scale overlay. */
	ALL_BLACK("all_black", Mode.ATTACHED_OVERLAY, 1.03F, true, true),
	/** High-detail predator with blooming petal head — swaps in during panic/starving bloom or when selected. */
	PRAETYR("praetyr", Mode.ANIMATED_BODY, 1.0F, true, true);

	public enum Mode {
		/** Full-body Blockbench model animated by its embedded keyframes + player head look. */
		ANIMATED_BODY,
		/** Player-limb-attached overlay whose bones follow Minecraft's PlayerModel parts. */
		ATTACHED_OVERLAY
	}

	/** Number of evenly sampled progressive pixel-reveal frames extracted per model ({@code stage_00..20.png}). */
	public static final int TRANSFORM_STAGE_COUNT = 21;

	public final String id;
	public final Mode mode;
	public final float scale;
	public final Identifier modelPath;
	public final Identifier texture;
	public final Identifier suitTexture;
	public final @Nullable Identifier emissiveTexture;
	public final Identifier microTendrilTexture;
	public final Identifier[] transformStages;

	SymbioteModelSpec(String id, Mode mode, float scale, boolean hasEmissive, boolean hasStages) {
		this.id = id;
		this.mode = mode;
		this.scale = scale;
		this.modelPath = JaymosPowers.id("symbiote_models/" + id + ".bbmodel");
		this.texture = JaymosPowers.id("textures/entity/symbiote_models/" + id + ".png");
		this.suitTexture = JaymosPowers.id("textures/entity/symbiote_models/" + id + "_suit.png");
		this.emissiveTexture = hasEmissive ? JaymosPowers.id("textures/entity/symbiote_models/" + id + "_emissive.png") : null;
		this.microTendrilTexture = JaymosPowers.id("textures/entity/symbiote_models/micro_tendril_" + id + ".png");
		if (hasStages) {
			this.transformStages = new Identifier[TRANSFORM_STAGE_COUNT];
			for (int i = 0; i < TRANSFORM_STAGE_COUNT; i++) {
				this.transformStages[i] = JaymosPowers.id(
					String.format(java.util.Locale.ROOT, "textures/entity/symbiote_models/%s_transform/stage_%02d.png", id, i));
			}
		} else {
			this.transformStages = new Identifier[0];
		}
	}

	/** Default big-body model assigned to each of our symbiote strains. */
	public static SymbioteModelSpec defaultFor(WebSymbioteStrain strain, boolean bloomOpen) {
		if (bloomOpen && strain == WebSymbioteStrain.RED) {
			return PRAETYR;
		}
		return switch (strain) {
			case BLACK -> GUARDIAN;
			case RED -> PREDATOR;
			case WHITE -> RAVOK;
		};
	}

	/** Default thin-suit overlay model for a strain (used when the player opts into ported thin suits or transforms). */
	public static SymbioteModelSpec thinFor(WebSymbioteStrain strain) {
		return switch (strain) {
			case BLACK -> ALL_BLACK;
			case RED -> PREDATOR;
			case WHITE -> NEGATIVE;
		};
	}

	/** Looks up a spec by its lowercase id, or null if not found (e.g. {@code "auto"} or {@code "vanilla"}). */
	public static @Nullable SymbioteModelSpec byId(@Nullable String id) {
		if (id == null || id.isEmpty()) {
			return null;
		}
		for (SymbioteModelSpec spec : values()) {
			if (spec.id.equalsIgnoreCase(id)) {
				return spec;
			}
		}
		return null;
	}

	/**
	 * Returns the progressive reveal texture for progress {@code p} in {@code [0, 1]} (0 = earliest pixels appearing,
	 * 1 = complete base texture).
	 */
	public Identifier textureForProgress(float p) {
		if (p >= 0.98F || this.transformStages.length == 0) {
			return this.texture;
		}
		int idx = Mth.clamp((int)Math.floor(Mth.clamp(p, 0.0F, 1.0F) * (this.transformStages.length - 1)), 0, this.transformStages.length - 1);
		return this.transformStages[idx];
	}
}
