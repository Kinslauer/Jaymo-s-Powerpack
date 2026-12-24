package com.jaymostinkering.neo.common.conditions;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.fabricmc.loader.api.FabricLoader;

/** Passes when a mod is loaded */
public record ModLoadedCondition(String modid) implements ICondition {
  public static final MapCodec<ModLoadedCondition> CODEC = Codec.STRING.xmap(ModLoadedCondition::new, ModLoadedCondition::modid).fieldOf("modid");

  @Override
  public boolean test(IContext context) {
    return FabricLoader.getInstance().isModLoaded(modid);
  }

  @Override
  public MapCodec<? extends ICondition> codec() {
    return CODEC;
  }
}
