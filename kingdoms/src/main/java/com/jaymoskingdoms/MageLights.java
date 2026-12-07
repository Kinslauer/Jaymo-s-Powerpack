package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Town Mages ({@link CourtWizards}) walking out at dusk to place temporary mana lights in dark corners around their
 * settlement, and practicing arcane casting near their tower or seat during the day.
 * <p>
 * Temporary mana lights use {@link Blocks#LIGHT} paired with {@link Fx#orb} / {@link Fx#mote} visuals and fade cleanly
 * back to air at dawn.
 */
public final class MageLights {
	static final int EVERY = 40;
	static final double WATCHED = 80.0, REACH = 3.2;
	static final double WALK_SPEED = 0.6;
	/** Dusk patrol window (time of day); daytime practice window; dawn fade time. */
	static final long DUSK_FROM = 11500L, DUSK_TO = 15500L;
	static final long PRACTICE_FROM = 2500L, PRACTICE_TO = 8500L;
	static final long DAWN_CLEAR = 23200L;
	/** Block light level below which a street spot counts as dark; mana light level placed. */
	static final int DARK_BELOW = 6, LIGHT_LEVEL = 12, MAX_LIGHTS_PER_TOWN = 8;
	static final int MANA_COLOR = 0x7AD8FF;
	static final long PRACTICE_GAP = 500L;

	/** Packed BlockPos longs of active temporary mana lights on the level. Saved so restarts still clear them at dawn. */
	static final AttachmentType<List<Long>> LIGHTS = AttachmentRegistry.create(
		JaymosKingdoms.id("mage_mana_lights"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	private static final Map<UUID, BlockPos> PATROL_TARGET = new HashMap<>();
	private static final Map<UUID, Long> LAST_PRACTICE = new HashMap<>();

	private MageLights() {
	}

	static void register() {
		java.util.Objects.requireNonNull(LIGHTS);
		ServerTickEvents.END_SERVER_TICK.register(MageLights::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PATROL_TARGET.clear();
			LAST_PRACTICE.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		tickActiveLights(level, tod);
		boolean dusk = tod >= DUSK_FROM && tod <= DUSK_TO;
		boolean day = tod >= PRACTICE_FROM && tod <= PRACTICE_TO;
		if (!dusk && !day) {
			PATROL_TARGET.clear();
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Worker> wizards = Workers.near(level, new AABB(f.seat()).inflate(WATCHED),
				w -> w.isAlive() && w.role() == Sorcery.WIZARD && !Downed.isDowned(w.mob()));
			for (Worker w : wizards) {
				PathfinderMob mob = w.mob();
				if (mob.isSleeping() || mob.getTarget() != null || Frights.afraid(mob.getUUID())) {
					continue;
				}
				if (dusk) {
					stepDuskPatrol(level, f, mob);
				} else if (day && now >= LAST_PRACTICE.getOrDefault(mob.getUUID(), 0L)) {
					practiceAtTower(level, f, mob, now);
				}
			}
		}
	}

	private static void stepDuskPatrol(ServerLevel level, Faction f, PathfinderMob mage) {
		BlockPos target = PATROL_TARGET.get(mage.getUUID());
		if (target == null || !Loaded.made(level, target) || level.getBrightness(LightLayer.BLOCK, target) >= DARK_BELOW) {
			if (activeNear(level, f.seat()) >= MAX_LIGHTS_PER_TOWN) {
				PATROL_TARGET.remove(mage.getUUID());
				return;
			}
			target = findDarkSpot(level, f.seat());
			if (target == null) {
				PATROL_TARGET.remove(mage.getUUID());
				return;
			}
			PATROL_TARGET.put(mage.getUUID(), target);
		}
		Vec3 at = Vec3.atCenterOf(target);
		if (mage.position().distanceToSqr(at) > REACH * REACH) {
			mage.getNavigation().moveTo(at.x, at.y, at.z, WALK_SPEED);
			return;
		}
		mage.getNavigation().stop();
		mage.getLookControl().setLookAt(at.x, at.y + 1.0, at.z);
		mage.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		BlockPos lightPos = target.above();
		if (level.getBlockState(lightPos).isAir()) {
			level.setBlockAndUpdate(lightPos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT_LEVEL));
			addLight(level, lightPos);
			Vec3 orbAt = Vec3.atCenterOf(lightPos);
			Fx.orb(level, orbAt, 0.35F, MANA_COLOR, 60);
			level.sendParticles(Fx.mote(MANA_COLOR, 0.5F), orbAt.x, orbAt.y, orbAt.z, 10, 0.25, 0.25, 0.25, 0.02);
			level.playSound(null, lightPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, 1.4F);
		}
		PATROL_TARGET.remove(mage.getUUID());
	}

	private static void practiceAtTower(ServerLevel level, Faction f, PathfinderMob mage, long now) {
		BlockPos anchor = f.seat();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.entry().equals("mage_tower")) {
				anchor = new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2);
				break;
			}
		}
		if (mage.blockPosition().distSqr(anchor) > 24 * 24) {
			mage.getNavigation().moveTo(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, WALK_SPEED);
			return;
		}
		mage.getNavigation().stop();
		mage.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 front = mage.getEyePosition().add(mage.getLookAngle().scale(1.8));
		Fx.sigil(level, mage.position().add(0.0, 0.1, 0.0), 1.3F, MANA_COLOR, 50);
		Fx.orb(level, front, 0.3F, MANA_COLOR, 35);
		level.sendParticles(Fx.rune(MANA_COLOR, 0.45F), front.x, front.y, front.z, 6, 0.35, 0.35, 0.35, 0.02);
		level.playSound(null, mage.blockPosition(), SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.NEUTRAL, 0.5F, 1.3F);
		LAST_PRACTICE.put(mage.getUUID(), now + PRACTICE_GAP + level.getRandom().nextInt(300));
	}

	private static void tickActiveLights(ServerLevel level, long tod) {
		List<Long> list = level.getAttached(LIGHTS);
		if (list == null || list.isEmpty()) {
			return;
		}
		boolean fadeAll = tod >= DAWN_CLEAR || tod < 11000L;
		List<Long> kept = new ArrayList<>(list.size());
		boolean changed = false;
		for (long packed : list) {
			BlockPos pos = BlockPos.of(packed);
			if (!Loaded.made(level, pos)) {
				kept.add(packed);
				continue;
			}
			if (!level.getBlockState(pos).is(Blocks.LIGHT)) {
				changed = true;
				continue;
			}
			if (fadeAll) {
				level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				changed = true;
			} else {
				kept.add(packed);
				if (level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 40.0)) {
					level.sendParticles(Fx.mote(MANA_COLOR, 0.4F), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0.12, 0.12, 0.12, 0.01);
				}
			}
		}
		if (changed) {
			level.setAttached(LIGHTS, kept);
		}
	}

	private static int activeNear(ServerLevel level, BlockPos seat) {
		List<Long> list = level.getAttached(LIGHTS);
		if (list == null) {
			return 0;
		}
		int n = 0;
		for (long packed : list) {
			if (BlockPos.of(packed).distSqr(seat) <= 48 * 48) {
				n++;
			}
		}
		return n;
	}

	private static void addLight(ServerLevel level, BlockPos pos) {
		List<Long> current = level.getAttached(LIGHTS);
		List<Long> next = current == null ? new ArrayList<>() : new ArrayList<>(current);
		long packed = pos.asLong();
		if (!next.contains(packed)) {
			next.add(packed);
			level.setAttached(LIGHTS, next);
		}
	}

	private static @Nullable BlockPos findDarkSpot(ServerLevel level, BlockPos seat) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < 16; i++) {
			int dx = r.nextInt(49) - 24;
			int dz = r.nextInt(49) - 24;
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, seat.offset(dx, 0, dz));
			if (Loaded.made(level, top) && level.getBlockState(top).isAir() && level.getBlockState(top.above()).isAir()
				&& level.getBrightness(LightLayer.BLOCK, top) < DARK_BELOW
				&& level.getFluidState(top.below()).isEmpty()) {
				return top.immutable();
			}
		}
		return null;
	}
}
