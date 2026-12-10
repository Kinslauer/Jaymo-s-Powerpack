package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "i want to see ... chefs cooking in the taverns and elsewhere". A cook with no cookhouse or tavern of a
 * realm's to keep ({@link Meals}) cooks at the nearest stove of a town's: an inn's, a camp's, a village house's, in any world.
 * A town with a stove, stores with something to cook in them and no cook has one of its idle villagers take it on.
 */
final class Kitchens {
	/** A stove is looked for this near a cook (blocks), and this near one who might become one; how long what was found holds (ticks). */
	static final int NEAR = 24, HIRE_NEAR = 12, UP = 4;
	static final long LOOK_AGAIN = 400L;
	/** A cook keeps to within this of the stove; another cook this near means none is wanted. */
	static final double AT = 3.5, ENOUGH = 40.0;
	static final float WALK = 0.5F;

	/** The stove found and until when it holds; when the cook was last sent walking to it (-1 if not yet). */
	private record Found(@Nullable BlockPos stove, long until, long asked) {
	}

	private static final Map<UUID, Found> STOVES = new HashMap<>();

	private Kitchens() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STOVES.clear());
	}

	/** One think of cook {@code v} in the hours they cook. */
	static void cook(ServerLevel level, Villager v, long now) {
		if (McaCompat.LOADED && Taverns.busy(v)) {
			return;
		}
		Faction f = TownWork.realm(level, v.blockPosition());
		if (f != null && f.type() != FactionType.BARBARIAN && !Meals.eateries(level, f).isEmpty()) {
			return;
		}
		BlockPos stove = stove(level, v, NEAR, now);
		if (stove == null) {
			return;
		}
		double reach = WorkScenes.working(v) ? AT + 2.0 : AT;
		if (v.position().distanceToSqr(Vec3.atCenterOf(stove)) > reach * reach) {
			// (sent on again at most every so often: a walk that can't get there is a dear search each time)
			Found had = STOVES.get(v.getUUID());
			if (!TownWork.nothingToDo(v) && v.getNavigation().isDone() && (had == null || had.asked() < 0 || now - had.asked() >= WorkScenes.ASK_EVERY)) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, stove, 2), WALK, 1);
				if (had != null) {
					STOVES.put(v.getUUID(), new Found(had.stove(), had.until(), now));
				}
			}
			return;
		}
		if (TownWork.cooking(level, v, stove)) {
			WorkScenes.cook(level, v, stove, v.getVillagerData().profession(), now);
		}
	}

	/** Every so often: {@code v}, who has no trade, takes on a kitchen that has no cook. */
	static void hire(ServerLevel level, Villager v, long now) {
		if (!v.getVillagerData().profession().is(VillagerProfession.NONE) || v.isBaby() || v instanceof Worker w && w.role() >= 0 || Rulers.is(v)
			|| McaCompat.playerFamily(v) || McaCompat.following(v) != null || v.hasAttached(Emigrants.MOVE) || Visitors.is(v) || Envoys.is(v)) {
			return;
		}
		Faction f = TownWork.realm(level, v.blockPosition());
		if (f != null && (f.type() == FactionType.BARBARIAN || !Meals.eateries(level, f).isEmpty() || f.leader().map(v.getUUID()::equals).orElse(false))) {
			// (a realm's eateries take on their own)
			return;
		}
		BlockPos stove = stove(level, v, HIRE_NEAR, now);
		if (stove == null || !TownWork.larder(level, stove)
			|| !level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(ENOUGH), x -> x != v && x.isAlive() && Meals.cook(x)).isEmpty()) {
			return;
		}
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(Professions.COOK)));
		// (a little experience, so the game doesn't take the trade off them for want of a job site)
		v.setVillagerXp(Math.max(1, v.getVillagerXp()));
		v.setPersistenceRequired();
		if (f != null) {
			Meals.wares(level, f, v);
		}
	}

	/** The nearest stove to {@code v} that no player set down, or null; looked for again now and then. */
	private static @Nullable BlockPos stove(ServerLevel level, Villager v, int near, long now) {
		Found had = STOVES.get(v.getUUID());
		if (had != null && now < had.until() && (had.stove() == null || WorkScenes.isStove(level.getBlockState(had.stove())))) {
			return had.stove();
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos at = v.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-near, -UP, -near), at.offset(near, UP, near))) {
			double d = p.distSqr(at);
			if (d < bestD && Loaded.made(level, p) && WorkScenes.isStove(level.getBlockState(p)) && !Placed.any(level, p)) {
				bestD = d;
				best = p.immutable();
			}
		}
		STOVES.put(v.getUUID(), new Found(best, now + LOOK_AGAIN, had != null ? had.asked() : -1L));
		return best;
	}
}
