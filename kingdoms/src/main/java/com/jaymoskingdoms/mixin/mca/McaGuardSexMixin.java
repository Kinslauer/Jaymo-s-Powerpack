package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.WomenAtArms;
import java.util.Optional;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.VillagerFactory;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.registry.ProfessionsMCA;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy 2026-12-02, {@link WomenAtArms}) A new MCA guard (the melee trade) made with no sex set is a man, but for
 * {@link WomenAtArms#SHARE} in a hundred. Archers, and anyone made with a sex given, are left as they are.
 */
@Mixin(VillagerFactory.class)
abstract class McaGuardSexMixin {
	@Shadow
	@Final
	private Level world;
	@Shadow
	private Optional<Gender> gender;
	@Shadow
	private Optional<VillagerProfession> profession;

	@Inject(method = "build(Lnet/minecraft/world/entity/EntitySpawnReason;)Lnet/conczin/mca/entity/VillagerEntityMCA;", at = @At("HEAD"))
	private void jaymoskingdoms$mostlyMen(EntitySpawnReason reason, CallbackInfoReturnable<VillagerEntityMCA> cir) {
		if (this.gender.isEmpty() && this.profession.isPresent() && this.profession.get() == ProfessionsMCA.GUARD) {
			this.gender = Optional.of(WomenAtArms.woman(this.world.getRandom()) ? Gender.FEMALE : Gender.MALE);
		}
	}
}
