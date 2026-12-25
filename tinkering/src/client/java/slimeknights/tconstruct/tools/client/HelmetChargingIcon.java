package slimeknights.tconstruct.tools.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;

/** Bar drawn over the effect icon of a helmet as it charges, see {@link slimeknights.tconstruct.tools.logic.HelmetChargingEffect} */
public class HelmetChargingIcon {
  private static final Identifier BAR = TConstruct.getResource("mob_effect/helmet_charging_bar");
  private static final int SIZE = 18;
  /** Ticks the effect lasts past a full charge */
  private static final int EXTRA_TIME = 20;

  private HelmetChargingIcon() {}

  /** Draws the bar, filling from the bottom */
  public static void extractBar(GuiGraphicsExtractor graphics, RenderPipeline pipeline, MobEffectInstance instance, int x, int y) {
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.player == null) {
      return;
    }
    int drawtime = minecraft.player.getItemBySlot(EquipmentSlot.HEAD).getOrDefault(TinkerData.DRAWTIME, 0);
    int left = instance.getDuration() - EXTRA_TIME;
    if (drawtime > 0 && left < drawtime) {
      int height = left < 0 ? SIZE : (drawtime - left) * SIZE / drawtime;
      if (height > 0) {
        graphics.blitSprite(pipeline, BAR, SIZE, SIZE, 0, SIZE - height, x, y + SIZE - height, SIZE, height);
      }
    }
  }
}
