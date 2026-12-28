package com.jaymoskingdoms;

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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;

/** A town keeps its boast while the animals are here. A missed day gives a wandering herd time to return. */
final class AnimalTowns {
	private static final AttachmentType<Map<String, String>> KIND = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_town"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));
	private static final AttachmentType<Map<String, Long>> SEEN = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_town_seen"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	private static final AttachmentType<Long> VISIT = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_visit"), b -> {});
	private static final List<String> TRADES = List.of("giraffe", "elephant", "tiger", "rat", "butterfly", "lion");

	private AnimalTowns() {}

	/** Register the saved level data before any world is read. */
	static void register() {}

	private static String animal(Mob m) {
		var type = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
		return type.getNamespace().equals("naturalist") ? type.getPath() : "";
	}

	static String kind(ServerLevel level, Faction f) {
		return level.getAttachedOrElse(KIND, Map.of()).getOrDefault(Integer.toString(f.id()), "");
	}

	static boolean allowed(ServerLevel level, Faction f) {
		return Math.floorMod(level.getSeed() + f.id(), 3) == 0;
	}

	static void round(ServerLevel level, Faction f, ServerPlayer visitor, boolean shore) {
		long now = level.getGameTime();
		long day = Festivals.day(level);
		String id = Integer.toString(f.id());
		String previous = kind(level, f);
		boolean candidate = allowed(level, f);
		List<Mob> local = level.getEntitiesOfClass(Mob.class, new AABB(f.seat()).inflate(72, 32, 72),
			a -> a.isAlive() && !a.isNoAi() && !Druids.standIn(a) && !animal(a).isEmpty()
				&& !a.entityTags().contains(Caravans.TAG) && !a.entityTags().contains(Couriers.HORSE_TAG)
				&& (!(a instanceof TamableAnimal t) || !t.isTame() || t.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id()));
		Map<String, Mob> examples = new HashMap<>();
		for (Mob a : local) {
			examples.putIfAbsent(animal(a), a);
		}
		if (local.isEmpty() && previous.isEmpty() && !shore) {
			return;
		}
		Villager keeper = DruidHandoff.findOrPickDruid(level, f, null);
		if (keeper != null && !Downed.isDowned(keeper) && !Frights.afraid(keeper.getUUID()) && !Raids.raided(f.id())) {
			tend(level, f, keeper, local, examples);
		}
		if (visitor.getAttachedOrElse(VISIT, 0L) <= now) {
			for (String danger : List.of("hippo", "rhino", "tiger", "lion", "vulture", "bear")) {
				Mob a = examples.get(danger);
				if (a != null && !(a instanceof TamableAnimal t && t.isTame())) {
					Overheard.townTalk(visitor, f.id(), List.of(word("wild." + danger)), false);
					visitor.setAttached(VISIT, now + 6000);
					break;
				}
			}
		}
		if (!candidate) {
			return;
		}
		var dates = new HashMap<>(level.getAttachedOrElse(SEEN, Map.of()));
		long last = dates.getOrDefault(id, Long.MIN_VALUE);
		String next = shore ? "crab" : examples.containsKey(previous) ? previous : "";
		if (next.isEmpty() && !previous.isEmpty() && last >= day - 1) {
			return;
		}
		if (next.isEmpty()) {
			for (String key : TRADES) {
				if (examples.containsKey(key)) {
					next = key;
					break;
				}
			}
		}
		if (next.isEmpty() && previous.isEmpty()) {
			return;
		}
		if (last != day || !next.equals(previous)) {
			var kinds = new HashMap<>(level.getAttachedOrElse(KIND, Map.of()));
			if (next.isEmpty()) {
				kinds.remove(id);
				dates.remove(id);
				Overheard.gossip(level.getServer(), f.id(), List.of(word("gone"), word("less")));
			} else {
				kinds.put(id, next);
				dates.put(id, day);
				Overheard.gossip(level.getServer(), f.id(), List.of(word("pride." + next), word("reply")));
				Overheard.townTalk(visitor, f.id(), List.of(word("pride." + next)), false);
			}
			level.setAttached(KIND, Map.copyOf(kinds));
			level.setAttached(SEEN, Map.copyOf(dates));
		}
	}

	private static void tend(ServerLevel level, Faction f, Villager druid, List<Mob> local, Map<String, Mob> examples) {
		if (druid.isSleeping() || !Routines.idle(druid)) {
			return;
		}
		Mob ant = examples.get("ant");
		if (ant != null && druid.distanceToSqr(ant) < 24 * 24) {
			for (BlockPos at : BlockPos.betweenClosed(ant.blockPosition().offset(-2, -1, -2), ant.blockPosition().offset(2, 1, 2))) {
				if (!level.isPositionEntityTicking(at)) {
					continue;
				}
				var hill = level.getBlockEntity(at);
				if (hill != null
					&& BuiltInRegistries.BLOCK.getKey(hill.getBlockState().getBlock()).toString().equals("naturalist:ant_hill")
					&& !Locks.barredTo(level, at, f)) {
					NaturalistWork.gather(level, f, hill);
					break;
				}
			}
		}
		Mob butterfly = examples.get("butterfly");
		if (butterfly != null) {
			for (BlockPos at : BlockPos.betweenClosed(butterfly.blockPosition().offset(-2, -3, -2), butterfly.blockPosition().offset(2, 0, 2))) {
				if (level.isPositionEntityTicking(at) && level.getBlockState(at).getBlock() instanceof CropBlock crop
					&& !crop.isMaxAge(level.getBlockState(at)) && !Locks.barredTo(level, at, f)) {
					crop.growCrops(level, at.immutable(), level.getBlockState(at));
					BehaviorUtils.setWalkAndLookTargetMemories(druid, at.immutable(), 0.6F, 2);
					break;
				}
			}
		}
		for (Mob a : local) {
			if (!(a instanceof TamableAnimal cub) || !cub.isBaby() || cub.isTame() || cub.isLeashed() || cub.hasCustomName()
				|| cub.isPassenger() || cub.getOwnerReference() != null || cub.hasAttached(BigCats.KEEPER)
				|| cub.getAttachedOrElse(BigCats.MEALS, 0) > 0 || !cub.getAttachedOrElse(BigCats.ORPHAN, false)
				|| BigCats.kind(cub) == null || druid.distanceToSqr(a) > 16 * 16) {
				continue;
			}
			if (Storage.take(level, f, cub::isFood, 1).isEmpty()) {
				break;
			}
			cub.removeAttached(BigCats.ORPHAN);
			AnimalBonds.raised(cub, druid);
			Pets.keep(level, f, druid, cub);
			cub.setTarget(null);
			break;
		}
	}

	private static Component word(String key) {
		return Component.translatable("townanimals.jaymoskingdoms." + key);
	}
}
