package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.CreatorTab;
import com.jaymoskingdoms.client.McaCreatorReopen;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.conczin.mca.Config;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.util.compat.ButtonWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy: "You also NEED to be able to go back from every screen, it pushed me through the creator and i couldnt go back to
 * modify the hair i wanted. there also should have been a change for the MCA symbol to be replaced with the reason logo".
 * MCA's start-up creator:
 * <ul>
 * <li>its first page ("Who are you?") has a Back beside Accept, back into the life story (a story skipped onto the
 * creator's Life tab goes back to be told, {@link CreatorTab#toStory}; one told before the creator is untold on the server
 * and opens again as it was left, {@code LifeStoryScreen.retell});</li>
 * <li>opened again from the start page's Back ({@link McaCreatorReopen#open}) it starts on the looks, not the name;</li>
 * <li>its Minecraft Comes Alive banner is the pack's Reason logo (the title screen's, {@code ReasonLogoMixin} in Powers).</li>
 * </ul>
 */
@Mixin(DestinyScreen.class)
abstract class McaDestinyBackMixin extends Screen {
	private static final Identifier REASON_LOGO = JaymosKingdoms.id("textures/gui/title/reason.png");
	/** The logo's size (gui pixels; the texture is drawn 1:1), and the gap left over "Who are you?". */
	private static final int LOGO_W = 256, LOGO_H = 80, LOGO_GAP = 16;

	@Shadow
	private ButtonWidget acceptWidget;

	protected McaDestinyBackMixin() {
		super(Component.empty());
	}

	@Shadow
	protected abstract void setPage(String page);

	@ModifyVariable(method = "setPage", at = @At("HEAD"), argsOnly = true)
	private String jaymoskingdoms$toLooks(String page) {
		String now = ((McaEditorPageAccessor)(Object)this).jaymoskingdoms$page();
		if (McaCreatorReopen.toLooks && "general".equals(page) && (now == null || "loading".equals(now))) {
			McaCreatorReopen.toLooks = false;
			if (Config.getServerConfig().allowBodyCustomizationInDestiny) {
				return "body";
			}
		}
		return page;
	}

	@Inject(method = "setPage", at = @At("TAIL"))
	private void jaymoskingdoms$back(String page, CallbackInfo ci) {
		if (!"intro".equals(((McaEditorPageAccessor)(Object)this).jaymoskingdoms$page()) || this.acceptWidget == null) {
			return;
		}
		boolean tab = CreatorTab.on();
		if (!tab && !McaCreatorReopen.canRetell()) {
			return;
		}
		// Back on the left, Accept moved over to the right of it: the pair stays centred where Accept was
		int y = this.acceptWidget.getY();
		this.acceptWidget.setX(this.width / 2 + 2);
		addRenderableWidget(Button.builder(Component.translatable("gui.jaymoskingdoms.story.back"), b -> {
			if (CreatorTab.on()) {
				CreatorTab.toStory();
			} else {
				McaCreatorReopen.retell();
			}
		}).bounds(this.width / 2 - 66, y, 64, 20).build());
	}

	/** MCA's banner isn't drawn: the Reason logo is, after the page ({@link #jaymoskingdoms$logo}). */
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
	private void jaymoskingdoms$noBanner(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
		int w, int h, int texW, int texH) {
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskingdoms$logo(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if ("intro".equals(((McaEditorPageAccessor)(Object)this).jaymoskingdoms$page())) {
			// over "Who are you?" (drawn at height / 2 - 24, scaled 1.5), never off the top
			int top = Math.max(2, this.height / 2 - 24 - LOGO_GAP - LOGO_H);
			graphics.blit(RenderPipelines.GUI_TEXTURED, REASON_LOGO, this.width / 2 - LOGO_W / 2, top, 0.0F, 0.0F, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
		}
	}
}
