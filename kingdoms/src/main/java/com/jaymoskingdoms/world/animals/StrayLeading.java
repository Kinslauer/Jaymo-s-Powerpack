package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Farmers;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.Jobs;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Professions;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.Royals;
import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.WorkScenes;
import com.jaymoskingdoms.Works;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Leading stray livestock back to their pen or ranch on a real lead rope, opening and closing fence gates along the way.
 * <p>
 * Keeps Andy's standing rule that animals inside houses or shops are still shooed ({@link ShutIn}) rather than led
 * through living rooms: strays indoors are left to {@link ShutIn}.
 */
public final class StrayLeading {
	static final int EVERY = 20;
	static final double WATCHED = 72.0, STRAY_MIN = 9.0, STRAY_MAX = 30.0;
	static final double GRAB_REACH = 2.6, HOME_REACH = 3.5;
	static final float WALK = 0.6F;
	static final long GIVE_UP = 600L, REST = 800L;

	private static final class LeadTrip {
		final UUID animalId;
		final BlockPos penCenter;
		final long started;
		boolean leashed;
		@Nullable BlockPos openedGate;

		LeadTrip(UUID animalId, BlockPos penCenter, long started) {
			this.animalId = animalId;
			this.penCenter = penCenter;
			this.started = started;
		}
	}

	private static final Map<UUID, LeadTrip> TRIPS = new HashMap<>();
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

