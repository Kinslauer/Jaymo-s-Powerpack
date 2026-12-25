package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Deck;
import com.jaymoskingdoms.sailing.Sailing;
import com.jaymoskingdoms.sailing.Ship;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The life aboard ({@link ShipLife}) of the pillagers' ships that lie at anchor: the long ships and Towns and Towers' own,
 * from when the world made them until their camp puts to sea ({@link PillagerShips}), and those that can't. Andy
 * (2026-12-23) met one like that, her illagers only standing about. Her illagers are as they were made, on their own feet:
 * they walk her deck by their own pathfinding, sit on ground seats ({@link GroundSeats}), and leave it all for a foe.
 */
final class MooredLife {
	/** Her deck and who's on it are looked at this often (ticks). */
	private static final int LOOK = 20;
	private static final double SPEED = 0.8;

	/** One ship at anchor: her helm, her decks, the box round them, and her people's life. */
	private static final class Moored implements ShipLife.Stage {
		final BlockPos helm;
		final Ship.Moored ship;
		final AABB box;
		final ShipLife.Life life = new ShipLife.Life();
		List<LivingEntity> hands = List.of();
		@Nullable UUID captain;
		Map<UUID, Vec3> gunners = Map.of();
		boolean near;

		Moored(BlockPos helm, Ship.Moored ship) {
			this.helm = helm;
			this.ship = ship;
			AABB box = new AABB(helm);
			for (Vec3 p : ship.deck().places.values()) {
				box = box.minmax(new AABB(ship.world(p), ship.world(p)));
			}
			this.box = box.inflate(1.0);
		}

		@Override
		public Deck deck() {
			return this.ship.deck();
		}

		@Override
		public Vec3 at(LivingEntity hand) {
			return this.ship.local(hand.position());
		}

		@Override
		public float yaw() {
			return this.ship.yaw();
		}

		@Override
		public Vec3 helm() {
			return this.ship.local(Vec3.atBottomCenterOf(this.helm)).add(0.0, 0.0, -1.0);
		}

		@Override
		public @Nullable Vec3 gun(LivingEntity gunner) {
			return this.gunners.get(gunner.getUUID());
		}

		@Override
		public boolean send(LivingEntity hand, Vec3 to, double pace, long now) {
			Vec3 at = this.ship.world(to);
			// (to the very place: moveTo by where it is counts the block beside it as there, and one a block off his work never starts it)
			return hand instanceof Mob m && !m.isPassenger() && m.getNavigation().moveTo(m.getNavigation().createPath(at.x, at.y, at.z, 0), SPEED);
		}

		@Override
		public boolean walking(LivingEntity hand) {
			return hand instanceof Mob m && !m.getNavigation().isDone();
		}

		@Override
		public void hold(LivingEntity hand) {
			if (hand instanceof Mob m) {
				m.getNavigation().stop();
			}
		}

		@Override
		public void settle(LivingEntity hand, Vec3 spot, boolean lying, float face) {
			if (!(hand instanceof Mob m)) {
				return;
			}
			if (lying) {
				CampNights.lay(m, CampNights.LIE);
				return;
			}
			Vec3 top = this.ship.world(spot).add(0.0, ShipLife.SIT_DROP, 0.0);
			BlockPos under = BlockPos.containing(top.x, top.y + 0.01, top.z);
			GroundSeats.sitOn(m, under, top.y - under.getY(), this.ship.yaw() + face);
		}

		@Override
		public void rise(LivingEntity hand, Vec3 stand) {
			if (hand instanceof Mob m) {
				GroundSeats.standUp(m);
			}
		}
	}

	/** Each ship at anchor looked at so far, by her helm (packed). */
	private static final Map<Long, Moored> SHIPS = new HashMap<>();
	/** The helms near a player whose ship couldn't be told from what's round her: not looked at again till they've gone. */
	private static final Set<Long> NO_SHIP = new HashSet<>();

	private MooredLife() {
	}

	static void clear() {
		SHIPS.clear();
		NO_SHIP.clear();
	}

