package com.jaymospowers.client.power.web.model;

import com.jaymospowers.client.costume.SymbioteEmblem;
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
	/** Model selection mode id: automatic strain default ({@code BLACK -> GUARDIAN}, {@code RED -> PREDATOR}, {@code WHITE -> RAVOK}). */
	public static final String MODE_AUTO = "auto";
	/** Model selection mode id: original procedural {@code WebHulk} / {@code WebSlender} meshes. */
	public static final String MODE_VANILLA = "vanilla";

	private static String selectedModel = MODE_AUTO;
	private static boolean extraVisualsEnabled = true;
	private static boolean blockyTendrilsEnabled = true;

	private SymbioteSuitRenderer() {
	}

	public static String selectedModel() {
		return selectedModel;
	}

	public static void setSelectedModel(@Nullable String id) {
		if (id == null || id.isEmpty() || MODE_AUTO.equalsIgnoreCase(id)) {
			selectedModel = MODE_AUTO;
		} else if (MODE_VANILLA.equalsIgnoreCase(id)) {
			selectedModel = MODE_VANILLA;
		} else {
			SymbioteModelSpec spec = SymbioteModelSpec.byId(id);
			selectedModel = spec != null ? spec.id : MODE_AUTO;
		}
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

	/** Cycles forward or backward through {@code auto -> <all 36 models> -> vanilla}. */
	public static String stepModelChoice(int dir) {
		SymbioteModelSpec[] all = SymbioteModelSpec.values();
		int total = all.length + 2;
		int cur = 0;
		if (MODE_VANILLA.equals(selectedModel)) {
			cur = total - 1;
		} else if (!MODE_AUTO.equals(selectedModel)) {
			for (int i = 0; i < all.length; i++) {
				if (all[i].id.equals(selectedModel)) {
					cur = i + 1;
					break;
				}
			}
		}
		int next = Math.floorMod(cur + dir, total);
		if (next == 0) {
			return MODE_AUTO;
		}
		if (next == total - 1) {
			return MODE_VANILLA;
		}
		return all[next - 1].id;
	}

	/** Cycles forward to the next model choice. */
	public static String nextModelChoice() {
		return stepModelChoice(1);
	}

	/** Resolves which ported model spec to draw for this render state, or null when using original procedural meshes. */
	public static @Nullable SymbioteModelSpec resolve(AvatarRenderState state) {
		if (MODE_VANILLA.equals(selectedModel)) {
			return null;
		}
		if (!MODE_AUTO.equals(selectedModel)) {
			SymbioteModelSpec explicit = SymbioteModelSpec.byId(selectedModel);
			if (explicit != null) {
				return explicit;
			}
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
		if (!MODE_AUTO.equals(selectedModel)) {
			SymbioteModelSpec explicit = SymbioteModelSpec.byId(selectedModel);
			if (explicit != null) {
				return explicit;
			}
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
		return spec != null && spec.mode == SymbioteModelSpec.Mode.ANIMATED_BODY;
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
		Identifier emblem = progress >= 0.65F && !state.isInvisible ? SymbioteEmblem.raw(state) : null;

		if (spec.mode == SymbioteModelSpec.Mode.ANIMATED_BODY) {
			SymbioteBbModel.Animation anim = pickIntermediaryAnimation(model, state, progress);
			double animTime = state.ageInTicks / 20.0D;
			float smooth = SymbioteExtraVisuals.growthBridge(progress);
			float scale = spec.scale * (1.014F - 0.014F * smooth);
			model.submitAnimated(poseStack, collector, RenderTypes.entityCutout(tex), lightCoords,
				anim, animTime, state.yRot, state.xRot, scale, skipHead);
			if (emblem != null) {
				model.submitAnimatedEmblem(poseStack, collector.order(2), RenderTypes.entityCutout(emblem), lightCoords,
					anim, animTime, scale);
			}
			if (spec.emissiveTexture != null && progress >= 0.85F && !state.isInvisible) {
				model.submitAnimated(poseStack, collector.order(3), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, anim, animTime, state.yRot, state.xRot, scale * 1.003F, skipHead);
			}
		} else {
			model.submitAttached(poseStack, collector, RenderTypes.entityCutout(tex), lightCoords, parent, spec.scale, skipHead);
			if (emblem != null) {
				model.submitAttachedEmblem(poseStack, collector.order(2), RenderTypes.entityCutout(emblem), lightCoords,
					parent, spec.scale);
			}
			if (spec.emissiveTexture != null && progress >= 0.85F && !state.isInvisible) {
				model.submitAttached(poseStack, collector.order(3), RenderTypes.eyes(spec.emissiveTexture),
					LightCoordsUtil.FULL_BRIGHT, parent, spec.scale * 1.003F, skipHead);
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
		WebSymbioteStrain strain, boolean intermediary, boolean bulked, boolean rightArm, float ageInTicks) {
		SymbioteModelSpec spec = resolve(strain);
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
		WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);

		if (growth != null) {
			float p = progressOf(growth);
			boolean hulk = Math.max(growth.from(), growth.to()) == 2;
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, p, hulk, ownFp, microTex);
			SymbioteExtraVisuals.submitEdgeTendrils(poseStack, collector, lightCoords, state, parent, p, ownFp, microTex);
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, p, microTex);
			return;
		}

		boolean big = WebSuitGrowth.bigBody(state);
		Float inter = state.getData(WebSymbioteClient.INTERMEDIARY);
		boolean suit = state.getData(WebSymbioteClient.SUIT) != null;
		if (!big && inter != null && inter > 0.02F) {
			float p = Mth.clamp(inter, 0.0F, 1.0F);
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, p, false, ownFp, microTex);
			if (p < 0.98F) {
				SymbioteExtraVisuals.submitEdgeTendrils(poseStack, collector, lightCoords, state, parent, p, ownFp, microTex);
			}
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, Math.max(0.65F, p), microTex);
		} else if (big || suit) {
			// Idle crawling body strands & arm micro-tendrils while wearing Living Armor / Big Suit / suit
			SymbioteExtraVisuals.submitBodyCrawl(poseStack, collector, lightCoords, state, parent, big ? 1.0F : 0.55F, big, ownFp, microTex);
			SymbioteExtraVisuals.submitMicroTendrils(poseStack, collector, lightCoords, state, parent, big ? 1.0F : 0.65F, microTex);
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
