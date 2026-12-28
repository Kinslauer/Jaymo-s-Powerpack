package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/** A meet borrows a local rider and their own mount. No spare racers are spawned or kept loaded. */
public final class AnimalMeet {
	private static final AttachmentType<Map<String, List<String>>> BOOK = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_race_book"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())));
	private static final AttachmentType<Integer> LESSONS = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_lessons"), b -> b.persistent(Codec.INT));
	private static final AttachmentType<Long> LAST = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_lesson_day"), b -> b.persistent(Codec.LONG));
	private static final AttachmentType<Long> SHOW = AttachmentRegistry.create(
		JaymosKingdoms.id("bird_show_day"), b -> b.persistent(Codec.LONG));
	private record Ride(Vec3 goal, long until, UUID challenger) {}
	private static final AttachmentType<Ride> RIDE = AttachmentRegistry.create(JaymosKingdoms.id("local_ride"), b -> {});
	private static final AttachmentType<UUID> RIVAL = AttachmentRegistry.create(JaymosKingdoms.id("race_opponent"), b -> {});
	private static final AttachmentType<Component> FIRST = AttachmentRegistry.create(JaymosKingdoms.id("race_first"), b -> {});

	private AnimalMeet() {}

	static boolean lesson(ServerLevel level, ServerPlayer p, Mob animal) {
		if (!kind(animal).startsWith("naturalist:") || animal.getAttachedOrElse(LAST, -1L) == Festivals.day(level)
			|| animal.getAttachedOrElse(LESSONS, 0) >= 3) {
			return false;
		}
		animal.setAttached(LAST, Festivals.day(level));
		animal.setAttached(LESSONS, animal.getAttachedOrElse(LESSONS, 0) + 1);
		p.sendOverlayMessage(word("lesson"));
		return true;
	}

	static void register() {
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((user, world, hand, target, hit) -> {
			if (!(user instanceof ServerPlayer p) || !(world instanceof ServerLevel level) || !p.isShiftKeyDown()
				|| hand != net.minecraft.world.InteractionHand.MAIN_HAND || p.isSpectator()
				|| !p.getMainHandItem().is(net.minecraft.world.item.Items.PAPER)
				|| !(target instanceof Worker clerk) || clerk.role() != Folk.STABLEHAND) {
				return net.minecraft.world.InteractionResult.PASS;
			}
			var book = level.getAttachedOrElse(BOOK, Map.of());
			boolean any = false;
			for (var row : book.entrySet()) {
				if (row.getKey().startsWith(clerk.factionId() + "/") && !row.getValue().isEmpty()) {
					String[] parts = row.getKey().split("/");
					int course = Integer.parseInt(parts[2]);
					p.sendSystemMessage(Component.translatable("meet.jaymoskingdoms.book", parts[1].substring(11),
						Races.DISTANCE[course], String.join(", ", row.getValue())));
					any = true;
				}
			}
			if (!any) {
				p.sendOverlayMessage(word("empty"));
			}
			return net.minecraft.world.InteractionResult.SUCCESS;
		});
	}

