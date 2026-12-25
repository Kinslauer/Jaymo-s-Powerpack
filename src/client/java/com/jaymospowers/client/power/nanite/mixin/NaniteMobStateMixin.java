package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks a nanite mob's render state, for its loose cubes (see NaniteMobLayer), and what a nanite slime has swallowed (SwallowedLook). */
@Mixin(LivingEntityRenderer.class)
public abstract class NaniteMobStateMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void nanotech$naniteMob(final LivingEntity entity, final LivingEntityRenderState state, final float partialTick, final CallbackInfo ci) {
		((FabricRenderState) state).setData(CloudRegistry.NANITE_MOB, !(entity instanceof Player) && NaniteMobs.is(entity) ? entity.getId() : null);
		final com.jaymospowers.power.nanite.wild.WildStrain strain = com.jaymospowers.power.nanite.wild.WildNanites.strain(entity);
		((FabricRenderState) state).setData(CloudRegistry.WILD, strain != null ? strain.color : null);
		final java.util.List<net.minecraft.world.item.ItemStack> swallowed = entity.getAttached(com.jaymospowers.power.nanite.mob.NaniteMobTricks.SWALLOWED);
		((FabricRenderState) state).setData(CloudRegistry.SWALLOWED, swallowed == null || swallowed.isEmpty() ? null
			: com.jaymospowers.client.power.nanite.look.SwallowedLook.drawn(entity, swallowed));
	}
}
