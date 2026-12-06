package vn.taczdof;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu's settings button for TaCZ Overhaul. */
public final class OverhaulModMenu implements ModMenuApi {
   @Override
   public ConfigScreenFactory<?> getModConfigScreenFactory() {
      return OverhaulSettingsScreen::new;
   }
}
