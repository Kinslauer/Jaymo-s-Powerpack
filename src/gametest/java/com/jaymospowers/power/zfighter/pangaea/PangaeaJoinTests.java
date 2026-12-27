package com.jaymospowers.power.zfighter.pangaea;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * The lands join in the Overworld's place, and come apart again. Alone in its environment, since it changes the world every other
 * test stands in: the tests' own ground is held loaded, so it's kept.
 */
public class PangaeaJoinTests {
	@GameTest(environment = "jaymospowers-test:pangaea", maxTicks = 6000)
	public void theLandsJoinAndComeApart(final GameTestHelper helper) {
		PangaeaJoining.cycle(helper);
	}
}
