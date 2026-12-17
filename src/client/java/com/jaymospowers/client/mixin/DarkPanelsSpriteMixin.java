package com.jaymospowers.client.mixin;

import com.jaymospowers.client.packlook.DarkPanels;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The other mods' light grey GUI sprites are repainted dark as their atlas reads them ({@link DarkPanels#repaintSprite}). */
@Mixin(SpriteContents.class)
public class DarkPanelsSpriteMixin {
	@Inject(method = "<init>(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/resources/metadata/animation/FrameSize;Lcom/mojang/blaze3d/platform/NativeImage;Ljava/util/Optional;Ljava/util/List;Ljava/util/Optional;)V",
		at = @At("TAIL"))
	private void jaymospowers$darkSprite(Identifier name, FrameSize size, NativeImage image, Optional<AnimationMetadataSection> animation,
		List<MetadataSectionType.WithValue<?>> metadata, Optional<TextureMetadataSection> texture, CallbackInfo ci) {
		DarkPanels.repaintSprite(name, image);
	}
}
