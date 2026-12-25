package com.jaymostinkering.neo.common.loot;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** Changes the drops of every loot table it applies to, as NeoForge's IGlobalLootModifier */
public interface IGlobalLootModifier {
  Codec<IGlobalLootModifier> DIRECT_CODEC = Codec.lazyInitialized(() -> NeoForgeRegistries.GLOBAL_LOOT_MODIFIER_SERIALIZERS.byNameCodec()
    .dispatch(IGlobalLootModifier::codec, codec -> codec));
  Codec<LootItemCondition[]> LOOT_CONDITIONS_CODEC = LootItemCondition.DIRECT_CODEC.listOf().xmap(
    list -> list.toArray(LootItemCondition[]::new), java.util.List::of);

  /** Changes the drops; returns the new list */
  ObjectArrayList<ItemStack> apply(ObjectArrayList<ItemStack> generatedLoot, LootContext context);

  MapCodec<? extends IGlobalLootModifier> codec();
}
