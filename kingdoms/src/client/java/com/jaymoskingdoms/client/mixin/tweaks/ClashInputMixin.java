package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.spirits.ClashCinematic;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Two spirits are locked arm to arm ({@link ClashCinematic}), or a lore film plays: no movement key answers while it lasts. */
@Mixin(KeyboardInput.class)
abstract class ClashInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$clashing(CallbackInfo ci) {
		if (ClashCinematic.locked() || com.jaymoskingdoms.client.films.LoreFilmClient.locked()
			|| com.jaymoskingdoms.client.films.BossIntroClient.locked()) {
			// (a place's entrance never holds you: PlaceIntroClient, Andy 2026-12-02)
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
		} else if (com.jaymoskingdoms.client.ErrandShots.kneeling()) {
			// (on one knee for an oath: still, and down)
			this.keyPresses = new Input(false, false, false, false, false, true, false);
			this.moveVector = Vec2.ZERO;
		}
	}
}
