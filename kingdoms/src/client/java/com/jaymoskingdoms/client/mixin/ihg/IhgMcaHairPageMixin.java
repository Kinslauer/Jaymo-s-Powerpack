package com.jaymoskingdoms.client.mixin.ihg;

import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.hair.IhgHair;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.UUID;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.VillagerLike;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.resources.data.skin.LayeredHair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-12-10): "players should also still be able to choose the default hair options, players are reporting they
 * miss them". The Hair tab of MCA's creator is MCA's own hair page again, as it was before the 3D hair came in, with a
 * "3D hair" button where its dye switch was, which opens the 3D hair editor ({@link IhgHair#openCreator}).
 * <p>
 * On MCA's editors of your own look (the creator, a comb's, the tailor's), picking one of MCA's styles or hair layers for
 * yourself makes MCA's flat hair yours ({@link IhgHair#goClassic}): it shows with no 3D hair over it, and it grows, is cut,
 * tied and dyed at the tailor's as before. Pressing Done in the 3D editor puts you back on 3D hair. Still hidden there (Andy's
 * picks): MCA's hair library (and its painter) and its dyed-hair switch with the colour sliders, so a hair colour is one of
 * the natural ones on MCA's own colour picker.
 */
@Mixin(VillagerEditorScreen.class)
abstract class IhgMcaHairPageMixin extends Screen {
	@Shadow
	@Final
	UUID villagerUUID;
	@Shadow
	@Final
	protected VillagerEntityMCA villager;
	@Shadow
	private boolean hsvColoredHair;

	protected IhgMcaHairPageMixin() {
		super(Component.empty());
	}

	/** Whether this editor is on your own look (not a villager's). */
	private boolean jaymoskingdoms$own() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.player.getUUID().equals(this.villagerUUID);
	}

	@Inject(method = "setPage", at = @At("HEAD"))
	private void jaymoskingdoms$naturalColour(String page, CallbackInfo ci) {
		if ("hair_style".equals(page) && jaymoskingdoms$own()) {
			// MCA's colour picker of natural shades, never its dye sliders
			this.hsvColoredHair = false;
		}
	}

	@Inject(method = "setPage", at = @At("TAIL"))
	private void jaymoskingdoms$hairPage(String page, CallbackInfo ci) {
		if (!jaymoskingdoms$own() || !"hair_style".equals(page) && !"hair".equals(page)) {
			return;
		}
		AbstractWidget dyeSwitch = null, random = null;
		for (GuiEventListener w : this.children()) {
			if (w instanceof AbstractWidget a && a.getMessage().getContents() instanceof TranslatableContents t) {
				String key = t.getKey();
				if ("gui.button.library".equals(key)) {
					a.visible = false;
					a.active = false;
				} else if ("gui.villager_editor.hair_hsv".equals(key) || "gui.villager_editor.hair_genetic".equals(key)) {
					a.visible = false;
					a.active = false;
					dyeSwitch = a;
				} else if ("gui.villager_editor.randHair".equals(key)) {
					random = a;
				}
			}
		}
		if ((Object)this instanceof DestinyScreen creator && "hair_style".equals(page) && (dyeSwitch != null || random != null)) {
			// where the dye switch was (it is the row over Random and Select): the row over Random if it isn't found
			int x = dyeSwitch != null ? dyeSwitch.getX() : random.getX(), y = dyeSwitch != null ? dyeSwitch.getY() : random.getY() - 22;
			int w = dyeSwitch != null ? dyeSwitch.getWidth() : 175, h = dyeSwitch != null ? dyeSwitch.getHeight() : random.getHeight();
			boolean man = this.villager != null && this.villager.getGenetics().getGender() == Gender.MALE;
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.hair3d.open"), b -> IhgHair.openCreator(creator, man))
				.bounds(x, y, w, h).accent(Ui.GOLD)
				.tooltip(Tooltip.create(Component.translatable("gui.jaymoskingdoms.hair3d.open.tip"))).build());
		}
	}

	@Inject(method = "applyHairStyle", at = @At("HEAD"))
	private void jaymoskingdoms$styleClassic(VillagerLike<?> who, String style, CallbackInfo ci) {
		// (the same call puts a hovered style on the preview figure: only the one you are counts)
		if (who == this.villager && jaymoskingdoms$own()) {
			IhgHair.goClassic();
		}
	}

	@Inject(method = "randomLayeredHair", at = @At("HEAD"))
	private void jaymoskingdoms$randomClassic(CallbackInfo ci) {
		if (jaymoskingdoms$own()) {
			IhgHair.goClassic();
		}
	}

	@Inject(method = "cycleLayeredHair", at = @At("HEAD"))
	private void jaymoskingdoms$cycleClassic(LayeredHair.Category category, int step, CallbackInfo ci) {
		if (jaymoskingdoms$own()) {
			IhgHair.goClassic();
		}
	}

	@Inject(method = "mouseClicked", at = @At(value = "INVOKE", ordinal = 0,
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setLayeredHair(Lnet/conczin/mca/resources/data/skin/LayeredHair$Category;Ljava/lang/String;)V"))
	private void jaymoskingdoms$layerClassic(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
		if (jaymoskingdoms$own()) {
			IhgHair.goClassic();
		}
	}
}
