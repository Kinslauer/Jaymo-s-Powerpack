package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.CreatorTab;
import com.jaymoskingdoms.client.McaCreatorReopen;
import net.conczin.mca.Config;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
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
 * <li>every other page has a Back too, beside Done, so the creator opened again on its looks can still go back into
 * the story (and from there to its first page);</li>
 * <li>the Reason logo replacing MCA's banner is drawn by {@link McaDestinyStyleMixin} / {@code McaCreatorStyle}.</li>
 * </ul>
 */
@Mixin(DestinyScreen.class)
abstract class McaDestinyBackMixin extends Screen {
	/** The Back beside MCA's Done on the creator's other pages (Done gives up this much of its width). */
	private static final int BACK_W = 48;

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
		if (!CreatorTab.on() && !McaCreatorReopen.canRetell()) {
			return;
		}
		McaEditorPageAccessor editor = (McaEditorPageAccessor)(Object)this;
		String now = editor.jaymoskingdoms$page();
		if ("intro".equals(now)) {
			if (this.acceptWidget == null) {
				return;
			}
			// Back on the left, Accept moved over to the right of it: the pair stays centred where Accept was
			int y = this.acceptWidget.getY();
			this.acceptWidget.setX(this.width / 2 + 2);
			addRenderableWidget(Button.builder(Component.translatable("gui.jaymoskingdoms.story.back"), b -> toStory()).bounds(this.width / 2 - 66, y, 64, 20).build());
			return;
		}
		// Andy: "you should also be able to go ALLL the way back to the beginning of the creator". Opened again from the
		// start page it starts on the looks and never shows "Who are you?", so every other page with MCA's Done carries a
		// Back too: Done keeps the right of its place, Back takes the left, and goes back into the story's last page
		// (from there the story's own Back steps to its first)
		ButtonWidget done = editor.jaymoskingdoms$done();
		if (done == null || !this.children().contains(done)) {
			return;
		}
		int x = done.getX(), w = done.getWidth();
		int backW = Math.min(BACK_W, w / 2 - 2);
		addRenderableWidget(Button.builder(Component.translatable("gui.jaymoskingdoms.story.back"), b -> {
			// what was changed on these pages is kept, as Done would keep it
			((VillagerEditorScreen)(Object)this).syncVillagerData();
			toStory();
		}).bounds(x, done.getY(), backW, done.getHeight()).build());
		done.setX(x + backW + 2);
		done.setWidth(w - backW - 2);
	}

	/** Back into the life story: a story skipped onto the creator's Life tab goes back to be told, one told before the creator is untold. */
	private static void toStory() {
		if (CreatorTab.on()) {
			CreatorTab.toStory();
		} else {
			McaCreatorReopen.retell();
		}
	}
}