	private StrayLeading() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StrayLeading::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(StrayLeading::clearAll);
	}

	static boolean busy(Villager v) {
		return TRIPS.containsKey(v.getUUID());
	}

	/** Opens any closed fence gate within 1 block of {@code mob} and returns its position so it can be closed behind. */
	public static @Nullable BlockPos openNearbyGate(ServerLevel level, Villager mob, @Nullable BlockPos previousGate) {
		if (previousGate != null && mob.blockPosition().distSqr(previousGate) > 9.0) {
			BlockState prev = level.getBlockState(previousGate);
			if (prev.getBlock() instanceof FenceGateBlock && prev.getValue(FenceGateBlock.OPEN)) {
				level.setBlockAndUpdate(previousGate, prev.setValue(FenceGateBlock.OPEN, false));
				level.playSound(null, previousGate, SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 0.6F, 1.0F);
			}
			previousGate = null;
		}
		BlockPos at = mob.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
			BlockState st = level.getBlockState(p);
			if (st.getBlock() instanceof FenceGateBlock && !st.getValue(FenceGateBlock.OPEN)) {
				level.setBlockAndUpdate(p, st.setValue(FenceGateBlock.OPEN, true));
				level.playSound(null, p, SoundEvents.FENCE_GATE_OPEN, SoundSource.BLOCKS, 0.6F, 1.0F);
				return p.immutable();
			}
		}
		return previousGate;
	}

	/** Closes {@code gate} if still open. */
	public static void closeGate(ServerLevel level, @Nullable BlockPos gate) {
		if (gate == null || !Loaded.made(level, gate)) {
			return;
		}
		BlockState st = level.getBlockState(gate);
		if (st.getBlock() instanceof FenceGateBlock && st.getValue(FenceGateBlock.OPEN)) {
			level.setBlockAndUpdate(gate, st.setValue(FenceGateBlock.OPEN, false));
			level.playSound(null, gate, SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 0.6F, 1.0F);
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		boolean hours = tod >= Jobs.WORK_FROM && tod < Jobs.WORK_TO + 1500L;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<BlockPos> pens = penCenters(server, f);
			if (pens.isEmpty()) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED),
				x -> x.isAlive() && !x.isBaby() && isHerder(x))) {
				LeadTrip trip = TRIPS.get(v.getUUID());
				if (trip != null) {
					stepTrip(level, v, trip, now);
				} else if (hours && now >= COOLDOWN.getOrDefault(v.getUUID(), 0L)
					&& Routines.idle(v) && !Downed.isDowned(v) && !Frights.afraid(v.getUUID())) {
					tryStart(level, v, pens, now);
				}
			}
		}
	}

	private static boolean isHerder(Villager v) {
		var prof = v.getVillagerData().profession();
		String path = BuiltInRegistries.VILLAGER_PROFESSION.getKey(prof.value()).getPath();
		return prof.is(VillagerProfession.FARMER) || prof.is(VillagerProfession.SHEPHERD)
			|| prof.value() == Professions.FARMER || path.equals("rancher");
	}

	private static List<BlockPos> penCenters(MinecraftServer server, Faction f) {
		List<BlockPos> out = new java.util.ArrayList<>();
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (b.entry().equals("pen") || b.entry().equals("ranch") || b.entry().equals("farm") || b.entry().equals(Farmers.VILLAGE_FARM)) {
				out.add(new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2));
			}
		}
		return out;
	}

	private static void tryStart(ServerLevel level, Villager herder, List<BlockPos> pens, long now) {
		BlockPos bestPen = pens.getFirst();
		double bestPenD = Double.MAX_VALUE;
		for (BlockPos p : pens) {
			double d = p.distSqr(herder.blockPosition());
			if (d < bestPenD) {
				bestPenD = d;
				bestPen = p;
			}
		}
		List<Animal> strays = level.getEntitiesOfClass(Animal.class, new AABB(bestPen).inflate(STRAY_MAX, 8.0, STRAY_MAX),
			a -> a.isAlive() && isLivestock(a) && !a.hasCustomName() && !a.isLeashed() && !a.isPassenger() && !a.isVehicle()
				&& !ShutIn.playerBuilt(level, a.blockPosition()) && !isIndoors(level, a.blockPosition()));
		for (Animal a : strays) {
			double dSqr = a.position().distanceToSqr(Vec3.atCenterOf(bestPen));
			if (dSqr >= STRAY_MIN * STRAY_MIN && dSqr <= STRAY_MAX * STRAY_MAX && !alreadyClaimed(a.getUUID())) {
				TRIPS.put(herder.getUUID(), new LeadTrip(a.getUUID(), bestPen, now));
				if (herder.getMainHandItem().isEmpty()) {
					herder.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(Items.LEAD));
				}
				return;
			}
		}
	}

	private static void stepTrip(ServerLevel level, Villager v, LeadTrip trip, long now) {
		if (now - trip.started > GIVE_UP || Downed.isDowned(v) || Frights.afraid(v.getUUID())
			|| !(level.getEntity(trip.animalId) instanceof Animal animal) || !animal.isAlive()) {
			endTrip(level, v, trip, now);
			return;
		}
		trip.openedGate = openNearbyGate(level, v, trip.openedGate);
		if (!trip.leashed) {
			if (v.distanceToSqr(animal) > GRAB_REACH * GRAB_REACH) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, animal.blockPosition(), WALK, 1);
				return;
			}
			animal.setLeashedTo(v, true);
			trip.leashed = true;
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, animal.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 0.7F, 1.0F);
		}
		if (animal.getLeashHolder() != v) {
			endTrip(level, v, trip, now);
			return;
		}
		Vec3 dest = Vec3.atCenterOf(trip.penCenter);
		if (v.position().distanceToSqr(dest) > HOME_REACH * HOME_REACH) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, trip.penCenter, WALK, 1);
			return;
		}
		endTrip(level, v, trip, now);
	}

	private static void endTrip(ServerLevel level, Villager v, LeadTrip trip, long now) {
		TRIPS.remove(v.getUUID());
		COOLDOWN.put(v.getUUID(), now + REST);
		closeGate(level, trip.openedGate);
		if (level.getEntity(trip.animalId) instanceof Animal animal && animal.getLeashHolder() == v) {
			animal.dropLeash();
			level.playSound(null, animal.blockPosition(), SoundEvents.LEAD_UNTIED, SoundSource.NEUTRAL, 0.6F, 1.0F);
		}
		if (WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	private static void clearAll(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		for (var e : List.copyOf(TRIPS.entrySet())) {
			if (level.getEntity(e.getKey()) instanceof Villager v) {
				endTrip(level, v, e.getValue(), level.getGameTime());
			}
		}
		TRIPS.clear();
		COOLDOWN.clear();
	}

	private static boolean alreadyClaimed(UUID id) {
		return TRIPS.values().stream().anyMatch(t -> t.animalId.equals(id));
	}

	private static boolean isLivestock(Animal a) {
		return a instanceof AbstractCow || a instanceof Pig || a instanceof Sheep || a instanceof Chicken;
	}

	/** Animals indoors (under a roof) are left to {@link ShutIn}'s shooing rule. */
	private static boolean isIndoors(ServerLevel level, BlockPos pos) {
		return !level.canSeeSky(pos.above());
	}
}