	private static String kind(Mob animal) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).toString();
	}

	static void tend(ServerLevel level, Faction f, Villager owner, TamableAnimal pet) {
		if (pet.isBaby() || owner.isSleeping() || Downed.isDowned(owner) || Frights.afraid(owner.getUUID())) {
			if (pet.getVehicle() == owner) {
				pet.stopRiding();
			}
			return;
		}
		if (pet.getHealth() < pet.getMaxHealth() && owner.distanceToSqr(pet) < 16 && level.getRandom().nextInt(6) == 0
			&& !Storage.take(level, f, pet::isFood, 1).isEmpty()) {
			pet.heal(2);
			Speech.say(level, owner, word("feed"), Speech.WHITE, 12);
		}
		if (NaturalistWork.rat(pet) && level.getRandom().nextInt(15) == 0) {
			NaturalistWork.farm(level, f, pet);
		}
		String id = kind(pet);
		if (id.equals("naturalist:tiger") && !pet.isBaby() && AnimalBonds.druid(owner) && f.leader().isPresent()
			&& level.getEntity(f.leader().get()) instanceof Villager ruler && ruler.isAlive() && !Downed.isDowned(ruler)) {
			pet.setOwner(ruler);
		}
		if (id.equals("naturalist:bird")) {
			if (pet.getVehicle() == owner && owner.isInWater()) {
				pet.stopRiding();
			}
			if (!pet.isPassenger() && !owner.isVehicle() && owner.distanceToSqr(pet) < 4 && !owner.isInWater()) {
				pet.startRiding(owner);
			}
			if (Festivals.keeping(level, f) && pet.getVehicle() == owner && owner.getAttachedOrElse(SHOW, -1L) != Festivals.day(level)) {
				owner.setAttached(SHOW, Festivals.day(level));
				Speech.say(level, owner, word("bird"), Speech.WHITE, 24);
				Overheard.gossip(level.getServer(), f.id(), List.of(word("song"), word("whistle")));
			}
		}
		if ((id.equals("naturalist:giraffe") || id.equals("naturalist:ostrich")) && !owner.isPassenger() && !pet.isVehicle()
			&& owner.distanceToSqr(pet) < 16 && !Raids.raided(f.id()) && Routines.idle(owner)
			&& f.seat().distSqr(owner.blockPosition()) > 144 && level.getRandom().nextInt(15) == 0) {
			ride(level, owner, pet, Vec3.atCenterOf(f.seat()), 400, null);
		}
	}

	private static boolean ride(ServerLevel level, Villager v, TamableAnimal a, Vec3 to, long ticks, UUID challenger) {
		if (a.isOrderedToSit() || a.isLeashed() || a.isBaby() || v.isSleeping() || v.isPassenger() || Downed.isDowned(v)
			|| Frights.afraid(v.getUUID()) || !v.startRiding(a)) {
			return false;
		}
		a.setAttached(RIDE, new Ride(to, level.getGameTime() + ticks, challenger));
		return true;
	}

	/** Naturalist reads the controlling passenger's inputs in travel. Steer along short paths in loaded terrain. */
	public static void steer(TamableAnimal a) {
		if (!(a.level() instanceof ServerLevel level) || !(a.getControllingPassenger() instanceof Mob rider)) {
			return;
		}
		if (a.entityTags().contains(Couriers.HORSE_TAG) || a.entityTags().contains(Caravans.TAG)) {
			guide(a, rider);
			return;
		}
		if (!(rider instanceof Villager v) || !Pets.villagePet(a)) {
			return;
		}
		Ride ride = a.getAttached(RIDE);
		Vec3 delta = ride == null ? Vec3.ZERO : ride.goal.subtract(a.position());
		boolean arrived = delta.horizontalDistanceSqr() <= Races.FINISH_REACH * Races.FINISH_REACH;
		ServerPlayer challenger = ride == null || ride.challenger == null ? null : level.getServer().getPlayerList().getPlayer(ride.challenger);
		if (ride == null || arrived || level.getGameTime() >= ride.until || Frights.afraid(v.getUUID()) || Downed.isDowned(v)
			|| ride.challenger != null && (challenger == null || !a.getUUID().equals(challenger.getAttached(RIVAL)) || !Races.racing(challenger))) {
			if (arrived && ride != null && challenger != null && Races.racing(challenger) && a.getUUID().equals(challenger.getAttached(RIVAL))) {
				challenger.setAttached(FIRST, v.getName());
				Speech.say(level, v, word("beat"), Speech.WHITE, 24);
			}
			a.removeAttached(RIDE);
			v.zza = v.xxa = 0;
			v.stopRiding();
			a.getNavigation().stop();
			return;
		}
		if (level.getGameTime() % 20 == 0) {
			Vec3 step = delta.lengthSqr() > 400 ? a.position().add(delta.normalize().scale(20)) : ride.goal;
			if (level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(step))) {
				a.getNavigation().moveTo(step.x, step.y, step.z, 1.0);
			}
		}
		guide(a, v);
	}

	private static void guide(TamableAnimal a, Mob v) {
		var path = a.getNavigation().getPath();
		v.xxa = 0;
		v.zza = 0;
		if (path != null && !path.isDone()) {
			Vec3 next = path.getNextEntityPos(a).subtract(a.position());
			v.setYRot((float)Math.toDegrees(Math.atan2(-next.x, next.z)));
			v.zza = 1;
			if (next.y > 0.5 && a.onGround()) {
				a.getJumpControl().jump();
			}
		}
	}

	static void start(ServerLevel level, Faction f, Mob animal, ServerPlayer player, Vec3 finish) {
		player.removeAttached(RIVAL);
		player.removeAttached(FIRST);
		if (!kind(animal).startsWith("naturalist:")) {
			return;
		}
		var box = player.getBoundingBox().inflate(20);
		for (Villager trainer : level.getEntitiesOfClass(Villager.class, box,
			v -> AnimalBonds.druid(v) && Routines.idle(v) && !AnimalBonds.remembers(level, v, player))) {
			int lessons = animal.getAttachedOrElse(LESSONS, 0);
			if (lessons > 0) {
				animal.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 200 + 100 * lessons, 0));
				Speech.say(level, trainer, word("coach"), Speech.WHITE, 16);
			}
			break;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && Routines.idle(v) && !v.isPassenger()).stream().limit(6).toList()) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, player.blockPosition(), 0.6F, 4);
			McaCompat.cheer(v, 8);
		}
		for (TamableAnimal mount : level.getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(7),
			a -> a.getType() == animal.getType() && a.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id() && !a.isVehicle())) {
			if (mount.getOwner() instanceof Villager rider && rider.distanceToSqr(mount) < 16
				&& ride(level, rider, mount, finish, 2400, player.getUUID())) {
				player.setAttached(RIVAL, mount.getUUID());
				Speech.say(level, rider, word("line"), Speech.WHITE, 24);
				break;
			}
		}
	}

	static void result(ServerLevel level, int town, ServerPlayer player, Mob mount, int course, long ticks) {
		Faction f = Factions.get(level.getServer(), town);
		if (f == null || !kind(mount).startsWith("naturalist:")) {
			return;
		}
		Component rival = player.getAttached(FIRST);
		Component winner = rival == null ? player.getName() : rival;
		var book = new HashMap<>(level.getAttachedOrElse(BOOK, Map.of()));
		String key = town + "/" + kind(mount) + "/" + course;
		var entries = new java.util.ArrayList<>(book.getOrDefault(key, List.of()));
		entries.add(winner.getString() + " / " + Festivals.day(level) + (rival == null ? " / " + Races.time(ticks) : ""));
		if (entries.size() > 32) {
			entries.removeFirst();
		}
		book.put(key, List.copyOf(entries));
		level.setAttached(BOOK, Map.copyOf(book));
		TownCrier.town(level, f, "race", winner, mount.getType().getDescription());
		Overheard.townTalk(player, town, List.of(Component.translatable("meet.jaymoskingdoms.won", winner)), false);
		Faction away = Factions.of(level.getServer(), player.getUUID());
		if (away != null && away.id() != town && player.hasAttached(RIVAL) && away.type() != FactionType.BARBARIAN) {
			Faction won = rival == null ? away : f;
			Faction lost = rival == null ? f : away;
			Overheard.gossip(level.getServer(), won.id(), List.of(
				Component.translatable("meet.jaymoskingdoms.rival", lost.name(), winner), word("proud")), 1);
			Overheard.gossip(level.getServer(), lost.id(), List.of(
				Component.translatable("meet.jaymoskingdoms.sour", won.name()), word("dawn")), 1);
			Overheard.townTalk(player, lost.id(), List.of(word("sulk")), true);
		}
		if (kind(mount).equals("naturalist:giraffe")) {
			Overheard.gossip(level.getServer(), town, List.of(word("summers"), word("berrin")));
		}
		player.removeAttached(RIVAL);
		player.removeAttached(FIRST);
	}

	private static Component word(String name) {
		return Component.translatable("meet.jaymoskingdoms." + name);
	}
}
