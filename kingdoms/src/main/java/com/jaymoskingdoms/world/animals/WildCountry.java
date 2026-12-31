package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Caravans;
import com.jaymoskingdoms.Couriers;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Festivals;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Storage;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** A kill costs one day of recovery in this quarter kilometre. Only normal wild spawns consult it. */
public final class WildCountry {
	private static final AttachmentType<Map<String, Long>> PRESSURE = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_pressure"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	private static final AttachmentType<BlockPos> PRIDE = AttachmentRegistry.create(
		JaymosKingdoms.id("pride_ground"), b -> b.persistent(BlockPos.CODEC));
	private static final AttachmentType<Long> RITE = AttachmentRegistry.create(
		JaymosKingdoms.id("rhino_rite"), b -> b.persistent(Codec.LONG));

	static void register() {}

	private static String key(String kind, BlockPos pos) {
		return kind + "/" + (pos.getX() >> 8) + "/" + (pos.getZ() >> 8);
	}

	public static boolean canReturn(ServerLevel level, EntityType<?> type, BlockPos pos) {
		var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		if (!id.getNamespace().equals("naturalist")) return true;
		long days = level.getAttachedOrElse(PRESSURE, Map.of()).getOrDefault(key(id.getPath(), pos), 0L) - Festivals.day(level);
		int blocked = AnimalRules.blockedRolls(days);
		return blocked == 0 || level.getRandom().nextInt(8) >= blocked;
	}

	public static void change(ServerLevel level, Mob animal, int delta) {
		String kind = AnimalTowns.animal(animal);
		if (kind.isEmpty() || Druids.standIn(animal) || animal.entityTags().contains(Caravans.TAG)
			|| animal.entityTags().contains(Couriers.HORSE_TAG) || animal.hasAttached(BigCats.KEEPER)
			|| delta > 0 && animal instanceof TamableAnimal pet && pet.isTame()) return;
		String key = key(kind, animal.blockPosition());
		var map = new HashMap<>(level.getAttachedOrElse(PRESSURE, Map.of()));
		long day = Festivals.day(level);
		AnimalRules.pressure(map, key, day, delta);
		level.setAttached(PRESSURE, Map.copyOf(map));
	}

	private static Component line(String key, Object... values) {
		return Component.translatable("trades.jaymoskingdoms." + key, values);
	}

	static void visit(ServerLevel level, Faction f, List<Mob> animals, Villager keeper) {
		if (Raids.raided(f.id()) || animals.isEmpty()) return;
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(60),
			v -> v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && !v.isPassenger());
		Villager adult = folk.stream().filter(v -> !v.isBaby() && Routines.idle(v)).findFirst().orElse(null);
		boolean called = false;
		int handled = 0;
		for (Mob animal : animals) {
			if (animal instanceof TamableAnimal a && a.isTame() || animal.isBaby() || animal.hasAttached(BigCats.KEEPER)
				|| animal.isLeashed() || animal.isVehicle() || animal.isPassenger()) continue;
			String kind = AnimalTowns.animal(animal);
			if (!List.of("hippo", "vulture", "lion", "tiger", "rhino", "bear").contains(kind)) continue;
			if (++handled > 12) break;
			if (kind.equals("vulture")) {
				var corpse = KitchenCompat.freeCorpseNear(level, animal.position(), 24);
				if (corpse != null && adult != null && adult.distanceToSqr(corpse) < 40 * 40) {
					BehaviorUtils.setWalkAndLookTargetMemories(adult, corpse.blockPosition(), 0.65F, 4);
					Speech.say(level, adult, line("search"), Speech.WHITE, 22);
				}
				continue;
			}
			if (!called && adult != null) {
				for (Villager child : folk) {
					if (child.isBaby() && child.distanceToSqr(animal) < 24 * 24) {
						BlockPos safe = child.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME)
							.map(home -> home.pos()).orElse(f.seat());
						if (level.isPositionEntityTicking(safe) && safe.distSqr(animal.blockPosition()) > child.distanceToSqr(animal)) {
							BehaviorUtils.setWalkAndLookTargetMemories(child, safe, 0.95F, 1);
							if (!called) {
								var parents = McaCompat.parents(child);
								Villager caller = folk.stream().filter(v -> parents.contains(v.getUUID())).findFirst().orElse(adult);
								Speech.say(level, caller, line("home", child.getName()), Speech.WHITE, 30);
							}
							called = true;
						}
					}
				}
			}
			switch (kind) {
				case "lion" -> {
					if (!animal.hasAttached(PRIDE)) {
						BlockPos den = AnimalYards.site(level, f, "lion");
						if (den == null) den = animals.stream().filter(m -> m.hasAttached(PRIDE) && m.distanceToSqr(animal) < 900)
							.map(m -> m.getAttached(PRIDE)).findFirst().orElse(animal.blockPosition());
						animal.setAttached(PRIDE, den);
					}
					BlockPos den = animal.getAttached(PRIDE);
					if (den.distSqr(animal.blockPosition()) > 32 * 32 && level.isPositionEntityTicking(den)) {
						animal.setTarget(null);
						animal.getNavigation().moveTo(den.getX(), den.getY(), den.getZ(), 1);
					} else if (animal.getTarget() == null) {
						for (Mob m : animals) {
							if (AnimalTowns.animal(m).equals("tiger") && m instanceof TamableAnimal t && !t.isTame()
								&& !t.hasAttached(BigCats.KEEPER) && !m.isBaby() && m.distanceToSqr(animal) < 100 && animal.canAttack(m)) {
								animal.setTarget(m);
								break;
							}
						}
					}
				}
				case "tiger" -> {
					if (keeper != null && keeper.distanceToSqr(animal) < 18 * 18 && animal.getTarget() == null
						&& !Storage.take(level, f, Items.CHICKEN, 1).isEmpty()) {
						animal.heal(2);
						BlockPos shelter = AnimalYards.site(level, f, "tiger");
						if (shelter != null && level.isPositionEntityTicking(shelter))
							animal.getNavigation().moveTo(shelter.getX(), shelter.getY(), shelter.getZ(), 1);
					}
				}
				case "hippo" -> {
					if (!animal.isInWater()) break;
					for (AbstractBoat boat : level.getEntitiesOfClass(AbstractBoat.class, animal.getBoundingBox().inflate(5), b -> b.isVehicle())) {
						if (boat.getFirstPassenger() instanceof Villager ferryman) {
							Speech.say(level, ferryman, line("ferry"), Speech.WHITE, 24);
							boat.push(boat.position().subtract(animal.position()).normalize().scale(0.45));
						} else if (animal.getBoundingBox().intersects(boat.getBoundingBox())) {
							boat.ejectPassengers();
							boat.push(0, 0.45, 0);
						}
					}
				}
				case "rhino" -> {
					if (keeper == null || !level.getBiome(f.seat()).is(net.minecraft.tags.BiomeTags.IS_JUNGLE)
						|| keeper.getAttachedOrElse(RITE, -1L) == Festivals.day(level)) break;
					for (Villager hunter : folk) {
						if (Downed.isGuard(hunter) && hunter.distanceToSqr(animal) < 20 * 20 && hunter.hasLineOfSight(animal)
							&& !Storage.take(level, f, Items.DYE.pick(net.minecraft.world.item.DyeColor.RED), 1).isEmpty()) {
							keeper.setAttached(RITE, Festivals.day(level));
							Speech.say(level, keeper, line("rite"), Speech.WHITE, 22);
							BehaviorUtils.setWalkAndLookTargetMemories(hunter, animal.blockPosition(), 0.7F, 4);
							hunter.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 600));
							if (hunter.distanceToSqr(animal) < 16) animal.hurtServer(level, level.damageSources().mobAttack(hunter), 4);
							break;
						}
					}
				}
				case "bear" -> {
					if (adult == null || adult.distanceToSqr(animal) > 24 * 24) break;
					for (BlockPos pos : BlockPos.betweenClosed(animal.blockPosition().offset(-4, -2, -4), animal.blockPosition().offset(4, 2, 4))) {
						if (!level.isPositionEntityTicking(pos) || !level.getBlockState(pos).is(Blocks.BEEHIVE)
							&& !level.getBlockState(pos).is(Blocks.BEE_NEST)) continue;
						Speech.say(level, adult, line("honey"), Speech.WHITE, 24);
						var away = animal.position().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos)).normalize().scale(12).add(animal.position());
						if (level.isPositionEntityTicking(BlockPos.containing(away))) animal.getNavigation().moveTo(away.x, away.y, away.z, 1.2);
						break;
					}
				}
			}
		}
	}
}
