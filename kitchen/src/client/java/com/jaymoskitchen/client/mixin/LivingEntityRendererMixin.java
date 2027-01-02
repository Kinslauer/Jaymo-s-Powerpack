package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.archery.LegShots;
import com.jaymoskitchen.client.corpse.CrawlPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A creature hit in the legs is drawn crawling (see CrawlPose); a corpse with its eyes shut (see ClosedEyes), skinned or gutted (see Dressed); a mob without the parts a blade took (see Severed); a body jolting as a part comes off (see Jolt). */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskitchen$crawl(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		CrawlPose.extract(state, LegShots.crawlAmount(entity, partialTicks));
		// (0.5.23) the arrows stuck in it (players' are the game's own)
		int arrows = entity instanceof net.minecraft.world.entity.player.Player ? 0
			: com.jaymoskitchen.archery.StuckArrows.total(com.jaymoskitchen.archery.StuckArrows.of(entity));
		state.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, arrows > 0 ? new int[] {arrows, entity.getId()} : null);
		// (0.5.41) a snow golem melts down instead of tipping over red
		com.jaymoskitchen.client.corpse.SnowMeltPose.extract(entity, state);
		// (0.5.84) the risen dead getting up from where they lay
		com.jaymoskitchen.client.corpse.ReanimatePose.extract(entity, state, partialTicks);
		// tearing a piece off a spit
		com.jaymoskitchen.client.spit.TearPose.extract(entity, state, partialTicks);
		// bent down over a body it's gnawing
		com.jaymoskitchen.client.corpse.GnawPose.extract(entity, state, partialTicks);
		try {
			// knocked limp by a heavy blow: drawn as its ragdoll (players have their own, RagdollAvatarRendererMixin)
			if (!(entity instanceof net.minecraft.world.entity.player.Player)) {
				com.jaymoskitchen.client.ragdoll.LimpMobs.extract(entity, state, partialTicks);
			}
			// getting back up off the ground, with weight (GetUp): players too
			com.jaymoskitchen.client.ragdoll.RisePose.extract(entity, state, partialTicks);
			// shoved, and catching its balance
			com.jaymoskitchen.client.ragdoll.BalanceDraw.extract(entity, state, partialTicks);
		} catch (RuntimeException | LinkageError e) {
			com.jaymoskitchen.client.ragdoll.PoseGuard.failed(e, state);
		}
		// the parts a blade took off it (Dismember, Severing): drawn without them, whole with gore off (a corpse sets its own after)
		if (com.jaymoskitchen.freerun.KitchenFreerun.enabled()) {
			state.setData(com.jaymoskitchen.client.corpse.Severed.KEY,
				com.jaymoskitchen.client.corpse.Severed.of(com.jaymoskitchen.pw.core.Dismember.missing(entity), 0));
			// and drawn with torn (here: cut) stumps and a collar where they were
			com.jaymoskitchen.client.gore.torn.TornBodies.living(entity, state);
		}
		// a part just torn off: the body jolts away from the wound (Limb by Limb's, client.gore.blood)
		com.jaymoskitchen.client.gore.blood.Jolt.extract(entity, state, partialTicks);
		if (com.jaymoskitchen.blood.Splatter.ON) {
			// blood runs down the side under a torn arm while it bleeds (with Powers, Powers says which: TearBridge#run)
			com.jaymoskitchen.client.gore.blood.BloodRun.extract(entity, state,
				com.jaymoskitchen.client.gore.blood.Heartbeat.bleedingArms(entity));
		}
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void jaymoskitchen$layDown(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
		CrawlPose.rotate(state, poseStack, entityScale);
		com.jaymoskitchen.client.corpse.SnowMeltPose.squash(state, poseStack);
		com.jaymoskitchen.client.corpse.ReanimatePose.rotate(state, poseStack);
		com.jaymoskitchen.client.ragdoll.PoseGuard.before(poseStack);
		try {
			com.jaymoskitchen.client.ragdoll.RisePose.Frame rise = state.getData(com.jaymoskitchen.client.ragdoll.RisePose.KEY);
			if (rise != null) {
				com.jaymoskitchen.client.ragdoll.RisePose.ground((LivingEntityRenderer<?, ?, ?>) (Object) this, state, rise, poseStack);
				com.jaymoskitchen.client.ragdoll.RisePose.rotate(rise, poseStack, bodyRot);
			}
			com.jaymoskitchen.client.ragdoll.BalanceDraw.rotate(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state, poseStack);
		} catch (RuntimeException | LinkageError e) {
			com.jaymoskitchen.client.ragdoll.PoseGuard.turned(e, state, poseStack);
		}
		com.jaymoskitchen.client.gore.blood.Jolt.rotate(state, poseStack);
	}

	/**
	 * A limp mob is drawn where its ragdoll is (LimpMobs), which can be a block or two from its own box, above all while
	 * it hangs from a grab's hands. Culled by its box alone, it went from view whenever the box left the screen though
	 * the body was in front of you (Andy, Vanilla+ clip 2026-12-12 01-31-20: a grabbed husk gone for a third of a second
	 * in first person while its box sat off to the right). Culled by the box and the body together.
	 */
	@Inject(method = "getBoundingBoxForCulling(Lnet/minecraft/world/entity/LivingEntity;F)Lnet/minecraft/world/phys/AABB;",
		at = @At("RETURN"), cancellable = true)
	private void jaymoskitchen$limpCulling(LivingEntity entity, float partialTicks, CallbackInfoReturnable<net.minecraft.world.phys.AABB> cir) {
		if (entity instanceof net.minecraft.world.entity.player.Player || !com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(entity)) {
			return;
		}
		com.jaymoskitchen.client.ragdoll.ClientRagdolls.Track track = com.jaymoskitchen.client.ragdoll.ClientRagdolls.get(entity.getId());
		if (track == null) {
			return;
		}
		double[] b = track.bounds();
		if (!(b[0] <= b[3] && b[1] <= b[4] && b[2] <= b[5]) || !Double.isFinite(b[0] + b[1] + b[2] + b[3] + b[4] + b[5])) {
			return;
		}
		cir.setReturnValue(cir.getReturnValue().minmax(new net.minecraft.world.phys.AABB(b[0], b[1], b[2], b[3], b[4], b[5])));
	}

	@ModifyVariable(method = "getRenderType", at = @At("STORE"), ordinal = 0)
	private Identifier jaymoskitchen$closedEyes(Identifier texture, LivingEntityRenderState state) {
		var model = ((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel();
		// a skinned or gutted carcass is painted over the shut-eyed copy
		return com.jaymoskitchen.client.corpse.Dressed.texture(model, state, com.jaymoskitchen.client.corpse.ClosedEyes.texture(model, state, texture));
	}
}
