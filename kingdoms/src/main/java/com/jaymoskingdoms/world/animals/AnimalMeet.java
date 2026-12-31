package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Caravans;
import com.jaymoskingdoms.Couriers;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Festivals;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Overheard;
import com.jaymoskingdoms.Races;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Storage;
import com.jaymoskingdoms.TownCrier;
import com.jaymoskingdoms.Worker;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
	private static final AttachmentType<Map<String, Integer>> CUPS = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_cups"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	private record Bet(UUID local, UUID visitor) {}
	private static final AttachmentType<Bet> BET = AttachmentRegistry.create(JaymosKingdoms.id("animal_bet"), b -> {});
	private static final AttachmentType<Boolean> JOCKEY = AttachmentRegistry.create(
		JaymosKingdoms.id("race_zebra"), b -> b.persistent(Codec.BOOL));
	private static final AttachmentType<Component> FIRST = AttachmentRegistry.create(JaymosKingdoms.id("race_first"), b -> {});

	private AnimalMeet() {}

	static void trained(Mob animal) {
		animal.setAttached(LESSONS, Math.min(3, animal.getAttachedOrElse(LESSONS, 0) + 1));
	}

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

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse zebra && zebra.hasAttached(JOCKEY)
				&& !zebra.hasAttached(RIDE)) releaseZebra(zebra);
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse zebra && zebra.hasAttached(JOCKEY))
				releaseZebra(zebra);
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (handler.player.level() instanceof ServerLevel level) end(level, handler.player);
		});
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((user, world, hand, target, hit) -> {
			if (!(user instanceof ServerPlayer p) || !(world instanceof ServerLevel level) || !p.isShiftKeyDown()
				|| hand != net.minecraft.world.InteractionHand.MAIN_HAND || p.isSpectator()
				|| !p.getMainHandItem().is(net.minecraft.world.item.Items.PAPER)
				|| !(target instanceof Worker clerk) || clerk.role() != Folk.STABLEHAND) {
				return net.minecraft.world.InteractionResult.PASS;
			}
			var book = level.getAttachedOrElse(BOOK, Map.of());
			boolean any = false;
			for (var row : level.getAttachedOrElse(CUPS, Map.of()).entrySet()) {
				String[] parts = row.getKey().split("/");
				if (parts[0].equals("score") && Integer.parseInt(parts[1]) == clerk.factionId()) {
					p.sendSystemMessage(line("standing", parts[2], line(parts[3]), row.getValue()));
					any = true;
				}
			}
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

	private static Component line(String key, Object... args) {
		return Component.translatable("trades.jaymoskingdoms." + key, args);
	}

	static void show(ServerLevel level, Faction f, List<Mob> animals) {
		if (!Festivals.keeping(level, f)) return;
		List<Mob> birds = new java.util.ArrayList<>();
		for (Mob animal : animals) {
			if (kind(animal).equals("naturalist:bird") && animal.getVehicle() instanceof Villager
				&& animal.getAttachedOrElse(SHOW, -1L) != Festivals.day(level)) birds.add(animal);
		}
		if (birds.size() < 2) return;
		Mob winner = null;
		int high = -1;
		for (Mob bird : birds) {
			bird.setAttached(SHOW, Festivals.day(level));
			int marks = (int)(5 * bird.getHealth() / bird.getMaxHealth()) + bird.getAttachedOrElse(LESSONS, 0)
				+ (bird.hasCustomName() ? 1 : 0) + level.getRandom().nextInt(4);
			if (marks > high) {
				high = marks;
				winner = bird;
			}
		}
		var keeper = (Villager)winner.getVehicle();
		McaCompat.cheer(keeper, 20);
		Component verdict = line("song", keeper.getName(), winner.getName(), high);
		Speech.say(level, keeper, verdict, Speech.WHITE, 30);
		Overheard.gossip(level.getServer(), f.id(), List.of(verdict, word("whistle")));
		AnimalYards.board(level, f, line("show"), keeper.getName(), winner.getName(), Component.literal(Integer.toString(high)));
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
		if (id.equals("naturalist:ostrich") && level.getRandom().nextInt(30) == 0 && pet.canFallInLove()
			&& !pet.isInLove() && !pet.isVehicle() && !pet.isLeashed() && !pet.isBaby() && pet.getAge() == 0) {
			var herd = level.getEntitiesOfClass(TamableAnimal.class, pet.getBoundingBox().inflate(12),
				a -> a.getType() == pet.getType() && a.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id());
			if (herd.size() < 5) {
				for (TamableAnimal other : herd) {
					if (other == pet || other.isInLove() || other.getAge() != 0 || !other.canFallInLove() || other.isVehicle() || other.isLeashed()) continue;
					var feed = Storage.take(level, f, pet::isFood, 2);
					if (feed.getCount() == 2) {
						pet.setInLove(null);
						other.setInLove(null);
						Speech.say(level, owner, line("nest"), Speech.WHITE, 14);
					} else if (!feed.isEmpty()) Storage.put(level, f, feed);
					break;
				}
			}
		}
		if (id.equals("naturalist:tiger") && !pet.isBaby() && AnimalBonds.druid(owner) && f.leader().isPresent()
			&& level.getEntity(f.leader().get()) instanceof Mob ruler && ruler.isAlive() && !Downed.isDowned(ruler)) {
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
		if (id.equals("naturalist:giraffe") && !pet.isVehicle() && !Raids.raided(f.id()) && level.getRandom().nextInt(8) == 0) {
			for (Mob scout : level.getEntitiesOfClass(Mob.class, pet.getBoundingBox().inflate(7),
				v -> Downed.isGuard(v) && (!(v instanceof Worker w) || w.factionId() == f.id()) && !v.isPassenger() && v.getLastHurtByMob() == null)) {
				BlockPos end = f.seat().relative(net.minecraft.core.Direction.from2DDataValue(level.getRandom().nextInt(4)), 36);
				if (level.isPositionEntityTicking(end) && ride(level, scout, pet, Vec3.atCenterOf(end), 320, null)) return;
			}
		}
		if ((id.equals("naturalist:giraffe") || id.equals("naturalist:ostrich")) && !owner.isPassenger() && !pet.isVehicle()
			&& owner.distanceToSqr(pet) < 16 && !Raids.raided(f.id()) && Routines.idle(owner)
			&& f.seat().distSqr(owner.blockPosition()) > 144 && level.getRandom().nextInt(15) == 0) {
			ride(level, owner, pet, Vec3.atCenterOf(f.seat()), 400, null);
		}
	}

	private static boolean ride(ServerLevel level, Mob v, TamableAnimal a, Vec3 to, long ticks, UUID challenger) {
		if (a.isOrderedToSit() || a.isLeashed() || a.isBaby() || v.isSleeping() || v.isPassenger() || Downed.isDowned(v)
			|| Frights.afraid(v.getUUID()) || !NaturalistWork.saddle(level, a) || !v.startRiding(a)) {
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
		Mob v = rider;
		if (!(v instanceof Villager) && !Downed.isGuard(v) || !Pets.villagePet(a)) {
			return;
		}
		Ride ride = a.getAttached(RIDE);
		if (ride != null && Downed.isGuard(v) && level.getGameTime() % 40 == 0) {
			for (Mob foe : level.getEntitiesOfClass(Mob.class, a.getBoundingBox().inflate(24), m -> Raids.isRaider(m) && v.hasLineOfSight(m))) {
				foe.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 100));
				Speech.say(level, v, line("scout"), Speech.WHITE, 32);
				a.removeAttached(RIDE);
				ride = null;
				break;
			}
		}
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

	private static void guide(Mob a, Mob v) {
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

	public static void start(ServerLevel level, Faction f, Mob animal, ServerPlayer player, Vec3 finish) {
		player.removeAttached(RIVAL);
		player.removeAttached(FIRST);
		if (!kind(animal).startsWith("naturalist:")) {
			return;
		}
		var box = player.getBoundingBox().inflate(20);
		Faction away = Factions.of(level.getServer(), player.getUUID());
		if (away != null && level.getAttachedOrElse(CUPS, Map.of()).getOrDefault("rematch/" + away.id() + "/" + kind(animal), -1) == f.id()) {
			animal.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 160, 0));
			player.sendOverlayMessage(line("rematch", f.name()));
		}
		for (Villager trainer : level.getEntitiesOfClass(Villager.class, box,
			v -> AnimalBonds.druid(v) && Routines.idle(v) && !AnimalBonds.remembers(level, v, player))) {
			int lessons = animal.getAttachedOrElse(LESSONS, 0);
			if (lessons > 0 && AnimalTowns.specialty(level, f, trainer).equals(AnimalTowns.animal(animal))) lessons++;
			if (lessons > 0) {
				animal.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 200 + 100 * lessons, 0));
				Speech.say(level, trainer, word("coach"), Speech.WHITE, 16);
			}
			break;
		}
		var crowd = level.getEntitiesOfClass(Villager.class, box,
			v -> v.isAlive() && Routines.idle(v) && !v.isPassenger() && !v.isBaby()).stream().limit(6).toList();
		player.removeAttached(BET);
		var friends = crowd.stream().filter(v -> v.getInventory().countItem(net.minecraft.world.item.Items.BREAD) >= 2).limit(2).toList();
		if (friends.size() == 2) player.setAttached(BET, new Bet(friends.getFirst().getUUID(), friends.getLast().getUUID()));
		for (Villager v : crowd) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, player.blockPosition(), 0.6F, 4);
			McaCompat.cheer(v, 8);
		}
		if (kind(animal).equals("naturalist:zebra")) {
			for (var zebra : level.getEntitiesOfClass(net.minecraft.world.entity.animal.equine.AbstractHorse.class, player.getBoundingBox().inflate(8),
				h -> h.getType() == animal.getType() && !h.isTamed() && !h.isBaby() && !h.isLeashed() && !h.isVehicle()
					&& !h.hasCustomName() && h.getOwnerReference() == null && !h.isPersistenceRequired())) {
				for (Villager v : level.getEntitiesOfClass(Villager.class, zebra.getBoundingBox().inflate(4),
					r -> !r.isBaby() && Routines.idle(r) && !r.isPassenger() && !Downed.isDowned(r))) {
					if (v.startRiding(zebra)) {
						zebra.setAttached(JOCKEY, true);
						zebra.setTamed(true);
						zebra.setAttached(RIDE, new Ride(finish, level.getGameTime() + 2400, player.getUUID()));
						player.setAttached(RIVAL, zebra.getUUID());
						Speech.say(level, v, word("line"), Speech.WHITE, 24);
						return;
					}
				}
			}
		}
		for (TamableAnimal mount : level.getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(9),
			a -> a.getType() == animal.getType() && a.getAttachedOrElse(Pets.VILLAGE_PET, -1) == f.id() && !a.isVehicle())) {
			if (mount.getOwner() instanceof Villager rider && rider.distanceToSqr(mount) < 16
				&& ride(level, rider, mount, finish, 2400, player.getUUID())) {
				player.setAttached(RIVAL, mount.getUUID());
				if (away != null && level.getAttachedOrElse(CUPS, Map.of()).getOrDefault("rematch/" + f.id() + "/" + kind(mount), -1) == away.id()) {
					mount.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 160, 0));
					Speech.say(level, rider, line("rematch", away.name()), Speech.WHITE, 24);
				}
				Speech.say(level, rider, word("line"), Speech.WHITE, 24);
				break;
			}
		}
	}

	public static void progress(ServerLevel level, int town, ServerPlayer p, int course, long ticks, Vec3 finish) {
		UUID id = p.getAttached(RIVAL);
		if (id == null || !(level.getEntity(id) instanceof Mob rival)) return;
		if (rival instanceof net.minecraft.world.entity.animal.equine.AbstractHorse zebra
			&& zebra.getFirstPassenger() instanceof Villager rider && zebra.hasAttached(RIDE)) {
			Vec3 delta = finish.subtract(zebra.position());
			if (delta.horizontalDistanceSqr() <= Races.FINISH_REACH * Races.FINISH_REACH) {
				p.setAttached(FIRST, rider.getName());
				releaseZebra(zebra);
			} else if (ticks % 20 == 0) {
				Vec3 step = delta.lengthSqr() > 400 ? zebra.position().add(delta.normalize().scale(20)) : finish;
				if (level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(step)))
					zebra.getNavigation().moveTo(step.x, step.y, step.z, 1.25);
			}
		}
		if (!p.hasAttached(FIRST) && (!rival.isAlive() || !(rival.getFirstPassenger() instanceof Villager))) {
			end(level, p);
			return;
		}
		if (kind(rival).equals("naturalist:ostrich") && ticks % 80 == 0 && rival.onGround()) rival.getJumpControl().jump();
		if (p.hasAttached(FIRST)) result(level, town, p, rival, course, ticks);
	}

	private static void releaseZebra(net.minecraft.world.entity.animal.equine.AbstractHorse zebra) {
		if (zebra.getFirstPassenger() instanceof Villager rider) rider.stopRiding();
		zebra.getNavigation().stop();
		if (zebra.getOwnerReference() == null) zebra.setTamed(false);
		zebra.removeAttached(RIDE);
		zebra.removeAttached(JOCKEY);
	}

	public static void end(ServerLevel level, ServerPlayer p) {
		UUID id = p.getAttached(RIVAL);
		if (id != null && level.getEntity(id) instanceof net.minecraft.world.entity.animal.equine.AbstractHorse zebra
			&& zebra.hasAttached(RIDE)) releaseZebra(zebra);
		p.removeAttached(RIVAL);
		p.removeAttached(BET);
		p.removeAttached(FIRST);
	}

	public static void result(ServerLevel level, int town, ServerPlayer player, Mob mount, int course, long ticks) {
		Faction f = Factions.get(level.getServer(), town);
		if (f == null || !kind(mount).startsWith("naturalist:")) {
			return;
		}
		Component rival = player.getAttached(FIRST);
		if (rival != null && !mount.getUUID().equals(player.getAttached(RIVAL))) return;
		Component winner = rival == null ? player.getName() : rival;
		var book = new HashMap<>(level.getAttachedOrElse(BOOK, Map.of()));
		String key = town + "/" + kind(mount) + "/" + course;
		var entries = new java.util.ArrayList<>(book.getOrDefault(key, List.of()));
		entries.add(winner.getString() + " & " + mount.getName().getString() + " / " + Festivals.day(level) + " / " + Races.time(ticks));
		if (entries.size() > 32) {
			entries.removeFirst();
		}
		book.put(key, List.copyOf(entries));
		level.setAttached(BOOK, Map.copyOf(book));
		TownCrier.town(level, f, "race", winner, mount.getType().getDescription());
		Overheard.townTalk(player, town, List.of(Component.translatable("meet.jaymoskingdoms.won", winner)), false);
		Faction away = Factions.of(level.getServer(), player.getUUID());
		String species = kind(mount).substring(11);
		String title = "trial";
		if (player.hasAttached(RIVAL)) {
			Bet bet = player.getAttached(BET);
			if (bet != null && level.getEntity(bet.local) instanceof Villager local && level.getEntity(bet.visitor) instanceof Villager guest
				&& local.isAlive() && guest.isAlive() && local.distanceToSqr(guest) < 400) {
				Villager loser = rival == null ? local : guest;
				Villager paid = loser == local ? guest : local;
				var bread = net.minecraft.world.item.Items.BREAD;
				if (loser.getInventory().countItem(bread) >= 2 && paid.getInventory().canAddItem(new net.minecraft.world.item.ItemStack(bread))) {
					paid.getInventory().addItem(loser.getInventory().removeItemType(bread, 1));
					Speech.say(level, paid, line("wager", winner), Speech.WHITE, 18);
				}
			}
			Faction team = rival == null && away != null && away.type() != FactionType.BARBARIAN ? away : f;
			var cups = new HashMap<>(level.getAttachedOrElse(CUPS, Map.of()));
			int realm = f.overlord() < 0 ? f.id() : f.overlord();
			title = AnimalRules.win(cups, realm, species, team.id(), course);
			level.setAttached(CUPS, Map.copyOf(cups));
			player.sendSystemMessage(line("cup", line(title), team.name(), winner, mount.getName()));
			if (title.equals("realm") && realm != town) {
				Faction crown = Factions.get(level.getServer(), realm);
				if (crown != null) TownCrier.town(level, crown, "race", winner, mount.getType().getDescription());
			}
		}
		AnimalYards.board(level, f, line(title), winner, mount.getName(), Component.literal(Races.time(ticks)));
		if (away != null && away.id() != town && player.hasAttached(RIVAL) && away.type() != FactionType.BARBARIAN) {
			Faction won = rival == null ? away : f;
			Faction lost = rival == null ? f : away;
			var scores = new HashMap<>(level.getAttachedOrElse(CUPS, Map.of()));
			scores.remove("rematch/" + won.id() + "/" + kind(mount));
			scores.put("rematch/" + lost.id() + "/" + kind(mount), won.id());
			level.setAttached(CUPS, Map.copyOf(scores));
			Overheard.gossip(level.getServer(), won.id(), List.of(
				Component.translatable("meet.jaymoskingdoms.rival", lost.name(), winner), word("proud")), 1);
			Overheard.gossip(level.getServer(), lost.id(), List.of(
				Component.translatable("meet.jaymoskingdoms.sour", won.name()), word("dawn")), 1);
			Overheard.townTalk(player, lost.id(), List.of(word("sulk")), true);
		}
		if (kind(mount).equals("naturalist:giraffe")) {
			Overheard.gossip(level.getServer(), town, List.of(word("summers"), word("berrin")));
		}
		if (rival == null) end(level, player);
		else player.removeAttached(RIVAL);
	}

	private static Component word(String name) {
		return Component.translatable("meet.jaymoskingdoms." + name);
	}
}
