package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.wild.FedPredators;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Whose nest is whose (Andy's picks {@code ea_nest} and {@code ea_rob}, 2026-12-23). A nest is an {@link EagleNest} or a few
 * side by side; each bird keeps where its own is. One whose nest is gone takes another within {@link #LOOK} that isn't kept
 * by a pair already, and a wild one without any for {@link #BUILD_AFTER} builds one where it perches, high enough up. A fed
 * pair with an empty nest lays now and then, never past {@link #MOST} birds to a nest; the grown young of a full one leave.
 */
public final class EagleNests {
	/** Every kind of eagle that lives by these ways. */
	static final TagKey<EntityType<?>> EAGLES = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("eagles"));
	private static final ResourceKey<PoiType> POI = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, JaymosKingdoms.id("eagle_nest"));
	/** How far one looks for a nest, how far off a nest's own birds are counted (blocks). */
	static final int LOOK = 64;
	static final double OWN = 64.0;
	/** Without a nest this long (ticks), a wild one builds; only this far over the sea (blocks). */
	static final long BUILD_AFTER = 24000L;
	static final int OVER_SEA = 20;
	/** The most birds to a nest, and the odds (one in this many looks, one each ten seconds) that a fed pair lays. */
	static final int MOST = 4, LAY_ODDS = 240;
	/** A pair that was fed for it lays no more for this long (ticks; as animals that have bred). */
	static final int LAID = 6000;
	/** An egg taken is held against the thief by its birds this near (blocks). */
	static final double HEARD = 64.0;

	private EagleNests() {
	}

	static void register() {
		PoiHelper.register(POI.identifier(), 0, 1, PrimalEagles.NEST);
	}

	static boolean eagle(LivingEntity e) {
		return e.getType().builtInRegistryHolder().is(EAGLES);
	}

	/** The nest at {@code nest} and those touching it. */
	private static Iterable<BlockPos> beside(BlockPos nest) {
		return BlockPos.betweenClosed(nest.offset(-1, 0, -1), nest.offset(1, 0, 1));
	}

	/** Whether {@code mob} is a chick with a nest: up a tree or a cliff is where it belongs. */
	public static boolean nestling(Mob mob) {
		return mob.isBaby() && mob.hasAttached(EagleMind.NEST);
	}

	/** The young of the nest. */
	static List<Mob> chicks(ServerLevel level, BlockPos nest) {
		return level.getEntitiesOfClass(Mob.class, new AABB(nest).inflate(4.0), m -> m.isBaby() && m.isAlive() && eagle(m));
	}

	/** Its grown birds, wherever they've flown. */
	private static List<Mob> kept(ServerLevel level, BlockPos nest) {
		return level.getEntitiesOfClass(Mob.class, new AABB(nest).inflate(OWN), m -> !m.isBaby() && m.isAlive() && eagle(m) && by(m, nest));
	}

	private static boolean by(Mob m, BlockPos nest) {
		BlockPos own = m.getAttached(EagleMind.NEST);
		return own != null && own.closerThan(nest, 3.0);
	}

	/** Whether {@code state} is a nest with eggs in it. */
	public static boolean eggsIn(BlockState state) {
		return state.is(PrimalEagles.NEST) && state.getValue(EagleNest.EGGS) > 0;
	}

	/** {@code by} takes an egg out of the nest at {@code pos}, and its birds go for it. */
	public static void eggTaken(ServerLevel level, BlockPos pos, LivingEntity by) {
		BlockState state = level.getBlockState(pos);
		if (eggsIn(state)) {
			int left = state.getValue(EagleNest.EGGS) - 1;
			level.setBlock(pos, state.setValue(EagleNest.EGGS, left).setValue(EagleNest.HATCH, left == 0 ? 0 : state.getValue(EagleNest.HATCH)), 3);
			robbed(level, pos, by);
		}
	}

	/** Whether there are eggs or young in it. */
	static boolean brood(ServerLevel level, BlockPos nest) {
		for (BlockPos p : beside(nest)) {
			BlockState state = level.getBlockState(p);
			if (state.is(PrimalEagles.NEST) && state.getValue(EagleNest.EGGS) > 0) {
				return true;
			}
		}
		return !chicks(level, nest).isEmpty();
	}

	/** A place in it for {@code mob}: free, and without eggs if there's one. */
	static @Nullable BlockPos seat(ServerLevel level, BlockPos nest, Mob mob) {
		BlockPos over = null;
		for (BlockPos p : beside(nest)) {
			BlockState state = level.getBlockState(p);
			if (!state.is(PrimalEagles.NEST)
				|| !level.getEntitiesOfClass(Mob.class, new AABB(p).expandTowards(0.0, 1.0, 0.0), m -> m != mob && !m.isBaby() && eagle(m)).isEmpty()) {
				continue;
			}
			if (state.getValue(EagleNest.EGGS) == 0) {
				return p.immutable();
			}
			over = p.immutable();
		}
		return over;
	}

	/** {@code by} took an egg, or the nest, at {@code pos}: its birds go for them. */
	static void robbed(ServerLevel level, BlockPos pos, LivingEntity by) {
		boolean cried = false;
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(HEARD), m -> eagle(m) && by(m, pos))) {
			EagleMind mind = PrimalEagles.mind(m);
			if (mind != null && !EagleBond.ownedBy(m, by)) {
				mind.robbed(by);
				cried = cried || mind.screech(level);
			}
		}
	}

	/** (Now and then) {@code mind}'s bird and its nest. Returns since when it has had none (game time), or -1. */
	static long mind(ServerLevel level, EagleMind mind, long since) {
		Mob mob = mind.mob;
		BlockPos nest = mind.nest();
		boolean raised = EagleBond.tame(mob), courting = mob instanceof Animal a && a.isInLove();
		if (nest != null) {
			if (!Loaded.made(level, nest)) {
				return -1L;
			}
			if (!level.getBlockState(nest).is(PrimalEagles.NEST)) {
				BlockPos left = seat(level, nest, mob);
				mind.nest(left);
				if (left == null) {
					return level.getGameTime();
				}
			}
			if (raised && !courting && !brood(level, mind.nest())) {
				// (it goes with its owner again)
				mind.nest(null);
			} else if (!mob.isBaby()) {
				crowded(level, mind, mind.nest());
			}
			return -1L;
		}
		if (mob.isBaby() || raised && !courting) {
			return -1L;
		}
		if (Loaded.poiReady(level, mob.blockPosition(), LOOK)) {
			BlockPos found = level.getPoiManager().findClosest(type -> type.is(POI), p -> open(level, p, mob), mob.blockPosition(), LOOK,
				PoiManager.Occupancy.ANY).orElse(null);
			if (found != null) {
				mind.nest(found);
				return -1L;
			}
		}
		if (raised) {
			return -1L;
		}
		long now = level.getGameTime();
		if (since < 0L) {
			return now;
		}
		if (now - since > BUILD_AFTER && build(level, mind)) {
			return -1L;
		}
		return since;
	}

	/** Whether a nest has room for {@code mob}: kept by one of its kind at most, or by nobody. */
	private static boolean open(ServerLevel level, BlockPos nest, Mob mob) {
		List<Mob> kept = kept(level, nest);
		return kept.size() < 2 && kept.stream().allMatch(m -> m.getType() == mob.getType());
	}

	/** A third grown bird leaves the nest to the pair; a fed wild pair lays now and then, and any pair that's in love at once. */
	private static void crowded(ServerLevel level, EagleMind mind, BlockPos nest) {
		List<Mob> kept = kept(level, nest);
		EagleBreed breed = EagleBreed.of(mind.mob.getType());
		if (kept.size() == 2 && breed != null && kept.stream().allMatch(m -> m instanceof Animal a && a.isInLove()) && !brood(level, nest)) {
			for (Mob m : kept) {
				((Animal) m).resetLove();
				((Animal) m).setAge(LAID);
			}
			EagleNest.lay(level, nest, breed, 1 + level.getRandom().nextInt(2));
			return;
		}
		if (kept.size() > 2 && !EagleBond.tame(mind.mob) && kept.stream().allMatch(m -> m.tickCount >= mind.mob.tickCount)) {
			mind.nest(null);
			return;
		}
		if (kept.size() != 2 || breed == null || kept.stream().anyMatch(EagleBond::tame) || level.getRandom().nextInt(LAY_ODDS) != 0 || !kept.stream().allMatch(FedPredators::fed)
			|| brood(level, nest) || kept.size() + 2 > MOST) {
			return;
		}
		EagleNest.lay(level, nest, breed, 1 + level.getRandom().nextInt(2));
	}

	/** Where it's perched, if that's high up on something solid. */
	private static boolean build(ServerLevel level, EagleMind mind) {
		Mob mob = mind.mob;
		BlockPos at = mob.blockPosition();
		if (mind.aloft() || !mob.onGround() || at.getY() < level.getSeaLevel() + OVER_SEA || !level.getGameRules().get(GameRules.MOB_GRIEFING)
			|| !level.canSeeSky(at)) {
			return false;
		}
		BlockState there = level.getBlockState(at);
		BlockState nest = PrimalEagles.NEST.defaultBlockState();
		if (!there.isAir() && !there.canBeReplaced() || !there.getFluidState().isEmpty() || !nest.canSurvive(level, at)) {
			return false;
		}
		level.setBlock(at, sides(level, at, nest), Block.UPDATE_ALL);
		mind.nest(at);
		return true;
	}

	/** Gives {@code mob} {@code nest} for its own. */
	static void own(Mob mob, @Nullable BlockPos nest) {
		if (nest != null) {
			mob.setAttached(EagleMind.NEST, nest.immutable());
		}
	}

	/** It has eaten (another mod's way). */
	public static void ate(Mob mob) {
		FedPredators.feed(mob);
	}

	private static final Identifier CUBE_NEST = Identifier.fromNamespaceAndPath("cubeanimals", "eagle_nest");

	/**
	 * Turns the nest Cube Animals once gave {@code mob}, at {@code pos}, into one of ours, egg and all; one a player set down
	 * stays as it is. False when it isn't loaded yet.
	 */
	public static boolean adopt(ServerLevel level, Mob mob, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState old = level.getBlockState(pos);
		BlockState nest = PrimalEagles.NEST.defaultBlockState();
		if (!BuiltInRegistries.BLOCK.getKey(old.getBlock()).equals(CUBE_NEST) || is(old, "placed_by_player") || !nest.canSurvive(level, pos)) {
			return true;
		}
		if (is(old, "has_egg")) {
			nest = nest.setValue(EagleNest.EGGS, 1).setValue(EagleNest.BIRD, EagleBreed.GOLDEN);
		}
		level.setBlock(pos, sides(level, pos, nest), Block.UPDATE_ALL);
		own(mob, pos);
		return true;
	}

	private static boolean is(BlockState state, String name) {
		return state.getBlock().getStateDefinition().getProperty(name) instanceof BooleanProperty p && state.getValue(p);
	}

	/** {@code nest} with its rims as they stand at {@code at}. */
	static BlockState sides(net.minecraft.world.level.LevelReader level, BlockPos at, BlockState nest) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			nest = nest.setValue(EagleNest.SIDES.get(d), EagleNest.rim(level, at, d));
		}
		return nest;
	}
}
