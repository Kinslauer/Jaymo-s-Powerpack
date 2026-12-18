package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01), of the taverns' adventurers: "hunt and bring back meat for the chef. they should bring the whole carcass,
 * and the chef should butcher it right there for everyone. they could even use the spit outside and have a grand gathering",
 * and "they should be served from the chef's tavern chests, and when they run low the chef can tell them to go get meat".
 * <p>
 * A tavern with a company ({@link Adventurers}) has a chef. They serve those who are sitting, out of the stores by their
 * stove and nothing else. When there isn't enough for everyone the chef sends one of the company to hunt ({@link Hunters}):
 * the body is brought whole to the yard, hung on the hook there and worked at; by day it's cut up for the stores, toward
 * evening it goes on the great spit whole, and at dusk the company comes out to sit round the fire and eat it.
 */
final class Taverns {
	static final int EVERY = 10, WATCHED = 64;
	/** Meals put by for each of them, under which someone goes hunting. No one is sent out after this time of day. */
	static final int ENOUGH = 2;
	static final long HUNT_TO = 10500L;
	/** A beast brought in from this time of day goes on the spit; the gathering's hours. */
	static final long SPIT_FROM = 8000L, GATHER_FROM = 11500L, GATHER_TO = 15000L;
	/** The supper bell's hour: from then the chef rings it once a day (at the yard fire instead when there's a roast). */
	static final long SUPPER = 11000L;
	/** One is served at most this often (ticks); a share off the spit this often. */
	static final int SERVED = 2400, SHARE = 60;
	static final double REACH = 2.4, HAND = 2.6, CARCASS = 12.0, GUEST = 6.0;
	static final int STROKES = 12, GIVE_UP = 900;
	/** The yard's fire: one already burning this near the house, else one laid this far out from it. */
	static final int YARD = 14, YARD_OFF = 4;
	static final float WALK = 0.55F;

	private enum Step { IDLE, FETCH, HOOK, WORK, SPIT, SERVE }

	private static final class Tavern {
		final String key;
		final BoundingBox house;
		final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> world;
		@Nullable BlockPos stove, fire, hook;
		boolean yardLooked;
		long stoveLooked = -10000L;
		@Nullable UUID chef;
		Step step = Step.IDLE;
		long stepAt;
		@Nullable Entity carcass;
		int strokes;
		@Nullable UUID serving;
		ItemStack dish = ItemStack.EMPTY;
		long told, shared, servedAt;
		final Set<UUID> guests = new HashSet<>();
		long guestsDay = -1L, belledDay = -1L;

		Tavern(String key, BoundingBox house, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> world) {
			this.key = key;
			this.house = house;
			this.world = world;
		}
	}

	private static final Map<String, Tavern> TAVERNS = new HashMap<>();
	private static final Map<UUID, Long> FED = new HashMap<>();
	/** Who has somewhere to be just now (the chef at work, those at the gathering): their brains wait. */
	private static final Set<UUID> BUSY = new HashSet<>(), GATHERED = new HashSet<>();

