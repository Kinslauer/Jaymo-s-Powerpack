package com.jaymospowers.client.power.web.model;

import com.jaymospowers.client.FirstPersonTrim;
import com.jaymospowers.client.costume.SymbioteEmblem;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.client.power.web.WebBloom;
import com.jaymospowers.client.power.web.WebMorphLayer;
import com.jaymospowers.client.power.web.WebStrainLook;
import com.jaymospowers.client.power.web.WebSuitGrowth;
import com.jaymospowers.client.power.web.WebSymbioteClient;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Coordinates ported Blockbench symbiote suit rendering, progressive reveal stages, transformation edge tendrils,
 * and Extra Visuals overlays inside Minecraft 26.3's {@link SubmitNodeCollector} pipeline.
 */
public final class SymbioteSuitRenderer {
	/** Model selection mode id: automatic strain & biome/heritage mutation (default). */
	public static final String MODE_AUTO = "auto";
	/** Model selection mode id: original procedural {@code WebHulk} / {@code WebSlender} meshes. */
	public static final String MODE_VANILLA = "vanilla";
	/** Extracted player mutation for this render state (determined by strain, biome, dimension & heritage). */
	public static final net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<SymbioteModelSpec> PLAYER_MUTATION =
		net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_player_mutation");

	private static String selectedModel = MODE_AUTO;
	private static boolean extraVisualsEnabled = true;
	private static boolean blockyTendrilsEnabled = true;

	private SymbioteSuitRenderer() {
	}

	public static boolean portedEnabled() {
		return !MODE_VANILLA.equals(selectedModel);
	}

	public static String selectedModel() {
		return selectedModel;
	}

	public static void setSelectedModel(@Nullable String id) {
		selectedModel = MODE_VANILLA.equalsIgnoreCase(id) ? MODE_VANILLA : MODE_AUTO;
	}

	public static boolean extraVisualsEnabled() {
		return extraVisualsEnabled;
	}

	public static void setExtraVisualsEnabled(boolean enabled) {
		extraVisualsEnabled = enabled;
	}

	public static boolean blockyTendrilsEnabled() {
		return blockyTendrilsEnabled;
	}

	public static void setBlockyTendrilsEnabled(boolean enabled) {
		blockyTendrilsEnabled = enabled;
	}

	/** Toggles between {@code auto} (ported mutations) and {@code vanilla} (Classic procedural meshes). */
	public static String stepModelChoice(int dir) {
		return MODE_VANILLA.equals(selectedModel) ? MODE_AUTO : MODE_VANILLA;
	}

	/** Toggles between {@code auto} and {@code vanilla}. */
	public static String nextModelChoice() {
		return stepModelChoice(1);
	}

	/** Resolves which ported model spec to draw for this render state, or null when using original procedural meshes. */
	public static @Nullable SymbioteModelSpec resolve(AvatarRenderState state) {
		if (MODE_VANILLA.equals(selectedModel)) {
			return null;
		}
		SymbioteModelSpec adapted = state.getData(PLAYER_MUTATION);
		if (adapted != null) {
			return adapted;
		}
		WebSymbioteStrain strain = WebStrainLook.of(state);
		boolean bloom = WebBloom.openLevel(state) > 0.25F;
		return SymbioteModelSpec.defaultFor(strain, bloom);
	}

	/** Resolves the ported model spec for a strain (used for first-person arms). */
	public static @Nullable SymbioteModelSpec resolve(WebSymbioteStrain strain) {
		if (MODE_VANILLA.equals(selectedModel)) {
			return null;
		}
		return SymbioteModelSpec.defaultFor(strain, false);
	}

	/**
	 * Whether a full-body ported {@code .bbmodel} currently owns this render state's intermediary Living Armor form
	 * and should hide the vanilla player body underneath so nothing pokes through.
	 */
	public static boolean hidesPlayerBody(AvatarRenderState state) {
		if (state.isInvisible || WebSuitGrowth.bigBody(state)) {
			return false;
		}
		Float inter = state.getData(WebSymbioteClient.INTERMEDIARY);
		if (inter == null || inter < 0.65F) {
			return false;
		}
		SymbioteModelSpec spec = resolve(state);
		return spec != null && spec.mode != SymbioteModelSpec.Mode.ATTACHED_OVERLAY;
	}

