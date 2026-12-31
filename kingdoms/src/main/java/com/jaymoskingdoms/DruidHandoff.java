package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.mineshafts.ShaftMiners;
import com.jaymoskingdoms.world.animals.AnimalBonds;
import com.jaymoskingdoms.world.animals.AnimalTowns;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Town Druid &amp; Miner/Woodcutter handoff:
 * <ul>
 * <li>A town druid (herbalist, or a town-designated villager tagged {@link #DRUID_TAG}) replants saplings around
 * woodcutters' clearings so forests recover.</li>
 * <li>When the settlement's mine ({@link Mines}) or a nearby {@link ShaftMiners} shaft has been dug out, the druid
 * walks into the shaft and channels nature magic to slowly regrow stone and ore veins along dug walls while nearby
 * miners wait.</li>
 * </ul>
 */
public final class DruidHandoff {
	public static final String DRUID_TAG = "jaymoskingdoms_town_druid";
	static final int EVERY = 40;
	static final double WATCHED = 88.0, REACH = 3.2, MINER_WAIT_RANGE = 10.0;
	static final float WALK = 0.58F;
	static final int CHANNEL_TICKS = 100, TRIP_MAX = 700;
	static final long COOLDOWN_TICKS = 600L;
	static final int DRUID_COLOR = 0x55C86A;
	/** Chance a regrown mine block is an ore vein instead of stone. */
	static final float ORE_CHANCE = 0.25F;

	private static final class Task {
		final boolean mineRegrow;
		final BlockPos spot;
		final long started;
		long arrived = -1L;

		Task(boolean mineRegrow, BlockPos spot, long started) {
			this.mineRegrow = mineRegrow;
			this.spot = spot;
			this.started = started;
		}
	}

	private static final Map<UUID, Task> TASKS = new HashMap<>();
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
	/** Town druids seen to today, who may still wear a beast's form when the work day ends. */
	private static final Set<UUID> SHAPED = new HashSet<>();

	private DruidHandoff() {
	}

	static void register() {
		CrabLegion.register();
		ServerTickEvents.END_SERVER_TICK.register(DruidHandoff::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TASKS.clear();
			COOLDOWN.clear();
			SHAPED.clear();
		});
	}

	/** True when a town druid is actively regrowing stone/ore near {@code pos} (miners pause respectfully). */
	public static boolean regrowingNear(BlockPos pos) {
		for (Task t : TASKS.values()) {
			if (t.mineRegrow && t.arrived >= 0L && t.spot.distSqr(pos) <= MINER_WAIT_RANGE * MINER_WAIT_RANGE) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		if (tod < Jobs.WORK_FROM || tod > Jobs.WORK_TO + 1500L) {
			shed(level);
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			Villager druid = findOrPickDruid(level, f, null);
			if (druid == null || Groves.is(druid)) continue;
			SHAPED.add(druid.getUUID());
			if (Downed.isDowned(druid) || Frights.afraid(druid.getUUID())) {
				DruidAnimals.town(level, f, druid, false);
				continue;
			}
			AnimalBonds.confront(level, druid);
			Task task = TASKS.get(druid.getUUID());
			if (DruidAnimals.town(level, f, druid, task == null)) continue;
			if (task != null) {
				stepTask(level, druid, task, now);
			} else if (now >= COOLDOWN.getOrDefault(druid.getUUID(), 0L) && Routines.idle(druid)) {
				startTask(level, f, druid, now);
			}
		}
	}

	/** The work day is over: whoever still wears a beast's form is themselves again. One out of the world waits their turn. */
	private static void shed(ServerLevel level) {
		SHAPED.removeIf(id -> {
			if (!(level.getEntity(id) instanceof Villager druid)) {
				return false;
			}
			if (!Groves.is(druid)) {
				DruidAnimals.town(level, null, druid, false);
			}
			return true;
		});
	}

	public static @Nullable Villager findOrPickDruid(ServerLevel level, Faction f, @Nullable Mob captain) {
		List<Villager> villagers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED),
			v -> v != captain && v.isAlive() && !v.isBaby() && !Downed.isGuard(v) && !Rulers.is(v) && !Visitors.is(v) && !Envoys.is(v));
		for (Villager v : villagers) {
			if (v.getVillagerData().profession().value() == Professions.HERBALIST || v.entityTags().contains(DRUID_TAG)) {
				return v;
			}
		}
		// Designate one herbalist/idle villager as the settlement's druid for a mine, tree farm or shore watch
		boolean hasMineOrTrees = Mines.of(level.getServer(), f.id()) != null
			|| Works.of(level.getServer(), f.id()).built().stream().anyMatch(b -> b.entry().equals("tree_farm"));
		if (captain == null && !hasMineOrTrees && AnimalTowns.kind(level, f).isEmpty()) {
			return null;
		}
		for (Villager v : villagers) {
			if (!(v instanceof Worker w && w.role() >= 0)) {
				v.addTag(DRUID_TAG);
				return v;
			}
		}
		return null;
	}

	private static void startTask(ServerLevel level, Faction f, Villager druid, long now) {
		// 1. Try mine regrowth handoff first if the settlement has a dug-out mine
		Mines.Mine mine = Mines.of(level.getServer(), f.id());
		if (mine != null && mine.done() && Mines.loaded(level, mine)) {
			BlockPos regrowSpot = findMineRegrowSpot(level, mine);
			if (regrowSpot != null) {
				TASKS.put(druid.getUUID(), new Task(true, regrowSpot, now));
				return;
			}
		}
		// 2. Otherwise check woodcutters' clearings for bare ground needing saplings
		BlockPos saplingSpot = findSaplingSpot(level, f);
		if (saplingSpot != null) {
			TASKS.put(druid.getUUID(), new Task(false, saplingSpot, now));
		}
	}

	private static void stepTask(ServerLevel level, Villager druid, Task task, long now) {
		if (now - task.started > TRIP_MAX || Downed.isDowned(druid) || Frights.afraid(druid.getUUID())) {
			TASKS.remove(druid.getUUID());
			return;
		}
		Vec3 at = Vec3.atCenterOf(task.spot);
		if (task.arrived < 0L) {
			if (druid.position().distanceToSqr(at) > REACH * REACH) {
				BehaviorUtils.setWalkAndLookTargetMemories(druid, task.spot, WALK, 1);
				return;
			}
			task.arrived = now;
			if (task.mineRegrow) {
				Speech.say(level, druid, Component.translatable("speech.jaymoskingdoms.druid.regrow"), Speech.GOLD, 16.0);
			}
		}
		druid.getNavigation().stop();
		druid.getLookControl().setLookAt(at.x, at.y, at.z);
		if (task.mineRegrow) {
			// Miners nearby pause respectfully while the druid channels
			for (Worker miner : Workers.near(level, new AABB(task.spot).inflate(MINER_WAIT_RANGE),
				w -> w.isAlive() && w.role() == Folk.MINER)) {
				miner.mob().getNavigation().stop();
				miner.mob().getLookControl().setLookAt(druid, 20.0F, 20.0F);
			}
			druid.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Fx.sigil(level, at.add(0.0, 0.1, 0.0), 1.4F, DRUID_COLOR, 45);
			level.sendParticles(Fx.mote(DRUID_COLOR, 0.5F), at.x, at.y + 0.6, at.z, 8, 0.4, 0.4, 0.4, 0.02);
			if (now - task.arrived >= CHANNEL_TICKS) {
				regrowVein(level, task.spot, level.getRandom());
				level.playSound(null, task.spot, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.8F, 0.9F);
				TASKS.remove(druid.getUUID());
				COOLDOWN.put(druid.getUUID(), now + COOLDOWN_TICKS);
			}
		} else {
			Block sapling = pickSapling(level, task.spot);
			if (level.getBlockState(task.spot).isAir() && level.getBlockState(task.spot.below()).is(BlockTags.DIRT)) {
				level.setBlockAndUpdate(task.spot, sapling.defaultBlockState());
				druid.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(Fx.mote(DRUID_COLOR, 0.45F), at.x, at.y + 0.4, at.z, 10, 0.3, 0.25, 0.3, 0.02);
				level.playSound(null, task.spot, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.7F, 1.1F);
			}
			TASKS.remove(druid.getUUID());
			COOLDOWN.put(druid.getUUID(), now + COOLDOWN_TICKS / 2);
		}
	}

	private static @Nullable BlockPos findMineRegrowSpot(ServerLevel level, Mines.Mine mine) {
		BlockPos end = mine.end();
		RandomSource r = level.getRandom();
		for (int i = 0; i < 16; i++) {
			BlockPos p = end.offset(r.nextInt(7) - 3, r.nextInt(3), r.nextInt(7) - 3);
			if (!Loaded.made(level, p) || !level.getBlockState(p).isAir()) {
				continue;
			}
			// Only regrow into a pocket touching solid rock and not blocking the center floor
			if (p.equals(end) || p.equals(end.above())) {
				continue;
			}
			for (Direction d : Direction.values()) {
				BlockState adj = level.getBlockState(p.relative(d));
				if (adj.is(BlockTags.BASE_STONE_OVERWORLD) || adj.is(Blocks.COBBLESTONE)) {
					return p.immutable();
				}
			}
		}
		return null;
	}

	private static void regrowVein(ServerLevel level, BlockPos center, RandomSource r) {
		for (int i = 0; i < 3; i++) {
			BlockPos p = i == 0 ? center : center.offset(r.nextInt(3) - 1, r.nextInt(2), r.nextInt(3) - 1);
			if (!Loaded.made(level, p) || !level.getBlockState(p).isAir()) {
				continue;
			}
			// Never entomb a living entity
			if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(p).inflate(0.3)).isEmpty()) {
				continue;
			}
			BlockState next;
			if (r.nextFloat() < ORE_CHANCE) {
				int pick = r.nextInt(3);
				next = (pick == 0 ? Blocks.COAL_ORE : pick == 1 ? Blocks.IRON_ORE : Blocks.COPPER_ORE).defaultBlockState();
			} else {
				next = Blocks.STONE.defaultBlockState();
			}
			level.setBlockAndUpdate(p, next);
		}
	}

	private static @Nullable BlockPos findSaplingSpot(ServerLevel level, Faction f) {
		BlockPos origin = null;
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.entry().equals("tree_farm")) {
				origin = new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2);
				break;
			}
		}
		if (origin == null) {
			List<Worker> cutters = Workers.near(level, new AABB(f.seat()).inflate(WATCHED),
				w -> w.isAlive() && w.role() == Folk.WOODCUTTER);
			if (!cutters.isEmpty()) {
				origin = cutters.getFirst().mob().blockPosition();
			}
		}
		if (origin == null) {
			return null;
		}
		RandomSource r = level.getRandom();
		for (int i = 0; i < 16; i++) {
			int dx = r.nextInt(19) - 9;
			int dz = r.nextInt(19) - 9;
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.offset(dx, 0, dz));
			if (level.getBlockState(top).isAir() && level.getBlockState(top.below()).is(BlockTags.DIRT)
				&& !ShutIn.playerBuilt(level, top)) {
				// Keep saplings spaced apart
				boolean crowded = false;
				for (BlockPos adj : BlockPos.betweenClosed(top.offset(-2, -1, -2), top.offset(2, 2, 2))) {
					BlockState st = level.getBlockState(adj);
					if (st.is(BlockTags.LOGS) || st.is(BlockTags.SAPLINGS)) {
						crowded = true;
						break;
					}
				}
				if (!crowded) {
					return top.immutable();
				}
			}
		}
		return null;
	}

	private static Block pickSapling(ServerLevel level, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-8, -2, -8), pos.offset(8, 6, 8))) {
			BlockState st = level.getBlockState(p);
			if (st.is(Blocks.SPRUCE_LOG)) {
				return Blocks.SPRUCE_SAPLING;
			}
			if (st.is(Blocks.BIRCH_LOG)) {
				return Blocks.BIRCH_SAPLING;
			}
			if (st.is(Blocks.DARK_OAK_LOG)) {
				return Blocks.DARK_OAK_SAPLING;
			}
			if (st.is(Blocks.ACACIA_LOG)) {
				return Blocks.ACACIA_SAPLING;
			}
			if (st.is(Blocks.CHERRY_LOG)) {
				return Blocks.CHERRY_SAPLING;
			}
		}
		return Blocks.OAK_SAPLING;
	}
}
