// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.client.nethermaw;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.animation.AnimationChannel.Interpolations;
import net.minecraft.client.animation.AnimationChannel.Targets;
import net.minecraft.client.animation.AnimationDefinition.Builder;

public final class NethermawAnimations {
   private static final String[] LEFT_PIPES = new String[]{"spike_front_left", "spike_mid_left", "spike_rear_left"};
   private static final String[] RIGHT_PIPES = new String[]{"spike_front_right", "spike_mid_right", "spike_rear_right"};
   public static final AnimationDefinition DIVE = pipes(
         Builder.withLength(3.5F)
            .addAnimation(
               "head",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.5F, -6.0F, 0.0F, 0.0F),
                  rot(1.3F, 14.0F, 0.0F, 0.0F),
                  rot(2.6F, 9.0F, 0.0F, 0.0F),
                  rot(3.5F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation("head", rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(0.6F, -3.0F, 0.0F, 0.0F), rot(1.5F, 7.0F, 0.0F, 0.0F), rot(3.5F, 0.0F, 0.0F, 0.0F)))
            .addAnimation(
               "tail_1",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.7F, -2.0F, 0.0F, 0.0F),
                  rot(1.6F, 6.0F, 0.0F, 0.0F),
                  rot(2.6F, 4.0F, 0.0F, 0.0F),
                  rot(3.5F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_1",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.9F, -3.0F, 0.0F, 0.0F),
                  rot(1.9F, 10.0F, 0.0F, 0.0F),
                  rot(2.8F, 5.0F, 0.0F, 0.0F),
                  rot(3.5F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_2",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(1.1F, -3.0F, 0.0F, 0.0F),
                  rot(2.1F, 12.0F, 0.0F, 0.0F),
                  rot(3.0F, 5.0F, 0.0F, 0.0F),
                  rot(3.5F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_3",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(1.3F, -4.0F, 0.0F, 0.0F),
                  rot(2.3F, 16.0F, 0.0F, 0.0F),
                  rot(3.2F, 6.0F, 0.0F, 0.0F),
                  rot(3.5F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "flipper_right",
               rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(1.2F, 0.0F, -25.0F, 12.0F), rot(2.6F, 0.0F, -20.0F, 10.0F), rot(3.5F, 0.0F, 0.0F, 0.0F))
            )
            .addAnimation(
               "flipper_left", rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(1.2F, 0.0F, 25.0F, -12.0F), rot(2.6F, 0.0F, 20.0F, -10.0F), rot(3.5F, 0.0F, 0.0F, 0.0F))
            ),
         new float[][]{{0.0F, 0.0F}, {1.5F, 5.0F}, {3.5F, 0.0F}}
      )
      .build();
   public static final AnimationDefinition BREACH = pipes(
         Builder.withLength(3.0F)
            .addAnimation(
               "head",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.2F, -8.0F, 0.0F, 0.0F),
                  rot(0.7F, -18.0F, 0.0F, 0.0F),
                  rot(1.4F, 8.0F, 0.0F, 0.0F),
                  rot(1.9F, -4.0F, 5.0F, 0.0F),
                  rot(2.15F, -2.0F, -5.0F, 0.0F),
                  rot(2.4F, 2.0F, 4.0F, 0.0F),
                  rot(2.65F, 1.0F, -3.0F, 0.0F),
                  rot(2.85F, 0.0F, 1.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "head",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.2F, -3.0F, 0.0F, 0.0F),
                  rot(0.8F, -8.0F, 0.0F, 0.0F),
                  rot(1.5F, 4.0F, 0.0F, 0.0F),
                  rot(2.2F, -1.0F, 0.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation("jaw", rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(1.3F, 10.0F, 0.0F, 0.0F), rot(1.8F, -4.0F, 0.0F, 0.0F), rot(2.3F, 0.0F, 0.0F, 0.0F)))
            .addAnimation(
               "body",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(1.9F, 0.0F, 0.0F, 3.0F),
                  rot(2.2F, 0.0F, 0.0F, -3.0F),
                  rot(2.5F, 0.0F, 0.0F, 2.0F),
                  rot(2.8F, 0.0F, 0.0F, -1.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_1",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.6F, -6.0F, 0.0F, 0.0F),
                  rot(1.3F, -10.0F, 0.0F, 0.0F),
                  rot(2.0F, 3.0F, 0.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_1",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.8F, -8.0F, 0.0F, 0.0F),
                  rot(1.5F, -12.0F, 0.0F, 0.0F),
                  rot(2.2F, 4.0F, 0.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_2",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(1.0F, -8.0F, 0.0F, 0.0F),
                  rot(1.7F, -12.0F, 0.0F, 0.0F),
                  rot(2.4F, 5.0F, 0.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_3",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(1.2F, -8.0F, 0.0F, 0.0F),
                  rot(1.9F, -14.0F, 0.0F, 0.0F),
                  rot(2.6F, 6.0F, 0.0F, 0.0F),
                  rot(3.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation("flipper_right", rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(0.9F, 0.0F, 10.0F, -10.0F), rot(2.2F, 0.0F, 0.0F, 0.0F)))
            .addAnimation("flipper_left", rotate(rot(0.0F, 0.0F, 0.0F, 0.0F), rot(0.9F, 0.0F, -10.0F, 10.0F), rot(2.2F, 0.0F, 0.0F, 0.0F))),
         new float[][]{{0.0F, 0.0F}, {0.8F, 6.0F}, {1.6F, -3.0F}, {2.4F, 0.0F}}
      )
      .build();
   public static final AnimationDefinition SHAKE = pipes(
         Builder.withLength(1.6F)
            .addAnimation(
               "head",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.12F, -2.0F, 11.0F, 7.0F),
                  rot(0.26F, 1.0F, -11.0F, -7.0F),
                  rot(0.4F, -1.0F, 9.0F, 5.0F),
                  rot(0.54F, 1.0F, -8.0F, -4.0F),
                  rot(0.68F, 0.0F, 6.0F, 3.0F),
                  rot(0.82F, 0.0F, -4.0F, -2.0F),
                  rot(0.96F, 0.0F, 3.0F, 1.0F),
                  rot(1.1F, 0.0F, -2.0F, 0.0F),
                  rot(1.24F, 0.0F, 1.0F, 0.0F),
                  rot(1.6F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "jaw",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.2F, 5.0F, 0.0F, 0.0F),
                  rot(0.45F, 1.0F, 0.0F, 0.0F),
                  rot(0.7F, 3.0F, 0.0F, 0.0F),
                  rot(1.0F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "body",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.18F, 0.0F, 0.0F, 5.0F),
                  rot(0.32F, 0.0F, 0.0F, -5.0F),
                  rot(0.46F, 0.0F, 0.0F, 4.0F),
                  rot(0.6F, 0.0F, 0.0F, -3.0F),
                  rot(0.74F, 0.0F, 0.0F, 2.0F),
                  rot(0.88F, 0.0F, 0.0F, -1.0F),
                  rot(1.1F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_1",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.22F, 0.0F, 6.0F, 0.0F),
                  rot(0.36F, 0.0F, -6.0F, 0.0F),
                  rot(0.5F, 0.0F, 5.0F, 0.0F),
                  rot(0.64F, 0.0F, -4.0F, 0.0F),
                  rot(0.78F, 0.0F, 3.0F, 0.0F),
                  rot(0.92F, 0.0F, -2.0F, 0.0F),
                  rot(1.2F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_2",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.3F, 0.0F, 8.0F, 0.0F),
                  rot(0.44F, 0.0F, -8.0F, 0.0F),
                  rot(0.58F, 0.0F, 6.0F, 0.0F),
                  rot(0.72F, 0.0F, -5.0F, 0.0F),
                  rot(0.86F, 0.0F, 3.0F, 0.0F),
                  rot(1.0F, 0.0F, -2.0F, 0.0F),
                  rot(1.3F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "tail_3",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.38F, 0.0F, 10.0F, 2.0F),
                  rot(0.52F, 0.0F, -10.0F, -2.0F),
                  rot(0.66F, 0.0F, 8.0F, 1.0F),
                  rot(0.8F, 0.0F, -6.0F, -1.0F),
                  rot(0.94F, 0.0F, 4.0F, 0.0F),
                  rot(1.08F, 0.0F, -2.0F, 0.0F),
                  rot(1.4F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "flipper_right",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.14F, 0.0F, 0.0F, -14.0F),
                  rot(0.28F, 0.0F, 0.0F, 12.0F),
                  rot(0.42F, 0.0F, 0.0F, -10.0F),
                  rot(0.56F, 0.0F, 0.0F, 8.0F),
                  rot(0.7F, 0.0F, 0.0F, -5.0F),
                  rot(0.84F, 0.0F, 0.0F, 3.0F),
                  rot(1.1F, 0.0F, 0.0F, 0.0F)
               )
            )
            .addAnimation(
               "flipper_left",
               rotate(
                  rot(0.0F, 0.0F, 0.0F, 0.0F),
                  rot(0.14F, 0.0F, 0.0F, 14.0F),
                  rot(0.28F, 0.0F, 0.0F, -12.0F),
                  rot(0.42F, 0.0F, 0.0F, 10.0F),
                  rot(0.56F, 0.0F, 0.0F, -8.0F),
                  rot(0.7F, 0.0F, 0.0F, 5.0F),
                  rot(0.84F, 0.0F, 0.0F, -3.0F),
                  rot(1.1F, 0.0F, 0.0F, 0.0F)
               )
            ),
         new float[][]{{0.0F, 0.0F}, {0.15F, 3.0F}, {0.3F, -3.0F}, {0.45F, 2.0F}, {0.6F, -2.0F}, {0.75F, 1.0F}, {0.9F, -1.0F}, {1.2F, 0.0F}}
      )
      .build();

   private NethermawAnimations() {
   }

   private static Keyframe rot(float seconds, float pitch, float yaw, float roll) {
      return new Keyframe(seconds, KeyframeAnimations.degreeVec(pitch, yaw, roll), Interpolations.CATMULLROM);
   }

   private static AnimationChannel rotate(Keyframe... keyframes) {
      return new AnimationChannel(Targets.ROTATION, keyframes);
   }

   private static Builder pipes(Builder b, float[][] tipsDown) {
      Keyframe[] left = new Keyframe[tipsDown.length];
      Keyframe[] right = new Keyframe[tipsDown.length];

      for (int i = 0; i < tipsDown.length; i++) {
         left[i] = rot(tipsDown[i][0], 0.0F, 0.0F, tipsDown[i][1]);
         right[i] = rot(tipsDown[i][0], 0.0F, 0.0F, -tipsDown[i][1]);
      }

      for (String n : LEFT_PIPES) {
         b.addAnimation(n, rotate(left));
      }

      for (String n : RIGHT_PIPES) {
         b.addAnimation(n, rotate(right));
      }

      return b;
   }
}
