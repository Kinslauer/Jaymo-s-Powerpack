package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomBlocks;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lookout in a Blossom village's watch tower (Andy's Mohknee pick mo-watch: "Somebody in each watchtower with a lamp").
 * The tower ({@link Blossom#watchTower}) stands out on the way to the village's torii. One of the village's own is made its
 * archer and posted on the deck, and is held to it as a realm's wall archers are ({@link WallArchers#step}). From dusk to
 * dawn they have a lantern in their other hand.
 * <p>
 * Nothing is saved for it: a village's front is known ({@link WalledTowns#frontOf}), so its tower is looked for along that
 * way by the lantern under its roof, which finds the towers of villages raised before this too. A lookout who is killed leaves
 * a place to fill, and the village takes on another when its time to hire comes ({@link Economy}). A tower pulled down
 * lets its lookout go.
 */
final class TowerWatch {
	/** How often (ticks) the towers are looked to, and how long a tower found (or not) is taken as it was. */
	static final int LOOK_TICKS = 20 * 10, LOOK_AGAIN = 20 * 60 * 5;
	/** How far over or under its bell a village's tower lantern is looked for (blocks). */
	static final int HEIGHTS = 32;
	/** The deck's standing room is this far under the lantern. */
	static final int UNDER_LANTERN = 4;
	/** How far from the bell a village's lookout is looked for, once the tower is gone. */
	static final double FAR = 96.0;
	/** On a lookout with our lantern in hand (one they were given by somebody else is left alone). */
	private static final String LAMP_TAG = "jaymoskingdoms.tower_lamp";

	/** Where a village's lookout stands (null: no tower), and when that was looked for. */
	private record Tower(@Nullable BlockPos post, long at) {
	}

	private static final Map<Integer, Tower> TOWERS = new HashMap<>();

	private TowerWatch() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TowerWatch::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOWERS.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (!McaCompat.LOADED || level.getGameTime() % LOOK_TICKS != 11) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.type() == FactionType.VILLAGE && !f.fallen() && level.isPositionEntityTicking(f.seat()) && BlossomVillages.blossom(level, f)) {
				look(level, f);
			}
		}
	}

	/** {@code f}'s tower gets a lookout if it never had one, and the lookout their lantern by night. */
	static void look(ServerLevel level, Faction f) {
		if (!Loaded.made(level, f.seat(), f.seat().relative(front(level, f), BlossomVillages.WATCH_MIN + BlossomVillages.WATCH_SPREAD))) {
			return;
		}
		BlockPos post = post(level, f);
		int archers = f.holdings().count(Folk.ARCHER);
		if (post == null) {
			if (archers > 0) {
				dismiss(level, f);
			}
			return;
		}
		if (archers == 0) {
			// (one who was killed is a place to fill, when the village next hires)
			if (f.holdings().vacancies().getOrDefault(Folk.roleName(Folk.ARCHER), 0) == 0) {
				enlist(level, f);
			}
			return;
		}
		boolean night = HallWatch.watchAt(Royals.timeOfDay(level)) >= 0;
		for (Worker w : lookouts(level, f, new AABB(post).inflate(WallArchers.LEASH))) {
			lamp(w.mob(), night);
		}
	}

	/** One of {@code f}'s own (or somebody new) made its lookout and set on the deck, counted in its roster; null with no tower or without MCA. */
	static @Nullable Worker enlist(ServerLevel level, Faction f) {
		BlockPos post = post(level, f);
		Worker w = post == null ? null : McaCompat.enlist(level, f, Folk.ARCHER, f.seat(), post, 1);
		if (w != null) {
			w.mob().snapTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, front(level, f).toYRot(), 0.0F);
			Factions.update(level.getServer(), f.id(), x -> x.withHoldings(x.holdings().adjust(Folk.ARCHER, 1)));
		}
		return w;
	}

	/** The tower is gone: its lookout goes back to being one of the village. */
	private static void dismiss(ServerLevel level, Faction f) {
		for (Worker w : lookouts(level, f, new AABB(f.seat()).inflate(FAR))) {
			lamp(w.mob(), false);
			McaCompat.discharge(w.mob());
			Factions.update(level.getServer(), f.id(), x -> x.withHoldings(x.holdings().adjust(Folk.ARCHER, -1)));
		}
	}

	private static List<Worker> lookouts(ServerLevel level, Faction f, AABB box) {
		return Workers.near(level, box, w -> w.isAlive() && w.role() == Folk.ARCHER && w.factionId() == f.id());
	}

	/** Puts a lantern in {@code mob}'s free hand, or takes ours out of it. */
	static void lamp(PathfinderMob mob, boolean lit) {
		ItemStack held = mob.getItemBySlot(EquipmentSlot.OFFHAND);
		if (lit && held.isEmpty()) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.LANTERN));
			mob.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
			mob.addTag(LAMP_TAG);
		} else if (!lit && mob.removeTag(LAMP_TAG) && held.is(Items.LANTERN)) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
	}

	/** The lookout's way up: how fast they climb, and how hard they step off at the top (blocks a tick). */
	private static final double CLIMB = 0.2, STEP_OFF = 0.15;

	/**
	 * A lookout down off the deck goes to the foot of the tower's ladder and up it (a villager's own way-finding has no climb
	 * up a ladder in the middle of a tower: they'd stand under the deck). True while they're on their way; false on the
	 * deck, or on any post but a tower's ({@link WallArchers#step}).
	 */
	static boolean climb(ServerLevel level, PathfinderMob mob, BlockPos post) {
		boolean low = mob.getY() < post.getY() - 1.5;
		if (!low && mob.getBlockX() == post.getX() && mob.getBlockZ() == post.getZ() || !stands(level, post)) {
			return false;
		}
		BlockPos top = null;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos at = post.relative(d).below();
			if (level.getBlockState(at).is(BlockTags.CLIMBABLE)) {
				top = at;
			}
		}
		if (top == null) {
			return false;
		}
		BlockPos foot = top;
		while (level.getBlockState(foot.below()).is(BlockTags.CLIMBABLE)) {
			foot = foot.below();
		}
		double x = top.getX() + 0.5 - mob.getX(), z = top.getZ() + 0.5 - mob.getZ();
		if (mob.getBlockX() == top.getX() && mob.getBlockZ() == top.getZ() && mob.getY() > foot.getY() - 0.5 && mob.getY() < post.getY() + 1.0) {
			// on the ladder: up it, and off onto the deck
			mob.getNavigation().stop();
			boolean up = mob.getY() >= post.getY();
			mob.setDeltaMovement(up ? (post.getX() - top.getX()) * STEP_OFF : x * CLIMB, up ? 0.0 : CLIMB, up ? (post.getZ() - top.getZ()) * STEP_OFF : z * CLIMB);
			mob.resetFallDistance();
			return true;
		}
		if (!low) {
			return false;
		}
		// (the post the ladder hangs on stands behind it: from there they go round to its open side first)
		BlockState rungs = level.getBlockState(foot);
		BlockPos front = rungs.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? foot.relative(rungs.getValue(BlockStateProperties.HORIZONTAL_FACING)) : foot;
		if (x * x + z * z < 4.0 && Math.abs(mob.getY() - foot.getY()) < 1.0
			&& (mob.getBlockX() == front.getX() && mob.getBlockZ() == front.getZ() || open(level, mob, new Vec3(x, foot.getY() - mob.getY(), z)))) {
			mob.getNavigation().stop();
			mob.getMoveControl().setWantedPosition(top.getX() + 0.5, foot.getY(), top.getZ() + 0.5, WallArchers.RETURN_SPEED);
		} else {
			// A path can finish beside the approach square, still too far to take the ladder.
			Vec3 approach = Vec3.atBottomCenterOf(front);
			Vec3 step = approach.subtract(mob.position());
			if (step.horizontalDistanceSqr() < 4.0 && Math.abs(step.y) < 1.0 && open(level, mob, step)) {
				mob.getNavigation().stop();
				mob.getMoveControl().setWantedPosition(approach.x, approach.y, approach.z, WallArchers.RETURN_SPEED);
			} else if (mob.getNavigation().isDone() || mob.tickCount % 20 == 0) {
				mob.getNavigation().moveTo(mob.getNavigation().createPath(front, 0), WallArchers.RETURN_SPEED);
			}
		}
		return true;
	}

	/** Nothing solid stands in {@code mob}'s way over the next {@code step}. */
	private static boolean open(ServerLevel level, PathfinderMob mob, Vec3 step) {
		AABB body = mob.getBoundingBox().deflate(0.05);
		for (int i = 1; i <= 4; i++) {
			if (!level.noCollision(mob, body.move(step.scale(i / 4.0)))) {
				return false;
			}
		}
		return true;
	}

	private static Direction front(ServerLevel level, Faction f) {
		return WalledTowns.frontOf(level.getServer(), f);
	}

	/** Where {@code f}'s lookout stands: the middle of its tower's deck; null with no tower. */
	static @Nullable BlockPos post(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Tower known = TOWERS.get(f.id());
		if (known == null || now - known.at() >= LOOK_AGAIN || known.post() != null && !stands(level, known.post())) {
			known = new Tower(find(level, f.seat(), front(level, f)), now);
			TOWERS.put(f.id(), known);
		}
		return known.post();
	}

	/** The deck of the tower that stands out from {@code bell} toward {@code front}, found by its lantern. */
	static @Nullable BlockPos find(ServerLevel level, BlockPos bell, Direction front) {
		for (int r = BlossomVillages.WATCH_MIN; r < BlossomVillages.WATCH_MIN + BlossomVillages.WATCH_SPREAD; r++) {
			BlockPos out = bell.relative(front, r);
			if (!Loaded.made(level, out)) {
				continue;
			}
			for (int y = -HEIGHTS; y <= HEIGHTS; y++) {
				BlockPos post = out.above(y - UNDER_LANTERN);
				if (stands(level, post)) {
					return post;
				}
			}
		}
		return null;
	}

	/** {@code post} is on a tower's deck: the lantern over it, room to stand, and a floor. */
	private static boolean stands(ServerLevel level, BlockPos post) {
		return level.getBlockState(post.above(UNDER_LANTERN)).is(BlossomBlocks.PAPER_LANTERN) && level.getBlockState(post).isAir()
			&& level.getBlockState(post.above()).isAir() && level.getBlockState(post.below()).isFaceSturdy(level, post.below(), Direction.UP);
	}
}
