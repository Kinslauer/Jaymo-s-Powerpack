package com.jaymospowers.core;

import com.jaymospowers.mixin.MobGoalsAccessor;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Spiders lurk in leaves ({@link Leaves}): an idle spider now and then picks a covered spot in a nearby bush or
 * canopy, walks to the ground under it, scurries up into the leaves and clings there, hidden, until someone walks
 * past close enough to pounce on, or it grows bored and moves on.
 *
 * <p>By day they keep out of sight (Andy, 2026-12-14: "return them to hiding in bushes and leaves during the day"): a
 * spider out under the open sky in daylight soon looks for cover ({@link #DAY_HIDE_CHANCE}) and stays in it until dusk
 * (or a storm darkens the sky) instead of wandering about in the open. Small as spiders are now (Jaymo's Kingdoms'
 * half size), cover is a canopy, a leaf bush on the ground (one block high is enough), or a bushy plant it fits under
 * ({@link #COVER}: bushes, ferns, tall grass). Hidden by day it still only fights back (ruling, 2026-11-24).
 */
public final class LeafSpiders {
	/** Chance a tick (while idle, not already hiding) that a spider goes looking for leaves to hide in. */
	public static final float HIDE_CHANCE = 1.0F / 300.0F;
	/** How far it looks for a hiding spot: sideways, and up and down from its feet. */
	public static final int SEARCH_RADIUS = 10, SEARCH_UP = 8, SEARCH_DOWN = 2, SEARCH_TRIES = 40;
	/** It gives up getting there after this long. */
	public static final int TRAVEL_TICKS = 300;
	/** Once in the leaves it lurks this long (plus up to as much again) before moving on. */
	public static final int LURK_TICKS = 1200;
	/** After it moves on, it won't hide again for this long. */
	public static final int BORED_TICKS = 600;
	/** A player (not in creative or spectator) this close to a hidden spider gets pounced on, in the dark. */
	public static final double AMBUSH_RANGE = 5.0;
	/** Below this light value it's dark enough to pounce (the game's own spider rule); in daylight spiders only fight back. */
	public static final float DARK = 0.5F;
	/** How fast it scurries up into the leaves from below (blocks a tick). */
	public static final double SCURRY_SPEED = 0.2;
	/** Chance a tick (by day, out in the open, idle) that a spider goes looking for cover. */
	public static final float DAY_HIDE_CHANCE = 1.0F / 20.0F;
	/** Sky light at or above this where it stands counts as out in the open (caves and deep shade don't). */
	public static final int OPEN_SKY = 10;
	/** Columns tried for a hiding spot by day (each read from the ground up), so a bush near by is found. */
	public static final int DAY_COLUMNS = 40;
	/** At most this many paths worked out per search (a path is the costly part). */
	public static final int PATH_TRIES = 3;
	/** Bushy plants a small spider fits under (it stands in the plant's block). Sweet berries prick, so not those. */
	public static final Set<Block> COVER = Set.of(Blocks.BUSH, Blocks.FIREFLY_BUSH, Blocks.TALL_GRASS, Blocks.LARGE_FERN, Blocks.FERN,
		Blocks.DEAD_BUSH);

	/** Spiders already given the goal (goals aren't saved, so a reload gives it again to the new spider). */
	private static final Map<Spider, Boolean> GIVEN = new WeakHashMap<>();

	private LeafSpiders() {
	}

	public static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Spider spider && GIVEN.put(spider, true) == null) {
				// beside its attack (4): only one runs, as this one only wants a spider with nothing to hunt
				((MobGoalsAccessor)spider).jaymospowers$goals().addGoal(4, new HideGoal(spider));
			}
		});
	}

	/** Whether the spider's body is in leaves, or in a bushy plant. */
	static boolean hidden(Spider spider) {
		Level level = spider.level();
		BlockState feet = level.getBlockState(spider.blockPosition());
		return Leaves.is(feet) || cover(feet) || Leaves.is(level.getBlockState(BlockPos.containing(spider.getEyePosition())));
	}

	static boolean cover(BlockState state) {
		return COVER.contains(state.getBlock());
	}

	/** Daylight with the sky clear enough to see by (no storm): spiders keep to cover. */
	static boolean day(Level level) {
		return level.isBrightOutside();
	}

	/** By day, out where the sun reaches it. */
	static boolean exposed(Spider spider) {
		return day(spider.level()) && spider.level().getBrightness(LightLayer.SKY, spider.blockPosition()) >= OPEN_SKY;
	}

	private static final class HideGoal extends Goal {
		private final Spider spider;
		/** The leaves it means to hide in, and the ground under them it walks to first. */
		private @Nullable BlockPos spot;
		private @Nullable BlockPos stand;
		private int ticks;
		private int lurkFor;
		private boolean lurking;
		/** Game time it may hide again (bored of the last spot). */
		private long restUntil;

		HideGoal(Spider spider) {
			this.spider = spider;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			if (this.spider.getTarget() != null || this.spider.isVehicle() || this.spider.isPassenger()
				|| this.spider.level().getGameTime() < this.restUntil && !exposed(this.spider)) {
				return false;
			}
			if (hidden(this.spider)) {
				// already in leaves (it climbed in, or spawned there): it stays put
				this.spot = this.spider.blockPosition();
				this.stand = null;
				return true;
			}
			if (exposed(this.spider)) {
				// by day, out in the open: it soon looks for cover, trying many columns so a bush near by is found
				return this.spider.getRandom().nextFloat() < DAY_HIDE_CHANCE && this.findSpot(DAY_COLUMNS);
			}
			return this.spider.getRandom().nextFloat() < HIDE_CHANCE && this.findSpot(SEARCH_TRIES);
		}

		@Override
		public boolean canContinueToUse() {
			if (this.spider.getTarget() != null) {
				return false;
			}
			if (!this.lurking) {
				return this.ticks < TRAVEL_TICKS;
			}
			// by day it stays hidden till dusk; at night it grows bored and moves on
			return hidden(this.spider) && (day(this.spider.level()) || this.ticks < this.lurkFor);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.lurking = this.stand == null;
			this.lurkFor = LURK_TICKS + this.spider.getRandom().nextInt(LURK_TICKS + 1);
			if (this.stand != null) {
				this.spider.getNavigation().moveTo(this.stand.getX() + 0.5, this.stand.getY(), this.stand.getZ() + 0.5, 1.0);
			}
		}

		@Override
		public void stop() {
			// bored of a spot at night; by day it may find another straight away
			if (this.lurking && !day(this.spider.level())) {
				this.restUntil = this.spider.level().getGameTime() + BORED_TICKS;
			}
			this.spot = null;
			this.stand = null;
			this.lurking = false;
		}

		@Override
		public void tick() {
			this.ticks++;
			if (this.lurking) {
				this.spider.getNavigation().stop();
				this.ambush();
				return;
			}
			if (hidden(this.spider)) {
				this.lurking = true;
				this.ticks = 0;
				return;
			}
			BlockPos spot = this.spot;
			if (spot == null) {
				return;
			}
			Vec3 centre = Vec3.atBottomCenterOf(spot);
			Vec3 to = centre.subtract(this.spider.position());
			if (to.horizontalDistance() < 1.5 && to.y > 0.0) {
				// under it: up the trunk (or straight up into the bush), drifting in towards the middle
				this.spider.getNavigation().stop();
				this.spider.setDeltaMovement(to.x * 0.1, SCURRY_SPEED, to.z * 0.1);
			} else if (this.spider.getNavigation().isDone() && this.stand != null) {
				this.spider.getNavigation().moveTo(this.stand.getX() + 0.5, this.stand.getY(), this.stand.getZ() + 0.5, 1.0);
			}
		}

		/** Someone walked into reach: it drops on them. */
		private void ambush() {
			// in daylight it keeps the game's spider temper and lets them pass
			if (this.spider.getLightLevelDependentMagicValue() >= DARK) {
				return;
			}
			Player prey = this.spider.level().getNearestPlayer(this.spider, AMBUSH_RANGE);
			if (prey != null && !prey.isCreative() && !prey.isSpectator() && !prey.isInvisible() && this.spider.hasLineOfSight(prey)) {
				this.spider.setTarget(prey);
			}
		}

		/**
		 * A hiding spot near by, with ground under it the spider can walk to: covered leaves (leaves over it, or a leaf bush
		 * sitting on the ground), or a bushy plant ({@link #COVER}). Each try reads one column from the ground up.
		 */
		private boolean findSpot(int columns) {
			Level level = this.spider.level();
			BlockPos from = this.spider.blockPosition();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			int paths = 0;
			for (int i = 0; i < columns && paths < PATH_TRIES; i++) {
				int dx = this.spider.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
				int dz = this.spider.getRandom().nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
				for (int dy = -SEARCH_DOWN; dy <= SEARCH_UP; dy++) {
					BlockPos spot = from.offset(dx, dy, dz);
					BlockState state = level.getBlockState(spot);
					BlockPos stand;
					if (cover(state)) {
						// a bush or fern on firm ground: it walks straight in under it
						BlockPos below = spot.below();
						if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
							break;
						}
						stand = spot;
					} else if (Leaves.is(state)) {
						stand = this.standUnder(level, spot, at);
						// covered: leaves above it too, so it's out of sight; or a leaf bush on the ground, which a small spider fits in
						if (stand == null || !Leaves.is(level.getBlockState(spot.above())) && !stand.equals(spot)) {
							continue;
						}
					} else {
						continue;
					}
					paths++;
					if (this.spider.getNavigation().createPath(stand, 1) == null) {
						break;
					}
					this.spot = spot;
					this.stand = stand;
					return true;
				}
			}
			return false;
		}

		/** The ground under the leaves at {@code spot} (the air over the first solid block), or null if there's none near. */
		private @Nullable BlockPos standUnder(Level level, BlockPos spot, BlockPos.MutableBlockPos at) {
			at.set(spot);
			for (int down = 0; down <= SEARCH_UP + SEARCH_DOWN && at.getY() > level.getMinY(); down++) {
				at.move(0, -1, 0);
				BlockState state = level.getBlockState(at);
				if (!state.isAir() && !Leaves.is(state)) {
					return state.getCollisionShape(level, at).isEmpty() ? null : at.above();
				}
			}
			return null;
		}
	}
}
