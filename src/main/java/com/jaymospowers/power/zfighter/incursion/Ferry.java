package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPodTrip;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lifting people off a falling world (Andy's pick for ships at one: land on it and carry people off it, no guns of ours against
 * it). Set a ship with room in it down on a living one, and the people hiding in the ruins run for it and climb in, a seat each
 * and more in a Mule's hold. Set it down anywhere else and they get out, pay what they can and stay. If the world is broken in
 * the end, each one got off it is one fewer on whoever broke it.
 */
public final class Ferry {
	// ---- tuning ----
	/** How often it's looked at (ticks); how near a ship its pilot must be, and how far off its people come out (blocks). */
	private static final int EVERY = 20;
	private static final double PILOT = 40.0, NEAR = 11.0, FAR = 20.0, GETS_IN = 3.6;
	/** How many can be got off one world at all; how many come at once. */
	static final int ALL = 24, AT_ONCE = 3;
	/** This many off, breaking it weighs only {@link #LEAST_LEFT} of what it would. */
	private static final int ENOUGH = 18;
	private static final float LEAST_LEFT = 0.25F;
	/** For each brought to safety: on your life, coin (emeralds' worth) and toward the prize ({@link Falls.Fall#deeds}). */
	private static final float KARMA = 1.5F, DEED = 0.02F;
	private static final int EMERALDS = 4;
	private static final double WALK = 0.75;

	/** On those running for a ship. */
	static final String TAG = "jaymospowers_falling_refugee";

	private Ferry() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Ferry::tick);
		Evacuation.init();
	}

	/** The share of its people still on the one falling on {@code world}, as breaking it weighs. */
	static float left(MinecraftServer server, int world) {
		return Math.max(LEAST_LEFT, 1.0F - lifted(server, world) / (float) ENOUGH);
	}

	/** How many have been got off the one falling on {@code world}. */
	static int lifted(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		return fall == null ? 0 : fall.lifted();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || ZFighterPodTrip.flying(player)) {
				continue;
			}
			ServerLevel level = player.level();
			boolean falling = Landing.on(level);
			Incursion.State on = Landing.at(level, player.position());
			if (level.dimension() == SpaceFlight.DEEP_SPACE || falling && (!on.on() || on.what() != Incursion.Kind.LIVING)) {
				continue;
			}
			PodEntity ship = ship(player);
			if (ship == null) {
				continue;
			}
			if (falling) {
				aboard(server, level, player, ship, on.target());
			} else if (ship.people() > 0) {
				out(server, level, player, ship);
			}
		}
	}

	private static @Nullable PodEntity ship(ServerPlayer player) {
		PodEntity found = null;
		for (PodEntity ship : player.level().getEntitiesOfClass(PodEntity.class, player.getBoundingBox().inflate(PILOT), p -> !p.locked() && p.peopleMost() + p.people() > 0)) {
			found = found == null || ship.distanceToSqr(player) < found.distanceToSqr(player) ? ship : found;
		}
		return found;
	}

	// ---------------------------------------------------------------- off it

	private static void aboard(MinecraftServer server, ServerLevel level, ServerPlayer player, PodEntity ship, int world) {
		int room = ship.peopleMost() - ship.people();
		List<Mob> running = level.getEntitiesOfClass(Mob.class, ship.getBoundingBox().inflate(FAR * 2.0), m -> m.isAlive() && m.entityTags().contains(TAG) && !m.entityTags().contains(Evacuation.LED));
		for (Mob one : running) {
			if (room > 0 && one.distanceTo(ship) < GETS_IN) {
				level.playSound(null, ship.getX(), ship.getY(), ship.getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 0.8F, 1.2F);
				one.discard();
				ship.setPeople(ship.people() + 1, world);
				Falls.change(server, world, f -> f.lift(player.getUUID()));
				room--;
				player.sendOverlayMessage(Component.translatable(room > 0 ? "message.jaymospowers.ferry.aboard" : "message.jaymospowers.ferry.full", ship.people())
					.withStyle(ChatFormatting.GOLD));
			} else {
				one.getNavigation().moveTo(ship, room > 0 ? WALK * 1.4 : WALK);
			}
		}
		int gone = lifted(server, world) + running.size();
		if (running.size() < Math.min(room, AT_ONCE) && gone < ALL) {
			comes(level, ship);
		}
	}

	/** One more out of the ruins. */
	static @Nullable Mob comes(ServerLevel level, PodEntity ship) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 6; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), NEAR, FAR);
			BlockPos spot = ZFighterSpace.surface(level, Mth.floor(ship.getX() + Math.cos(a) * r), Mth.floor(ship.getZ() + Math.sin(a) * r));
			if (spot == null || Math.abs(spot.getY() - ship.getY()) > 5.0) {
				continue;
			}
			if (person(level, Vec3.atBottomCenterOf(spot), TAG) instanceof Mob one) {
				// (cleared away with everything else there when it's over)
				one.addTag(Landing.TAG);
				one.getNavigation().moveTo(ship, WALK);
				return one;
			}
			return null;
		}
		return null;
	}

	private static @Nullable Entity person(ServerLevel level, Vec3 at, String tag) {
		RandomSource random = level.getRandom();
		LivingEntity one = ZFighterNpcs.villager(level, at, random.nextFloat() * 360.0F, tag, "entity.jaymospowers.refugee." + random.nextInt(NAMES), random.nextBoolean());
		if (one != null) {
			return one;
		}
		Mob villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
		if (villager != null) {
			villager.snapTo(at.x, at.y, at.z, random.nextFloat() * 360.0F, 0.0F);
			villager.addTag(tag);
			level.addFreshEntity(villager);
		}
		return villager;
	}

	private static final int NAMES = 8;

	// ---------------------------------------------------------------- safe

	/** They get out here, and stay. */
	private static void out(MinecraftServer server, ServerLevel level, ServerPlayer player, PodEntity ship) {
		int n = ship.people(), from = ship.peopleFrom();
		ship.setPeople(0, Incursion.NONE);
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2.0 * i / n;
			BlockPos spot = ZFighterSpace.surface(level, Mth.floor(ship.getX() + Math.cos(a) * 4.0), Mth.floor(ship.getZ() + Math.sin(a) * 4.0));
			person(level, spot == null || Math.abs(spot.getY() - ship.getY()) > 4.0 ? ship.position().add(Math.cos(a) * 2.5, 0.5, Math.sin(a) * 2.5) : Vec3.atBottomCenterOf(spot),
				"jaymospowers_ferried");
		}
		level.playSound(null, ship.getX(), ship.getY(), ship.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		Karma.add(player, KARMA * n);
		KingdomsMoney.pay(player, KingdomsMoney.worth(EMERALDS * n));
		// (toward the one they were got off, if it's still falling; an older save's ship doesn't say)
		Blows.remember(server, from == Incursion.NONE ? Incursion.state(server).target() : from, player, DEED * n);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.ferry.safe", n).withStyle(ChatFormatting.GREEN));
	}
}
