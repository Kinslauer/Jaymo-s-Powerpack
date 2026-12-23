package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTabOutput;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/** Adds items to a creative tab, as NeoForge's BuildCreativeModeTabContentsEvent; posted from Fabric's tab event */
public class BuildCreativeModeTabContentsEvent extends Event implements CreativeModeTab.Output {
  private final CreativeModeTab tab;
  private final FabricCreativeModeTabOutput output;

  public BuildCreativeModeTabContentsEvent(CreativeModeTab tab, FabricCreativeModeTabOutput output) {
    this.tab = tab;
    this.output = output;
  }

  public CreativeModeTab getTab() {
    return tab;
  }

  public ResourceKey<CreativeModeTab> getTabKey() {
    return BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(tab).orElseThrow();
  }

  public FeatureFlagSet getFlags() {
    return output.getEnabledFeatures();
  }

  public CreativeModeTab.ItemDisplayParameters getParameters() {
    return output.getContext();
  }

  public boolean hasPermissions() {
    return output.shouldShowOpRestrictedItems();
  }

  @Override
  public void accept(ItemStack stack, CreativeModeTab.TabVisibility visibility) {
    output.accept(stack, visibility);
  }

  public void insertAfter(ItemStack existing, ItemStack toInsert, CreativeModeTab.TabVisibility visibility) {
    output.insertAfter(existing, java.util.List.of(toInsert), visibility);
  }

  public void insertBefore(ItemStack existing, ItemStack toInsert, CreativeModeTab.TabVisibility visibility) {
    output.insertBefore(existing, java.util.List.of(toInsert), visibility);
  }

  public void insertAfter(ItemLike existing, ItemLike toInsert) {
    output.insertAfter(existing, toInsert);
  }
}
