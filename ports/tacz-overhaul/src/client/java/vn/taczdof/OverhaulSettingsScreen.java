package vn.taczdof;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import taczoverhaul.PersistentToggle;

/**
 * TaCZ Overhaul's settings, opened from Mod Menu. One switch per row for the parts that were ported; the original's PiP
 * scope, depth-of-field, physical drop and HUD-hiding switches aren't here because those parts aren't (PORT.md).
 */
public final class OverhaulSettingsScreen extends Screen {
   private static final int ROW = 24;
   private final Screen parent;

   public OverhaulSettingsScreen(Screen parent) {
      super(Component.literal("TaCZ Overhaul"));
      this.parent = parent;
   }

   @Override
   protected void init() {
      int width = Math.min(310, this.width - 20);
      int left = (this.width - width) / 2;
      int top = Math.max(30, this.height / 2 - 100);
      int row = 0;
      this.toggle(left, top + ROW * row++, width, "Magazine system (needs a restart)", ExtrasRev104::magazine, () -> ExtrasRev104.desired(0), () -> ExtrasRev104.toggle(0));
      this.toggle(left, top + ROW * row++, width, "TaCZ crosshair", () -> ExtrasRev104.desired(2), () -> ExtrasRev104.desired(2), () -> ExtrasRev104.toggle(2));
      this.toggle(left, top + ROW * row++, width, "Stronger recoil", ExtrasRev104::strongerRecoil, ExtrasRev104::strongerRecoil, () -> ExtrasRev104.toggle(5));
      this.toggle(left, top + ROW * row++, width, "Persistent block damage", PersistentToggle::enabled, PersistentToggle::enabled,
         () -> PersistentToggle.setEnabled(!PersistentToggle.enabled()));
      this.toggle(left, top + ROW * row++, width, "Bullet casings drop", CasingOptions::enabled, CasingOptions::enabled,
         () -> CasingOptions.setEnabled(!CasingOptions.enabled()));
      this.toggle(left, top + ROW * row++, width, "Free aim", FreeAimConfig::enabled, FreeAimConfig::enabled, FreeAimConfig::toggle);
      this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).bounds(this.width / 2 - 75, top + ROW * row + 12, 150, 20).build());
   }

   /** A row whose label shows the saved setting; {@code live} is what's in effect now (they differ until a restart). */
   private void toggle(int x, int y, int width, String name, BooleanSupplier live, BooleanSupplier saved, Runnable flip) {
      this.addRenderableWidget(Button.builder(label(name, live, saved), b -> {
         flip.run();
         b.setMessage(label(name, live, saved));
      }).bounds(x, y, width, 20).build());
   }

   private static Component label(String name, BooleanSupplier live, BooleanSupplier saved) {
      boolean on = saved.getAsBoolean();
      String state = on ? "ON" : "OFF";
      if (on != live.getAsBoolean()) {
         state += " after restart";
      }
      return Component.literal(name + ": " + state);
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
      super.extractRenderState(graphics, mouseX, mouseY, a);
      graphics.centeredText(this.font, this.title, this.width / 2, Math.max(30, this.height / 2 - 100) - 18, 0xFFFFFFFF);
   }

   @Override
   public void onClose() {
      this.minecraft.gui.setScreen(this.parent);
   }
}
