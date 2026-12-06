package com.jaymoskingdoms.client.compat;

import mod.crend.autohud.api.AutoHudApi;

/**
 * Andy (2026-12-06): "Autohud should hide everything if it is on". Auto HUD (LGPL-3.0, in the pack) only fades another
 * mod's HUD layers when that mod names itself through its {@code autohud} entrypoint; this does, so each of Kingdoms's
 * layers fades and comes back with the vanilla bar it's attached to (the thirst drops with the food bar, and so on).
 * Auto HUD loads it only when it's installed.
 */
public final class AutoHudLayers implements AutoHudApi {
	@Override
	public String modId() {
		return "jaymoskingdoms";
	}
}
