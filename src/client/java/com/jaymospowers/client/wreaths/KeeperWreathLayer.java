package com.jaymospowers.client.wreaths;

import com.jaymospowers.client.blood.BloodCoatLayer;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.WreathKeepers;
import com.jaymospowers.wreaths.WreathSuit;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * A sigil wreath, and its suit, on somebody of the Farwatch or a villain ({@link WreathKeepers}): {@link WreathLayer}'s own drawing, on a
 * villager's body or a tyrant's. There are five of them in the world at most; for everybody else it's one look at what they carry.
 */
final class KeeperWreathLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** The wreath over their chest and the suit's (ordinals, -1 for none), the suit's clock (seconds, under 0 without one), and the time. */
	private record Shown(int wreath, int suit, float clock, float time) {
	}

	private static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:keeper_wreath");
	/** How far out over their clothes the wreath hangs (blocks). */
	private static final float OUT = 0.05F;

	private KeeperWreathLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
	}

	static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (!(renderer instanceof AvatarRenderer<?>) && renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static KeeperWreathLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new KeeperWreathLayer((RenderLayerParent) renderer);
	}

	static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer wreath = entity instanceof Player ? null : entity.getAttached(WreathKeepers.WEARS);
		WreathSuit.State suit = entity instanceof Player ? null : entity.getAttached(WreathSuit.STATE);
		if (wreath == null && suit == null) {
			state.setData(KEY, null);
			return;
		}
		double time = entity.level().getGameTime() + (double) partialTicks;
		float clock = suit == null ? -1.0F : WreathLayer.clock(suit, time);
		state.setData(KEY, new Shown(wreath == null ? -1 : wreath, clock < 0.0F ? -1 : suit.wreath(), clock, (float) (time % 72000.0 / 20.0)));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		Shown shown = state.getData(KEY);
		if (shown == null || state.isInvisible) {
			return;
		}
		HumanoidModel<S> model = this.getParentModel();
		int gone = BloodCoatLayer.gone(state);
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		if (shown.suit >= 0) {
			for (int bone = 0; bone < WreathSuitMesh.BONES; bone++) {
				if ((gone & WreathLayer.limb(bone)) != 0) {
					continue;
				}
				poseStack.pushPose();
				WreathLayer.part(model, bone).translateAndRotate(poseStack);
				WreathLayer.suitOn(poseStack, collector, shown.suit, bone, shown.clock, shown.time, lightCoords, WreathLayer.over(state, bone));
				poseStack.popPose();
			}
		}
		if (shown.wreath >= 0 && shown.wreath < SigilWreath.values().length) {
			model.body.translateAndRotate(poseStack);
			poseStack.translate(0.0F, 0.0F, -OUT);
			WreathLayer.hangOn(poseStack, collector, shown.wreath, shown.clock, shown.time, WreathLayer.chest(state));
		}
		poseStack.popPose();
	}
}
