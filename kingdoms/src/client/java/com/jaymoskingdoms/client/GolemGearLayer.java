package com.jaymoskingdoms.client;

import com.jaymoskingdoms.EarthGolem;
import com.jaymoskingdoms.GolemGear;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.model.animal.golem.IronGolemModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.IronGolemRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.IronGolemRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/**
 * A town golem's armour and arms ({@link GolemGear}) over its body and its painted dress, and the boulders and turf on an
 * earth Sorcerer's golem. A set is a few hundred faces in two to five textures, read the first time one is seen; past
 * {@link #FAR} blocks its small things (lantern, chains, bells) are left out, sooner in low-end mode.
 */
public final class GolemGearLayer extends RenderLayer<IronGolemRenderState, IronGolemModel> {
	/** Beyond this (blocks) the small things aren't drawn; in low-end mode, beyond the second. */
	private static final double FAR = 48.0, FAR_LOW = 16.0;
	private static final String EARTH = "earth";

	private final Map<String, List<GolemGearModel>> sets = new HashMap<>();

	private GolemGearLayer(IronGolemRenderer renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof IronGolemRenderer iron) {
				helper.register(new GolemGearLayer(iron));
			}
		});
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (!(state instanceof IronGolemRenderState)) {
			return;
		}
		GolemGearModel.Look look = null;
		if (entity instanceof EarthGolem) {
			look = new GolemGearModel.Look(EARTH, GolemGear.FULL, 0, 0, 0xFFFFFF, false);
		} else {
			GolemGear.Worn worn = entity.getAttached(GolemGear.WORN);
			GolemGear.Kind kind = worn == null ? null : worn.kind();
			if (kind != null) {
				look = new GolemGearModel.Look(kind.key, worn.pieces(), kind.weapon(entity), kind.crest(entity), worn.color(),
					Boolean.TRUE.equals(entity.getAttached(GolemGear.RAISED)));
			}
		}
		state.setData(GolemGearModel.LOOK, look);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, IronGolemRenderState state, float yaw, float pitch) {
		GolemGearModel.Look look = state.getData(GolemGearModel.LOOK);
		if (look == null || state.isInvisible) {
			return;
		}
		double far = RankCrests.lowEnd() ? FAR_LOW : FAR;
		boolean small = look.set().equals(EARTH) || state.distanceToCameraSq < far * far;
		for (GolemGearModel model : this.sets.computeIfAbsent(look.set(), set -> GolemGearModel.load(set, this::getParentModel))) {
			if (model.game && !small || !model.worn(look)) {
				continue;
			}
			collector.submitModel(model, state, pose, RenderTypes.entityCutout(model.texture), model.lit ? ScryingOrbRenderer.FULL_BRIGHT : light,
				OverlayTexture.NO_OVERLAY, model.dyed ? 0xFF000000 | look.color() : -1, null, state.outlineColor);
		}
	}
}
