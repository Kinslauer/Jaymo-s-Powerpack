// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import java.util.List;

public final class NethermawGeometry {
   public static final int TEX_W = 1024;
   public static final int TEX_H = 1024;
   public static final float[][] SPINE_TIPS = new float[][]{
      {-1.66F, 5.38F, 9.19F},
      {1.66F, 5.38F, 9.19F},
      {-9.85F, 11.74F, 2.24F},
      {9.85F, 11.74F, 2.24F},
      {-9.97F, 8.74F, -0.25F},
      {9.97F, 8.74F, -0.25F},
      {-6.71F, 7.44F, -4.11F},
      {6.71F, 7.44F, -4.11F},
      {-9.41F, 12.06F, 2.57F},
      {9.41F, 12.06F, 2.57F},
      {-9.64F, 9.08F, 0.02F},
      {9.64F, 9.08F, 0.02F},
      {-6.46F, 7.64F, -3.93F},
      {6.46F, 7.64F, -3.93F}
   };
   public static final List<NethermawGeometry.Part> PARTS = List.of(
      new NethermawGeometry.Part("body", "root", 0.0F, 24.0F, 0.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("head", "body", 0.0F, -74.0F, -130.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("jaw", "head", 0.0F, 48.0F, -2.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("teeth_upper_right", "head", -42.0F, 41.0F, -53.0F, 0.0F, 0.0F, 0.09F),
      new NethermawGeometry.Part("teeth_lower_right", "jaw", -39.0F, -6.0F, -57.0F, 0.0F, 0.0F, -0.09F),
      new NethermawGeometry.Part("teeth_upper_left", "head", 42.0F, 41.0F, -53.0F, 0.0F, 0.0F, -0.09F),
      new NethermawGeometry.Part("teeth_lower_left", "jaw", 39.0F, -6.0F, -57.0F, 0.0F, 0.0F, 0.09F),
      new NethermawGeometry.Part("teeth_upper_front", "head", 0.0F, 41.0F, -102.0F, -0.09F, 0.0F, 0.0F),
      new NethermawGeometry.Part("teeth_lower_front", "jaw", 0.0F, -6.0F, -96.0F, 0.09F, 0.0F, 0.0F),
      new NethermawGeometry.Part("eye_r", "head", -43.25F, 25.0F, -20.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("pupil_r", "eye_r", -0.25F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("eye_l", "head", 43.25F, 25.0F, -20.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("pupil_l", "eye_l", 0.25F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("flipper_right", "body", -48.0F, 4.0F, -110.0F, 0.0F, 0.61F, -0.35F),
      new NethermawGeometry.Part("flipper_left", "body", 48.0F, 4.0F, -110.0F, 0.0F, -0.61F, 0.35F),
      new NethermawGeometry.Part("tail_1", "body", 0.0F, -28.0F, 17.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("tail_2", "tail_1", 0.0F, 0.0F, 87.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("tail_3", "tail_2", 0.0F, 1.0F, 68.0F, 0.0F, 0.0F, 0.0F),
      new NethermawGeometry.Part("tail_fin", "tail_3", 0.0F, -20.0F, 0.0F, 0.0F, 0.0F, -1.61F),
      new NethermawGeometry.Part("spike_front_right", "body", -48.0F, -64.0F, -19.0F, 0.0F, 0.35F, 0.84F),
      new NethermawGeometry.Part("spike_front_left", "body", 48.0F, -64.0F, -19.0F, 0.0F, -0.35F, -0.84F),
      new NethermawGeometry.Part("spike_mid_right", "body", -48.0F, -52.0F, 21.0F, 0.58F, 0.48F, 0.58F),
      new NethermawGeometry.Part("spike_mid_left", "body", 48.0F, -52.0F, 21.0F, 0.58F, -0.48F, -0.58F),
      new NethermawGeometry.Part("spike_rear_right", "body", -48.0F, -44.0F, 61.0F, 1.02F, 0.89F, 0.73F),
      new NethermawGeometry.Part("spike_rear_left", "body", 48.0F, -44.0F, 61.0F, 1.02F, -0.89F, -0.73F)
   );
   public static final List<NethermawGeometry.Cuboid> CUBOIDS = List.of(
      new NethermawGeometry.Cuboid("body", -48.0F, -80.0F, -130.0F, 96, 77, 147, 0, 0),
      new NethermawGeometry.Cuboid("head", -43.0F, -2.0F, -108.0F, 86, 50, 109, 487, 0),
      new NethermawGeometry.Cuboid("head", -37.0F, -12.0F, -28.0F, 21, 14, 22, 878, 0),
      new NethermawGeometry.Cuboid("head", 16.0F, -12.0F, -28.0F, 21, 14, 22, 889, 225),
      new NethermawGeometry.Cuboid("jaw", -39.0F, -6.0F, -96.0F, 78, 26, 96, 313, 225),
      new NethermawGeometry.Cuboid("teeth_upper_right", 0.0F, 0.0F, -49.0F, 0, 12, 98, 0, 371),
      new NethermawGeometry.Cuboid("teeth_lower_right", 0.0F, -14.0F, -39.0F, 0, 14, 78, 621, 371),
      new NethermawGeometry.Cuboid("teeth_upper_left", 0.0F, 0.0F, -49.0F, 0, 12, 98, 197, 371),
      new NethermawGeometry.Cuboid("teeth_lower_left", 0.0F, -14.0F, -39.0F, 0, 14, 78, 778, 371),
      new NethermawGeometry.Cuboid("teeth_upper_front", -37.0F, 0.0F, 0.0F, 74, 12, 0, 857, 665),
      new NethermawGeometry.Cuboid("teeth_lower_front", -39.0F, -14.0F, 0.0F, 78, 14, 0, 700, 665),
      new NethermawGeometry.Cuboid("eye_r", 0.0F, -7.0F, -8.0F, 0, 14, 16, 965, 0),
      new NethermawGeometry.Cuboid("pupil_r", 0.0F, -3.0F, -3.0F, 0, 6, 6, 998, 0),
      new NethermawGeometry.Cuboid("eye_l", 0.0F, -7.0F, -8.0F, 0, 14, 16, 976, 225),
      new NethermawGeometry.Cuboid("pupil_l", 0.0F, -3.0F, -3.0F, 0, 6, 6, 1011, 0),
      new NethermawGeometry.Cuboid("flipper_right", -88.0F, -51.0F, -8.0F, 110, 8, 36, 651, 567),
      new NethermawGeometry.Cuboid("flipper_left", -22.0F, -51.0F, -8.0F, 110, 8, 36, 0, 620),
      new NethermawGeometry.Cuboid("tail_1", -34.0F, -45.0F, -1.0F, 68, 57, 88, 0, 225),
      new NethermawGeometry.Cuboid("tail_2", -22.0F, -39.0F, -1.0F, 44, 48, 69, 662, 225),
      new NethermawGeometry.Cuboid("tail_2", -22.0F, -31.0F, 56.0F, 44, 24, 69, 394, 371),
      new NethermawGeometry.Cuboid("tail_3", -72.0F, -23.0F, -6.0F, 144, 6, 78, 0, 482),
      new NethermawGeometry.Cuboid("tail_fin", -10.0F, -3.0F, 10.0F, 59, 6, 45, 442, 567),
      new NethermawGeometry.Cuboid("spike_front_right", -68.0F, -25.0F, -92.0F, 96, 30, 30, 445, 482),
      new NethermawGeometry.Cuboid("spike_front_right", -147.0F, -19.0F, -86.0F, 80, 18, 18, 671, 620),
      new NethermawGeometry.Cuboid("spike_front_left", -28.0F, -25.0F, -92.0F, 96, 30, 30, 698, 482),
      new NethermawGeometry.Cuboid("spike_front_left", 67.0F, -19.0F, -86.0F, 80, 18, 18, 0, 665),
      new NethermawGeometry.Cuboid("spike_mid_right", -43.0F, -76.0F, -72.0F, 84, 26, 26, 0, 567),
      new NethermawGeometry.Cuboid("spike_mid_right", -114.0F, -71.0F, -67.0F, 72, 16, 16, 197, 665),
      new NethermawGeometry.Cuboid("spike_mid_left", -41.0F, -76.0F, -72.0F, 84, 26, 26, 221, 567),
      new NethermawGeometry.Cuboid("spike_mid_left", 42.0F, -71.0F, -67.0F, 72, 16, 16, 374, 665),
      new NethermawGeometry.Cuboid("spike_rear_right", -1.0F, -83.0F, -31.0F, 72, 22, 22, 293, 620),
      new NethermawGeometry.Cuboid("spike_rear_right", -60.0F, -79.0F, -27.0F, 60, 14, 14, 868, 620),
      new NethermawGeometry.Cuboid("spike_rear_left", -71.0F, -83.0F, -31.0F, 72, 22, 22, 482, 620),
      new NethermawGeometry.Cuboid("spike_rear_left", 0.0F, -79.0F, -27.0F, 60, 14, 14, 551, 665)
   );

   private NethermawGeometry() {
   }

   public record Cuboid(String part, float x, float y, float z, int w, int h, int d, int u, int v) {
   }

   public record Part(String name, String parent, float px, float py, float pz, float pitch, float yaw, float roll) {
   }
}
