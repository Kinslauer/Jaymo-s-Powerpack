package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.films.LoreFilmClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a lore film plays ({@link LoreFilmClient}) you aren't drawn: the film is shot in third person from wherever its
 * camera is, and you would be standing in the back of its shots. Nor while you wake in a farm family's bed
 * ({@code FarmWakeFilmClient}): its camera is at your head. Nor while a villager you're talking with speaks
 * ({@code DialogueCinematic}): the shot over your shoulder sees them, not the back of your head. Nor while a place's
 * entrance, or a great foe's, has its camera at your head, leaving your eyes or coming back into them
 * ({@code PlaceIntroClient}, {@code BossIntroClient}). A cutscene keeps you in, and leaves out whoever isn't in it and is in
 * the way ({@code StageClient}).
 */
@Mixin(EntityRenderDispatcher.class)
abstract class FilmHidesViewerMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void jaymoskingdoms$filmHidesViewer(E entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if ((LoreFilmClient.locked() || com.jaymoskingdoms.client.films.FarmWakeFilmClient.running()) && entity == Minecraft.getInstance().player
			|| com.jaymoskingdoms.client.DialogueCinematic.hidesPlayer(entity) || com.jaymoskingdoms.client.films.PlaceIntroClient.hidesSelf(entity)
			|| com.jaymoskingdoms.client.films.BossIntroClient.hidesSelf(entity) || com.jaymoskingdoms.client.scenes.StageClient.hides(entity)) {
			cir.setReturnValue(false);
		}
	}
}
