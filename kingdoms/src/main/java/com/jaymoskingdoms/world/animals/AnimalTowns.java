package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Caravans;
import com.jaymoskingdoms.Couriers;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.DruidHandoff;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Festivals;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.Overheard;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Routines;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;

/** A town keeps its boast while the animals are here. A missed day gives a wandering herd time to return. */
public final class AnimalTowns {
	private static final AttachmentType<Map<String, String>> KIND = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_town"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));
	private static final AttachmentType<Map<String, Long>> SEEN = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_town_seen"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	private static final AttachmentType<String> SCHOOL = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_school"), b -> b.persistent(Codec.STRING).copyOnDeath());
	private static final AttachmentType<Long> VISIT = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_visit"), b -> {});
	private static final List<String> TRADES = List.of("giraffe", "elephant", "tiger", "rat", "butterfly", "lion");

	private AnimalTowns() {}

	/** Register the saved level data before any world is read. */
	public static void register() { AnimalYards.register(); WildCountry.register(); }

	public static String animal(Mob m) {
		var type = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
		return type.getNamespace().equals("naturalist") ? type.getPath() : "";
	}

	public static String kind(ServerLevel level, Faction f) {
		return level.getAttachedOrElse(KIND, Map.of()).getOrDefault(Integer.toString(f.id()), "");
	}

	static boolean specialist(ServerLevel level, ServerPlayer p, Mob pet) {
		if (!p.hasAttached(SCHOOL)) {
			Faction town = Factions.of(level.getServer(), p.getUUID());
			var bed = p.getRespawnConfig();
			if (town == null && bed != null && bed.respawnData().dimension() == level.dimension()) {
				town = Factions.around(level.getServer(), level, bed.respawnData().pos(), 80);
			}
			var at = town != null ? town.seat() : bed != null && bed.respawnData().dimension() == level.dimension()
				? bed.respawnData().pos() : p.blockPosition();
			String school = town == null ? "" : kind(level.getServer().overworld(), town);
			if (school.isEmpty()) {
				if (!level.isPositionEntityTicking(at) || town != null && level != level.getServer().overworld()) return false;
				school = localSchool(level, at);
			}
			p.setAttached(SCHOOL, school);
			var species = BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("naturalist", school));
			species.ifPresent(type -> p.sendSystemMessage(Component.translatable("trades.jaymoskingdoms.school", type.getDescription())));
		}
		return animal(pet).equals(p.getAttached(SCHOOL));
	}

	static String specialty(ServerLevel level, Faction f, Villager keeper) {
		if (keeper.hasAttached(SCHOOL)) return keeper.getAttached(SCHOOL);
		String craft = kind(level, f);
		if (craft.isEmpty()) {
			if (!level.isPositionEntityTicking(f.seat())) return "";
			craft = localSchool(level, f.seat());
		}
		keeper.setAttached(SCHOOL, craft);
		return craft;
	}

	private static String localSchool(ServerLevel level, net.minecraft.core.BlockPos at) {
		var home = level.getBiome(at);
		return home.is(net.minecraft.tags.BiomeTags.IS_JUNGLE) ? "tiger"
			: home.is(net.minecraft.world.level.biome.Biomes.SAVANNA) ? "ostrich"
			: home.is(net.minecraft.tags.BiomeTags.IS_FOREST) ? "hedgehog"
			: home.is(net.minecraft.tags.BiomeTags.IS_RIVER) ? "capybara"
			: home.is(net.minecraft.tags.BiomeTags.IS_BEACH) ? "crab" : (at.getX() & 1) == 0 ? "bird" : "rat";
	}

	public static boolean allowed(ServerLevel level, Faction f) {
		return Math.floorMod(level.getSeed() + f.id(), 3) == 0;
	}

	public static void round(ServerLevel level, Faction f, ServerPlayer visitor, boolean shore) {
		long now = level.getGameTime();
		long day = Festivals.day(level);
		String id = Integer.toString(f.id());
		String previous = kind(level, f);
		boolean candidate = allowed(level, f);
		List<Mob> local = level.getEntitiesOfClass(Mob.class, new AABB(f.seat()).inflate(72, 32, 72),
			a -> a.isAlive() && !a.isNoAi() && !Druids.standIn(a) && !animal(a).isEmpty()
				&& !a.hasAttached(BigCats.KEEPER) && !a.entityTags().contains(Caravans.TAG) && !a.entityTags().contains(Couriers.HORSE_TAG)
				&& (!(a instanceof TamableAnimal t) || !t.isTame() || t.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id()));
		Map<String, Mob> examples = new HashMap<>();
		for (Mob a : local) {
			examples.putIfAbsent(animal(a), a);
		}
		if (local.isEmpty() && previous.isEmpty() && !shore) {
			return;
		}
		AnimalMeet.show(level, f, local);
		Villager keeper = DruidHandoff.findOrPickDruid(level, f, null);
		WildCountry.visit(level, f, local, keeper);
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
		AnimalYards.establish(level, f, next);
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

	/** The destination buys a second trained animal from a loaded market. Keep its identity, deeds and trainer. */
	public static void export(ServerLevel level, Faction from, Faction to) {
		if (from.id() == to.id() || to.treasury() < 8 || !level.isPositionEntityTicking(from.seat())
			|| !level.isPositionEntityTicking(to.seat()) || Raids.raided(from.id()) || Raids.raided(to.id())) return;
		String trade = kind(level, from);
		if (!List.of("giraffe", "elephant", "rat").contains(trade)) return;
		List<TamableAnimal> stock = level.getEntitiesOfClass(TamableAnimal.class, new AABB(from.seat()).inflate(56),
			t -> t.isAlive() && !t.isBaby() && !t.isVehicle() && !t.isPassenger() && !t.isLeashed() && !t.hasCustomName()
				&& trade.equals(animal(t)) && t.getAttachedOrElse(Pets.VILLAGE_PET, -1) == from.id()
				&& t.getOwner() instanceof Villager trainer && AnimalBonds.druid(trainer));
		if (stock.size() < 2 || !level.getEntitiesOfClass(TamableAnimal.class, new AABB(to.seat()).inflate(56),
			t -> trade.equals(animal(t)) && t.getAttachedOrElse(Pets.VILLAGE_PET, -1) == to.id()).isEmpty()) return;
		Villager buyer = DruidHandoff.findOrPickDruid(level, to, null);
		if (buyer == null || Downed.isDowned(buyer)) return;
		TamableAnimal pet = stock.getLast();
		for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			var at = buyer.blockPosition().relative(side, 4);
			if (!level.isPositionEntityTicking(at) || !level.getBlockState(at.below()).isSolid()
				|| !level.getFluidState(at).isEmpty()) continue;
			var dest = net.minecraft.world.phys.Vec3.atBottomCenterOf(at);
			if (!level.noCollision(pet, pet.getBoundingBox().move(dest.subtract(pet.position())))) continue;
			NaturalistWork.follow(pet);
			pet.getNavigation().stop();
			pet.snapTo(dest.x, dest.y, dest.z, pet.getYRot(), 0);
			Pets.keep(level, to, buyer, pet);
			Factions.update(level.getServer(), from.id(), f -> f.withTreasury(f.treasury() + 8));
			Factions.update(level.getServer(), to.id(), f -> f.withTreasury(f.treasury() - 8));
			Overheard.gossip(level.getServer(), to.id(), List.of(Component.translatable("trades.jaymoskingdoms.import",
				pet.getType().getDescription(), from.name()), word("reply")));
			return;
		}
	}

	private static void tend(ServerLevel level, Faction f, Villager druid, List<Mob> local, Map<String, Mob> examples) {
		if (druid.isSleeping() || !Routines.idle(druid)) {
			return;
		}
		String trade = kind(level, f).isEmpty() ? specialty(level, f, druid) : kind(level, f);
		int students = 0;
		for (Mob a : local) {
			if (a instanceof TamableAnimal t && t.isOwnedBy(druid) && trade.equals(animal(a))) students++;
		}
		for (Mob a : local) {
			if (students >= 3 || !(a instanceof TamableAnimal t) || !trade.equals(animal(t)) || t.isTame() || t.isLeashed()
				|| t.isPassenger() || t.isVehicle() || t.isPersistenceRequired() || t.requiresCustomPersistence()
				|| t.hasCustomName() || t.getOwnerReference() != null || t.hasAttached(BigCats.KEEPER) || BigCats.kind(t) != null
				|| t.distanceToSqr(druid) > 24 * 24 || t.entityTags().contains("jaymoskingdoms_released")
				|| !List.of("rat", "bird", "elephant", "giraffe", "ostrich", "hedgehog", "capybara").contains(trade)) continue;
			if (Storage.take(level, f, t::isFood, 1).isEmpty()) break;
			Pets.keep(level, f, druid, t);
			if (t.isBaby()) AnimalBonds.raised(t, druid);
			AnimalMeet.trained(t);
			break;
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
