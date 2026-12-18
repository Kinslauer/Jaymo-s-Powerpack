package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A town rolled forward when it loads (Andy's A-Life pick c1, 2026-12-18, after STALKER's world that went on while you
 * were away). A settlement whose seat nobody has had loaded for {@link #AWAY} or more is, when it loads again, brought up
 * to the hour before anyone gets close enough to see:
 * <ul>
 * <li><b>People</b>: each grown townsperson is where their day puts them: by night at their bed, in working hours at
 * their trade's workplace, otherwise about the market ({@link DayPlans#market}); never one a player can see
 * ({@link Board#inPlainView}), nor anyone busy (down, carried, bound, in a cell, asleep, riding, of a band or a caravan).</li>
 * <li><b>Chores</b>: its fields have grown for the time away ({@link #STAGE_TICKS} a stage, to ripe), and what its own
 * woodcutters and miners would have brought in by hand is in its stores ({@link #LOGS_A_DAY}, {@link #ROCK_A_DAY} each a
 * day, up to {@link Production#MAX_CATCH_UP} days; {@link Production} makes up the rest, as it did).</li>
 * <li><b>The dead</b>: villagers' bodies lying about the town are buried under mounds by where they lie
 * ({@link Gravediggers#site}), as its gravediggers would have.</li>
 * </ul>
 */
final class TownCatchUp {
	/** A town away this long (ticks) is rolled forward when it loads. */
	static final long AWAY = 6000L;
	/** Looked at this often (ticks); a loaded town's mark is renewed this often (ticks). */
	static final int EVERY = 200, MARK_EVERY = 1200;
	/** How far round the seat it reaches (blocks). */
	static final int RANGE = Production.SURVEY_RANGE;
	/** Fields grow a stage this often while nobody's there (ticks). */
	static final long STAGE_TICKS = 3000L;
	/** What one woodcutter, one miner brings in by hand in a day. */
	static final int LOGS_A_DAY = 12, ROCK_A_DAY = 12;
	/** Those already this near where they'd be are left be (blocks). */
	static final double THERE = 12.0;
	/** The most blocks of one farm looked over. */
	static final int FARM_MOST = 8192;

	/** On the Overworld: when each settlement's seat was last loaded (faction id → game time). Saved. */
	static final AttachmentType<Map<String, Long>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("town_seen"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private TownCatchUp() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TownCatchUp::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 13) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		Map<String, Long> seen = level.getAttachedOrElse(SEEN, Map.of());
		Map<String, Long> next = null;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			String key = Integer.toString(f.id());
			Long last = seen.get(key);
			if (last != null && now - last < MARK_EVERY && now >= last) {
				continue;
			}
			if (last != null && now - last >= AWAY) {
				try {
					rollForward(level, f, now - last);
				} catch (RuntimeException e) {
					JaymosKingdoms.LOGGER.warn("[board] rolling {} forward went wrong", f.name(), e);
				}
			}
			if (next == null) {
				next = new HashMap<>(seen);
			}
			next.put(key, now);
		}
		if (next != null) {
			level.setAttached(SEEN, Map.copyOf(next));
		}
	}

	/** {@code f}, unseen for {@code away} ticks, brought up to the hour. */
	private static void rollForward(ServerLevel level, Faction f, long away) {
		int people = people(level, f);
		int fields = fields(level, f, away);
		int days = (int)Math.min(Production.MAX_CATCH_UP, away / Production.DAY_TICKS);
		if (days > 0 && !f.holdings().storage().isEmpty()) {
			int cutters = f.holdings().count(Folk.WOODCUTTER), miners = f.holdings().count(Folk.MINER);
			if (cutters > 0) {
				Storage.put(level, f, Production.logItem(level, f), cutters * LOGS_A_DAY * days);
			}
			if (miners > 0) {
				Storage.put(level, f, Items.COBBLESTONE, miners * ROCK_A_DAY * days);
			}
		}
		int buried = bury(level, f);
		JaymosKingdoms.LOGGER.debug("[board] {} rolled forward {} ticks: {} people placed, {} crops grown, {} buried", f.name(), away, people, fields, buried);
	}

	/** Its grown townsfolk where their day puts them; how many were moved. */
	private static int people(ServerLevel level, Faction f) {
		long tod = Bands.timeOfDay(level);
		boolean night = tod >= Routines.NIGHT;
		boolean working = tod >= Routines.WORK_FROM && tod < Routines.WORK_TO && (tod < Routines.LUNCH_FROM || tod >= Routines.LUNCH_TO);
		RandomSource random = level.getRandom();
		int moved = 0;
		AABB box = new AABB(f.seat()).inflate(RANGE, 32.0, RANGE);
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isBaby())) {
			if (busy(level, v) || Board.inPlainView(level, v.blockPosition())) {
				continue;
			}
			BlockPos to = null;
			if (night) {
				to = memory(level, v, MemoryModuleType.HOME);
			} else if (working) {
				to = memory(level, v, MemoryModuleType.JOB_SITE);
			}
			if (to == null && !night) {
				BlockPos market = DayPlans.market(level, f, random);
				to = market.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8);
			}
			if (to == null || !level.isPositionEntityTicking(to) || v.position().distanceTo(Vec3.atBottomCenterOf(to)) <= THERE) {
				continue;
			}
			BlockPos stand = Construction.standable(level, to, 3);
			if (Board.inPlainView(level, stand)) {
				continue;
			}
			v.getNavigation().stop();
			v.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
			moved++;
		}
		return moved;
	}

	/** Someone not to be moved: down, carried, bound, locked in a cell, asleep, riding, or one of a band, a caravan or a visitor. */
	private static boolean busy(ServerLevel level, Villager v) {
		return Gaols.cellAt(level, v.blockPosition()) != null || v.isSleeping() || v.isPassenger() || v.isVehicle() || Downed.isDowned(v) || Captives.bound(v) || PowersCompat.isCarried(v)
			|| v.hasAttached(Bands.BAND_OF) || v.entityTags().contains(Caravans.TAG) || Wayfarers.is(v) || v.getTarget() != null;
	}

	private static @Nullable BlockPos memory(ServerLevel level, Villager v, MemoryModuleType<GlobalPos> type) {
		Optional<GlobalPos> at = v.getBrain().hasMemoryValue(type) ? v.getBrain().getMemoryInternal(type) : Optional.empty();
		return at.filter(g -> g.dimension() == level.dimension()).map(GlobalPos::pos).orElse(null);
	}

	/** Its fields grown for the time away; how many crops grew. */
	private static int fields(ServerLevel level, Faction f, long away) {
		int stages = (int)Math.min(Integer.MAX_VALUE, away / STAGE_TICKS);
		if (stages <= 0) {
			return 0;
		}
		int grown = 0;
		for (Works.Built farm : Farmers.farms(level.getServer(), f)) {
			BlockPos min = farm.min(), max = farm.max();
			int looked = 0;
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				if (++looked > FARM_MOST) {
					break;
				}
				if (!level.isLoaded(p)) {
					continue;
				}
				BlockState state = level.getBlockState(p);
				if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)) {
					int age = Math.min(crop.getMaxAge(), crop.getAge(state) + stages);
					level.setBlock(p, crop.getStateForAge(age), Block.UPDATE_CLIENTS);
					grown++;
				}
			}
		}
		return grown;
	}

	/** Villagers' bodies lying about the town buried; how many. */
	private static int bury(ServerLevel level, Faction f) {
		int n = 0;
		AABB box = new AABB(f.seat()).inflate(RANGE, 32.0, RANGE);
		for (Entity body : level.getEntities((Entity)null, box, e -> e.isAlive() && DeadBodies.isVillagerBody(e) && !PowersCompat.isCarried(e)
			&& e.getVehicle() == null)) {
			if (Board.inPlainView(level, body.blockPosition())) {
				continue;
			}
			BlockPos site = Gravediggers.site(level, body);
			boolean laid = site != null ? Graves.lay(level, body, site) : Graves.bury(level, body);
			if (laid) {
				if (!body.isRemoved()) {
					body.discard();
				}
				n++;
			}
		}
		return n;
	}
}
