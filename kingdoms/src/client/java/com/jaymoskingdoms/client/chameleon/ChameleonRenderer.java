/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * client/renderer/entity/ChameleonEntityRenderer.java, entity/state/ChameleonRenderState.java,
 * layer/ChameleonColorLayer.java and layer/ChameleonTongueLayer.java), GNU General Public License v3: see
 * kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: the render state and the two layers live in this file; a mob renderer that halves the young instead of a
 * second baby model; its colour reads the chameleon's synced land temperature on our biome scale; the hurt fade counts
 * in game time; it sits higher on a player wearing Kitchen's hoglin headpiece, as on Cold Sweat's.
 */
package com.jaymoskingdoms.client.chameleon;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.chameleon.Chameleon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Draws the chameleon: its green skin, a red or blue wash with the land's warmth, its loose skin, and its tongue. */
public class ChameleonRenderer extends MobRenderer<Chameleon, ChameleonRenderer.State, ChameleonModel> {
	public static final Identifier SHED = JaymosKingdoms.id("textures/entity/chameleon/chameleon_shed.png");
	public static final Identifier GREEN = JaymosKingdoms.id("textures/entity/chameleon/chameleon_green.png");
	public static final Identifier RED = JaymosKingdoms.id("textures/entity/chameleon/chameleon_red.png");
	public static final Identifier BLUE = JaymosKingdoms.id("textures/entity/chameleon/chameleon_blue.png");
	/** Cold Sweat's hoglin headpiece, which it sits higher on. */
	static final Identifier TALL_HAT = Identifier.fromNamespaceAndPath("jaymoskitchen", "hoglin_helmet");

	/** What a frame of a chameleon needs. */
	public static class State extends LivingEntityRenderState {
		public @Nullable Chameleon chameleon;
		public final Map<String, PartPose> partPoses = new HashMap<>();
		public boolean tongueVisible;
		public float opacity = 1f;
		public boolean ridingPlayer;
		public float ridingYaw;
		public float ridingPitch;
		public float ridingOffset;
	}

	public ChameleonRenderer(EntityRendererProvider.Context context) {
		super(context, new ChameleonModel(context.bakeLayer(ChameleonModel.LAYER)), 0.5F);
		this.addLayer(new ColorLayer(this));
		this.addLayer(new TongueLayer(this, new ChameleonModel(context.bakeLayer(ChameleonModel.LAYER), true)));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Chameleon entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.chameleon = entity;
		if (entity.getVehicle() instanceof Player player) {
			state.ridingPlayer = true;
			state.ridingYaw = Mth.lerp(partialTick, player.yHeadRotO, player.yHeadRot);
			state.ridingPitch = player.getViewXRot(partialTick);
			state.ridingOffset = BuiltInRegistries.ITEM.getKey(player.getItemBySlot(EquipmentSlot.HEAD).getItem()).equals(TALL_HAT) ? 0.65F : 0.4F;
		} else {
			state.ridingPlayer = false;
		}
		// it fades out when hurt, and back in
		float now = entity.level().getGameTime() + partialTick;
		long hurtAt = entity.getHurtAt();
		if (entity.isAlive() && hurtAt != 0) {
			float since = now - hurtAt;
			if (since >= 0 && since <= 40 && entity.opacity > 0.15F) {
				entity.opacity = ChameleonAnimation.blend(1, 0.15F, since, 0, 40);
			} else if (entity.opacity < 1) {
				entity.opacity = ChameleonAnimation.blend(0.15F, 1, since, 120, 180);
			}
		}
		state.opacity = entity.opacity;
		this.getModel().computeAnimation(entity, state);
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		if (state.isBaby) {
			poseStack.scale(0.5F, 0.5F, 0.5F);
		}
	}

	@Override
	public void submit(State state, PoseStack ps, SubmitNodeCollector collector, CameraRenderState camera) {
		ps.pushPose();
		if (state.ridingPlayer) {
			ps.mulPose(Axis.YP.rotation(-Mth.DEG_TO_RAD * state.ridingYaw));
			ps.translate(0, -0.4, 0);
			ps.mulPose(Axis.XP.rotation(Mth.DEG_TO_RAD * state.ridingPitch));
			ps.translate(0, state.ridingOffset, 0);
			ps.mulPose(Axis.YP.rotation(Mth.DEG_TO_RAD * state.ridingYaw));
		}
		super.submit(state, ps, collector, camera);
		ps.popPose();
	}

	@Override
	protected int getModelTint(State state) {
		return ARGB.white(state.opacity);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return GREEN;
	}

	/** The red or blue wash with the land's warmth, and its loose skin when it's shedding. */
	static final class ColorLayer extends RenderLayer<State, ChameleonModel> {
		private static final RenderType SHED_TYPE = RenderTypes.entityTranslucent(SHED);
		private static final RenderType RED_TYPE = RenderTypes.entityTranslucent(RED);
		private static final RenderType BLUE_TYPE = RenderTypes.entityTranslucent(BLUE);

		ColorLayer(RenderLayerParent<State, ChameleonModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			Chameleon chameleon = state.chameleon;
			if (chameleon == null) {
				return;
			}
			float temp = chameleon.getTemperature();
			float mid = Chameleon.MID_TEMP;
			float warmFrom = (Chameleon.MAX_TEMP + mid) / 2, coldFrom = (Chameleon.MIN_TEMP + mid) / 2;
			if (temp > warmFrom) {
				this.overlay(poseStack, collector, light, state, RED_TYPE,
					chameleon.hurtTime > 0 ? 0 : ChameleonAnimation.blend(0F, 1F, temp, warmFrom, Chameleon.MAX_TEMP));
			} else if (temp < coldFrom) {
				this.overlay(poseStack, collector, light, state, BLUE_TYPE,
					chameleon.hurtTime > 0 ? 0 : ChameleonAnimation.blend(1F, 0F, temp, Chameleon.MIN_TEMP, coldFrom));
			}
			if (chameleon.isShedding()) {
				this.overlay(poseStack, collector, light, state, SHED_TYPE,
					chameleon.hurtTime > 0 ? 0 : ChameleonAnimation.blend(0, 0.7F, chameleon.getShedTime(), 0, chameleon.getTimeToShed()));
			}
		}

		private void overlay(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, RenderType type, float alpha) {
			if (alpha <= 0) {
				return;
			}
			collector.submitModel(this.getParentModel(), state, poseStack, type, light, OverlayTexture.NO_OVERLAY, ARGB.white(alpha * state.opacity), null,
				state.outlineColor);
		}
	}

	/** The tongue is cut out rather than see-through, so a tongue-only copy of the model draws it. */
	static final class TongueLayer extends RenderLayer<State, ChameleonModel> {
		private final ChameleonModel tongue;

		TongueLayer(RenderLayerParent<State, ChameleonModel> parent, ChameleonModel tongue) {
			super(parent);
			this.tongue = tongue;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (!state.tongueVisible) {
				return;
			}
			collector.submitModel(this.tongue, state, poseStack, RenderTypes.entityCutout(GREEN), light, LivingEntityRenderer.getOverlayCoords(state, 0),
				ARGB.white(state.opacity), null, state.outlineColor);
		}
	}
}
