package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers pick h5 (2026-12-18): a tavern's staff besides its chef ({@link Taverns}).
 * <ul>
 * <li>The barkeep keeps the bar (the house's barrels) and pours: ale drawn at the barrel, carried to whoever is sitting and
 * hasn't had one in a while.</li>
 * <li>The pot-boy or serving girl carries the chef's dishes to the tables, so the chef stays at the stove.</li>
 * <li>With an infirmary ({@link TavernRooms}) a healer goes round those lying in its beds.</li>
 * </ul>
 * Each is taken on when the tavern has none, and known again after a restart by their tag.
 */
final class TavernStaff {
	static final String BARKEEP = "jaymoskingdoms.barkeep", POTBOY = "jaymoskingdoms.potboy", HEALER = "jaymoskingdoms.tavern_healer";
	static final int EVERY = 10, LOOK = 1200;
	static final double WATCHED = 64.0, FIND = 12.0, HAND = 2.4;
	/** One sitting is brought a drink at most this often; the barkeep looks round for someone this often; the pour takes this long. */
	static final int DRINK_GAP = 3000, ROUND = 200, POUR = 40, GIVE_UP = 600;
	/** The healer goes to the next patient this often. */
	static final int TEND = 160;
	static final float WALK = 0.5F;

	private enum Job { IDLE, POUR, BRING, CARRY, TEND }

	private static final class Staff {
		@Nullable UUID barkeep, potboy, healer;
		@Nullable BlockPos bar;
		long barLooked = -LOOK * 2L;
		Job barJob = Job.IDLE, potJob = Job.IDLE, healJob = Job.IDLE;
		long barAt, potAt, healAt, round;
		@Nullable UUID drinker, eater, patient;
		ItemStack dish = ItemStack.EMPTY;
	}

	private static final Map<BoundingBox, Staff> STAFF = new HashMap<>();
	private static final Map<UUID, Long> DRANK = new HashMap<>();

	private TavernStaff() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TavernStaff::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STAFF.clear();
			DRANK.clear();
		});
	}

	/** {@code e} is one of a tavern's staff (their own work keeps them). */
	static boolean is(Entity e) {
		return e.entityTags().contains(BARKEEP) || e.entityTags().contains(POTBOY) || e.entityTags().contains(HEALER);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 5) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			long now = level.getGameTime();
			for (BoundingBox house : Taverns.houses(level)) {
				BlockPos mid = house.getCenter();
				if (!level.isPositionEntityTicking(mid) || level.getNearestPlayer(mid.getX(), mid.getY(), mid.getZ(), WATCHED, false) == null) {
					continue;
				}
				if (Taverns.inn(house)) {
					continue;
				}
				Staff s = STAFF.computeIfAbsent(house, h -> new Staff());
				if (now - s.barLooked > LOOK) {
					s.barLooked = now;
					s.bar = bar(level, house);
				}
				barkeep(level, house, s, now);
				potboy(level, house, s, now);
				healer(level, house, s, now);
			}
		}
	}

	// ---- taking them on ------------------------------------------------------------------------------------------------

	private static @Nullable Villager find(ServerLevel level, BoundingBox house, @Nullable UUID known, String tag) {
		if (known != null && level.getEntity(known) instanceof Villager v && v.isAlive() && v.entityTags().contains(tag)) {
			return v;
		}
		List<Villager> there = level.getEntitiesOfClass(Villager.class, AABB.of(house).inflate(FIND), v -> v.isAlive() && v.entityTags().contains(tag));
		return there.isEmpty() ? null : there.getFirst();
	}

	private static @Nullable Villager hire(ServerLevel level, BlockPos at, String tag,
		net.minecraft.world.entity.npc.villager.@Nullable VillagerProfession job, boolean child) {
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(Construction.standable(level, at, 2)), job, child);
		if (v == null) {
			return null;
		}
		v.addTag(tag);
		v.setPersistenceRequired();
		v.setHomeTo(at, 12);
		return v;
	}

	private static boolean off(Villager v) {
		return v.isSleeping() || Downed.isDowned(v) || v.getTarget() != null || Frights.scared(v.getUUID()) || v.getTradingPlayer() != null || McaCompat.busy(v);
	}

	// ---- the barkeep -----------------------------------------------------------------------------------------------------

	/** The bar: the barrel under the roof with most barrels about it. */
	private static @Nullable BlockPos bar(ServerLevel level, BoundingBox house) {
		List<BlockPos> barrels = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			if (level.getBlockState(p).is(Blocks.BARREL) && !level.canSeeSky(p.above())) {
				barrels.add(p.immutable());
			}
		}
		BlockPos best = null;
		int most = -1;
		for (BlockPos b : barrels) {
			int n = 0;
			for (BlockPos o : barrels) {
				if (o.closerThan(b, 3.5)) {
					n++;
				}
			}
			if (n > most) {
				best = b;
				most = n;
			}
		}
		return best;
	}

	private static void barkeep(ServerLevel level, BoundingBox house, Staff s, long now) {
		if (s.bar == null) {
			return;
		}
		Villager v = find(level, house, s.barkeep, BARKEEP);
		if (v == null) {
			v = hire(level, s.bar, BARKEEP, null, false);
			if (v == null) {
				return;
			}
		}
		s.barkeep = v.getUUID();
		if (off(v)) {
			endBar(v, s);
			return;
		}
		Vec3 bar = Vec3.atBottomCenterOf(Construction.standable(level, s.bar, 1));
		switch (s.barJob) {
			case IDLE -> {
				if (!at(v, bar, 1.2)) {
					return;
				}
				v.getLookControl().setLookAt(house.getCenter().getX() + 0.5, house.getCenter().getY() + 1.0, house.getCenter().getZ() + 0.5);
				if (now - s.round < ROUND) {
					return;
				}
				s.round = now;
				Villager who = thirsty(level, house, now);
				if (who != null) {
					s.drinker = who.getUUID();
					s.barJob = Job.POUR;
					s.barAt = now;
				}
			}
			case POUR -> {
				v.getLookControl().setLookAt(s.bar.getX() + 0.5, s.bar.getY() + 0.6, s.bar.getZ() + 0.5);
				if (!at(v, bar, 1.2)) {
					return;
				}
				if (now - s.barAt < EVERY + 1) {
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, s.bar, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.7F, 0.9F);
				}
				level.sendParticles(ParticleTypes.FALLING_HONEY, s.bar.getX() + 0.5, s.bar.getY() + 1.0, s.bar.getZ() + 0.5, 1, 0.1, 0.0, 0.1, 0.0);
				if (now - s.barAt >= POUR) {
					v.setItemSlot(EquipmentSlot.OFFHAND, ale());
					s.barJob = Job.BRING;
					s.barAt = now;
				}
			}
			case BRING -> {
				if (s.drinker == null || !(level.getEntity(s.drinker) instanceof Villager d) || !d.isAlive() || !seated(d) || now - s.barAt > GIVE_UP) {
					endBar(v, s);
					return;
				}
				v.getLookControl().setLookAt(d, 30.0F, 30.0F);
				if (!at(v, d.position(), HAND)) {
					return;
				}
				v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
				HandedFood.eat(d, ale());
				DRANK.put(d.getUUID(), now);
				if (level.getRandom().nextInt(3) == 0) {
					Speech.say(level, v, Component.translatable("tavern.jaymoskingdoms.pour." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
				}
				endBar(v, s);
			}
			default -> endBar(v, s);
		}
	}

	private static void endBar(Villager v, Staff s) {
		v.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		s.drinker = null;
		s.barJob = Job.IDLE;
	}

	/** Someone sitting in the house who hasn't had a drink in a while. */
	private static @Nullable Villager thirsty(ServerLevel level, BoundingBox house, long now) {
		for (Villager d : level.getEntitiesOfClass(Villager.class, AABB.of(house), d -> d.isAlive() && !d.isBaby() && seated(d) && !HandedFood.eating(d))) {
			if (now - DRANK.getOrDefault(d.getUUID(), -DRINK_GAP * 2L) > DRINK_GAP) {
				return d;
			}
		}
		return null;
	}

	private static boolean seated(Villager d) {
		Entity seat = d.getVehicle();
		return seat != null && !(seat instanceof LivingEntity);
	}

	private static ItemStack ale() {
		Item ale = BuiltInRegistries.ITEM.getOptional(Identifier.parse("jaymoskitchen:ale")).orElse(Items.HONEY_BOTTLE);
		return new ItemStack(ale);
	}

	// ---- the pot-boy ---------------------------------------------------------------------------------------------------

	/**
	 * From the chef ({@link Taverns}): {@code dish} for {@code to}, sitting. True if the pot-boy or serving girl takes it to
	 * them (it's theirs then); false and the chef goes themselves.
	 */
	static boolean carry(ServerLevel level, BoundingBox house, Villager to, ItemStack dish) {
		Staff s = STAFF.get(house);
		if (s == null || s.potJob != Job.IDLE || s.potboy == null || !(level.getEntity(s.potboy) instanceof Villager v) || !v.isAlive() || off(v)) {
			return false;
		}
		s.eater = to.getUUID();
		s.dish = dish.copy();
		s.potJob = Job.CARRY;
		s.potAt = level.getGameTime();
		WorkScenes.drop(v);
		v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(dish.getItem()));
		return true;
	}

	private static void potboy(ServerLevel level, BoundingBox house, Staff s, long now) {
		BlockPos stove = Taverns.stoveOf(house);
		if (stove == null) {
			return;
		}
		Villager v = find(level, house, s.potboy, POTBOY);
		if (v == null) {
			// (a lad or a lass, grown or not)
			v = hire(level, stove, POTBOY, null, level.getRandom().nextBoolean());
			if (v == null) {
				return;
			}
		}
		s.potboy = v.getUUID();
		if (off(v)) {
			endPot(level, v, s, stove);
			return;
		}
		if (s.potJob == Job.IDLE) {
			at(v, Vec3.atBottomCenterOf(Construction.standable(level, stove, 2)), 2.0);
			return;
		}
		if (s.eater == null || !(level.getEntity(s.eater) instanceof Villager d) || !d.isAlive() || !seated(d) || now - s.potAt > GIVE_UP) {
			endPot(level, v, s, stove);
			return;
		}
		v.getLookControl().setLookAt(d, 30.0F, 30.0F);
		if (!at(v, d.position(), HAND)) {
			return;
		}
		v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		HandedFood.eat(d, s.dish);
		s.dish = ItemStack.EMPTY;
		if (level.getRandom().nextInt(3) == 0) {
			Speech.say(level, v, Component.translatable("tavern.jaymoskingdoms.dish." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
		}
		endPot(level, v, s, stove);
	}

	private static void endPot(ServerLevel level, Villager v, Staff s, BlockPos stove) {
		if (!s.dish.isEmpty()) {
			// (a plate nobody got goes back to the stores)
			ItemStack left = TownWork.bring(level, stove, s.dish);
			if (!left.isEmpty()) {
				v.spawnAtLocation(level, left);
			}
			s.dish = ItemStack.EMPTY;
		}
		if (WorkScenes.isMarked(v.getOffhandItem())) {
			v.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		s.eater = null;
		s.potJob = Job.IDLE;
	}

	// ---- the healer ------------------------------------------------------------------------------------------------------

	private static void healer(ServerLevel level, BoundingBox house, Staff s, long now) {
		TavernRooms.Found rooms = TavernRooms.of(level, house);
		BlockPos stand = rooms.at().get(TavernRooms.Room.INFIRMARY);
		if (stand == null) {
			return;
		}
		Villager v = find(level, house, s.healer, HEALER);
		if (v == null) {
			v = hire(level, stand, HEALER, Professions.HEALER, false);
			if (v == null) {
				return;
			}
		}
		s.healer = v.getUUID();
		if (off(v)) {
			s.patient = null;
			s.healJob = Job.IDLE;
			return;
		}
		if (s.healJob == Job.IDLE) {
			at(v, Vec3.atBottomCenterOf(Construction.standable(level, stand, 2)), 2.0);
			if (now - s.healAt < TEND) {
				return;
			}
			List<Villager> lying = TavernRooms.patients(level, house);
			if (!lying.isEmpty()) {
				s.patient = lying.get(level.getRandom().nextInt(lying.size())).getUUID();
				s.healJob = Job.TEND;
				s.healAt = now;
			}
			return;
		}
		if (s.patient == null || !(level.getEntity(s.patient) instanceof Villager p) || !p.isAlive() || !p.isSleeping() || now - s.healAt > GIVE_UP) {
			s.patient = null;
			s.healJob = Job.IDLE;
			s.healAt = now;
			return;
		}
		v.getLookControl().setLookAt(p, 30.0F, 30.0F);
		if (!at(v, p.position(), HAND)) {
			return;
		}
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.5F, 1.3F);
		level.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 0.8, p.getZ(), 2, 0.3, 0.2, 0.3, 0.0);
		if (level.getRandom().nextInt(2) == 0) {
			Speech.say(level, v, Component.translatable("tavern.jaymoskingdoms.tend." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
		}
		s.patient = null;
		s.healJob = Job.IDLE;
		s.healAt = now;
	}

	private static boolean at(Mob v, Vec3 to, double reach) {
		if (v.position().distanceToSqr(to) <= reach * reach) {
			v.getNavigation().stop();
			return true;
		}
		if (v.getNavigation().isDone()) {
			v.getNavigation().moveTo(to.x, to.y, to.z, WALK);
		}
		return false;
	}
}
