package com.jaymospowers.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Sets Immersive Armors' initial config once per install before it reads {@code config/immersive_armors.json}:
 * random vanilla mob spawning in Immersive Armors is switched off ({@code mobEntityUseImmersiveArmorChance = 0}) so
 * Kingdoms places the sets on the factions and guards that fit them instead of scattering Steampunk or Divine pieces
 * onto random zombies. After that, any player or server edit stays untouched.
 */
public final class ImmersiveArmorsPreset implements PreLaunchEntrypoint {
	/** Bump to re-apply the preset once. */
	private static final String MARKER = "jaymospowers-immersive-armors-preset-v1";
	private static final String DEFAULTS = """
		{
		  "version": 1,
		  "hideSecondLayerUnderArmor": true,
		  "enableEffects": true,
		  "enableEnchantmentGlint": true,
		  "lootChance": 0.5,
		  "mobEntityUseImmersiveArmorChance": 0.0,
		  "overwriteValues": {}
		}
		""";

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded(ImmersiveArmorsRules.MOD)) {
			return;
		}
		Path marker = loader.getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		Path config = loader.getConfigDir().resolve("immersive_armors.json");
		try {
			if (Files.exists(config)) {
				JsonObject root = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
				root.addProperty("enableEffects", true);
				root.addProperty("mobEntityUseImmersiveArmorChance", 0.0F);
				Gson gson = new GsonBuilder().setPrettyPrinting().create();
				Files.writeString(config, gson.toJson(root));
			} else {
				Files.createDirectories(config.getParent());
				Files.writeString(config, DEFAULTS);
			}
			Files.writeString(marker, "Jaymo's Powers tuned Immersive Armors' default config (random mob armour off). Delete this file to run it again.\n");
		} catch (IOException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set Immersive Armors' config in {}", config, e);
		}
	}
}
