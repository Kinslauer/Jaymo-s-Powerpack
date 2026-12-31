package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17, with Sword Hero's jail): "everyone is held before their punishment, in a real cell, and can be broken
 * out. giving the player opportunity for more quests and interactions". The break-outs, his picks b1, b2, b5, b7 and b8
 * (the cell talk is {@link CellTalk}, the quests {@link JailQuests}):
 * <ul>
 * <li><b>Ways out</b> (b1): pick the cell door ({@link StoryHard}), pay the fine at it, bribe the jailer to open it
 * ({@link Hails.Act#BRIBE_OUT}: he looks the other way and is slow to find the cell empty), lift his key through the
 * bars when he's close ({@link Hails.Act#LIFT_KEYS}), dig through the wall ({@link #dig}: slow, every few blows have to
 * be struck again, and he hears it if he's near or walking the cells: he comes, puts the wall back and it's one more
 * charge), or a friend from outside.</li>
 * <li><b>Found out</b> (b8): nobody knows you're gone till the jailer's rounds or the next meal finds the cell empty
 * ({@link #looked}; a guard or the jailer who sees you go knows at once). Then he shouts, the bell rings, guards go out
 * searching the town and its roads, and: (b2) out before your hearing, you're banished from the realm and its fiefs for
 * good, hunted on sight there; out while serving your days, you're an outlaw there for a while, as before.</li>
 * <li><b>Freeing others</b> (b5): turn the jailer's key (lifted, or a copy) in a cell door, or pick it from outside, and
 * whoever is behind it walks out: a crook follows you until they're out of the realm's land, then goes their way, owing
 * you; seen doing it, you're charged with aiding an escape.</li>
 * <li><b>The law's ways</b> (b7): pay a prisoner's fine at the guard room ({@link Hails.Act#PAY_FINE_FOR}, to the
 * jailer), speak for them before their hearing ({@link Hails.Act#SPEAK_FOR}: your standing with the realm lightens it),
 * or beg the ruler's pardon for them ({@link Hails.Act#BEG_PARDON_FOR}), or for your own banishment.</li>
 * </ul>
 */
final class Breakouts {
	/** A guard or the jailer this near who can see you go knows at once (blocks). */
	static final double SEEN_RANGE = 16.0;
	/** An empty cell is found by this long after at the latest (ticks), jailer about or not. */
	static final long FOUND_LATEST = Gaols.ROUNDS_EVERY + 20L * 30;
	/** A jailer paid to open the door is this slow to find the cell empty (half a day). */
	static final long BRIBED_DELAY = 12000L;
	/** Blows at a wall block before it gives (each one heard), and how near the jailer hears them (blocks). */
	static final int CHIPS = 3;
	static final double HEAR_DIG = 12.0;
	/** A freed crook follows whoever let them out for at most this long, this close; this far off they've lost you. */
	static final long FOLLOW_TICKS = 20L * 60 * 4;
	static final double FOLLOW_CLOSE = 3.0, FOLLOW_RANGE = 48.0, FLEE_STEP = 16.0;
	/** A crook out of the cells is hunted in its realm this long once they're found gone (ticks). */
	static final long HUNT_TICKS = 3L * 24000L;
	/** Guards sent searching the town and roads when the cell's found empty, for how long, how far out (blocks). */
	static final int SEARCHERS = 4;
	static final long SEARCH_TICKS = 20L * 120;
	static final double SEARCH_OUT = 48.0;
	/** How far along a road out of town a searcher goes (blocks from the seat). */
	static final double SEARCH_ROAD = 96.0;
	/** Lifting the jailer's key through the bars: how near he must be (blocks); the chance he feels it, more if he faces you; tries this far apart (ticks). */
	static final double LIFT_REACH = 2.8;
	static final float LIFT_FELT = 0.1F, LIFT_FACING = 0.35F;
	static final long LIFT_GAP = 20L * 60;
	/** Bribing the jailer to open the door: held for a hearing (coins' worth), or this many times the fine. */
	static final int BRIBE_OUT_HELD = 12, BRIBE_OUT_TIMES = 2;
	/** A crook's fine paid at the guard room: this, and this much more for each point of notoriety (coins' worth). */
	static final int CROOK_FINE = 3, CROOK_FINE_PER = 2;
	/** Speaking for a prisoner: a point off their record for each this much standing, up to this many. */
	static final int SPEAK_PER = 150, SPEAK_MOST = 3;
	/** Begging a ruler's pardon: the chance, more with standing and a merciful temper; standing lost on a refusal. */
	static final float BEG_BASE = 0.2F, BEG_PER_REP = 0.0005F, BEG_LEAN = 0.005F;
	static final int BEG_REFUSED = 5;
	static final double SPEECH = 20.0;
	static final int LINES = 3;

	/**
	 * Someone out of the cells whose cell hasn't been found empty yet (or, a crook, who's hunted till {@code since} plus
	 * {@link #HUNT_TICKS}): whose cells, which cell, held before their hearing, when, not found before {@code notBefore}, a
	 * crook or a player, their name, and found yet.
	 */
	record Slip(int realm, BlockPos cell, boolean held, long since, long notBefore, boolean npc, String name, boolean found) {
		static final Codec<Slip> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Slip::realm),
			BlockPos.CODEC.fieldOf("cell").forGetter(Slip::cell),
			Codec.BOOL.fieldOf("held").forGetter(Slip::held),
			Codec.LONG.fieldOf("since").forGetter(Slip::since),
			Codec.LONG.fieldOf("not_before").forGetter(Slip::notBefore),
			Codec.BOOL.fieldOf("npc").forGetter(Slip::npc),
			Codec.STRING.fieldOf("name").forGetter(Slip::name),
			Codec.BOOL.fieldOf("found").forGetter(Slip::found)
		).apply(i, Slip::new));

		Slip asFound() {
			return new Slip(this.realm, this.cell, this.held, this.since, this.notBefore, this.npc, this.name, true);
		}
	}

	/** On the Overworld: everyone out of the cells, by UUID. Saved. */
	static final AttachmentType<Map<String, Slip>> SLIPS = AttachmentRegistry.create(JaymosKingdoms.id("cell_slips"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Slip.CODEC)));

	/** A crook let out of the cells: whose, by whom, following them until when (game time). */
	record Freed(int realm, Optional<UUID> by, long until) {
		static final Codec<Freed> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Freed::realm),
			UUIDUtil.CODEC.optionalFieldOf("by").forGetter(Freed::by),
			Codec.LONG.fieldOf("until").forGetter(Freed::until)
		).apply(i, Freed::new));
	}

	/** On a crook let out of a cell, while they make for the realm's edge. Saved. */
	static final AttachmentType<Freed> FREED = AttachmentRegistry.create(JaymosKingdoms.id("freed_crook"), builder -> builder.persistent(Freed.CODEC));
	/** On a player held for a hearing: realm → how much someone of standing spoke for them. Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> SPOKEN_FOR = AttachmentRegistry.create(JaymosKingdoms.id("spoken_for"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** On the Overworld: held crook → how much someone spoke for them. Saved. */
	static final AttachmentType<Map<String, Integer>> CROOKS_SPOKEN = AttachmentRegistry.create(JaymosKingdoms.id("crooks_spoken_for"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On a player: realm → the day they last begged its ruler's pardon. Saved. */
	static final AttachmentType<Map<String, Long>> BEGGED = AttachmentRegistry.create(JaymosKingdoms.id("begged_pardon"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Players a jailer was paid to let out → until when he'd sooner not notice (game time). */
	private static final Map<UUID, Long> BRIBED = new HashMap<>();
	/** Player → the day they last tried to buy their way out (one try a day). */
	private static final Map<UUID, Long> BRIBE_TRIED = new HashMap<>();
	/** Player → when they last reached for the jailer's key. */
	private static final Map<UUID, Long> LIFTED = new HashMap<>();
	/** Wall blocks struck at, and how many blows each has taken. */
	private static final Map<BlockPos, Integer> CHIPPED = new HashMap<>();

	/** A wall block dug out of a cell, to be put back. */
	private record Dug(BlockPos pos, BlockState state) {
	}

	/** Player → what they've dug out of their cell's walls. */
	private static final Map<UUID, List<Dug>> DUG = new HashMap<>();
	/** Freed crooks loaded just now. */
	private static final Set<UUID> FOLLOWING = new HashSet<>();

	/** A guard out searching for one who got away. */
	private record Search(Vec3 to, long until) {
	}

	private static final Map<UUID, Search> SEARCHING = new HashMap<>();

	private Breakouts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Breakouts::tick);
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel)
			|| dig(sp, pos, state));
		UseBlockCallback.EVENT.register(Breakouts::pick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> back(handler.player)));
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity.hasAttached(FREED)) {
				FOLLOWING.add(entity.getUUID());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> JailQuests.died(entity, source));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BRIBED.clear();
			BRIBE_TRIED.clear();
			LIFTED.clear();
			CHIPPED.clear();
			DUG.clear();
			FOLLOWING.clear();
			SEARCHING.clear();
		});
	}

	// ---- small things --------------------------------------------------------------------------------------------------

	private static long day(MinecraftServer server) {
		return Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L);
	}

	private static Map<String, Slip> slips(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(SLIPS, Map.of());
	}

	private static void putSlip(MinecraftServer server, UUID id, @Nullable Slip slip) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Slip> all = new HashMap<>(overworld.getAttachedOrElse(SLIPS, Map.of()));
		if (slip == null) {
			all.remove(id.toString());
		} else {
			all.put(id.toString(), slip);
		}
		overworld.setAttached(SLIPS, all);
	}

	private static void say(ServerLevel level, @Nullable Entity who, String key, int color, Object... args) {
		if (who != null) {
			Speech.say(level, who, Component.translatable("breakout.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES), args), color, SPEECH);
		}
	}

	private static void sayTo(ServerLevel level, @Nullable Entity who, ServerPlayer player, String key, int color, Object... args) {
		if (who != null) {
			Speech.sayTo(level, who, player, Component.translatable("breakout.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES), args), color);
		}
	}

	/** The realm {@code who} works for, or null. */
	private static @Nullable Faction realmOf(ServerLevel level, LivingEntity who) {
		return who instanceof Worker w ? Factions.get(level.getServer(), w.factionId()) : null;
	}

	/** Whether {@code who} is a realm's jailer. */
	static boolean jailer(LivingEntity who) {
		return who.entityTags().contains(Gaols.TAG) && who instanceof Worker;
	}

	/** One of {@code f}'s guards (or its jailer) within {@link #SEEN_RANGE} of {@code who} who sees them, or null; a jailer paid to look away doesn't. */
	static @Nullable Mob seenBy(ServerLevel level, Faction f, LivingEntity who) {
		boolean paid = BRIBED.getOrDefault(who.getUUID(), 0L) > level.getGameTime();
		for (Worker w : Workers.near(level, who.getBoundingBox().inflate(SEEN_RANGE), g -> g.isAlive() && g.factionId() == f.id()
			&& (g.role() == Folk.GUARD || g instanceof Folk folk && folk.combatant() && !folk.leader() || g.mob().entityTags().contains(Gaols.TAG)))) {
			Mob m = w.mob();
			if (m == who || Downed.isDowned(m) || m.isSleeping() || paid && m.entityTags().contains(Gaols.TAG)) {
				continue;
			}
			if (m.hasLineOfSight(who)) {
				return m;
			}
		}
		return null;
	}

	/** Whether {@code id} is out of a cell of {@code realm}'s (and not found yet, or hunted). */
	static boolean outOf(MinecraftServer server, UUID id, int realm) {
		Slip s = slips(server).get(id.toString());
		return s != null && s.realm() == realm;
	}

	/** Whether the jailer was paid to look the other way while {@code id} goes (Gaols lets them through the stair door). */
	static boolean lookedAway(MinecraftServer server, UUID id, long now) {
		Slip s = slips(server).get(id.toString());
		return s != null && !s.found() && s.notBefore() > now;
	}

	/** Whether {@code pos} is in cell {@code cell} of {@code g} (a village's pit: by its spot). */
	static boolean inCell(Gaols.Gaol g, int cell, BlockPos pos) {
		return g.pit() ? pos.distSqr(g.at()) <= 4.0 : g.cellOf(pos) == cell;
	}

	/** The held crooks loaded in cell {@code cell} of {@code g}. */
	static List<PathfinderMob> crooksIn(ServerLevel level, Gaols.Gaol g, int cell) {
		List<PathfinderMob> out = new ArrayList<>();
		for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(level.getServer()).entrySet()) {
			if (e.getValue().realm() != g.realm() || !inCell(g, cell, e.getValue().cell())) {
				continue;
			}
			try {
				if (level.getEntity(UUID.fromString(e.getKey())) instanceof PathfinderMob crook && crook.isAlive() && !Arrests.held(crook)) {
					out.add(crook);
				}
			} catch (IllegalArgumentException ignored) {
				// (a bad key: Hearings clears it)
			}
		}
		return out;
	}

	// ---- out of the cells (b1, b8) -------------------------------------------------------------------------------------

	/**
	 * (From {@link Busts#serve}, {@link StoryHard}) {@code player} is out of their cell in {@code f}'s cells ({@code how}:
	 * "out", "picked"): what it is to them now, and nobody knows till the cell's found empty, unless a guard saw them go.
	 */
	static void slipped(ServerLevel level, ServerPlayer player, Faction f, Busts.Jail jail, String how) {
		boolean held = Hearings.held(player);
		// (a hearing isn't held for someone who isn't there)
		player.removeAttached(Hearings.HELD);
		// (0.7.419) a road deed: out of the cells before the sentence was done
		Deeds.done(player, "cells.broke");
		PlayerStory.add(player, PlayerStory.Kind.BROKE_OUT, "", f);
		Karma.malice(player, Karma.ESCAPE, "escape");
		// (0.7.418) a life's aim: out of the cells instead of serving
		LifeAims.brokeOut(player, jail.until());
		long now = level.getGameTime();
		Long paid = BRIBED.remove(player.getUUID());
		long notBefore = paid != null && paid > now ? now + BRIBED_DELAY : now;
		Slip slip = new Slip(f.id(), jail.cell(), held, now, notBefore, false, CharacterNames.nameOf(player).getString(), false);
		putSlip(level.getServer(), player.getUUID(), slip);
		Mob seer = seenBy(level, f, player);
		if (seer != null) {
			found(level, player.getUUID(), slip, seer);
		} else {
			player.sendOverlayMessage(Component.translatable(how.equals("picked") ? "message.jaymoskingdoms.breakout.picked" : "message.jaymoskingdoms.breakout.out",
				f.name()).withStyle(ChatFormatting.GRAY));
		}
		// (Andy's pick b4) a cellmate who planned it with them comes too
		Gaols.Gaol g = Gaols.known(level.getServer(), f.id());
		if (g != null) {
			int cell = g.pit() ? 0 : g.cellOf(jail.cell());
			for (PathfinderMob mate : crooksIn(level, g, cell)) {
				if (mate instanceof Villager v && CellTalk.comes(v, player)) {
					free(level, mate, f, player);
				}
			}
		}
	}

	/** (From {@link Gaols}, the rounds or a meal) {@code jailer} walks the cells: an empty one is found, and a wall dug at. */
	static void looked(ServerLevel level, Faction f, Gaols.Gaol g, PathfinderMob jailer) {
		long now = level.getGameTime();
		for (Map.Entry<String, Slip> e : Map.copyOf(slips(level.getServer())).entrySet()) {
			Slip s = e.getValue();
			if (s.realm() == f.id() && !s.found() && now >= s.notBefore()) {
				found(level, UUID.fromString(e.getKey()), s, jailer);
			}
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (jail != null && jail.realm() == f.id() && !DUG.getOrDefault(p.getUUID(), List.of()).isEmpty()) {
				Gaols.call(level, f, g.cellOf(jail.cell()), "dig");
			}
		}
	}

	/** {@code id}'s cell is found empty (by {@code by}, or by nobody in particular): the alarm, and what it means for them. */
	private static void found(ServerLevel level, UUID id, Slip slip, @Nullable Mob by) {
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, slip.realm());
		if (f == null) {
			putSlip(server, id, null);
			return;
		}
		if (!slip.found()) {
			PathfinderMob jailer = Gaols.jailerOf(level, f);
			say(level, by != null ? by : jailer, "found", Speech.RED, slip.name());
			BlockPos bell = WarAlert.findBell(level, f.seat());
			BlockPos at = bell != null ? bell : f.seat();
			level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 0.9F);
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			Entity gone = p != null ? p : level.getEntity(id);
			if (gone instanceof LivingEntity foe && foe.level() == level) {
				AlarmBells.alarm(level, f, foe);
			}
			search(level, f);
			Post.news(server, Component.translatable("news.jaymoskingdoms.underworld.escaped", Component.literal(slip.name()), f.name()));
			// (the hole they dug is put back)
			restore(level, id);
		}
		if (slip.npc()) {
			// (hunted for a while: a guard who sees them takes them, Breakouts#hunt)
			putSlip(server, id, slip.asFound());
			return;
		}
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p == null) {
			// (told when they're back)
			putSlip(server, id, slip.asFound());
			return;
		}
		putSlip(server, id, null);
		punish(level, p, f, slip);
	}

	/** What a player's escape from {@code f} costs them, once it's found. */
	private static void punish(ServerLevel level, ServerPlayer player, Faction f, Slip slip) {
		if (slip.held()) {
			// (Andy's pick b2) out before the hearing: banished for good, from the realm and its fiefs, hunted on sight there
			Banishments.banish(level, player, f, null, "escape", 0L, "message.jaymoskingdoms.breakout.banished");
			for (Faction fief : Factions.all(level.getServer())) {
				if (fief.overlord() == f.id() && !fief.fallen()) {
					Banishments.banish(level, player, fief, null, "escape", 0L, "message.jaymoskingdoms.breakout.banished_fief");
				}
			}
			Theft.arrest(player, level, f, Theft.HUNT_TICKS * 3);
		} else {
			// (out while serving their days: an outlaw there for a while, as before)
			Theft.arrest(player, level, f, Theft.OUTLAW_TICKS);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.bust.escaped", f.name()).withStyle(ChatFormatting.DARK_RED));
		}
		Busts.charge(player, f, "escape");
		Hearings.escaped(player, f);
	}

	/** Back in the game: an escape found while they were away is told now. */
	private static void back(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Slip slip = slips(server).get(player.getStringUUID());
		Faction f = slip == null ? null : Factions.get(server, slip.realm());
		if (slip != null && slip.found() && f != null) {
			putSlip(server, player.getUUID(), null);
			punish(Factions.level(server), player, f, slip);
		}
	}

	/** Guards go out looking: the town's streets and the roads out, for a while. */
	private static void search(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Vec3 seat = Vec3.atBottomCenterOf(f.seat());
		List<Worker> guards = Underworld.guards(level, f, new net.minecraft.world.phys.AABB(f.seat()).inflate(SEARCH_OUT * 2));
		// the roads out of town: a point on each, a way out from the seat, for every other searcher
		List<Vec3> roads = new ArrayList<>();
		for (Roads.Road road : Roads.network(level.getServer()).roads()) {
			if ((road.a() != f.id() && road.b() != f.id()) || road.points().isEmpty()) {
				continue;
			}
			Vec3 best = null;
			double bestOff = Double.MAX_VALUE;
			for (long packed : road.points()) {
				Vec3 at = Vec3.atBottomCenterOf(BlockPos.of(packed));
				double off = Math.abs(at.distanceTo(seat) - SEARCH_ROAD);
				if (off < bestOff) {
					bestOff = off;
					best = at;
				}
			}
			if (best != null) {
				roads.add(best);
			}
		}
		int sent = 0;
		for (Worker w : guards) {
			Mob m = w.mob();
			if (sent >= SEARCHERS || m.entityTags().contains(Gaols.TAG) || m.getTarget() != null || Downed.isDowned(m) || Arrests.busy(m)
				|| Hearings.busy(m)) {
				continue;
			}
			Vec3 to;
			if (sent % 2 == 1 && !roads.isEmpty()) {
				to = roads.get((sent / 2) % roads.size());
			} else {
				double a = level.getRandom().nextDouble() * Math.PI * 2.0;
				double r = SEARCH_OUT * (0.5 + level.getRandom().nextDouble() * 0.5);
				to = seat.add(Math.cos(a) * r, 0.0, Math.sin(a) * r);
			}
			SEARCHING.put(m.getUUID(), new Search(to, now + SEARCH_TICKS));
			sent++;
		}
	}

	// ---- the tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 10 == 0 && !FOLLOWING.isEmpty()) {
			follow(level, now);
		}
		if (now % 40 == 0 && !SEARCHING.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Search>> it = SEARCHING.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Search> e = it.next();
				if (!(level.getEntity(e.getKey()) instanceof PathfinderMob m) || now > e.getValue().until() || m.getTarget() != null) {
					it.remove();
					continue;
				}
				Vec3 to = e.getValue().to();
				int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int)Math.floor(to.x), (int)Math.floor(to.z));
				m.getNavigation().moveTo(to.x, y, to.z, 0.9);
			}
		}
		if (now % 20 != 0) {
			return;
		}
		for (Map.Entry<String, Slip> e : Map.copyOf(slips(server)).entrySet()) {
			Slip s = e.getValue();
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (!s.found()) {
				if (now - s.since() > FOUND_LATEST && now >= s.notBefore()) {
					// (nobody walked the cells: the guard who brings the bread down finds it)
					found(level, id, s, null);
				}
			} else if (s.npc()) {
				hunt(level, id, s, now);
			}
		}
	}

	/** A crook found gone is hunted in the realm's land: a guard who sees them takes them back; after a while, it's let go. */
	private static void hunt(ServerLevel level, UUID id, Slip s, long now) {
		Faction f = Factions.get(level.getServer(), s.realm());
		if (f == null || now - s.since() > HUNT_TICKS) {
			putSlip(level.getServer(), id, null);
			return;
		}
		if (!(level.getEntity(id) instanceof Villager v) || !v.isAlive()) {
			return;
		}
		Faction here = Theft.lawAt(level, v.blockPosition());
		if (here == null || here.id() != f.id() || Arrests.held(v) || seenBy(level, f, v) == null) {
			return;
		}
		if (Arrests.arrest(level, v, f, "escape")) {
			v.removeAttached(FREED);
			FOLLOWING.remove(id);
			putSlip(level.getServer(), id, null);
		}
	}

	// ---- crooks let out (b5, b8) ---------------------------------------------------------------------------------------

	/**
	 * (From {@link Gaols#useKey}, a picked door) {@code by} opened cell {@code cell} of {@code g}: whoever is behind it can
	 * walk out. Crooks do; seen letting anyone out, it's aiding an escape.
	 */
	static void opened(ServerPlayer by, Gaols.Gaol g, int cell) {
		ServerLevel level = Factions.level(by.level().getServer());
		Faction f = Factions.get(level.getServer(), g.realm());
		if (f == null) {
			return;
		}
		Busts.Jail own = by.getAttached(Busts.JAILED);
		boolean someone = false;
		for (PathfinderMob crook : crooksIn(level, g, cell)) {
			free(level, crook, f, by);
			someone = true;
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (p != by && jail != null && jail.realm() == f.id() && inCell(g, cell, jail.cell())) {
				someone = true;
				p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.breakout.door_open", by.getDisplayName()).withStyle(ChatFormatting.GOLD));
			}
		}
		boolean ownCell = own != null && own.realm() == f.id() && inCell(g, cell, own.cell());
		if (!someone || ownCell) {
			return;
		}
		Mob seer = seenBy(level, f, by);
		if (seer != null) {
			aided(level, by, f, seer);
		}
	}

	/** {@code by} was seen letting a prisoner out: charged with aiding an escape, and hunted for it. */
	private static void aided(ServerLevel level, ServerPlayer by, Faction f, Mob seer) {
		say(level, seer, "aiding", Speech.RED);
		Hearings.note(by, f, "aiding", Hearings.HEAVY, List.of(seer), false);
		Theft.arrest(by, level, f, Theft.HUNT_TICKS * 3);
		Busts.charge(by, f, "aiding");
	}

	/** {@code crook} walks out of the cells, let out by {@code by} (or a cellmate's run): they follow you to the realm's edge, then go. */
	static void free(ServerLevel level, PathfinderMob crook, Faction f, @Nullable ServerPlayer by) {
		Hearings.Crook c = Hearings.crook(level.getServer(), crook.getUUID());
		if (c == null) {
			return;
		}
		long now = level.getGameTime();
		JailQuests.freed(level, crook, by);
		Hearings.letGo(level.getServer(), crook.getUUID());
		forgetSpoken(level.getServer(), crook.getUUID());
		crook.setAttached(FREED, new Freed(f.id(), Optional.ofNullable(by).map(Player::getUUID), now + FOLLOW_TICKS));
		FOLLOWING.add(crook.getUUID());
		if (by != null) {
			// (Andy's pick b8) and they owe you
			Uprisings.owe(crook, by);
			Recollections.remember(crook, by, Recollections.Kind.FREED, Component.literal(f.name()));
			sayTo(level, crook, by, "freed", Speech.GOLD);
		}
		Slip slip = new Slip(f.id(), c.cell(), c.until() <= 0L, now, now, true, crook.getName().getString(), false);
		putSlip(level.getServer(), crook.getUUID(), slip);
		Mob seer = seenBy(level, f, crook);
		if (seer != null) {
			found(level, crook.getUUID(), slip, seer);
		}
	}

	/** {@code crook} let out by the law (a fine paid, a pardon begged, their name cleared): up the stair, owing whoever did it. */
	static void release(ServerLevel level, PathfinderMob crook, Faction f, @Nullable ServerPlayer by) {
		release(level, crook, f, by, false);
	}

	/** As above; {@code onFoot}: they're left standing in their cell, for the caller to walk up the stair ({@link GaolStair#go}). */
	static void release(ServerLevel level, PathfinderMob crook, Faction f, @Nullable ServerPlayer by, boolean onFoot) {
		Hearings.Crook held = Hearings.crook(level.getServer(), crook.getUUID());
		JailQuests.freed(level, crook, by);
		forgetSpoken(level.getServer(), crook.getUUID());
		if (onFoot) {
			Hearings.letGo(level.getServer(), crook.getUUID());
		} else {
			Hearings.upTheStair(level, crook, f);
		}
		if (held != null && FieldRansoms.CRIME.equals(held.crime())) {
			// (Andy's a3) a knight let go: home to their own realm
			FieldRansoms.homeward(level, crook);
		}
		if (by != null) {
			Uprisings.owe(crook, by);
			Recollections.remember(crook, by, Recollections.Kind.FREED, Component.literal(f.name()));
			sayTo(level, crook, by, "released", Speech.GOLD);
		}
	}

	/** Freed crooks: after whoever let them out (or away from the seat if they've lost them) till they're out of the realm's land. */
	private static void follow(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		for (Iterator<UUID> it = FOLLOWING.iterator(); it.hasNext();) {
			UUID id = it.next();
			Entity e = level.getEntity(id);
			if (e == null) {
				it.remove();
				continue;
			}
			Freed fr = e.getAttached(FREED);
			if (!(e instanceof PathfinderMob crook) || fr == null || !crook.isAlive()) {
				it.remove();
				continue;
			}
			Faction f = Factions.get(server, fr.realm());
			Faction here = Theft.lawAt(level, crook.blockPosition());
			ServerPlayer by = fr.by().map(server.getPlayerList()::getPlayer).orElse(null);
			if (f == null || now > fr.until() || here == null || here.id() != f.id()) {
				// out of its land (or long enough): their own way now
				crook.removeAttached(FREED);
				it.remove();
				if (by != null && by.level() == level && by.distanceTo(crook) < FOLLOW_RANGE) {
					sayTo(level, crook, by, "safe", Speech.GOLD);
				}
				continue;
			}
			if (Downed.isDowned(crook) || Arrests.held(crook) || crook.getTarget() != null) {
				continue;
			}
			Vec3 to;
			if (by != null && by.level() == level && by.distanceTo(crook) < FOLLOW_RANGE) {
				if (by.distanceTo(crook) <= FOLLOW_CLOSE) {
					continue;
				}
				to = by.position();
			} else {
				// (lost you: away from the seat, and out)
				Vec3 away = crook.position().subtract(Vec3.atBottomCenterOf(f.seat())).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() < 1.0E-4) {
					away = new Vec3(1.0, 0.0, 0.0);
				}
				to = crook.position().add(away.normalize().scale(FLEE_STEP));
			}
			if (crook instanceof Villager v) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(to), 0.7F, 2);
			} else {
				crook.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
			}
		}
	}

	// ---- a door picked from outside (b5) -------------------------------------------------------------------------------

	/** Someone outside the cells with a lockpick at a cell door (or a village pit's): picked, it opens and stays open. */
	private static InteractionResult pick(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
		if (world.isClientSide() || !(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND || Busts.jailed(sp)
			|| !Lockpicking.isPick(sp.getMainHandItem()) || !(world instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		if (!level.getBlockState(pos).is(Blocks.IRON_DOOR)) {
			return InteractionResult.PASS;
		}
		Gaols.Gaol stair = Gaols.stairAt(level, pos);
		if (stair != null) {
			// (Andy's pick j2) the door at the foot of the stair picks like a cell's, and stays open
			if (!KneelFirst.ready(sp, "lock")) {
				return InteractionResult.FAIL;
			}
			BlockPos low = stair.stairDoor();
			Lockpicking.startGame(sp, low, Lockpicking.Kind.PIN, StoryHard.CELL_LEVEL, low.asLong() ^ 0x5717D00L, () -> Gaols.unbar(level, stair));
			return InteractionResult.SUCCESS;
		}
		Gaols.At at = Gaols.doorAt(level, pos);
		Gaols.Gaol g = at != null ? at.gaol() : null;
		int cell = at != null ? at.cell() : 0;
		if (g == null) {
			for (Faction f : Factions.all(level.getServer())) {
				Gaols.Gaol pit = Gaols.known(level.getServer(), f.id());
				BlockPos door = pit != null && pit.pit() ? Speakeasy.doorAt(pit.at()) : null;
				if (door != null && (door.equals(pos) || door.above().equals(pos))) {
					g = pit;
					break;
				}
			}
		}
		if (g == null) {
			return InteractionResult.PASS;
		}
		if (!KneelFirst.ready(sp, "lock")) {
			return InteractionResult.FAIL;
		}
		Gaols.Gaol gaol = g;
		BlockPos door = g.pit() ? Speakeasy.doorAt(g.at()) : g.door(cell);
		UUID id = sp.getUUID();
		Lockpicking.startGame(sp, door, Lockpicking.Kind.PIN, StoryHard.CELL_LEVEL, door.asLong() ^ 0x51ED27L, () -> {
			ServerPlayer again = level.getServer().getPlayerList().getPlayer(id);
			if (again != null) {
				Gaols.openCell(level, gaol, cell);
				opened(again, gaol, cell);
			}
		});
		return InteractionResult.SUCCESS;
	}

	// ---- digging out (b1) ----------------------------------------------------------------------------------------------

	/**
	 * A prisoner strikes at their cell's wall (not the bars or the door): it takes {@link #CHIPS} blows before a block
	 * gives, each one loud; the jailer near enough, or walking the cells, hears it and comes. True lets the block break.
	 */
	private static boolean dig(ServerPlayer player, BlockPos pos, BlockState state) {
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		if (jail == null || Hearings.outOfCell(player)) {
			return true;
		}
		ServerLevel level = Factions.level(player.level().getServer());
		Gaols.Gaol g = Gaols.known(level.getServer(), jail.realm());
		Faction f = Factions.get(level.getServer(), jail.realm());
		if (g == null || f == null || player.level() != level || !g.box().inflate(1.0).contains(Vec3.atCenterOf(pos))) {
			return true;
		}
		if (state.is(Blocks.IRON_BARS) || state.is(Blocks.IRON_DOOR)) {
			// (iron doesn't give to bare hands)
			return false;
		}
		int blows = CHIPPED.merge(pos.immutable(), 1, Integer::sum);
		level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 2.0F, 0.6F);
		PathfinderMob jailer = Gaols.jailerOf(level, f);
		if (jailer != null && (jailer.distanceTo(player) <= HEAR_DIG || Gaols.walking(level, f) && jailer.distanceTo(player) <= HEAR_DIG * 2.0)) {
			Gaols.call(level, f, g.pit() ? 0 : g.cellOf(jail.cell()), "dig");
		}
		if (blows < CHIPS) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.breakout.chip").withStyle(ChatFormatting.GRAY));
			return false;
		}
		CHIPPED.remove(pos);
		DUG.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(new Dug(pos.immutable(), state));
		return true;
	}

	/** What {@code id} dug out is put back. */
	private static void restore(ServerLevel level, UUID id) {
		List<Dug> dug = DUG.remove(id);
		if (dug == null) {
			return;
		}
		for (Dug d : dug) {
			if (level.getBlockState(d.pos()).canBeReplaced() || level.getBlockState(d.pos()).isAir()) {
				level.setBlockAndUpdate(d.pos(), d.state());
			}
		}
	}

	/** (From {@link Gaols}) The jailer came to cell {@code cell}, called there for {@code why}. */
	static void came(ServerLevel level, Faction f, Gaols.Gaol g, PathfinderMob jailer, int cell, String why) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (jail == null || jail.realm() != f.id() || !inCell(g, cell, jail.cell())) {
				continue;
			}
			jailer.getLookControl().setLookAt(p, 30.0F, 30.0F);
			if (why.equals("dig") && !DUG.getOrDefault(p.getUUID(), List.of()).isEmpty()) {
				// caught at it: the wall's put back, and it's one more thing against them
				restore(level, p.getUUID());
				say(level, jailer, "dig_caught", Speech.RED);
				if (Hearings.held(p)) {
					Hearings.note(p, f, "vandal", Hearings.MEDIUM, List.of(jailer), true);
				} else {
					Busts.longer(p, 24000L);
					p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.breakout.longer", f.name()).withStyle(ChatFormatting.RED));
				}
			} else if (why.equals("inform")) {
				// told on: their cell's gone through for picks and keys
				int took = 0;
				for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
					ItemStack s = p.getInventory().getItem(i);
					if (Lockpicking.isPick(s) || Gaols.isKey(s, g)) {
						took += s.getCount();
						p.getInventory().setItem(i, ItemStack.EMPTY);
					}
				}
				say(level, jailer, took > 0 ? "searched_found" : "searched", took > 0 ? Speech.RED : Speech.WHITE);
			}
		}
		if (why.equals("stir")) {
			for (PathfinderMob crook : crooksIn(level, g, cell)) {
				jailer.getLookControl().setLookAt(crook, 30.0F, 30.0F);
			}
			say(level, jailer, "scold", Speech.WHITE);
		}
	}

	// ---- the hail wheel (b1, b5, b7) -----------------------------------------------------------------------------------

	/** The acts past the 64th {@code player} has for {@code who} here. */
	static long offered(ServerPlayer player, LivingEntity who) {
		if (!(player.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return 0L;
		}
		long out = JailQuests.offered(player, who);
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		boolean in = jail != null && !Hearings.outOfCell(player);
		if (who instanceof Player other) {
			if (!in && Hearings.awaiting(other)) {
				out |= Hails.Act.SPEAK_FOR.hiBit();
			}
			return out;
		}
		if (jailer(who)) {
			Faction f = realmOf(level, who);
			if (in && f != null && f.id() == jail.realm() && BRIBE_TRIED.getOrDefault(player.getUUID(), -1L) != day(level.getServer())) {
				out |= Hails.Act.BRIBE_OUT.hiBit();
			}
			if (who.distanceTo(player) <= LIFT_REACH && who instanceof Mob m && carriesKey(level, m)) {
				out |= Hails.Act.LIFT_KEYS.hiBit();
			}
			if (!in && f != null && !prisoners(level, f, player).isEmpty()) {
				out |= Hails.Act.PAY_FINE_FOR.hiBit();
			}
			return out;
		}
		if (Hearings.heldCrook(who)) {
			Hearings.Crook c = Hearings.crook(level.getServer(), who.getUUID());
			if (!in && c != null && c.until() <= 0L) {
				out |= Hails.Act.SPEAK_FOR.hiBit();
			}
			return out;
		}
		if (!in && who instanceof PathfinderMob ruler) {
			Faction f = realmOf(level, who);
			if (f != null && Rulers.of(level, f) == ruler && canBeg(player, f, level) && (!prisoners(level, f, player).isEmpty()
				|| Banishments.banished(player, f.id()))) {
				out |= Hails.Act.BEG_PARDON_FOR.hiBit();
			}
		}
		return out;
	}

	private static boolean canBeg(ServerPlayer player, Faction f, ServerLevel level) {
		return player.getAttachedOrElse(BEGGED, Map.<String, Long>of()).getOrDefault(Integer.toString(f.id()), -1L) != day(level.getServer());
	}

	/** (From {@link Hails}) {@code player}'s act for {@code mob}, one of these. */
	static void hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		switch (act) {
			case BRIBE_OUT -> bribeOut(level, player, mob);
			case LIFT_KEYS -> lift(level, player, mob);
			case PAY_FINE_FOR -> payFor(level, player, mob);
			case SPEAK_FOR -> speakFor(level, player, mob);
			case BEG_PARDON_FOR -> beg(level, player, mob);
			default -> {
			}
		}
	}

	/** Whether {@code jailer}'s pockets hold his realm's cell key. */
	private static boolean carriesKey(ServerLevel level, Mob jailer) {
		Faction f = realmOf(level, jailer);
		Gaols.Gaol g = f == null ? null : Gaols.known(level.getServer(), f.id());
		if (g == null || !NpcPockets.has(jailer)) {
			return false;
		}
		for (ItemStack s : NpcPockets.pockets(level, jailer)) {
			if (Gaols.isKey(s, g)) {
				return true;
			}
		}
		return false;
	}

	/** Bribe the jailer to open the door: he takes it (and is slow to find the cell empty), or an honest one won't. */
	private static void bribeOut(ServerLevel level, ServerPlayer player, Mob jailer) {
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		Faction f = jail == null ? null : Factions.get(level.getServer(), jail.realm());
		if (f == null || Hearings.outOfCell(player)) {
			return;
		}
		BRIBE_TRIED.put(player.getUUID(), day(level.getServer()));
		jailer.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (Hearings.unbribable(level.getServer(), f) || Liars.honest(jailer)) {
			// (a noble's court, or an honest man: refused, and it's one more thing against them)
			say(level, jailer, "bribe_out.refused", Speech.RED);
			if (Hearings.held(player)) {
				Hearings.note(player, f, "bribery", Hearings.MEDIUM, List.of(jailer), false);
			} else {
				Busts.longer(player, 24000L);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.breakout.longer", f.name()).withStyle(ChatFormatting.RED));
			}
			return;
		}
		long price = Hearings.held(player) ? Money.worth(BRIBE_OUT_HELD)
			: Money.worth((long)StoryHard.fine(jail.until() - level.getGameTime()) * BRIBE_OUT_TIMES);
		if (!Hearings.pay(level, player, f, price)) {
			sayTo(level, jailer, player, "bribe_out.short", Speech.WHITE, Money.text(f, price));
			return;
		}
		// he looks the other way: the door's opened, and he'll be slow to notice
		sayTo(level, jailer, player, "bribe_out.taken", Speech.YELLOW);
		BRIBED.put(player.getUUID(), level.getGameTime() + BRIBED_DELAY);
		Gaols.open(level, jail.cell());
		Recollections.remember(jailer, player, Recollections.Kind.BRIBED, Component.literal(f.name()));
	}

	/** Reach through the bars for the jailer's key: got, or felt (one more thing against you, or a pickpocketing seen). */
	private static void lift(ServerLevel level, ServerPlayer player, Mob jailer) {
		long now = level.getGameTime();
		Long last = LIFTED.get(player.getUUID());
		Faction f = realmOf(level, jailer);
		Gaols.Gaol g = f == null ? null : Gaols.known(level.getServer(), f.id());
		if (f == null || g == null || last != null && now - last < LIFT_GAP || jailer.distanceTo(player) > LIFT_REACH) {
			return;
		}
		LIFTED.put(player.getUUID(), now);
		Vec3 facing = Vec3.directionFromRotation(0.0F, jailer.yBodyRot);
		Vec3 to = player.position().subtract(jailer.position()).multiply(1.0, 0.0, 1.0);
		boolean watching = to.lengthSqr() > 1.0E-6 && facing.dot(to.normalize()) > 0.3;
		float felt = LIFT_FELT + Pickpocket.feelChance(player, jailer, now) + (watching ? LIFT_FACING : 0.0F);
		if (level.getRandom().nextFloat() < felt) {
			say(level, jailer, "lift.caught", Speech.RED);
			jailer.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Busts.Jail jail = player.getAttached(Busts.JAILED);
			if (jail != null && Hearings.held(player)) {
				Hearings.note(player, f, "pickpocket", Hearings.MEDIUM, List.of(jailer), false);
			} else if (jail != null) {
				Busts.longer(player, 24000L);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.breakout.longer", f.name()).withStyle(ChatFormatting.RED));
			} else {
				Theft.commit(player, level, f, Theft.Crime.PICKPOCKET, null, true, List.of(jailer));
			}
			return;
		}
		List<ItemStack> pockets = NpcPockets.pockets(level, jailer);
		for (int i = 0; i < pockets.size(); i++) {
			if (Gaols.isKey(pockets.get(i), g)) {
				ItemStack key = pockets.get(i).copy();
				NpcPockets.set(jailer, i, ItemStack.EMPTY);
				if (!player.getInventory().add(key)) {
					player.spawnAtLocation(level, key);
				}
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.3F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.breakout.lifted").withStyle(ChatFormatting.GOLD));
				return;
			}
		}
	}

	/** Someone held in {@code f}'s cells whose way out can be paid or begged (a crook loaded, or a player), not {@code self}. */
	record Prisoner(@Nullable PathfinderMob crook, @Nullable ServerPlayer player, Component name, long fine) {
	}

	/** Who is held in {@code f}'s cells, and their fines (a player held for a hearing has none yet: 0). */
	static List<Prisoner> prisoners(ServerLevel level, Faction f, ServerPlayer self) {
		List<Prisoner> out = new ArrayList<>();
		long now = level.getGameTime();
		for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(level.getServer()).entrySet()) {
			Hearings.Crook c = e.getValue();
			if (c.realm() != f.id()) {
				continue;
			}
			try {
				if (level.getEntity(UUID.fromString(e.getKey())) instanceof PathfinderMob crook && crook.isAlive() && !Arrests.held(crook)) {
					// ((Andy's field-battle pick a3) a knight held for ransom: the ransom)
					long fine = FieldRansoms.CRIME.equals(c.crime()) ? Money.worth(c.notoriety()) : c.until() > 0L ? Money.worth((long)StoryHard.fine(c.until() - now))
						: Money.worth(CROOK_FINE + (long)CROOK_FINE_PER * c.notoriety());
					out.add(new Prisoner(crook, null, crook.getDisplayName(), fine));
				}
			} catch (IllegalArgumentException ignored) {
				// (Hearings clears a bad key)
			}
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			Busts.Jail jail = p.getAttached(Busts.JAILED);
			if (p != self && jail != null && jail.realm() == f.id()) {
				out.add(new Prisoner(null, p, p.getDisplayName(), Hearings.held(p) ? 0L : Money.worth((long)StoryHard.fine(jail.until() - now))));
			}
		}
		return out;
	}

	/** (b7) Pay a prisoner's fine at the guard room: the jailer lets them out, and they owe you. */
	private static void payFor(ServerLevel level, ServerPlayer player, Mob jailer) {
		Faction f = realmOf(level, jailer);
		if (f == null) {
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (Prisoner p : prisoners(level, f, player)) {
			if (p.fine() <= 0L) {
				continue;
			}
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.pay_for", p.name(), Money.text(f, p.fine())),
				Money.canPay(player, f, p.fine()), sp -> paid(level, sp, jailer, f, p)));
		}
		Component words = Component.translatable("speech.jaymoskingdoms.breakout.pay_for.open." + level.getRandom().nextInt(LINES));
		if (choices.isEmpty()) {
			Speech.tell(level, jailer, player, Component.translatable("speech.jaymoskingdoms.breakout.pay_for.none"), Speech.WHITE);
			return;
		}
		choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.leave"), sp -> {
		}));
		Speech.tell(level, jailer, player, words, Speech.WHITE);
		Menus.ask(player, jailer, words, choices);
	}

	private static void paid(ServerLevel level, ServerPlayer player, Mob jailer, Faction f, Prisoner p) {
		if (!Money.charge(player, f, p.fine())) {
			return;
		}
		Speech.tell(level, jailer, player, Component.translatable("speech.jaymoskingdoms.breakout.pay_for.done." + level.getRandom().nextInt(LINES), p.name()),
			Speech.GOLD);
		level.playSound(null, jailer.getX(), jailer.getY(), jailer.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 0.6F, 1.4F);
		if (p.crook() != null && Hearings.heldCrook(p.crook())) {
			// (Andy's field-battle pick a3) a ransom paid goes to the captors' chest
			FieldRansoms.paid(level, p.crook(), f);
			release(level, p.crook(), f, player);
		} else if (p.player() != null && Busts.jailed(p.player())) {
			Busts.letOut(level, p.player());
			p.player().sendSystemMessage(Component.translatable("message.jaymoskingdoms.breakout.fine_paid", player.getDisplayName(), f.name())
				.withStyle(ChatFormatting.GOLD));
		}
	}

	/** (b7) Speak for one held for a hearing: your standing with their realm lightens what the court gives them. */
	static void speakFor(ServerLevel level, ServerPlayer player, LivingEntity who) {
		Faction f;
		if (who instanceof ServerPlayer other) {
			Hearings.Held held = other.getAttached(Hearings.HELD);
			f = held == null ? null : Factions.get(level.getServer(), held.realm());
		} else {
			Hearings.Crook c = Hearings.crook(level.getServer(), who.getUUID());
			f = c == null ? null : Factions.get(level.getServer(), c.realm());
		}
		if (f == null) {
			return;
		}
		int rep = Reputation.get(player, f.id());
		int weight = rep < Reputation.WELCOME ? 0 : Math.min(SPEAK_MOST, 1 + rep / SPEAK_PER);
		if (who instanceof ServerPlayer other) {
			Map<String, Integer> spoken = new HashMap<>(other.getAttachedOrElse(SPOKEN_FOR, Map.of()));
			spoken.merge(Integer.toString(f.id()), weight, Math::max);
			other.setAttached(SPOKEN_FOR, Map.copyOf(spoken));
			other.sendSystemMessage(Component.translatable(weight > 0 ? "message.jaymoskingdoms.breakout.spoken_for" : "message.jaymoskingdoms.breakout.spoken_for.none",
				player.getDisplayName(), f.name()).withStyle(weight > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY));
		} else {
			ServerLevel overworld = Factions.level(level.getServer());
			Map<String, Integer> spoken = new HashMap<>(overworld.getAttachedOrElse(CROOKS_SPOKEN, Map.of()));
			spoken.merge(who.getStringUUID(), weight, Math::max);
			overworld.setAttached(CROOKS_SPOKEN, spoken);
			sayTo(level, who, player, weight > 0 ? "spoken_for" : "spoken_for.none", weight > 0 ? Speech.GOLD : Speech.YELLOW);
			if (weight > 0) {
				Uprisings.owe(who, player);
			}
		}
	}

	/** (From {@link Hearings#hearCrook}) How much {@code crook}'s record is lightened by those who spoke for them (it's said now, so it's gone). */
	static int spokenFor(MinecraftServer server, UUID crook) {
		Integer w = Factions.level(server).getAttachedOrElse(CROOKS_SPOKEN, Map.<String, Integer>of()).get(crook.toString());
		forgetSpoken(server, crook);
		return w == null ? 0 : w;
	}

	private static void forgetSpoken(MinecraftServer server, UUID crook) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Integer> all = overworld.getAttachedOrElse(CROOKS_SPOKEN, Map.of());
		if (all.containsKey(crook.toString())) {
			Map<String, Integer> next = new HashMap<>(all);
			next.remove(crook.toString());
			overworld.setAttached(CROOKS_SPOKEN, next);
		}
	}

	/** (From {@link Hearings#verdict}) How much {@code player}'s hearing in {@code f} is lightened by those who spoke for them. */
	static int spokenFor(ServerPlayer player, Faction f) {
		return player.getAttachedOrElse(SPOKEN_FOR, Map.<String, Integer>of()).getOrDefault(Integer.toString(f.id()), 0);
	}

	/** {@code player}'s hearing in {@code f} is over: what was said for them is spent. */
	static void heard(ServerPlayer player, Faction f) {
		Map<String, Integer> spoken = player.getAttached(SPOKEN_FOR);
		if (spoken != null && spoken.containsKey(Integer.toString(f.id()))) {
			Map<String, Integer> next = new HashMap<>(spoken);
			next.remove(Integer.toString(f.id()));
			player.setAttached(SPOKEN_FOR, Map.copyOf(next));
		}
	}

	/** (b7, b2) Beg the ruler's pardon: for one held in the cells, or for your own banishment. */
	private static void beg(ServerLevel level, ServerPlayer player, Mob ruler) {
		Faction f = realmOf(level, ruler);
		if (f == null) {
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (Prisoner p : prisoners(level, f, player)) {
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.beg_for", p.name()), sp -> begged(level, sp, ruler, f, p)));
		}
		if (Banishments.banished(player, f.id())) {
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.beg_self"), sp -> begged(level, sp, ruler, f, null)));
		}
		if (choices.isEmpty()) {
			return;
		}
		choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.leave"), sp -> {
		}));
		Component words = Component.translatable("speech.jaymoskingdoms.breakout.beg.open." + level.getRandom().nextInt(LINES));
		Speech.tell(level, ruler, player, words, Speech.WHITE);
		Menus.ask(player, ruler, words, choices);
	}

	private static void begged(ServerLevel level, ServerPlayer player, Mob ruler, Faction f, @Nullable Prisoner p) {
		if (!canBeg(player, f, level)) {
			return;
		}
		Map<String, Long> begged = new HashMap<>(player.getAttachedOrElse(BEGGED, Map.of()));
		begged.put(Integer.toString(f.id()), day(level.getServer()));
		player.setAttached(BEGGED, Map.copyOf(begged));
		boolean owed = Captives.owed(player, f.id()) > 0;
		boolean noble = NobleTyrants.law(level.getServer(), f) != null;
		Tempers.Temper temper = noble ? Tempers.Temper.NOBLE_TYRANT : Tempers.of(f);
		int lean = Arrests.TEMPER_LEAN[temper == null ? Arrests.TEMPER_LEAN.length - 1 : temper.ordinal()];
		float chance = BEG_BASE + Math.max(0, Reputation.get(player, f.id())) * BEG_PER_REP - lean * BEG_LEAN;
		if (!owed && level.getRandom().nextFloat() >= chance) {
			Speech.tell(level, ruler, player, Component.translatable("speech.jaymoskingdoms.breakout.beg.no." + level.getRandom().nextInt(LINES)), Speech.RED);
			Reputation.change(player, f, -BEG_REFUSED);
			return;
		}
		if (owed) {
			// (one you brought home: they owe you, and this is what it buys)
			Captives.pardon(player, f);
		}
		Component who = p == null ? player.getDisplayName() : p.name();
		Speech.tell(level, ruler, player, Component.translatable("speech.jaymoskingdoms.breakout.beg.yes." + level.getRandom().nextInt(LINES), who), Speech.GOLD);
		if (p == null) {
			Banishments.lift(player, f);
			Theft.clearWanted(player, f.id());
			return;
		}
		if (p.crook() != null && Hearings.heldCrook(p.crook())) {
			release(level, p.crook(), f, player);
		} else if (p.player() != null && Busts.jailed(p.player())) {
			ServerPlayer other = p.player();
			Busts.letOut(level, other);
			Hearings.clearSheet(other, f);
			Theft.clearWanted(other, f.id());
			Busts.drop(other, Integer.toString(f.id()));
			other.sendSystemMessage(Component.translatable("message.jaymoskingdoms.breakout.pardoned", player.getDisplayName(), f.name())
				.withStyle(ChatFormatting.GOLD));
		}
	}

	// ---- a fixer's copy of the jailer's key (b5) --------------------------------------------------------------------

	/** What a copy of a realm's cell key costs at a fixer, in coins. */
	static final int KEY_COPY_PRICE = 20;
	/** Realms a fixer offers key copies for at once. */
	static final int KEY_COPIES_SHOWN = 2;

	/**
	 * (Andy's pick b5, "steal or forge the jailer's keys") the fixer {@code fixer} offers {@code p} a cut copy of the
	 * cell key of each realm (not a village pit, which has no lock) that holds someone right now: a player or a crook.
	 */
	static List<Menus.Choice> keyCopies(ServerLevel level, ServerPlayer p, Villager fixer, @Nullable Faction here) {
		MinecraftServer server = level.getServer();
		Set<Integer> held = new HashSet<>();
		for (Hearings.Crook c : Hearings.crooks(server).values()) {
			held.add(c.realm());
		}
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			Busts.Jail j = other.getAttached(Busts.JAILED);
			if (j != null && other != p) {
				held.add(j.realm());
			}
		}
		List<Menus.Choice> out = new ArrayList<>();
		long milli = Money.worth(KEY_COPY_PRICE);
		for (int id : held) {
			Faction f = Factions.get(server, id);
			Gaols.Gaol g = Gaols.known(server, id);
			if (out.size() >= KEY_COPIES_SHOWN || f == null || f.fallen() || g == null || g.pit() || g.key() == 0L) {
				continue;
			}
			out.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.key_copy", f.name(), Money.text(here, milli)),
				Money.canPay(p, here, milli), sp -> {
					if (!Money.canPay(sp, here, milli) || !Money.charge(sp, here, milli)) {
						return;
					}
					ItemStack key = Gaols.key(g, f);
					if (!sp.getInventory().add(key)) {
						sp.drop(key, false, Prediction.SERVER_ONLY);
					}
					level.playSound(null, fixer.getX(), fixer.getY(), fixer.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 0.8F, 1.3F);
					Speech.tell(level, fixer, sp, Component.translatable("speech.jaymoskingdoms.breakout.key_copy.done." + level.getRandom().nextInt(LINES),
						f.name()), Speech.GOLD);
				}));
		}
		return out;
	}
}
