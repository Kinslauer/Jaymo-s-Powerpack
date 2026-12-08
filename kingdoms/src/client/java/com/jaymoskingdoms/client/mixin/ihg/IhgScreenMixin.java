package com.jaymoskingdoms.client.mixin.ihg;

import de.immersivehairgrowth.client.HairScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;

/**
 * Immersive Hair Growth's editor, our way. Natural colours only (Andy's pick: no hair spray, natural dyes only; no rainbow
 * hair): it offers its natural swatches even where everything is open (the creator), without its fashion colours or colour
 * picker. And its tie rows fit their words: a row whose buttons are too narrow for a label ("Ponytail" showed as
 * "'onytail") is shared out again by how long each label is, in the same span.
 */
@Mixin(HairScreen.class)
abstract class IhgScreenMixin {
	@Shadow
	@Final
	private static int[] NATURAL;
	@Shadow
	private boolean showPicker;
	@Shadow
	@Final
	private List<AbstractWidget> poseButtons;
	@Shadow
	@Final
	private List<AbstractWidget> typeButtons;

	@Redirect(method = "init", at = @At(value = "FIELD", target = "Lde/immersivehairgrowth/client/HairScreen;PRESETS:[I"))
	private int[] jaymoskingdoms$natural() {
		return NATURAL;
	}

	@Inject(method = "init", at = @At(value = "FIELD", target = "Lde/immersivehairgrowth/client/HairScreen;showPicker:Z", opcode = 181,
		ordinal = 0, shift = At.Shift.AFTER))
	private void jaymoskingdoms$noPicker(CallbackInfo ci) {
		this.showPicker = false;
	}

	@Inject(method = "init", at = @At("RETURN"))
	private void jaymoskingdoms$fitRows(CallbackInfo ci) {
		jaymoskingdoms$fit(this.poseButtons);
		jaymoskingdoms$fit(this.typeButtons);
	}

	/** {@code row}'s buttons, left to right in the span they fill now, each as wide as its label needs plus an even share of the rest. */
	private static void jaymoskingdoms$fit(List<AbstractWidget> row) {
		if (row.size() < 2) {
			return;
		}
		var font = Minecraft.getInstance().font;
		// a label shows whole with 2 pixels clear on each side (AbstractButton's TEXT_MARGIN)
		int[] need = new int[row.size()];
		boolean cut = false;
		int needed = 0;
		for (int i = 0; i < need.length; i++) {
			AbstractWidget w = row.get(i);
			need[i] = font.width(w.getMessage()) + 6;
			cut |= need[i] - 2 > w.getWidth();
			needed += need[i];
		}
		AbstractWidget first = row.getFirst(), last = row.getLast();
		int left = first.getX(), span = last.getX() + last.getWidth() - left;
		int gap = row.size() > 1 ? Math.max(0, row.get(1).getX() - (first.getX() + first.getWidth())) : 0;
		int room = span - gap * (row.size() - 1);
		if (!cut || needed > room + 2 * row.size()) {
			// nothing cut, or too little room for any share to help: left as the mod lays it out
			return;
		}
		int spare = room - needed, x = left;
		for (int i = 0; i < need.length; i++) {
			int share = spare / need.length + (i < spare % need.length ? 1 : 0);
			int width = i == need.length - 1 ? left + span - x : need[i] + share;
			row.get(i).setX(x);
			row.get(i).setWidth(width);
			x += width + gap;
		}
	}

	/**
	 * Your body always shows in the editor's preview (Andy, 2026-12-07: "My character was invisible in the salon part of the
	 * editor"). The preview draws your own player, so whatever hides it in the world (the life story's unborn spectator body,
	 * invisibility, or First-person Model treating the camera entity as the first-person pass) is cleared on the copy drawn
	 * here, lit like the inventory figure.
	 */
	@WrapOperation(method = "drawPreview", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
	private EntityRenderState jaymoskingdoms$shown(EntityRenderDispatcher dispatcher, Entity entity, float partial,
		Operation<EntityRenderState> original) {
		EntityRenderState state = original.call(dispatcher, entity, partial);
		state.isInvisible = false;
		state.lightCoords = 15728880;
		state.outlineColor = EntityRenderState.NO_OUTLINE;
		if (state instanceof AvatarRenderState avatar) {
			avatar.isSpectator = false;
		}
		com.jaymoskingdoms.client.hair.IhgHair.notCameraBody(state);
		return state;
	}
}
