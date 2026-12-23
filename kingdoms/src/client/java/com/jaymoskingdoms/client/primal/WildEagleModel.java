package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.primal.EagleBody.Way;
import com.jaymoskingdoms.primal.WildEagle;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Primal's eagle, posed as Primal poses it, one pose easing into the next; a chick has a shape and moves of its own. */
final class WildEagleModel extends RigModel<WildEagle> {
	/** Preening (seconds): how long, and how far its head goes round to the wing and dips (degrees). */
	private static final float PREEN = 3.0F, PREEN_TURN = 115.0F, PREEN_DIP = 38.0F;

	private final boolean young;
	private final ModelPart bird, head;
	private final ModelPart leftOpen, rightOpen, leftShut, rightShut;
	private final KeyframeAnimation idle, sit, walk;
	private final KeyframeAnimation fly, glide, stoop, lookOut;

	WildEagleModel(ModelPart root, boolean young) {
		super(root);
		this.young = young;
		this.bird = this.part(young ? "eagle_chick" : "mighty");
		this.head = this.part("head");
		this.leftOpen = young ? null : this.part("left_flight_feathers");
		this.rightOpen = young ? null : this.part("right_flight_feathers");
		this.leftShut = young ? null : this.part("left_idle_feathers");
		this.rightShut = young ? null : this.part("right_idle_feathers");
		this.idle = this.bake(young ? EagleAnims.Baby.IDLE : EagleAnims.Adult.IDLE);
		this.sit = this.bake(young ? EagleAnims.Baby.SIT : EagleAnims.Adult.SIT);
		this.walk = this.bake(young ? EagleAnims.Baby.WALK : EagleAnims.Adult.WALK);
		this.fly = young ? null : this.bake(EagleAnims.Adult.FLY);
		this.glide = young ? null : this.bake(EagleAnims.Adult.GLIDE);
		this.stoop = young ? null : this.bake(EagleAnims.Adult.SWOOP);
		this.lookOut = young ? null : this.bake(EagleAnims.Adult.LOOK_OUT);
	}

	@Override
	protected void animate(WildEagle eagle, CreatureRenderState<WildEagle> state, float limbSwing, float limbSwingAmount, float ageInTicks,
		float netHeadYaw, float headPitch) {
		long ms = (long) (ageInTicks * 50.0F);
		if (this.young) {
			look(this.head, netHeadYaw, headPitch, 45.0F, 40.0F);
			if (limbSwingAmount > 0.05F || state.isInWater) {
				this.idle.apply(ms, 1.0F);
				this.walk.applyWalk(limbSwing, limbSwingAmount, 1.5F, 2.5F);
			} else {
				this.sit.apply(ms, 1.0F);
			}
			return;
		}
		boolean aloft = eagle.way().aloft();
		this.leftOpen.visible = this.rightOpen.visible = aloft;
		this.leftShut.visible = this.rightShut.visible = !aloft;
		if (aloft) {
			this.bird.xRot += headPitch * Mth.DEG_TO_RAD;
			this.blend(this.fly, ms, eagle.drawn(Way.FLAPPING, state.partialTick));
			this.blend(this.glide, ms, eagle.drawn(Way.GLIDING, state.partialTick));
			this.blend(this.stoop, ms, eagle.drawn(Way.STOOPING, state.partialTick));
			return;
		}
		look(this.head, netHeadYaw, headPitch, 45.0F, 40.0F);
		this.blend(this.idle, ms, eagle.drawn(Way.STANDING, state.partialTick));
		this.blend(this.sit, ms, eagle.drawn(Way.FOLDED, state.partialTick));
		this.lookOut.apply(eagle.lookOut, ageInTicks);
		if (eagle.preen.isStarted()) {
			float at = eagle.preen.getTimeInMillis(ageInTicks) / 1000.0F;
			if (at < PREEN) {
				float in = Mth.clamp(Math.min(at, PREEN - at) * 2.5F, 0.0F, 1.0F);
				in = in * in * (3.0F - 2.0F * in);
				// (one wing, then the other time the other)
				float side = (eagle.getId() + eagle.tickCount / 200 & 1) == 0 ? 1.0F : -1.0F;
				this.head.yRot = Mth.lerp(in, this.head.yRot, side * PREEN_TURN * Mth.DEG_TO_RAD);
				this.head.xRot = Mth.lerp(in, this.head.xRot, (PREEN_DIP + 9.0F * Mth.sin(at * 22.0F)) * Mth.DEG_TO_RAD);
			}
		}
	}

	private void blend(KeyframeAnimation move, long ms, float share) {
		if (share > 0.01F) {
			move.apply(ms, share);
		}
	}
}
