package com.jaymospowers.client.mixin;

import com.jaymospowers.client.Dismembered;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Which parts a body has lost, onto its render state (see Dismembered), and what's dressed or splinted (DressingsLayer), a Flame Avatar's fire. */
@Mixin(LivingEntityRenderer.class)
abstract class DismemberLivingEntityRendererMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$lostParts(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		Dismembered.extract(entity, state);
		// (0.15.90) and the bandages and splints that show
		com.jaymospowers.client.wounds.DressingsLayer.extract(entity, state);
		// (0.18.118) weapons stuck in the body
		com.jaymospowers.client.armory.LodgedLayer.extract(entity, state);
		// and an old gun's shot
		com.jaymospowers.client.armory.LeadLayer.extract(entity, state);
		// (0.18.82) and a wooden or iron limb standing in for a lost one
		com.jaymospowers.client.wounds.ProstheticLayer.extract(entity, state);
		// and the brass implants fitted to it
		com.jaymospowers.client.implant.ImplantLayer.extract(entity, state);
		// (0.15.151) and a Flame Avatar's burning body
		com.jaymospowers.client.power.ember.FlameAvatarClient.extract(entity, state);
		// (0.20.12) and a bottled fairy worn on the chest
		com.jaymospowers.client.baubles.WornFairies.extract(entity, state);
		// and a sigil wreath one of the Farwatch wears
		com.jaymospowers.client.wreaths.WreathLayer.extractKeeper(entity, state, partialTicks);
		// (0.20.41) and the blood splashed on it
		com.jaymospowers.client.blood.BloodCoatLayer.extract(entity, state);
		// and the marks its wounds left
		com.jaymospowers.client.wounds.WoundMarksLayer.extract(entity, state);
		// and the chunks they took out of it
		com.jaymospowers.client.Gouges.extract(entity, state);
		// and a blunt blow's x-ray, for a moment
		com.jaymospowers.client.wounds.XRayLayer.extract(entity, state);
		// (0.21.10) and a gravity user's rock ball or orbiting rocks
		com.jaymospowers.client.power.gravity.GravityRocksLayer.extract(entity, state, partialTicks);
		// and the web it's wrapped in
		com.jaymospowers.client.power.web.WebbedLook.extract(entity, state);
		// and an NPC's weapons in their places on the body (a player's come from the avatar renderer)
		com.jaymospowers.client.armory.BodyWeaponsLayer.extractNpc(entity, state);
		// and the gauntlets and fist weapons on an NPC's hands (a player's come from the avatar renderer)
		com.jaymospowers.client.armory.FangGauntletsClient.extractNpc(entity, state);
		// and a steam work harness's arms (a player's or a steam-town worker's)
		com.jaymospowers.client.rig.SteamHarnessLayer.extract(entity, state, partialTicks);
	}
}
