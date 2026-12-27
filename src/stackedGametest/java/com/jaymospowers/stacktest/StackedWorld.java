package com.jaymospowers.stacktest;

import codx.customchunks.StackDefinition;
import codx.customchunks.Stacks;
import com.jaymospowers.aether.cloudsea.CloudSea;
import com.jaymospowers.power.wind.aether.WindAether;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.Level;

/** Stacks the test server's Overworld as One Dimension stacks the pack's (its {@code OneWorld.stackFor}, our {@code OneDimensionDefaults}). */
public final class StackedWorld implements ModInitializer {
	@Override
	public void onInitialize() {
		Stacks.replace(Level.OVERWORLD, server -> Optional.of(new StackDefinition(
			List.of(ZFighterHighSky.HIGH_SKY, WindAether.AETHER, CloudSea.REALM, Level.OVERWORLD, Level.NETHER), Optional.of(Level.OVERWORLD), false, List.of(), 0,
			Map.of(), true, true, Optional.of(Level.OVERWORLD), true)));
	}
}
