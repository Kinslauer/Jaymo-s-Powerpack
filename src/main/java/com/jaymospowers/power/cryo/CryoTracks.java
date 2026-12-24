package com.jaymospowers.power.cryo;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KitchenSnow;
import com.jaymospowers.core.wounds.Tripped;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The track an Ice Slide packs into lying snow as it goes, three blocks wide: thin snow is pressed flat where all can see
 * it, deep drifts keep their depth and are only polished. A skater goes {@link #GLIDE} faster on packed snow and on their
 * own track once it has set ({@link #SETS}), so a lap round a field is quicker every time. For {@link #SLICK} anyone else
 * hurrying over it loses their footing, unless they skate too or sneak across.
 */
public final class CryoTracks {
	/** How much faster a skater pushes and goes on packed snow and set tracks. */
	static final double GLIDE = 1.25;
	/** A track is worth riding again after this many ticks, and slick for this many. */
	static final int SETS = 40, SLICK = 1200;
	/** At most this many blocks of track are remembered in a level. */
	static final int MOST = 3000;
	/** Every how many ticks feet on tracks are looked for. */
	static final int STEP = 4;
	/** Slower than this (blocks a tick) nobody slips. */
	static final double CAREFUL = 0.06;
	/** The chance to slip a step; between two slips of one body, and how long one built like a person lies there (ticks). */
	static final float SLIP = 0.35F;
	static final int BETWEEN = 80, DOWN = 30;
	/** How far a slip throws them on (blocks a tick), and to a side. */
	static final double SKID = 0.35, SIDE = 0.2;

	/** On a skater whose blades run on packed snow or their own set track; theirs alone to know, for their own speed. */
	public static final AttachmentType<Boolean> FAST = AttachmentRegistry.create(JaymosPowers.id("cryo_fast"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private record Track(UUID by, long born) {
	}

	private static final Map<ServerLevel, Map<BlockPos, Track>> TRACKS = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> SLIPPED = new WeakHashMap<>();

	private CryoTracks() {
	}

	static void init() {
		ServerTickEvents.END_LEVEL_TICK.register(CryoTracks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TRACKS.clear();
			SLIPPED.clear();
		});
	}

	/** How much faster {@code player} skates here (either side). */
	public static double glide(Player player) {
		return player.getAttachedOrElse(FAST, false) ? GLIDE : 1.0;
	}

	/** The block {@code body}'s feet are in. */
	private static BlockPos feet(LivingEntity body) {
		return BlockPos.containing(body.getX(), body.getY() + 0.01, body.getZ());
	}

	/** Whether there's snow at {@code pos} or a block of it under {@code pos} to run on. */
	private static boolean snow(ServerLevel level, BlockPos pos) {
		BlockState at = level.getBlockState(pos);
		return at.is(Blocks.SNOW) || KitchenSnow.packed(at) || at.isAir() && level.getBlockState(pos.below()).is(Blocks.SNOW_BLOCK);
	}

	/** One tick of {@code player}'s slide, {@code moved} on: they go faster if the snow under them is packed, and pack it. */
	static void skate(ServerPlayer player, Vec3 moved) {
		ServerLevel level = player.level();
		BlockPos at = feet(player);
		boolean fast = false;
		if (player.onGround() && snow(level, at)) {
			Map<BlockPos, Track> tracks = TRACKS.computeIfAbsent(level, l -> new HashMap<>());
			long now = level.getGameTime();
			Track here = tracks.get(at);
			BlockState state = level.getBlockState(at);
			fast = here != null && here.by().equals(player.getUUID()) ? now - here.born() >= SETS || state.isAir()
				: KitchenSnow.packed(state) || state.isAir();
			double speed = moved.horizontalDistance();
			if (speed > 0.05) {
				Vec3 side = new Vec3(-moved.z / speed, 0.0, moved.x / speed);
				for (int across = -1; across <= 1; across++) {
					track(level, player, tracks, BlockPos.containing(player.getX() + side.x * across, player.getY() + 0.01, player.getZ() + side.z * across), now);
				}
			}
		}
		if (fast != player.getAttachedOrElse(FAST, false)) {
			if (fast) {
				player.setAttached(FAST, true);
			} else {
				player.removeAttached(FAST);
			}
		}
	}

	private static void track(ServerLevel level, ServerPlayer player, Map<BlockPos, Track> tracks, BlockPos pos, long now) {
		if (!snow(level, pos)) {
			return;
		}
		if (player.mayBuild() && level.mayInteract(player, pos)) {
			KitchenSnow.pack(level, pos);
		}
		Track old = tracks.get(pos);
		if (old == null && tracks.size() >= MOST) {
			return;
		}
		// (an own track stays set while it's ridden round and round: only a gap of its whole life makes it new)
		if (old == null || !old.by().equals(player.getUUID())) {
			tracks.put(pos, new Track(player.getUUID(), now));
		} else if (now - old.born() > SLICK / 2) {
			tracks.put(pos, new Track(player.getUUID(), now - SETS));
		}
	}

	private static void tick(ServerLevel level) {
		Map<BlockPos, Track> tracks = TRACKS.get(level);
		long now = level.getGameTime();
		if (tracks == null || tracks.isEmpty() || now % STEP != 0) {
			return;
		}
		tracks.values().removeIf(t -> now - t.born() > SLICK);
		Set<SectionPos> sections = new HashSet<>();
		for (BlockPos pos : tracks.keySet()) {
			sections.add(SectionPos.of(pos));
		}
		for (SectionPos s : sections) {
			AABB box = new AABB(s.minBlockX(), s.minBlockY(), s.minBlockZ(), s.maxBlockX() + 1.0, s.maxBlockY() + 1.0, s.maxBlockZ() + 1.0);
			for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box, b -> b.isAlive() && b.onGround() && !b.isPassenger() && !b.isSpectator())) {
				BlockPos at = feet(body);
				Track track = tracks.get(at);
				if (track != null && snow(level, at)) {
					step(level, body, track, now);
				}
			}
		}
	}

	/** {@code body} comes over someone's track. */
	private static void step(ServerLevel level, LivingEntity body, Track track, long now) {
		if (body.getUUID().equals(track.by()) || body.isShiftKeyDown() || body instanceof Player player && (player.isCreative() || CryoSlide.active(player))
			|| body.getBbWidth() > 2.0F || now - SLIPPED.getOrDefault(body, -1000L) < BETWEEN
			|| level.getPlayerByUUID(track.by()) instanceof ServerPlayer owner && KitchenSnow.theirs(owner, body)) {
			return;
		}
		Vec3 way = body.getKnownMovement().multiply(1.0, 0.0, 1.0);
		RandomSource random = body.getRandom();
		if (way.horizontalDistance() < CAREFUL || random.nextFloat() >= SLIP) {
			return;
		}
		slip(level, body, way, now);
	}

	/** Their feet go from under them: on they slide, and down if they're built to fall (a player one time in five). */
	static void slip(ServerLevel level, LivingEntity body, Vec3 way, long now) {
		SLIPPED.put(body, now);
		RandomSource random = body.getRandom();
		Vec3 on = way.normalize();
		double side = (random.nextBoolean() ? 1.0 : -1.0) * SIDE;
		body.push(on.x * SKID - on.z * side, 0.05, on.z * SKID + on.x * side);
		body.syncVelocity = true;
		if (body instanceof Player) {
			Tripped.sweep(body, DOWN);
		} else {
			Tripped.knockDown(body, DOWN);
		}
		level.sendParticles(ParticleTypes.SNOWFLAKE, body.getX(), body.getY() + 0.1, body.getZ(), 8, 0.3, 0.05, 0.3, 0.04);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GLASS_STEP, SoundSource.PLAYERS, 0.8F, 0.7F);
	}
}