	/**
	 * Renders the ported Blockbench symbiote body (Guardian / Predator / Ravok or any Settings-selected form) as the
	 * intermediary Living Armor stage before stepping up to the towering Big Suit.
	 * Returns {@code true} if an intermediary ported model was submitted.
	 */
	public static boolean submitIntermediary(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
		AvatarRenderState state, PlayerModel parent) {
		Float inter = state.getData(WebSymbioteClient.INTERMEDIARY);
		if (inter == null || inter <= 0.02F) {
			return false;
		}
		SymbioteModelSpec spec = resolve(state);
		if (spec == null) {
			return false;
		}
		SymbioteBbModel model = SymbioteBbModel.load(spec.modelPath);
		if (model == null) {
			return false;
		}
		float progress = Mth.clamp(inter, 0.0F, 1.0F);
		Identifier tex = spec.textureForProgress(progress);
		boolean ownFp = WebSymbioteClient.ownFirstPerson(state);
		boolean skipHead = ownFp || WebSuitGrowth.faceShown(state);
		// (round your own eyes, chest and shoulders are all you'd see; and First-person Model hides your body's arms while your
		// hands are drawn the game's way, which these bodies' arms don't know of)
		boolean ownView = FirstPersonTrim.trims(state);
		SymbioteBbModel.Without without = new SymbioteBbModel.Without(skipHead, ownView, ownView && FirstPersonCompat.vanillaHandsShown());
		Identifier emblem = progress >= 0.65F && !state.isInvisible && !ownView ? SymbioteEmblem.raw(state) : null;

		if (spec.mode == SymbioteModelSpec.Mode.ANIMATED_BODY) {
			SymbioteBbModel.Animation anim = pickIntermediaryAnimation(model, state, progress);
			double animTime = state.ageInTicks / 20.0D;
			float smooth = SymbioteExtraVisuals.growthBridge(progress);
			float scale = spec.scale * (1.014F - 0.014F * smooth);
			model.submitAnimated(poseStack, collector, RenderTypes.entityCutout(tex), lightCoords,
				anim, animTime, state.yRot, state.xRot, scale, without);
			if (emblem != null) {
				model.submitAnimatedEmblem(poseStack, collector.order(2), RenderTypes.entityCutout(emblem), lightCoords,
					anim, animTime, scale);
			}
			if (spec.emissiveTexture != null && progress >= 0.85F && !state.isInvisible) {
				model.submitAnimated(poseStack, collector.order(3), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, anim, animTime, state.yRot, state.xRot, scale * 1.003F, without);
			}
		} else if (spec.mode == SymbioteModelSpec.Mode.JOINTED_BODY) {
			model.submitJointed(poseStack, collector, RenderTypes.entityCutout(tex), lightCoords, parent, state.yRot, state.xRot,
				spec.scale, without);
			if (emblem != null) {
				poseStack.pushPose();
				poseStack.translate(0.0F, model.jointedDrop(spec.scale), 0.0F);
				model.submitAnimatedEmblem(poseStack, collector.order(2), RenderTypes.entityCutout(emblem), lightCoords, null, 0.0D,
					spec.scale);
				poseStack.popPose();
			}
			if (spec.emissiveTexture != null && progress >= 0.85F && !state.isInvisible) {
				model.submitJointed(poseStack, collector.order(3), RenderTypes.eyes(spec.emissiveTexture), LightCoordsUtil.FULL_BRIGHT,
					parent, state.yRot, state.xRot, spec.scale * 1.003F, without);
			}
		} else {
			model.submitAttached(poseStack, collector, RenderTypes.entityCutout(tex), lightCoords, parent, spec.scale, without);
			if (emblem != null) {
				model.submitAttachedEmblem(poseStack, collector.order(2), RenderTypes.entityCutout(emblem), lightCoords,
					parent, spec.scale);
			}
			if (spec.emissiveTexture != null && progress >= 0.85F && !state.isInvisible) {
				model.submitAttached(poseStack, collector.order(3), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, parent, spec.scale * 1.003F, without);
			}
		}
		return true;
	}

