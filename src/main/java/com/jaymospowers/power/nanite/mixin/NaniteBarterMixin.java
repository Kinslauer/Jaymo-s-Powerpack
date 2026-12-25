package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A nanite piglin has a sharp eye for a trade: each gold ingot gets two goes at what it gives back. */
@Mixin(PiglinAi.class)
public abstract class NaniteBarterMixin {
	@ModifyReturnValue(method = "getBarterResponseItems", at = @At("RETURN"))
	private static List<ItemStack> nanotech$betterTrades(final List<ItemStack> items, @Local(argsOnly = true) final Piglin piglin) {
		if (!NaniteMobs.is(piglin) || !(piglin.level() instanceof ServerLevel level)) {
			return items;
		}
		final List<ItemStack> more = new ArrayList<>(items);
		more.addAll(level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.PIGLIN_BARTERING).getRandomItems(
			new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, piglin).create(LootContextParamSets.PIGLIN_BARTER)));
		return more;
	}
}
