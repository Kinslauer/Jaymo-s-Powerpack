package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import com.jaymoskingdoms.client.Ui;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.conczin.mca.client.gui.DestinyScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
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
 * Andy: "Can you match it to our style, with the reason title replacing MCA's?" MCA's start-up creator
 * ({@link DestinyScreen}) is drawn in the pack's look ({@link McaCreatorStyle}): its panorama and menu backdrop, and its
 * "Minecraft Comes Alive" banner, give way to the dark backdrop, a gold frame and the REASON title, and its headings are
 * gold. Its "Who are you?" page is skipped once the life story has asked who you are: it opens on its General tab.
 */
@Mixin(DestinyScreen.class)
abstract class McaDestinyStyleMixin extends Screen {
	protected McaDestinyStyleMixin() {
		super(Component.empty());
	}

	@Shadow
	protected abstract boolean shouldDrawEntity();

	@Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$reasonBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		String page = ((McaEditorPageAccessor)(Object)this).jaymoskingdoms$page();
		boolean drawEntity = page != null && shouldDrawEntity();
		boolean selection = page != null && (page.equals("clothing") || page.equals("hair") || page.equals("skin")
			|| ((McaEditorPageAccessor)(Object)this).jaymoskingdoms$layeredHairPage());
		McaCreatorStyle.drawBackground(graphics, this.font, this.width, this.height, page, true, selection, drawEntity);
		ci.cancel();
	}

	/** MCA's banner on the name page (the screen's only blit): the REASON title is drawn behind the page instead. */
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
	private void jaymoskingdoms$noMcaBanner(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u,
		float v, int w, int h, int texW, int texH) {
	}

	/** The creator's headings ("Who are you?", the journey, the start's story) in the pack's gold, not white. */
	@Redirect(method = "drawScaledText", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
	private void jaymoskingdoms$goldHeading(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color) {
		graphics.centeredText(font, text, x, y, Ui.GOLD);
	}

	/**
	 * MCA sends the creator's first page ("general") to its "Who are you?" page; once the life story has asked, it stays
	 * on General, which has the name box and its Random button too.
	 */
	@ModifyVariable(method = "setPage", at = @At(value = "STORE", ordinal = 0), argsOnly = true)
	private String jaymoskingdoms$askedAlready(String page) {
		return "intro".equals(page) && McaCreatorStyle.skipIntro() ? "general" : page;
	}
}
