package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.Bounties;
import com.jaymoskingdoms.CharacterNames;
import com.jaymoskingdoms.Crowns;
import com.jaymoskingdoms.DisasterRelief;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KingdomEvents;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.SeatPlans;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.Tempers;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.Upkeep;
import com.jaymoskingdoms.Wars;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A player who wrecks a town (Andy's destruction picks, 2026-12-23: "if i were to use an ascended gravity meteor and destroy a
 * castle would they comment on it? rebuild? leave?"). Every blast a player sets off ({@code ServerExplosionMixin}: a power's,
 * TNT they lit, a meteor's) that breaks a settlement's blocks is added up here, per player and settlement, until
 * {@link #QUIET} passes with no more; then the town answers it all at once ({@link #settle}):
 * <ul>
 * <li><b>b1, a crime.</b> {@link Theft.Crime#WRECKING} against the realm, weighed by how much broke ({@link #weight}), cried out by
 * whoever saw the player at it, and found out all the same once it's {@link #FOUND_OUT} blocks or more. Not against a realm at
 * war with theirs, nor their own.</li>
 * <li><b>b2, knowing it was you.</b> Those who had the player in sight as a blast went off, and those who watched a meteor fall
 * with its caster in view ({@link Oddities}: Powers marks the rock with whose it is), tie it to them; the talk names them.</li>
 * <li><b>m1, a disaster.</b> A great strike ({@link #great}) counts as one ({@link DisasterRelief#strike}): the news goes out,
 * the treasury pays for the repairs (the holes it left are mended without charging it again, {@link BlastMend#unpay}), the
 * ruler answers by temper, relief quests go up, and the town remembers it for years ({@link DisasterMemory}).</li>
 * <li><b>m3, the bill.</b> What the town paid is put on whoever it blames: a bounty of that much ({@link Bounties#bill}).</li>
 * <li><b>l1, fear.</b> A great strike leaves the town afraid for {@link #FEAR_DAYS} days ({@link #fear}): its folk may pack up and
 * go ({@link Emigrants}), the more so if their own home was hit, less as the mending goes on.</li>
 * <li><b>t2, the one who did it.</b> Their standing in the realm drops hard ({@link #REP_GREAT}), its timid run from them on
 * sight for {@link #FEARED_DAYS} days, and if they rule a realm or are sworn to one, its ruler may call it an act of war (by
 * temper: the noble, the noble tyrant and the reveller only send the bill).</li>
 * </ul>
 * The castle seat itself is mended from its own plan ({@link SeatPlans}), and its court moves while it can't be held there.
 */
public final class Strikes {
	/** A strike is over once this long (ticks) passes with no more blasts from the same player on the same settlement. */
	static final long QUIET = 200L;
	/** Blocks broken, at least, for it to count at all; to be a medium crime; a heavy one. */
	public static final int LEAST = 6, MEDIUM_AT = 40, HEAVY_AT = 200;
	/** This many blocks or more, and the town finds out who did it even if nobody saw. */
	static final int FOUND_OUT = 200;
	/** A great strike: this many blocks, or this many of its people killed, or this many of its seat's. */
	public static final int GREAT_BLOCKS = 200, GREAT_DEATHS = 3, GREAT_SEAT = 60;
	/** Its magnitude for the disaster books (great, {@link DisasterMemory#GREAT}, and up): more blocks, more dead. */
	public static final int MAGNITUDE = 4, MAGNITUDE_BLOCKS = 600, MAGNITUDE_DEATHS = 6, MAGNITUDE_MOST = 6;
	/** Reputation lost on top of the crime's, for a great strike known to be yours. */
	static final int REP_GREAT = -80;
	/** A watcher ties a falling meteor to its caster this near (blocks); a tie holds this long (ticks). */
	public static final double TIE_RANGE = 96.0;
	static final long TIE_TICKS = 1200L;
	/** Those who saw it count as its witnesses this near where it struck (blocks): a watcher far off is another town's tale. */
	static final double SEEN_NEAR = 256.0;
	/** How long the town stays afraid (days), and how much more likely a day that each grown villager packs up and goes. */
	static final long FEAR_DAYS = 4;
	static final float FEAR = 0.03F, FEAR_HOME = 2.0F, FEAR_LEAST = 0.2F;
	/** How long its timid run from the one who did it (days), how near they see them, how often each runs again (ticks). */
	static final long FEARED_DAYS = 3;
	static final double FEARED_NEAR = 20.0;
	static final long FEARED_AGAIN = 200L;
	/** A villager's home this near a blast of the strike (blocks) was hit. */
	static final double HOME_HIT = 6.0;

	/** A strike still going on: who, on whom, what it has broken so far, who saw. Not saved: it settles in seconds. */
	static final class Pending {
		final UUID player;
		final int faction;
		final Vec3 first;
		final long began;
		long last;
		int blocks, deaths;
		double reach;
		boolean seat;
		final Set<UUID> seen = new HashSet<>();
		final List<double[]> blasts = new ArrayList<>();

		Pending(UUID player, int faction, Vec3 first, long now) {
			this.player = player;
			this.faction = faction;
			this.first = first;
			this.began = now;
			this.last = now;
		}
	}

	/** A town's fear after a great strike: until when (game time), the holes it had to mend then, and where its blasts were. */
	record Fear(long until, int holes, List<Long> hit) {
		static final Codec<Fear> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("until").forGetter(Fear::until),
				Codec.INT.optionalFieldOf("holes", 0).forGetter(Fear::holes),
				Codec.LONG.listOf().optionalFieldOf("hit", List.of()).forGetter(Fear::hit))
			.apply(i, Fear::new));
	}

	/** On the Overworld (Factions' level): settlement id → its fear. Saved. */
	static final AttachmentType<Map<String, Fear>> FEARS = AttachmentRegistry.create(JaymosKingdoms.id("strike_fears"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Fear.CODEC)));
	/** On the Overworld: "player|settlement" → until when its timid run from them. Saved. */
	static final AttachmentType<Map<String, Long>> FEARED = AttachmentRegistry.create(JaymosKingdoms.id("strike_feared"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private static final Map<String, Pending> PENDING = new HashMap<>();
	/** Caster → (watcher → when they saw them call a meteor down). */
	private static final Map<UUID, Map<UUID, Long>> TIES = new HashMap<>();
	/** When each villager last ran from someone they fear (not saved). */
	private static final Map<UUID, Long> RAN = new HashMap<>();

	private Strikes() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Strikes::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && entity.level() instanceof ServerLevel level && person(entity)) {
				died(level, player, entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			TIES.clear();
			RAN.clear();
		});
	}

	private static boolean person(LivingEntity e) {
		return e instanceof Villager || e instanceof Folk;
	}

	private static String key(UUID player, int faction) {
		return player + "|" + faction;
	}

	// ---- what happens --------------------------------------------------------------------------------------------------

	/**
	 * ({@code ServerExplosionMixin}) A blast {@code by} a player at {@code center}, {@code radius} across, is about to break
	 * {@code targets}: on a settlement's land, it's part of their strike on it.
	 */
	public static void blast(ServerLevel level, Vec3 center, double radius, List<BlockPos> targets, @Nullable Entity by) {
		if (!(by instanceof ServerPlayer player) || player.isSpectator()) {
			return;
		}
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return;
		}
		BlockPos at = BlockPos.containing(center);
		Faction f = Factions.around(server, level, at, Upkeep.NOTE_RADIUS);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN || BlastMend.siege(level, center)) {
			return;
		}
		int broke = 0;
		for (BlockPos pos : targets) {
			if (!level.getBlockState(pos).isAir()) {
				broke++;
			}
		}
		long now = level.getGameTime();
		String key = key(player.getUUID(), f.id());
		Pending p = PENDING.computeIfAbsent(key, k -> new Pending(player.getUUID(), f.id(), center, now));
		p.last = now;
		p.blocks += broke;
		p.reach = Math.max(p.reach, radius);
		p.blasts.add(new double[] {center.x, center.y, center.z, radius});
		if (!p.seat && SeatPlans.inSeat(level, f, center, radius)) {
			p.seat = true;
		}
		for (LivingEntity w : Theft.crimeWitnesses(level, f, player)) {
			p.seen.add(w.getUUID());
		}
		// (the castle's own plan: what of the seat this blast broke goes back as it was)
		SeatPlans.struck(level, f, center, radius);
	}

	/** {@code player} killed {@code victim}, one of a settlement's people: it counts against their strike there, if any. */
	private static void died(ServerLevel level, ServerPlayer player, LivingEntity victim) {
		if (PENDING.isEmpty()) {
			return;
		}
		Faction f = Factions.around(level.getServer(), level, victim.blockPosition(), Upkeep.NOTE_RADIUS);
		if (f == null) {
			return;
		}
		Pending p = PENDING.get(key(player.getUUID(), f.id()));
		if (p != null) {
			p.deaths++;
		}
	}

	/** (Oddities) {@code watcher} saw {@code caster} as their meteor came down: it's theirs, to whoever watched. */
	public static void tie(LivingEntity caster, LivingEntity watcher, long now) {
		TIES.computeIfAbsent(caster.getUUID(), k -> new HashMap<>()).put(watcher.getUUID(), now);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!PENDING.isEmpty()) {
			for (Iterator<Pending> it = PENDING.values().iterator(); it.hasNext();) {
				Pending p = it.next();
				if (now - p.last >= QUIET) {
					it.remove();
					try {
						settle(level, p, now);
					} catch (RuntimeException e) {
						JaymosKingdoms.LOGGER.warn("A strike on settlement {} couldn't be settled: {}", p.faction, e.toString());
					}
				}
			}
		}
		if (now % 20 == 0) {
			feared(level, now);
		}
		if (now % 1200 == 0) {
			TIES.values().forEach(m -> m.values().removeIf(t -> now - t > TIE_TICKS));
			TIES.values().removeIf(Map::isEmpty);
			RAN.values().removeIf(t -> now - t > FEARED_AGAIN * 4);
			forget(level, now);
		}
	}

	// ---- the reckoning -------------------------------------------------------------------------------------------------

	/** How heavy a crime a strike of {@code blocks} is. */
	public static Theft.Weight weight(int blocks) {
		return blocks >= HEAVY_AT ? Theft.Weight.HEAVY : blocks >= MEDIUM_AT ? Theft.Weight.MEDIUM : Theft.Weight.LIGHT;
	}

	/** Whether a strike that broke {@code blocks}, killed {@code deaths} and broke into the seat counts as a disaster. */
	public static boolean great(int blocks, int deaths, boolean seat) {
		return blocks >= GREAT_BLOCKS || deaths >= GREAT_DEATHS || seat && blocks >= GREAT_SEAT;
	}

	/** Its magnitude in the disaster books. */
	public static int magnitude(int blocks, int deaths) {
		return Math.min(MAGNITUDE_MOST, MAGNITUDE + (blocks >= MAGNITUDE_BLOCKS ? 1 : 0) + (deaths >= MAGNITUDE_DEATHS ? 1 : 0));
	}

	/** The strike {@code p} is over: the town answers it. */
	private static void settle(ServerLevel level, Pending p, long now) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, p.faction);
		if (f == null || f.fallen() || p.blocks < LEAST && p.deaths == 0) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(p.player);
		// who saw them at it, and who watched their meteor come down with them in sight
		Set<UUID> saw = new HashSet<>(p.seen);
		Map<UUID, Long> ties = TIES.get(p.player);
		if (ties != null) {
			ties.forEach((who, t) -> {
				if (now - t <= TIE_TICKS) {
					saw.add(who);
				}
			});
		}
		List<LivingEntity> seen = new ArrayList<>();
		for (UUID id : saw) {
			if (level.getEntity(id) instanceof LivingEntity e && e.isAlive() && !(e instanceof Player) && e.position().closerThan(p.first, SEEN_NEAR)) {
				seen.add(e);
			}
		}
		boolean foundOut = seen.isEmpty() && p.blocks >= FOUND_OUT;
		if (foundOut) {
			// (nobody saw, but a thing that size is found out: the folk who come to look at it know whose it was)
			seen.addAll(level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.containing(p.first)).inflate(Upkeep.NOTE_RADIUS),
				v -> v.isAlive() && !v.isBaby()).stream().limit(3).toList());
		}
		boolean known = !seen.isEmpty();
		boolean great = great(p.blocks, p.deaths, p.seat);
		boolean blamable = player != null && !player.isCreative() && !Wars.enemy(player, f) && !Crowns.rules(server, f, player.getUUID());
		JaymosKingdoms.LOGGER.info("[strike] {} on {}: {} blocks, {} dead{}{}, {}", player != null ? CharacterNames.plainName(player) : p.player,
			f.name(), p.blocks, p.deaths, p.seat ? ", the seat hit" : "", great ? ", a great strike" : "", known ? "known" : "nobody knows whose");
		// b1: the crime
		if (blamable && f.type() != FactionType.BARBARIAN) {
			Theft.commit(player, level, f, Theft.Crime.WRECKING, weight(p.blocks), true, seen);
		}
		// m1: a disaster
		long paid = 0L;
		if (great) {
			String by = known && player != null ? CharacterNames.plainName(player) : "";
			paid = DisasterRelief.strike(level, f, magnitude(p.blocks, p.deaths), by);
			BlastMend.unpay(level, f.id());
			fearful(level, f, p, now);
		} else {
			paid = (long)Math.min(p.blocks, BlastMend.BLAST_MOST) * BlastMend.PAID_COST;
		}
		// l2 and m2: the seat mended from its plan, and its court moved while it can't sit there
		if (p.seat) {
			SeatPlans.settle(level, f);
		}
		if (!blamable || !known) {
			return;
		}
		// m3: the bill
		if (paid > 0L) {
			Bounties.bill(player, level, f, Theft.Crime.WRECKING.cry, (int)Math.min(Integer.MAX_VALUE, paid));
		}
		if (!great) {
			return;
		}
		// t2: standing, the timid, and maybe war
		Reputation.change(player, f, REP_GREAT);
		Map<String, Long> feared = new HashMap<>(level.getAttachedOrElse(FEARED, Map.of()));
		feared.put(key(player.getUUID(), f.id()), now + FEARED_DAYS * 24000L);
		level.setAttached(FEARED, Map.copyOf(feared));
		war(level, f, player);
	}

	/** {@code f}, struck by {@code player}, may call it an act of war on the realm they rule or are sworn to. */
	private static void war(ServerLevel level, Faction f, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		Faction theirs = Factions.of(server, player.getUUID());
		if (theirs == null || theirs.fallen() || !theirs.type().isRealm() || !f.type().isRealm() || theirs.id() == f.id()) {
			return;
		}
		Tempers.Temper temper = Tempers.of(f);
		if (temper == Tempers.Temper.NOBLE || temper == Tempers.Temper.NOBLE_TYRANT || temper == Tempers.Temper.REVELER) {
			// (a noble sends the bill, not an army)
			return;
		}
		if (Wars.declare(server, f, theirs, false) == null) {
			KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.strike.war", f.name(), theirs.name()).withStyle(ChatFormatting.RED));
		}
	}

	// ---- fear ----------------------------------------------------------------------------------------------------------

	/** {@code f} is afraid after strike {@code p}. */
	private static void fearful(ServerLevel level, Faction f, Pending p, long now) {
		List<Long> hit = new ArrayList<>();
		for (double[] b : p.blasts) {
			if (hit.size() >= 64) {
				break;
			}
			hit.add(BlockPos.containing(b[0], b[1], b[2]).asLong());
		}
		Map<String, Fear> all = new HashMap<>(level.getAttachedOrElse(FEARS, Map.of()));
		all.put(Integer.toString(f.id()), new Fear(now + FEAR_DAYS * 24000L, Math.max(1, BlastMend.left(level, f.id()) + SeatPlans.left(f.id())), hit));
		level.setAttached(FEARS, Map.copyOf(all));
	}

	/**
	 * ({@link Emigrants}) How much more likely a day {@code v} of settlement {@code f} is to pack up and go for fear: none
	 * unless it was struck lately; twice as much if their home was hit; less as the mending gets done.
	 */
	public static float fear(ServerLevel level, @Nullable Faction f, Villager v) {
		if (f == null) {
			return 0.0F;
		}
		Fear fear = level.getAttachedOrElse(FEARS, Map.<String, Fear>of()).get(Integer.toString(f.id()));
		if (fear == null || level.getGameTime() > fear.until()) {
			return 0.0F;
		}
		float left = Math.max(FEAR_LEAST, Math.min(1.0F, (BlastMend.left(level, f.id()) + SeatPlans.left(f.id())) / (float)Math.max(1, fear.holes())));
		float home = 1.0F;
		BlockPos bed = McaCompat.home(v).map(g -> g.pos()).orElse(null);
		if (bed != null) {
			for (long h : fear.hit()) {
				if (BlockPos.of(h).closerThan(bed, HOME_HIT)) {
					home = FEAR_HOME;
					break;
				}
			}
		}
		return FEAR * left * home;
	}

	/** The fears and the feared past their time are forgotten. */
	private static void forget(ServerLevel level, long now) {
		Map<String, Fear> fears = level.getAttachedOrElse(FEARS, Map.of());
		if (fears.values().stream().anyMatch(x -> now > x.until())) {
			Map<String, Fear> left = new HashMap<>(fears);
			left.values().removeIf(x -> now > x.until());
			level.setAttached(FEARS, Map.copyOf(left));
		}
		Map<String, Long> feared = level.getAttachedOrElse(FEARED, Map.of());
		if (feared.values().stream().anyMatch(t -> now > t)) {
			Map<String, Long> left = new HashMap<>(feared);
			left.values().removeIf(t -> now > t);
			level.setAttached(FEARED, Map.copyOf(left));
		}
	}

	/** The timid of a struck town run from the one who struck it, when they see them. */
	private static void feared(ServerLevel level, long now) {
		Map<String, Long> feared = level.getAttachedOrElse(FEARED, Map.of());
		if (feared.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(FEARED_NEAR),
				x -> x.isAlive() && Temperaments.is(x, Temperaments.Temperament.TIMID) && x.hasLineOfSight(player))) {
				Long ran = RAN.get(v.getUUID());
				if (ran != null && now - ran < FEARED_AGAIN) {
					continue;
				}
				Faction f = Factions.around(server, level, v.blockPosition(), Upkeep.NOTE_RADIUS);
				Long until = f == null ? null : feared.get(key(player.getUUID(), f.id()));
				if (until == null || now > until) {
					continue;
				}
				RAN.put(v.getUUID(), now);
				Frights.scare(level, v, player.position());
			}
		}
	}

	/** (Oddities) The name the talk gives a meteor's caster, if anyone watching tied it to them; null if nobody did. */
	public static @Nullable Component tiedName(MinecraftServer server, @Nullable UUID caster, long now) {
		if (caster == null) {
			return null;
		}
		Map<UUID, Long> ties = TIES.get(caster);
		if (ties == null || ties.values().stream().noneMatch(t -> now - t <= TIE_TICKS)) {
			return null;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(caster);
		return player != null ? CharacterNames.nameOf(player) : null;
	}
}
