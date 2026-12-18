// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.client.nethermaw;

import com.jaymoskingdoms.nethermaw.NethermawEntity;
import com.jaymoskingdoms.nethermaw.NethermawGeometry;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** The Nethermaw's model, built in code from {@link NethermawGeometry} (1024 px texture), and its swimming, breathing and looks. */
public class NethermawModel extends EntityModel<NethermawRenderState> {
   private static final float PUPIL_TRAVEL_Z = 4.0F;
   private static final float PUPIL_TRAVEL_Y = 0.0F;
   private static final float DROOP_1 = (float)Math.toRadians(-3.0);
   private static final float DROOP_2 = (float)Math.toRadians(-5.0);
   private static final float DROOP_3 = 0.0F;
   private static final String[] PIPES = new String[]{
      "spike_front_left", "spike_mid_left", "spike_rear_left", "spike_front_right", "spike_mid_right", "spike_rear_right"
   };
   private static final CubeDeformation FLAT = new CubeDeformation(0.05F);
   private final Map<String, ModelPart> parts = new HashMap<>();
   private final Map<String, float[]> rest = new HashMap<>();
   private final KeyframeAnimation dive, breach, shake;

   public NethermawModel(ModelPart root) {
      super(root);

      for (NethermawGeometry.Part p : NethermawGeometry.PARTS) {
         ModelPart parent = p.parent().equals("root") ? root : this.parts.get(p.parent());
         ModelPart part = parent.getChild(p.name());
         this.parts.put(p.name(), part);
         this.rest.put(p.name(), new float[]{part.xRot, part.yRot, part.zRot});
      }

      this.dive = NethermawAnimations.DIVE.bake(root);
      this.breach = NethermawAnimations.BREACH.bake(root);
      this.shake = NethermawAnimations.SHAKE.bake(root);
   }

   public static LayerDefinition createBodyLayer() {
      MeshDefinition data = new MeshDefinition();
      Map<String, PartDefinition> nodes = new HashMap<>();
      nodes.put("root", data.getRoot());
      Map<String, CubeListBuilder> builders = new HashMap<>();

      for (NethermawGeometry.Cuboid c : NethermawGeometry.CUBOIDS) {
         CubeListBuilder builder = builders.computeIfAbsent(c.part(), k -> CubeListBuilder.create()).texOffs(c.u(), c.v());
         if (c.w() != 0 && c.h() != 0 && c.d() != 0) {
            builder.addBox(c.x(), c.y(), c.z(), c.w(), c.h(), c.d());
         } else {
            builder.addBox(c.x(), c.y(), c.z(), c.w(), c.h(), c.d(), FLAT);
         }
      }

      for (NethermawGeometry.Part p : NethermawGeometry.PARTS) {
         PartDefinition parent = nodes.get(p.parent());
         CubeListBuilder builder = builders.getOrDefault(p.name(), CubeListBuilder.create());
         nodes.put(p.name(), parent.addOrReplaceChild(p.name(), builder, PartPose.offsetAndRotation(p.px(), p.py(), p.pz(), p.pitch(), p.yaw(), p.roll())));
      }

      return LayerDefinition.create(data, 1024, 1024);
   }

   private void set(String name, float dPitch, float dYaw, float dRoll) {
      ModelPart part = this.parts.get(name);
      if (part != null) {
         float[] r = this.rest.get(name);
         part.xRot = r[0] + dPitch;
         part.yRot = r[1] + dYaw;
         part.zRot = r[2] + dRoll;
      }
   }

   private void pupil(String name, float u, float v) {
      ModelPart part = this.parts.get(name);
      if (part != null) {
         part.z -= u * 4.0F;
         part.y -= v * 0.0F;
      }
   }

   @Override
   public void setupAnim(NethermawRenderState state) {
      super.setupAnim(state);
      float animationProgress = state.ageInTicks;
      float t = animationProgress;
      float p = state.phase;
      float swim = 0.45F + 0.75F * state.intensity;
      float lagTail1 = state.lagTail1;
      float lagTail2 = state.lagTail2;
      float lagTail3 = state.lagTail3;
      float lead = state.lead;
      float waveFront = 0.03F * swim * Mth.sin(p);
      float waveRear = -0.045F * swim * Mth.sin(p - 0.9F);
      this.set("tail_1", DROOP_1 + 0.01F * Mth.sin(animationProgress * 0.07F), waveRear - 0.1F * swim * Mth.sin(p - 1.8F) + lagTail1, 0.0F);
      this.set("tail_2", DROOP_2, -0.15F * swim * Mth.sin(p - 2.7F) + lagTail2, 0.0F);
      this.set("tail_3", 0.0F, -0.21F * swim * Mth.sin(p - 3.6F) + lagTail3, 0.05F * swim * Mth.sin(p - 3.6F));
      float dockPitch = (float)NethermawEntity.DOCK_PITCH * state.dock;
      this.set(
         "head",
         dockPitch
            + 0.015F * Mth.sin(animationProgress * 0.05F)
            - 0.05F * state.warning * (0.5F + 0.5F * Mth.sin(animationProgress * 0.6F))
            - 0.28F * state.yawn,
         waveFront + 0.035F * swim * Mth.sin(p + 0.6F) + lead,
         0.0F
      );
      float gape = Math.max(state.mouthOpen, state.yawn);
      this.set("jaw", gape * 0.66F + 0.015F * (1.0F + Mth.sin(animationProgress * 0.09F)), 0.0F, 0.0F);
      float rowF = Mth.sin(p + 0.3F);
      this.set("flipper_right", 0.0F, -0.12F * swim * rowF, -0.07F * swim * Mth.sin(p + 1.3F));
      this.set("flipper_left", 0.0F, 0.12F * swim * rowF, 0.07F * swim * Mth.sin(p + 1.3F));
      float flex = 0.02F * Mth.sin(animationProgress * 0.06F);

      for (int i = 0; i < PIPES.length; i++) {
         boolean left = i < 3;
         float sideSign = left ? 1.0F : -1.0F;
         float tremble = state.warning * 0.02F * Mth.sin(t * 1.7F + i * 1.9F);
         float spread = state.flare * (float)Math.toRadians(3.0);
         float tipsUp = flex + (left ? 0.0F : 0.4F * flex) - tremble - spread;
         this.set(PIPES[i], 0.0F, -sideSign * 0.01F * Mth.sin(p) - sideSign * spread * 0.6F, -sideSign * tipsUp);
      }

      this.pupil("pupil_l", state.pupilX[0], state.pupilY[0]);
      this.pupil("pupil_r", state.pupilX[1], state.pupilY[1]);
      float lid = 1.0F - 0.92F * state.blink;
      ModelPart eyeL = this.parts.get("eye_l");
      ModelPart eyeR = this.parts.get("eye_r");
      if (eyeL != null) {
         eyeL.yScale = lid;
      }

      if (eyeR != null) {
         eyeR.yScale = lid;
      }

      this.dive.apply(state.dive, t);
      this.breach.apply(state.breach, t);
      this.shake.apply(state.shake, t);
   }
}
