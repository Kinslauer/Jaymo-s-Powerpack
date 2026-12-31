package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Bearers;
import com.jaymoskingdoms.BodySuspects;
import com.jaymoskingdoms.CampAlarm;
import com.jaymoskingdoms.CaptiveConduct;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.TownAlert;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth picks b1, b4 and b5 (2026-12-17, from the Assassin's Creed AI video): what the people who fight make of the
 * fallen.
 * <ul>
 * <li><b>A body found</b> (b1): a guard or a camp's fighter (a person who fights, {@link GuardWatch#person}, keeping watch)
 * who sees one of its own dead (a Kitchen body of its realm or camp, or a villager of its town) or downed (of its side) cries
 * out, comes to it with the nearest few of its side ({@link #WITH_MOST} within {@link #WITH}) and they search round it for the
 * killer ({@link SearchPlans}). Bodies are seen by the same rules as you ({@link BodySight}). A town's guard has the bell rung
 * and the town put on alert ({@link TownAlert}); a camp's fighter blows the horn ({@link CampAlarm#raise}). The townsfolk cry
 * a body as before ({@link DeadWord}).</li>
 * <li><b>Coming round</b> (b4): a downed guard or fighter who comes round (or is revived) tells the others of its side within
 * {@link #TELL} what it saw: they know your look ({@link Looks}) and where you went, and go to look.</li>
 * <li><b>Blood</b> (b5): where a person or a player was hurt, the ground is marked for {@link #BLOOD_FRESH}. A guard or fighter
 * who sees fresh blood within {@link #BLOOD_SEE} with no body by it, and didn't see it shed, is uneasy: a line, and it goes
 * to look about there, as for a faint noise ({@link #BLOOD_LURE}), less than a body.</li>
 * </ul>
 * Not saved: a restart forgets what was found, who was downed, and the blood.
 */
public final class BodyFound {
	/** How often (ticks) the fallen are looked for, and how far round each player (blocks). */
	static final int EVERY = 20;
	static final double AROUND = 64.0;
	/** A body is seen this far in good light out in the open ({@link BodySight}). */
	static final double SEE = 24.0;
	/** The finder brings this many of its side, from this near (blocks); a downed one tells its side this near. */
	public static final double WITH = 16.0, TELL = 24.0;
	static final int WITH_MOST = 3;
	/** Those told by a downed one who came round know where you went for this long (ticks). */
	static final long TOLD_TICKS = 20L * 20;
	/** Blood: fresh this long (ticks), seen within this (blocks), with no body within this; how loud it counts as a lure. */
	static final long BLOOD_FRESH = 20L * 60 * 3;
	static final double BLOOD_SEE = 12.0, BLOOD_BODY = 6.0, BLOOD_LURE = 3.0;
	/** Blood shed within this of a mark already there freshens it (blocks); the most marks kept; who sees it shed, within this. */
	static final double BLOOD_MERGE = 1.5, BLOOD_WITNESS = 16.0;
	static final int BLOOD_MOST = 256;
	/** A body found is not found again for this long (ticks): long enough for the bearers. */
	static final long FOUND_FOR = 20L * 60 * 20;
	/** Lines each (lang {@code wary.jaymoskingdoms.<body|report|blood>.<n>}). */
	static final int BODY_LINES = 10, REPORT_LINES = 8, BLOOD_LINES = 8;

	/** A downed person of a side: who downed them (a player), their side, and where they lie. */
	private record Down(@Nullable UUID by, String side, ResourceKey<Level> dim) {
	}

	private static final class Blood {
		final ResourceKey<Level> dim;
		final Vec3 at;
		long when;
		final Set<UUID> seen = new HashSet<>();
		/** (Andy, 2026-12-18) A captive bled here: the camp holding them (their captors know whose it is), or -1. */
		int held = -1;

		Blood(ResourceKey<Level> dim, Vec3 at, long when) {
			this.dim = dim;
			this.at = at;
			this.when = when;
		}
	}

	private static final Map<UUID, Long> FOUND = new HashMap<>();
	private static final Map<UUID, Down> DOWN = new HashMap<>();
	private static final List<Blood> BLOOD = new ArrayList<>();

	private BodyFound() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(BodyFound::bled);
		ServerTickEvents.END_SERVER_TICK.register(BodyFound::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOUND.clear();
			DOWN.clear();
			BLOOD.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		FOUND.values().removeIf(at -> now - at > FOUND_FOR);
		BLOOD.removeIf(b -> now - b.when > BLOOD_FRESH);
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			Set<UUID> looked = new HashSet<>();
			boolean corpses = KitchenCompat.corpsesExist();
			for (ServerPlayer player : level.players()) {
				AABB box = player.getBoundingBox().inflate(AROUND, 24.0, AROUND);
				if (corpses) {
					for (Entity body : level.getEntities((Entity) null, box, KitchenCompat::isFreeCorpse)) {
						if (looked.add(body.getUUID()) && !FOUND.containsKey(body.getUUID()) && !KitchenCompat.isPlayerCorpse(body)) {
							dead(level, body, now);
						}
					}
				}
				for (Mob down : level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && Downed.isDowned(m))) {
					if (looked.add(down.getUUID())) {
						downed(level, down, now);
					}
				}
			}
			cameRound(level, now);
			blood(level, now);
		}
	}

	// ---- the dead and the downed ------------------------------------------------------------------------------------------

	private static void dead(ServerLevel level, Entity body, long now) {
		Bearers.Dead dead = Bearers.who(level, body);
		if (!dead.person()) {
			return;
		}
		Mob finder = finder(level, body, m -> own(level, m, dead, body));
		if (finder != null) {
			found(level, finder, body, now, true);
		}
	}

	private static void downed(ServerLevel level, Mob down, long now) {
		if (!DOWN.containsKey(down.getUUID()) && GuardWatch.person(down)) {
			UUID by = down.getLastHurtByMob() instanceof ServerPlayer p ? p.getUUID() : null;
			DOWN.put(down.getUUID(), new Down(by, Comrades.side(down), level.dimension()));
		}
		if (FOUND.containsKey(down.getUUID())) {
			return;
		}
		String side = Comrades.side(down);
		if (side.startsWith("p:") || side.startsWith("t:")) {
			// (a player's companion or a beast: no side of guards to come to it)
			return;
		}
		Mob finder = finder(level, down, m -> Comrades.side(m).equals(side));
		if (finder != null) {
			found(level, finder, down, now, false);
		}
	}

	/** The nearest one keeping watch who fights, of the right side ({@code ours}), who sees {@code body}; null if none does. */
	private static @Nullable Mob finder(ServerLevel level, Entity body, java.util.function.Predicate<Mob> ours) {
		Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(SEE),
			m -> m != body && GuardWatch.watching(m) && NpcEyes.fighter(m) && Senses.track(m) != null)) {
			double d = m.distanceToSqr(body);
			if (d < bestD && ours.test(m) && BodySight.sees(level, m, body, SEE)) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	/** {@code body} ({@code dead}) is one of {@code watcher}'s own: of its realm or camp, or a villager of its town. */
	private static boolean own(ServerLevel level, Mob watcher, Bearers.Dead dead, Entity body) {
		String side = Comrades.side(watcher);
		if (dead.realm() >= 0) {
			return side.equals("f:" + dead.realm());
		}
		if (!dead.villager()) {
			return false;
		}
		Faction law = Theft.lawAt(level, body.blockPosition());
		return side.equals("town") || law != null && side.equals("f:" + law.id());
	}

	/** {@code finder} has found {@code body}: a cry, a search round it with its nearest friends, and the bell or the horn. */
	private static void found(ServerLevel level, Mob finder, Entity body, long now, boolean dead) {
		FOUND.put(body.getUUID(), now);
		Vec3 at = body.position();
		Faction f = finder instanceof Worker w && w.factionId() >= 0 ? Factions.get(level.getServer(), w.factionId()) : null;
		boolean realm = f != null && !f.fallen() && f.type().isRealm();
		// (Andy's jail picks b1, b3) a guard who sees who'd have done it points them out (that's his cry) and comes to take them
		if (!(dead && realm && BodySuspects.accuse(level, finder, body, f))) {
			Speech.say(level, finder, Component.translatable("wary.jaymoskingdoms.body." + finder.getRandom().nextInt(BODY_LINES)), Speech.RED, WITH * 2.0);
		}
		String side = Comrades.side(finder);
		List<Mob> come = new ArrayList<>(List.of(finder));
		List<Mob> friends = level.getEntitiesOfClass(Mob.class, finder.getBoundingBox().inflate(WITH),
			m -> m != finder && m != body && GuardWatch.watching(m) && NpcEyes.fighter(m) && Comrades.side(m).equals(side));
		friends.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(finder)));
		come.addAll(friends.subList(0, Math.min(WITH_MOST, friends.size())));
		for (Mob m : come) {
			Senses.Track t = Senses.track(m);
			if (t != null && !Comrades.busy(m) && Senses.lure(m, at, null, Senses.LOST_LURE)) {
				SearchPlans.plan(m, t, at, null, null, false);
			}
		}
		if (dead) {
			BodySuspects.searching(come, now);
		}
		if (realm) {
			TownAlert.raise(level, f, at, dead ? body.getUUID() : null);
		} else {
			CampAlarm.raise(level, finder, null);
		}
	}

	/** The downed who came round tell their side what they saw. */
	private static void cameRound(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Down>> it = DOWN.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Down> e = it.next();
			Down down = e.getValue();
			if (down.dim() != level.dimension()) {
				continue;
			}
			Entity who = level.getEntity(e.getKey());
			if (!(who instanceof Mob mob) || !mob.isAlive()) {
				it.remove();
				FOUND.remove(e.getKey());
				continue;
			}
			if (Downed.isDowned(mob)) {
				continue;
			}
			it.remove();
			FOUND.remove(e.getKey());
			ServerPlayer player = down.by() == null ? null : level.getServer().getPlayerList().getPlayer(down.by());
			if (player != null && player.level() == level && player.isAlive() && !player.isSpectator()) {
				tell(level, mob, down.side(), player, now);
			}
		}
	}

	private static void tell(ServerLevel level, Mob mob, String side, ServerPlayer player, long now) {
		Looks.remember(mob, player);
		Speech.say(level, mob, Component.translatable("wary.jaymoskingdoms.report." + mob.getRandom().nextInt(REPORT_LINES)), Speech.RED, TELL);
		for (Mob friend : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(TELL),
			m -> m != mob && m.isAlive() && !Downed.isDowned(m) && GuardWatch.person(m) && Comrades.side(m).equals(side))) {
			Looks.remember(friend, player);
			Senses.Track t = Senses.track(friend);
			if (t == null) {
				continue;
			}
			t.toldWho = player.getUUID();
			t.toldAt = player.position();
			t.toldUntil = now + TOLD_TICKS;
			if (Senses.foeOf(friend) == null && !Comrades.busy(friend)) {
				Senses.lure(friend, player.position(), player.getUUID(), Senses.LOST_LURE);
			}
		}
	}

	// ---- blood --------------------------------------------------------------------------------------------------------

	private static void bled(LivingEntity victim, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (blocked || damage <= 0.0F || !(victim.level() instanceof ServerLevel level) || !(victim instanceof Player || victim instanceof Mob m && Senses.humanoid(m))) {
			return;
		}
		long now = level.getGameTime();
		Vec3 at = victim.position().add(0.0, 0.1, 0.0);
		Blood mark = null;
		for (Blood b : BLOOD) {
			if (b.dim == level.dimension() && b.at.distanceToSqr(at) < BLOOD_MERGE * BLOOD_MERGE) {
				mark = b;
				break;
			}
		}
		if (mark == null) {
			if (BLOOD.size() >= BLOOD_MOST) {
				BLOOD.remove(0);
			}
			mark = new Blood(level.dimension(), at, now);
			BLOOD.add(mark);
		}
		mark.when = now;
		if (victim instanceof ServerPlayer captive && StoryHard.shackled(captive)) {
			mark.held = StoryHard.shackleCamp(captive);
		}
		// (those who saw it shed know what it is)
		mark.seen.add(victim.getUUID());
		if (source.getEntity() != null) {
			mark.seen.add(source.getEntity().getUUID());
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(BLOOD_WITNESS), m -> GuardWatch.person(m) && m.hasLineOfSight(victim))) {
			mark.seen.add(m.getUUID());
		}
	}

	private static void blood(ServerLevel level, long now) {
		for (Blood b : BLOOD) {
			if (b.dim != level.dimension() || !Loaded.made(level, net.minecraft.core.BlockPos.containing(b.at))) {
				continue;
			}
			List<Mob> near = level.getEntitiesOfClass(Mob.class, new AABB(b.at, b.at).inflate(BLOOD_SEE),
				m -> !b.seen.contains(m.getUUID()) && GuardWatch.watching(m) && NpcEyes.fighter(m) && (b.held < 0 || !CaptiveConduct.captor(m, b.held)));
			if (near.isEmpty()) {
				continue;
			}
			if (!level.getEntities((Entity) null, new AABB(b.at, b.at).inflate(BLOOD_BODY),
				e -> KitchenCompat.isCorpse(e) || e instanceof LivingEntity l && l.isAlive() && Downed.isDowned(l)).isEmpty()) {
				// (a body by it: that's what they see, and it's found as one)
				continue;
			}
			for (Mob m : near) {
				Senses.Track t = Senses.track(m);
				if (t == null || t.searching || !BodySight.seesSpot(level, m, b.at, BLOOD_SEE)) {
					continue;
				}
				b.seen.add(m.getUUID());
				if (Senses.lure(m, b.at, null, BLOOD_LURE)) {
					Speech.say(level, m, Component.translatable("wary.jaymoskingdoms.blood." + m.getRandom().nextInt(BLOOD_LINES)), Speech.WHITE, Wariness.RANGE);
				}
			}
		}
	}
}
