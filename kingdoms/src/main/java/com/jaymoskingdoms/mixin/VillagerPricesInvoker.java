package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A villager's prices set for one buyer, as when their trades open by hand ({@code FarFolk#trade}). */
@Mixin(Villager.class)
public interface VillagerPricesInvoker {
	@Invoker("updateSpecialPrices")
	void jaymoskingdoms$prices(Player player);
}
