package com.jaymoskitchen.pw;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Kitchen's stand-in for Jaymo's Powers' main class, for the freerunning copied from Powers ({@code pw} package): ids
 * land in Kitchen's own namespace, so nothing clashes with Powers when both are installed (Kitchen's copy then stays off,
 * {@link com.jaymoskitchen.freerun.KitchenFreerun}).
 */
public final class JaymosPowers {
	public static final String MOD_ID = JaymosKitchen.MOD_ID;
	public static final Logger LOGGER = LoggerFactory.getLogger("jaymoskitchen-freerun");

	private JaymosPowers() {
	}

	public static Identifier id(String path) {
		return JaymosKitchen.id(path);
	}
}
