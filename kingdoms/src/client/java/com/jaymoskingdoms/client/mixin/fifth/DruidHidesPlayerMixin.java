package com.jaymoskingdoms.client.mixin.fifth;

import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.GroveKeeper;
import com.jaymoskingdoms.WildShapes;
import net.minecraft.client.renderer.entity.state.CreakingRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.PolarBearRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A Druid in a wild shape is the beast that follows them ({@link Druids}); their own body is not drawn, so nothing of it (held items,
 * worn gear) floats where it was.
 */
@Mixin(EntityRenderDispatcher.class)
abstract class DruidHidesPlayerMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void jaymoskingdoms$druidHidesPlayer(E entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof Player player && !player.getAttachedOrElse(Druids.FORM, "").isEmpty()) {
			cir.setReturnValue(false);
		}
	}

	// Replace only the drawing. The keeper remains the one target for hits, gifts and conversation.
	@Inject(method = "extractEntity", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$keeper(Entity entity, float partial, CallbackInfoReturnable<EntityRenderState> cir) {
		if (!(entity instanceof Villager v) || !(cir.getReturnValue() instanceof LivingEntityRenderState body)) {
			return;
		}
		String form = v.getAttachedOrElse(Druids.FORM, "");
		if (form.isEmpty()) {
			return;
		}
		var type = switch (form) {
			case WildShapes.TREANT -> EntityTypes.CREAKING;
			case Druids.BEAR -> EntityTypes.POLAR_BEAR;
			case WildShapes.FOX -> EntityTypes.FOX;
			default -> com.jaymoskingdoms.BeastForms.typeOf(form);
		};
		if (type == null) {
			return;
		}
		Mob model = v.getAttached(GroveKeeper.MODEL);
		if (model == null || model.getType() != type) {
			if (!(type.create(v.level(), EntitySpawnReason.LOAD) instanceof Mob animal)) return;
			model = animal;
			model.setId(-5000 - v.getId());
			v.setAttached(GroveKeeper.MODEL, model);
		}
		model.setPos(v.position());
		model.tickCount = v.tickCount;
		model.setOnGround(v.onGround());
		model.setInvisible(v.isInvisible());
		var dispatcher = (EntityRenderDispatcher)(Object)this;
		if (dispatcher.extractEntity(model, partial) instanceof LivingEntityRenderState beast) {
			beast.x = body.x;
			beast.y = body.y;
			beast.z = body.z;
			beast.bodyRot = body.bodyRot;
			beast.yRot = body.yRot;
			beast.xRot = body.xRot;
			beast.walkAnimationPos = body.walkAnimationPos;
			beast.walkAnimationSpeed = body.walkAnimationSpeed;
			beast.lightCoords = body.lightCoords;
			beast.distanceToCameraSq = body.distanceToCameraSq;
			beast.outlineColor = body.outlineColor;
			beast.hasRedOverlay = body.hasRedOverlay;
			beast.deathTime = body.deathTime;
			beast.scale *= 1.0F + (float)WildShapes.sizeBonus(form, true);
			if (beast instanceof CreakingRenderState tree) {
				tree.canMove = true;
				tree.eyesGlowing = true;
				if (v.getCurrentSwing() != null) {
					tree.attackAnimationState.start(v.tickCount - Math.round(v.getSwingAnimation(partial) * v.getCurrentSwing().durationTicks()));
				}
			} else if (beast instanceof PolarBearRenderState bear) {
				bear.standScale = (float)Math.sin(v.getSwingAnimation(partial) * Math.PI);
			}
			cir.setReturnValue(beast);
		}
	}
}
