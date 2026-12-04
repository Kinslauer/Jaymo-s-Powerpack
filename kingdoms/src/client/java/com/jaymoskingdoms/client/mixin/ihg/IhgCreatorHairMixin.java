package com.jaymoskingdoms.client.mixin.ihg;

import com.jaymoskingdoms.client.hair.IhgHair;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.entity.ai.relationship.Gender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy: "NO I meant the hair tab on the MCA editor", "use its editor when the hair page is clicked". The Hair tab of MCA's
 * start-up creator opens Immersive Hair Growth's editor ({@link IhgHair#openCreator}) instead of MCA's hair page (its
 * styles, its library and its login-locked painter); the creator stays on the page you were on.
 */
@Mixin(DestinyScreen.class)
abstract class IhgCreatorHairMixin {
	@Inject(method = "setPage", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$ihgHair(String page, CallbackInfo ci) {
		if (!"hair_style".equals(page)) {
			return;
		}
		ci.cancel();
		VillagerEditorScreen editor = (VillagerEditorScreen)(Object)this;
		IhgHair.openCreator((DestinyScreen)(Object)this, editor.getVillager() != null && editor.getVillager().getGenetics().getGender() == Gender.MALE);
	}
}