	private Taverns() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Taverns::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TAVERNS.clear();
			FED.clear();
			BUSY.clear();
			GATHERED.clear();
		});
	}

	/** From {@link Adventurers}: tavern {@code key} stands at {@code house} and has a company. */
	static void known(ServerLevel level, String key, BoundingBox house) {
		String id = level.dimension().identifier() + "/" + key;
		if (!TAVERNS.containsKey(id)) {
			// (a guild tavern grown round the old one, its kitchen somewhere new: the old one's record goes, HouseOrders)
			TAVERNS.values().removeIf(t -> {
				boolean within = t.world == level.dimension() && !t.house.equals(house) && house.isInside(t.house.minX(), t.house.minY(), t.house.minZ())
					&& house.isInside(t.house.maxX(), t.house.maxY(), t.house.maxZ());
				if (within) {
					release(level, t);
				}
				return within;
			});
		}
		TAVERNS.computeIfAbsent(id, k -> new Tavern(k, house, level.dimension()));
	}

	/** The stove of the tavern at {@code house}, as last looked for; null if none. */
	static @Nullable BlockPos stoveOf(BoundingBox house) {
		for (Tavern t : TAVERNS.values()) {
			if (t.house.equals(house)) {
				return t.stove;
			}
		}
		return null;
	}

	/** Whether {@code house} is a wayside inn's (its keeper does for it: no tavern staff). */
	static boolean inn(BoundingBox house) {
		for (Tavern t : TAVERNS.values()) {
			if (t.house.equals(house)) {
				return t.key.contains("/i");
			}
		}
		return false;
	}

	/** The houses of the taverns known in {@code level}. */
	static List<BoundingBox> houses(ServerLevel level) {
		List<BoundingBox> out = new ArrayList<>();
		for (Tavern t : TAVERNS.values()) {
			if (t.world == level.dimension()) {
				out.add(t.house);
			}
		}
		return out;
	}

	static boolean busy(Entity m) {
		return BUSY.contains(m.getUUID()) || GATHERED.contains(m.getUUID());
	}

	/** {@code m} isn't of the company any more. */
	static void forget(Mob m) {
		BUSY.remove(m.getUUID());
		GATHERED.remove(m.getUUID());
		FED.remove(m.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Tavern t : TAVERNS.values()) {
			ServerLevel level = server.getLevel(t.world);
			BlockPos mid = t.house.getCenter();
			if (level == null || !level.isPositionEntityTicking(mid) || level.getNearestPlayer(mid.getX(), mid.getY(), mid.getZ(), WATCHED, false) == null) {
				release(level, t);
				continue;
			}
			step(level, t, level.getGameTime(), Math.floorMod(level.getOverworldClockTime(), 24000L));
		}
	}

	/** Nobody is by to see it: everyone is let go of. */
	private static void release(@Nullable ServerLevel level, Tavern t) {
		if (t.chef != null && BUSY.remove(t.chef) && level != null && level.getEntity(t.chef) instanceof Villager chef) {
			idle(level, t, chef);
		}
		if (level != null && !GATHERED.isEmpty()) {
			for (Villager v : company(level, t)) {
				if (GATHERED.remove(v.getUUID())) {
					GroundSeats.standUp(v);
				}
			}
		}
	}

	private static List<Villager> company(ServerLevel level, Tavern t) {
		return level.getEntitiesOfClass(Villager.class, AABB.of(t.house).inflate(YARD + 6.0), v -> v.isAlive() && Adventurers.is(v) && !Downed.isDowned(v));
	}

	private static void step(ServerLevel level, Tavern t, long now, long time) {
		if (now - t.stoveLooked > 1200L) {
			t.stoveLooked = now;
			t.stove = stove(level, t.house);
		}
		Villager chef = chef(level, t, now);
		List<Villager> company = company(level, t);
		if (chef == null || t.stove == null || company.isEmpty()) {
			return;
		}
		if (!t.yardLooked) {
			t.yardLooked = true;
			t.fire = fire(level, t.house);
			t.hook = t.fire == null ? null : MeatHooks.ensure(level, t.fire);
		}
		gather(level, t, chef, company, now, time);
		supper(level, t, chef, company, now, time);
		if (chef.isSleeping() || Downed.isDowned(chef) || chef.getTarget() != null || Frights.scared(chef.getUUID()) || chef.getTradingPlayer() != null
			|| McaCompat.busy(chef)) {
			idle(level, t, chef);
			return;
		}
		switch (t.step) {
			case IDLE -> think(level, t, chef, company, now, time);
			case SERVE -> serve(level, t, chef, now);
			default -> carcass(level, t, chef, now, time);
		}
	}

	// ---- the chef --------------------------------------------------------------------------------------------------

	private static @Nullable Villager chef(ServerLevel level, Tavern t, long now) {
		if (t.chef != null && level.getEntity(t.chef) instanceof Villager v && v.isAlive() && Meals.cook(v)) {
			return v;
		}
		t.chef = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, AABB.of(t.house).inflate(12.0), v -> v.isAlive() && Meals.cook(v))) {
			t.chef = v.getUUID();
			return v;
		}
		// (a realm's tavern takes on its own, and an inn has its keeper: Meals, WaysideInns; a D&T tavern or a lodge hires one)
		if (t.stove == null || TownWork.realm(level, t.stove) != null || !t.key.contains("/s") && !t.key.contains("/g")) {
			return null;
		}
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(Construction.standable(level, t.stove, 2)), Professions.COOK, false);
		if (v == null) {
			return null;
		}
		v.setPersistenceRequired();
		v.setVillagerXp(Math.max(1, v.getVillagerXp()));
		v.setHomeTo(t.stove, 16);
		t.chef = v.getUUID();
		return v;
	}

	/** The chef's stove: the kitchen's if the house has one ({@link TavernRooms}), else a smoker before any other. */
	private static @Nullable BlockPos stove(ServerLevel level, BoundingBox house) {
		BlockPos kitchen = TavernRooms.of(level, house).at().get(TavernRooms.Room.KITCHEN);
		if (kitchen != null && !level.canSeeSky(kitchen.above())) {
			return kitchen;
		}
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (WorkScenes.isStove(s) && !level.canSeeSky(p.above()) && (best == null || s.is(Blocks.SMOKER) && !level.getBlockState(best).is(Blocks.SMOKER))) {
				best = p.immutable();
			}
		}
		return best;
	}

	private static void idle(ServerLevel level, Tavern t, Villager chef) {
		BUSY.remove(chef.getUUID());
		if (t.carcass != null && KitchenCompat.carrier(t.carcass) == chef) {
			KitchenCompat.throwAt(t.carcass, chef.position());
		}
		if (!t.dish.isEmpty()) {
			// (a plate nobody got goes back)
			ItemStack left = t.stove == null ? t.dish : TownWork.bring(level, t.stove, t.dish);
			if (!left.isEmpty()) {
				chef.spawnAtLocation(level, left);
			}
			t.dish = ItemStack.EMPTY;
		}
		if (WorkScenes.isMarked(chef.getOffhandItem())) {
			chef.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		t.carcass = null;
		t.serving = null;
		t.step = Step.IDLE;
	}

	private static void to(Tavern t, Step step, long now) {
		t.step = step;
		t.stepAt = now;
		t.strokes = 0;
	}

	private static boolean at(Villager v, Vec3 to, double reach) {
		if (v.position().distanceToSqr(to) <= reach * reach) {
			v.getNavigation().stop();
			return true;
		}
		if (v.getNavigation().isDone()) {
			v.getNavigation().moveTo(to.x, to.y, to.z, WALK);
		}
		return false;
	}

	private static void say(ServerLevel level, Mob m, String key) {
		Speech.say(level, m, Component.translatable("tavern.jaymoskingdoms." + key + "." + m.getRandom().nextInt(3)), Speech.WHITE, 16.0);
	}

	private static void think(ServerLevel level, Tavern t, Villager chef, List<Villager> company, long now, long time) {
		// a beast lying in the yard first
		Entity body = t.fire == null ? null : KitchenCompat.spitCarcassNear(level, Vec3.atCenterOf(t.fire), CARCASS);
		if (body != null && now - t.told > 100L) {
			t.carcass = body;
			BUSY.add(chef.getUUID());
			WorkScenes.drop(chef);
			to(t, Step.FETCH, now);
			return;
		}
		// someone sitting who hasn't eaten in a while
		if (now - t.servedAt > 100L && TownWork.meals(level, t.stove, false) > 0) {
			for (Villager v : company) {
				if (GroundSeats.sitting(v) && !HandedFood.eating(v) && !GATHERED.contains(v.getUUID()) && now - FED.getOrDefault(v.getUUID(), -SERVED * 2L) > SERVED) {
					t.dish = TownWork.serve(level, t.stove);
					if (t.dish.isEmpty()) {
						break;
					}
					// (the pot-boy or serving girl takes it, and the chef stays at the stove: TavernStaff)
					if (TavernStaff.carry(level, t.house, v, t.dish)) {
						t.dish = ItemStack.EMPTY;
						FED.put(v.getUUID(), now);
						t.servedAt = now;
						return;
					}
					t.serving = v.getUUID();
					BUSY.add(chef.getUUID());
					WorkScenes.drop(chef);
					if (chef.getOffhandItem().isEmpty()) {
						chef.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, WorkScenes.marked(t.dish.getItem()));
					}
					to(t, Step.SERVE, now);
					return;
				}
			}
		}
		// not enough for everyone: somebody goes for meat
		if (time < HUNT_TO && now - t.told > 1200L && t.fire != null && TownWork.meals(level, t.stove, true) < company.size() * ENOUGH) {
			t.told = now;
			Villager who = null;
			for (Villager v : company) {
				if (!Hunters.busy(v) && !Adventurers.brainStep(v) && !Adventurers.leaving(v) && (who == null || AdventurerClasses.level(v) > AdventurerClasses.level(who))) {
					who = v;
				}
			}
			if (who != null) {
				say(level, chef, "low");
				GroundSeats.standUp(who);
				// (no keeping to the house while they're out)
				who.clearHome();
				if (Hunters.send(level, t.key, t.house.getCenter(), t.fire, who, now)) {
					say(level, who, "going");
				} else {
					say(level, who, "none");
				}
			}
		}
	}

	private static void serve(ServerLevel level, Tavern t, Villager chef, long now) {
		if (t.serving == null || !(level.getEntity(t.serving) instanceof Villager v) || !v.isAlive() || !GroundSeats.sitting(v) || now - t.stepAt > 400L) {
			if (t.serving != null) {
				FED.put(t.serving, now - SERVED / 2);
			}
			idle(level, t, chef);
			return;
		}
		chef.getLookControl().setLookAt(v, 30.0F, 30.0F);
		if (!at(chef, v.position(), HAND)) {
			return;
		}
		chef.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		ItemStack dish = t.dish;
		t.dish = ItemStack.EMPTY;
		HandedFood.eat(v, dish);
		FED.put(v.getUUID(), now);
		t.servedAt = now;
		idle(level, t, chef);
	}

	// ---- the beast ---------------------------------------------------------------------------------------------------

	private static void carcass(ServerLevel level, Tavern t, Villager chef, long now, long time) {
		Entity body = t.carcass;
		if (body == null || body.isRemoved() || now - t.stepAt > GIVE_UP || t.fire == null
			|| KitchenCompat.carrier(body) != null && KitchenCompat.carrier(body) != chef) {
			t.told = now;
			idle(level, t, chef);
			return;
		}
		RandomSource random = level.getRandom();
		switch (t.step) {
			case FETCH -> {
				chef.getLookControl().setLookAt(body.getX(), body.getY() + 0.3, body.getZ());
				if (!at(chef, body.position(), REACH)) {
					return;
				}
				// skinned and gutted where it lies, then taken up
				if (!KitchenCompat.dressedWhole(body)) {
					if (stroke(level, t, chef, body.position(), random) < STROKES / 2) {
						return;
					}
					KitchenCompat.dressForSpit(body);
				}
				if (t.hook == null || !KitchenCompat.carry(body, chef)) {
					cutUp(level, t, chef, body);
					return;
				}
				say(level, chef, "beast");
				to(t, Step.HOOK, now);
			}
			case HOOK -> {
				BlockPos stand = MeatHooks.stand(level, t.hook);
				if (!at(chef, Vec3.atBottomCenterOf(stand), REACH)) {
					return;
				}
				if (!KitchenCompat.hangOn(body, t.hook)) {
					KitchenCompat.throwAt(body, chef.position());
					t.told = now;
					idle(level, t, chef);
					return;
				}
				level.playSound(null, t.hook, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
				to(t, Step.WORK, now);
			}
			case WORK -> {
				chef.getLookControl().setLookAt(t.hook.getX() + 0.5, t.hook.getY() - 0.5, t.hook.getZ() + 0.5);
				if (stroke(level, t, chef, Vec3.atCenterOf(t.hook).subtract(0.0, 0.8, 0.0), random) < STROKES) {
					return;
				}
				BlockEntity spit = KitchenSpits.at(level, t.fire.above());
				boolean evening = time >= SPIT_FROM && time < GATHER_TO && KitchenSpits.great() != null
					&& (spit == null ? level.getBlockState(t.fire.above()).isAir() : !KitchenSpits.roasting(spit));
				if (evening && KitchenCompat.carry(body, chef)) {
					to(t, Step.SPIT, now);
				} else {
					cutUp(level, t, chef, body);
				}
			}
			case SPIT -> {
				if (!at(chef, Vec3.atBottomCenterOf(Construction.standable(level, t.fire.relative(Direction.EAST, 1), 2)), REACH + 0.6)) {
					return;
				}
				BlockPos over = t.fire.above();
				BlockEntity spit = KitchenSpits.at(level, over);
				if (!KitchenSpits.isGreat(level, over) && (spit == null ? level.getBlockState(over).isAir() : !KitchenSpits.roasting(spit))) {
					level.setBlock(over, KitchenSpits.great().defaultBlockState(), Block.UPDATE_ALL);
					level.playSound(null, over, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
					return;
				}
				light(level, t.fire);
				if (spit == null || !KitchenSpits.skewerWhole(spit, body)) {
					KitchenCompat.throwAt(body, chef.position());
					t.told = now;
					idle(level, t, chef);
					return;
				}
				chef.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				say(level, chef, "spit");
				t.carcass = null;
				idle(level, t, chef);
			}
			default -> {
			}
		}
	}

	/** One of the chef's strokes a second at {@code where}: how many that makes. */
	private static int stroke(ServerLevel level, Tavern t, Villager chef, Vec3 where, RandomSource random) {
		if (level.getGameTime() % 20 < EVERY) {
			t.strokes++;
			chef.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, where.x, where.y, where.z, t.strokes % 2 == 0 ? SoundEvents.AXE_STRIP.value() : SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.6F,
				0.8F + random.nextFloat() * 0.3F);
			level.sendParticles(ParticleTypes.CRIT, where.x, where.y + 0.3, where.z, 4, 0.3, 0.3, 0.3, 0.05);
		}
		return t.strokes;
	}

	/** The beast is cut up there and then, its cuts into the stores by the stove. */
	private static void cutUp(ServerLevel level, Tavern t, Villager chef, Entity body) {
		if (KitchenCompat.carrier(body) == chef) {
			KitchenCompat.throwAt(body, chef.position());
		}
		List<ItemStack> cuts = KitchenCompat.butcherWhereLies(body);
		for (ItemStack piece : cuts) {
			ItemStack left = TownWork.bring(level, t.stove, piece);
			if (!left.isEmpty()) {
				chef.spawnAtLocation(level, left);
			}
		}
		// (one that can't be cut up is left be a while)
		t.told = level.getGameTime() + (cuts.isEmpty() ? 1200L : 0L);
		t.carcass = null;
		idle(level, t, chef);
	}

	// ---- the gathering -------------------------------------------------------------------------------------------------

	private static void gather(ServerLevel level, Tavern t, Villager chef, List<Villager> company, long now, long time) {
		BlockEntity spit = t.fire == null ? null : KitchenSpits.at(level, t.fire.above());
		boolean on = spit != null && KitchenSpits.roasting(spit) && time >= GATHER_FROM && time < GATHER_TO;
		if (!on) {
			for (Villager v : company) {
				if (GATHERED.remove(v.getUUID())) {
					GroundSeats.standUp(v);
				}
			}
			return;
		}
		long day = level.getOverworldClockTime() / 24000L;
		if (t.guestsDay != day) {
			t.guestsDay = day;
			t.guests.clear();
			// (the bell calls them out to the fire tonight)
			t.belledDay = day;
			chef.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			TavernSounds.bell(level, chef);
			say(level, chef, "gather");
		}
		int i = 0;
		for (Villager v : company) {
			i++;
			if (Hunters.busy(v) || Adventurers.fighting(v) || Adventurers.leaving(v)) {
				GATHERED.remove(v.getUUID());
				continue;
			}
			if (GATHERED.add(v.getUUID())) {
				GroundSeats.standUp(v);
			}
			if (GroundSeats.sitting(v)) {
				v.getLookControl().setLookAt(t.fire.getX() + 0.5, t.fire.getY() + 0.8, t.fire.getZ() + 0.5);
				continue;
			}
			Vec3 seat = Firesides.ringSeat(level, t.fire, i - 1, company.size());
			if (at(v, seat, 1.3)) {
				GroundSeats.sitDown(v, Vec3.atBottomCenterOf(t.fire));
			}
		}
		Adventurers.talkRound(level, t.fire, company, now);
		if (KitchenSpits.doneness(spit) < KitchenSpits.COOKED || now - t.shared < SHARE) {
			return;
		}
		t.shared = now;
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(t.fire, GUEST) && !t.guests.contains(p.getUUID())) {
				ItemStack share = KitchenSpits.tear(spit, level, chef);
				if (!share.isEmpty()) {
					t.guests.add(p.getUUID());
					say(level, chef, "guest");
					if (!p.getInventory().add(share)) {
						p.drop(share, false, net.minecraft.util.Prediction.SERVER_ONLY);
					}
				}
				return;
			}
		}
		List<Villager> hungry = new ArrayList<>(company);
		hungry.removeIf(v -> !GroundSeats.sitting(v) || HandedFood.eating(v) || now - FED.getOrDefault(v.getUUID(), -SERVED * 2L) < SERVED / 4);
		if (!hungry.isEmpty()) {
			Villager v = hungry.get(level.getRandom().nextInt(hungry.size()));
			ItemStack share = KitchenSpits.tear(spit, level, v);
			if (!share.isEmpty()) {
				FED.put(v.getUUID(), now);
				HandedFood.eat(v, share);
			}
		}
	}

	// ---- the supper bell ------------------------------------------------------------------------------------------------

	/**
	 * Andy's Taverns &amp; Adventurers pick h3: at supper the chef rings the bell and the company comes in to their seats, where
	 * they're served. With a roast on the spit it's rung at the gathering instead ({@link #gather}).
	 */
	private static void supper(ServerLevel level, Tavern t, Villager chef, List<Villager> company, long now, long time) {
		long day = level.getOverworldClockTime() / 24000L;
		if (t.belledDay == day || time < SUPPER || time >= GATHER_TO || chef.isSleeping() || Downed.isDowned(chef) || chef.getTarget() != null) {
			return;
		}
		BlockEntity spit = t.fire == null ? null : KitchenSpits.at(level, t.fire.above());
		if (spit != null && KitchenSpits.roasting(spit)) {
			return;
		}
		t.belledDay = day;
		chef.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		TavernSounds.bell(level, chef);
		say(level, chef, "supper");
		for (Villager v : company) {
			Adventurers.toTable(v, now);
		}
	}

	// ---- the yard ----------------------------------------------------------------------------------------------------

	private static void light(ServerLevel level, BlockPos fire) {
		BlockState s = level.getBlockState(fire);
		if (s.hasProperty(CampfireBlock.LIT) && !s.getValue(CampfireBlock.LIT)) {
			level.setBlock(fire, s.setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL);
		}
	}

	/** The fire in the yard: one out of doors by the house, else one laid on open ground a little off from it. Null with no room. */
	private static @Nullable BlockPos fire(ServerLevel level, BoundingBox house) {
		BlockPos best = null;
		BlockPos mid = house.getCenter();
		for (BlockPos p : BlockPos.betweenClosed(house.minX() - YARD, house.minY() - 2, house.minZ() - YARD, house.maxX() + YARD, house.minY() + 4, house.maxZ() + YARD)) {
			if (Loaded.made(level, p) && level.getBlockState(p).is(BlockTags.CAMPFIRES) && open(level, p) && (best == null || p.distSqr(mid) < best.distSqr(mid))) {
				best = p.immutable();
			}
		}
		if (best != null) {
			return best;
		}
		for (int r = YARD_OFF; r <= YARD; r++) {
			for (Direction out : Direction.Plane.HORIZONTAL) {
				BlockPos edge = mid.relative(out, (out.getAxis() == Direction.Axis.X ? house.getXSpan() : house.getZSpan()) / 2 + r);
				for (int along = -8; along <= 8; along += 2) {
					BlockPos p = edge.relative(out.getClockWise(), along);
					if (!Loaded.made(level, p)) {
						continue;
					}
					BlockPos at = Construction.standable(level, new BlockPos(p.getX(), house.minY() + 1, p.getZ()), 0);
					if (Math.abs(at.getY() - house.minY()) <= 3 && level.getBlockState(at).isAir() && open(level, at) && flat(level, at)) {
						level.setBlock(at, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
						level.playSound(null, at, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6F, 1.0F);
						return at.immutable();
					}
				}
			}
		}
		return null;
	}

	private static boolean open(ServerLevel level, BlockPos p) {
		return level.canSeeSky(p.above()) && (level.getBlockState(p.above()).isAir() || KitchenSpits.at(level, p.above()) != null);
	}

	/** Ground to sit on all round, and nobody's building or crops there. */
	private static boolean flat(ServerLevel level, BlockPos at) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos p = at.offset(dx, 0, dz);
				if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
					|| !level.getBlockState(p.below()).is(BlockTags.DIRT) && !level.getBlockState(p.below()).is(BlockTags.SAND)
						&& !level.getBlockState(p.below()).is(Blocks.DIRT_PATH) || Placed.any(level, p.below())) {
					return false;
				}
			}
		}
		return true;
	}
}
