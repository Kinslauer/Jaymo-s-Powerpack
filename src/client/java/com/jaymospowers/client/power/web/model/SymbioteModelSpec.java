package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebSymbioteStrain;
import java.util.Locale;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Registry of all 36 ported symbiote Blockbench suit models (Sev Champion / AiroSheanX64, with author permission),
 * mapped onto our three strains ({@link WebSymbioteStrain#BLACK}, {@link WebSymbioteStrain#RED},
 * {@link WebSymbioteStrain#WHITE}) and individually selectable for testing and customization from Symbiote Settings.
 * Built-in chest/back emblems are removed so the host's own costume emblem ({@code SymbioteEmblem}) renders across the
 * chest and back when the player has one.
 */
public enum SymbioteModelSpec {
	// --- Core strain forms ---
	/** Classic hulking symbiote brute — default big body for the Black strain. */
	GUARDIAN("guardian", Mode.ANIMATED_BODY, 1.0F, true, 21, true),
	/** Tall, jagged killer symbiote with weapon morph animations — default big/slender body for the Red strain. */
	PREDATOR("predator", Mode.ANIMATED_BODY, 1.0F, true, 21, true),
	/** Spiky negative symbiote — default big body for the purified White strain. */
	RAVOK("ravok", Mode.ATTACHED_OVERLAY, 1.04F, true, 21, true),
	/** High-detail predator with blooming petal head — swaps in during Red bloom or when selected. */
	PRAETYR("praetyr", Mode.ANIMATED_BODY, 1.0F, true, 21, true),
	/** Tactical armored symbiote suit — player-scale overlay. */
	AGENT("agent", Mode.ATTACHED_OVERLAY, 1.02F, true, 21, true),
	/** Compact negative humanoid overlay — alternate slim White suit. */
	NEGATIVE("negative", Mode.ATTACHED_OVERLAY, 1.02F, true, 21, true),
	/** Dark knightly living-plate symbiote armor — player-scale overlay. */
	ALL_BLACK("all_black", Mode.ATTACHED_OVERLAY, 1.03F, true, 21, true),

	// --- Guardian & brute bodies ---
	BIOHAZARD("biohazard", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	ECLIPSE("eclipse", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	NETHERRACK("netherrack", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	VIRIDIAN("viridian", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	HYBRID("hybrid", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	VOIDBORN("voidborn", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	BEITHIR("beithir", Mode.ANIMATED_BODY, 1.0F, false, 11, false),

	// --- Predator & stalker bodies ---
	CYANIDE("cyanide", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	JUGGERNAUT("juggernaut", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	NYCTUS("nyctus", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	REAPER("reaper", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	VHARAXIS("vharaxis", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	CORPUS("corpus", Mode.ANIMATED_BODY, 1.0F, false, 11, false),
	FEBRIS("febris", Mode.JOINTED_BODY, 1.0F, false, 11, false),

	// --- Royal, knight & slim humanoid bodies ---
	PRINCE("prince", Mode.ANIMATED_BODY, 1.0F, false, 11, false),
	VAELTHORN("vaelthorn", Mode.ATTACHED_OVERLAY, 1.02F, true, 11, true),
	VEYL("veyl", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	THALASEL("thalasel", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	MAEVE("maeve", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	MIRRA("mirra", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	NEXUS("nexus", Mode.JOINTED_BODY, 1.02F, true, 11, true),
	PLASMA("plasma", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	GOLDEN_KNIGHT("golden_knight", Mode.ATTACHED_OVERLAY, 1.02F, true, 11, true),
	MAUL("maul", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	ORRYX("orryx", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	VESPERA("vespera", Mode.ANIMATED_BODY, 1.0F, true, 11, true),
	FAESARAL_SMALL("faesaral_small", Mode.ATTACHED_OVERLAY, 1.02F, false, 0, false),
	HYPERION("hyperion", Mode.ATTACHED_OVERLAY, 1.02F, false, 0, false),
	LUXUMBRA("luxumbra", Mode.ATTACHED_OVERLAY, 1.02F, true, 11, false);

	public enum Mode {
		/** Full-body Blockbench model animated by its embedded keyframes + player head look. */
		ANIMATED_BODY,
		/** Full-body Blockbench model with no keyframes of its own: it stands on its own joints, turned by the wearer's limbs. */
		JOINTED_BODY,
		/** Player-limb-attached overlay whose bones follow Minecraft's PlayerModel parts. */
		ATTACHED_OVERLAY
	}

	private static final String BASE_MICRO_PATH = "textures/entity/symbiote_models/micro_tendril_base.png";

	public final String id;
	public final Mode mode;
	public final float scale;
	public final Identifier modelPath;
	public final Identifier texture;
	public final @Nullable Identifier emissiveTexture;
	public final Identifier microTendrilTexture;
	public final Identifier[] transformStages;

	SymbioteModelSpec(String id, Mode mode, float scale, boolean hasEmissive, int stageCount, boolean hasMicro) {
		this.id = id;
		this.mode = mode;
		this.scale = scale;
		this.modelPath = JaymosPowers.id("symbiote_models/" + id + ".bbmodel");
		this.texture = JaymosPowers.id("textures/entity/symbiote_models/" + id + ".png");
		this.emissiveTexture = hasEmissive ? JaymosPowers.id("textures/entity/symbiote_models/" + id + "_emissive.png") : null;
		this.microTendrilTexture = JaymosPowers.id(hasMicro
			? "textures/entity/symbiote_models/micro_tendril_" + id + ".png"
			: BASE_MICRO_PATH);
		this.transformStages = new Identifier[stageCount];
		for (int i = 0; i < stageCount; i++) {
			this.transformStages[i] = JaymosPowers.id(
				String.format(Locale.ROOT, "textures/entity/symbiote_models/%s_transform/stage_%02d.png", id, i));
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

	/** Default thin-suit overlay model for a strain. */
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
