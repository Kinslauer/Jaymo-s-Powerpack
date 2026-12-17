package com.jaymoskingdoms.mixin.hearthstead;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A Hearthstead village's bell (its centre) and the ovens its one-time sweep found (null until it has run). */
@Pseudo
@Mixin(targets = "com.hearthstead.life.VillageLife$Village", remap = false)
public interface HearthsteadVillageAccess {
	@Accessor(value = "bell", remap = false)
	BlockPos jaymoskingdoms$bell();

	@Accessor(value = "ovens", remap = false)
	List<BlockPos> jaymoskingdoms$ovens();
}
