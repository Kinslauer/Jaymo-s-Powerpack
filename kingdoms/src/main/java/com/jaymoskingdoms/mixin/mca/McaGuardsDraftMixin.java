package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.WomenAtArms;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.registry.ProfessionsMCA;
import net.conczin.mca.server.world.data.villageComponents.VillageGuardsManager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * (Andy 2026-12-02, {@link WomenAtArms}) MCA's village drafts a resident at random as its next guard or archer, turn about.
 * A woman picked for the guard's turn takes it only if {@link WomenAtArms#mayGuard} says so (fixed for each woman, so the
 * draft trying again never wears it down); otherwise she keeps her trade and the village drafts someone else next time.
 * The archer's turn is untouched, but under a noble tyrant's law no woman takes either ({@code NobleTyrants}).
 */
@Mixin(VillageGuardsManager.class)
abstract class McaGuardsDraftMixin {
	@Redirect(method = "spawnGuards", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setProfession(Lnet/minecraft/world/entity/npc/villager/VillagerProfession;)V"))
	private void jaymoskingdoms$mostlyMen(VillagerEntityMCA villager, VillagerProfession job) {
		if (job == ProfessionsMCA.GUARD && villager.getGenetics().getGender() == Gender.FEMALE && !WomenAtArms.mayGuard(villager.getUUID())) {
			return;
		}
		if ((job == ProfessionsMCA.GUARD || job == ProfessionsMCA.ARCHER) && villager.getGenetics().getGender() == Gender.FEMALE
			&& com.jaymoskingdoms.NobleTyrants.menOnlyAt(villager)) {
			// (Andy's noble tyrant, q20) under his law no woman is drafted to arms at all
			return;
		}
		villager.setProfession(job);
	}
}
