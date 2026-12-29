package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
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
 * <li>What they did there reaches the days after it once everybody is out ({@link PastChanges}).</li>
 * <li>Once nobody is left in it the day is put away, and the next visit starts it afresh in folders of its own on the disk
 * ({@link PangaeaDisk}); the old ones are cleared as the server starts.</li>
 * </ul>
 */
public final class PastVisits {
	public static final List<ResourceKey<Level>> LEVELS = List.of(ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("past")),
		ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("past_too")));
	static final int NONE = Integer.MIN_VALUE;
	// ---- tuning ----
	/** How long ground is waited for, and a day stays open with nobody in it (ticks). */
	private static final int LATEST = 900, STAYS = 100;
	/** How far under the lowest land counts as fallen (blocks), and how long the door home waits after you come out of it (ticks). */
	private static final int FALLEN = 24, DOOR_WAITS = 60;
	/** How near the door home takes you, and how far it's seen (blocks). */
	private static final double DOOR = 0.7, SEEN = 96.0;
	/** What's left to somebody who dies there. */
	private static final float WAKES_WITH = 6.0F;
	private static final int KEEPS = 40;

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

	private static final Slot[] SLOTS = {new Slot(), new Slot()};
	private static final Map<UUID, Going> GOING = new HashMap<>();
	private static final Map<UUID, Integer> CAME = new HashMap<>();
	private static volatile @Nullable ServerLevel home;

	private PastVisits() {
	}

	static void init() {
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
			CAME.clear();
			for (int i = 0; i < SLOTS.length; i++) {
				SLOTS[i] = new Slot();
				PastLand.forget(i);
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
		Identifier first = JaymosPowers.id("past_first");
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(first, (entity, source, amount) -> {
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
		int slot = LEVELS.indexOf(level);
		return slot < 0 ? 0 : SLOTS[slot].visit;
	}

	public static boolean in(ServerPlayer player) {
		return LEVELS.contains(player.level().dimension());
	}

	/** Whether any day is open. */
	public static boolean any() {
		return SLOTS[0].day != NONE || SLOTS[1].day != NONE;
	}

	/** The doors home that {@code player} can see. */
	public static void doors(ServerPlayer player, long time, List<WorldDoors.Seen> seen) {
		int slot = LEVELS.indexOf(player.level().dimension());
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
		if (day < PastDays.first() || day >= PastDays.today() || in(player) || GOING.containsKey(player.getUUID()) || !player.isAlive()) {
			return false;
		}
		Vec3 want = player.level().dimension() == Level.OVERWORLD ? player.position() : Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos());
		// (heights are the Overworld's own there)
		want = want.add(0.0, -16.0 * PastLand.shift(server.overworld()), 0.0);
		long near = PastDays.nearest(ChunkPos.pack(Mth.floor(want.x) >> 4, Mth.floor(want.z) >> 4), day);
		if (near == PastDays.NOWHERE) {
			return false;
		}
		if (ChunkPos.getX(near) != Mth.floor(want.x) >> 4 || ChunkPos.getZ(near) != Mth.floor(want.z) >> 4) {
			want = new Vec3(ChunkPos.getX(near) * 16 + 8.5, want.y, ChunkPos.getZ(near) * 16 + 8.5);
		}
		int slot = open(server, day);
		if (slot < 0) {
			return false;
		}
		GOING.put(player.getUUID(), new Going(slot, want, player.getYRot(), server.getTickCount(), 0));
		keep(server.getLevel(LEVELS.get(slot)), want);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/** The world where it's {@code day}: the one where it is already, or one that's free. -1 if there's neither. */
	static int open(MinecraftServer server, int day) {
		int slot = -1;
		for (int i = SLOTS.length - 1; i >= 0; i--) {
			if (SLOTS[i].day == day && !SLOTS[i].closing) {
				SLOTS[i].alone = 0;
				return i;
			}
			if (SLOTS[i].day == NONE && server.getLevel(LEVELS.get(i)) != null) {
				slot = i;
			}
		}
		if (slot >= 0) {
			Slot to = SLOTS[slot];
			forget(server.getLevel(LEVELS.get(slot)));
			to.visit++;
			to.alone = 0;
			to.closing = false;
			to.day = day;
		}
		return slot;
	}

	static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 2);
	}

	/** Whether {@code player}, on their way, is done with it: there, or there's no going. */
	private static boolean arrives(MinecraftServer server, ServerPlayer player, Going going) {
		ServerLevel level = server.getLevel(LEVELS.get(going.slot));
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
		ArsenalStanding.End door = WayOut.find(level, level.getMinY(), level.getMaxY() + 1, false, going.at, going.yaw);
		Vec3 at;
		if (door != null) {
			at = door.pos().add(door.normal().scale(1.2));
		} else {
			// (all sea: on top of it)
			at = new Vec3(going.at.x, Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), level.getMinY() + 1) + 0.2, going.at.z);
			door = new ArsenalStanding.End(level.dimension(), at.add(0.0, 0.0, -1.2), 0.0F);
		}
		Slot slot = SLOTS[going.slot];
		ArsenalStanding.End out = door;
		if (slot.doors.stream().noneMatch(other -> other.pos().distanceToSqr(out.pos()) < 9.0)) {
			slot.doors.add(out);
		}
		player.setAttached(LEFT, new Future.Return(player.level().dimension(), player.position(), player.getYRot(), player.getXRot()));
		player.stopRiding();
		CAME.put(player.getUUID(), now);
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), out.yaw(), 0.0F, true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false, false));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.8F);
		return true;
	}

	// ---------------------------------------------------------------- and home

	/** {@code player} is put back where they left from. */
	public static void back(ServerPlayer player, boolean asleep) {
		MinecraftServer server = player.level().getServer();
		Future.Return left = player.getAttached(LEFT);
		ServerLevel to = left == null ? null : server.getLevel(left.dimension());
		Vec3 at = left == null ? null : left.pos();
		if (to == null || LEVELS.contains(to.dimension())) {
			to = server.overworld();
			at = Vec3.atBottomCenterOf(to.getRespawnData().pos());
		}
		player.removeAttached(LEFT);
		CAME.remove(player.getUUID());
		player.stopRiding();
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), left == null ? 0.0F : left.yaw(), left == null ? 0.0F : left.pitch(), true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, asleep ? 60 : 30, 0, false, false, false));
		to.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (UUID id : List.copyOf(GOING.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || arrives(server, player, GOING.get(id))) {
				GOING.remove(id);
			}
		}
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			int slot = LEVELS.indexOf(player.level().dimension());
			if (slot < 0) {
				continue;
			}
			// (one who was in a day when the server stopped comes back to nothing)
			if (SLOTS[slot].day == NONE || player.getY() < player.level().getMinY() - FALLEN) {
				back(player, true);
			} else if (now - CAME.getOrDefault(player.getUUID(), 0) > DOOR_WAITS && !player.isSpectator()
				&& SLOTS[slot].doors.stream().anyMatch(door -> door.pos().distanceToSqr(player.position()) < DOOR * DOOR)) {
				back(player, false);
			}
		}
		for (int i = 0; i < SLOTS.length; i++) {
			Slot slot = SLOTS[i];
			if (slot.day == NONE) {
				continue;
			}
			ServerLevel level = server.getLevel(LEVELS.get(i));
			int number = i;
			boolean empty = level == null || level.players().isEmpty() && GOING.values().stream().noneMatch(going -> going.slot == number);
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
				PastLand.forget(i);
				PastChanges.forget(i);
			}
		}
	}

	/** The last visitor to world {@code slot} is out of it. */
	private static void left(int slot, MinecraftServer server, boolean stopping) {
		ServerLevel level = server.getLevel(LEVELS.get(slot));
		if (level != null) {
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
		for (ResourceKey<Level> key : LEVELS) {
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
