package com.jaymoskingdoms.client.mixin.sleep;

import com.jaymoskingdoms.client.CuddleClient;
import com.jaymoskingdoms.client.NightCam;
import com.jaymoskingdoms.client.RestClient;
import com.jaymoskingdoms.client.films.FarmWakeFilmClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.5) A Sleep button above Leave Bed, shown while you rest at night, and dragging to look around ({@link RestClient}); while
 * the night runs by the drag swings the free view round the bed and the wheel zooms it ({@link NightCam}). While a farmhand's
 * wake film runs ({@link FarmWakeFilmClient}) the screen draws nothing and takes no keys or clicks (Escape would get you up
 * mid-talk), except Backspace, which skips the film.
 */
@Mixin(InBedChatScreen.class)
abstract class InBedChatScreenMixin extends ChatScreen {
	private InBedChatScreenMixin() {
		super("", false, false);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void jaymoskingdoms$sleepButton(CallbackInfo ci) {
		Button sleep = Button.builder(Component.translatable("gui.jaymoskingdoms.bed_rest_sleep"), button -> RestClient.pressSleep())
			.bounds(this.width / 2 - 100, this.height - 64, 200, 20)
			.build();
		this.addRenderableWidget(sleep);
		RestClient.sleepButton(sleep);
		// someone asking to lie down beside you (SharedBeds): let them in, or not
		Button letIn = Button.builder(CuddleClient.letInLabel(), button -> CuddleClient.press(true))
			.bounds(this.width / 2 - 100, this.height - 88, 98, 20)
			.build();
		Button notTonight = Button.builder(Component.translatable("gui.jaymoskingdoms.cuddle.not_tonight"), button -> CuddleClient.press(false))
			.bounds(this.width / 2 + 2, this.height - 88, 98, 20)
			.build();
		this.addRenderableWidget(letIn);
		this.addRenderableWidget(notTonight);
		CuddleClient.buttons(letIn, notTonight);
	}

	@org.spongepowered.asm.mixin.Shadow
	private void sendWakeUp() {
		throw new AssertionError();
	}

	/** Shift pressed with nothing typed since: let go, it gets you up off the floor (FloorSleep). */
	private boolean jaymoskingdoms$shiftAlone;

	@Override
	public boolean keyReleased(KeyEvent event) {
		boolean shift = this.minecraft != null && this.minecraft.options.keyShift.matches(event);
		if (shift && this.jaymoskingdoms$shiftAlone && this.input.getValue().isEmpty() && this.minecraft.player != null
			&& com.jaymoskingdoms.FloorSleep.onFloor(this.minecraft.player)) {
			this.jaymoskingdoms$shiftAlone = false;
			this.sendWakeUp();
			return true;
		}
		return super.keyReleased(event);
	}

	/** While the night runs by, the wheel brings the free view nearer or further ({@link NightCam}). */
	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (NightCam.active()) {
			NightCam.zoom(scrollY);
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (super.mouseDragged(event, dx, dy)) {
			return true;
		}
		RestClient.look(dx, dy);
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (!FarmWakeFilmClient.running()) {
			super.extractRenderState(graphics, mouseX, mouseY, a);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		this.jaymoskingdoms$shiftAlone = this.minecraft != null && this.minecraft.options.keyShift.matches(event);
		if (FarmWakeFilmClient.running()) {
			if (event.key() == InputConstants.KEY_BACKSPACE) {
				FarmWakeFilmClient.skip();
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		this.jaymoskingdoms$shiftAlone = false;
		return FarmWakeFilmClient.running() || super.charTyped(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return FarmWakeFilmClient.running() || super.mouseClicked(event, doubleClick);
	}
}
