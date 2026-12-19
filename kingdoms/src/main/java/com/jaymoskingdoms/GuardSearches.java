package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Guards search people, and look over the dead, for stolen goods (Andy, 2026-12-16: "they should, If they find something
 * missing on you, you should get increased jailtime or even banishment, and finding it on a dead enemy or npc absolves
 * you"). What turns up on a player is {@link StolenGoods}' (and {@link Approaches}' stop-and-search); this is everyone
 * else, by his picks:
 * <ul>
 * <li><b>Townsfolk</b> (g1, g3): for {@link #MISSING_DAYS} days after goods go missing from a realm's stores or homes
 * ({@link Theft#missingLately}), its guards now and then stop one of its people near a player and go through their
 * pockets: villagers, its folk, and its own guards too, never its ruler.</li>
 * <li><b>Pointed out</b> (g1, g2): hail someone and Call a guard ({@link Hails.Act#CALL_GUARD}): the nearest free guard
 * comes and searches them. Clean, the realm thinks a little less of you and they remember it
 * ({@link Recollections.Kind#SET_GUARD_ON}).</li>
 * <li><b>Found on someone living</b> (g4): the goods go back to the stores and they're marched before the ruler and
 * sentenced like any other crook ({@link Arrests#caughtWith}), heavier for a bigger haul. Goods someone was seen slipping
 * into their pockets (and nothing else) are taken back and they're let go.</li>
 * <li><b>Bodies</b> (b1, b2): a free guard who comes across a body in his realm's land, anyone's (a raider's, a bandit's, an
 * enemy soldier's, a villager's or a realm's folk), goes over and looks it over; stolen goods on it go back to the stores.
 * Each body once ({@link #LOOKED_TAG}).</li>
 * <li><b>Cleared</b> (x1-x3): whatever a guard finds on someone else, living or dead, clears every player who took it
 * unseen ({@link StolenGoods#foundOn}).</li>
 * </ul>
 * One search per guard at a time, and one of the realm's on its own people at a time.
 */
final class GuardSearches {
	/** A body a guard has looked over (saved with it). */
	static final String LOOKED_TAG = "jaymoskingdoms.guard_looked";
	/** Searches go on this many days after goods go missing. */
	static final int MISSING_DAYS = 3;
	/** Looked for this often (ticks): a townsperson to search, near a player; a body to look over. */
	static final int SCAN = 100, BODY_SCAN = 40;
	/** The chance, each scan near a player, a realm with goods missing has someone searched; then none for this long (ticks). */
	static final float CHANCE = 0.15F;
	static final long GAP_TICKS = 20L * 90;
	/** Who's searched is this near the player (blocks); the guard who does it, this near them; a body's guard, this near it. */
	static final double AROUND = 20.0, GUARD_RANGE = 32.0, BODY_RANGE = 24.0;
	/** The guard calls a halt this near, searches within this reach, for this long (ticks); a job is dropped after this long. */
	static final double HALT_RANGE = 6.0, REACH = 2.2;
	static final int SEARCH_TICKS = 60, BODY_TICKS = 50, JOB_TICKS = 20 * 45;
	static final double SPEED = 1.0;
	/** What a wrong accusation costs you with the realm. */
	static final int WRONG_REP = -3;
	/** You can set a guard on the same person once in this long (ticks). */
	static final long POINT_AGAIN = 24000L;
	/** How far words carry. */
	static final double SPEECH = 20.0;
	static final int LINES = 3;

	private static final class Job {
		final PathfinderMob guard;
		final Entity target;
		final int realm;
		final boolean body;
		@Nullable final UUID accuser;
		final long until;
		long searchEnd = -1L;
		boolean halted;

		Job(PathfinderMob guard, Entity target, int realm, boolean body, @Nullable UUID accuser, long until) {
			this.guard = guard;
			this.target = target;
			this.realm = realm;
			this.body = body;
			this.accuser = accuser;
			this.until = until;
		}
	}

	/** Guard → his search. */
	private static final Map<UUID, Job> JOBS = new HashMap<>();
	/** Realm → when its guards may next search one of its people unbidden. */
	private static final Map<Integer, Long> NEXT = new HashMap<>();
	/** "player|target" → until when that player can't set a guard on them again. */
	private static final Map<String, Long> POINTED = new HashMap<>();
	/** Bodies a guard gave up on (called away), left alone until then. */
	private static final Map<UUID, Long> PUT_OFF = new HashMap<>();

	private GuardSearches() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GuardSearches::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			NEXT.clear();
			POINTED.clear();
			PUT_OFF.clear();
		});
	}

	/** Whether {@code e} is being searched (or about to be) just now. */
	static boolean searched(Entity e) {
		for (Job j : JOBS.values()) {
			if (j.target == e) {
				return true;
			}
		}
		return false;
	}

	// ---- pointing someone out ------------------------------------------------------------------------------------------

	/** Call a guard shows on the hail wheel for {@code who}: one of a realm's people with pockets, with a free guard near. */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		if (!(player.level() instanceof ServerLevel level) || !(who instanceof PathfinderMob mob) || !searchable(mob)) {
			return false;
		}
		Long until = POINTED.get(player.getUUID() + "|" + who.getUUID());
		if (until != null && until > level.getGameTime()) {
			return false;
		}
		Faction f = Pickpocket.law(level, who);
		return f != null && guard(level, f.id(), mob, GUARD_RANGE) != null;
	}

	/** (From {@link Hails}) {@code player} points {@code who} out to a guard: the nearest free one comes and searches them. */
	static void accuse(ServerLevel level, ServerPlayer player, Mob who) {
		if (!offered(player, who)) {
			return;
		}
		PathfinderMob target = (PathfinderMob)who;
		Faction f = Pickpocket.law(level, who);
		PathfinderMob guard = f == null ? null : guard(level, f.id(), target, GUARD_RANGE);
		if (guard == null) {
			return;
		}
		long now = level.getGameTime();
		POINTED.values().removeIf(t -> t <= now);
		POINTED.put(player.getUUID() + "|" + who.getUUID(), now + POINT_AGAIN);
		JOBS.put(guard.getUUID(), new Job(guard, target, f.id(), false, player.getUUID(), now + JOB_TICKS));
		say(level, guard, "come", Speech.WHITE);
		say(level, target, "protest", Speech.RED);
	}

	// ---- the tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!JOBS.isEmpty()) {
			for (Iterator<Job> it = JOBS.values().iterator(); it.hasNext();) {
				Job j = it.next();
				if (!(j.guard.level() instanceof ServerLevel level) || !step(level, j, level.getGameTime())) {
					it.remove();
					if (j.body && j.searchEnd < 0L) {
						PUT_OFF.put(j.target.getUUID(), server.overworld().getGameTime() + GAP_TICKS);
					}
				}
			}
		}
		int t = server.getTickCount();
		if (t % SCAN == 0) {
			townsfolk(server);
		}
		if (t % BODY_SCAN == 7 && KitchenCompat.loaded()) {
			bodies(server);
		}
	}

	/** (g1, g3) Near each player, a realm with goods gone missing lately has one of its people searched now and then. */
	private static void townsfolk(MinecraftServer server) {
		RandomSource random = server.overworld().getRandom();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
				continue;
			}
			Faction f = Theft.lawAt(level, player.blockPosition());
			long now = level.getGameTime();
			if (f == null || NEXT.getOrDefault(f.id(), Long.MIN_VALUE) > now || busy(f.id()) || TownAlert.on(level, f.id()) || !Theft.missingLately(server, f.id(), MISSING_DAYS)
				|| random.nextFloat() >= CHANCE) {
				continue;
			}
			List<PathfinderMob> folk = level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(AROUND),
				e -> searchable(e) && Pickpocket.law(level, e) instanceof Faction law && law.id() == f.id());
			if (folk.isEmpty()) {
				continue;
			}
			PathfinderMob target = folk.get(random.nextInt(folk.size()));
			PathfinderMob guard = guard(level, f.id(), target, GUARD_RANGE);
			if (guard == null) {
				continue;
			}
			NEXT.put(f.id(), now + GAP_TICKS);
			JOBS.put(guard.getUUID(), new Job(guard, target, f.id(), false, null, now + JOB_TICKS));
		}
	}

	/** (b1, b2) A free guard near a body in his realm's land goes to look it over, each body once. */
	private static void bodies(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		PUT_OFF.values().removeIf(t -> t <= now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level)) {
				continue;
			}
			for (Entity corpse : level.getEntities((Entity)null, player.getBoundingBox().inflate(GUARD_RANGE), GuardSearches::lookable)) {
				if (searched(corpse) || PUT_OFF.containsKey(corpse.getUUID())) {
					continue;
				}
				Faction f = Theft.lawAt(level, corpse.blockPosition());
				if (f == null) {
					continue;
				}
				PathfinderMob guard = guard(level, f.id(), corpse, BODY_RANGE);
				if (guard != null && guard.hasLineOfSight(corpse)) {
					JOBS.put(guard.getUUID(), new Job(guard, corpse, f.id(), true, null, level.getGameTime() + JOB_TICKS));
				}
			}
		}
	}

	/** One search's tick; false when it's done or dropped. */
	private static boolean step(ServerLevel level, Job j, long now) {
		PathfinderMob guard = j.guard;
		Entity target = j.target;
		if (!guard.isAlive() || guard.isRemoved() || Downed.isDowned(guard) || guard.getTarget() != null || Arrests.busy(guard) || Arrests.held(guard)
			|| now > j.until || target.isRemoved() || target.level() != level) {
			return false;
		}
		if (j.body ? !KitchenCompat.isFreeCorpse(target)
			: !target.isAlive() || Arrests.held(target) || target instanceof Mob m && m.getTarget() != null || Rulers.target((Mob)target) != null) {
			return false;
		}
		guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
		double d = guard.distanceTo(target);
		if (j.searchEnd < 0L) {
			if (!j.body && !j.halted && d <= HALT_RANGE) {
				j.halted = true;
				say(level, guard, j.accuser != null ? "halt_accused" : "halt", Speech.YELLOW);
			}
			if (!j.body && j.halted) {
				hold((PathfinderMob)target, guard);
			}
			if (d <= REACH) {
				guard.getNavigation().stop();
				j.searchEnd = now + (j.body ? BODY_TICKS : SEARCH_TICKS);
				if (j.body) {
					say(level, guard, "body", Speech.WHITE);
				} else {
					say(level, target, "submit", Speech.WHITE);
				}
			} else if (now % 10 == 0) {
				guard.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), SPEED);
			}
			return true;
		}
		// going through their pockets: the rustle of it, and his hands at it
		guard.getNavigation().stop();
		if (!j.body) {
			hold((PathfinderMob)target, guard);
		}
		if ((j.searchEnd - now) % 15 == 0) {
			guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			RandomSource random = level.getRandom();
			BodySearch.sound(level, target, target instanceof LivingEntity body ? BodySearch.rummageSound(body, random.nextInt(3))
				: net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER, 0.55F, 0.85F + random.nextFloat() * 0.3F, 12.0);
		}
		if (now < j.searchEnd) {
			return true;
		}
		Faction f = Factions.get(level.getServer(), j.realm);
		if (f != null) {
			if (j.body) {
				lookedOver(level, j, f);
			} else {
				searchedThrough(level, j, f);
			}
		}
		return false;
	}

	/** (b1) The body's been looked over: what's known for stolen goes back, and who took it unseen is cleared. */
	private static void lookedOver(ServerLevel level, Job j, Faction f) {
		Entity corpse = j.target;
		corpse.addTag(LOOKED_TAG);
		// (and anything taken off a player, TakenGear: he keeps it as evidence, Andy's pick g7)
		List<ItemStack> evidence = KitchenCompat.takeWhere(corpse, TakenGear::marked);
		List<ItemStack> taken = KitchenCompat.takeWhere(corpse, s -> StolenGoods.known(s, f.id()));
		if (taken.isEmpty()) {
			if (!evidence.isEmpty()) {
				say(level, j.guard, "body_found", Speech.YELLOW);
			}
			return;
		}
		List<ItemStack> found = StolenGoods.takeBack(level, f, taken);
		say(level, j.guard, "body_found", Speech.YELLOW);
		StolenGoods.foundOn(level, f, found, Bearers.who(level, corpse).name());
	}

	/** (g2, g4) Their pockets have been gone through: what turned up, and what comes of it (for the accuser too). */
	private static void searchedThrough(ServerLevel level, Job j, Faction f) {
		PathfinderMob target = (PathfinderMob)j.target;
		List<ItemStack> pockets = new ArrayList<>(NpcPockets.pockets(level, target));
		List<ItemStack> taken = new ArrayList<>();
		// (x4) goods someone was seen slipping in, and nothing else: he knows they were put there
		boolean planted = true;
		for (int i = 0; i < pockets.size(); i++) {
			ItemStack s = pockets.get(i);
			if (s.isEmpty() || !StolenGoods.known(s, f.id())) {
				continue;
			}
			StolenGoods.Mark m = StolenGoods.STOLEN == null ? null : s.get(StolenGoods.STOLEN);
			if (!(NpcPockets.slipped(target, i) && m != null && m.seen())) {
				planted = false;
			}
			taken.add(s.copy());
			NpcPockets.set(target, i, ItemStack.EMPTY);
		}
		// (Andy's pick g7) anything on them taken off a player, worn or pocketed, he keeps as evidence; and they're taken in for it
		List<ItemStack> evidence = TakenGear.confiscate(level, target);
		if (taken.isEmpty() && !evidence.isEmpty()) {
			say(level, j.guard, "found", Speech.RED);
			Arrests.caughtWith(level, target, j.guard, f, "stolen_goods", 1 + Math.min(4, evidence.size()));
			return;
		}
		ServerPlayer accuser = j.accuser == null ? null : level.getServer().getPlayerList().getPlayer(j.accuser);
		if (taken.isEmpty()) {
			say(level, j.guard, "clean", Speech.WHITE);
			if (accuser != null) {
				// (g2) set a guard on someone who'd done nothing: the realm thinks less of you, and they remember it
				Reputation.change(accuser, f, WRONG_REP);
				Recollections.remember(target, accuser, Recollections.Kind.SET_GUARD_ON, Component.empty());
				Speech.tell(level, j.guard, accuser, Component.translatable("guard_search.jaymoskingdoms.accused_clean." + level.getRandom().nextInt(LINES)),
					Speech.RED);
			}
			return;
		}
		List<ItemStack> found = StolenGoods.takeBack(level, f, taken);
		if (planted) {
			say(level, j.guard, "planted", Speech.WHITE);
			return;
		}
		say(level, j.guard, "found", Speech.RED);
		StolenGoods.foundOn(level, f, found, target.getDisplayName());
		// (g4) before the ruler, weighed heavier by what they carried
		int weight = 1 + Math.min(4, (int)StolenGoods.score(StolenGoods.haul(found), 0));
		Arrests.caughtWith(level, target, j.guard, f, "stolen_goods", weight);
	}

	// ---- who ------------------------------------------------------------------------------------------------------------

	/** One of a realm's people a guard may search: grown, with pockets, up and about, not its ruler, not held already. */
	private static boolean searchable(PathfinderMob e) {
		return e.isAlive() && NpcPockets.has(e) && !Rulers.is(e) && !Downed.isDowned(e) && !Arrests.held(e) && !searched(e) && e.getTarget() == null
			&& !e.hasAttached(Captives.CAPTIVE);
	}

	/** A body for a guard to look over: one of the people's (b2), lying loose, not looked over yet. */
	private static boolean lookable(Entity e) {
		if (!KitchenCompat.isFreeCorpse(e) || e.entityTags().contains(LOOKED_TAG) || KitchenCompat.isPlayerCorpse(e)
			|| !(e.level() instanceof ServerLevel level)) {
			return false;
		}
		Bearers.Dead dead = Bearers.who(level, e);
		EntityType<?> type = dead.type();
		return dead.villager() || type == JaymosKingdoms.FOLK || type != null && type.builtInRegistryHolder().is(EntityTypeTags.ILLAGER);
	}

	/** The nearest of realm {@code realm}'s guards within {@code range} of {@code near} free to search, not {@code near} itself; or null. */
	static @Nullable PathfinderMob guard(ServerLevel level, int realm, Entity near, double range) {
		PathfinderMob best = null;
		double bestD = Double.MAX_VALUE;
		for (Worker w : Workers.near(level, near.getBoundingBox().inflate(range), g -> g.isAlive() && g.factionId() == realm
			&& (g instanceof Folk folk ? folk.combatant() && !folk.leader() : g.role() == Folk.GUARD && Royals.escortOf(g) == null))) {
			PathfinderMob g = w.mob();
			if (g == near || Rulers.target(g) != null || g.getTarget() != null || Downed.isDowned(g) || Arrests.busy(g) || Arrests.held(g)
				|| JOBS.containsKey(g.getUUID()) || searched(g)) {
				continue;
			}
			double d = g.distanceToSqr(near);
			if (d < bestD) {
				bestD = d;
				best = g;
			}
		}
		return best;
	}

	/** Realm {@code realm}'s guards are already searching one of its people. */
	private static boolean busy(int realm) {
		for (Job j : JOBS.values()) {
			if (j.realm == realm && !j.body) {
				return true;
			}
		}
		return false;
	}

	/** {@code target} stands still for the search, facing the guard. */
	private static void hold(PathfinderMob target, PathfinderMob guard) {
		if (target instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		target.getNavigation().stop();
		target.getLookControl().setLookAt(guard, 30.0F, 30.0F);
	}

	private static void say(ServerLevel level, Entity who, String key, int color) {
		Speech.say(level, who, Component.translatable("guard_search.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES)), color, SPEECH);
	}
}
