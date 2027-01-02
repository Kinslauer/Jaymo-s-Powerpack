package com.wope.darkscythe.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import com.wope.armorrebalance.core.client.Buffers;
import com.wope.armorrebalance.core.client.Things;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** The scythe in hands that our poses don't move. */
final class ScytheItem implements SpecialModelRenderer<ItemStack> {
   @Override
   public void submit(ItemStack stack, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
      if (stack != null) {
         Buffers b = new Buffers();
         Things.item(stack, pose, b, light, overlay);
         b.submit(out);
      }
   }

   @Override
   public void getExtents(Consumer<Vector3fc> out) {
      out.accept(new Vector3f(-0.3F, -0.6F, 0.0F));
      out.accept(new Vector3f(1.3F, 2.9F, 1.0F));
   }

   @Override
   public ItemStack extractArgument(ItemStack stack) {
      return stack;
   }

   record Unbaked() implements SpecialModelRenderer.Unbaked<ItemStack> {
      static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

      @Override
      public MapCodec<Unbaked> type() {
         return CODEC;
      }

      @Override
      public ScytheItem bake(SpecialModelRenderer.BakingContext context) {
         return new ScytheItem();
      }
   }
}
