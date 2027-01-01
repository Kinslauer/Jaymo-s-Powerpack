package com.jaymoskingdoms.client.wings;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/** Wings hung on a bone of a GeckoLib creature, held as its renderer put in {@link #HOLD}. */
public final class GeoWings<T extends LivingEntity & GeoAnimatable> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {
	public static final DataTicket<Hold> HOLD = DataTicket.create("jaymoskingdoms_held_wings", Hold.class);

	private final HeldWings wings;
	private final String bone;
	private final Function<LivingEntityRenderState, Identifier> skin;

	public GeoWings(GeoRenderer<T, Void, LivingEntityRenderState> renderer, HeldWings wings, String bone, Function<LivingEntityRenderState, Identifier> skin) {
		super(renderer);
		this.wings = wings;
		this.bone = bone;
		this.skin = skin;
	}

	/** Whether {@code animatable}'s "action" controller is playing the one-off {@code move} just now. */
	public static <E extends LivingEntity & GeoAnimatable> boolean doing(E animatable, String move) {
		AnimationController<?> action = animatable.getAnimatableInstanceCache().getManagerForId(animatable.getId()).getAnimationControllers().get("action");
		return action != null && action.isPlayingTriggeredAnimation() && action.isTriggeredAnimation(move);
	}

	@Override
	public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> info, BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
		Hold hold = info.getGeckolibData(HOLD);
		if (hold == null || !info.willRender()) {
			return;
		}
		info.model().getBone(this.bone).ifPresent(bone -> consumer.accept(bone, (pass, at, collector) -> {
			PoseStack stack = pass.poseStack();
			stack.pushPose();
			at.translateAwayFromPivotPoint(stack);
			LivingEntityRenderState state = pass.renderState();
			this.wings.pair(hold, true, state.distanceToCameraSq)
				.draw(stack, collector, RenderTypes.entityCutout(this.skin.apply(state)), pass.packedLight(), pass.packedOverlay(), -1);
			stack.popPose();
		}));
	}
}
