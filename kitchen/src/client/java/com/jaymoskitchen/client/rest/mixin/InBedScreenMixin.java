package com.jaymoskitchen.client.rest.mixin;

import com.jaymoskitchen.client.rest.CuddleClient;
import com.jaymoskitchen.rest.LieDown;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The bed screen: "Let them in" and "Not tonight" over Leave Bed while another player asks to lie down beside you
 * ({@link CuddleClient}), and two small switches in the corner, the close shot and the hearts of a shared bed (Andy's pick
 * u1: "each player can turn the shot and hearts off"). On the floor ({@link LieDown}), Sneak pressed and let go with nothing
 * typed gets you up.
 */
@Mixin(InBedChatScreen.class)
abstract class InBedScreenMixin extends ChatScreen {
	/** Shift pressed with nothing typed since: let go, it gets you up off the floor. */
	@Unique
	private boolean jaymoskitchen$shiftAlone;

	private InBedScreenMixin() {
		super("", false, false);
	}

	@Shadow
	private void sendWakeUp() {
		throw new AssertionError();
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void jaymoskitchen$cuddleButtons(CallbackInfo ci) {
		Button letIn = Button.builder(CuddleClient.letInLabel(), button -> CuddleClient.press(true))
			.bounds(this.width / 2 - 100, this.height - 64, 98, 20)
			.build();
		Button notTonight = Button.builder(Component.translatable("gui.jaymoskitchen.cuddle.not_tonight"), button -> CuddleClient.press(false))
			.bounds(this.width / 2 + 2, this.height - 64, 98, 20)
			.build();
		this.addRenderableWidget(letIn);
		this.addRenderableWidget(notTonight);
		CuddleClient.buttons(letIn, notTonight);
		this.addRenderableWidget(Button.builder(CuddleClient.shotLabel(), button -> {
			CuddleClient.flipShot();
			button.setMessage(CuddleClient.shotLabel());
		}).bounds(4, 4, 110, 20).build());
		this.addRenderableWidget(Button.builder(CuddleClient.heartsLabel(), button -> {
			CuddleClient.flipHearts();
			button.setMessage(CuddleClient.heartsLabel());
		}).bounds(4, 26, 110, 20).build());
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		this.jaymoskitchen$shiftAlone = this.minecraft != null && this.minecraft.options.keyShift.matches(event);
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		boolean shift = this.minecraft != null && this.minecraft.options.keyShift.matches(event);
		if (shift && this.jaymoskitchen$shiftAlone && this.input.getValue().isEmpty() && this.minecraft.player != null
			&& LieDown.onFloor(this.minecraft.player)) {
			this.jaymoskitchen$shiftAlone = false;
			this.sendWakeUp();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		this.jaymoskitchen$shiftAlone = false;
		return super.charTyped(event);
	}
}
