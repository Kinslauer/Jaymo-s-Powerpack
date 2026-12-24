package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.conditions.PendingTagContents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Notes the tags a server reload loads before they're bound, for tag conditions read during the reload */
@Mixin(TagLoader.class)
public abstract class TagLoaderMixin {
  @Inject(method = "loadTagsForExistingRegistries", at = @At("HEAD"))
  private static void jaymostinkering$beginTags(ResourceManager manager, RegistryAccess layer, CallbackInfoReturnable<List<Registry.PendingTags<?>>> cir) {
    PendingTagContents.begin();
  }

  @WrapOperation(method = "loadPendingTags", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;prepareTagReload(Lnet/minecraft/tags/TagLoader$LoadResult;)Lnet/minecraft/core/Registry$PendingTags;"))
  private static <T> Registry.PendingTags<T> jaymostinkering$noteTags(Registry<T> registry, TagLoader.LoadResult<T> tags, Operation<Registry.PendingTags<T>> original) {
    PendingTagContents.loaded(tags.key(), tags.tags());
    return original.call(registry, tags);
  }
}
