package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.CampSuppers;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.LyingInWait;
import com.jaymoskingdoms.QuickOrders;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.fight.combat.Nets;
import com.jaymoskingdoms.fight.combat.ThrownNet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/**
 * Before the fight (docs/Pawn-Plan.md row F5; after the pawns who ready themselves and warn you of what's ahead in
 * Dragon's Dogma, a commercial game: ideas only).
 * <ul>
 * <li><b>Friend</b>: a companion who sees foes ahead ({@link WorldTiers#hostile}, within {@link #SPOT}) before anyone
 * has started anything says so ("ready"), and your companions close up round you for {@link #READY_TICKS}. They don't
 * start the fight: you do.</li>
 * <li><b>Foe</b>: a camp's band that sees you coming before you've seen them goes to ground: they crouch where they
 * are and keep still ({@link #HIDE_TICKS} at most), and spring all at once ("ambush") when you come within
 * {@link #SPRING}, when you look straight at one of them close by, or when one of them is hurt. Never on a captive in a
 * camp's chains ({@link StoryHard#shackled}): nobody lies in wait for, or nets, someone they already hold.</li>
 * </ul>
 */
public final class Ambushes {
	/** Foes are seen this far off (blocks); a band lies in wait for someone coming within this (blocks), but not nearer than {@link #SPRING}. */
	static final double SPOT = 24.0, WATCH = 36.0, SPRING = 8.0;
	/** A band is the hiders' side within this of the one who saw you (blocks). */
	static final double BAND = 12.0;
	/** Looking at a hider this close (blocks), this squarely (cosine), with a clear sight of them, finds them. */
	static final double SEEN_NEAR = 18.0, SEEN_LOOK = 0.97;
	/** How often players are looked at (ticks); companions close up this long (ticks); readying again not before this (ticks). */
	static final int EVERY = 20, READY_TICKS = 200, READY_GAP = 900;
	/** A band lies in wait this long at most (ticks), and doesn't go to ground again for this long (ticks). */
	static final int HIDE_TICKS = 600, HIDE_GAP = 1200;

	private static final class Lying {
		final List<Mob> band;
		final ServerPlayer prey;
		final long until;

		Lying(List<Mob> band, ServerPlayer prey, long until) {
			this.band = band;
			this.prey = prey;
			this.until = until;
		}
	}

	private static final List<Lying> LYING = new ArrayList<>();
	private static final Map<Mob, Lying> HIDING = new IdentityHashMap<>();
	private static final Map<UUID, Long> READIED = new HashMap<>();
	private static final Map<UUID, Long> HID = new HashMap<>();
	/** A spotter's hush (crouched, until) and a hider's high ground. */
	private static final Map<Mob, Long> HUSH = new IdentityHashMap<>();
	private static final Map<Mob, net.minecraft.core.BlockPos> RISE = new IdentityHashMap<>();
	/** How long a hush and a brace last (ticks); high ground looked for this near (blocks), at least this much higher; a rush (ticks). */
	public static final int HUSH_TICKS = 40, BRACE_TICKS = 200, RISE_NEAR = 8, RISE_MIN = 2, RUSH_TICKS = 60;

