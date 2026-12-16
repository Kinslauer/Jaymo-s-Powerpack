package com.jaymospowers.client.mixin;

import com.jaymospowers.client.LedgeClient;
import com.jaymospowers.client.combat.FirstPersonCombatStance;
import com.jaymospowers.client.combat.FightingClient;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One pair of hands while you fight in first person with First-person Model drawing your body. Andy (2026-12-14): "the
 * vanilla hands are still drawn atop the MCA skin", "only in combat mode", while swinging bare fists. MCA leaves its look
 * off first-person hands whenever First-person Model is installed (its {@code playerRendererBlacklist} has
 * {@code firstperson: arms}), so a hand drawn the vanilla way is always the plain skin; your MCA look is only on the body.
 * First-person Model cancels vanilla's own hand drawing and {@code CombatStanceFirstPersonMixin} the whole hands pass
 * during a melee, but Combo Clash's swings in combat mode still drew a first-person arm past both. Every first-person
 * arm, by any route, is drawn through {@code AvatarRenderer.renderHand}, so it is stopped here: while the body is shown,
 * First-person Model isn't showing vanilla hands (a gun, the musket, a spear or riding keep theirs), and you're in a
 * melee ({@link FirstPersonCombatStance#bodyMelee}) or the fight is playing one of its motions on you (a dash, the evasive). The body's own
 * arms carry the swing.
 */
@Mixin(value = AvatarRenderer.class, priority = 900)
abstract class BodyFirstPersonHandMixin {
	@Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$oneHandsPair(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, Identifier skinTexture, ModelPart arm,
		boolean hasSleeve, CallbackInfo ci) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || !FirstPersonCompat.bodyShown() || FirstPersonCompat.vanillaHandsShown()) {
			return;
		}
		if (FirstPersonCombatStance.bodyMelee(self) || FightingClient.motion(self) != null && !LedgeClient.active()
			&& !self.isUsingItem() && !com.jaymospowers.client.armory.BayonetClient.firstPersonClip(self)) {
			ci.cancel();
		}
	}
}
