package com.jaymostinkering.mixin;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.codec.HolderSetCodec;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Optional;

/**
 * Writes a tag's holder set as the tag even when the set is not Minecraft's own named set. Mantle's ingredients hold a
 * set that looks its tag up on use, since tags load after the code that makes ingredients runs; Minecraft would write
 * such a set as the list of what it holds right now, which is nothing before tags load.
 */
@Mixin(HolderSetCodec.class)
public abstract class HolderSetCodecMixin<E> {
  @Shadow @Final
  private Codec<Either<TagKey<E>, List<Holder<E>>>> tagKeyOrValuesCodec;

  @Inject(method = "encode(Lnet/minecraft/core/HolderSet;Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;", at = @At("HEAD"), cancellable = true)
  private <T> void jaymostinkering$writeLazyTag(HolderSet<E> input, DynamicOps<T> ops, T prefix, CallbackInfoReturnable<DataResult<T>> cir) {
    if (!(input instanceof HolderSet.Named<E>)) {
      Optional<TagKey<E>> tag = input.unwrapKey();
      if (tag.isPresent()) {
        cir.setReturnValue(this.tagKeyOrValuesCodec.encode(Either.left(tag.get()), ops, prefix));
      }
    }
  }
}
