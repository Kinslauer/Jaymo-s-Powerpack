package com.wope.armorrebalance.core.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Reach {
   public static final List<Reach.Later> LATER = new CopyOnWriteArrayList<>();

   private Reach() {
   }

   public static float free(LivingEntity p, boolean main, float pt) {
      Fighter f = Fighters.of(p);
      return f == null ? 1.0F : 1.0F - Poser.share(f.own, pt) * Poser.share(f.arm[main ? 0 : 1], pt);
   }

   public static boolean foreign(PlayerModel<?> m) {
      return Limbs.foreign(m.rightArm) || Limbs.foreign(m.leftArm);
   }

   public static void arm(PlayerModel<?> m, boolean left, Vector3f fist, Vector3f elbow, float w) {
      if (!(w < 0.01F)) {
         ModelPart part = left ? m.leftArm : m.rightArm;
         Quaternionf q = new Quaternionf();
         float bend = Body.solve(
            left ? 1 : 0,
            Body.model(fist.x, fist.y, fist.z).add(0.0F, part.y - 2.0F, 0.0F).sub(part.x, part.y, part.z),
            new Vector3f(-elbow.x, -elbow.y, elbow.z),
            q
         );
         float was = Bend.of(part);
         Poser.euler(part, w < 1.0F ? new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot).slerp(q, w) : q);
         Bend.set(part, was + (-bend - was) * w, 4.0F);
         (left ? m.leftSleeve : m.rightSleeve).copyFrom(part);
      }
   }

   public interface Later {
      void pose(AbstractClientPlayer var1, PlayerModel<?> var2, float var3);
   }
}