	/**
	 * Renders a ported Blockbench intermediary mutation onto a powerful infested humanoid ({@code WebHostBody}).
	 * Returns {@code true} if the ported intermediary model was submitted.
	 */
	public static boolean submitHumanoidIntermediary(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
		AvatarRenderState body, PlayerModel hostModel, SymbioteModelSpec spec) {
		SymbioteBbModel model = SymbioteBbModel.load(spec.modelPath);
		if (model == null) {
			return false;
		}
		if (spec.mode == SymbioteModelSpec.Mode.ANIMATED_BODY) {
			SymbioteBbModel.Animation anim = pickIntermediaryAnimation(model, body, 1.0F);
			double animTime = body.ageInTicks / 20.0D;
			model.submitAnimated(poseStack, collector.order(1), RenderTypes.entityCutout(spec.texture), lightCoords,
				anim, animTime, body.yRot, body.xRot, spec.scale, false);
			if (spec.emissiveTexture != null) {
				model.submitAnimated(poseStack, collector.order(2), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, anim, animTime, body.yRot, body.xRot, spec.scale * 1.003F, false);
			}
		} else if (spec.mode == SymbioteModelSpec.Mode.JOINTED_BODY) {
			hostModel.setupAnim(body);
			model.submitJointed(poseStack, collector.order(1), RenderTypes.entityCutout(spec.texture), lightCoords, hostModel,
				body.yRot, body.xRot, spec.scale, false);
			if (spec.emissiveTexture != null) {
				model.submitJointed(poseStack, collector.order(2), RenderTypes.eyes(spec.emissiveTexture), LightCoordsUtil.FULL_BRIGHT,
					hostModel, body.yRot, body.xRot, spec.scale * 1.003F, false);
			}
		} else {
			hostModel.setupAnim(body);
			model.submitAttached(poseStack, collector.order(1), RenderTypes.entityCutout(spec.texture), lightCoords,
				hostModel, spec.scale, false);
			if (spec.emissiveTexture != null) {
				model.submitAttached(poseStack, collector.order(2), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, hostModel, spec.scale * 1.003F, false);
			}
		}
		return true;
	}

	/**
	 * Big Suit stage: returns {@code false} so our towering {@code WebHulk} / {@code WebSlender} Big Suit takes over
	 * above the Guardian / Predator / Ravok intermediary stage.
	 */
	public static boolean submitBigBody(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
		AvatarRenderState state, PlayerModel parent) {
		return false;
	}

	/** Submits the first-person arm of the active intermediary symbiote model plus Extra Visuals arm crawl/micro-tendrils. */
	public static boolean submitFirstPersonArm(PoseStack poseStack, SubmitNodeCollector collector, int light,
		WebSymbioteStrain strain, boolean allBlack, boolean intermediary, boolean bulked, boolean rightArm, float ageInTicks) {
		SymbioteModelSpec spec = resolve(strain);
		if (allBlack && spec != null) {
			spec = SymbioteModelSpec.ALL_BLACK;
		}
		boolean drewModel = false;
		if (intermediary && !bulked && spec != null) {
			SymbioteBbModel model = SymbioteBbModel.load(spec.modelPath);
			if (model != null) {
				model.submitFirstPersonArm(poseStack, collector, RenderTypes.entityCutout(spec.texture), light, rightArm, spec.scale);
				drewModel = true;
			}
		}
		if (extraVisualsEnabled) {
			Identifier microTex = SymbioteExtraVisuals.microTexture(spec, strain);
			float intensity = bulked ? 1.0F : (intermediary ? 0.85F : 0.65F);
			SymbioteExtraVisuals.submitFirstPersonArm(poseStack, collector, light, rightArm, intensity, ageInTicks, microTex);
		}
		return drewModel;
	}

