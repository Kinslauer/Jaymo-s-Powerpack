package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.AnimalBonds;
import com.jaymoskingdoms.world.animals.AnimalTowns;
import com.jaymoskingdoms.world.animals.WildCountry;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** The shore watch. Keep unloaded soldiers on the roll so a chunk boundary never doubles a squad. */
public final class CrabLegion {
	static final int LIMIT = 30;
	private static final String CAPTAIN = "jaymoskingdoms_shore_captain";
	private static final int SQUAD = 6, RANGE = 80;
	private static final AttachmentType<Map<String, List<String>>> ROLLS = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_watch"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())));
	private static final AttachmentType<Integer> TOWN = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_town"), b -> b.persistent(Codec.INT));
	private static final AttachmentType<Long> DRILL_UNTIL = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_drill"), b -> b.persistent(Codec.LONG));
	public static final AttachmentType<Integer> WINS = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_wins"), b -> b.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Boolean> DANCE = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_dance"), b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	private static final AttachmentType<Long> SCATTER = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_scatter"), b -> {});
	private static final AttachmentType<Boolean> CHARGE = AttachmentRegistry.create(
		JaymosKingdoms.id("shore_charge"), b -> {});

	private record Order(BlockPos at, long until) {}
	private static final AttachmentType<Order> ORDER = AttachmentRegistry.create(JaymosKingdoms.id("shore_order"), b -> {});

	/** Suppress follow-owner while holding a berth. Retain the owner for defence and awards. */
	private static final class Detail extends Goal {
		private final TamableAnimal crab;
		private long nextPath;

		Detail(TamableAnimal crab) {
			this.crab = crab;
			setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			Order o = crab.getAttached(ORDER);
			return o != null && crab.getTarget() == null && crab.level().getGameTime() < o.until
				&& !crab.isPassenger() && !crab.isLeashed() && !crab.isInWater();
		}

		@Override
		public void tick() {
			Order o = crab.getAttached(ORDER);
			if (o == null || !(crab.level() instanceof ServerLevel level) || level.getGameTime() < nextPath) {
				return;
			}
			nextPath = level.getGameTime() + 40 + crab.getId() % 20;
			if (crab.blockPosition().distSqr(o.at) <= 1) {
				crab.getNavigation().stop();
			} else if (level.isPositionEntityTicking(o.at)) {
				crab.getNavigation().moveTo(o.at.getX() + 0.5, o.at.getY(), o.at.getZ() + 0.5, 1.1);
			}
		}

		@Override
		public void stop() {
			crab.getNavigation().stop();
			nextPath = 0;
		}
	}

	private CrabLegion() {}

	static void register() {
		AnimalTowns.register();
		if (!FabricLoader.getInstance().isModLoaded("naturalist")) {
			return;
		}
		ShorePost.register();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof TamableAnimal a && crab(a) && !a.isNoAi()
				&& a.getGoalSelector().getAvailableGoals().stream().noneMatch(g -> g.getGoal() instanceof Detail)) {
				a.getGoalSelector().addGoal(0, new Detail(a));
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof TamableAnimal a && a.hasAttached(TOWN)
				&& entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
				discharge(level.getServer().overworld(), a);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (dead instanceof Mob officer && (Downed.isGuard(officer) || officer.entityTags().contains(CAPTAIN))
				&& dead.level() instanceof ServerLevel shore) {
				for (var a : shore.getEntitiesOfClass(TamableAnimal.class, officer.getBoundingBox().inflate(48),
					pet -> pet.getAttached(TOWN) != null && pet.isOwnedBy(officer))) {
					a.setAttached(SCATTER, shore.getGameTime() + 200);
					a.setTarget(null);
					a.setOrderedToSit(false);
					a.setInSittingPose(false);
					a.setAttached(ORDER, new Order(a.blockPosition().offset(a.getRandom().nextInt(17) - 8,
						0, a.getRandom().nextInt(17) - 8), shore.getGameTime() + 200));
				}
			}
			if (dead instanceof TamableAnimal pet && pet.getAttached(TOWN) != null && pet.level() instanceof ServerLevel level) {
				discharge(level.getServer().overworld(), pet);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			long now = level.getGameTime();
			if (now % 20 != 0 || level.players().isEmpty()) {
				return;
			}
			var seen = new HashSet<Integer>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				Faction f = Factions.around(server, level, player.blockPosition(), 112);
				if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || !seen.add(f.id())
					|| f.seat().distSqr(player.blockPosition()) > 112 * 112 || !level.isPositionEntityTicking(f.seat())) {
					continue;
				}
				List<String> roll = roll(level, f.id());
				long second = now / 20 + f.id();
				if (second % 60 == 0) {
					AnimalTowns.round(level, f, player, !roll.isEmpty());
				}
				if (roll.isEmpty() && (second % 30 != 0 || !AnimalTowns.allowed(level, f))) {
					continue;
				}
				muster(level, f, roll, second);
			}
		});
		// A fish held up is a signal. Ordinary feeding and taming still use the normal interaction.
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isShiftKeyDown()
				|| !player.getMainHandItem().is(Items.TROPICAL_FISH) || !(entity instanceof TamableAnimal pet)
				|| !crab(pet) || !pet.isOwnedBy(player)) {
				return InteractionResult.PASS;
			}
			if (world instanceof ServerLevel level) {
				boolean hold = !pet.isOrderedToSit();
				var nearby = level.getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(24),
					a -> a.isAlive() && crab(a) && a.isOwnedBy(player));
				nearby.sort(Comparator.comparingDouble(a -> a.distanceToSqr(pet)));
				for (TamableAnimal a : nearby.subList(0, Math.min(LIMIT, nearby.size()))) {
					a.setOrderedToSit(hold);
					if (hold) {
						a.setTarget(null);
						a.getNavigation().stop();
					}
				}
				player.sendOverlayMessage(line(hold ? "hold" : "march"));
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static boolean crab(TamableAnimal a) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString().equals("naturalist:crab");
	}

	private static List<String> roll(ServerLevel level, int town) {
		return level.getAttachedOrElse(ROLLS, Map.of()).getOrDefault(Integer.toString(town), List.of());
	}

	private static void roster(ServerLevel level, int town, List<String> ids) {
		var all = new HashMap<>(level.getAttachedOrElse(ROLLS, Map.of()));
		if (ids.isEmpty()) {
			all.remove(Integer.toString(town));
		} else {
			all.put(Integer.toString(town), List.copyOf(ids));
		}
		level.setAttached(ROLLS, Map.copyOf(all));
	}

	private static void discharge(ServerLevel level, TamableAnimal a) {
		Integer town = a.getAttached(TOWN);
		if (town != null) {
			var ids = new ArrayList<>(roll(level, town));
			ids.remove(a.getUUID().toString());
			roster(level, town, ids);
			a.removeAttached(TOWN);
		}
	}

	private static List<TamableAnimal> present(ServerLevel level, Faction f, List<String> ids) {
		List<TamableAnimal> result = new ArrayList<>();
		for (String id : ids) {
			if (level.getEntity(UUID.fromString(id)) instanceof TamableAnimal a && a.isAlive()
				&& a.getAttachedOrElse(TOWN, -1) == f.id() && f.seat().distSqr(a.blockPosition()) < 128 * 128) {
				result.add(a);
			}
		}
		return result;
	}

	private static void muster(ServerLevel level, Faction f, List<String> ids, long second) {
		boolean raid = Raids.raided(f.id());
		if (!raid && second % 10 != 0) {
			return;
		}
		AABB box = new AABB(f.seat()).inflate(RANGE, 32, RANGE);
		List<TamableAnimal> unit = present(level, f, ids);
		if (unit.isEmpty() && !ids.isEmpty()) {
			return;
		}
		List<Mob> officers = level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Worker w
			&& w.factionId() == f.id() && w.role() == Folk.GUARD && m.isAlive() && !Downed.isDowned(m));
		if (officers.isEmpty() && f.type() == FactionType.VILLAGE) {
			// Villages may have only golems. Keep the same local on watch across reloads.
			var villagers = level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isBaby()
				&& !Downed.isDowned(v) && !Visitors.is(v) && !Envoys.is(v) && !Rulers.is(v)
				&& !v.entityTags().contains(DruidHandoff.DRUID_TAG)
				&& v.getVillagerData().profession().value() != Professions.HERBALIST
				&& (!(v instanceof Worker w) || w.role() < 0 || w.factionId() == f.id() && Downed.isGuard(v)));
			villagers.stream().min(Comparator.comparingInt(v -> v.entityTags().contains(CAPTAIN) ? 0 : Downed.isGuard(v) ? 1 : 2))
				.ifPresent(officers::add);
		}
		boolean feast = !raid && Festivals.keeping(level, f);
		for (var a : unit) {
			if (a.getAttachedOrElse(DANCE, false) != feast) {
				a.setAttached(DANCE, feast);
			}
		}
		if (officers.isEmpty()) {
			return;
		}
		officers.sort(Comparator.comparing(Mob::getUUID));
		if (!raid && !feast && second % 30 == 0 && ids.size() < LIMIT) {
			drill(level, f, ids, unit, officers.getFirst(), box);
		}
		if (unit.isEmpty()) {
			return;
		}
		List<Mob> foes = raid ? level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && Raids.isRaider(m)
			&& Raids.targetOf(Raids.campOfRaider(m)) == f.id() && !Downed.isDowned(m)) : List.of();
		BlockPos post = ShorePost.at(level, f);
		Mob lead = officers.getFirst();
		if (lead.getAttachedOrElse(CHARGE, false) != raid) {
			lead.setAttached(CHARGE, raid);
			Speech.say(level, lead, line(raid ? "charge" : "form"), Speech.WHITE, 32);
		}
		if (feast && second % 120 == 0) {
			Speech.say(level, lead, line("dance"), Speech.WHITE, 24);
		}
		for (int i = 0; i < unit.size(); i++) {
			TamableAnimal a = unit.get(i);
			Mob captain = officers.get(i / SQUAD % officers.size());
			if (!raid && a.getAttachedOrElse(DRILL_UNTIL, 0L) > level.getGameTime()) {
				continue;
			}
			if (a.getAttachedOrElse(SCATTER, 0L) > level.getGameTime()) {
				continue;
			}
			if (!a.isOwnedBy(captain)) {
				a.setOwner(captain);
			}
			if (!raid && !feast && post != null && i < SQUAD && !a.isBaby()) {
				a.setAttached(ORDER, new Order(post.offset(i % 3 - 1, 1, 1 + i / 3), level.getGameTime() + 240));
				continue;
			}
			if (feast || (raid && foes.isEmpty())) {
				a.setAttached(ORDER, new Order(lead.blockPosition().offset(i % 6 - 3, 0, i / 6 + 1), level.getGameTime() + 220));
			} else if (a.hasAttached(ORDER)) {
				a.removeAttached(ORDER);
			}
			if (a.isBaby() || foes.isEmpty() || a.getTarget() != null) {
				continue;
			}
			for (int n = 0; n < foes.size(); n++) {
				Mob foe = foes.get((i / SQUAD + n) % foes.size());
				if (a.distanceToSqr(foe) < 32 * 32 && a.canAttack(foe)) {
					a.setTarget(foe);
					break;
				}
			}
		}
		if (!raid && second % 30 == 0) {
			equip(level, f, unit, box);
		}
	}

	private static void drill(ServerLevel level, Faction f, List<String> ids, List<TamableAnimal> unit, Mob captain, AABB box) {
		long time = Royals.timeOfDay(level);
		if (time < Jobs.WORK_FROM || time > Jobs.WORK_TO) {
			return;
		}
		List<TamableAnimal> wild = level.getEntitiesOfClass(TamableAnimal.class, box, a -> crab(a) && a.isAlive()
			&& !a.isNoAi() && !a.isTame() && !a.isBaby() && !a.isLeashed() && !a.hasCustomName() && !a.isPassenger()
			&& !a.isPersistenceRequired() && !a.requiresCustomPersistence() && a.getOwnerReference() == null && a.getMainHandItem().isEmpty()
			&& level.isPositionEntityTicking(a.blockPosition()) && level.getBiome(a.blockPosition()).is(BiomeTags.IS_BEACH));
		if (wild.isEmpty() && unit.stream().filter(a -> !a.isBaby()).count() < 2) {
			return;
		}
		Villager druid = DruidHandoff.findOrPickDruid(level, f, captain);
		if (druid == null || Downed.isDowned(druid) || Frights.afraid(druid.getUUID())) {
			return;
		}
		TamableAnimal recruit;
		if (!wild.isEmpty()) {
			recruit = wild.getFirst();
			WildCountry.change(level, recruit, 1);
			ShorePost.establish(level, f, recruit.blockPosition());
		} else {
			// A depleted beach needs help. Two adults and a fish from the stores raise one juvenile.
			TamableAnimal parent = unit.stream().filter(a -> !a.isBaby()).findFirst().orElseThrow();
			if (Storage.count(level, f, Items.TROPICAL_FISH) == 0 || !level.isPositionEntityTicking(parent.blockPosition())) {
				return;
			}
			if (!(parent.getType().spawn(level, parent.blockPosition(), EntitySpawnReason.BREEDING) instanceof TamableAnimal young)) {
				return;
			}
			Storage.take(level, f, Items.TROPICAL_FISH, 1);
			young.setBaby(true);
			AnimalBonds.raised(young, druid);
			recruit = young;
		}
		recruit.setTame(true, true);
		if (captain instanceof Villager && !Downed.isGuard(captain)) {
			captain.addTag(CAPTAIN);
		}
		recruit.setOwner(druid);
		recruit.setAttached(DRILL_UNTIL, level.getGameTime() + 20 * 30L);
		recruit.setPersistenceRequired();
		recruit.setTarget(null);
		recruit.setAttached(TOWN, f.id());
		var next = new ArrayList<>(ids);
		next.add(recruit.getUUID().toString());
		roster(level, f.id(), next);
		unit.add(recruit);
		Speech.say(level, druid, line(recruit.isBaby() ? "young" : "drill"), Speech.WHITE, 20);
		if (ids.isEmpty() || next.size() % SQUAD == 0) {
			Overheard.gossip(level.getServer(), f.id(), List.of(line("laugh"), line("docks")));
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(druid) < RANGE * RANGE) {
					Overheard.townTalk(p, f.id(), List.of(line("boast")), false);
				}
			}
			Faction neighbour = Factions.all(level.getServer()).stream()
				.filter(t -> !t.fallen() && t.id() != f.id() && t.type() != FactionType.BARBARIAN)
				.min(Comparator.comparingDouble(t -> t.seat().distSqr(f.seat()))).orElse(null);
			if (neighbour != null) {
				Overheard.gossip(level.getServer(), neighbour.id(), List.of(
					Component.translatable("shore.jaymoskingdoms.abroad", f.name()), line("joke")), 1);
			}
		}
	}

	private static void equip(ServerLevel level, Faction f, List<TamableAnimal> unit, AABB box) {
		TamableAnimal a = unit.stream().filter(c -> !c.isBaby() && c.getMainHandItem().isEmpty() && c.getAttachedOrElse(DRILL_UNTIL, 0L) <= level.getGameTime()).findFirst().orElse(null);
		if (a == null) {
			return;
		}
		List<Villager> smiths = level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !Downed.isDowned(v)
			&& v.getVillagerData().profession().is(VillagerProfession.WEAPONSMITH));
		if (smiths.isEmpty()) {
			return;
		}
		var blade = ShorePost.issue(level, f);
		if (blade.isEmpty()) {
			blade = Storage.take(level, f, s -> s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES), 1);
		}
		if (blade.isEmpty()) {
			if (!Storage.has(level, f, Map.of(Items.IRON_INGOT, 2, Items.STICK, 1))) {
				return;
			}
			Storage.take(level, f, Items.IRON_INGOT, 2);
			Storage.take(level, f, Items.STICK, 1);
			blade = new ItemStack(Items.IRON_SWORD);
		}
		a.setItemInHand(InteractionHand.MAIN_HAND, blade);
		Speech.say(level, smiths.getFirst(), line("smith"), Speech.WHITE, 16);
		Overheard.gossip(level.getServer(), f.id(), List.of(line("iron"), line("reply")));
	}

	/** Only a beaten raid counts. A decorated survivor can go home with a defender. */
	static void victory(ServerLevel level, Faction f, Map<UUID, Integer> defenders) {
		List<TamableAnimal> unit = present(level, f, roll(level, f.id()));
		TamableAnimal veteran = null;
		for (TamableAnimal a : unit) {
			if (a.isBaby() || a.getAttachedOrElse(DRILL_UNTIL, 0L) > level.getGameTime()) {
				continue;
			}
			int wins = a.getAttachedOrElse(WINS, 0) + 1;
			a.setAttached(WINS, wins);
			if (wins >= 2 && !a.hasCustomName()) {
				a.setCustomName(line("name." + Math.floorMod(a.getUUID().hashCode(), 6)));
			}
			if (wins >= 2 && a.getOwner() instanceof Mob officer && officer.isAlive() && !Downed.isDowned(officer)) {
				veteran = a;
			}
		}
		if (!unit.isEmpty()) {
			TownCrier.town(level, f, "shore");
		}
		if (veteran == null || defenders == null || !(veteran.getOwner() instanceof Mob captain)) {
			return;
		}
		ServerPlayer winner = defenders.entrySet().stream().filter(e -> e.getValue() > 0)
			.sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
			.map(e -> level.getServer().getPlayerList().getPlayer(e.getKey()))
			.filter(p -> p != null && p.isAlive() && p.level() == level && p.distanceToSqr(captain) <= 48 * 48)
			.findFirst().orElse(null);
		if (winner != null) {
			discharge(level, veteran);
			veteran.removeAttached(DANCE);
			veteran.removeAttached(SCATTER);
			veteran.removeAttached(ORDER);
			veteran.setOwner(winner);
			veteran.setTarget(null);
			Speech.say(level, captain, Component.translatable("shore.jaymoskingdoms.award", winner.getName(), veteran.getName()), Speech.WHITE, 48);
			Overheard.townTalk(winner, f.id(), List.of(line("honour")), false);
		}
	}

	private static Component line(String key) {
		return Component.translatable("shore.jaymoskingdoms." + key);
	}
}
