package slimeknights.tconstruct.library.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.item.IModifiable;

/**
 * Where a tinker tool is held in the first person while it is used. The game assumes bows draw in a second, only pulls
 * its own crossbow, and holds a trident upright, while a tool has its own draw time and is drawn diagonally. Eating,
 * drinking and brushing, as well as swinging, are as the game does them.
 */
public class ToolHandTransforms {
  private ToolHandTransforms() {}

  /** Checks if the stack is held our way */
  public static boolean isTool(ItemStack stack) {
    return stack.getItem() instanceof IModifiable;
  }

  /**
   * Moves the tool to where it is held during use
   * @param timeHeld  Ticks the tool was used for
   * @return  False if the game is to do it
   */
  public static boolean applyUse(ItemUseAnimation animation, ItemStack stack, PoseStack pose, HumanoidArm arm, float inverseArmHeight, float timeHeld) {
    if (animation != ItemUseAnimation.BLOCK && animation != ItemUseAnimation.BOW && animation != ItemUseAnimation.CROSSBOW && animation != ItemUseAnimation.TRIDENT) {
      return false;
    }
    int side = arm == HumanoidArm.RIGHT ? 1 : -1;
    pose.translate(side * 0.56f, -0.52f + inverseArmHeight * -0.6f, -0.72f);

    float charge = timeHeld / Math.max(1, stack.getOrDefault(TinkerData.DRAWTIME, 20));
    switch (animation) {
      case BOW -> {
        pose.translate(side * -0.2785682f, 0.18344387f, 0.15731531f);
        pose.rotateDegrees(Axis.XP, -13.935f);
        pose.rotateDegrees(Axis.YP, side * 35.3f);
        pose.rotateDegrees(Axis.ZP, side * -9.785f);
        // bows pull slower at first
        applyCharge(pose, side, timeHeld, Math.min(1, (charge * charge + charge * 2) / 3), 0.04f);
      }
      case CROSSBOW -> {
        pose.translate(side * -0.4785682f, -0.094387f, 0.05731531f);
        pose.rotateDegrees(Axis.XP, -11.935f);
        pose.rotateDegrees(Axis.YP, side * 65.3f);
        pose.rotateDegrees(Axis.ZP, side * -9.785f);
        applyCharge(pose, side, timeHeld, Math.min(1, charge), 0.04f);
      }
      case TRIDENT -> {
        pose.translate(side * -0.5f, 0.7f, 0.1f);
        pose.rotateDegrees(Axis.XP, -90);
        pose.rotateDegrees(Axis.YP, side * 35.3f);
        pose.rotateDegrees(Axis.ZP, side * -9.785f);
        applyCharge(pose, side, timeHeld, Math.min(1, charge), 0.2f);
      }
      // the model of a blocking tool has its own pose
      default -> {}
    }
    return true;
  }

  /** Pulls the tool back as it charges, shaking under the strain */
  private static void applyCharge(PoseStack pose, int side, float timeHeld, float charge, float distance) {
    if (charge > 0.1f) {
      pose.translate(0, Mth.sin((timeHeld - 0.1f) * 1.3f) * (charge - 0.1f) * 0.004f, 0);
    }
    pose.translate(0, 0, charge * distance);
    pose.scale(1, 1, 1 + charge * 0.2f);
    pose.rotateDegrees(Axis.YN, side * 45);
  }
}