	private Ambushes() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Ambushes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LYING.clear();
			HIDING.clear();
			READIED.clear();
			HID.clear();
			HUSH.clear();
			RISE.clear();
		});
	}

	/** {@code m} is lying in wait (here, or by a road with its band: {@link LyingInWait}). */
	public static boolean hiding(Mob m) {
		return HIDING.containsKey(m) || LyingInWait.lying(m);
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!LYING.isEmpty()) {
			for (Lying l : new ArrayList<>(LYING)) {
				step(l, now);
			}
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		HUSH.entrySet().removeIf(e -> {
			if (e.getValue() < now || !e.getKey().isAlive()) {
				e.getKey().setShiftKeyDown(false);
				return true;
			}
			return false;
		});
		READIED.values().removeIf(t -> t < now);
		HID.values().removeIf(t -> t < now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || player.isCreative() || Downed.isDowned(player)) {
				continue;
			}
			ready(player, now);
			// a captive in a camp's chains is nobody's quarry: no band hides from them, springs on them or nets them
			if (!StoryHard.shackled(player)) {
				lieInWait(player, now);
			}
		}
	}

	// ---- friend: weapons out

	private static void ready(ServerPlayer player, long now) {
		if (READIED.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		List<Villager> yours = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SPOT),
			v -> !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && Followers.takesOrders(v, player));
		if (yours.isEmpty() || yours.stream().anyMatch(v -> Comrades.target(v) != null)) {
			return;
		}
		for (Villager v : yours) {
			for (Mob foe : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(SPOT),
				m -> m.isAlive() && !Downed.isDowned(m) && !hiding(m) && WorldTiers.hostile(m))) {
				if (Comrades.target(foe) != null || !v.hasLineOfSight(foe)) {
					continue;
				}
				READIED.put(player.getUUID(), now + READY_GAP);
				Callouts.say(v, "ready", foe, false, foe.getDisplayName());
				// a hush: down low, a look to you
				v.setShiftKeyDown(true);
				v.getLookControl().setLookAt(player, 30.0F, 30.0F);
				HUSH.put(v, now + HUSH_TICKS);
				for (Villager w : yours) {
					QuickOrders.close(w, player, READY_TICKS);
					draw(w);
					// braced for it
					w.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, BRACE_TICKS, 0));
				}
				return;
			}
		}
	}

	// ---- foe: lying in wait

	private static void lieInWait(ServerPlayer player, long now) {
		ServerLevel level = player.level();
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(WATCH), m -> m.isAlive() && !Downed.isDowned(m)
			&& Temperaments.humanoid(m) && !hiding(m) && !HID.containsKey(m.getUUID()) && Comrades.target(m) == null && WorldTiers.hostile(m)
			&& !CampSuppers.eating(m))) {
			double d = m.distanceToSqr(player);
			if (d < SPRING * SPRING * 2.0 || !m.hasLineOfSight(player) || seen(player, m)) {
				continue;
			}
			String side = Comrades.side(m);
			List<Mob> band = level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(BAND), o -> o.isAlive() && !Downed.isDowned(o)
				&& Temperaments.humanoid(o) && !hiding(o) && Comrades.target(o) == null && Comrades.side(o).equals(side) && !Comrades.busy(o));
			if (band.size() < 2) {
				continue;
			}
			Lying l = new Lying(band, player, now + HIDE_TICKS);
			LYING.add(l);
			for (Mob o : band) {
				HIDING.put(o, l);
				HID.put(o.getUUID(), now + HIDE_GAP);
				// the bowmen take the high ground first
				net.minecraft.core.BlockPos rise = Comrades.ranged(o) ? rise(level, o) : null;
				if (rise != null) {
					RISE.put(o, rise);
					o.getNavigation().moveTo(rise.getX() + 0.5, rise.getY(), rise.getZ() + 0.5, 1.0);
				} else {
					hold(o);
				}
			}
			return;
		}
	}

	/** {@code player} is looking right at {@code m}, near enough to make it out. */
	private static boolean seen(ServerPlayer player, Mob m) {
		if (player.distanceToSqr(m) > SEEN_NEAR * SEEN_NEAR || !player.hasLineOfSight(m)) {
			return false;
		}
		Vec3 to = m.getEyePosition().subtract(player.getEyePosition()).normalize();
		return player.getViewVector(1.0F).dot(to) > SEEN_LOOK;
	}

	private static void step(Lying l, long now) {
		l.band.removeIf(m -> {
			boolean gone = !m.isAlive() || m.isRemoved() || Downed.isDowned(m);
			if (gone) {
				HIDING.remove(m);
				RISE.remove(m);
				m.setShiftKeyDown(false);
			}
			return gone;
		});
		ServerPlayer prey = l.prey;
		boolean spring = false;
		boolean giveUp = l.band.isEmpty() || now >= l.until || prey.isRemoved() || !prey.isAlive() || prey.level() != l.band.getFirst().level()
			|| StoryHard.shackled(prey);
		if (!giveUp) {
			for (Mob m : l.band) {
				if (m.hurtTime > 0 || m.distanceToSqr(prey) < SPRING * SPRING || seen(prey, m) && now % 5 == 0) {
					spring = true;
					break;
				}
			}
			if (!spring && prey.distanceToSqr(l.band.getFirst()) > WATCH * WATCH * 1.5) {
				giveUp = true;
			}
		}
		if (spring || giveUp) {
			LYING.remove(l);
			Mob shouter = null;
			for (Mob m : l.band) {
				HIDING.remove(m);
				RISE.remove(m);
				m.setShiftKeyDown(false);
				if (spring && !giveUp) {
					Comrades.aim(m, prey);
					if (!Comrades.ranged(m)) {
						// the hidden rush
						m.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, RUSH_TICKS, 1));
					}
					if (shouter == null || m.distanceToSqr(prey) < shouter.distanceToSqr(prey)) {
						shouter = m;
					}
				}
			}
			if (shouter != null) {
				Callouts.say(shouter, "ambush", prey, true, prey.getDisplayName());
				net(shouter, prey, now);
			}
			return;
		}
		for (Mob m : l.band) {
			net.minecraft.core.BlockPos rise = RISE.get(m);
			if (rise != null && m.blockPosition().distSqr(rise) > 2.0 && !m.getNavigation().isDone()) {
				// still climbing to it
				continue;
			}
			RISE.remove(m);
			hold(m);
			m.getLookControl().setLookAt(prey, 10.0F, 10.0F);
		}
	}

	/** Higher open ground near {@code m} it can stand on, or null. */
	private static net.minecraft.core.@org.jspecify.annotations.Nullable BlockPos rise(ServerLevel level, Mob m) {
		net.minecraft.core.BlockPos best = null;
		int bestY = m.getBlockY() + RISE_MIN - 1;
		for (int i = 0; i < 16; i++) {
			double a = Math.PI * 2.0 * i / 16.0;
			net.minecraft.core.BlockPos col = net.minecraft.core.BlockPos.containing(m.getX() + Math.cos(a) * RISE_NEAR, m.getY(), m.getZ() + Math.sin(a) * RISE_NEAR);
			if (!com.jaymoskingdoms.Loaded.made(level, col)) {
				continue;
			}
			net.minecraft.core.BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col);
			if (top.getY() > bestY && top.getY() - m.getBlockY() <= RISE_NEAR) {
				bestY = top.getY();
				best = top;
			}
		}
		return best;
	}

	/** The one who springs the ambush throws a weighted net ({@link ThrownNet}) at {@code prey}. */
	private static void net(Mob thrower, ServerPlayer prey, long now) {
		if (thrower.distanceToSqr(prey) > 14.0 * 14.0 || Nets.netted(prey) || !thrower.hasLineOfSight(prey)) {
			return;
		}
		ThrownNet.throwAt(prey.level(), thrower, prey, thrower.getEyePosition(), prey.getBoundingBox().getCenter());
		thrower.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Callouts.say(thrower, "ambush.net", prey, true);
	}

	/** {@code v} takes a weapon from its pack into its hand if its hand is empty. */
	private static void draw(Villager v) {
		if (!v.getMainHandItem().isEmpty()) {
			return;
		}
		net.minecraft.world.SimpleContainer pack = v.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack s = pack.getItem(i);
			if (!s.isEmpty() && (s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES) || s.getItem() instanceof net.minecraft.world.item.BowItem
				|| s.getItem() instanceof net.minecraft.world.item.CrossbowItem)) {
				v.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, pack.removeItemNoUpdate(i));
				return;
			}
		}
	}

	/** Down low and still. */
	private static void hold(Mob m) {
		m.setShiftKeyDown(true);
		m.getNavigation().stop();
		Comrades.stand(m);
		if (m.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
			m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}
}
