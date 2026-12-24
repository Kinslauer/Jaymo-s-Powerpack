package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.primal.LogSnake;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** Primal's snake, posed as Primal poses it, on the ground or round a neck; a young one has a shape and moves of its own. */
final class LogSnakeModel extends RigModel<LogSnake> {
	/** One round a neck, which there's no creature for: how far its owner's swing is, 0 to 1. */
	static final class OnNeck extends CreatureRenderState<LogSnake> {
		float swing;
	}

	/** Its neck leans back, so its head turns about a leaning line (Primal's angle). */
	private static final float LEAN = 107.5F * Mth.DEG_TO_RAD;
	private static final long BITE = 250L;

	private final boolean young;
	private final ModelPart head;
	private final KeyframeAnimation idle, slither, standing, wary, lie, rise, flick, eat, sit, dance, wrapped;
	private final @Nullable KeyframeAnimation reared, biteLow, biteUp, biteWrapped;

	LogSnakeModel(ModelPart root, boolean young) {
		super(root);
		this.young = young;
		this.head = this.part("head");
		this.idle = this.bake(young ? SnakeAnims.Baby.IDLE : SnakeAnims.Adult.IDLE);
		this.slither = this.bake(young ? SnakeAnims.Baby.SLITHER : SnakeAnims.Adult.SLITHER);
		this.standing = this.bake(young ? SnakeAnims.Baby.SLITHER_STANDING : SnakeAnims.Adult.SLITHER_STANDING);
		this.wary = this.bake(young ? SnakeAnims.Baby.SLITHER_CAUTIOUS : SnakeAnims.Adult.SLITHER_CAUTIOUS);
		this.lie = this.bake(young ? SnakeAnims.Baby.SLITHER_START : SnakeAnims.Adult.SLITHER_START);
		this.rise = this.bake(young ? SnakeAnims.Baby.SLITHER_END : SnakeAnims.Adult.SLITHER_END);
		this.flick = this.bake(young ? SnakeAnims.Baby.TONGUE_FLICK : SnakeAnims.Adult.TONGUE_FLICK);
		this.eat = this.bake(young ? SnakeAnims.Baby.EAT : SnakeAnims.Adult.EAT);
		this.sit = this.bake(young ? SnakeAnims.Baby.SIT : SnakeAnims.Adult.SIT);
		this.dance = this.bake(young ? SnakeAnims.Baby.DANCE : SnakeAnims.Adult.DANCE);
		this.wrapped = this.bake(young ? SnakeAnims.Baby.WRAPPED : SnakeAnims.Adult.WRAPPED);
		this.reared = young ? null : this.bake(SnakeAnims.Adult.IDLE_CAUTIOUS);
		this.biteLow = young ? null : this.bake(SnakeAnims.Adult.BITE_SLITHERING);
		this.biteUp = young ? null : this.bake(SnakeAnims.Adult.BITE_STANDING);
		this.biteWrapped = young ? null : this.bake(SnakeAnims.Adult.BITE_WRAPPED);
	}

	@Override
	public void setupAnim(CreatureRenderState<LogSnake> state) {
		super.setupAnim(state);
		if (state instanceof OnNeck on) {
			this.wrapped.apply((long) (state.ageInTicks * 50.0F), 1.0F);
			if (this.biteWrapped != null && on.swing > 0.0F) {
				this.biteWrapped.apply((long) (on.swing * BITE), 1.0F);
			}
		}
	}

	@Override
	protected void animate(LogSnake snake, CreatureRenderState<LogSnake> state, float limbSwing, float limbSwingAmount, float ageInTicks,
		float netHeadYaw, float headPitch) {
		boolean low = snake.slithering(), sits = snake.isInSittingPose();
		if (!low) {
			this.head.xRot = headPitch * Mth.DEG_TO_RAD;
			this.head.yRot = Mth.cos(LEAN) * netHeadYaw * Mth.DEG_TO_RAD;
			this.head.zRot = Mth.sin(LEAN) * netHeadYaw * Mth.DEG_TO_RAD;
		}
		if (state.isInWater) {
			this.slither.apply((long) (ageInTicks * 50.0F), Mth.clamp(0.5F + limbSwingAmount * 2.0F, 0.5F, 1.0F));
		} else if (low) {
			this.slither.applyWalk(limbSwing, limbSwingAmount, 1.8F, 6.5F);
		} else if (!sits) {
			(snake.reared() || snake.isAggressive() ? this.wary : this.standing).applyWalk(limbSwing, limbSwingAmount, this.young ? 2.0F : 3.0F, 2.5F);
		}
		(this.reared != null && snake.reared() ? this.reared : this.idle).apply(snake.idle, ageInTicks);
		if (this.biteUp != null) {
			(low ? this.biteLow : this.biteUp).apply(snake.bite, ageInTicks);
		}
		this.lie.apply(snake.lie, ageInTicks);
		this.rise.apply(snake.rise, ageInTicks);
		this.dance.apply(snake.dance, ageInTicks);
		this.eat.apply(snake.eat, ageInTicks);
		this.flick.apply(snake.flick, ageInTicks);
		this.sit.apply(snake.sit, ageInTicks);
	}
}
