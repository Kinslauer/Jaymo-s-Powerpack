package com.jaymospowers.test.perf;

import net.fabricmc.api.ModInitializer;

/** Test-only. */
public final class PerfInit implements ModInitializer {
	@Override
	public void onInitialize() {
		PerfServer.listen();
	}
}
