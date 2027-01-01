package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.9) Villagers grow suspicious of you in their home. Indoors near someone's bed (their house), with them there to
 * see you, you're watched: they stop what they're doing and stare ("can I help you?"), then come after you asking what
 * you're doing in their house, and word gets round that you're up to something (their guards will want to search you,
 * {@link Approaches}). Stay on and it's trespass, a light crime ({@link Theft}); stay on after that and the guards are
 * called. It builds faster at night and slower if you sneak; it fades once you're out of sight or out of the house.
 * Their friends (MCA hearts {@link #FRIEND_HEARTS}), family and anyone of rank in the realm are welcome.
 */
public final class Trespass {
	/** How often it's checked (ticks); how far they see you from, and how near their bed counts as in their house. */
	static final int EVERY = 20;
	static final double SEE_RANGE = 12.0, HOUSE_RANGE = 6.0, HOUSE_HEIGHT = 4.0;
	/** Suspicion (about a point a second seen): they stare, then come over and ask, then call it trespass. */
	static final float NOTICE = 2.0F, WARN = 8.0F, OUT = 16.0F;
	/** How fast it builds at night, sneaking; how fast it fades out of sight. */
	static final float NIGHT_RATE = 1.5F, SNEAK_RATE = 0.5F, FADE = 1.0F;
	/** Hearts it costs with them when they ask what you're doing, and when they call it trespass. */
	static final int WARN_HEARTS = -2, OUT_HEARTS = -5;
	/** Friends: MCA hearts with them this high, or reputation with the realm. */
	public static final int FRIEND_HEARTS = 40, FRIEND_REP = 300;
	/** Lines per stage (lang {@code talk.jaymoskingdoms.trespass.<stage>.N}). */
	static final int LINES = 3;
	static final double SPEECH_RANGE = 16.0;

	private static final class Watch {
		final Villager owner;
		float level;
		int stage;
		int calls;

		Watch(Villager owner) {
			this.owner = owner;
		}
	}

	/** Per player: who's watching them in their house. */
	private static final Map<UUID, Watch> WATCHES = new HashMap<>();
	/** (Andy 2026-12-09) Per player: whose house they've been let be in for now, and till when ({@link #excuse}). */
	private record Excused(UUID owner, long until) {
	}

	private static final Map<UUID, Excused> EXCUSED = new HashMap<>();

	/** A quest host receives the player at home. Keep this separate from an answer to a trespass warning. */
	private record Visit(UUID host, GlobalPos home, long until) {
	}

	private static final Map<UUID, Visit> VISITS = new HashMap<>();

	private Trespass() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Trespass::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WATCHES.clear();
			EXCUSED.clear();
			VISITS.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
			WATCHES.remove(handler.player.getUUID());
			EXCUSED.remove(handler.player.getUUID());
			VISITS.remove(handler.player.getUUID());
		}));
	}

	/** {@code mob} is keeping an eye on someone in their house (other work leaves them be). */
	/** (Andy's stealth pick h1) {@code player} has been seen in someone's house where they aren't welcome, and is watched. */
	public static boolean trespassing(ServerPlayer player) {
		Watch w = WATCHES.get(player.getUUID());
		return w != null && w.stage > 0;
	}

	public static boolean watching(Entity mob) {
		for (Watch w : WATCHES.values()) {
			if (w.owner == mob && w.stage > 0) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!Loaded.under(player)) {
				continue;
			}
			step(level, player, now);
		}
	}

	/** Only a server-issued quest conversation grants leave, and only at the giver's own home. */
	static void receive(ServerPlayer player, Entity giver) {
		SceneMood.hold(giver);
		if (!(giver instanceof Villager host) || player.level() != host.level() || host.distanceTo(player) > Menus.REACH) {
			return;
		}
		GlobalPos home = McaCompat.home(host).orElse(null);
		if (home == null || !atHome(home, host) || !atHome(home, player)) {
			return;
		}
		UUID id = player.getUUID();
		VISITS.put(id, new Visit(host.getUUID(), home, player.level().getGameTime() + OpenTopics.GOING_TICKS));
		Watch old = WATCHES.remove(id);
		if (old != null) {
			OpenTopics.close(old.owner, player, OpenTopics.Kind.TRESPASS);
		}
	}

	/** {@code player} is a guest under someone's roof just now (let in for a quest's talk, or let be). */
	static boolean guest(ServerPlayer player) {
		return VISITS.containsKey(player.getUUID()) || EXCUSED.containsKey(player.getUUID());
	}

	private static boolean atHome(GlobalPos home, Entity who) {
		BlockPos bed = home.pos();
		double dx = bed.getX() + 0.5 - who.getX(), dz = bed.getZ() + 0.5 - who.getZ();
		return home.dimension().equals(who.level().dimension()) && dx * dx + dz * dz <= HOUSE_RANGE * HOUSE_RANGE
			&& Math.abs(bed.getY() - who.getY()) <= HOUSE_HEIGHT;
	}

	private static boolean visiting(ServerLevel level, ServerPlayer player, long now) {
		UUID id = player.getUUID();
		Visit visit = VISITS.get(id);
		if (visit == null) {
			return false;
		}
		if (atHome(visit.home(), player)) {
			// Reading costs no goodwill. Leave time to walk out after the last answer, even in a shared house.
			if (level.getEntity(visit.host()) instanceof Villager host && host.isAlive() && host.distanceTo(player) <= Menus.REACH
				&& (Conversations.talking(player, host) || Menus.askedBy(player, host) || Quests.listeningTo(host, player))) {
				VISITS.put(id, new Visit(visit.host(), visit.home(), now + OpenTopics.GOING_TICKS));
				return true;
			}
			if (now <= visit.until()) {
				return true;
			}
		}
		VISITS.remove(id);
		return false;
	}

	private static void step(ServerLevel level, ServerPlayer player, long now) {
		if (visiting(level, player, now)) {
			return;
		}
		Watch w = WATCHES.get(player.getUUID());
		Faction f = player.isSpectator() || player.isCreative() ? null : Theft.lawAt(level, player.blockPosition());
		Villager seen = f == null || Theft.exempt(player, f) || Reputation.get(player, f.id()) >= FRIEND_REP ? null : owner(level, player, w);
		Excused excused = EXCUSED.get(player.getUUID());
		if (excused != null && now > excused.until()) {
			EXCUSED.remove(player.getUUID());
		} else if (excused != null && seen != null && seen.getUUID().equals(excused.owner())) {
			// (they've said their piece and you've answered: let be for now, OpenTopics)
			seen = null;
		}
		if (seen == null) {
			if (w != null) {
				w.level -= FADE;
				if (w.level <= 0) {
					if (w.stage >= 2 && w.owner.isAlive() && w.owner.distanceTo(player) < SEE_RANGE * 2) {
						say(level, w.owner, "leave");
					}
					WATCHES.remove(player.getUUID());
				}
			}
			return;
		}
		// A warning is a question too. Wait for the answer before escalating it.
		if (Conversations.talking(player, seen) || Menus.askedBy(player, seen)) {
			return;
		}
		if (w == null || w.owner != seen) {
			w = new Watch(seen);
			WATCHES.put(player.getUUID(), w);
		}
		float rate = 1.0F;
		if (Homes.bedtime(level)) {
			rate *= NIGHT_RATE;
		}
		if (player.isShiftKeyDown()) {
			rate *= SNEAK_RATE;
		}
		w.level += rate;
		Villager owner = w.owner;
		// eyes on you
		owner.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
		if (w.level >= NOTICE && w.stage < 1) {
			w.stage = 1;
			SceneMood.hold(owner);
			owner.getNavigation().stop();
			owner.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.8F, 0.9F);
			say(level, owner, "notice", player);
			return;
		}
		if (w.level >= WARN && w.stage < 2) {
			w.stage = 2;
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.9F, 1.0F);
			say(level, owner, "warn", player);
			McaCompat.hearts(owner, player, WARN_HEARTS);
			Approaches.suspect(player, f.id(), now);
			return;
		}
		if (w.stage >= 2) {
			// (comes over to see you out)
			if (owner.distanceTo(player) > 2.5) {
				BehaviorUtils.setWalkAndLookTargetMemories(owner, player, 0.6F, 2);
			} else {
				owner.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		} else {
			owner.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (w.level >= OUT) {
			// trespass: the first time a light crime; after that they call the guards
			McaCompat.hearts(owner, player, OUT_HEARTS);
			Theft.commit(player, level, f, Theft.Crime.TRESPASS, w.calls == 0 ? null : Theft.Weight.MEDIUM, false, List.of(owner));
			w.calls++;
			w.level = WARN;
		}
	}

	/** Whose house {@code player} is in, of those who see them there (whoever was watching first); null if nobody's. */
	private static @Nullable Villager owner(ServerLevel level, ServerPlayer player, @Nullable Watch was) {
		BlockPos at = player.blockPosition();
		if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) <= at.getY() + 1) {
			// (out under the sky: not in anyone's house)
			return null;
		}
		Villager best = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(SEE_RANGE * Identities.hoodSight(player)), Villager::isAlive)) {
			if (v.isBaby() || v.isSleeping() || v.getTarget() != null || Frights.afraid(v.getUUID()) || !v.hasLineOfSight(player)) {
				continue;
			}
			GlobalPos home = McaCompat.home(v).orElse(null);
			if (home == null || !atHome(home, player)) {
				continue;
			}
			if (McaCompat.isMca(v) && McaCompat.heartsOf(v, player) >= FRIEND_HEARTS || Lodging.welcome(player, v) || FarmhandHome.familyOf(v, player)) {
				// (or a guest for the night, asked in: Lodging)
				// (a friend, a spouse, family: welcome, and so is anyone they're with)
				return null;
			}
			// Still check the other residents for a welcome before settling on the previous watcher.
			if (best == null || was != null && was.owner == v) {
				best = v;
			}
		}
		return best;
	}

	private static void say(ServerLevel level, Villager owner, String stage) {
		say(level, owner, stage, null);
	}

	/** Their word on finding {@code player} in the house; (Andy 2026-12-09) what wants an answer stays the open topic. */
	private static void say(ServerLevel level, Villager owner, String stage, @Nullable ServerPlayer player) {
		Component words = Component.translatable("talk.jaymoskingdoms.trespass." + stage + "." + level.getRandom().nextInt(LINES));
		Speech.say(level, owner, words, stage.equals("notice") ? Speech.WHITE : Speech.YELLOW, SPEECH_RANGE);
		if (player != null) {
			OpenTopics.open(owner, player, OpenTopics.Kind.TRESPASS, words);
		}
	}

	// ---- answered (OpenTopics) ---------------------------------------------------------------------------------------

	/** {@code player} has a right to be in {@code owner}'s house: a friend, family, a lodger, their farm family. */
	static boolean belongs(ServerPlayer player, Villager owner) {
		return McaCompat.isMca(owner) && McaCompat.heartsOf(owner, player) >= FRIEND_HEARTS || Lodging.welcome(player, owner)
			|| FarmhandHome.familyOf(owner, player);
	}

	/** {@code owner} lets {@code player} be in their house for {@code ticks}: the watch on them fades. */
	static void excuse(ServerPlayer player, Villager owner, int ticks) {
		EXCUSED.put(player.getUUID(), new Excused(owner.getUUID(), player.level().getGameTime() + ticks));
		Watch w = WATCHES.get(player.getUUID());
		if (w != null && w.owner == owner) {
			w.level = Math.min(w.level, NOTICE);
		}
	}

	/** The watch on {@code player} eases to {@code share} of what it was. */
	static void ease(ServerPlayer player, float share) {
		Watch w = WATCHES.get(player.getUUID());
		if (w != null) {
			w.level *= share;
		}
	}

	/** The watch on {@code player} grows by {@code more} (an answer that made it worse). */
	static void bump(ServerPlayer player, float more) {
		Watch w = WATCHES.get(player.getUUID());
		if (w != null) {
			w.level += more;
		}
	}
}