	/** Submits active Extra Visuals overlays (BodyCrawl, MicroTendrils, EdgeTendrils, GroundEntanglement) for a player. */
	public static void submitExtraLayers(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
		AvatarRenderState state, PlayerModel parent) {
		if (!extraVisualsEnabled || state.isInvisible) {
			return;
		}
		SymbioteModelSpec spec = resolve(state);
		Identifier microTex = SymbioteExtraVisuals.textureFor(state, spec);
		boolean ownFp = WebSymbioteClient.ownFirstPerson(state);
		boolean trimmed = FirstPersonTrim.trims(state);
		WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);

		if (growth != null) {
			float p = progressOf(growth);
			boolean hulk = Math.max(growth.from(), growth.to()) == 2;
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, p, hulk, ownFp, trimmed, microTex);
			SymbioteExtraVisuals.submitEdgeTendrils(poseStack, collector, lightCoords, state, parent, p, ownFp, trimmed, microTex);
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, p, trimmed, microTex);
			return;
		}

		boolean big = WebSuitGrowth.bigBody(state);
		Float inter = state.getData(WebSymbioteClient.INTERMEDIARY);
		boolean suit = state.getData(WebSymbioteClient.SUIT) != null;
		if (!big && inter != null && inter > 0.02F) {
			float p = Mth.clamp(inter, 0.0F, 1.0F);
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, p, false, ownFp, trimmed, microTex);
			if (p < 0.98F) {
				SymbioteExtraVisuals.submitEdgeTendrils(poseStack, collector, lightCoords, state, parent, p, ownFp, trimmed, microTex);
			}
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, Math.max(0.65F, p), trimmed, microTex);
		} else if (big || suit) {
			// Idle crawling body strands & arm micro-tendrils while wearing Living Armor / Big Suit / suit
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, big ? 1.0F : 0.55F, big, ownFp, trimmed, microTex);
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, big ? 1.0F : 0.65F, trimmed, microTex);
		}

		// Ground entanglement tendrils while bracing for fall cushion or fighting a takeover hold
		Float cushion = state.getData(WebSuitGrowth.CUSHION);
		Float pull = state.getData(WebSuitGrowth.PULL);
		float entangle = Math.max(cushion != null ? cushion : 0.0F, pull != null ? pull : 0.0F);
		if (entangle > 0.05F) {
			SymbioteExtraVisuals.submitGroundEntanglement(poseStack, collector, lightCoords, state, entangle, microTex);
		}
	}

	private static float progressOf(WebSuitGrowth.Growth growth) {
		float t = Mth.clamp(growth.t(), 0.0F, 1.0F);
		return growth.to() >= growth.from() ? t : 1.0F - t;
	}

	private static SymbioteBbModel.@Nullable Animation pickIntermediaryAnimation(SymbioteBbModel model, AvatarRenderState state,
		float progress) {
		if (progress < 0.96F) {
			SymbioteBbModel.Animation tr = model.findAnimation("Transform on");
			if (tr != null) {
				return tr;
			}
		}
		if (state.getData(WebSymbioteClient.EATING) != null || state.getData(WebSymbioteClient.COUNTER_MAW) != null) {
			SymbioteBbModel.Animation bite = model.findAnimation("Bite1", "Bite", "Bite2");
			if (bite != null) {
				return bite;
			}
		}
		if (WebMorphLayer.striking(state)) {
			SymbioteBbModel.Animation atk = model.findAnimation("Attack1", "Attack2", "Claw", "Blade");
			if (atk != null) {
				return atk;
			}
		}
		float speed = state.walkAnimationSpeed;
		if (speed > 0.68F) {
			SymbioteBbModel.Animation run = model.findAnimation("Run", "Walk");
			if (run != null) {
				return run;
			}
		}
		if (speed > 0.08F) {
			SymbioteBbModel.Animation walk = model.findAnimation("Walk", "Idle");
			if (walk != null) {
				return walk;
			}
		}
		return model.findAnimation("Idle");
	}
}
