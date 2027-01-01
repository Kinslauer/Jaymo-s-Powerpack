package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.BeastForms;
import com.jaymoskingdoms.Caravans;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.DruidHandoff;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.player.skills.FaithExtras;
import com.jaymoskingdoms.GroveKeeper;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.Professions;
import com.jaymoskingdoms.Races;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.ShapeMoves;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Stables;
import com.jaymoskingdoms.money.Money;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;

/** A pet's keeper may change. The druid who raised it never does. */
public final class AnimalBonds {
	private record Training(java.util.UUID teacher, int lessons, long last) {}
	private static final AttachmentType<Training> TRAINING = AttachmentRegistry.create(JaymosKingdoms.id("animal_training"), b -> {});
	private static final AttachmentType<String> RAISED = string("animal_raised");
	private static final AttachmentType<String> BOND = string("animal_bond");
	private static final AttachmentType<String> ORDER = string("animal_order");
	private static final AttachmentType<Integer> DEEDS = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_deeds"), b -> b.persistent(Codec.INT));
	private static final AttachmentType<Map<String, Map<String, Integer>>> PACKS = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_packs"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT))));
	private static final AttachmentType<Map<String, List<String>>> GRUDGES = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_grudges"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())));
	private record Quote(java.util.UUID trainer, java.util.UUID pet, int price, long until) {}
	private static final AttachmentType<Quote> QUOTE = AttachmentRegistry.create(JaymosKingdoms.id("animal_quote"), b -> {});
	private static final AttachmentType<Long> HAILED = AttachmentRegistry.create(JaymosKingdoms.id("animal_hailed"), b -> {});

	private AnimalBonds() {}

	private static AttachmentType<String> string(String key) {
		return AttachmentRegistry.create(JaymosKingdoms.id(key), b -> b.persistent(Codec.STRING));
	}

	public static void raised(LivingEntity animal, LivingEntity druid) {
		if (!animal.hasAttached(RAISED)) {
			animal.setAttached(RAISED, druid.getUUID().toString());
		}
	}

	static boolean remembers(ServerLevel world, LivingEntity druid, LivingEntity killer) {
		return world.getAttachedOrElse(GRUDGES, Map.of()).getOrDefault(druid.getUUID().toString(), List.of())
			.contains(killer.getUUID().toString());
	}

