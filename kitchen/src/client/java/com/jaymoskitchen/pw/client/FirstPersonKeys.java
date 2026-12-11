package com.jaymoskitchen.pw.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * First-person Model's "Toggle Firstperson" key comes off F5 and F6 once per install, as in Reason (Powers' KeyConflicts).
 * On F5, the game's camera key, every camera switch also switched your first-person body on or off, so you came back to
 * first person with the plain arm instead of your body (Andy: "FPV is broken again"); its own default, F6, is the game's
 * debug options key. Unbound, Controls can set it again; a player's own rebind is never touched after this.
 */
public final class FirstPersonKeys {
	private static final String MARKER = "jaymoskitchen-firstperson-keys-v1";
	private static final String TOGGLE = "key.firstperson.toggle";
	private static final Set<String> FROM = Set.of("key.keyboard.f5", "key.keyboard.f6");

	private FirstPersonKeys() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("firstperson")) {
			return;
		}
		ClientLifecycleEvents.CLIENT_STARTED.register(FirstPersonKeys::unbindOnce);
	}

	private static void unbindOnce(Minecraft minecraft) {
		Path marker = FabricLoader.getInstance().getConfigDir().resolve(MARKER);
		if (Files.exists(marker)) {
			return;
		}
		for (KeyMapping mapping : minecraft.options.keyMappings) {
			if (TOGGLE.equals(mapping.getName()) && FROM.contains(mapping.saveString())) {
				mapping.setKey(InputConstants.UNKNOWN);
				KeyMapping.resetMapping();
				minecraft.options.save();
			}
		}
		try {
			Files.writeString(marker, "Jaymo's Kitchen took First-person Model's toggle key off F5/F6. Delete this file to do it again.\n");
		} catch (IOException e) {
			// written next start instead
		}
	}
}
