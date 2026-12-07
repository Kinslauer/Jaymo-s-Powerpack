package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Farmers accumulating visible dirt over a working shift and washing at water cauldrons, muddying the cauldron water
 * until it is refilled with a water bucket.
 * <p>
 * {@link #DIRT} is synced to clients for {@code FarmerDirtLook} (0 clean, 1 dusty, 2 muddy, 3 caked).
 */
public final class FarmerWash {
	/** Synced dirt stage on a farmer (0 clean .. 3 caked). */
	public static final AttachmentType<Integer> DIRT = AttachmentRegistry.create(
		JaymosKingdoms.id("farmer_dirt"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Persistent list of muddied water cauldron positions (packed BlockPos longs) on a level. */
	static final AttachmentType<List<Long>> MUDDY_CAULDRONS = AttachmentRegistry.create(
		JaymosKingdoms.id("muddy_cauldrons"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** Dirt stages and work ticks per stage. */
	public static final int CLEAN = 0, DUSTY = 1, MUDDY = 2, CAKED = 3;
	static final int TICKS_PER_STAGE = 1400;
	/** Time of day when farmers head to wash up after a shift; search radius for a clean water cauldron. */
	static final long WASH_EVENING_FROM = 8500L, WASH_EVENING_TO = 12000L;
	static final int CAULDRON_SEARCH = 28;
	static final double REACH = 2.0, WALK_SPEED = 0.6;
	static final int WASH_TICKS = 50, TRIP_TICKS = 500;
	private static final DustParticleOptions MUD_SPECK = new DustParticleOptions(0x5A3E24, 0.75F);

	private static final class WashTrip {
		final BlockPos cauldron;
		final long started;
		long arrived = -1L;

		WashTrip(BlockPos cauldron, long started) {
			this.cauldron = cauldron;
			this.started = started;
		}
	}

	private static final Map<UUID, Integer> ACCUM = new HashMap<>();
	private static final Map<UUID, WashTrip> TRIPS = new HashMap<>();

	private FarmerWash() {
	}

	static void register() {
		java.util.Objects.requireNonNull(DIRT);
		java.util.Objects.requireNonNull(MUDDY_CAULDRONS);
		ServerTickEvents.END_SERVER_TICK.register(FarmerWash::tickServer);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACCUM.clear();
			TRIPS.clear();
		});
		// Refilling a muddy cauldron with a water bucket cleans it
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(world instanceof ServerLevel level)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			if (isMuddy(level, pos) && player.getItemInHand(hand).is(Items.WATER_BUCKET)) {
				setMuddy(level, pos, false);
				BlockState state = level.getBlockState(pos);
				if (state.is(Blocks.WATER_CAULDRON) || state.is(Blocks.CAULDRON)) {
					level.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
					level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, 1.0F);
					if (!player.isCreative()) {
						player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(Items.BUCKET));
					}
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
	}

	/** Current dirt stage of {@code mob} (0..3). */
	public static int dirt(PathfinderMob mob) {
		Integer d = mob.getAttached(DIRT);
		return d == null ? CLEAN : Math.clamp(d, CLEAN, CAKED);
	}

	/** Adds field dirt progress to a working farmer. */
	public static void soil(PathfinderMob mob, int ticks) {
		int cur = dirt(mob);
		if (cur >= CAKED) {
			return;
		}
		int total = ACCUM.getOrDefault(mob.getUUID(), 0) + ticks;
		if (total >= TICKS_PER_STAGE) {
			ACCUM.put(mob.getUUID(), 0);
			mob.setAttached(DIRT, Math.min(CAKED, cur + 1));
		} else {
			ACCUM.put(mob.getUUID(), total);
		}
	}

	/** Steps a {@link Worker} farmer's dirt accumulation and cauldron washing; returns true while washing. */
	static boolean step(ServerLevel level, Worker w) {
		if (w.role() != Folk.FARMER || w.isCarrying()) {
			return false;
		}
		PathfinderMob mob = w.mob();
		if (mob.tickCount % 20 == 0 && !Workers.IDLE.contains(w.task())) {
			soil(mob, 20);
		}
		return stepWash(level, mob, w);
	}

	/** Steps washing for a villager or folk farmer. */
	private static boolean stepWash(ServerLevel level, PathfinderMob mob, @Nullable Worker w) {
		int d = dirt(mob);
		long now = level.getGameTime();
		long tod = Royals.timeOfDay(level);
		WashTrip trip = TRIPS.get(mob.getUUID());
		if (trip == null) {
			boolean wantsWash = d >= CAKED || (d >= DUSTY && tod >= WASH_EVENING_FROM && tod <= WASH_EVENING_TO);
			if (!wantsWash || mob.tickCount % 40 != 0) {
				return false;
			}
			BlockPos cauldron = findCleanCauldron(level, mob.blockPosition());
			if (cauldron == null) {
				return false;
			}
			trip = new WashTrip(cauldron, now);
			TRIPS.put(mob.getUUID(), trip);
			if (w != null) {
				w.setTask("washing up");
			}
		}
		if (now - trip.started > TRIP_TICKS || !isCleanWaterCauldron(level, trip.cauldron)) {
			TRIPS.remove(mob.getUUID());
			if (w != null) {
				w.setTask("idle");
			}
			return false;
		}
		Vec3 at = Vec3.atCenterOf(trip.cauldron);
		if (trip.arrived < 0L) {
			if (mob.position().distanceToSqr(at) > REACH * REACH) {
				if (mob.getNavigation().isDone() || mob.tickCount % 20 == 0) {
					mob.getNavigation().moveTo(at.x, at.y, at.z, WALK_SPEED);
				}
				return true;
			}
			trip.arrived = now;
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(at.x, at.y, at.z);
		if ((now - trip.arrived) % 10 == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, trip.cauldron, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.45F, 1.15F);
			level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.65, at.z, 6, 0.2, 0.1, 0.2, 0.05);
			level.sendParticles(MUD_SPECK, at.x, at.y + 0.65, at.z, 4, 0.2, 0.1, 0.2, 0.02);
		}
		if (now - trip.arrived >= WASH_TICKS) {
			mob.setAttached(DIRT, CLEAN);
			ACCUM.remove(mob.getUUID());
			muddyCauldron(level, trip.cauldron);
			TRIPS.remove(mob.getUUID());
			if (w != null) {
				w.setTask("idle");
			}
			return false;
		}
		return true;
	}

	private static void tickServer(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 40 != 0) {
			return;
		}
		// Murky particles over muddied cauldrons and clean up broken/emptied ones
		List<Long> muddy = level.getAttached(MUDDY_CAULDRONS);
		if (muddy != null && !muddy.isEmpty()) {
			List<Long> kept = new ArrayList<>(muddy.size());
			boolean changed = false;
			for (long packed : muddy) {
				BlockPos pos = BlockPos.of(packed);
				if (!Loaded.made(level, pos)) {
					kept.add(packed);
					continue;
				}
				BlockState st = level.getBlockState(pos);
				if (!st.is(Blocks.WATER_CAULDRON)) {
					changed = true;
					continue;
				}
				kept.add(packed);
				if (level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 32.0)) {
					level.sendParticles(MUD_SPECK, pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5, 2, 0.18, 0.04, 0.18, 0.0);
				}
			}
			if (changed) {
				level.setAttached(MUDDY_CAULDRONS, kept);
			}
		}
		// Vanilla/MCA farmer villagers who are not Folk.FARMER workers also accumulate dirt while working and wash up
		long tod = Royals.timeOfDay(level);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(64.0),
				x -> x.isAlive() && !x.isBaby() && !Downed.isDowned(x)
					&& (x.getVillagerData().profession().is(VillagerProfession.FARMER)
						|| x.getVillagerData().profession().value() == Professions.FARMER))) {
				if (v instanceof Worker w && w.role() == Folk.FARMER) {
					continue;
				}
				if (tod >= Jobs.WORK_FROM && tod < Jobs.WORK_TO && !v.isSleeping()) {
					soil(v, 40);
				}
				stepWash(level, v, null);
			}
		}
	}

	private static void muddyCauldron(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(Blocks.WATER_CAULDRON)) {
			return;
		}
		int fill = state.getValue(LayeredCauldronBlock.LEVEL);
		if (fill > 1) {
			level.setBlockAndUpdate(pos, state.setValue(LayeredCauldronBlock.LEVEL, fill - 1));
			setMuddy(level, pos, true);
		} else {
			level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
			setMuddy(level, pos, false);
		}
	}

	public static boolean isMuddy(ServerLevel level, BlockPos pos) {
		List<Long> list = level.getAttached(MUDDY_CAULDRONS);
		return list != null && list.contains(pos.asLong());
	}

	private static void setMuddy(ServerLevel level, BlockPos pos, boolean muddy) {
		List<Long> current = level.getAttached(MUDDY_CAULDRONS);
		Set<Long> set = current == null ? new HashSet<>() : new HashSet<>(current);
		if (muddy) {
			set.add(pos.asLong());
		} else {
			set.remove(pos.asLong());
		}
		level.setAttached(MUDDY_CAULDRONS, new ArrayList<>(set));
	}

	private static boolean isCleanWaterCauldron(ServerLevel level, BlockPos pos) {
		return Loaded.made(level, pos) && level.getBlockState(pos).is(Blocks.WATER_CAULDRON) && !isMuddy(level, pos);
	}

	private static @Nullable BlockPos findCleanCauldron(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(from.offset(-CAULDRON_SEARCH, -4, -CAULDRON_SEARCH),
			from.offset(CAULDRON_SEARCH, 4, CAULDRON_SEARCH))) {
			if (isCleanWaterCauldron(level, p)) {
				double d = p.distSqr(from);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}
}