	static void register() {
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof TamableAnimal a && a.hasAttached(BOND)
				&& entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
				release(level.getServer().overworld(), a);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (!(dead.level() instanceof ServerLevel level)) {
				return;
			}
			ServerLevel world = level.getServer().overworld();
			if (dead instanceof Mob animal) WildCountry.change(level, animal, 1);
			if (dead.hasAttached(BOND)) {
				release(world, dead);
			}
			String who = dead.getAttached(RAISED);
			if (who != null && source.getEntity() instanceof LivingEntity killer && !who.equals(killer.getUUID().toString())) {
				var all = new HashMap<>(world.getAttachedOrElse(GRUDGES, Map.of()));
				var names = new ArrayList<>(all.getOrDefault(who, List.of()));
				if (!names.contains(killer.getUUID().toString())) {
					names.add(killer.getUUID().toString());
					all.put(who, List.copyOf(names));
					world.setAttached(GRUDGES, Map.copyOf(all));
					ServerPlayer keeper = level.getServer().getPlayerList().getPlayer(java.util.UUID.fromString(who));
					if (keeper != null) keeper.sendSystemMessage(Component.translatable("trades.jaymoskingdoms.loss", killer.getName(), dead.getName()));
				}
			}
			if (source.getEntity() instanceof TamableAnimal pet && pet.hasAttached(BOND)
				&& dead instanceof Mob foe && (Raids.isRaider(foe) || foe instanceof net.minecraft.world.entity.monster.Enemy)) {
				int n = pet.getAttachedOrElse(DEEDS, 0) + 1;
				pet.setAttached(DEEDS, n);
				if (n == 3 && !pet.hasCustomName()) {
					pet.setCustomName(Component.translatable("bond.jaymoskingdoms.name", pet.getName()));
				}
			}
		});
		UseBlockCallback.EVENT.register((user, world, hand, hit) -> {
			if (user instanceof ServerPlayer p && world instanceof ServerLevel level && !p.isSpectator()
				&& hand == InteractionHand.MAIN_HAND && p.isShiftKeyDown() && p.getMainHandItem().is(Items.WHEAT)
				&& level.mayInteract(p, hit.getBlockPos()) && !Locks.barred(level, hit.getBlockPos(), p)
				&& level.getBlockEntity(hit.getBlockPos()) instanceof net.minecraft.world.Container) {
				boolean assigned = false;
				for (var a : pack(level, p)) {
					if (a.distanceToSqr(p) < 144 && NaturalistWork.assign(a, hit.getBlockPos())) {
						a.setAttached(ORDER, "farm");
						assigned = true;
					}
				}
				if (assigned) {
					p.sendOverlayMessage(word("farm"));
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((user, world, hand, target, hit) -> {
			if (!(user instanceof ServerPlayer p) || !(world instanceof ServerLevel level) || hand != InteractionHand.MAIN_HAND || p.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (target instanceof Mob beast && beast.entityTags().contains(Caravans.TAG) && AnimalTowns.animal(beast).equals("elephant")) {
				Caravans.manifest(level, p, beast);
				return InteractionResult.SUCCESS;
			}
			if (target instanceof Villager v && druid(v) && remembers(level.getServer().overworld(), v, p)) {
				Speech.say(level, v, word("refuse"), Speech.WHITE, 14);
				return InteractionResult.FAIL;
			}
			if (target instanceof Villager coach && druid(coach) && p.getMainHandItem().is(Items.APPLE)
				&& Races.mount(p) != null && AnimalMeet.lesson(level, p, Races.mount(p))) {
				p.getMainHandItem().consume(1, p);
				return InteractionResult.SUCCESS;
			}
			if (!p.isShiftKeyDown() || !(target instanceof TamableAnimal pet) || !natural(pet) || pet.isNoAi() || Druids.standIn(pet)) {
				return InteractionResult.PASS;
			}
			var handItem = p.getMainHandItem();
			if (!pet.isTame() && pet.getOwnerReference() == null && !pet.isPersistenceRequired() && pet.isFood(handItem) && !pet.isLeashed()
				&& !pet.isPassenger() && !pet.isVehicle() && !pet.hasCustomName() && !pet.hasAttached(BigCats.KEEPER)
				&& BigCats.kind(pet) == null && !pet.entityTags().contains("jaymoskingdoms_released")
				&& FaithExtras.beastFriend(p, pet) && teachable(pet)) {
				long now = level.getGameTime();
				Training last = pet.getAttached(TRAINING);
				if (last != null && now - last.last < 200) {
					return InteractionResult.CONSUME;
				}
				int n = last != null && last.teacher.equals(p.getUUID()) ? last.lessons + 1
					: AnimalTowns.specialist(level, p, pet) ? 2 : 1;
				handItem.consume(1, p);
				if (n < 3) {
					pet.setAttached(TRAINING, new Training(p.getUUID(), n, now));
					p.sendOverlayMessage(Component.translatable("bond.jaymoskingdoms.practice", n));
				} else {
					pet.removeAttached(TRAINING);
					WildCountry.change(level, pet, 1);
					pet.tame(p);
					pet.setPersistenceRequired();
					AnimalMeet.trained(pet);
					if (pet.isBaby()) {
						raised(pet, p);
					}
					p.sendOverlayMessage(word("trust"));
				}
				return InteractionResult.SUCCESS;
			}
			if (handItem.is(Items.LEAD) && !pet.isTame() && p.getUUID().equals(BigCats.keeperOf(pet)) && FaithExtras.beastFriend(p, pet)) {
				if (!bind(level, p, pet)) {
					p.sendOverlayMessage(word("full"));
				} else {
					pet.tame(p);
					p.sendOverlayMessage(word("bound"));
				}
				return InteractionResult.SUCCESS;
			}
			if (handItem.is(Items.APPLE) && pet.isTame() && pet.getOwner() instanceof ServerPlayer owner
				&& owner.distanceToSqr(p) < 100 && (pet.isOwnedBy(p) || owner.isShiftKeyDown())
				&& FaithExtras.beastFriend(p, pet) && AnimalMeet.lesson(level, p, pet)) {
				if (AnimalTowns.specialist(level, p, pet)) AnimalMeet.trained(pet);
				handItem.consume(1, p);
				return InteractionResult.SUCCESS;
			}
			if (handItem.is(Items.EMERALD) && (Pets.villagePet(pet) || pet.isOwnedBy(p))) {
				return hire(level, p, pet);
			}
			if (handItem.is(Items.OAK_SAPLING) && !pet.isLeashed() && pet.isOwnedBy(p) && pet.hasAttached(BOND) && !pet.isVehicle()
				&& !pet.isPassenger() && (!pet.hasAttached(BigCats.KEEPER) || p.getUUID().equals(BigCats.keeperOf(pet)))) {
				pet.removeAttached(BigCats.KEEPER);
				release(level.getServer().overworld(), pet);
				NaturalistWork.follow(pet);
				pet.setOwner(null);
				pet.setTame(false, true);
				pet.setOrderedToSit(false);
				pet.setInSittingPose(false);
				Faction town = Factions.around(level.getServer(), level, p.blockPosition(), 72);
				if (!pet.entityTags().contains("jaymoskingdoms_released")) {
					pet.addTag("jaymoskingdoms_released");
					WildCountry.change(level, pet, -2);
					if (town != null && town.type() != FactionType.BARBARIAN) Reputation.change(p, town, 1);
				}
				p.sendOverlayMessage(word("free"));
				return InteractionResult.SUCCESS;
			}
			if (!pet.isOwnedBy(p)) {
				return InteractionResult.PASS;
			}
			if (handItem.is(Items.GOLD_INGOT) && pet.hasAttached(BOND) && FaithExtras.beastFriend(p, pet)
				&& !pet.isBaby() && !pet.isVehicle() && !pet.isPassenger() && !pet.isLeashed() && !pet.hasAttached(BigCats.KEEPER)) {
				Faction town = Factions.around(level.getServer(), level, p.blockPosition(), 72);
				if (town == null || town.treasury() < 4 || town.type() == FactionType.BARBARIAN || Reputation.get(p, town.id()) < 0)
					return InteractionResult.PASS;
				Villager buyer = DruidHandoff.findOrPickDruid(level, town, null);
				if (buyer == null || buyer.distanceToSqr(p) > 144 || Downed.isDowned(buyer) || remembers(level, buyer, p))
					return InteractionResult.PASS;
				Quote deal = p.getAttached(QUOTE);
				if (deal == null || deal.price != -4 || !deal.trainer.equals(buyer.getUUID()) || !deal.pet.equals(pet.getUUID())
					|| deal.until < level.getGameTime()) {
					p.setAttached(QUOTE, new Quote(buyer.getUUID(), pet.getUUID(), -4, level.getGameTime() + 120));
					Speech.say(level, buyer, Component.translatable("trades.jaymoskingdoms.offer", pet.getName()), Speech.WHITE, 16);
					return InteractionResult.SUCCESS;
				}
				p.removeAttached(QUOTE);
				release(level.getServer().overworld(), pet);
				NaturalistWork.follow(pet);
				pet.setTarget(null);
				Pets.keep(level, town, buyer, pet);
				AnimalMeet.trained(pet);
				Factions.update(level.getServer(), town.id(), f -> f.withTreasury(f.treasury() - 4));
				Money.pay(p, Money.worth(4));
				return InteractionResult.SUCCESS;
			}
			if (handItem.is(Items.LEAD)) {
				if (pet.hasAttached(BOND)) {
					release(level.getServer().overworld(), pet);
					p.sendOverlayMessage(word("unbound"));
				} else if (FaithExtras.beastFriend(p, pet)) {
					p.sendOverlayMessage(word(bind(level, p, pet) ? "bound" : "full"));
				} else {
					p.sendOverlayMessage(word("study"));
				}
				return InteractionResult.SUCCESS;
			}
			if (!pet.hasAttached(BOND)) {
				return InteractionResult.PASS;
			}
			String job = handItem.is(Items.SHIELD) ? "guard" : handItem.is(Items.FEATHER) ? "fetch"
				: handItem.is(Items.STICK) ? "follow" : handItem.is(Items.COMPASS) ? "escort"
				: handItem.is(Items.CHEST) ? "caravan" : handItem.is(Items.SPYGLASS) ? "scout" : "";
			if (job.isEmpty()) {
				return InteractionResult.PASS;
			}
			for (TamableAnimal companion : pack(level, p)) {
				NaturalistWork.follow(companion);
				companion.setAttached(ORDER, job);
				companion.setOrderedToSit(false);
				companion.setInSittingPose(false);
			}
			p.sendOverlayMessage(switch (job) {
				case "escort", "scout", "caravan" -> Component.translatable("trades.jaymoskingdoms." + job + "_order");
				default -> word(job);
			});
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if ((p.tickCount + p.getId()) % 20 != 0 || !p.isAlive() || p.isSpectator() || !(p.level() instanceof ServerLevel level)) {
					continue;
				}
				if (p.getVehicle() instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat boat
					&& boat.getFirstPassenger() == p && boat.isInWater()) {
					for (TamableAnimal hippo : level.getEntitiesOfClass(TamableAnimal.class, boat.getBoundingBox().inflate(2),
						a -> !a.isTame() && !a.isBaby() && !a.isNoAi() && a.isInWater() && !Druids.standIn(a)
							&& AnimalTowns.animal(a).equals("hippo"))) {
						if (boat.getBoundingBox().intersects(hippo.getBoundingBox())) {
							boat.ejectPassengers();
							boat.push(0, 0.55, 0);
						} else p.sendOverlayMessage(Component.translatable("trades.jaymoskingdoms.ferry"));
						break;
					}
				}
				for (TamableAnimal pet : pack(level, p)) {
					work(level, p, pet);
				}
			}
		});
	}

	private static boolean teachable(TamableAnimal a) {
		return switch (BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).getPath()) {
			case "crab", "rat", "bird", "hedgehog", "capybara", "tortoise" -> true;
			case "giraffe", "ostrich", "elephant", "hippo", "bear" -> a.isBaby();
			default -> false;
		};
	}

	private static boolean natural(Mob mob) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace().equals("naturalist");
	}

	static boolean druid(Villager v) {
		return v.entityTags().contains(DruidHandoff.DRUID_TAG) || v.getVillagerData().profession().value() == Professions.HERBALIST;
	}

	public static void confront(ServerLevel level, Villager v) {
		if (!level.getAttachedOrElse(GRUDGES, Map.of()).containsKey(v.getUUID().toString())
			|| v.getAttachedOrElse(HAILED, 0L) > level.getGameTime()) {
			return;
		}
		for (LivingEntity killer : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(12),
			e -> remembers(level, v, e) && v.hasLineOfSight(e))) {
			Speech.say(level, v, Component.translatable("bond.jaymoskingdoms.grief", killer.getName()), Speech.WHITE, 18);
			v.setAttached(HAILED, level.getGameTime() + 1200);
			break;
		}
	}

	private static List<TamableAnimal> pack(ServerLevel level, ServerPlayer p) {
		String owner = p.getUUID().toString();
		var ids = level.getServer().overworld().getAttachedOrElse(PACKS, Map.of()).get(owner);
		if (ids == null) {
			return List.of();
		}
		List<TamableAnimal> result = new ArrayList<>();
		for (String id : ids.keySet()) {
			if (level.getEntity(java.util.UUID.fromString(id)) instanceof TamableAnimal a && a.isAlive() && a.isOwnedBy(p)
				&& owner.equals(a.getAttached(BOND)) && a.distanceToSqr(p) < 48 * 48) {
				result.add(a);
			}
		}
		return result;
	}

	private static boolean bind(ServerLevel level, ServerPlayer p, TamableAnimal pet) {
		ServerLevel world = level.getServer().overworld();
		String owner = p.getUUID().toString();
		var all = new HashMap<>(world.getAttachedOrElse(PACKS, Map.of()));
		var ids = new HashMap<>(all.getOrDefault(owner, Map.of()));
		int cost = switch (BeastForms.size(BeastForms.form(pet.getType()))) {
			case GREAT -> 4;
			case MID -> 2;
			case SMALL -> 1;
		};
		if (!AnimalRules.fits(ids.values(), cost)) {
			return false;
		}
		ids.put(pet.getUUID().toString(), cost);
		all.put(owner, Map.copyOf(ids));
		world.setAttached(PACKS, Map.copyOf(all));
		pet.setAttached(BOND, owner);
		pet.setPersistenceRequired();
		if (pet.isBaby()) {
			raised(pet, p);
		}
		return true;
	}

	private static void release(ServerLevel world, LivingEntity animal) {
		String owner = animal.getAttached(BOND);
		if (owner == null) {
			return;
		}
		var all = new HashMap<>(world.getAttachedOrElse(PACKS, Map.of()));
		var ids = new HashMap<>(all.getOrDefault(owner, Map.of()));
		ids.remove(animal.getUUID().toString());
		if (ids.isEmpty()) {
			all.remove(owner);
		} else {
			all.put(owner, Map.copyOf(ids));
		}
		world.setAttached(PACKS, Map.copyOf(all));
		animal.removeAttached(BOND);
		animal.removeAttached(ORDER);
	}

	private static InteractionResult hire(ServerLevel level, ServerPlayer p, TamableAnimal pet) {
		Faction town = Factions.around(level.getServer(), level, p.blockPosition(), 80);
		boolean sale = Pets.villagePet(pet);
		if (town == null || pet.isBaby() || pet.isPassenger() || pet.isVehicle() || pet.hasAttached(BOND)
			|| sale && (pet.getAttachedOrElse(Pets.VILLAGE_PET, -1) != town.id() || !(pet.getOwner() instanceof Villager keeper) || !druid(keeper))) {
			return InteractionResult.PASS;
		}
		Villager trainer = sale ? (Villager)pet.getOwner() : DruidHandoff.findOrPickDruid(level, town, null);
		if (trainer == null || trainer.distanceToSqr(p) > 12 * 12 || Downed.isDowned(trainer)
			|| remembers(level, trainer, p) || Reputation.get(p, town.id()) < 0) {
			return InteractionResult.PASS;
		}
		boolean specialty = AnimalTowns.specialty(level, town, trainer).equals(AnimalTowns.animal(pet));
		int price = sale ? 8 : 3;
		Quote quote = p.getAttached(QUOTE);
		if (quote == null || !quote.trainer.equals(trainer.getUUID()) || !quote.pet.equals(pet.getUUID())
			|| quote.price != price || quote.until < level.getGameTime()) {
			p.setAttached(QUOTE, new Quote(trainer.getUUID(), pet.getUUID(), price, level.getGameTime() + 120));
			Speech.say(level, trainer, word(sale ? "buy" : "lesson"), Speech.WHITE, 16);
			return InteractionResult.SUCCESS;
		}
		p.removeAttached(QUOTE);
		if (!bind(level, p, pet)) {
			p.sendOverlayMessage(word("full"));
			return InteractionResult.FAIL;
		}
		if (!Stables.pay(p, town, price)) {
			release(level, pet);
			return InteractionResult.FAIL;
		}
		if (sale) {
			NaturalistWork.follow(pet);
			pet.removeAttached(Pets.VILLAGE_PET);
			pet.setOwner(p);
		}
		AnimalMeet.trained(pet);
		if (specialty) AnimalMeet.trained(pet);
		Speech.say(level, trainer, specialty ? Component.translatable("trades.jaymoskingdoms.specialist", pet.getType().getDescription()) : word("trained"), Speech.WHITE, 16);
		return InteractionResult.SUCCESS;
	}

	private static final AttachmentType<Boolean> REST = AttachmentRegistry.create(
		JaymosKingdoms.id("animal_rest"), b -> b.persistent(Codec.BOOL));

	private static void work(ServerLevel level, ServerPlayer p, TamableAnimal a) {
		if (a.isBaby() || a.isOrderedToSit() || a.isPassenger()) {
			return;
		}
		if (a.isVehicle()) return;
		if (a.getHealth() < a.getMaxHealth() * 0.35) a.setAttached(REST, true);
		if (a.hasAttached(REST) && a.getHealth() >= a.getMaxHealth() * 0.7) a.removeAttached(REST);
		if (a.hasAttached(REST)) {
			if (a.distanceToSqr(p) < 9 && !a.isOnFire() && a.hurtTime == 0 && level.getGameTime() % 100 < 20) a.heal(1);
			a.setTarget(null);
			a.getNavigation().moveTo(p, 1.1);
			return;
		}
		if (a.hasCustomName() && a.getAttachedOrElse(DEEDS, 0) > 0 && level.getGameTime() >= a.getAttachedOrElse(HAILED, 0L)) {
			a.setAttached(HAILED, level.getGameTime() + 1200);
			for (Villager v : level.getEntitiesOfClass(Villager.class, a.getBoundingBox().inflate(8), v -> Routines.idle(v) && v.hasLineOfSight(a))) {
				Speech.say(level, v, Component.translatable("bond.jaymoskingdoms.known", a.getName(), a.getAttached(DEEDS)), Speech.WHITE, 14);
				break;
			}
		}
		switch (a.getAttachedOrElse(ORDER, "follow")) {
			case "caravan", "escort" -> {
				boolean freight = "caravan".equals(a.getAttached(ORDER));
				var targets = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24),
					m -> m != a && m.isAlive() && (freight ? m.entityTags().contains(Caravans.TAG) : m instanceof Villager));
				LivingEntity charge = targets.stream().min(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(p))).orElse(null);
				if (charge == null) charge = p;
				if (charge.distanceToSqr(a) > 16) a.getNavigation().moveTo(charge, 1.15);
				LivingEntity attacker = charge.getLastHurtByMob();
				if (attacker instanceof Mob enemy && GroveKeeper.foe(p, enemy) && a.canAttack(enemy)) a.setTarget(enemy);
			}
			case "scout" -> {
				String species = AnimalTowns.animal(a);
				if (species.equals("giraffe") || species.equals("bird") || species.equals("ostrich")) {
					for (Mob m : level.getEntitiesOfClass(Mob.class, a.getBoundingBox().inflate(22), e -> GroveKeeper.foe(p, e) && a.hasLineOfSight(e))) {
						m.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 45));
						break;
					}
				} else if (species.equals("rat") || species.equals("hedgehog")) {
					for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(12),
						e -> !e.hasPickUpDelay() && e.getOwner() == null)) {
						a.getNavigation().moveTo(drop, 1.1);
						break;
					}
				} else ShapeMoves.guard(level, a);
				if (a.distanceToSqr(p) > 144) a.getNavigation().moveTo(p, 1.1);
			}
			case "guard" -> {
				if (a.getTarget() == null) {
					for (Mob foe : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(7),
						m -> GroveKeeper.foe(p, m) && a.canAttack(m) && a.hasLineOfSight(m))) {
						a.setTarget(foe);
						break;
					}
				}
			}
			case "fetch" -> {
				for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(7),
					e -> e.isAlive() && !e.hasPickUpDelay() && e.getOwner() == null && a.hasLineOfSight(e))) {
					if (a.distanceToSqr(item) < 2) {
						item.setPos(p.getX(), p.getY(), p.getZ());
						item.playerTouch(p);
					} else {
						a.getNavigation().moveTo(item, 1.0);
					}
					break;
				}
			}
			case "farm" -> {
				// Naturalist's own harvest goal handles this order until recalled.
			}
			default -> {
				if (a.distanceToSqr(p) > 36 && a.getNavigation().isDone()) {
					a.getNavigation().moveTo(p, 1.0);
				}
			}
		}
	}

	private static Component word(String key) {
		return Component.translatable("bond.jaymoskingdoms." + key);
	}
}
