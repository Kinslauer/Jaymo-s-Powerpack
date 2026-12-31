package com.jaymoskingdoms;

import java.util.List;
import java.util.Optional;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (0.5.5) A settlement's villagers at work. One without a trade is sent to a free job site in one of the settlement's
 * own buildings (its smithy, mason's yard, farm, stall, stable...), and takes that trade. By day, one at its job site
 * is seen working there (its trade's sound, smoke from a forge) and turns what's in the storehouse into goods: smiths
 * forge the town's working tools ({@link ToolGrades}), make a steel realm's steel ({@link SteelRealms}) and smelt the miners' raw ore with coal, the butcher cooks the farmer's meat, the mason cuts spare cobblestone into
 * bricks, the fletcher makes arrows, the fisherman fishes the water by their barrel (none near, no fish), and a farmer hands over the harvest it doesn't need.
 */
public final class Jobs {
	/** How often the villagers are looked over (ticks). */
	static final int CHECK_TICKS = 100;
	/** Working hours (time of day; vanilla villagers work from about 2000 to 9000). */
	public static final long WORK_FROM = 2000L, WORK_TO = 9000L;
	/** How near its job site a villager counts as at work. */
	static final double AT_SITE = 3.0;
	/** How far a villager without a trade is sent for a job site. */
	static final int SITE_RANGE = 96;
	/** A batch: raw ore smelted (with one coal), meat cooked, cobblestone cut (a fisherman lands his fish one at a time: Anglers). */
	static final int SMELT = 8, COOK = 8, CUT = 8;
	/** A fisherman fishes open water this near them (blocks across). */
	static final int FISH_WATER = 10;
	/** The mason cuts only cobblestone over this (the builders' share is kept). */
	static final int MASON_KEEP = 256;
	/**
	 * A realm's weaponsmith keeps its powder garrison ({@link PowderMagazine}) filled while it holds less than this:
	 * first carrying over up to {@link #POWDER_CARRY} of the storehouse's gunpowder (what trade brought), else milling
	 * more, a coal or charcoal and a bone (for the saltpetre) making {@link #POWDER_BATCH} measures.
	 */
	static final int POWDER_KEEP = 24, POWDER_CARRY = 8, POWDER_BATCH = 2;
	/** A farmer keeps this many of each crop for sowing and bread; the rest goes to storage. */
	static final int FARMER_KEEPS = 12;

	private static final Item[][] SMELTS = {
		{Items.RAW_IRON, Items.IRON_INGOT}, {Items.RAW_COPPER, Items.COPPER_INGOT}, {Items.RAW_GOLD, Items.GOLD_INGOT}};
	private static final Item[][] COOKS = {
		{Items.BEEF, Items.COOKED_BEEF}, {Items.PORKCHOP, Items.COOKED_PORKCHOP}, {Items.MUTTON, Items.COOKED_MUTTON},
		{Items.CHICKEN, Items.COOKED_CHICKEN}, {Items.RABBIT, Items.COOKED_RABBIT}, {Items.COD, Items.COOKED_COD},
		{Items.SALMON, Items.COOKED_SALMON}};
	private static final List<Item> CROPS = List.of(Items.WHEAT, Items.BEETROOT, Items.POTATO, Items.CARROT);

	private Jobs() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Jobs::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CHECK_TICKS != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		boolean hours = t >= WORK_FROM && t < WORK_TO;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Works.Built> built = Works.of(server, f.id()).built();
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE), v -> v.isAlive() && !v.isBaby() && !Visitors.is(v) && !Envoys.is(v))) {
				if (Frights.unsafeForWork(v)) {
					continue;
				}
				Holder<VillagerProfession> trade = v.getVillagerData().profession();
				if (trade.is(VillagerProfession.NONE)) {
					place(level, v, built);
				} else if (trade.value() == Professions.POWDER_MAKER) {
					// (no job-site block: they work at the realm's powder garrison)
					if (hours) {
						PowderMakers.work(level, f, v, now);
					}
				} else if (trade.value() == Professions.TEACHER) {
					if (hours) {
						CivicHalls.workTeacher(level, f, v, now);
					}
				} else if (trade.value() == Professions.MILLER || trade.value() == Professions.BAKER) {
					// (no job-site block: Millers keeps their day at the town's mills, Bakers theirs at its oven)
				} else if (Storefronts.kind(v) != null) {
					// (nor these: Storefronts keeps their day at their shop)
				} else if (trade.value() == Professions.PAINTER) {
					if (hours) {
						Painters.work(level, f, v, now);
					}
				} else if (trade.value() == Professions.SCULPTOR) {
					if (hours) {
						Sculptors.work(level, f, v, now);
					}
				} else if (trade.value() == Professions.RANCHER) {
					if (hours) {
						CivicHalls.workRancher(level, f, v, now);
					}
				} else if (hours && !trade.is(VillagerProfession.NITWIT)) {
					work(level, f, v, trade, now);
				}
			}
		}
	}

	/** One without a trade is sent to a free job site in the settlement's own buildings (it takes the site's trade there). */
	private static void place(ServerLevel level, Villager v, List<Works.Built> built) {
		Brain<?> brain = v.getBrain();
		Optional<GlobalPos> site = brain.getMemoryInternal(MemoryModuleType.JOB_SITE);
		Optional<GlobalPos> going = brain.getMemoryInternal(MemoryModuleType.POTENTIAL_JOB_SITE);
		// (a villager whose mind doesn't work the game's way, or one already going to a site, is left be)
		if (site == null || going == null || site.isPresent() || going.isPresent() || built.isEmpty()) {
			return;
		}
		// (each of the settlement's buildings in reach, nearest first, whose land is loaded: a search round the villager
		// itself reached past the loaded land, and the job sites of chunks not loaded were read from disk on the server
		// thread, which waited past the watchdog while the worldgen threads were busy)
		BlockPos from = v.blockPosition();
		List<Works.Built> near = new java.util.ArrayList<>();
		for (Works.Built b : built) {
			if (centre(b).distSqr(from) <= (double)SITE_RANGE * SITE_RANGE) {
				near.add(b);
			}
		}
		near.sort(java.util.Comparator.comparingDouble(b -> centre(b).distSqr(from)));
		for (Works.Built b : near) {
			BlockPos c = centre(b);
			int r = reach(b);
			if (!Loaded.poiReady(level, c, r)) {
				continue;
			}
			Optional<BlockPos> got = level.getPoiManager()
				.take(type -> type.is(PoiTypeTags.ACQUIRABLE_JOB_SITE), (type, pos) -> inside(built, pos), c, r);
			if (got.isPresent()) {
				brain.setMemory(MemoryModuleType.POTENTIAL_JOB_SITE, GlobalPos.of(level.dimension(), got.get()));
				return;
			}
		}
	}

	private static BlockPos centre(Works.Built b) {
		return new BlockPos((b.min().getX() + b.max().getX()) / 2, (b.min().getY() + b.top().getY()) / 2, (b.min().getZ() + b.max().getZ()) / 2);
	}

	/** A radius round {@link #centre} that takes in the whole building. */
	private static int reach(Works.Built b) {
		int dx = b.max().getX() - b.min().getX(), dy = b.top().getY() - b.min().getY(), dz = b.max().getZ() - b.min().getZ();
		return (int)Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 2.0) + 1;
	}

	private static boolean inside(List<Works.Built> built, BlockPos pos) {
		for (Works.Built b : built) {
			if (pos.getX() >= b.min().getX() && pos.getX() <= b.max().getX() && pos.getY() >= b.min().getY() && pos.getY() <= b.top().getY()
				&& pos.getZ() >= b.min().getZ() && pos.getZ() <= b.max().getZ()) {
				return true;
			}
		}
		return false;
	}

	/** By day, at its job site: seen working, and now and then a batch of goods into storage. */
	private static void work(ServerLevel level, Faction f, Villager v, Holder<VillagerProfession> trade, long now) {
		Optional<GlobalPos> held = v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE);
		if (held == null || held.isEmpty() || held.get().dimension() != level.dimension()) {
			return;
		}
		BlockPos site = held.get().pos();
		Vec3 at = Vec3.atCenterOf(site);
		if (v.distanceToSqr(at) > AT_SITE * AT_SITE || v.isSleeping()) {
			return;
		}
		// (only while there's something to work on, and what's made is counted toward the town's growth: TownWork)
		if (!TownWork.working(level, v, trade, site)) {
			return;
		}
		v.getLookControl().setLookAt(at.x, at.y, at.z);
		if (level.getRandom().nextBoolean()) {
			v.playWorkSound();
			level.sendParticles(particle(trade), at.x, at.y + 0.6, at.z, 4, 0.25, 0.1, 0.25, 0.01);
		}
	}

	private static SimpleParticleType particle(Holder<VillagerProfession> trade) {
		if (trade.is(VillagerProfession.ARMORER) || trade.is(VillagerProfession.TOOLSMITH) || trade.is(VillagerProfession.WEAPONSMITH)
			|| trade.is(VillagerProfession.BUTCHER)) {
			return ParticleTypes.SMOKE;
		}
		return trade.is(VillagerProfession.FARMER) ? ParticleTypes.COMPOSTER : ParticleTypes.CRIT;
	}

	/** Open water (a water block under open air, in a real body of water: {@link OpenWater}) within {@link #FISH_WATER} of {@code at}: the nearest, or null. */
	private static @org.jspecify.annotations.Nullable BlockPos water(ServerLevel level, BlockPos at) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FISH_WATER, -4, -FISH_WATER), at.offset(FISH_WATER, 1, FISH_WATER))) {
			if (level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) && level.getBlockState(p.above()).isAir() && p.distSqr(at) < bestD
				&& OpenWater.fishable(level, p)) {
				bestD = p.distSqr(at);
				best = p.immutable();
			}
		}
		return best;
	}

	/** Its trade's batch of goods (true if it made any). */
	static boolean batch(ServerLevel level, Faction f, Villager v, Holder<VillagerProfession> trade) {
		if (trade.is(VillagerProfession.WEAPONSMITH) && f.type().isRealm() && powder(level, f)) {
			return true;
		}
		if (trade.is(VillagerProfession.ARMORER) || trade.is(VillagerProfession.TOOLSMITH) || trade.is(VillagerProfession.WEAPONSMITH)) {
			// the town's working tools forged first, as the stores run short of them (ToolGrades)
			if (ToolGrades.forge(level, f, v)) {
				return true;
			}
			// a steel realm's iron made steel (SteelRealms)
			if (SteelRealms.smelt(level, f, v)) {
				return true;
			}
			// raw ore smelted, a coal a batch
			for (Item[] smelt : SMELTS) {
				if (Storage.count(level, f, smelt[0]) == 0) {
					continue;
				}
				ItemStack fuel = Storage.take(level, f, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1);
				if (fuel.isEmpty()) {
					return false;
				}
				return convert(level, f, smelt[0], smelt[1], SMELT);
			}
			return false;
		}
		if (trade.is(VillagerProfession.BUTCHER)) {
			for (Item[] cook : COOKS) {
				if (Storage.count(level, f, cook[0]) > 0) {
					return convert(level, f, cook[0], cook[1], COOK);
				}
			}
			return false;
		}
		if (trade.is(VillagerProfession.MASON)) {
			return Storage.count(level, f, Items.COBBLESTONE) > MASON_KEEP && convert(level, f, Items.COBBLESTONE, Items.STONE_BRICKS, CUT);
		}
		if (trade.is(VillagerProfession.FLETCHER)) {
			if (Storage.count(level, f, Items.STICK) > 0 && Storage.count(level, f, Items.FLINT) > 0 && Storage.count(level, f, Items.FEATHER) > 0) {
				Storage.take(level, f, Items.STICK, 1);
				Storage.take(level, f, Items.FLINT, 1);
				Storage.take(level, f, Items.FEATHER, 1);
				Storage.put(level, f, Items.ARROW, 4);
				return true;
			}
			return false;
		}
		if (trade.is(VillagerProfession.FISHERMAN)) {
			// (Andy, 2026-11-19: no food out of nowhere) only with open water by their barrel to fish: they cast into it and
			// (Andy, 2026-11-26: "all npcs should have to fight fish and be seen doing so") fight what bites, in view
			// (Anglers); what they land goes into the stores, a fish that tears free doesn't. A barrel with no water near catches nothing
			if (Anglers.angling(v)) {
				return true;
			}
			BlockPos water = water(level, v.blockPosition());
			if (water == null) {
				return false;
			}
			net.minecraft.world.phys.Vec3 spot = new net.minecraft.world.phys.Vec3(water.getX() + 0.5, water.getY() + 0.9, water.getZ() + 0.5);
			return Anglers.cast(level, v, spot, fish -> {
				Storage.put(level, f, fish);
				TownWork.added(level, f, v.blockPosition(), Economy.worth(level.getServer(), fish.getItem()) * fish.getCount());
			});
		}
		if (trade.is(VillagerProfession.FARMER)) {
			// the harvest it carries, but for what it keeps to sow and bake
			SimpleContainer bag = v.getInventory();
			boolean gave = false;
			for (Item crop : CROPS) {
				int spare = bag.countItem(crop) - FARMER_KEEPS;
				for (int slot = 0; slot < bag.getContainerSize() && spare > 0; slot++) {
					ItemStack stack = bag.getItem(slot);
					if (stack.is(crop)) {
						ItemStack part = stack.split(Math.min(spare, stack.getCount()));
						spare -= part.getCount();
						ItemStack left = Storage.put(level, f, part);
						gave |= left.getCount() < part.getCount();
						if (!left.isEmpty()) {
							bag.addItem(left);
							spare = 0;
						}
					}
				}
			}
			bag.setChanged();
			return gave;
		}
		return false;
	}

	/** Up to {@code most} of {@code from} out of storage, as many of {@code to} back in (what doesn't fit goes back). */
	/** A realm's weaponsmith filling its powder garrison (true if he did any of it). */
	private static boolean powder(ServerLevel level, Faction f) {
		if (PowderMagazine.nearest(level, f, f.seat()) == null || PowderMagazine.powder(level, f) >= POWDER_KEEP) {
			return false;
		}
		ItemStack traded = Storage.take(level, f, Items.GUNPOWDER, POWDER_CARRY);
		if (!traded.isEmpty()) {
			int left = PowderMagazine.put(level, f, traded.getCount());
			if (left > 0) {
				Storage.put(level, f, Items.GUNPOWDER, left);
			}
			return left < traded.getCount();
		}
		// (the milling is the powder maker's, when the realm has one: PowderMakers)
		if (PowderMakers.any(level, f) || Storage.count(level, f, Items.BONE) == 0 || Storage.count(level, f, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) == 0) {
			return false;
		}
		Storage.take(level, f, Items.BONE, 1);
		Storage.take(level, f, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1);
		int left = PowderMagazine.put(level, f, POWDER_BATCH);
		if (left > 0) {
			Storage.put(level, f, Items.GUNPOWDER, left);
		}
		return true;
	}

	private static boolean convert(ServerLevel level, Faction f, Item from, Item to, int most) {
		ItemStack taken = Storage.take(level, f, from, most);
		if (taken.isEmpty()) {
			return false;
		}
		TownWork.note(from, to);
		int left = Storage.put(level, f, to, taken.getCount());
		if (left > 0) {
			Storage.put(level, f, from, left);
		}
		return left < taken.getCount();
	}
}