	/** What's known of the ship whose helm is at {@code helm}, for a log or a test. */
	static String tell(ServerLevel level, BlockPos helm) {
		Moored m = SHIPS.get(helm.asLong());
		return m == null ? "no ship at anchor there (ticking " + level.isPositionEntityTicking(helm) + ", tried and failed " + NO_SHIP.contains(helm.asLong()) + ")"
			: m.deck().places.size() + " places on her decks, " + m.hands.size() + " hands, " + m.life
			+ ", at " + m.hands.stream().map(h -> m.at(h) + (m.walking(h) ? " walking" : "")).toList();
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % LOOK == 0L) {
			look(level);
		}
		for (Moored m : SHIPS.values()) {
			if (!m.near) {
				continue;
			}
			boolean fighting = false;
			for (LivingEntity hand : m.hands) {
				fighting |= hand.isAlive() && hand instanceof Mob mob && mob.getTarget() != null && mob.getTarget().isAlive();
			}
			ShipLife.tick(level, m.life, m, m.hands, new ShipLife.Voyage("pillager", m.captain, m.gunners.keySet(), false, false, false), fighting, now);
		}
	}

	/** Which of the pillagers' ships at anchor have a player by, and who's aboard each. */
	private static void look(ServerLevel level) {
		Set<Long> near = new HashSet<>();
		for (SeaSites.Rig rig : SeaSites.rigs(level.getServer()).values()) {
			BlockPos helm = rig.guns().isEmpty() ? null : rig.helm().orElse(null);
			if (helm == null || !level.isPositionEntityTicking(helm) || !Raids.playerNear(level, helm, ShipLife.SEEN * (SHIPS.containsKey(helm.asLong()) ? 2.0 : 1.5))
				|| !level.getBlockState(helm).is(Sailing.HELM)) {
				continue;
			}
			near.add(helm.asLong());
			if (!SHIPS.containsKey(helm.asLong()) && !NO_SHIP.contains(helm.asLong())) {
				Ship.Moored ship = Ship.moored(level, helm);
				if (ship != null) {
					SHIPS.put(helm.asLong(), new Moored(helm, ship));
				} else {
					NO_SHIP.add(helm.asLong());
				}
			}
		}
		NO_SHIP.retainAll(near);
		SHIPS.entrySet().removeIf(e -> {
			Moored m = e.getValue();
			m.near = near.contains(e.getKey());
			if (!m.near) {
				// (everyone gone from here, or she's put to sea)
				ShipLife.breakOff(m.life, m, m.hands);
				return true;
			}
			List<LivingEntity> hands = new ArrayList<>();
			m.captain = null;
			for (AbstractIllager i : level.getEntitiesOfClass(AbstractIllager.class, m.box, i -> i.isAlive()
				&& !(i instanceof com.jaymoskingdoms.reaped.Reaped))) {
				if (!m.life.busy(i) && (i.isPassenger() || CampNights.asleep(i))) {
					// (a camp's own supper or night has them)
					continue;
				}
				hands.add(i);
				Illagers.Tag tag = Illagers.tag(i);
				if (tag != null ? tag.role() == Illagers.WARLORD : m.captain == null && i.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof BannerItem) {
					m.captain = i.getUUID();
				}
			}
			for (LivingEntity was : m.hands) {
				if (!hands.contains(was)) {
					ShipLife.leave(was);
				}
			}
			m.hands = hands;
			m.gunners = gunners(m);
			return false;
		});
	}

	/** A crossbowman to each gun, the same one while he's aboard: where he stands to it. */
	private static Map<UUID, Vec3> gunners(Moored m) {
		Map<UUID, Vec3> out = new HashMap<>();
		List<Vec3> guns = new ArrayList<>(m.deck().guns.values());
		for (LivingEntity hand : m.hands) {
			Vec3 had = m.gunners.get(hand.getUUID());
			if (had != null && guns.remove(had)) {
				out.put(hand.getUUID(), had);
			}
		}
		for (LivingEntity hand : m.hands) {
			if (!guns.isEmpty() && !out.containsKey(hand.getUUID()) && hand instanceof net.minecraft.world.entity.monster.illager.Pillager
				&& !hand.getUUID().equals(m.captain)) {
				out.put(hand.getUUID(), guns.removeFirst());
			}
		}
		return out;
	}
}
