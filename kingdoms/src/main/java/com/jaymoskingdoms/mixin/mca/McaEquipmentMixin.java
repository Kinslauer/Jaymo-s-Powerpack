package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.FrontierWear;
import com.jaymoskingdoms.Regalia;
import com.jaymoskingdoms.Rulers;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.brain.tasks.EquipmentTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.7.171) MCA's own armour routine puts on a villager the best armour from their inventory, or nothing, which took a
 * ruler's crown and robes off (Andy found a queen dressed as any villager). A ruler's regalia stays on.
 * <p>
 * (0.7.631) Andy: "only queens of rich kingdoms should ever wear the diamond armor w/ trim, the kings should wear netherite,
 * and any below can wear whatever else, just not those tiers." MCA's best archers wear diamond and its elite guards
 * netherite, and a villager puts on any diamond they're given: everyone the routine dresses (never a ruler) wears iron
 * in its place ({@link Regalia#lesser}).
 */
@Mixin(EquipmentTask.class)
abstract class McaEquipmentMixin {
	@Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;)Z", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$regalia(ServerLevel level, VillagerEntityMCA villager, CallbackInfoReturnable<Boolean> cir) {
		// (nor does a downed villager dress or arm: they lie where they fell, and a hand a player emptied stays empty)
		// (nor one with the camp's horn up: an archer's hand without a bow in it is armed again at once)
		if (Rulers.is(villager) || Downed.isDowned(villager) || com.jaymoskingdoms.CampAlarm.blowing(villager)) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * (Andy, 2026-12-19, picks g1-g5) Whether a guard wears his gear is ours to say, not only MCA's working hours: on duty
	 * day or night, off duty only once he's home, the heavy pieces off when he lies down ({@link com.jaymoskingdoms.GuardDuty}).
	 */
	@Redirect(method = {"checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;)Z",
		"start(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;J)V"},
		at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
	private boolean jaymoskingdoms$onDuty(java.util.function.Predicate<Object> condition, Object villager) {
		boolean mca = condition.test(villager);
		// (one whose watch ends in the middle of a bout on Powers' strokes keeps their gear on, and weapon in hand, till it's over)
		if (villager instanceof VillagerEntityMCA dressed && com.jaymoskingdoms.BetterCombatBridge.fencing(dressed)
			&& dressed.getBrain().hasMemoryValue(net.conczin.mca.entity.ai.MemoryModuleTypeMCA.WEARS_ARMOR)) {
			return true;
		}
		return villager instanceof VillagerEntityMCA v ? com.jaymoskingdoms.GuardDuty.wears(v, mca) : mca;
	}

	@Redirect(method = "equipBestArmor", at = @At(value = "INVOKE", target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymoskingdoms$belowTheCrown(VillagerEntityMCA villager, EquipmentSlot slot, ItemStack stack) {
		// (and the future's people keep their helmets, carriers and masks on: FutureWear)
		if (com.jaymoskingdoms.FutureWear.keeps(villager, slot)) {
			return;
		}
		// (and a guard's issue is their settlement's: Templar plate, the settler's gear, a gunner's harness)
		// (and a realm's knight puts on its plate and harness)
		// (and a realm's militia wear its levy leather: Ranks)
		// (but a settlement's guard wears the kit it paid for, by rank and land: GuardKit)
		ItemStack lesser = Regalia.lesser(stack, slot);
		ItemStack issued = com.jaymoskingdoms.GuardKit.handles(villager) ? com.jaymoskingdoms.GuardKit.issue(villager, slot, lesser)
			: com.jaymoskingdoms.HeraldryWear.issue(villager, slot, com.jaymoskingdoms.Ranks.issue(villager, slot, FrontierWear.issue(villager, slot, lesser)));
		// (but a recruit wears only what is in their pack: Ranks)
		issued = com.jaymoskingdoms.Ranks.owned(villager, issued);
		// (and a camp's raider or pirate only what their camp gave them, never MCA's guard iron: Ranks)
		issued = com.jaymoskingdoms.Ranks.campOwned(villager, issued);
		// a helm or breastplate their sea-shaped body can't take isn't put on, or it's shed and a new one issued every round
		if (com.jaymoskingdoms.SeaBodies.fits(villager, slot, issued)) {
			villager.setItemSlot(slot, issued);
		}
	}

	/** A caravan guard's musketoon stays in his hands when MCA would arm him with a sword or a bow. */
	@Redirect(method = {"equipBestWeapon", "equipBestRanged"}, at = @At(value = "INVOKE", target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymoskingdoms$gunStays(VillagerEntityMCA villager, EquipmentSlot slot, ItemStack stack) {
		// (and a ranked recruit's issue, a soldier's shield or standard: Ranks)
		// (and the pack's blade or bow it took in hand for this fight: WeaponSense)
		// (and a dodger's hands while it has gear on its back: never a second shield, DualBlades)
		if (!FrontierWear.keeps(villager, slot, villager.isGuard()) && !com.jaymoskingdoms.Ranks.keeps(villager, slot, stack)
			&& !com.jaymoskingdoms.fight.tactics.WeaponSense.keeps(villager, slot) && !com.jaymoskingdoms.fight.tactics.DualBlades.keeps(villager, slot, stack)
			// (and a flogger's whip, while the flogging lasts: CourtWhips)
			&& !com.jaymoskingdoms.CourtWhips.keeps(villager, slot)) {
			// (a recruit is armed only from their pack: Ranks; a settlement's guard with the blade it paid for: GuardKit)
			// (and one a player disarmed only from their pack too: Downed)
			// (and what it held is put by, not lost, and a put-by blade of the same kind comes back to hand: Holsters)
			villager.setItemSlot(slot, com.jaymoskingdoms.Holsters.change(villager, slot,
				Downed.owned(villager, slot, com.jaymoskingdoms.Ranks.owned(villager, com.jaymoskingdoms.GuardKit.weapon(villager, slot, stack)))));
		}
	}

	/**
	 * Nor is it put away with a guard's off-duty hands, and what a carter, a fence or a wizard was dressed in isn't taken off
	 * them. A weapon or shield the off-duty hands give up is put by on the body ({@link com.jaymoskingdoms.Holsters}).
	 */
	@Redirect(method = "start(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;J)V", at = @At(value = "INVOKE", target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setItemSlot(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymoskingdoms$issueStays(VillagerEntityMCA villager, EquipmentSlot slot, ItemStack stack) {
		// (nor is a new shield handed to one with a shield on its back: DualBlades)
		// (nor the future's people's gear taken off: FutureWear)
		if (!FrontierWear.keeps(villager, slot, villager.isGuard()) && !com.jaymoskingdoms.FutureWear.keeps(villager, slot)
			&& !com.jaymoskingdoms.Ranks.keeps(villager, slot, stack)
			&& !com.jaymoskingdoms.fight.tactics.DualBlades.keeps(villager, slot, stack) && !com.jaymoskingdoms.Parasols.keepsHand(villager, slot, stack)
			&& !com.jaymoskingdoms.CourtWhips.keeps(villager, slot)) {
			// (a weapon or shield its hands give up off duty is put by on its body, not lost: Holsters)
			villager.setItemSlot(slot, com.jaymoskingdoms.Holsters.change(villager, slot, Downed.owned(villager, slot, com.jaymoskingdoms.Ranks.owned(villager, stack))));
		}
	}

	@Redirect(method = "start(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;J)V", at = @At(value = "INVOKE", target = "Lnet/conczin/mca/entity/VillagerEntityMCA;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V"))
	private void jaymoskingdoms$handStays(VillagerEntityMCA villager, InteractionHand hand, ItemStack stack) {
		EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		if (!FrontierWear.keeps(villager, slot, villager.isGuard()) && !com.jaymoskingdoms.Ranks.keeps(villager, slot, stack)
			&& !com.jaymoskingdoms.fight.tactics.DualBlades.keeps(villager, slot, stack) && !com.jaymoskingdoms.Parasols.keepsHand(villager, slot, stack)
			&& !com.jaymoskingdoms.CourtWhips.keeps(villager, slot)) {
			// (off duty, the hands empty: what they held is put by on the body, not lost: Holsters)
			villager.setItemInHand(hand, com.jaymoskingdoms.Holsters.change(villager, slot, stack));
		}
	}
}
