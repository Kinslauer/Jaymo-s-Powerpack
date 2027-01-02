package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Word of a crime travels (Andy's Buder's Lanterns picks, ideas only: "that villager is the one that remembers you and is going to
 * spread the rumors about you ... All of that can be gone if you talk him out of it or pay up").
 * <ul>
 * <li><b>The runner.</b> A crime seen with no guard in earshot of the witness's cry ({@link Theft#SHOUT_RANGE}) isn't known to the
 * law yet: the witness runs for the nearest guard or golem of the realm within {@link #RUN_RANGE}, and the law hears of it
 * ({@link Theft#lawKnows}) only when they reach one (or after {@link #RUN_TICKS}, when word gets there anyway). Kill, bind or
 * hush them first and it never does. No guard that near: the town hears the cry, as before.</li>
 * <li><b>Hushing.</b> Catch the runner up ({@link #CATCH_RANGE}) and they stop to hear you out: plead (by how warm they are to you;
 * it costs trust either way), pay them off (by the crime's weight, in the realm's coin; it costs trust and respect, and breaks
 * a commandment), or stare them down (Will's Stare Down helps; it costs warmth, and failing makes them run on).</li>
 * <li><b>House to house.</b> Those who saw it, or were told by the runner, tell up to {@link #TELLS} more of the town over the
 * next day, and they tell others in turn, {@link #HOPS} deep: hearsay ({@link Recollections#rememberHeard}), which counts half
 * and makes folk wary, not hostile.</li>
 * <li><b>Down the road.</b> A heavy crime's news goes along the King's Roads ({@link Roads}) to each realm linked to the one
 * wronged, a day for every {@link #ROAD_BLOCKS_A_DAY} blocks between them (at least {@link #ROAD_MIN_TICKS}): its folk think
 * less of you and will ask about it ({@link Approaches#suspect}).</li>
 * </ul>
 * The player is never told in chat that they've been reported: they find out from the runner's cry, townsfolk gossiping about
 * them by name ({@link Theft#gossip}), a copy of a bounty notice by post, and the law when it comes for them.
 * (Andy's A-Life pick w3) Runners, those holding the word, tales and road news are saved ({@link #KEPT}): a restart doesn't let
 * them go. A runner or holder takes up again once they're loaded.
 *
 * <p>Andy's busy-fighting picks (2026-12-08, a villager he'd struck walked at him, "busy (fighting)", both in the scrap and
 * on the way to the guard): r1, the runner is one who saw it and isn't in the scrap ({@link #pick}); if everyone who saw it
 * is fighting, the one struck goes once the scrap ends ({@link #waiting}: you down, paid off, or {@link Retaliation}'s quiet
 * spell without a blow), never both at once. r2, a runner runs ({@link #RUN_SPEED}), out of their fighting stance, and
 * shoves past anyone standing in their way ({@link #shove}); you who did it still get heard out the first time you catch
 * them up.
 */
public final class CrimeWord {
	// ---- tuning ----
	/** How far a runner looks for a guard (blocks); how long they take at most (ticks); how near counts as there (blocks). */
	static final double RUN_RANGE = 64.0, ARRIVE = 3.0;
	static final long RUN_TICKS = 1200L;
	/** How fast a runner goes (villager / folk speed): a run (busy-fighting pick r2), as fast as one running from danger. */
	static final float RUN_SPEED = 0.9F;
	static final double FOLK_RUN_SPEED = 1.3;
	/** (pick r2) Someone this near the runner and ahead of them (blocks) is in the way and gets shoved aside, this hard. */
	static final double SHOVE_RANGE = 1.4, SHOVE_STRENGTH = 0.55;
	/** (pick r2) A runner says something as they shove at most this often (ticks). */
	static final long SHOVE_SAY_GAP = 60L;
	/** (pick r1) The longest a struck one in a scrap holds the word back (ticks): after it, the law hears anyway. */
	static final long WAIT_MOST = 20L * 60 * 5;
	/** The player catches a runner this close (blocks); they stand still to hear them out this long (ticks). */
	static final double CATCH_RANGE = 2.5;
	static final long HEAR_OUT_TICKS = 200L;
	/** Pleading: the chance at no warmth, and how much each point of warmth adds; what it costs in trust. */
	static final float PLEAD_BASE = 0.35F, PLEAD_PER_WARMTH = 0.005F;
	static final int PLEAD_TRUST = -5;
	/** Paying off: the price by weight (emeralds' worth); what it costs in trust and respect. */
	static final int PAY_LIGHT = 3, PAY_MEDIUM = 8, PAY_HEAVY = 20, PAY_TRUST = -10, PAY_RESPECT = -5;
	/** Staring down: the chance, and what each rank of Stare Down adds (only a weaker witness can be cowed); what it costs. */
	static final float THREAT_BASE = 0.4F, THREAT_PER_RANK = 0.2F;
	static final int THREAT_WARMTH = -20, THREAT_TRUST = -10, THREAT_RESPECT = 5;
	/** House to house: how many each teller tells, how far they look (blocks), how deep it goes, and when (ticks after). */
	static final int TELLS = 2, HOPS = 3;
	static final double TELL_RANGE = 24.0;
	static final int TELL_MIN = 1200, TELL_MAX = 8000;
	/** Down the road: blocks a day, the shortest wait (ticks), and the reputation it costs with each realm it reaches. */
	static final double ROAD_BLOCKS_A_DAY = 600.0;
	static final long ROAD_MIN_TICKS = 24000L;
	static final int ROAD_REP = -15;

	private static final class Runner {
		final ServerLevel level;
		final Mob who;
		final UUID player;
		final int faction;
		final String cry;
		final Theft.Weight weight;
		final long until;
		@Nullable Mob guard;
		boolean asked, shushed;
		long holdUntil, saidAt = -SHOVE_SAY_GAP;

		Runner(ServerLevel level, Mob who, @Nullable Mob guard, UUID player, int faction, String cry, Theft.Weight weight, long until) {
			this.level = level;
			this.who = who;
			this.guard = guard;
			this.player = player;
			this.faction = faction;
			this.cry = cry;
			this.weight = weight;
			this.until = until;
		}
	}

	/** A teller's turn to pass on what they know of {@code player}'s crime. */
	private record Tale(ServerLevel level, UUID teller, UUID player, int faction, String cry, int hops, long at) {
	}

	/** News of a heavy crime on its way down the road to {@code faction}. */
	private record News(UUID player, int from, int faction, long at) {
	}

	private static final List<Runner> RUNNERS = new ArrayList<>();
	/** (pick r1) One struck, the only one who saw it, holding the word until their scrap with the player ends. */
	private record Waiting(ServerLevel level, Mob who, UUID player, int faction, String cry, Theft.Weight weight, long since) {
	}

	private static final List<Waiting> WAITING = new ArrayList<>();
	private static final List<Tale> TALES = new ArrayList<>();
	private static final List<News> NEWS = new ArrayList<>();

	// ---- kept over a restart (Andy's A-Life pick w3) ---------------------------------------------------------------------

	/** A tale, a road's news, or one on their way to tell (a runner, or one holding the word), as saved. */
	private record Kept(String kind, String dim, String who, String player, int faction, int from, String cry, String weight, int hops, long at) {
		static final com.mojang.serialization.Codec<Kept> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
				com.mojang.serialization.Codec.STRING.fieldOf("kind").forGetter(Kept::kind),
				com.mojang.serialization.Codec.STRING.optionalFieldOf("dim", "").forGetter(Kept::dim),
				com.mojang.serialization.Codec.STRING.optionalFieldOf("who", "").forGetter(Kept::who),
				com.mojang.serialization.Codec.STRING.fieldOf("player").forGetter(Kept::player),
				com.mojang.serialization.Codec.INT.fieldOf("faction").forGetter(Kept::faction),
				com.mojang.serialization.Codec.INT.optionalFieldOf("from", -1).forGetter(Kept::from),
				com.mojang.serialization.Codec.STRING.optionalFieldOf("cry", "").forGetter(Kept::cry),
				com.mojang.serialization.Codec.STRING.optionalFieldOf("weight", "LIGHT").forGetter(Kept::weight),
				com.mojang.serialization.Codec.INT.optionalFieldOf("hops", 0).forGetter(Kept::hops),
				com.mojang.serialization.Codec.LONG.fieldOf("at").forGetter(Kept::at))
			.apply(i, Kept::new));
	}

	/** On the Overworld: the word of crimes still going about, saved so a restart doesn't let it go. */
	static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<Kept>> KEPT = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		JaymosKingdoms.id("crime_word"), builder -> builder.persistent(Kept.CODEC.listOf()));
	/** Kept every this often (ticks), and when the server stops. */
	static final int KEEP_EVERY = 600;
	/** Runners and holders from before a restart, waiting for their chunk to load; given up this long after their time (ticks). */
	static final long RESTORE_LONGEST = 24000L;
	private static final List<Kept> RESTORING = new ArrayList<>();

	private CrimeWord() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CrimeWord::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(CrimeWord::restore);
		ServerLifecycleEvents.SERVER_STOPPING.register(CrimeWord::keep);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNNERS.clear();
			WAITING.clear();
			TALES.clear();
			NEWS.clear();
			RESTORING.clear();
		});
	}

	private static String dim(ServerLevel level) {
		return level.dimension().identifier().toString();
	}

	private static @Nullable ServerLevel level(MinecraftServer server, String dim) {
		for (ServerLevel l : server.getAllLevels()) {
			if (dim(l).equals(dim)) {
				return l;
			}
		}
		return null;
	}

	/** Everything going about now, saved on the Overworld. */
	private static void keep(MinecraftServer server) {
		List<Kept> out = new ArrayList<>();
		for (Tale t : TALES) {
			out.add(new Kept("tale", dim(t.level()), t.teller().toString(), t.player().toString(), t.faction(), -1, t.cry(), "LIGHT", t.hops(), t.at()));
		}
		for (News n : NEWS) {
			out.add(new Kept("news", "", "", n.player().toString(), n.faction(), n.from(), "", "LIGHT", 0, n.at()));
		}
		for (Runner r : RUNNERS) {
			out.add(new Kept("runner", dim(r.level), r.who.getStringUUID(), r.player.toString(), r.faction, -1, r.cry, r.weight.name(), 0, r.until));
		}
		for (Waiting x : WAITING) {
			out.add(new Kept("waiting", dim(x.level()), x.who().getStringUUID(), x.player().toString(), x.faction(), -1, x.cry(), x.weight().name(), 0,
				x.since()));
		}
		out.addAll(RESTORING);
		Factions.level(server).setAttached(KEPT, List.copyOf(out));
	}

	/** What was going about when the server last stopped, going about again. */
	private static void restore(MinecraftServer server) {
		for (Kept k : Factions.level(server).getAttachedOrElse(KEPT, List.<Kept>of())) {
			try {
				UUID player = UUID.fromString(k.player());
				switch (k.kind()) {
					case "tale" -> {
						ServerLevel level = level(server, k.dim());
						if (level != null) {
							TALES.add(new Tale(level, UUID.fromString(k.who()), player, k.faction(), k.cry(), k.hops(), k.at()));
						}
					}
					case "news" -> NEWS.add(new News(player, k.from(), k.faction(), k.at()));
					default -> RESTORING.add(k);
				}
			} catch (IllegalArgumentException e) {
				// (a bad entry: let it go)
			}
		}
	}

	/** Runners and holders from before a restart back at it, once they're loaded. */
	private static void restoring(MinecraftServer server, long now) {
		for (Iterator<Kept> it = RESTORING.iterator(); it.hasNext();) {
			Kept k = it.next();
			ServerLevel level = level(server, k.dim());
			Theft.Weight weight;
			try {
				weight = Theft.Weight.valueOf(k.weight());
			} catch (IllegalArgumentException e) {
				weight = Theft.Weight.LIGHT;
			}
			if (level == null || now > k.at() + RESTORE_LONGEST + (k.kind().equals("waiting") ? WAIT_MOST : 0L)) {
				it.remove();
				continue;
			}
			if (!(level.getEntity(UUID.fromString(k.who())) instanceof Mob who) || !who.isAlive()) {
				continue;
			}
			it.remove();
			UUID player = UUID.fromString(k.player());
			if (k.kind().equals("runner")) {
				RUNNERS.add(new Runner(level, who, null, player, k.faction(), k.cry(), weight, k.at()));
			} else {
				WAITING.add(new Waiting(level, who, player, k.faction(), k.cry(), weight, k.at()));
			}
		}
	}

	// ---- the runner ----------------------------------------------------------------------------------------------------

	/**
	 * (From {@link Theft#commit}) {@code seen} saw {@code player} at a crime against {@code f}; {@code witness} would cry out. If no
	 * guard of {@code f} saw it or is in earshot, and one is within {@link #RUN_RANGE}, the witness runs to tell them: true (the
	 * law waits). False: the law knows now.
	 */
	static boolean run(ServerLevel level, ServerPlayer player, Faction f, String cry, Theft.Weight w, List<LivingEntity> seen, LivingEntity witness) {
		if (!(witness instanceof Mob) || witness instanceof IronGolem) {
			return false;
		}
		for (LivingEntity e : seen) {
			if (guard(level, f, e)) {
				return false;
			}
		}
		Mob runner = pick(player, seen);
		if (runner == null) {
			// (pick r1) everyone who saw it is fighting you: the one struck goes once the scrap is over
			if (!(witness instanceof Mob struck)) {
				return false;
			}
			Mob guard = nearestGuard(level, f, struck);
			if (guard == null || guard.distanceTo(struck) <= Theft.SHOUT_RANGE) {
				// (no guard near enough to run to: the cry is all; one in earshot hears it at once)
				return false;
			}
			WAITING.removeIf(x -> x.who() == struck && x.player().equals(player.getUUID()));
			WAITING.add(new Waiting(level, struck, player.getUUID(), f.id(), cry, w, level.getGameTime()));
			return true;
		}
		return send(level, player, f, cry, w, runner);
	}

	/**
	 * (pick r1) Who of those who saw it runs for the guard: the first who can speak, isn't fighting {@code player} (in their
	 * scrap or set on them) and isn't down. Null if there's no one but those fighting.
	 */
	private static @Nullable Mob pick(ServerPlayer player, List<LivingEntity> seen) {
		for (LivingEntity e : seen) {
			if (e instanceof Mob m && !(e instanceof IronGolem) && m.isAlive() && !m.isBaby() && !Retaliation.brawlingWith(m, player)
				&& Comrades.target(m) != player && !Downed.isDowned(m) && !Captives.bound(m)) {
				return m;
			}
		}
		return null;
	}

	/** The nearest of {@code f}'s guards within {@link #RUN_RANGE} of {@code from}, or null. */
	private static @Nullable Mob nearestGuard(ServerLevel level, Faction f, Mob from) {
		Mob nearest = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, from.getBoundingBox().inflate(RUN_RANGE), m -> m.isAlive() && guard(level, f, m))) {
			if (m.distanceTo(from) <= RUN_RANGE && (nearest == null || m.distanceToSqr(from) < nearest.distanceToSqr(from))) {
				nearest = m;
			}
		}
		return nearest;
	}

	/** {@code runner} sets off for the nearest guard; false (the law knows now) if a guard hears the cry, or none is near. */
	private static boolean send(ServerLevel level, ServerPlayer player, Faction f, String cry, Theft.Weight w, Mob runner) {
		LivingEntity witness = runner;
		Mob nearest = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, witness.getBoundingBox().inflate(RUN_RANGE), m -> m.isAlive() && guard(level, f, m))) {
			if (m.distanceTo(witness) <= Theft.SHOUT_RANGE) {
				// a cry within earshot counts at once
				return false;
			}
			if (m.distanceTo(witness) <= RUN_RANGE && (nearest == null || m.distanceToSqr(witness) < nearest.distanceToSqr(witness))) {
				nearest = m;
			}
		}
		if (nearest == null) {
			return false;
		}
		RUNNERS.add(new Runner(level, runner, nearest, player.getUUID(), f.id(), cry, w, level.getGameTime() + RUN_TICKS));
		Speech.say(level, runner, Component.translatable("message.jaymoskingdoms.crime_word.off." + level.getRandom().nextInt(3)), Speech.YELLOW, Theft.SHOUT_RANGE);
		return true;
	}

	/** {@code e} is one of {@code f}'s guards: a fighting folk of the realm, or a golem where its law holds. */
	private static boolean guard(ServerLevel level, Faction f, LivingEntity e) {
		if (e instanceof Folk folk) {
			return folk.factionId() == f.id() && folk.combatant();
		}
		if (e instanceof IronGolem g && !g.isPlayerCreated()) {
			Faction theirs = Theft.lawAt(level, g.blockPosition());
			return theirs != null && theirs.id() == f.id();
		}
		return false;
	}

	private static void runners(MinecraftServer server, long now) {
		for (Iterator<Runner> it = RUNNERS.iterator(); it.hasNext();) {
			Runner r = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(r.player);
			Faction f = Factions.get(server, r.faction);
			if (player == null || f == null || r.who.isRemoved() || !r.who.isAlive() || Captives.bound(r.who) || PowersCompat.outOfPlay(r.who)) {
				// stopped for good (dead, bound, down), or the one they saw has gone: the word never gets there
				it.remove();
				continue;
			}
			if (r.guard == null || !r.guard.isAlive() || r.guard.isRemoved()) {
				r.guard = null;
				for (Mob m : r.level.getEntitiesOfClass(Mob.class, r.who.getBoundingBox().inflate(RUN_RANGE), m -> m.isAlive() && guard(r.level, f, m))) {
					if (r.guard == null || m.distanceToSqr(r.who) < r.guard.distanceToSqr(r.who)) {
						r.guard = m;
					}
				}
			}
			boolean there = r.guard != null && r.who.distanceTo(r.guard) <= ARRIVE;
			if (there || now >= r.until) {
				it.remove();
				LivingEntity crier = r.guard != null ? r.guard : r.who;
				if (r.guard != null) {
					Recollections.rememberHeard(r.guard, player, Recollections.Kind.CRIME, Component.translatable("recall.jaymoskingdoms.crime." + r.cry),
						r.who.getName().getString());
				}
				spread(r.level, player, f, r.cry, r.guard != null ? List.of(r.who, r.guard) : List.of(r.who));
				Theft.lawKnows(player, r.level, f, r.cry, r.weight, crier);
				continue;
			}
			if (player.level() == r.level && player.distanceTo(r.who) <= CATCH_RANGE && !r.asked) {
				// caught up with: they stop to hear you out
				r.asked = true;
				r.holdUntil = now + HEAR_OUT_TICKS;
				hush(player, r);
			}
			if (now < r.holdUntil) {
				r.who.getNavigation().stop();
				if (r.who instanceof Villager v) {
					v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
				}
				r.who.getLookControl().setLookAt(player);
			} else if (r.guard != null) {
				// (pick r2) a run, not a fight: the stance goes, and anyone in the way is shoved aside
				r.who.setAggressive(false);
				shove(r, player, now);
				if (r.who instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(r.guard, true), RUN_SPEED, 1);
				} else {
					r.who.getNavigation().moveTo(r.guard, FOLK_RUN_SPEED);
				}
			}
		}
	}

	/**
	 * (pick r2) Anyone standing in {@code r}'s way (near, ahead of them on the way to the guard) is pushed aside, no harm done;
	 * the one who did it only once they've been heard out ({@link Runner#asked}): the first time they catch the runner up, the
	 * runner stops for them.
	 */
	private static void shove(Runner r, ServerPlayer culprit, long now) {
		if (r.guard == null) {
			return;
		}
		net.minecraft.world.phys.Vec3 way = r.guard.position().subtract(r.who.position()).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0E-4) {
			return;
		}
		way = way.normalize();
		for (ServerPlayer p : r.level.getEntitiesOfClass(ServerPlayer.class, r.who.getBoundingBox().inflate(SHOVE_RANGE),
			p -> p.isAlive() && !p.isSpectator() && (p != culprit || r.asked))) {
			net.minecraft.world.phys.Vec3 to = p.position().subtract(r.who.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() > SHOVE_RANGE * SHOVE_RANGE || to.dot(way) <= 0.0) {
				continue;
			}
			// aside, off the line they're running: the side they already stand on, else their left
			net.minecraft.world.phys.Vec3 side = to.subtract(way.scale(to.dot(way)));
			side = side.lengthSqr() < 1.0E-3 ? new net.minecraft.world.phys.Vec3(-way.z, 0.0, way.x) : side.normalize();
			p.knockback(SHOVE_STRENGTH, -side.x, -side.z, r.level.damageSources().mobAttack(r.who), 0.0F);
			p.needsSync = true;
			p.syncVelocity = true;
			r.who.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			r.level.playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.9F);
			if (now - r.saidAt >= SHOVE_SAY_GAP) {
				r.saidAt = now;
				Speech.say(r.level, r.who, Component.translatable("message.jaymoskingdoms.crime_word.shove." + r.level.getRandom().nextInt(3)), Speech.YELLOW,
					Theft.SHOUT_RANGE);
			}
		}
	}

	/**
	 * (pick r1) The struck ones holding the word: once their scrap with the player is over (or {@link #WAIT_MOST} has gone
	 * by), they set off for the guard, or cry it out if no guard is near; down, dead, bound, or the player gone, it never
	 * gets there.
	 */
	private static void waiting(MinecraftServer server, long now) {
		for (Iterator<Waiting> it = WAITING.iterator(); it.hasNext();) {
			Waiting x = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(x.player());
			Faction f = Factions.get(server, x.faction());
			Mob who = x.who();
			if (player == null || f == null || who.isRemoved() || !who.isAlive() || Captives.bound(who) || PowersCompat.outOfPlay(who)
				|| Downed.isDowned(who)) {
				it.remove();
				continue;
			}
			if (Retaliation.brawlingWith(who, player) && now - x.since < WAIT_MOST) {
				continue;
			}
			it.remove();
			if (!send(x.level(), player, f, x.cry(), x.weight(), who)) {
				spread(x.level(), player, f, x.cry(), List.of(who));
				Theft.lawKnows(player, x.level(), f, x.cry(), x.weight(), who);
			}
		}
	}

	// ---- hushing -------------------------------------------------------------------------------------------------------

	private static void hush(ServerPlayer player, Runner r) {
		MinecraftServer server = player.level().getServer();
		Faction f = Factions.get(server, r.faction);
		int price = r.weight == Theft.Weight.HEAVY ? PAY_HEAVY : r.weight == Theft.Weight.MEDIUM ? PAY_MEDIUM : PAY_LIGHT;
		String k = "talk.jaymoskingdoms.crime_word.";
		Menus.ask(player, r.who, Component.translatable(k + "caught"), List.of(
			Menus.Choice.of(Component.translatable(k + "plead"), p -> plead(p, r)),
			Menus.Choice.of(Component.translatable(k + "pay", Currencies.asked(server, f, price)), Currencies.canPay(server, player, f, price), p -> pay(p, r, f, price)),
			Menus.Choice.of(Component.translatable(k + "threaten"), p -> threaten(p, r)),
			Menus.Choice.of(Component.translatable(k + "let_go"), p -> r.holdUntil = 0L)));
	}

	private static void plead(ServerPlayer player, Runner r) {
		float chance = PLEAD_BASE + Bearings.warmth(r.who, player) * PLEAD_PER_WARMTH;
		Bearings.move(r.who, player, PLEAD_TRUST, 0, 0);
		hushed(player, r, "plead", r.level.getRandom().nextFloat() < chance);
	}

	private static void pay(ServerPlayer player, Runner r, @Nullable Faction f, int price) {
		Commandments.act(player, "bribe");
		Currencies.fine(player.level().getServer(), player, f, price);
		Bearings.move(r.who, player, PAY_TRUST, PAY_RESPECT, 0);
		hushed(player, r, "pay", true);
	}

	private static void threaten(ServerPlayer player, Runner r) {
		float chance = Will.weaker(player, r.who) ? THREAT_BASE + THREAT_PER_RANK * Will.rank(player, Skills.Perk.STARE_DOWN) : 0.0F;
		boolean cowed = r.level.getRandom().nextFloat() < chance;
		Bearings.move(r.who, player, THREAT_TRUST, cowed ? THREAT_RESPECT : 0, THREAT_WARMTH);
		hushed(player, r, "threaten", cowed);
	}

	/** The ] wheel's Shush: how far a witness running to the guards can see it (blocks), and the odds it cows them. */
	static final double SHUSH_RANGE = 16.0;
	static final float SHUSH_WEAKER = 0.3F, SHUSH_PER_RANK = 0.15F, SHUSH_STRONGER = 0.1F, SHUSH_TIMID = 0.25F, SHUSH_BOLD = 0.2F;

	/**
	 * (From {@code Hearing#emote}) {@code player} shushed (the ] wheel's Shush; Andy, 2026-12-03: "the people that are
	 * running to guards may be intimidated enough by the gesture to stop"): each witness of theirs on the way to a guard
	 * who can see it, once each, may be cowed into going home quiet. Likelier from someone of stronger will than them
	 * ({@link Will#weaker}, and Stare Down's ranks), and from the timid; less from the brave, the proud and hotheads.
	 */
	public static void shushed(ServerPlayer player) {
		for (Runner r : new ArrayList<>(RUNNERS)) {
			if (r.shushed || !r.player.equals(player.getUUID()) || r.level != player.level() || !r.who.isAlive()
				|| r.who.distanceToSqr(player) > SHUSH_RANGE * SHUSH_RANGE || !r.who.hasLineOfSight(player)) {
				continue;
			}
			r.shushed = true;
			float chance = Will.weaker(player, r.who) ? SHUSH_WEAKER + SHUSH_PER_RANK * Will.rank(player, Skills.Perk.STARE_DOWN) : SHUSH_STRONGER;
			Temperaments.Temperament t = Temperaments.of(r.who);
			if (t == Temperaments.Temperament.TIMID) {
				chance += SHUSH_TIMID;
			} else if (t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.PROUD || t == Temperaments.Temperament.HOTHEADED) {
				chance -= SHUSH_BOLD;
			}
			boolean cowed = r.level.getRandom().nextFloat() < chance;
			if (cowed) {
				Bearings.move(r.who, player, THREAT_TRUST / 2, THREAT_RESPECT, THREAT_WARMTH / 2);
			}
			hushed(player, r, "shush", cowed);
		}
	}

	/** How the talk went: hushed, the runner goes home quiet; not, they run on at once. */
	private static void hushed(ServerPlayer player, Runner r, String how, boolean kept) {
		Speech.say(r.level, r.who, Component.translatable("talk.jaymoskingdoms.crime_word." + how + (kept ? ".yes" : ".no")), kept ? Speech.WHITE : Speech.YELLOW,
			Theft.SHOUT_RANGE);
		if (kept) {
			RUNNERS.remove(r);
		} else {
			r.holdUntil = 0L;
		}
	}

	// ---- house to house ------------------------------------------------------------------------------------------------

	/** {@code tellers} know of {@code player}'s crime: over the next day each tells a few more of {@code f}'s people. */
	static void spread(ServerLevel level, ServerPlayer player, Faction f, String cry, List<LivingEntity> tellers) {
		for (LivingEntity t : tellers) {
			if (Recollections.rememberer(t)) {
				TALES.add(new Tale(level, t.getUUID(), player.getUUID(), f.id(), cry, 0, level.getGameTime() + later(level)));
			}
		}
	}

	private static long later(ServerLevel level) {
		return TELL_MIN + level.getRandom().nextInt(TELL_MAX - TELL_MIN);
	}

	private static void tales(MinecraftServer server, long now) {
		List<Tale> next = new ArrayList<>();
		for (Iterator<Tale> it = TALES.iterator(); it.hasNext();) {
			Tale t = it.next();
			if (t.level().getGameTime() < t.at()) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(t.player());
			if (player == null || !(t.level().getEntity(t.teller()) instanceof LivingEntity teller) || !teller.isAlive()) {
				continue;
			}
			int told = 0;
			for (LivingEntity e : t.level().getEntitiesOfClass(LivingEntity.class, teller.getBoundingBox().inflate(TELL_RANGE),
				x -> x != teller && x.isAlive() && !x.isSleeping() && Recollections.rememberer(x) && ours(t.level(), t.faction(), x))) {
				if (told >= TELLS || knows(e, player)) {
					continue;
				}
				Recollections.rememberHeard(e, player, Recollections.Kind.CRIME, Component.translatable("recall.jaymoskingdoms.crime." + t.cry()),
					teller.getName().getString());
				told++;
				if (t.hops() + 1 < HOPS) {
					next.add(new Tale(t.level(), e.getUUID(), t.player(), t.faction(), t.cry(), t.hops() + 1, t.level().getGameTime() + later(t.level())));
				}
			}
		}
		TALES.addAll(next);
	}

	/** {@code e} is one of the faction's people: its folk, or a villager where its law holds. */
	private static boolean ours(ServerLevel level, int faction, LivingEntity e) {
		if (e instanceof Folk folk) {
			return folk.factionId() == faction;
		}
		Faction law = Theft.lawAt(level, e.blockPosition());
		return law != null && law.id() == faction;
	}

	/** {@code who} already knows of a crime of {@code player}'s (saw it or heard). */
	private static boolean knows(LivingEntity who, ServerPlayer player) {
		for (Recollections.Recollection r : Recollections.of(who, player)) {
			if (r.kind().equals(Recollections.Kind.CRIME.key())) {
				return true;
			}
		}
		return false;
	}

	// ---- down the road -------------------------------------------------------------------------------------------------

	/** (From {@link Theft#lawKnows}) a heavy crime against {@code f}: the news sets off down each of its roads. */
	static void road(ServerLevel level, ServerPlayer player, Faction f, String cry) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		for (Roads.Road road : Roads.network(server).roads()) {
			int other = road.a() == f.id() ? road.b() : road.b() == f.id() ? road.a() : -1;
			Faction to = other < 0 ? null : Factions.get(server, other);
			if (to == null) {
				continue;
			}
			double blocks = Math.sqrt(f.seat().distSqr(to.seat()));
			long wait = Math.max(ROAD_MIN_TICKS, Math.round(blocks / ROAD_BLOCKS_A_DAY * 24000.0));
			NEWS.add(new News(player.getUUID(), f.id(), to.id(), now + wait));
		}
	}

	private static void news(MinecraftServer server, long now) {
		for (Iterator<News> it = NEWS.iterator(); it.hasNext();) {
			News n = it.next();
			if (now < n.at()) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(n.player());
			if (player == null) {
				// (it waits for them: the road keeps its news)
				continue;
			}
			it.remove();
			Faction from = Factions.get(server, n.from()), to = Factions.get(server, n.faction());
			if (from == null || to == null || Wars.enemy(player, to)) {
				continue;
			}
			Reputation.change(player, to, ROAD_REP);
			Approaches.suspect(player, to.id(), now);
			// (no word to the player: they find out from how its folk treat them, and hear them gossip of it)
			Theft.gossip(player, to, "road", Component.literal(from.name()));
		}
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 20 == 3 && !RESTORING.isEmpty()) {
			restoring(server, now);
		}
		if (now % KEEP_EVERY == 0) {
			keep(server);
		}
		if (!RUNNERS.isEmpty() && now % 5 == 0) {
			runners(server, now);
		}
		if (!WAITING.isEmpty() && now % 20 == 0) {
			waiting(server, now);
		}
		if (now % 20 == 0) {
			if (!TALES.isEmpty()) {
				tales(server, now);
			}
			if (!NEWS.isEmpty()) {
				news(server, now);
			}
		}
	}

	/** {@code mob} is running to tell on someone (other work leaves them be). */
	public static boolean running(Mob mob) {
		for (Runner r : RUNNERS) {
			if (r.who == mob) {
				return true;
			}
		}
		return false;
	}

	/** (pick r1) {@code mob} saw a crime of {@code player}'s and will tell the guard once their scrap is over. */
	static boolean holding(Mob mob) {
		for (Waiting x : WAITING) {
			if (x.who() == mob) {
				return true;
			}
		}
		return false;
	}
}
