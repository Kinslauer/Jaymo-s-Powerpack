package com.jaymospowers.stacktest;

import com.jaymospowers.power.zfighter.pangaea.PangaeaJoining;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** The lands join where the realms are stacked in one world, as in the pack: the Aether over them and the Nether under them go. */
public final class PangaeaStackTests {
	@GameTest(environment = "jaymospowers-stack-test:pangaea", maxTicks = 6000)
	public void theLandsJoinAndComeApart(final GameTestHelper helper) {
		PangaeaJoining.cycle(helper);
	}
}
