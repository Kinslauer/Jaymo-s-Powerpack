package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Who lives in the towns of the uncharted worlds ({@link OuterTowns}). They are out while somebody's near enough to see them, the same ones
 * each time; whoever is killed is gone, and after {@link #DAYS} days somebody else has their place. A people won't speak to anyone who has
 * struck one of them, for a day.
 */
public final class OuterFolks {
	// ---- tuning ----
	private static final double OUT = 100.0, GONE = 140.0;
	private static final long DAY = 24000L;
	private static final int DAYS = 3, EVERY = 20;
	/** How far they go from where they stand. */
	private static final int STRAYS = 7;

	/** On their level: when each empty place fell empty, and how many have had each before ("world.cx.cz.n"). */
	private static final AttachmentType<Map<String, Long>> FELL = AttachmentRegistry.create(JaymosPowers.id("outer_folk_fell"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	private static final AttachmentType<Map<String, Integer>> BEFORE = AttachmentRegistry.create(JaymosPowers.id("outer_folk_before"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On a player: till when each people won't speak to them (the game's time). */
	private static final AttachmentType<Map<String, Long>> GRUDGES = AttachmentRegistry.create(JaymosPowers.id("outer_folk_grudges"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	private static final Map<String, OuterFolk> ABOUT = new HashMap<>();

	private OuterFolks() {
	}

	static void init() {
		OuterFolk.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Outer.level(server);
			if (level != null && server.getTickCount() % EVERY == 0) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ABOUT.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof OuterFolk folk && source.getEntity() instanceof ServerPlayer player && !player.isCreative() && taken > 0.0F) {
				if (!cross(player, folk.people())) {
					ZFighterKingdoms.say(folk, Component.translatable(OuterFolkTalk.KEY + "struck." + folk.getRandom().nextInt(3)), folk.people().rgb | 0xFF000000, 32.0);
				}
				Map<String, Long> all = new HashMap<>(player.getAttachedOrElse(GRUDGES, Map.of()));
				all.put(folk.people().key(), player.level().getGameTime() + DAY);
				player.setAttached(GRUDGES, Map.copyOf(all));
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof OuterFolk folk && !folk.place().isEmpty() && entity.level() instanceof ServerLevel level) {
				ABOUT.remove(folk.place());
				Map<String, Long> fell = new HashMap<>(level.getAttachedOrElse(FELL, Map.of()));
				fell.put(folk.place(), level.getGameTime());
				level.setAttached(FELL, Map.copyOf(fell));
			}
		});
	}

	/** Whether {@code people} aren't speaking to {@code player}. */
	static boolean cross(ServerPlayer player, OuterPeople people) {
		return player.getAttachedOrElse(GRUDGES, Map.of()).getOrDefault(people.key(), 0L) > player.level().getGameTime();
	}

	/** {@code people} have nothing against {@code player} any more. */
	static void forgiven(ServerPlayer player, OuterPeople people) {
		if (cross(player, people)) {
			Map<String, Long> all = new HashMap<>(player.getAttachedOrElse(GRUDGES, Map.of()));
			all.remove(people.key());
			player.setAttached(GRUDGES, Map.copyOf(all));
		}
	}

	private static void tick(ServerLevel level) {
		ABOUT.values().removeIf(folk -> {
			if (!folk.isRemoved() && level.getNearestPlayer(folk, GONE) == null) {
				folk.discard();
			}
			return folk.isRemoved();
		});
		for (ServerPlayer player : level.players()) {
			OuterWorld world = OuterWorld.at(player.getX());
			OuterPeople people = OuterPeople.of(world);
			if (people == null || player.isSpectator()) {
				continue;
			}
			OuterTowns towns = OuterLand.of(world, level.getSeed()).towns();
			OuterTowns.Town town = towns.near(player.getBlockX(), player.getBlockZ());
			if (town == null || town.off(player.getBlockX(), player.getBlockZ()) > OUT || Math.abs(player.getY() - town.y()) > OUT) {
				continue;
			}
			List<OuterTowns.Spot> spots = towns.spots(town);
			for (int i = 0; i < spots.size(); i++) {
				String place = world.key + "." + town.cx() + "." + town.cz() + "." + i;
				if (!ABOUT.containsKey(place) && comes(level, people, spots.get(i), place, i)) {
					// (one at a time)
					break;
				}
			}
		}
	}

	/** Which of their people has the {@code nth} place of a town ("world.cx.cz.n"), {@code before} others having had it: each name once round the houses. */
	static int who(String place, int nth, int before) {
		// (by the town, not the place: a place's number is the end of its name, and came out of the sum again)
		return Math.floorMod(place.substring(0, place.lastIndexOf('.')).hashCode(), 8) + before * 3 + nth;
	}

	private static boolean comes(ServerLevel level, OuterPeople people, OuterTowns.Spot spot, String place, int nth) {
		if (!level.isLoaded(spot.at()) || !level.areEntitiesLoaded(ChunkPos.containing(spot.at()).pack())) {
			return false;
		}
		Long when = level.getAttachedOrElse(FELL, Map.of()).get(place);
		if (when != null) {
			if (level.getGameTime() - when < DAYS * DAY) {
				return false;
			}
			Map<String, Long> fell = new HashMap<>(level.getAttachedOrElse(FELL, Map.of()));
			fell.remove(place);
			level.setAttached(FELL, Map.copyOf(fell));
			Map<String, Integer> before = new HashMap<>(level.getAttachedOrElse(BEFORE, Map.of()));
			before.merge(place, 1, Integer::sum);
			level.setAttached(BEFORE, Map.copyOf(before));
		}
		OuterFolk folk = OuterFolk.TYPE.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return false;
		}
		// (the same one every time, till somebody else has the place)
		int who = who(place, nth, level.getAttachedOrElse(BEFORE, Map.of()).getOrDefault(place, 0));
		folk.be(people, who, spot.does(), place, Component.literal(people.name(who)));
		folk.snapTo(Vec3.atBottomCenterOf(spot.at()), level.getRandom().nextFloat() * 360.0F, 0.0F);
		folk.setHomeTo(spot.at(), STRAYS);
		folk.setPersistenceRequired();
		ABOUT.put(place, folk);
		return level.addFreshEntity(folk);
	}
}
