package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.CreatorTab;
import com.jaymoskingdoms.client.McaCreatorReopen;
import net.conczin.mca.Config;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.util.compat.ButtonWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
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
 * <li>the Reason logo replacing MCA's banner is drawn by {@link McaDestinyStyleMixin} / {@code McaCreatorStyle}.</li>
 * </ul>
 */
@Mixin(DestinyScreen.class)
abstract class McaDestinyBackMixin extends Screen {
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
}
