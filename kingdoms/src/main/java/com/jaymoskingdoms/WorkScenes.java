package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Crude;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-21): "i want to be able to SEE the villagers doing their jobs". {@link Jobs} and {@link Meals} only had a
 * villager look at its workstation, swing an empty arm and puff a little smoke now and then; this is what you see instead,
 * while a player is near enough to see it ({@link #WATCHED}):
 * <ul>
 * <li><b>the tool of the trade in hand</b> at work: a smith's hammer, a butcher's cleaver, a cook's knife, a fletcher's
 * knife, a mason's pick, a librarian's book, and so on ({@link #tool}), worked at the workstation; put away when they stop;</li>
 * <li><b>the smith at the forge</b>: the furnace by their workstation lights while they heat the metal, then the hot ingot in
 * their tongs hand goes to the anvil and is hammered (the anvil rings, sparks fly), quenched in a water cauldron if there is
 * one (a hiss and steam), and set aside, and again;</li>
 * <li><b>the cook at the stove</b> ({@link #cook}, from {@link Meals#cookAt}): the raw food cut up at the counter, cooked at
 * the lit smoker (or furnace or fire), then set out on the counter as a dish you can see lying there a while; with
 * Kitchen, cut on its cutting board, rolled and cut on its sushi mat, tossed in its frying pan, and now and then a drink
 * poured at its keg or kettle and set out too (Andy's picks from Hands-On Delight: "npcs need to be visible doing these
 * too").</li>
 * </ul>
 * It is only shown while there is work: each batch is real goods out of the town's stores and back into them ({@link
 * TownWork}; the cook's are {@link Meals}'), so nothing comes from nowhere. A furnace is lit only while it is empty (nobody's smelting in it) and put out again after; the tools are only
 * put in an empty hand and taken back only if they are still there, and never dropped when a villager dies.
 */
public final class WorkScenes {
	/** How often the scenes move on (ticks); how near a player must be for a villager's work to be shown. */
	static final int EVERY = 5;
	static final double WATCHED = 48.0;
	/** One this near their workplace (blocks) and at nothing else in working hours is sent to it. */
	static final double TO_WORK = 64.0;
	/** How often an idle villager may take on a kitchen (ticks; {@link Kitchens}). */
	static final int HIRE_EVERY = 200;
	/** Starting work this near the workstation; the forge's furnace, anvil and water this near it. */
	static final double START_AT = Jobs.AT_SITE + 1.0;
	static final int FORGE_REACH = 6;
	/** The forge, in ticks: heating the metal, hammering it, quenching it, and a rest before the next piece (the least, and up to so much more). */
	static final int HEAT_TICKS = 160, HAMMER_TICKS = 220, QUENCH_TICKS = 40, REST_MIN = 60, REST_MORE = 120;
	/** A hammer blow every so many ticks. */
	static final int STRIKE_EVERY = 10;
	/** Any other trade: a stroke of its tool every so often (the least, and up to so much more). */
	static final int STROKE_MIN = 25, STROKE_MORE = 40;
	/**
	 * (t2) Andy's pace picks (2026-12-15): "Seen working at their trade's place (the swing and the sound at the forge, the field,
	 * the water, the counter), moving between its spots with purpose, not wandering round it". At each of its places this long
	 * and a bit (ticks); the most places, and how far from the workstation they're sought.
	 */
	static final int STATION_MIN = 160, STATION_MORE = 160, STATIONS_MOST = 3, STATION_REACH = 5;
	/** The cook, in ticks: cutting at the counter, cooking at the stove, setting the dish out, and a rest. */
	static final int PREP_TICKS = 120, COOK_TICKS = 200, SERVE_TICKS = 30, COOK_REST = 80;
	/** (Wok & Bowl) A toss of the wok every so many ticks (the least, and up to so much more); the steamer's lid lifted this long before the dish is done. */
	static final int TOSS_MIN = 14, TOSS_MORE = 10, LID_TICKS = 20;
	/** The food thrown up by a toss, and the steam puffed out from under the lid. */
	static final int TOSS_BITS = 6, PUFF = 14;
	/**
	 * (Kitchen, Andy's picks from Hands-On Delight) The knife cut that ends a sushi roll, this long before the rolling is
	 * done; a drink poured at the keg or kettle after a dish one time in so many; the pour starting this long after they get
	 * there, and done this long after.
	 */
	static final int SUSHI_CUT = 20, POUR_ONE_IN = 3, POUR_START = 10, POUR_TICKS = 40;
	/** The cook's stove and counter this near where the meals are handed over (inside {@link Meals#AT_KITCHEN}, so they stay at work). */
	static final int KITCHEN_REACH = 3;
	/** Dishes set out on one counter at most, and how long one lies there (ticks). */
	static final int PLATES = 3, PLATE_TICKS = 2400;
	static final float PLATE_SCALE = 0.45F;
	/** How near a spot counts as there; how long the walk to it may take before they make do where they are. */
	static final double ARRIVE = 1.4;
	static final int TRAVEL_TICKS = 160;
	/** How often (ticks) a villager whose walk to the spot ended short is sent on again (a search that fails is the dearest kind). */
	static final int ASK_EVERY = 20;
	static final double WALK = 0.5;
	/** A scene not moved on for this long (ticks) is over (the villager stopped work, left, or was unloaded). */
	static final int STALE = 40;
	/** The sparks off the anvil. */
	static final int SPARKS = 5;
	static final float SPARK_SCALE = 0.45F;

	private static final int TRADE = 0, HEAT = 1, HAMMER = 2, QUENCH = 3, REST = 4, PREP = 5, COOK = 6, SERVE = 7, COOK_RESTING = 8, POUR = 9;
	private static final String PLATE_TAG = "jaymoskingdoms.work_plate";
	/** Marks what the work put in a villager's hand, so it is taken back even after a restart broke the scene off. */
	private static final String MARK = "jaymoskingdoms_work";

	private static final class Scene {
		int phase;
		long since;
		long arrived = -1L;
		/** When they were last sent walking to {@link #stand} in this step, or -1 if not yet. */
		long asked = -1L;
		long touched;
		long next;
		int length;
		/** The block worked at just now and where to stand for it. */
		BlockPos at;
		BlockPos stand;
		/** The smith's furnace, anvil and water; the cook's stove and counter top. */
		@Nullable BlockPos furnace, anvil, water, stove, counter;
		/** What was put in their hands (taken back only if still there), and the furnace lit for the work. */
		@Nullable Item main, off;
		@Nullable BlockPos lit;
		Item raw = Items.BEEF, cooked = Items.COOKED_BEEF;
		/** (Wok & Bowl) The kitchen's wok and bamboo steamer, and whether this dish is tossed in the one or steamed in the other. */
		@Nullable BlockPos wok, steamer;
		boolean wokking, steaming;
		/**
		 * (Kitchen) The kitchen's cutting board, sushi mat, frying pan, and brewing keg or tea kettle; whether this dish is
		 * rolled on the mat or tossed in the pan; whether a drink was poured this round; what is carried to the counter now.
		 */
		@Nullable BlockPos board, mat, pan, tap;
		boolean sushi, tossing, poured;
		Item serving = Items.COOKED_BEEF;
		/**
		 * (t2) The places at their trade's place they go between (the workstation first), the one they're at, and when they move
		 * on; and whether it's only the place kept (nothing to work on just now: no goods, no work sound).
		 */
		List<BlockPos> stations = List.of();
		int station;
		long leaveAt = -1L;
		boolean tending;

		Scene(int phase, BlockPos at, BlockPos stand, long now) {
			this.phase = phase;
			this.at = at;
			this.stand = stand;
			this.since = now;
			this.touched = now;
		}
	}

	private record Plate(Display.ItemDisplay display, long gone) {
	}

	private static final Map<UUID, Scene> SCENES = new HashMap<>();
	/** The dishes out on each counter (by the stove's position), oldest first. */
	private static final Map<BlockPos, List<Plate>> PLATED = new HashMap<>();
	private static final Set<UUID> LIVE_PLATES = new HashSet<>();

	private WorkScenes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WorkScenes::tick);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			// the tools are the trade's, never loot
			if (entity instanceof Villager v && SCENES.containsKey(v.getUUID())) {
				end(v, SCENES.remove(v.getUUID()));
			}
			return true;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// what the work put in their hands, left there when the world was last shut, is put away
			if (entity instanceof Villager v && !SCENES.containsKey(v.getUUID())) {
				for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
					if (isMarked(v.getItemBySlot(slot))) {
						v.setItemSlot(slot, ItemStack.EMPTY);
					}
				}
			}
			// a dish left out when the world was last shut is cleared away
			if (entity instanceof Display.ItemDisplay && entity.entityTags().contains(PLATE_TAG) && !LIVE_PLATES.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerLevel level = Factions.level(server);
			for (Map.Entry<UUID, Scene> e : SCENES.entrySet()) {
				finish(server, e.getKey(), e.getValue());
			}
			SCENES.clear();
			for (List<Plate> plates : PLATED.values()) {
				for (Plate p : plates) {
					p.display().discard();
				}
			}
			PLATED.clear();
			LIVE_PLATES.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		boolean hours = t >= Jobs.WORK_FROM && t < Jobs.WORK_TO;
		if (hours) {
			// (a cook's hours are their own, longer: below) Andy (2026-12-01): "I havent seen a single butcher or blacksmith working": only a realm's own in the overworld, and
			// only the game's trades, had anything to show. Everyone with a workplace near a player now, wherever they live
			for (ServerLevel world : server.getAllLevels()) {
				Set<UUID> seen = new HashSet<>();
				for (net.minecraft.server.level.ServerPlayer player : world.players()) {
					for (Villager v : world.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WATCHED),
						v -> v.isAlive() && !v.isBaby() && (!Visitors.is(v) && !Envoys.is(v) || Meals.cook(v)))) {
						Holder<VillagerProfession> trade = v.getVillagerData().profession();
						// (the cook's scene is the kitchen's, from Meals; a guard's work is no workbench)
						if (now % HIRE_EVERY == 0) {
							Kitchens.hire(world, v, now);
						}
						if (seen.add(v.getUUID()) && trade.value() != Professions.COOK && !trade.is(VillagerProfession.NONE)
							&& !trade.is(VillagerProfession.NITWIT) && !Downed.isGuard(v)) {
							work(world, v, trade, now);
						}
					}
				}
			}
		}
		// cooks, wherever there's a stove (a realm's eateries' are Meals')
		if (t >= Meals.COOK_FROM && t < Meals.COOK_TO) {
			for (ServerLevel world : server.getAllLevels()) {
				Set<UUID> seen = new HashSet<>();
				for (net.minecraft.server.level.ServerPlayer player : world.players()) {
					for (Villager v : world.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WATCHED), v -> v.isAlive() && !v.isBaby() && Meals.cook(v))) {
						if (seen.add(v.getUUID()) && free(v)) {
							Kitchens.cook(world, v, now);
						}
					}
				}
			}
		}
		// a scene nobody moved on is over: tools put away, the furnace out
		for (Iterator<Map.Entry<UUID, Scene>> it = SCENES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Scene> e = it.next();
			if (now - e.getValue().touched > STALE) {
				finish(server, e.getKey(), e.getValue());
				it.remove();
			}
		}
		for (Iterator<List<Plate>> it = PLATED.values().iterator(); it.hasNext();) {
			List<Plate> plates = it.next();
			plates.removeIf(p -> {
				if (now >= p.gone() || p.display().isRemoved()) {
					p.display().discard();
					LIVE_PLATES.remove(p.display().getUUID());
					return true;
				}
				return false;
			});
			if (plates.isEmpty()) {
				it.remove();
			}
		}
	}

	/** {@code id}'s scene is over, whichever world they're in. */
	private static void finish(MinecraftServer server, UUID id, Scene s) {
		for (ServerLevel world : server.getAllLevels()) {
			if (world.getEntity(id) instanceof Villager v) {
				end(v, s);
				return;
			}
		}
		unlight(Factions.level(server), s);
	}

	/** Free to be seen at work: awake, not busy with anything else, not a settlement's worker (who has its own work). */
	private static boolean free(Villager v) {
		return !Frights.unsafeForWork(v) && !v.isSleeping() && Routines.idle(v) && v.getTradingPlayer() == null && !Whetting.working(v) && !SmithMending.working(v)
			&& !Meals.eating(v) && !Downed.isDowned(v) && !(v instanceof Worker w && w.role() >= 0) && !KitchenCompat.butchering(v);
	}

	/** {@code v} is called away from their work: the scene ends, their hands as they were. */
	static void drop(Villager v) {
		Scene s = SCENES.remove(v.getUUID());
		if (s != null) {
			end(v, s);
		}
	}

	/** {@code v} is seen at their work just now. */
	public static boolean working(Villager v) {
		return SCENES.containsKey(v.getUUID());
	}

	private static boolean watched(ServerLevel level, Villager v) {
		return level.hasNearbyAlivePlayer(v.getX(), v.getY(), v.getZ(), WATCHED);
	}

	/** One think of a tradesman at work by their workstation. */
	private static void work(ServerLevel level, Villager v, Holder<VillagerProfession> trade, long now) {
		Optional<GlobalPos> held = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
		Scene s = SCENES.get(v.getUUID());
		if (held == null || held.isEmpty() || held.get().dimension() != level.dimension() || !free(v) || !watched(level, v)) {
			return;
		}
		BlockPos site = held.get().pos();
		// (a butcher with no meat is out at the herd for some: Slaughter)
		if (trade.is(VillagerProfession.BUTCHER) && (Slaughter.busy(v) || TownWork.nothingToDo(v)) && !KitchenCompat.butchering(v)
			&& (Slaughter.busy(v) || v.position().distanceToSqr(Vec3.atCenterOf(site)) < TO_WORK * TO_WORK) && Slaughter.step(level, v, site, now)) {
			return;
		}
		if (EnchanterOrders.step(level, v, site, now)) {
			return;
		}
		// (Andy's smeltery picks j1, j2, j4) a round at the town's smeltery, or its cracks grouted by the mason
		if ((SmelteryWork.busy(v) || TownWork.nothingToDo(v)) && (SmelteryWork.step(level, v, site, now) || SmelteryWork.grout(level, v, site, now))) {
			return;
		}
		if ((SmithRecycling.busy(v) || TownWork.nothingToDo(v)) && SmithRecycling.step(level, v, site, now)) {
			return;
		}
		double far = s == null ? START_AT : FORGE_REACH + 2.0;
		if (v.position().distanceToSqr(Vec3.atCenterOf(site)) > far * far) {
			// (dawdling in working hours: off to work, unless they've somewhere to be already)
			if (s == null && !Routines.busy(v) && !TownWork.nothingToDo(v) && v.position().distanceToSqr(Vec3.atCenterOf(site)) < TO_WORK * TO_WORK
				&& !v.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
				// (to the spot kept for their trade by the job site, if the building marks one: Spots)
				BlockPos spot = Spots.workSpot(level, v, site, START_AT);
				BehaviorUtils.setWalkAndLookTargetMemories(v, spot != null ? spot : site, (float) WALK, spot != null ? 0 : 1);
			}
			return;
		}
		// (nothing to work on: no goods and no work sound, but (t2) the place kept, going between its spots, rather than
		// wandering round it: TownWork)
		boolean working = TownWork.working(level, v, trade, site);
		if (!working) {
			if (s != null && !s.tending) {
				drop(v);
				s = null;
			}
			if (s == null) {
				s = new Scene(TRADE, site, v.blockPosition(), now);
				s.arrived = now;
				s.next = now + STROKE_MIN + v.getRandom().nextInt(STROKE_MORE);
				s.tending = true;
				s.stations = stations(level, trade, site);
				SCENES.put(v.getUUID(), s);
			}
			s.touched = now;
			stroke(level, v, s, now);
			return;
		}
		if (s != null && s.tending) {
			drop(v);
			s = null;
		}
		if (trade.is(VillagerProfession.BUTCHER)) {
			// the meat cut up on the block, smoked, and set out
			cook(level, v, site, trade, now);
			return;
		}
		if (s == null) {
			s = begin(level, v, trade, site, now);
			SCENES.put(v.getUUID(), s);
			hold(v, s, EquipmentSlot.MAINHAND, tool(trade));
		}
		s.touched = now;
		keepTool(v, s, tool(trade));
		switch (s.phase) {
			case HEAT -> heat(level, v, s, now);
			case HAMMER -> hammer(level, v, s, now);
			case QUENCH -> quench(level, v, s, now);
			case REST -> rest(level, v, s, now);
			default -> stroke(level, v, s, now);
		}
	}

	/** A new scene: a smith with a furnace or an anvil by their workstation goes to the forge; anyone else works where they are. */
	private static Scene begin(ServerLevel level, Villager v, Holder<VillagerProfession> trade, BlockPos site, long now) {
		if (smith(trade)) {
			BlockPos furnace = nearest(level, site, FORGE_REACH, st -> st.is(Blocks.FURNACE) || st.is(Blocks.BLAST_FURNACE));
			BlockPos anvil = nearest(level, site, FORGE_REACH, st -> st.is(BlockTags.ANVIL));
			if (furnace != null || anvil != null) {
				BlockPos first = furnace != null ? furnace : anvil;
				Scene s = new Scene(furnace != null ? HEAT : HAMMER, first, stand(level, first, v), now);
				s.furnace = furnace;
				s.anvil = anvil != null ? anvil : site;
				s.water = nearest(level, site, FORGE_REACH, st -> st.is(Blocks.WATER_CAULDRON));
				if (furnace == null) {
					hold(v, s, EquipmentSlot.OFFHAND, hotIngot());
				}
				return s;
			}
		}
		Scene s = new Scene(TRADE, site, v.blockPosition(), now);
		s.arrived = now;
		s.next = now + STROKE_MIN + v.getRandom().nextInt(STROKE_MORE);
		s.stations = stations(level, trade, site);
		return s;
	}

	/**
	 * (t2) The places of {@code trade}'s work about {@code site}, the workstation first: a farmer's field, a fisher's water, a
	 * smith's furnace and anvil, anyone's chests, barrels and work blocks there; a few, picked at random.
	 */
	private static List<BlockPos> stations(ServerLevel level, Holder<VillagerProfession> trade, BlockPos site) {
		java.util.function.Predicate<BlockState> test;
		if (trade.is(VillagerProfession.FARMER)) {
			test = st -> st.is(Blocks.FARMLAND) || st.is(Blocks.COMPOSTER) || st.is(Blocks.HAY_BLOCK);
		} else if (trade.is(VillagerProfession.FISHERMAN)) {
			test = st -> st.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && st.getFluidState().isSource() || st.is(Blocks.BARREL);
		} else {
			test = st -> st.is(Blocks.CHEST) || st.is(Blocks.BARREL) || st.is(Blocks.CRAFTING_TABLE) || st.is(Blocks.FURNACE) || st.is(Blocks.SMOKER)
				|| st.is(Blocks.BLAST_FURNACE) || st.is(BlockTags.ANVIL) || st.is(Blocks.LECTERN) || st.is(Blocks.BOOKSHELF) || st.is(Blocks.CARTOGRAPHY_TABLE)
				|| st.is(Blocks.FLETCHING_TABLE) || st.is(Blocks.SMITHING_TABLE) || st.is(Blocks.GRINDSTONE) || st.is(Blocks.LOOM) || st.is(Blocks.STONECUTTER)
				|| st.is(Blocks.CAULDRON) || st.is(Blocks.WATER_CAULDRON) || st.is(Blocks.BREWING_STAND);
		}
		List<BlockPos> found = new ArrayList<>();
		BlockPos min = site.offset(-STATION_REACH, -2, -STATION_REACH), max = site.offset(STATION_REACH, 2, STATION_REACH);
		if (Loaded.made(level, min, max)) {
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				if (!p.equals(site) && test.test(level.getBlockState(p)) && (!trade.is(VillagerProfession.FISHERMAN)
					|| level.getBlockState(p).is(Blocks.BARREL) || level.getBlockState(p.above()).isAir())) {
					found.add(p.immutable());
				}
			}
		}
		java.util.Collections.shuffle(found, new java.util.Random(level.getRandom().nextLong()));
		List<BlockPos> out = new ArrayList<>(List.of(site));
		for (BlockPos p : found) {
			if (out.size() >= STATIONS_MOST) {
				break;
			}
			if (out.stream().allMatch(o -> o.distSqr(p) >= 4)) {
				out.add(p);
			}
		}
		return out;
	}

	// ---- any trade ---------------------------------------------------------------------------------------------------

	/**
	 * Their tool worked at the workstation: a stroke now and then, the trade's own sound with every few. (t2) A while at each
	 * of its places, then on to the next with purpose; only keeping the place (nothing to work on), slower and quiet.
	 */
	private static void stroke(ServerLevel level, Villager v, Scene s, long now) {
		RandomSource random = v.getRandom();
		if (s.stations.size() > 1 && s.leaveAt >= 0 && now >= s.leaveAt) {
			s.station = (s.station + 1) % s.stations.size();
			s.at = s.stations.get(s.station);
			s.stand = stand(level, s.at, v);
			s.leaveAt = -1L;
			next(level, v, s, TRADE, now);
		}
		if (!arrive(v, s, now)) {
			return;
		}
		if (s.leaveAt < 0) {
			s.leaveAt = now + STATION_MIN + random.nextInt(STATION_MORE);
		}
		Vec3 at = Vec3.atCenterOf(s.at);
		// (at it, not on the way: the walk to the workplace ended a block short and was begun again for ever)
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		v.getLookControl().setLookAt(at.x, at.y, at.z);
		if (now >= s.next) {
			s.next = now + (STROKE_MIN + random.nextInt(STROKE_MORE)) * (s.tending ? 2 : 1);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			if (!s.tending && random.nextInt(3) == 0) {
				v.playWorkSound();
			}
		}
	}

	// ---- the smith ---------------------------------------------------------------------------------------------------

	private static boolean smith(Holder<VillagerProfession> trade) {
		return trade.is(VillagerProfession.ARMORER) || trade.is(VillagerProfession.TOOLSMITH) || trade.is(VillagerProfession.WEAPONSMITH);
	}

	/** The metal in the fire: the furnace lit (if nobody's using it), its flames and crackle, the smith turning it now and then. */
	private static void heat(ServerLevel level, Villager v, Scene s, long now) {
		if (s.furnace == null || !level.getBlockState(s.furnace).hasProperty(AbstractFurnaceBlock.LIT)) {
			next(level, v, s, HAMMER, now);
			return;
		}
		if (!arrive(v, s, now)) {
			return;
		}
		Vec3 mouth = Vec3.atCenterOf(s.furnace);
		v.getLookControl().setLookAt(mouth.x, mouth.y, mouth.z);
		light(level, s, s.furnace);
		RandomSource random = v.getRandom();
		Vec3 front = Vec3.atCenterOf(s.furnace).add(Vec3.atLowerCornerOf(s.stand.subtract(s.furnace)).normalize().scale(0.55));
		if (random.nextInt(3) == 0) {
			level.sendParticles(ParticleTypes.FLAME, front.x, front.y - 0.1, front.z, 2, 0.12, 0.08, 0.12, 0.005);
		}
		if (random.nextInt(6) == 0) {
			level.playSound(null, s.furnace, level.getBlockState(s.furnace).is(Blocks.BLAST_FURNACE) ? SoundEvents.BLASTFURNACE_FIRE_CRACKLE
				: SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.8F, 1.0F);
		}
		if (random.nextInt(8) == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		if (now - s.arrived >= HEAT_TICKS) {
			unlight(level, s);
			hold(v, s, EquipmentSlot.OFFHAND, hotIngot());
			next(level, v, s, HAMMER, now);
		}
	}

	/** At the anvil: a hammer blow every {@link #STRIKE_EVERY} ticks, the anvil ringing and sparks off the metal. */
	private static void hammer(ServerLevel level, Villager v, Scene s, long now) {
		BlockPos anvil = s.anvil != null ? s.anvil : s.at;
		if (!s.at.equals(anvil)) {
			s.at = anvil;
			s.stand = stand(level, anvil, v);
		}
		if (!arrive(v, s, now)) {
			return;
		}
		Vec3 top = new Vec3(anvil.getX() + 0.5, anvil.getY() + 1.0, anvil.getZ() + 0.5);
		v.getLookControl().setLookAt(top.x, top.y, top.z);
		RandomSource random = v.getRandom();
		if (now >= s.next) {
			s.next = now + STRIKE_EVERY;
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, anvil, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35F, 0.85F + random.nextFloat() * 0.35F);
			Vec3 out = v.position().subtract(top);
			if (!PowersCompat.clashSparks(level, top, out, SPARKS, SPARK_SCALE)) {
				level.sendParticles(Fx.spark(0xFFB040, 0.3F), top.x, top.y, top.z, SPARKS, 0.15, 0.05, 0.15, 0.05);
			}
		}
		if (now - s.arrived >= HAMMER_TICKS) {
			next(level, v, s, s.water != null ? QUENCH : REST, now);
			if (s.water == null) {
				hold(v, s, EquipmentSlot.OFFHAND, Items.IRON_INGOT);
			}
		}
	}

	/** The worked piece into the water: a hiss and a cloud of steam, and it's cool. */
	private static void quench(ServerLevel level, Villager v, Scene s, long now) {
		if (s.water == null || !level.getBlockState(s.water).is(Blocks.WATER_CAULDRON)) {
			next(level, v, s, REST, now);
			return;
		}
		if (!s.at.equals(s.water)) {
			s.at = s.water;
			s.stand = stand(level, s.water, v);
		}
		if (!arrive(v, s, now)) {
			return;
		}
		Vec3 top = new Vec3(s.water.getX() + 0.5, s.water.getY() + 1.0, s.water.getZ() + 0.5);
		v.getLookControl().setLookAt(top.x, top.y - 0.3, top.z);
		if (now == s.arrived) {
			v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, s.water, SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.BLOCKS, 0.5F, 1.4F);
		}
		level.sendParticles(ParticleTypes.CLOUD, top.x, top.y, top.z, 2, 0.15, 0.05, 0.15, 0.02);
		if (now - s.arrived >= QUENCH_TICKS) {
			hold(v, s, EquipmentSlot.OFFHAND, Items.IRON_INGOT);
			next(level, v, s, REST, now);
		}
	}

	/** A breather, the finished piece looked over, and back to the fire. */
	private static void rest(ServerLevel level, Villager v, Scene s, long now) {
		if (s.arrived < 0) {
			s.arrived = now;
			s.length = REST_MIN + v.getRandom().nextInt(REST_MORE);
		}
		v.getNavigation().stop();
		if (now - s.arrived >= s.length) {
			hold(v, s, EquipmentSlot.OFFHAND, null);
			if (s.furnace != null) {
				s.at = s.furnace;
				s.stand = stand(level, s.furnace, v);
				next(level, v, s, HEAT, now);
			} else {
				hold(v, s, EquipmentSlot.OFFHAND, hotIngot());
				next(level, v, s, HAMMER, now);
			}
		}
	}

	// ---- the cook ----------------------------------------------------------------------------------------------------

	/**
	 * (From {@link Meals#cookAt}, the cook at work by {@code kitchen}, where an eatery's meals are handed over.) The food cut
	 * up at the counter, cooked at the stove, set out on the counter, and again.
	 */
	static boolean cook(ServerLevel level, Villager v, BlockPos kitchen, Holder<VillagerProfession> trade, long now) {
		// ((Andy's pick c2) a cook is at it all their working hours, whether or not anyone's by to see)
		Scene s = SCENES.get(v.getUUID());
		if (s == null) {
			BlockPos stove = isStove(level.getBlockState(kitchen)) ? kitchen : nearest(level, kitchen, KITCHEN_REACH, WorkScenes::isStove);
			BlockPos counter = nearest(level, kitchen, KITCHEN_REACH, st -> counterTop(st) && !isStove(st));
			if (counter != null && !level.getBlockState(counter.above()).isAir()) {
				counter = null;
			}
			if (counter == null && stove != null && level.getBlockState(stove.above()).isAir()) {
				// (no board to work on: the top of the stove)
				counter = stove;
			}
			BlockPos first = counter != null ? counter : stove != null ? stove : kitchen;
			s = new Scene(PREP, first, stand(level, first, v), now);
			s.stove = stove;
			s.counter = counter;
			s.wok = nearest(level, kitchen, KITCHEN_REACH, WorkScenes::isWok);
			s.steamer = nearest(level, kitchen, KITCHEN_REACH, WorkScenes::isSteamer);
			s.board = nearest(level, kitchen, KITCHEN_REACH, st -> is(st, "cutting_board"));
			s.mat = nearest(level, kitchen, KITCHEN_REACH, st -> is(st, "sushi_mat"));
			s.pan = nearest(level, kitchen, KITCHEN_REACH, st -> is(st, "frying_pan"));
			s.tap = nearest(level, kitchen, KITCHEN_REACH, st -> is(st, "brewing_keg") || is(st, "tea_kettle"));
			SCENES.put(v.getUUID(), s);
			pickDish(v, s);
			BlockPos cut = prepAt(s, kitchen);
			s.at = cut;
			s.stand = stand(level, cut, v);
			hold(v, s, EquipmentSlot.MAINHAND, tool(trade));
			hold(v, s, EquipmentSlot.OFFHAND, s.raw);
		}
		s.touched = now;
		boolean butcher = trade.is(VillagerProfession.BUTCHER);
		keepTool(v, s, tool(trade));
		RandomSource random = v.getRandom();
		switch (s.phase) {
			case PREP -> {
				if (!arrive(v, s, now)) {
					return true;
				}
				look(v, s.at, 1.0);
				if (now == s.arrived && (s.at.equals(s.counter) || s.at.equals(s.board) || s.at.equals(s.mat))) {
					// (the raw food lies on the board, or the mat, while it's cut or rolled)
					plate(level, s.at, s.at, s.raw, now - PLATE_TICKS + PREP_TICKS);
				}
				if (s.sushi && now - s.arrived == PREP_TICKS - SUSHI_CUT) {
					// ((Andy's pick) the roll ends with a cut of the knife)
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, s.at, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 0.6F, 1.5F);
					level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, new net.minecraft.world.item.ItemStackTemplate(s.cooked)),
						s.at.getX() + 0.5, top(level, s.at) + 0.1, s.at.getZ() + 0.5, 8, 0.12, 0.05, 0.12, 0.05);
					s.next = now + SUSHI_CUT;
				} else if (now >= s.next) {
					s.next = now + 12 + random.nextInt(8);
					level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, new net.minecraft.world.item.ItemStackTemplate(s.raw)),
						s.at.getX() + 0.5, top(level, s.at) + 0.1, s.at.getZ() + 0.5, 5, 0.12, 0.05, 0.12, 0.04);
					if (butcher) {
						level.playSound(null, s.at, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 0.5F, 0.7F + random.nextFloat() * 0.2F);
					}
					// (the mat rolled with both hands; the knife at anything else)
					v.swing(s.sushi ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, s.at, s.sushi ? SoundEvents.BAMBOO_WOOD_HIT : SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.4F, 1.3F + random.nextFloat() * 0.3F);
				}
				if (now - s.arrived >= PREP_TICKS && s.sushi) {
					// (sushi isn't cooked: the cut roll goes straight to the counter)
					s.serving = s.cooked;
					hold(v, s, EquipmentSlot.OFFHAND, s.cooked);
					BlockPos to = s.counter != null ? s.counter : s.at;
					s.at = to;
					s.stand = stand(level, to, v);
					next(level, v, s, SERVE, now);
				} else if (now - s.arrived >= PREP_TICKS) {
					BlockPos heat = s.steaming ? s.steamer : s.wokking ? s.wok : s.tossing ? s.pan : s.stove;
					if (heat != null) {
						s.at = heat;
						s.stand = stand(level, heat, v);
					}
					if (s.wokking) {
						// the wooden spoon for the wok in place of the knife
						hold(v, s, EquipmentSlot.MAINHAND, spoon());
					}
					next(level, v, s, COOK, now);
				}
			}
			case COOK -> {
				if (!arrive(v, s, now)) {
					return true;
				}
				look(v, s.at, 0.6);
				if (s.tossing && now == s.arrived) {
					// ((Andy's pick) the food you can see in the pan while it fries)
					plate(level, s.at, s.at, s.raw, now - PLATE_TICKS + COOK_TICKS);
				}
				if (s.wokking || s.steaming) {
					wokWork(level, v, s, now, random);
				} else if (s.tossing) {
					panWork(level, v, s, now, random);
				} else if (s.stove != null) {
					light(level, s, s.stove);
					// ((Andy's pick c3) smoke out of the roof while it cooks)
					if (random.nextInt(3) == 0) {
						Chimneys.smoke(level, s.stove);
					}
					if (random.nextBoolean()) {
						level.sendParticles(ParticleTypes.SMOKE, s.stove.getX() + 0.5, s.stove.getY() + 1.1, s.stove.getZ() + 0.5, 2, 0.15, 0.05, 0.15, 0.01);
					}
					if (random.nextInt(5) == 0) {
						level.playSound(null, s.stove, random.nextBoolean() ? SoundEvents.SMOKER_SMOKE : SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.6F, 1.0F);
					}
				}
				if (random.nextInt(10) == 0) {
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
				}
				if (now - s.arrived >= COOK_TICKS) {
					unlight(level, s);
					if (s.wokking) {
						hold(v, s, EquipmentSlot.MAINHAND, tool(trade));
					}
					s.serving = s.cooked;
					hold(v, s, EquipmentSlot.OFFHAND, s.cooked);
					if (s.counter != null) {
						s.at = s.counter;
						s.stand = stand(level, s.counter, v);
					}
					next(level, v, s, SERVE, now);
				}
			}
			case SERVE -> {
				if (!arrive(v, s, now)) {
					return true;
				}
				look(v, s.at, 1.0);
				if (now == s.arrived) {
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					if (s.counter != null) {
						plate(level, s.stove != null ? s.stove : kitchen, s.counter, s.serving, now);
					}
					hold(v, s, EquipmentSlot.OFFHAND, null);
				}
				if (now - s.arrived >= SERVE_TICKS) {
					if (s.tap != null && !s.poured && random.nextInt(POUR_ONE_IN) == 0) {
						// ((Andy's pick) now and then a drink poured to go with it)
						s.poured = true;
						s.at = s.tap;
						s.stand = stand(level, s.tap, v);
						hold(v, s, EquipmentSlot.OFFHAND, Items.GLASS_BOTTLE);
						next(level, v, s, POUR, now);
					} else {
						next(level, v, s, COOK_RESTING, now);
					}
				}
			}
			case POUR -> {
				if (!arrive(v, s, now)) {
					return true;
				}
				look(v, s.at, 0.8);
				long in = now - s.arrived;
				boolean kettle = is(level.getBlockState(s.at), "tea_kettle");
				if (in == POUR_START) {
					v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, s.at, kettle ? SoundEvents.BOTTLE_FILL : SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.7F, kettle ? 1.2F : 1.0F);
				}
				if (in >= POUR_START && in < POUR_TICKS && now >= s.next) {
					s.next = now + 4;
					level.sendParticles(kettle ? ParticleTypes.FALLING_WATER : ParticleTypes.FALLING_HONEY,
						s.at.getX() + 0.5, s.at.getY() + 0.6, s.at.getZ() + 0.5, 2, 0.06, 0.02, 0.06, 0.0);
				}
				if (in >= POUR_TICKS) {
					s.serving = kettle ? item("jaymoskitchen:tea", Items.POTION) : item("jaymoskitchen:ale", Items.HONEY_BOTTLE);
					hold(v, s, EquipmentSlot.OFFHAND, s.serving);
					BlockPos to = s.counter != null ? s.counter : s.at;
					s.at = to;
					s.stand = stand(level, to, v);
					next(level, v, s, SERVE, now);
				}
			}
			default -> {
				if (s.arrived < 0) {
					s.arrived = now;
				}
				if (now - s.arrived >= COOK_REST) {
					pickDish(v, s);
					s.poured = false;
					hold(v, s, EquipmentSlot.OFFHAND, s.raw);
					BlockPos first = prepAt(s, kitchen);
					s.at = first;
					s.stand = stand(level, first, v);
					next(level, v, s, PREP, now);
				}
			}
		}
		return true;
	}

	static boolean isStove(BlockState st) {
		return st.is(Hearthstead.STOVES) || st.is(Meals.HEAT) && !st.is(Blocks.LAVA) && !st.is(BlockTags.FIRE) && !st.is(Blocks.MAGMA_BLOCK)
			&& !st.is(Blocks.BLAST_FURNACE) && !(st.getBlock() instanceof CampfireBlock) || st.is(Blocks.SMOKER) || st.is(Blocks.FURNACE) || st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT);
	}

	/** A counter to set a dish on: the top of a raised slab or a full table-high block (a barrel's lid will do). */
	static boolean counterTop(BlockState st) {
		return st.getBlock() instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.TOP || st.is(Blocks.BARREL) || st.is(Blocks.CRAFTING_TABLE)
			|| st.is(BUTCHER_BLOCKS) || Hearthstead.is(st, "kitchen_counter") || Hearthstead.TABLES.contains(String.valueOf(Hearthstead.name(st)));
	}

	/** Kitchen's butcher blocks, by tag; empty without Kitchen. */
	private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> BUTCHER_BLOCKS = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.BLOCK, Identifier.fromNamespaceAndPath("jaymoskitchen", "butcher_blocks"));

	static Item cleaver() {
		return item("jaymospowers:iron_cleaver", Items.IRON_AXE);
	}

	/** What they work next: what the batch they're at is made of ({@link TownWork#dish}), else a joint of beef. */
	private static void pickDish(Villager v, Scene s) {
		Item[] dish = TownWork.dish(v);
		s.raw = dish != null ? dish[0] : Items.BEEF;
		s.cooked = dish != null ? dish[1] : Items.COOKED_BEEF;
		// (Wok & Bowl) buns and rice are steamed where there's a steamer, the rest of the wok's dishes tossed in the wok
		boolean wokDish = WokKitchens.wokDish(s.cooked);
		s.steaming = wokDish && WokKitchens.steamed(s.cooked) && s.steamer != null;
		s.wokking = wokDish && !s.steaming && s.wok != null;
		// (Kitchen) its rolls and rice balls rolled on the mat; anything else that isn't the wok's tossed in a frying pan
		Identifier id = BuiltInRegistries.ITEM.getKey(s.cooked);
		s.sushi = !wokDish && s.mat != null && id.getNamespace().equals(KitchenCompat.MOD)
			&& (id.getPath().endsWith("_roll") || id.getPath().equals("rice_ball"));
		s.tossing = !wokDish && !s.sushi && s.pan != null;
	}

	/** Where the food is made ready: the sushi mat for a roll, else the cutting board, else the counter (or the stove). */
	private static BlockPos prepAt(Scene s, BlockPos kitchen) {
		if (s.sushi && s.mat != null) {
			return s.mat;
		}
		if (s.board != null) {
			return s.board;
		}
		return s.counter != null ? s.counter : s.stove != null ? s.stove : kitchen;
	}

	/**
	 * (Kitchen, Andy's pick) The cook at the frying pan: tossed every so often, the food thrown up out of it and caught,
	 * with the clank of the pan and a sizzle.
	 */
	private static void panWork(ServerLevel level, Villager v, Scene s, long now, RandomSource random) {
		BlockPos at = s.at;
		double x = at.getX() + 0.5, y = top(level, at), z = at.getZ() + 0.5;
		if (random.nextInt(5) == 0) {
			level.sendParticles(ParticleTypes.SMOKE, x, y + 0.1, z, 1, 0.12, 0.02, 0.12, 0.01);
		}
		if (now < s.next) {
			return;
		}
		s.next = now + TOSS_MIN + random.nextInt(TOSS_MORE);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		net.minecraft.core.particles.ItemParticleOption bits = new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM,
			new net.minecraft.world.item.ItemStackTemplate(s.raw));
		for (int i = 0; i < TOSS_BITS / 2; i++) {
			level.sendParticles(bits, x, y + 0.05, z, 0, (random.nextDouble() - 0.5) * 0.08, 0.22 + random.nextDouble() * 0.1,
				(random.nextDouble() - 0.5) * 0.08, 1.0);
		}
		level.playSound(null, at, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.5F, 1.4F);
		level.playSound(null, at, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.6F, 1.3F);
	}

	/** The height of the top of the block at {@code pos} (a board or a pan is low), just above it. */
	private static double top(ServerLevel level, BlockPos pos) {
		net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
		return pos.getY() + (shape.isEmpty() ? 1.0 : shape.max(Direction.Axis.Y)) + 0.02;
	}

	/**
	 * (Wok & Bowl) The cook at the wok or the steamer: the wok tossed every so often, the food thrown up out of it in a
	 * burst of flame and a sizzle; the steamer breathing steam, and near the end its lid lifted in a puff of it.
	 */
	private static void wokWork(ServerLevel level, Villager v, Scene s, long now, RandomSource random) {
		BlockPos at = s.at;
		double x = at.getX() + 0.5, y = at.getY() + 0.45, z = at.getZ() + 0.5;
		if (s.wokking) {
			if (random.nextInt(6) == 0) {
				level.sendParticles(ParticleTypes.SMOKE, x, y + 0.2, z, 1, 0.15, 0.02, 0.15, 0.01);
			}
			if (now < s.next) {
				return;
			}
			s.next = now + TOSS_MIN + random.nextInt(TOSS_MORE);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			// each bit thrown up on its own way (a count of 0 makes the offsets its speed)
			net.minecraft.core.particles.ItemParticleOption bits = new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM,
				new net.minecraft.world.item.ItemStackTemplate(s.raw));
			for (int i = 0; i < TOSS_BITS; i++) {
				level.sendParticles(bits, x, y + 0.1, z, 0, (random.nextDouble() - 0.5) * 0.12, 0.3 + random.nextDouble() * 0.15,
					(random.nextDouble() - 0.5) * 0.12, 1.0);
			}
			level.sendParticles(ParticleTypes.FLAME, x, y + 0.15, z, 4 + random.nextInt(4), 0.2, 0.05, 0.2, 0.03);
			level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.25F, 1.6F + random.nextFloat() * 0.3F);
			level.playSound(null, at, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.7F, 1.2F);
			return;
		}
		if (random.nextInt(3) == 0) {
			level.sendParticles(ParticleTypes.CLOUD, x, at.getY() + 0.9, z, 1, 0.12, 0.02, 0.12, 0.005);
		}
		if (now - s.arrived == COOK_TICKS - LID_TICKS) {
			// the lid lifted on the done dish
			v.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(ParticleTypes.CLOUD, x, at.getY() + 1.0, z, PUFF, 0.2, 0.1, 0.2, 0.04);
			level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.9F);
			level.playSound(null, at, SoundEvents.BAMBOO_WOOD_HIT, SoundSource.BLOCKS, 0.5F, 1.2F);
		}
	}

	/** Kitchen's wok, or Kitchen's bamboo steamer. */
	static boolean isWok(BlockState st) {
		return is(st, "wok");
	}

	static boolean isSteamer(BlockState st) {
		return is(st, "bamboo_steamer");
	}

	private static boolean is(BlockState st, String kitchenId) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(st.getBlock());
		return id.getNamespace().equals(KitchenCompat.MOD) && id.getPath().equals(kitchenId);
	}

	/** Kitchen's wooden spoon, for the wok (a stick without Kitchen). */
	static Item spoon() {
		return item("jaymoskitchen:wooden_spoon", Items.STICK);
	}

	/**
	 * (Wok & Bowl, Jade) What a cook in the middle of their scene is at: {@code wok} tossing it, {@code steaming} at the
	 * steamer, else null (plain cooking).
	 */
	static @Nullable String cookingAt(Villager v) {
		Scene s = SCENES.get(v.getUUID());
		if (s == null || s.phase != COOK) {
			return null;
		}
		return s.wokking ? "wok" : s.steaming ? "steaming" : null;
	}

	/** The dish lying on the counter at {@code counter} for a while; the oldest taken away when there are {@link #PLATES}. */
	private static void plate(ServerLevel level, BlockPos kitchen, BlockPos counter, Item dish, long now) {
		Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (display == null) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), new ItemStack(dish))
			.result().ifPresent(item -> tag.put("item", item));
		tag.putString("item_display", "fixed");
		CompoundTag transform = new CompoundTag();
		transform.put("translation", floats(0.0F, 0.0F, 0.0F));
		// lying flat on the board
		transform.put("left_rotation", floats(-0.70710677F, 0.0F, 0.0F, 0.70710677F));
		transform.put("scale", floats(PLATE_SCALE, PLATE_SCALE, PLATE_SCALE));
		transform.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
		tag.put("transformation", transform);
		display.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		display.addTag(PLATE_TAG);
		RandomSource random = level.getRandom();
		double x = counter.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
		double z = counter.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
		display.snapTo(x, top(level, counter), z, random.nextFloat() * 360.0F, 0.0F);
		if (!level.addFreshEntity(display)) {
			return;
		}
		LIVE_PLATES.add(display.getUUID());
		List<Plate> plates = PLATED.computeIfAbsent(kitchen.immutable(), k -> new ArrayList<>());
		plates.add(new Plate(display, now + PLATE_TICKS));
		while (plates.size() > PLATES) {
			Plate old = plates.removeFirst();
			old.display().discard();
			LIVE_PLATES.remove(old.display().getUUID());
		}
		level.playSound(null, counter, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.4F, 1.4F);
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float value : values) {
			list.add(FloatTag.valueOf(value));
		}
		return list;
	}

	// ---- shared ------------------------------------------------------------------------------------------------------

	/** The tool of each trade (null for one with no scene here: a nitwit, an unemployed villager, a settlement's own workers). */
	static @Nullable Item tool(Holder<VillagerProfession> trade) {
		// ((Andy's pick w3) Homesteads' five: an axe, a skinning knife, a honey bottle, a gold pan, a basket)
		HomesteadTrades homestead = HomesteadTrades.of(trade);
		if (homestead != null) {
			return homestead.tool();
		}
		VillagerProfession p = trade.value();
		if (p == Professions.COOK) {
			return item("jaymoskitchen:iron_knife", Items.WOODEN_SHOVEL);
		}
		if (smith(trade)) {
			return item("jaymospowers:steel_smithing_hammer", Items.IRON_PICKAXE);
		}
		if (trade.is(VillagerProfession.BUTCHER)) {
			return item("jaymospowers:iron_cleaver", Items.IRON_AXE);
		}
		if (trade.is(VillagerProfession.FLETCHER)) {
			return item("jaymoskitchen:flint_knife", Items.FLINT);
		}
		if (trade.is(VillagerProfession.MASON)) {
			return Items.IRON_PICKAXE;
		}
		if (trade.is(VillagerProfession.LIBRARIAN)) {
			return Items.BOOK;
		}
		if (trade.is(VillagerProfession.CARTOGRAPHER)) {
			return Items.MAP;
		}
		if (trade.is(VillagerProfession.CLERIC)) {
			return Items.GLASS_BOTTLE;
		}
		if (trade.is(VillagerProfession.FARMER)) {
			return Items.IRON_HOE;
		}
		if (trade.is(VillagerProfession.FISHERMAN)) {
			return Items.FISHING_ROD;
		}
		if (trade.is(VillagerProfession.SHEPHERD)) {
			return Items.SHEARS;
		}
		if (trade.is(VillagerProfession.LEATHERWORKER)) {
			return Items.LEATHER;
		}
		return null;
	}

	/** (w3) The bubble over one of Homesteads' trades at work: their tool ({@link HomesteadTrades#toolOfBubble}); 0 for anyone else. */
	static byte bubble(Villager v) {
		HomesteadTrades t = working(v) ? HomesteadTrades.of(v) : null;
		return t == null ? 0 : (byte)(HomesteadTrades.WORK_BUBBLES + t.ordinal());
	}

	/** One of {@code item}, marked as the work's (see {@link #MARK}). */
	public static ItemStack marked(Item item) {
		ItemStack stack = new ItemStack(item);
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(MARK, true);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	public static boolean isMarked(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(MARK, false);
	}

	private static Item hotIngot() {
		return item("jaymospowers:hot_ingot", Items.IRON_INGOT);
	}

	private static Item item(String id, Item fallback) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? fallback : BuiltInRegistries.ITEM.getOptional(key).orElse(fallback);
	}

	/**
	 * Puts {@code item} in {@code v}'s hand for the work (null takes back what was put there). Only into an empty hand, and
	 * only what is still the work's comes back out, so nothing of theirs is ever lost.
	 */
	private static void hold(Villager v, Scene s, EquipmentSlot slot, @Nullable Item item) {
		boolean main = slot == EquipmentSlot.MAINHAND;
		Item had = main ? s.main : s.off;
		if (had != null && Crude.is(v.getItemBySlot(slot), had)) {
			v.setItemSlot(slot, ItemStack.EMPTY);
		}
		Item put = null;
		if (item != null && v.getItemBySlot(slot).isEmpty()) {
			v.setItemSlot(slot, marked(item));
			put = item;
		}
		if (main) {
			s.main = put;
		} else {
			s.off = put;
		}
	}

	/** The tool back in an emptied hand (a villager showing a player its wares lays it down, and picks it up after). */
	private static void keepTool(Villager v, Scene s, @Nullable Item tool) {
		if (tool != null && v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, marked(tool));
			s.main = tool;
		}
	}

	/** The scene's over: hands as they were, the furnace out. */
	private static void end(Villager v, Scene s) {
		hold(v, s, EquipmentSlot.MAINHAND, null);
		hold(v, s, EquipmentSlot.OFFHAND, null);
		if (v.level() instanceof ServerLevel level) {
			unlight(level, s);
		}
	}

	/** Lights an idle furnace or smoker for the work (one with nothing in it, so nobody's smelting is touched). */
	private static void light(ServerLevel level, Scene s, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (s.lit != null || !state.hasProperty(AbstractFurnaceBlock.LIT) || state.getValue(AbstractFurnaceBlock.LIT) || !idleFurnace(level, pos)) {
			return;
		}
		level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, true), 3);
		s.lit = pos.immutable();
	}

	/** Puts out the furnace the work lit, if it's still idle (a player's fuel since then keeps it burning its own way). */
	private static void unlight(ServerLevel level, Scene s) {
		if (s.lit == null) {
			return;
		}
		BlockPos pos = s.lit;
		s.lit = null;
		if (!Loaded.made(level, pos)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT) && idleFurnace(level, pos)) {
			level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, false), 3);
		}
	}

	private static boolean idleFurnace(ServerLevel level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof Container c && c.getItem(0).isEmpty() && c.getItem(1).isEmpty();
	}

	/** The next step of the work, walking to it first. */
	private static void next(ServerLevel level, Villager v, Scene s, int phase, long now) {
		s.phase = phase;
		s.since = now;
		s.arrived = -1L;
		s.asked = -1L;
		s.next = now;
	}

	/** True once {@code v} stands where the step is worked (or has tried long enough and makes do there). */
	private static boolean arrive(Villager v, Scene s, long now) {
		if (s.arrived >= 0) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
			return true;
		}
		boolean there = v.position().distanceToSqr(Vec3.atBottomCenterOf(s.stand)) <= ARRIVE * ARRIVE;
		// (the walk sent this step ended and the game found no way there: they make do where they stand)
		boolean noWay = s.asked >= 0 && now > s.asked && v.getNavigation().isDone()
			&& v.getBrain().hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
		if (there || noWay || now - s.since > TRAVEL_TICKS) {
			s.arrived = now;
			s.next = now;
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			v.getNavigation().stop();
			return true;
		}
		if (v.getNavigation().isDone() && (s.asked < 0 || now - s.asked >= ASK_EVERY)) {
			// (an old "no way there" isn't this walk's: only a failure of this one makes them make do)
			v.getBrain().eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
			BehaviorUtils.setWalkAndLookTargetMemories(v, s.stand, (float) WALK, 0);
			s.asked = now;
		}
		return false;
	}

	private static void look(Villager v, BlockPos at, double up) {
		v.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + up, at.getZ() + 0.5);
	}

	/** Where to stand to work {@code block}: in front of it if it faces a way, else the nearest open spot beside it. */
	private static BlockPos stand(ServerLevel level, BlockPos block, Villager v) {
		BlockState state = level.getBlockState(block);
		if (state.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) {
			BlockPos front = block.relative(state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING));
			if (open(level, front)) {
				return front;
			}
		}
		// the open side nearest them (a cook stays on the kitchen side of the counter)
		BlockPos best = null;
		for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos beside = block.relative(side);
			if (open(level, beside) && (best == null || beside.distSqr(v.blockPosition()) < best.distSqr(v.blockPosition()))) {
				best = beside;
			}
		}
		return best != null ? best : Construction.standable(level, block, 2);
	}

	private static boolean open(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
			&& !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	private static @Nullable BlockPos nearest(ServerLevel level, BlockPos around, int reach, java.util.function.Predicate<BlockState> test) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(around.offset(-reach, -2, -reach), around.offset(reach, 2, reach))) {
			if (test.test(level.getBlockState(p))) {
				double d = p.distSqr(around);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}
}
