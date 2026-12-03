package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.hair.CreatorBeard;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy: "where is the hair customization?" On the Hair page of MCA's start-up creator a man picks his beard too
 * ({@link CreatorBeard}), beside Advanced Hair. Finishing the creator forgets the pick, so the next creator starts from the
 * beard you have.
 */
@Mixin(DestinyScreen.class)
abstract class McaCreatorBeardMixin extends Screen {
	protected McaCreatorBeardMixin() {
		super(Component.empty());
	}

	@Inject(method = "setPage", at = @At("HEAD"))
	private void jaymoskingdoms$done(String page, CallbackInfo ci) {
		// "destiny" finishes the creator (and returns early, so this is at the head)
		if ("destiny".equals(page)) {
			CreatorBeard.reset();
		}
	}

	@Inject(method = "setPage", at = @At("TAIL"))
	private void jaymoskingdoms$beard(String page, CallbackInfo ci) {
		if (!"hair_style".equals(page)) {
			return;
		}
		VillagerEditorScreen editor = (VillagerEditorScreen)(Object)this;
		if (editor.getVillager() != null && editor.getVillager().getGenetics().getGender() == Gender.MALE) {
			CreatorBeard.build(this.children(), this::addRenderableWidget);
		}
	}
}
