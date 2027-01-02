package com.wope.armorrebalance.core.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class Look {
   static final Look STILL = new Look();

   protected Matrix4f move(Mesh.Bone b, ItemStack s, LivingEntity who, float time) {
      return null;
   }

   protected boolean shown(Mesh.Bone b, ItemStack s, LivingEntity who) {
      return true;
   }

   public static Matrix4f about(Vector3f p, float x, float y, float z) {
      return new Matrix4f().translate(p).rotateZ(z).rotateY(y).rotateX(x).translate(-p.x, -p.y, -p.z);
   }
}
