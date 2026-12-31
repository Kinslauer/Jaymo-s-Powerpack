package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.AnimalTowns;
import com.jaymoskingdoms.world.animals.Pets;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;

/** Grove keepers and town druids cast in their local forms. No player skill is granted by this routine. */
final class DruidAnimals {
	private static final String PREFIX = "mob:naturalist:";

	static String battleForm(ServerLevel level, Villager v, String trade) {
		if (BeastForms.typeOf(PREFIX + "tiger") == null) return Druids.BEAR;
		if (v.isInWater()) return PREFIX + "hippo";
		if (List.of("crab", "tiger", "ostrich").contains(trade)) return PREFIX + trade;
		for (Mob a : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(24), a -> !Druids.standIn(a))) {
			String kind = AnimalTowns.animal(a);
			if (List.of("tiger", "rhino", "ostrich", "crab").contains(kind)) return PREFIX + kind;
		}
		return Druids.BEAR;
	}

	static void strike(ServerLevel level, Villager v, LivingEntity enemy, String form) {
		if (!form.startsWith(PREFIX) || !v.hasLineOfSight(enemy)) return;
		Vec3 dir = enemy.position().subtract(v.position()).normalize();
		double distance = v.distanceToSqr(enemy);
		switch (form.substring(PREFIX.length())) {
			case "tiger", "rhino", "ostrich" -> {
				boolean tiger = form.endsWith("tiger");
				if (distance > 6 && distance < 81 && v.onGround()) {
					v.push(dir.scale(tiger ? 0.95 : 0.75).add(0, tiger ? 0.35 : 0.12, 0));
				} else if (distance <= 6 && enemy.hurtServer(level, level.damageSources().mobAttack(v), tiger ? 9 : 6)) {
					enemy.push(dir.scale(tiger ? 0.3 : 1.1).add(0, 0.35, 0));
				}
			}
			case "hippo" -> {
				if (enemy.getVehicle() instanceof AbstractBoat boat && distance < 9 && v.isInWater()) {
					boat.ejectPassengers();
					boat.push(0, 0.5, 0);
				}
			}
			case "crab" -> {
				if (v.getMainHandItem().isEmpty()) {
					for (ItemEntity blade : level.getEntitiesOfClass(ItemEntity.class, v.getBoundingBox().inflate(2),
						e -> !e.hasPickUpDelay() && e.getOwner() == null && (e.getItem().is(net.minecraft.tags.ItemTags.SWORDS)
							|| e.getItem().is(net.minecraft.tags.ItemTags.AXES)))) {
						v.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, blade.getItem().split(1));
						if (blade.getItem().isEmpty()) blade.discard();
						v.setGuaranteedDrop(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
						break;
					}
				}
				if (distance < 6) enemy.hurtServer(level, level.damageSources().mobAttack(v), v.getMainHandItem().isEmpty() ? 2 : 6);
			}
		}
	}

	static String field(ServerLevel level, Villager v, Faction f) {
		if (BeastForms.typeOf(PREFIX + "butterfly") == null) return "";
		String trade = f == null ? "" : AnimalTowns.kind(level, f);
		if (trade.equals("elephant") || f == null && v.getRandom().nextInt(4) == 0) {
			for (ItemEntity pack : level.getEntitiesOfClass(ItemEntity.class, v.getBoundingBox().inflate(2),
				e -> !e.hasPickUpDelay() && e.getOwner() == null && e.getItem().getCount() >= 8
					&& (e.getItem().is(net.minecraft.tags.ItemTags.LOGS) || e.getItem().is(net.minecraft.world.item.Items.WHEAT)))) {
				int count = pack.getItem().getCount();
				var left = v.getInventory().addItem(pack.getItem().copy());
				if (left.getCount() == count) continue;
				if (left.isEmpty()) pack.discard();
				else pack.setItem(left);
				return PREFIX + "elephant";
			}
		}
		if (trade.equals("giraffe") || f == null) {
			Vec3 eye = v.getEyePosition().add(0, 3, 0);
			for (Mob foe : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(18),
				m -> GroveKeeper.foe(v, m) && !v.hasLineOfSight(m) && !Druids.standIn(m))) {
				var ray = new net.minecraft.world.level.ClipContext(eye, foe.getEyePosition(),
					net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, v);
				if (level.clip(ray).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
					foe.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 100));
					return PREFIX + "giraffe";
				}
			}
		}
		if (v.getRandom().nextInt(4) == 0) {
			var corpse = KitchenCompat.freeCorpseNear(level, v.position(), 28);
			if (corpse != null) {
				v.getLookControl().setLookAt(corpse, 45, 45);
				Speech.say(level, v, net.minecraft.network.chat.Component.translatable("meet.jaymoskingdoms.carrion",
					corpse.blockPosition().getX(), corpse.blockPosition().getY(), corpse.blockPosition().getZ()), Speech.WHITE, 20);
				return PREFIX + "vulture";
			}
		}
		for (BlockPos q : BlockPos.betweenClosed(v.blockPosition().offset(-2, -1, -2), v.blockPosition().offset(2, 1, 2))) {
			if (!level.isPositionEntityTicking(q) || !(level.getBlockState(q).getBlock() instanceof CropBlock crop)
				|| (f == null ? Factions.at(level.getServer(), level, q) != null : Locks.barredTo(level, q, f))) continue;
			var state = level.getBlockState(q);
			if (!crop.isMaxAge(state)) {
				crop.growCrops(level, q.immutable(), state);
				return PREFIX + "butterfly";
			}
			if (f != null && !"rat".equals(trade)) continue;
			var harvest = Block.getDrops(state, level, q, null);
			for (var seed : harvest) {
				if (seed.is(crop.asItem()) && level.setBlock(q, crop.getStateForAge(0), Block.UPDATE_ALL)) {
					seed.shrink(1);
					for (var stack : harvest) if (!stack.isEmpty()) Block.popResource(level, q, f == null ? v.getInventory().addItem(stack) : Storage.put(level, f, stack));
					return PREFIX + "rat";
				}
			}
		}
		return "";
	}

	static boolean town(ServerLevel level, Faction f, Villager v, boolean free) {
		String old = v.getAttachedOrElse(Druids.FORM, "");
		if (!old.isEmpty() && !old.startsWith(PREFIX) && !old.equals(Druids.BEAR)) return false;
		String form = "";
		if (free && !v.isSleeping() && !v.isTrading() && !McaCompat.busy(v) && !v.isPassenger() && !Groves.is(v) && BeastForms.typeOf(PREFIX + "tiger") != null) {
			for (Mob enemy : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(10), m -> GroveKeeper.foe(v, m)
				&& !Druids.standIn(m) && v.hasLineOfSight(m))) {
				form = battleForm(level, v, AnimalTowns.kind(level, f));
				for (var pet : level.getEntitiesOfClass(net.minecraft.world.entity.TamableAnimal.class, v.getBoundingBox().inflate(24),
					t -> t.isOwnedBy(v) && !t.isBaby() && !t.isOrderedToSit() && !t.isVehicle() && t.canAttack(enemy)
						&& t.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id() && t.getHealth() > t.getMaxHealth() * 0.5)) {
					pet.setTarget(enemy);
				}
				if (form.equals(Druids.BEAR)) {
					ShapeMoves.guard(level, v);
					if (v.distanceToSqr(enemy) < 6) enemy.hurtServer(level, level.damageSources().mobAttack(v), 5);
				} else strike(level, v, enemy, form);
				break;
			}
			if (form.isEmpty() && Routines.idle(v) && level.getGameTime() % 200 == 0) form = field(level, v, f);
		}
		if (!old.equals(form)) {
			v.setAttached(Druids.FORM, form);
			ShapeFx.vines(v, !form.isEmpty());
		}
		return !form.isEmpty();
	}
}
