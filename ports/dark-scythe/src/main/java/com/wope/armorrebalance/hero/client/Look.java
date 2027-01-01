package com.wope.armorrebalance.hero.client;

import com.wope.armorrebalance.core.client.Mesh;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public class Look extends com.wope.armorrebalance.core.client.Look {
   public final float x;
   public final float y;
   public final float z;

   public Look(float x, float y, float z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public Look(float x, float y, float z, float roll) {
      this(x, y, z);
   }

   protected float raised(ItemStack s) {
      return 0.0F;
   }

   protected Matrix4f move(Mesh.Bone b, ItemStack s, float time) {
      return null;
   }

   protected boolean shown(Mesh.Bone b, ItemStack s) {
      return true;
   }

   @Override
   protected final Matrix4f move(Mesh.Bone b, ItemStack s, LivingEntity who, float time) {
      return this.move(b, s, time);
   }

   @Override
   protected final boolean shown(Mesh.Bone b, ItemStack s, LivingEntity who) {
      return this.shown(b, s);
   }
}
