package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.HandshakeCinematic;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.184) A handshake's film ({@link HandshakeCinematic}) moves and turns the camera. A late priority, so it comes after
 * every other view (Shoulder Surfing's, the bed's) and has the last word.
 */
@Mixin(value = Camera.class, priority = 2000)
abstract class HandshakeCameraMixin {
	@Shadow
	private boolean detached;
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymoskingdoms$handshakeFilm(float partialTicks, CallbackInfo ci) {
		double[] view = HandshakeCinematic.view(this.minecraft, partialTicks);
		if (view == null) {
			// (a stranger's grab of your arm: PrivateWordsClient)
			view = com.jaymoskingdoms.client.PrivateWordsClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a moment noticed: GlimpseClient)
			view = com.jaymoskingdoms.client.GlimpseClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a tale's book read to its end, where it points remembered: TaleBookShot)
			view = com.jaymoskingdoms.client.TaleBookShot.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (woken in a written start: WakeShot)
			view = com.jaymoskingdoms.client.WakeShot.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (an errand's film: an oath knelt, a ship casting off: ErrandShots)
			view = com.jaymoskingdoms.client.ErrandShots.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (two spirits locked arm to arm: the clash's film)
			view = com.jaymoskingdoms.client.spirits.ClashCinematic.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a lore film: LoreFilmClient)
			view = com.jaymoskingdoms.client.films.LoreFilmClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a great foe's entrance: BossIntroClient)
			view = com.jaymoskingdoms.client.films.BossIntroClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a place's entrance: PlaceIntroClient)
			view = com.jaymoskingdoms.client.films.PlaceIntroClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (the Family farmhand waking in the family's bed: FarmWakeFilmClient)
			view = com.jaymoskingdoms.client.films.FarmWakeFilmClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a story scene: StorySceneClient)
			view = com.jaymoskingdoms.client.scenes.StorySceneClient.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a villager and a player talking: the letterbox cutscene)
			view = com.jaymoskingdoms.client.DialogueCinematic.view(this.minecraft, partialTicks);
		}
		if (view == null) {
			// (a spectator watching someone from outside them: SpectateOrbit)
			view = com.jaymoskingdoms.client.SpectateOrbit.view(this.minecraft, partialTicks);
		}
		if (view != null && this.minecraft.level != null && this.minecraft.player != null) {
			// in a stacked world no film goes up out of your band, or over the clouds while you're under them: it would show
			// the Aether from the ground (MapBand.filmCeiling)
			view[1] = Math.min(view[1], com.jaymoskingdoms.client.MapBand.filmCeiling(this.minecraft.level, this.minecraft.player.getEyeY()));
		}
		if (view != null) {
			this.setRotation((float)view[3], (float)view[4]);
			this.setPosition(view[0], view[1], view[2]);
			this.detached = true;
		}
	}
}
