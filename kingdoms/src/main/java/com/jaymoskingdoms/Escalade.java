package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.BreakOff;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (siege-war-escalade) A great war's party, from a realm that can afford siege engines, goes over the walls of the seat it
 * besieges as well as through its gate: {@link #LADDER_MEN} of its guards each carry a {@link SiegeLadder} and stand it
 * against the seat's wall in a wave, and two more push a {@link SiegeTower}, carried in parts, up to the wall and put it up
 * there. In each wave after that its soldiers go up them one at a time onto the wall. In memory, as the parties are.
 *
 * <p>(walled-city pick s1) Against a city wall the world raised ({@link CitySieges}) any realm's party brings ladders,
 * {@link CitySieges#LADDER_MEN} of them, long enough for most of its stretches ({@link SiegeLadder#MOST}), and stands them
 * against the party's front; a great war's tower there is a great tower ({@link SiegeTower#GREAT_TYPE}), as high as the
 * wall. A front whose face stands taller than a ladder over the land outside (on a steep hillside) takes none.
 */
final class Escalade {
	/** Guards who carry a ladder each. */
	static final int LADDER_MEN = 2;
	/** How often (ticks) one who's found nothing looks again for a stretch of wall, and how far round him he looks (blocks). */
	static final int LOOK_EVERY = 60, SEARCH = 16, SEARCH_HEIGHT = 5;
	/** The walls a ladder's worth standing against, and those a tower's platform meets (blocks high). */
	static final int LADDER_LOW = 3, TOWER_LOW = 4, TOWER_HIGH = 6;
	/** How near the foot a ladder is stood up from, and a climber goes up from; how far off a climber is sent from (blocks). */
	static final double LADDER_REACH = 2.5, FOOT_REACH = 2.0, SEND_REACH = 24.0;
	/** One soldier goes up each way this often (ticks). */
	static final int CLIMB_EVERY = 40;
	/** A tower on the march is set down this far short of the seat (blocks). */
	static final double TOWER_STANDOFF = 30.0;
	/** The tower's last stretch, inched on, each time it's seen to (blocks). */
	static final double TOWER_INCH = 0.5;

	/** A ladder man: his own off hand (given back), where he means to stand his ladder, and whether it's up. */
	static final class Man {
		final UUID id;
		final ItemStack offhand;
		@Nullable BlockPos foot;
		@Nullable Direction face;
		long lookAt;
		boolean raised;

		Man(UUID id, ItemStack offhand) {
			this.id = id;
			this.offhand = offhand;
		}
	}

	/** A ladder up the wall: its foot and top rung, the way it faces, and the soldier on his way to it. */
	static final class Way {
		final BlockPos foot, top;
		final Direction face;
		@Nullable UUID climber;
		long next;

		Way(BlockPos foot, BlockPos top, Direction face) {
			this.foot = foot;
			this.top = top;
			this.face = face;
		}
	}

	/** A party's ladders, its tower, and where the tower's to go. */
	static final class State {
		final List<Man> men = new ArrayList<>();
		final List<Way> ways = new ArrayList<>();
		@Nullable UUID tower, towerClimber;
		@Nullable Vec3 towerAt;
		float towerYaw;
		long towerLook, towerNext;
	}

	/** A spot at the foot of the wall, and the way out from it. */
	private record Foot(BlockPos pos, Direction face) {
	}

	private Escalade() {
	}

	// ---- mustering ---------------------------------------------------------------------------------------------------

	/** At the muster of a great war's party on {@code goal}: its ladder men, and a tower in parts with its two to push it. */
	static void muster(ServerLevel level, WarParties.Party party, Faction from, BlockPos goal, BlockPos muster, boolean great) {
		if (party.home != null || !from.type().isRealm()) {
			return;
		}
		// (walled-city pick s1) against a city known to stand behind a wall, any realm's party brings ladders
		Faction target = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		boolean walled = target != null && CitySieges.walledKnown(level.getServer(), target);
		great &= from.treasury() >= SiegeTrain.ENGINE_TREASURY;
		if (!great && !walled) {
			return;
		}
		List<PathfinderMob> guards = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && m instanceof Worker w && w.role() == Folk.GUARD && !party.crew.contains(id)
				&& !m.isPassenger() && !m.entityTags().contains(WarParties.CASTER_TAG) && !sapper(party, id)) {
				guards.add(m);
			}
		}
		State st = new State();
		for (int i = 0; i < (walled ? CitySieges.LADDER_MEN : LADDER_MEN) && !guards.isEmpty() && free(party, st) > SiegeTrain.MARCHERS_KEPT; i++) {
			PathfinderMob m = guards.removeLast();
			st.men.add(new Man(m.getUUID(), m.getItemBySlot(EquipmentSlot.OFFHAND).copy()));
			m.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(SiegeLadder.ITEM));
		}
		if (great && guards.size() >= SiegeTrain.CREW && free(party, st) - SiegeTrain.CREW >= SiegeTrain.MARCHERS_KEPT) {
			double dx = muster.getX() - goal.getX(), dz = muster.getZ() - goal.getZ();
			double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
			// (behind the rest of the train)
			double behind = SiegeTrain.MUSTER_BEHIND * 3.0;
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(muster.getX() + dx / len * behind, muster.getY(), muster.getZ() + dz / len * behind));
			if (level.getFluidState(at).isEmpty() && level.getFluidState(at.below()).isEmpty()) {
				// (walled-city pick s1) a great tower, as high as a city wall, against a city the world walled
				SiegeTower tower = new SiegeTower(target != null && CityGates.known(target) ? SiegeTower.GREAT_TYPE : SiegeTower.TYPE, level);
				tower.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) (Mth.atan2(dx, -dz) * Mth.RAD_TO_DEG), 0.0F);
				tower.setDown(null);
				tower.haul = new Haul();
				level.addFreshEntity(tower);
				for (int n = 0; n < SiegeTrain.CREW; n++) {
					SiegeTrain.enlist(party, tower.haul, guards.removeLast());
				}
				party.engines.add(tower.getUUID());
				st.tower = tower.getUUID();
			}
		}
		if (!st.men.isEmpty() || st.tower != null) {
			party.escalade = st;
		}
	}

	/**
	 * (walled-city pick s1) {@code party}'s siege of a walled city begins ({@link CitySieges}): ladders handed out from the
	 * baggage to {@link CitySieges#LADDER_MEN} of its guards, if it didn't know of the wall at its muster, and a tower it
	 * brought but hasn't put up taken apart and put together again as a great tower, as high as the city wall.
	 */
	static void forCity(ServerLevel level, WarParties.Party party, Faction from, CitySieges.Front front) {
		if (!from.type().isRealm()) {
			return;
		}
		State st = party.escalade != null ? party.escalade : new State();
		List<PathfinderMob> guards = new ArrayList<>();
		for (UUID id : party.soldiers) {
			if (level.getEntity(id) instanceof PathfinderMob m && m instanceof Worker w && w.role() == Folk.GUARD && !party.crew.contains(id)
				&& !party.holders.contains(id) && !m.isPassenger() && !m.entityTags().contains(WarParties.CASTER_TAG) && !sapper(party, id)
				&& !ladderMan(st, id)) {
				guards.add(m);
			}
		}
		for (int i = st.men.size(); i < CitySieges.LADDER_MEN && !guards.isEmpty() && free(party, st) > SiegeTrain.MARCHERS_KEPT; i++) {
			PathfinderMob m = guards.removeLast();
			st.men.add(new Man(m.getUUID(), m.getItemBySlot(EquipmentSlot.OFFHAND).copy()));
			m.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(SiegeLadder.ITEM));
		}
		if (front.wall != null && st.tower != null && level.getEntity(st.tower) instanceof SiegeTower t && t.getType() == SiegeTower.TYPE && !t.warPlaced
			&& t.haul != null) {
			SiegeTower great = new SiegeTower(SiegeTower.GREAT_TYPE, level);
			great.snapTo(t.getX(), t.getY(), t.getZ(), t.getYRot(), 0.0F);
			great.setDown(null);
			great.haul = t.haul;
			level.addFreshEntity(great);
			int at = party.engines.indexOf(t.getUUID());
			if (at >= 0) {
				party.engines.set(at, great.getUUID());
			} else {
				party.engines.add(great.getUUID());
			}
			st.tower = great.getUUID();
			t.discard();
		}
		if (!st.men.isEmpty() || st.tower != null) {
			party.escalade = st;
		}
	}

	/** {@code party}'s soldiers not crewing, carrying a ladder or sapping. */
	private static int free(WarParties.Party party, State st) {
		return party.soldiers.size() - party.crew.size() - party.sappers.size() - st.men.size();
	}

	private static boolean sapper(WarParties.Party party, UUID id) {
		for (Sappers.Sapper s : party.sappers) {
			if (s.id.equals(id)) {
				return true;
			}
		}
		return false;
	}

	// ---- the waves ---------------------------------------------------------------------------------------------------

	/** {@code mob} is one of {@code party}'s at the walls now: a ladder man on his way, or a soldier sent up (the party walks him). */
	static boolean busy(WarParties.Party party, PathfinderMob mob) {
		State st = party.escalade;
		if (st == null || party.phase != WarParties.Phase.SIEGE || party.lull) {
			return false;
		}
		UUID id = mob.getUUID();
		if (id.equals(st.towerClimber)) {
			return true;
		}
		for (Man man : st.men) {
			if (man.id.equals(id)) {
				return !man.raised && man.foot != null;
			}
		}
		for (Way way : st.ways) {
			if (id.equals(way.climber)) {
				return true;
			}
		}
		return false;
	}

	/** One step of {@code party}'s ladders and tower in a wave on {@code target}'s seat at {@code goal}. */
	static void drive(ServerLevel level, WarParties.Party party, @Nullable Faction target, BlockPos goal, long now) {
		State st = party.escalade;
		if (st == null || target == null) {
			return;
		}
		if (level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			for (Man man : st.men) {
				carry(level, party, st, man, target, goal, now);
			}
		}
		st.ways.removeIf(way -> !level.getBlockState(way.foot).is(SiegeLadder.BLOCK) || !SiegeLadder.top(level, way.foot).equals(way.top));
		for (Way way : st.ways) {
			way.climber = send(level, party, st, way.climber, Vec3.atBottomCenterOf(way.foot), now >= way.next, m -> {
				if (up(level, m, way.top.relative(way.face.getOpposite()))) {
					way.next = now + CLIMB_EVERY;
					return true;
				}
				return false;
			});
		}
		tower(level, party, st, target, goal, now);
	}

	/** A ladder man takes his ladder to the nearest stretch of the seat's wall it fits and stands it there. */
	private static void carry(ServerLevel level, WarParties.Party party, State st, Man man, Faction target, BlockPos goal, long now) {
		if (man.raised || !(level.getEntity(man.id) instanceof PathfinderMob m) || !m.isAlive() || Downed.isDowned(m) || Rulers.target(m) != null) {
			return;
		}
		if (man.foot == null || SiegeLadder.fit(level, man.foot, man.face) == null) {
			man.foot = null;
			if (now < man.lookAt) {
				return;
			}
			man.lookAt = now + LOOK_EVERY;
			// (walled-city pick s1) before a city wall, the ladders go up its front: he goes there first
			BlockPos front = CitySieges.scaleAt(party);
			if (front != null && m.distanceToSqr(Vec3.atBottomCenterOf(front)) > CitySieges.LADDER_NEAR * CitySieges.LADDER_NEAR) {
				m.getNavigation().moveTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5, WarParties.MARCH_SPEED);
				return;
			}
			Foot f = front != null ? foot(level, target.id(), goal, front, m.position(), CitySieges.LADDER_LOW, SiegeLadder.MOST - 1, null)
				: foot(level, target.id(), goal, m.blockPosition(), m.position(), LADDER_LOW, SiegeLadder.MOST - 1, null);
			if (f == null) {
				// nothing near: on toward the seat
				m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, WarParties.MARCH_SPEED);
				return;
			}
			man.foot = f.pos();
			man.face = f.face();
		}
		if (m.distanceToSqr(Vec3.atBottomCenterOf(man.foot)) > LADDER_REACH * LADDER_REACH) {
			if (m.getNavigation().isDone()) {
				m.getNavigation().moveTo(man.foot.getX() + 0.5, man.foot.getY(), man.foot.getZ() + 0.5, WarParties.MARCH_SPEED);
			}
			return;
		}
		m.getNavigation().stop();
		BlockPos[] rungs = SiegeLadder.fit(level, man.foot, man.face);
		if (rungs != null && SiegeLadder.raise(level, man.foot, man.face)) {
			man.raised = true;
			m.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			m.setItemSlot(EquipmentSlot.OFFHAND, man.offhand);
			st.ways.add(new Way(rungs[0], rungs[rungs.length - 1], man.face));
		}
	}

	/** The tower: pushed to the nearest stretch of wall it meets, put up there by its two, then climbed. */
	private static void tower(ServerLevel level, WarParties.Party party, State st, Faction target, BlockPos goal, long now) {
		if (st.tower == null || !(level.getEntity(st.tower) instanceof SiegeTower t) || !t.isAlive() || t.haul == null) {
			st.tower = null;
			st.towerClimber = null;
			return;
		}
		if (!t.warPlaced) {
			List<PathfinderMob> crew = t.haul.crew(level);
			if (crew.isEmpty()) {
				return;
			}
			if (st.towerAt == null || !room(level, st.towerAt, t.getType())) {
				st.towerAt = null;
				t.haul.to = null;
				if (now < st.towerLook) {
					return;
				}
				st.towerLook = now + LOOK_EVERY;
				// (walled-city pick s1) a great tower goes to the front of a city wall, and meets only a wall as high as itself
				BlockPos front = CitySieges.scaleAt(party);
				boolean tall = t.getType() == SiegeTower.GREAT_TYPE;
				Foot f = front != null && t.distanceToSqr(Vec3.atBottomCenterOf(front)) > SEARCH * SEARCH ? null
					: foot(level, target.id(), goal, front != null ? front : t.blockPosition(), t.position(), tall ? CitySieges.TOWER_LOW : TOWER_LOW,
						tall ? CitySieges.TOWER_HIGH : TOWER_HIGH, t.getType());
				if (f == null) {
					// nothing near: on toward the seat (the front, at a city wall)
					BlockPos to = front != null ? front : goal;
					Vec3 on = new Vec3(to.getX() + 0.5, t.getY(), to.getZ() + 0.5);
					t.haul.to = on;
					SiegeTrain.push(t, crew, on);
					return;
				}
				st.towerAt = centre(f);
				Direction in = f.face().getOpposite();
				st.towerYaw = (float) (Mth.atan2(-in.getStepX(), in.getStepZ()) * Mth.RAD_TO_DEG);
			}
			Vec3 at = st.towerAt;
			double gap = Math.sqrt(t.distanceToSqr(at.x, t.getY(), at.z));
			if (gap >= Haul.ARRIVE) {
				t.haul.to = new Vec3(at.x, t.getY(), at.z);
				SiegeTrain.push(t, crew, t.haul.to);
				return;
			}
			t.haul.to = null;
			// the last of the way inched on by hand, then squared to the wall and put up there
			Vec3 by = new Vec3(at.x - t.getX(), 0.0, at.z - t.getZ());
			if (gap > 0.2) {
				by = by.normalize().scale(Math.min(gap, TOWER_INCH));
				if (level.noCollision(t, t.getBoundingBox().move(by))) {
					t.setPos(t.getX() + by.x, t.getY(), t.getZ() + by.z);
					return;
				}
			}
			t.setYRot(st.towerYaw);
			t.warPlaced = true;
			for (PathfinderMob hand : crew) {
				hand.setHomeTo(t.blockPosition(), SiegeTrain.CREW_KEEP);
			}
			return;
		}
		if (!t.finished()) {
			return;
		}
		// those on its top go over onto the wall
		for (LivingEntity on : t.onTop()) {
			if (on instanceof PathfinderMob m && party.soldiers.contains(m.getUUID())) {
				// (a great tower stands over the lower stretches of a city wall: they drop down onto it)
				over(level, m, t.frontOfTop(), t.getType() == SiegeTower.GREAT_TYPE ? -8 : -2);
			}
		}
		Vec3 back = t.position().add(new Vec3(0.0, 0.0, -(SiegeTower.WIDTH * 0.5 + 0.6)).yRot(-t.getYRot() * Mth.DEG_TO_RAD));
		st.towerClimber = send(level, party, st, st.towerClimber, back, now >= st.towerNext, m -> {
			if (t.climb(m)) {
				st.towerNext = now + CLIMB_EVERY;
				return true;
			}
			return false;
		});
	}

	/** What climbs a way up: true once he's gone up. */
	private interface Climb {
		boolean up(PathfinderMob m);
	}

	/**
	 * The soldier on his way to the foot at {@code foot} walked on to it, and sent up when he's there; with nobody on his
	 * way (and {@code due}), the nearest free soldier sent. Who's on his way now, or null.
	 */
	private static @Nullable UUID send(ServerLevel level, WarParties.Party party, State st, @Nullable UUID climber, Vec3 foot, boolean due, Climb climb) {
		PathfinderMob m = climber != null && level.getEntity(climber) instanceof PathfinderMob c && c.isAlive() && !Downed.isDowned(c)
			&& Rulers.target(c) == null && c.distanceToSqr(foot) < SEND_REACH * SEND_REACH * 2.0 ? c : null;
		if (m == null) {
			if (!due) {
				return null;
			}
			m = nearest(level, party, st, foot);
			if (m == null) {
				return null;
			}
		}
		double dx = m.getX() - foot.x, dz = m.getZ() - foot.z;
		if (dx * dx + dz * dz < FOOT_REACH * FOOT_REACH && Math.abs(m.getY() - foot.y) < 2.0) {
			m.getNavigation().stop();
			return climb.up(m) ? null : m.getUUID();
		}
		if (m.getNavigation().isDone() || climber == null) {
			m.getNavigation().moveTo(foot.x, foot.y, foot.z, WarParties.MARCH_SPEED);
		}
		return m.getUUID();
	}

	/** The nearest of {@code party}'s soldiers free to go up at {@code foot}, not already up, or null. */
	private static @Nullable PathfinderMob nearest(ServerLevel level, WarParties.Party party, State st, Vec3 foot) {
		PathfinderMob best = null;
		double bestD = SEND_REACH * SEND_REACH;
		for (UUID id : party.soldiers) {
			if (!(level.getEntity(id) instanceof PathfinderMob m) || !(m instanceof Worker) || !m.isAlive() || Downed.isDowned(m) || m.isPassenger()
				|| party.holders.contains(id) || party.crew.contains(id) || sapper(party, id) || Rulers.target(m) != null || BreakOff.away(m)
				|| m.getY() > foot.y + 2.0 || busy(party, m) || ladderMan(st, id)) {
				continue;
			}
			double d = m.distanceToSqr(foot);
			if (d < bestD) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	private static boolean ladderMan(State st, UUID id) {
		for (Man man : st.men) {
			if (man.id.equals(id) && !man.raised) {
				return true;
			}
		}
		return false;
	}

	/** Up a ladder onto the wall's top at {@code stand}. True if there was room. */
	private static boolean up(ServerLevel level, PathfinderMob m, BlockPos stand) {
		AABB room = m.getDimensions(m.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(stand));
		if (!level.noCollision(m, room)) {
			return false;
		}
		m.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
		m.resetFallDistance();
		level.playSound(null, stand, SoundEvents.LADDER_STEP, SoundSource.HOSTILE, 1.0F, 0.9F);
		return true;
	}

	/** Off a tower's top onto the wall in front of it, where there's footing near its height. */
	private static void over(ServerLevel level, PathfinderMob m, BlockPos front, int lowest) {
		for (int dy = 1; dy >= lowest; dy--) {
			BlockPos at = front.above(dy);
			BlockPos under = at.below();
			if (level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) && up(level, m, at)) {
				return;
			}
		}
	}

	/** Where a tower stands at {@code f}: square against the wall, its front a hair off it. */
	private static Vec3 centre(Foot f) {
		double out = SiegeTower.WIDTH * 0.5 - 0.5 + 0.05;
		return Vec3.atBottomCenterOf(f.pos()).add(f.face().getStepX() * out, 0.0, f.face().getStepZ() * out);
	}

	/** A tower would fit standing at {@code at}. */
	private static boolean room(ServerLevel level, Vec3 at, net.minecraft.world.entity.EntityType<?> type) {
		AABB box = type.getDimensions().makeBoundingBox(at);
		BlockPos under = BlockPos.containing(at).below();
		return level.noCollision(box) && level.getBlockState(under).isFaceSturdy(level, under, Direction.UP);
	}

	/**
	 * The nearest spot to {@code from} (within {@link #SEARCH} of {@code around}) at the foot of a wall on the {@code target}
	 * realm's land, facing out from its seat at {@code goal}, between {@code low} and {@code high} blocks high, that a
	 * ladder fits against or (with {@code tower}, its type) a tower has room before; or null.
	 */
	private static @Nullable Foot foot(ServerLevel level, int target, BlockPos goal, BlockPos around, Vec3 from, int low, int high,
		net.minecraft.world.entity.@Nullable EntityType<?> tower) {
		Faction whose = Factions.get(level.getServer(), target);
		Foot best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(around.offset(-SEARCH, -SEARCH_HEIGHT, -SEARCH), around.offset(SEARCH, SEARCH_HEIGHT, SEARCH))) {
			BlockState here = level.getBlockState(p);
			if (!here.canBeReplaced() || !here.getFluidState().isEmpty()) {
				continue;
			}
			BlockPos under = p.below();
			if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) || !Loaded.made(level, p)) {
				continue;
			}
			double d = from.distanceToSqr(Vec3.atCenterOf(p));
			if (d >= bestD) {
				continue;
			}
			for (Direction face : Direction.Plane.HORIZONTAL) {
				// (the face looks out from the seat)
				if (face.getStepX() * (p.getX() - goal.getX()) + face.getStepZ() * (p.getZ() - goal.getZ()) <= 0) {
					continue;
				}
				BlockPos wall = p.relative(face.getOpposite());
				int h = 0;
				while (h <= high && level.getBlockState(wall.above(h)).isFaceSturdy(level, wall.above(h), face)) {
					h++;
				}
				if (h < low || h > high) {
					continue;
				}
				if (tower != null ? !room(level, centre(new Foot(p, face)), tower) : SiegeLadder.fit(level, p, face) == null) {
					continue;
				}
				Faction there = Factions.at(level.getServer(), level, wall);
				// (walled-city picks) a city's wall is its own, though it stands past the land it claims
				if ((there == null || there.id() != target) && !(there == null && whose != null && CitySieges.wallOf(level, whose, wall))) {
					continue;
				}
				best = new Foot(p.immutable(), face);
				bestD = d;
				break;
			}
		}
		return best;
	}

	// ---- the end -----------------------------------------------------------------------------------------------------

	/** {@code party}'s siege is over: ladders still carried put down (their shields taken up), those standing taken down. */
	static void end(ServerLevel level, WarParties.Party party) {
		State st = party.escalade;
		if (st == null) {
			return;
		}
		for (Man man : st.men) {
			if (!man.raised && level.getEntity(man.id) instanceof PathfinderMob m && m.isAlive()) {
				m.setItemSlot(EquipmentSlot.OFFHAND, man.offhand);
			}
		}
		for (Way way : st.ways) {
			if (level.getBlockState(way.foot).is(SiegeLadder.BLOCK)) {
				SiegeLadder.takeDown(level, way.foot, false);
			}
		}
		party.escalade = null;
	}
}
