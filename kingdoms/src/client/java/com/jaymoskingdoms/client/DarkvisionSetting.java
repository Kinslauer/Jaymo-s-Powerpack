package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Whether the player wants the grey screen of a blood that sees in the dark ({@link DarkvisionClient}): a button on the
 * skill screen's Attributes tab, kept as a one-line file in the config folder. Only the screen is switched: the blood
 * still sees in the dark by the rules ({@link com.jaymoskingdoms.fight.combat.UpperHand}).
 */
final class DarkvisionSetting {
	private static boolean loaded, off;

	private DarkvisionSetting() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskingdoms-darkvision.txt");
	}

	/** Whether the player has switched the grey screen off. */
	static boolean off() {
		if (!loaded) {
			loaded = true;
			try {
				Path file = file();
				off = Files.exists(file) && Files.readString(file).trim().equals("off");
			} catch (IOException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't read the darkvision setting", e);
			}
		}
		return off;
	}

	/** The grey screen switched off, or back on, and kept so. */
	static void flip() {
		off = !off();
		try {
			Files.writeString(file(), off ? "off" : "on");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the darkvision setting", e);
		}
	}

	/** What the button says, as the setting stands. */
	static Component label() {
		return Component.translatable(off() ? "gui.jaymoskingdoms.darkvision.off" : "gui.jaymoskingdoms.darkvision.on");
	}

	/**
	 * (Andy, 2026-12-07: "same with the vision") Jaymo's Powers' ] wheel has a Darkvision slot on its Utility tab, shown to a
	 * blood that sees in the dark, that switches the grey screen as the Character page's button does.
	 */
	static void share() {
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:darkvision_wheel_has", (java.util.function.Predicate<net.minecraft.world.entity.player.Player>)com.jaymoskingdoms.Darkvision::has);
		share.put("jaymoskingdoms:darkvision_wheel_flip", (Runnable)DarkvisionSetting::flip);
		share.put("jaymoskingdoms:darkvision_wheel_label", (java.util.function.Supplier<Component>)DarkvisionSetting::label);
	}

	/** The button's label and tooltip, as the setting stands. */
	static void refresh(Button b) {
		b.setMessage(label());
		b.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.darkvision.tip")));
	}
}
