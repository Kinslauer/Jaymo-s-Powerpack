package com.jaymoskitchen.mixin;

import com.jaymoskitchen.corpse.CorpseCapture;
import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.corpse.Gibs;
import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymoskitchen.corpse.SpiderCrush;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mobs that leave corpses: their death loot is caught (see {@code EntityMixin}) instead of scattered, and when the
 * mob starts to die, it is swapped for its corpse (a ragdoll) instead of vanishing in a puff of smoke.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin implements CorpseCapture {
	@Shadow
	@Final
	protected EntityEquipment equipment;
	@Shadow
	protected float lastHurt;

	@Unique
	private @Nullable List<ItemStack> jaymoskitchen$loot;
	@Unique
	private boolean jaymoskitchen$capturing;
	/** While capturing: what the mob had on as it died (untouched copies), and the slots vanilla tried to drop. */
	@Unique
	private @Nullable Map<EquipmentSlot, ItemStack> jaymoskitchen$worn;
	@Unique
	private @Nullable List<EquipmentSlot> jaymoskitchen$keptOn;
	/** The slots whose gear was kept on for the body ({@link #jaymoskitchen$keptOn}), until the body takes its place. */
	@Unique
	private @Nullable List<EquipmentSlot> jaymoskitchen$keptForBody;

	@Override
	public boolean jaymoskitchen$isCapturing() {
		return jaymoskitchen$capturing;
	}

	@Override
	public void jaymoskitchen$capture(ItemStack stack) {
		// a piece of its own gear (vanilla's equipment drop, at its drop chance): it stays on the body instead, and comes
		// off by hand like the rest of its gear (CorpseEntity#takeGear), so it isn't in the loot as well
		if (jaymoskitchen$worn != null) {
			LivingEntity self = (LivingEntity) (Object) this;
			for (EquipmentSlot slot : jaymoskitchen$worn.keySet()) {
				if (self.getItemBySlot(slot) == stack) {
					if (jaymoskitchen$keptOn == null) {
						jaymoskitchen$keptOn = new ArrayList<>();
					}
					jaymoskitchen$keptOn.add(slot);
					return;
				}
			}
		}
		if (jaymoskitchen$loot == null) {
			jaymoskitchen$loot = new ArrayList<>();
		}
		jaymoskitchen$loot.add(stack.copy());
	}

	/**
	 * Andy: "the deer seems to drop venison as soon as it is killed". Cube Animals' animals throw their death loot with
	 * {@code drop}, which puts the item straight into the world (no {@code spawnAtLocation}, so {@code EntityMixin} never
	 * saw it): caught here for the body too.
	 */
	@Inject(
		method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
		at = @At("HEAD"),
		cancellable = true)
	private void jaymoskitchen$catchThrownLoot(ItemStack stack, boolean randomly, net.minecraft.util.Prediction prediction,
		org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.entity.item.ItemEntity> cir) {
		if (jaymoskitchen$capturing && !stack.isEmpty()) {
			jaymoskitchen$capture(stack);
			cir.setReturnValue(null);
		}
	}

	@Inject(method = "dropAllDeathLoot", at = @At("HEAD"))
	private void jaymoskitchen$startCapture(ServerLevel level, DamageSource source, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		// one dying where no body is left (the Other World, or unmade by a vaporizing blow) drops its loot and gear loose,
		// as the game has it: there's no body to carry them
		jaymoskitchen$capturing = Corpses.leavesCorpse(self) && !Corpses.inNoCorpseZone(self);
		jaymoskitchen$worn = null;
		jaymoskitchen$keptOn = null;
		jaymoskitchen$keptForBody = null;
		if (jaymoskitchen$capturing) {
			jaymoskitchen$worn = new EnumMap<>(EquipmentSlot.class);
			for (EquipmentSlot slot : EquipmentSlot.VALUES) {
				ItemStack stack = self.getItemBySlot(slot);
				if (!stack.isEmpty()) {
					jaymoskitchen$worn.put(slot, stack.copy());
				}
			}
		}
	}

	@Inject(method = "dropAllDeathLoot", at = @At("RETURN"))
	private void jaymoskitchen$stopCapture(ServerLevel level, DamageSource source, CallbackInfo ci) {
		jaymoskitchen$capturing = false;
		if (jaymoskitchen$worn != null && jaymoskitchen$keptOn != null) {
			// put back what vanilla took off to drop (and had already knocked about), as it was; straight into the
			// equipment, so there's no equip sound from a body
			for (EquipmentSlot slot : jaymoskitchen$keptOn) {
				equipment.set(slot, jaymoskitchen$worn.get(slot).copy());
			}
			jaymoskitchen$keptForBody = jaymoskitchen$keptOn;
		}
		jaymoskitchen$worn = null;
		jaymoskitchen$keptOn = null;
	}

	/** The pose a body dies in is remembered before it turns {@code DYING}: one dying flat starts its corpse lying (Corpses#deathBody). */
	@Inject(method = "die", at = @At("HEAD"))
	private void jaymoskitchen$poseAtDeath(DamageSource source, CallbackInfo ci) {
		Corpses.noteDying((LivingEntity) (Object) this);
	}

	/**
	 * (0.5.1) The body appears on the first tick of dying, not after the death animation: it falls and crumples as a
	 * ragdoll from the start, so the mob is swapped for it at once (no puff).
	 */
	@Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$leaveCorpse(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (com.jaymoskitchen.corpse.SnowMelt.melts(self)) {
			// (0.5.41) a snow golem melts away instead of tipping over and puffing (both sides count it down)
			com.jaymoskitchen.corpse.SnowMelt.tick(self);
			ci.cancel();
			return;
		}
		if (self.deathTime != 0) {
			return;
		}
		if (self instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cube) {
			// a slime bursts into goo as it dies (it splits as the game has it)
			com.jaymoskitchen.corpse.Goo.burst(cube);
		}
		if (self.entityTags().contains(Corpses.NO_CORPSE_TAG) || Corpses.inNoCorpseZone(self)) {
			// (marked by another mod: a body that leaves nothing behind, like a Darktide shade; (0.5.61) or dying where
			// no body is left, the Other World)
			jaymoskitchen$dropLoose(self);
			return;
		}
		if (self instanceof ServerPlayer player && !player.isSpectator()) {
			// a player's body stays where they fell, with their hotbar (they go on to respawn as usual)
			PlayerCorpses.spawn(player);
			return;
		}
		if (Corpses.leavesCorpse(self)) {
			List<ItemStack> loot = jaymoskitchen$loot == null ? List.of() : jaymoskitchen$loot;
			if (com.jaymoskitchen.corpse.CharredBones.vaporized(self)) {
				// vaporized (Jaymo's Powers): no corpse, what it had falls loose, and its charred skeleton is left
				jaymoskitchen$dropLoose(self);
				com.jaymoskitchen.corpse.CharredBones.fromDeath((ServerLevel) self.level(), self);
				// its trunk burned away: the unmaking plays out on the dying body, and the skeleton comes after
				if (self.entityTags().contains(com.jaymoskitchen.corpse.CharredBones.VAPOR)) {
					return;
				}
			} else if (Gibs.blownApart(self, lastHurt)) {
				// (0.5.21) killed by a blast (a creeper by any): blown apart, no body
				Gibs.blowApart(self, lastHurt, loot);
			} else if (SpiderCrush.crushed(self)) {
				// (0.5.18) a spider crushed flat leaves only legs, no body
				SpiderCrush.crush(self, loot);
			} else {
				Corpses.spawnCorpse(self, loot, lastHurt);
			}
			// (given out, with the body or loose)
			jaymoskitchen$loot = null;
			jaymoskitchen$keptForBody = null;
			self.remove(Entity.RemovalReason.KILLED);
			ci.cancel();
		}
	}

	/**
	 * Its death loot was caught for a body, but none is left after all (marked after its loot was dealt): what was caught,
	 * and the gear that was kept on for the body, drop loose where it died instead of vanishing with it.
	 */
	@Unique
	private void jaymoskitchen$dropLoose(LivingEntity self) {
		if (!(self.level() instanceof ServerLevel level)) {
			return;
		}
		List<ItemStack> loot = jaymoskitchen$loot;
		jaymoskitchen$loot = null;
		if (loot != null) {
			for (ItemStack stack : loot) {
				self.spawnAtLocation(level, stack);
			}
		}
		List<EquipmentSlot> kept = jaymoskitchen$keptForBody;
		jaymoskitchen$keptForBody = null;
		if (kept != null) {
			for (EquipmentSlot slot : kept) {
				ItemStack stack = self.getItemBySlot(slot);
				if (!stack.isEmpty()) {
					equipment.set(slot, ItemStack.EMPTY);
					self.spawnAtLocation(level, stack);
				}
			}
		}
	}

	/**
	 * A mob with a death of its own (the Graveyard's ghouls count down their own and vanish) never gets as far as the game's,
	 * so it left no body: those tagged {@link Corpses#OWN_DEATH} leave theirs before it starts.
	 */
	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "baseTick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/LivingEntity;tickDeath()V"))
	private void jaymoskitchen$ownDeath(LivingEntity self, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
		if (self.is(Corpses.GETS_UP) && self.level() instanceof ServerLevel && !self.isRemoved() && Corpses.downForGood(self, lastHurt)) {
			// (a mutant zombie blown apart, or headless) it would lie there and get up again: its last death is dealt now,
			// as its own code would deal it after its last life (the game's, loot caught for the body and other mods told),
			// and it's swapped for its body (or burst) as any other dying body is
			jaymoskitchen$lastDeath(self);
			self.deathTime = 0;
			CallbackInfo ci = new CallbackInfo("tickDeath", true);
			jaymoskitchen$leaveCorpse(ci);
			if (ci.isCancelled()) {
				return;
			}
		}
		if (self.is(Corpses.OWN_DEATH)) {
			CallbackInfo ci = new CallbackInfo("tickDeath", true);
			jaymoskitchen$leaveCorpse(ci);
			if (ci.isCancelled()) {
				return;
			}
		}
		original.call(self);
		if (jaymoskitchen$loot != null || jaymoskitchen$keptForBody != null) {
			// (a boss with a death of its own, which never came to the game's: no body, so what it had falls loose)
			jaymoskitchen$dropLoose(self);
		}
	}

	/** The game's own {@code LivingEntity.die}, past any override of it (a mutant zombie's keeps its spare lives). */
	@Unique
	private static java.lang.invoke.@Nullable MethodHandle jaymoskitchen$gameDie;

	/**
	 * Deals {@code self} the game's own death ({@code LivingEntity.die}: the killer's credit, the death loot, other mods'
	 * death hooks), skipping its own override, unless it has had it already.
	 */
	@Unique
	private static void jaymoskitchen$lastDeath(LivingEntity self) {
		DamageSource source = self.getLastDamageSource() != null ? self.getLastDamageSource() : self.damageSources().generic();
		try {
			if (jaymoskitchen$gameDie == null) {
				// (this code is LivingEntity's own once mixed in, so it may skip an override)
				jaymoskitchen$gameDie = java.lang.invoke.MethodHandles.lookup().findSpecial(LivingEntity.class, "die",
					java.lang.invoke.MethodType.methodType(void.class, DamageSource.class), LivingEntity.class);
			}
			jaymoskitchen$gameDie.invoke(self, source);
		} catch (Throwable e) {
			// the body is still left (or burst), only without its loot
		}
	}

	/** Down on the ground from a leg hit: whatever it was drawing (a bow, a crossbow, a trident) is let go. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$downed(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.level().isClientSide() && self.isUsingItem() && !(self instanceof net.minecraft.world.entity.player.Player)
			&& com.jaymoskitchen.archery.LegShots.isCrawling(self)) {
			self.stopUsingItem();
		}
	}
}
