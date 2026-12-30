package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.mixin.PangaeaChunkMapAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntitiesAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaEntityManagerAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaLevelAccessor;
import com.jaymospowers.power.zfighter.mixin.PangaeaSectionsAccessor;
import com.jaymospowers.power.zfighter.others.WayOut;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import com.jaymospowers.power.zfighter.pangaea.PangaeaDisk;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Going to a past day ({@link PastDays}) and coming home (Andy's picks, 2026-12-29). There are two worlds for it, so two players can be
 * in two different days at once; whoever goes to a day somebody is in already joins them there.
 * <ul>
 * <li>You come out where you were standing, or on the nearest ground there was ({@link PastLand} lays it). A door home stands behind you
 * for as long as the day does.</li>
 * <li>Land nobody had found by then isn't there: there's only the dark past its edge. Fall into it, or die, and you wake where you
 * left from, with what you had.</li>
 * <li>The way in is a gate ({@link #gate}) anybody can follow through, or straight there ({@link #go}, a Chrono's leap). One thing a trip can be
 * brought home ({@link PastLuggage}).</li>
 * <li>What they did there reaches the days after it once everybody is out ({@link PastChanges}).</li>
 * <li>Once nobody is left in it the day is put away, and the next visit starts it afresh in folders of its own on the disk
 * ({@link PangaeaDisk}); the old ones are cleared as the server starts.</li>
 * </ul>
 */
public final class PastVisits {
	public static final List<ResourceKey<Level>> LEVELS = List.of(ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("past")),
		ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("past_too")));
	/**
	 * A time outside the days that are kept, with a place of its own: what it's called on the ring, its world, the number that stands for it in place of a
	 * day, where a gate comes out, and what's set going there as it opens. It's opened, left and laid afresh as a day is, but nothing done there reaches any other.
	 */
	public record Time(String key, ResourceKey<Level> level, int day, Vec3 at, java.util.function.Consumer<ServerLevel> opens) {
	}

	/** Those times: the far ones first, then the old. The long defence is Kingdoms' ({@code longdefence.LongDefence}). */
	static final List<Time> TIMES = List.of(
		new Time("tink", TinkererYears.LEVEL, Integer.MIN_VALUE + 2, new Vec3(0.5, 64.0, -14.5), TinkererYears::open),
		new Time("long", ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymoskingdoms", "long_defence")), Integer.MIN_VALUE + 1, new Vec3(0.5, 64.0, -17.5),
			level -> KingdomsCompat.call("longdefence.LongDefence", "open", new Class<?>[] {ServerLevel.class}, null, level)));
	/** The two worlds the days are in, and then each of the {@link #TIMES}'. */
	private static final List<ResourceKey<Level>> ALL = java.util.stream.Stream.concat(LEVELS.stream(), TIMES.stream().map(Time::level)).toList();
	static final int NONE = Integer.MIN_VALUE;
	// ---- tuning ----
	/** How long ground is waited for, and a day stays open with nobody in it (ticks). */
	private static final int LATEST = 900, STAYS = 100;
	/** How long a gate stands, from when the far side is ready (ticks). */
	private static final int STANDS = 400;
	/** How far under the lowest land counts as fallen (blocks), and how long the door home waits after you come out of it (ticks). */
	private static final int FALLEN = 24, DOOR_WAITS = 60;
	/** How near the door home takes you, and how far it's seen (blocks). */
	private static final double DOOR = 0.7, SEEN = 96.0;
	/** The light of a day gone by. */
	private static final int LIGHT = 0xFFD9A0;
	/** What's left to somebody who dies there. */
	private static final float WAKES_WITH = 6.0F;
	private static final int KEEPS = 40;
	/** In place of a world's number, a gate to the ruined city, which has a world and rules of its own ({@link Future}). */
	private static final int CITY = -1;

	/** On a player in a past day: where they left from. */
	public static final AttachmentType<Future.Return> LEFT = AttachmentRegistry.create(JaymosPowers.id("past_left"), b -> b.persistent(Future.Return.CODEC).copyOnDeath());

	/** One of the two worlds, and the day it is there. */
	private static final class Slot {
		volatile int day = NONE;
		/** Which visit this is, since the server started: its folder's number. */
		volatile int visit;
		int alone;
		boolean closing;
		/** Somebody is, or has been, in it. */
		boolean used;
		final List<ArsenalStanding.End> doors = new ArrayList<>();
	}

	/** Somebody on their way to {@code slot}, by land round {@code at}, since tick {@code began}. */
	private record Going(int slot, Vec3 at, float yaw, int began, int tries) {
	}

	private static final Slot[] SLOTS = java.util.stream.Stream.generate(Slot::new).limit(ALL.size()).toArray(Slot[]::new);
	/** A gate from today into world {@code slot}: this side of it, and the far side once there's ground for it. */
	private static final class Gate {
		final int slot, began;
		final long opened;
		final ArsenalStanding.End near;
		final Vec3 want;
		final float yaw;
		ArsenalStanding.@Nullable End far;
		int shuts;

		Gate(int slot, int began, long opened, ArsenalStanding.End near, Vec3 want, float yaw) {
			this.slot = slot;
			this.began = began;
			this.opened = opened;
			this.near = near;
			this.want = want;
			this.yaw = yaw;
		}
	}

	private static final List<Gate> GATES = new ArrayList<>();
	private static final Map<UUID, Going> GOING = new HashMap<>();
	private static final Map<UUID, Integer> CAME = new HashMap<>();
	private static volatile @Nullable ServerLevel home;

	/** When dying in a place of ours that isn't the world is seen to: before anything else has its say. */
	static final Identifier FIRST = JaymosPowers.id("past_first");

	private PastVisits() {
	}

	static void init() {
		PastLuggage.init();
		Cases.init();
		CaseRoom.init();
		Snuffer.init();
		Guttering.init();
		Candlehall.init();
		TinkererYears.init();
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("past"), PastLand.CODEC);
		ServerLifecycleEvents.SERVER_STARTING.register(PastVisits::clear);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> home = server.overworld());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (int i = 0; i < SLOTS.length; i++) {
				if (SLOTS[i].used) {
					SLOTS[i].used = false;
					left(i, server, true);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			home = null;
			GOING.clear();
			GATES.clear();
			CAME.clear();
			for (int i = 0; i < SLOTS.length; i++) {
				SLOTS[i] = new Slot();
				if (i < LEVELS.size()) {
					PastLand.forget(i);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(PastVisits::tick);
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, fresh) -> {
			int slot = LEVELS.indexOf(level.dimension());
			if (slot >= 0 && fresh && home != null) {
				PastLand.loaded(slot, home, chunk);
			}
		});
		// (before anything else has its say about dying: nobody is left for dead in a day that's gone)
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(FIRST, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(FIRST, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || !in(player)) {
				return true;
			}
			player.setHealth(Math.min(WAKES_WITH, player.getMaxHealth()));
			player.clearFire();
			back(player, true);
			return false;
		});
	}

	/** Which day it is in world {@code slot}; {@link #NONE} when it's none. Asked on the chunk threads. */
	static int day(int slot) {
		return SLOTS[Math.clamp(slot, 0, SLOTS.length - 1)].day;
	}

	static @Nullable ServerLevel home() {
		return home;
	}

	/** Which visit's folder {@code level}'s chunks are in ({@link PangaeaDisk}); 0 for any level but these two. */
	public static int folder(ResourceKey<Level> level) {
		int slot = ALL.indexOf(level);
		return slot < 0 ? 0 : SLOTS[slot].visit;
	}

	public static boolean in(ServerPlayer player) {
		return ALL.contains(player.level().dimension());
	}

	/** Whether any day is open. */
	public static boolean any() {
		return SLOTS[0].day != NONE || SLOTS[1].day != NONE;
	}

	/** The doors home that {@code player} can see. */
	public static void doors(ServerPlayer player, long time, List<WorldDoors.Seen> seen) {
		for (Gate gate : GATES) {
			if (gate.near.dimension() == player.level().dimension() && gate.near.pos().distanceToSqr(player.position()) < SEEN * SEEN) {
				long shuts = gate.far == null ? 0L : time + gate.shuts - player.level().getServer().getTickCount();
				seen.add(new WorldDoors.Seen(gate.near.pos(), gate.near.yaw(), WorldDoors.DIAL, LIGHT, gate.opened, shuts));
			}
		}
		int slot = ALL.indexOf(player.level().dimension());
		if (slot >= 0) {
			for (ArsenalStanding.End end : SLOTS[slot].doors) {
				if (end.pos().distanceToSqr(player.position()) < SEEN * SEEN) {
					seen.add(new WorldDoors.Seen(end.pos(), end.yaw(), WorldDoors.DIAL, 0xBFE3FF, 0L, time + 200L));
				}
			}
		}
	}

	// ---------------------------------------------------------------- there

	/** {@code player} sets out for {@code day}. False if there's no such day, they can't from here, or both worlds are taken by other days. */
	public static boolean go(ServerPlayer player, int day) {
		MinecraftServer server = player.level().getServer();
		if (GOING.containsKey(player.getUUID())) {
			return false;
		}
		Vec3 want = want(player, day);
		int slot = want == null ? -1 : open(server, there(day));
		if (slot < 0) {
			return false;
		}
		GOING.put(player.getUUID(), new Going(slot, want, player.getYRot(), server.getTickCount(), 0));
		keep(server.getLevel(ALL.get(slot)), want);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/** A gate to {@code day} opens at {@code near}, in front of {@code player}: anybody can follow through it. False as for {@link #go}. */
	public static boolean gate(ServerPlayer player, ArsenalStanding.End near, int day) {
		return gate(player, near, day, want(player, day));
	}

	/** The same, coming out by {@code want} (at that day's own heights). */
	static boolean gate(ServerPlayer player, ArsenalStanding.End near, int day, @Nullable Vec3 want) {
		MinecraftServer server = player.level().getServer();
		int slot = want == null ? -1 : open(server, there(day));
		if (slot < 0) {
			return false;
		}
		GATES.add(new Gate(slot, server.getTickCount(), server.overworld().getGameTime(), near, want, player.getYRot()));
		keep(server.getLevel(ALL.get(slot)), want);
		return true;
	}

	/** {@code day} itself, if it's one of the {@link #TIMES}; or, if it has been thinned out, the last before it that's still there. */
	private static int there(int day) {
		return time(day) == null ? PastDays.near(day) : day;
	}

	/** The days {@code player} could go to from here: the first and the last, or the last before the first if there are none. */
	public static int[] days(ServerPlayer player) {
		return in(player) || Guttering.in(player) ? new int[] {1, 0} : new int[] {PastDays.first(), PastDays.today() - 1};
	}

	/** Where in {@code day} {@code player} should come out, at that world's own heights. Null if they can't go. */
	private static @Nullable Vec3 want(ServerPlayer player, int day) {
		MinecraftServer server = player.level().getServer();
		Time time = time(day);
		if (time != null) {
			return in(player) || Guttering.in(player) || !player.isAlive() ? null : time.at();
		}
		if (day < PastDays.first() || day >= PastDays.today() || in(player) || Guttering.in(player) || !player.isAlive()) {
			return null;
		}
		Vec3 want = player.level().dimension() == Level.OVERWORLD ? player.position() : Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos());
		// (heights are the Overworld's own there)
		want = want.add(0.0, -16.0 * PastLand.shift(server.overworld()), 0.0);
		long near = PastDays.nearest(ChunkPos.pack(Mth.floor(want.x) >> 4, Mth.floor(want.z) >> 4), there(day));
		if (near == PastDays.NOWHERE) {
			return null;
		}
		if (ChunkPos.getX(near) != Mth.floor(want.x) >> 4 || ChunkPos.getZ(near) != Mth.floor(want.z) >> 4) {
			want = new Vec3(ChunkPos.getX(near) * 16 + 8.5, want.y, ChunkPos.getZ(near) * 16 + 8.5);
		}
		return want;
	}

	/** The world where it's {@code day}: the one where it is already, or one that's free. -1 if there's neither. */
	static int open(MinecraftServer server, int day) {
		int slot = -1;
		Time time = time(day);
		int from = time == null ? LEVELS.size() - 1 : LEVELS.size() + TIMES.indexOf(time), to = time == null ? 0 : from;
		for (int i = from; i >= to; i--) {
			if (SLOTS[i].day == day && !SLOTS[i].closing) {
				SLOTS[i].alone = 0;
				return i;
			}
			if (SLOTS[i].day == NONE && server.getLevel(ALL.get(i)) != null) {
				slot = i;
			}
		}
		if (slot >= 0) {
			Slot opened = SLOTS[slot];
			forget(server.getLevel(ALL.get(slot)));
			opened.visit++;
			opened.alone = 0;
			opened.closing = false;
			opened.day = day;
			if (time == null) {
				PastFigures.open(server, slot, day);
			} else {
				time.opens().accept(server.getLevel(time.level()));
			}
		}
		return slot;
	}

	/** The time that {@code day} stands for, or null if it's a day. */
	static @Nullable Time time(int day) {
		return TIMES.stream().filter(time -> time.day() == day).findFirst().orElse(null);
	}

	/** The time called {@code key} on the ring, or null. */
	public static @Nullable Time time(String key) {
		return TIMES.stream().filter(time -> time.key().equals(key)).findFirst().orElse(null);
	}

	/** Those {@code server} has a place for. */
	public static List<String> times(MinecraftServer server) {
		return TIMES.stream().filter(time -> server.getLevel(time.level()) != null).map(Time::key).toList();
	}

	/** Whether {@code level} is a day gone by, or one of the {@link #TIMES}: only players leave it. */
	public static boolean gone(ResourceKey<Level> level) {
		return ALL.contains(level);
	}

	/** What {@code day} is called, in the middle of a sentence. */
	public static Component when(int day) {
		Time time = time(day);
		return time == null ? Component.translatable("past.jaymospowers.day", day) : Component.translatable("past.jaymospowers.time." + time.key());
	}

	static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 2);
	}

	/** Whether {@code player}, on their way, is done with it: there, or there's no going. */
	private static boolean arrives(MinecraftServer server, ServerPlayer player, Going going) {
		ServerLevel level = server.getLevel(ALL.get(going.slot));
		int now = server.getTickCount();
		if (level == null || !player.isAlive() || now - going.began > LATEST) {
			return true;
		}
		int x = Mth.floor(going.at.x), z = Mth.floor(going.at.z), round = WayOut.NEAR + 2;
		if (!Loaded.made(level, x - round, z - round, x + round, z + round)) {
			if ((now - going.began) % KEEPS == 0) {
				keep(level, going.at);
			}
			return false;
		}
		enter(player, level, door(going.slot, level, going.at, going.yaw), new Future.Return(player.level().dimension(), player.position(), player.getYRot(), player.getXRot()));
		return true;
	}

	/** The door home by {@code want}, whose land is there: one that stands there already, or a new one. */
	private static ArsenalStanding.End door(int slot, ServerLevel level, Vec3 want, float yaw) {
		ArsenalStanding.End found = WayOut.find(level, level.getMinY(), level.getMaxY() + 1, false, want, yaw);
		if (found == null) {
			// (all sea: on top of it)
			double top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor(want.x), Mth.floor(want.z)), level.getMinY() + 1) + 0.2;
			found = new ArsenalStanding.End(level.dimension(), new Vec3(want.x, top, want.z - 1.2), 0.0F);
		}
		for (ArsenalStanding.End other : SLOTS[slot].doors) {
			if (other.pos().distanceToSqr(found.pos()) < 9.0) {
				return other;
			}
		}
		SLOTS[slot].doors.add(found);
		return found;
	}

	/** {@code player} comes out of {@code out}, in the past; {@code left}: where they'll wake, or walk out. */
	private static void enter(ServerPlayer player, ServerLevel level, ArsenalStanding.End out, Future.Return left) {
		Vec3 at = out.pos().add(out.normal().scale(1.2));
		player.stopRiding();
		PastLuggage.packs(player);
		player.setAttached(LEFT, left);
		CAME.put(player.getUUID(), level.getServer().getTickCount());
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), out.yaw(), 0.0F, true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false, false));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.8F);
	}

	/** A gate at {@code near}, in front of {@code player}, to the ruined city, or from it back to where each came from. */
	public static void city(ServerPlayer player, ArsenalStanding.End near) {
		MinecraftServer server = player.level().getServer();
		Gate gate = new Gate(CITY, server.getTickCount(), server.overworld().getGameTime(), near, near.pos(), player.getYRot());
		gate.far = near;
		gate.shuts = gate.began + STANDS;
		GATES.add(gate);
	}

	/** The gate to the city, for one tick. */
	private static boolean leads(MinecraftServer server, Gate gate, int now) {
		ServerLevel here = server.getLevel(gate.near.dimension());
		if (here == null || now >= gate.shuts) {
			return false;
		}
		for (ServerPlayer player : through(here, gate.near.pos())) {
			if (now - CAME.getOrDefault(player.getUUID(), -DOOR_WAITS) >= DOOR_WAITS) {
				CAME.put(player.getUUID(), now);
				Future.through(player);
			}
		}
		return true;
	}

	/** Whoever's in the gate at {@code p}. */
	private static List<ServerPlayer> through(ServerLevel here, Vec3 p) {
		return here.getEntitiesOfClass(ServerPlayer.class, new AABB(p.x - DOOR, p.y - 0.3, p.z - DOOR, p.x + DOOR, p.y + 2.3, p.z + DOOR), one -> one.isAlive() && !one.isSpectator());
	}

	/** One gate, for one tick. False once it's shut. */
	private static boolean stands(MinecraftServer server, Gate gate, int now) {
		if (gate.slot == CITY) {
			return leads(server, gate, now);
		}
		ServerLevel here = server.getLevel(gate.near.dimension()), there = server.getLevel(ALL.get(gate.slot));
		if (here == null || there == null || SLOTS[gate.slot].day == NONE) {
			return false;
		}
		if ((now - gate.began) % KEEPS == 0) {
			keep(there, gate.want);
		}
		if (gate.far == null) {
			int x = Mth.floor(gate.want.x), z = Mth.floor(gate.want.z), round = WayOut.NEAR + 2;
			if (!Loaded.made(there, x - round, z - round, x + round, z + round)) {
				return now - gate.began < LATEST;
			}
			gate.far = door(gate.slot, there, gate.want, gate.yaw);
			gate.shuts = now + STANDS;
		}
		if (now >= gate.shuts) {
			here.playSound(null, gate.near.pos().x, gate.near.pos().y, gate.near.pos().z, SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
			return false;
		}
		Vec3 p = gate.near.pos();
		for (ServerPlayer player : through(here, p)) {
			if (now - CAME.getOrDefault(player.getUUID(), -DOOR_WAITS) >= DOOR_WAITS) {
				Vec3 back = p.add(gate.near.normal().scale(1.2));
				enter(player, there, gate.far, new Future.Return(gate.near.dimension(), back, gate.near.yaw(), 0.0F));
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- and home

	/** {@code player} is put back where they left from. */
	public static void back(ServerPlayer player, boolean asleep) {
		MinecraftServer server = player.level().getServer();
		Future.Return left = player.getAttached(LEFT);
		ServerLevel to = left == null ? null : server.getLevel(left.dimension());
		Vec3 at = left == null ? null : left.pos();
		if (to == null || ALL.contains(to.dimension())) {
			to = server.overworld();
			at = Vec3.atBottomCenterOf(to.getRespawnData().pos());
		}
		player.removeAttached(LEFT);
		CAME.put(player.getUUID(), server.getTickCount());
		Cases.leaves(player, !asleep);
		PastLuggage.home(player, day(player), !asleep);
		player.stopRiding();
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), left == null ? 0.0F : left.yaw(), left == null ? 0.0F : left.pitch(), true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, asleep ? 60 : 30, 0, false, false, false));
		to.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** The day {@code player} is in; {@link #NONE} if they're in none. */
	static int day(ServerPlayer player) {
		int slot = ALL.indexOf(player.level().dimension());
		return slot < 0 ? NONE : SLOTS[slot].day;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		Cases.tick(server);
		Snuffer.tick(server);
		Guttering.tick(server);
		Candlehall.tick(server);
		TinkererYears.tick(server);
		GATES.removeIf(gate -> !stands(server, gate, now));
		for (UUID id : List.copyOf(GOING.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || arrives(server, player, GOING.get(id))) {
				GOING.remove(id);
			}
		}
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			int slot = ALL.indexOf(player.level().dimension());
			if (slot < 0) {
				if (player.hasAttached(LEFT) && player.isAlive()) {
					// (out of it by another way than the door: what's from there is dust all the same)
					player.removeAttached(LEFT);
					PastLuggage.home(player, NONE, false);
				}
				continue;
			}
			// (one who was in a day when the server stopped comes back to nothing)
			if (SLOTS[slot].day == NONE || player.getY() < player.level().getMinY() - FALLEN) {
				back(player, true);
			} else if (now - CAME.getOrDefault(player.getUUID(), -DOOR_WAITS) > DOOR_WAITS && !player.isSpectator()
				&& SLOTS[slot].doors.stream().anyMatch(door -> door.pos().distanceToSqr(player.position()) < DOOR * DOOR)) {
				back(player, false);
			}
		}
		for (int i = 0; i < SLOTS.length; i++) {
			Slot slot = SLOTS[i];
			if (slot.day == NONE) {
				continue;
			}
			ServerLevel level = server.getLevel(ALL.get(i));
			int number = i;
			boolean empty = level == null || level.players().isEmpty() && GOING.values().stream().noneMatch(going -> going.slot == number) && GATES.stream().noneMatch(gate -> gate.slot == number);
			if (level != null && !level.players().isEmpty()) {
				if (i < LEVELS.size()) {
					PastFigures.tick(level, i, PastLand.shift(server.overworld()));
				}
			}
			slot.alone = empty ? slot.alone + 1 : 0;
			slot.used |= level != null && !level.players().isEmpty();
			if (slot.alone == 1 && slot.used) {
				slot.used = false;
				left(i, server, false);
			}
			if (slot.alone > STAYS) {
				slot.closing = true;
			}
			if (slot.closing && empty && (level == null || gone(level))) {
				slot.day = NONE;
				slot.closing = false;
				slot.doors.clear();
				if (i < LEVELS.size()) {
					PastLand.forget(i);
					PastChanges.forget(i);
					PastFigures.forget(i);
				}
			}
		}
	}

	/** The last visitor to world {@code slot} is out of it. */
	private static void left(int slot, MinecraftServer server, boolean stopping) {
		ServerLevel level = server.getLevel(ALL.get(slot));
		if (level != null && slot < LEVELS.size()) {
			PastChanges.end(slot, SLOTS[slot].day, level, server.overworld(), stopping);
		}
	}

	/** Nothing of {@code level} is loaded any more, or waiting to be put away. */
	private static boolean gone(ServerLevel level) {
		PangaeaChunkMapAccessor map = (PangaeaChunkMapAccessor) level.getChunkSource().chunkMap;
		return map.jaymospowers$visible().isEmpty() && map.jaymospowers$unloading().isEmpty();
	}

	/** What the level remembers of the last visit's chunks. */
	private static void forget(ServerLevel level) {
		((PangaeaChunkMapAccessor) level.getChunkSource().chunkMap).jaymospowers$kinds().clear();
		PangaeaSectionsAccessor places = (PangaeaSectionsAccessor) level.getPoiManager();
		places.jaymospowers$sections().clear();
		places.jaymospowers$read().clear();
		if (((PangaeaEntityManagerAccessor) ((PangaeaLevelAccessor) level).jaymospowers$entities()).jaymospowers$storage() instanceof PangaeaEntitiesAccessor entities) {
			entities.jaymospowers$empty().clear();
		}
	}

	/** The folders of visits before this start go: nothing but these two worlds' own chunks is ever in them. */
	private static void clear(MinecraftServer server) {
		for (ResourceKey<Level> key : ALL) {
			Path folder = DimensionType.getStorageFolder(key, server.getWorldPath(LevelResource.ROOT));
			for (String kind : List.of("region", "entities", "poi")) {
				try (var all = Files.newDirectoryStream(folder, kind + PangaeaDisk.FOLDER + "*")) {
					for (Path one : all) {
						Files.walkFileTree(one, new SimpleFileVisitor<>() {
							@Override
							public FileVisitResult visitFile(Path file, BasicFileAttributes about) throws IOException {
								Files.delete(file);
								return FileVisitResult.CONTINUE;
							}

							@Override
							public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException e) throws IOException {
								Files.delete(dir);
								return FileVisitResult.CONTINUE;
							}
						});
					}
				} catch (java.nio.file.NoSuchFileException | java.nio.file.NotDirectoryException e) {
					// (never been)
				} catch (IOException e) {
					JaymosPowers.LOGGER.warn("Couldn't clear the last visits to past days out of {}", folder, e);
				}
			}
		}
	}
}
