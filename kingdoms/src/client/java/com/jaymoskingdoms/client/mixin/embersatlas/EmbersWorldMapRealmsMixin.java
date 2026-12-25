package com.jaymoskingdoms.client.mixin.embersatlas;

import com.jaymoskingdoms.client.EmbersRealms;
import dev.tysontheember.embersatlas.client.Draw;
import dev.tysontheember.embersatlas.client.worldmap.WorldMapScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The realms' borders on Ember's Atlas's world map ({@link EmbersRealms}): drawn over the land where it draws claims and
 * slime chunks, under its markers and labels.
 */
@Mixin(value = WorldMapScreen.class, remap = false)
abstract class EmbersWorldMapRealmsMixin extends Screen {
	@Shadow
	private static double camX;
	@Shadow
	private static double camZ;
	@Shadow
	private static float zoom;
	@Shadow
	private static Identifier viewDimension;

	protected EmbersWorldMapRealmsMixin(Component title) {
		super(title);
	}

	@Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Ldev/tysontheember/embersatlas/client/ClientSlimeChunks;shown(Lnet/minecraft/resources/Identifier;)Z"))
	private void jaymoskingdoms$realms(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (!EmbersRealms.shown(viewDimension)) {
			return;
		}
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(this.width / 2.0F, this.height / 2.0F);
		pose.scale(zoom, zoom);
		EmbersRealms.draw(Draw.pose(graphics), camX, camZ, this.width / 2.0 / zoom, this.height / 2.0 / zoom, EmbersRealms.WORLD_MAP_LINE / zoom, false);
		pose.popMatrix();
	}
}
