package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Last Hour (Andy's comic story picks, 2026-12-28): in the last of any fall on the Overworld, the smith who built the
 * great gun and the captain who guards it are fighting in front of it. They've been friends since they were boys. The smith
 * has known for days that the gun wasn't enough, and told nobody.
 * <p>
 * Come near and it's played out ({@code story_scenes/last_hour.json}). Get the smith to say it and they go to the gun
 * together, for one great shot; take a side, or walk past, and one of them is dead by the other's hand and the gun is slower
 * for the rest of the fall. If nobody comes, that happens by itself. Whoever is left lives on in the town, and remembers.
 * Once a fall.
 */
final class LastHour {
	// ---- tuning ----
	/** How near the falling world is when they begin (0-1), and when it's too late for anyone to come. */
	static final double FROM = 0.88, TOO_LATE = 0.975;
	/** They're there once a player is this near the gun, and it begins once one is this near them (blocks). */
	private static final double SEEN = 48.0, NEAR = 13.0, TOGETHER = 28.0;
	/** How far from the gun they are, how often this looks (ticks), how often one of them shouts, and how long they take to get to the gun. */
	private static final int OFF = 8, EVERY = 20, SHOUTS_EVERY = 100, SHOUTS = 4, TO_THE_GUN = 120;
	private static final int COLOR = 0xE0A070;
	private static final String KEY = "story.jaymoskingdoms.last_hour.", SMITH = "Harl Dunnock", CAPTAIN = "Josse Amery";

	/** How it stands in this fall: nobody there yet (no hour), {@code out} (the two are at it), {@code loading} (at the gun, till {@code at}), {@code done}. */
	record Hour(String how, String smith, String captain, long at, String by) {
		static final Codec<Hour> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("how").forGetter(Hour::how),
			Codec.STRING.optionalFieldOf("smith", "").forGetter(Hour::smith),
			Codec.STRING.optionalFieldOf("captain", "").forGetter(Hour::captain),
			Codec.LONG.optionalFieldOf("at", 0L).forGetter(Hour::at),
			Codec.STRING.optionalFieldOf("by", "").forGetter(Hour::by)).apply(i, Hour::new));

		Hour now(String how, long at, String by) {
			return new Hour(how, this.smith, this.captain, at, by);
		}
	}

	/** On the overworld: this fall's hour. Saved; gone once nothing is falling. */
	static final AttachmentType<Hour> HOUR = AttachmentRegistry.create(JaymosKingdoms.id("last_hour"), b -> b.persistent(Hour.CODEC));

	private LastHour() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		Hour hour = level.getAttached(HOUR);
		if (!PowersCompat.worldFalling(server)) {
			if (hour != null) {
				// (it's over, one way or the other: whoever's left of them goes on living there)
				level.removeAttached(HOUR);
			}
			return;
		}
		double[] gun = PowersCompat.gunHour(server);
		if (gun == null || gun[3] < FROM || hour != null && hour.how().equals("done")) {
			return;
		}
		BlockPos at = BlockPos.containing(gun[0], gun[1], gun[2]);
		if (hour == null) {
			if (gun[3] < TOO_LATE && level.isLoaded(at) && level.getNearestPlayer(gun[0], gun[1], gun[2], SEEN, false) != null) {
				begin(level, at);
			}
			return;
		}
		if (!level.isLoaded(at)) {
			if (gun[3] >= TOO_LATE && hour.how().equals("out")) {
				// (nobody came. The one who's left is there to be met)
				alone(level, hour);
			}
			return;
		}
		Villager smith = who(level, hour.smith()), captain = who(level, hour.captain());
		if (hour.how().equals("loading")) {
			if (level.getGameTime() >= hour.at()) {
				level.setAttached(HOUR, hour.now("done", 0L, ""));
				UUID by = id(hour.by());
				PowersCompat.gunGreat(server, by == null ? null : server.getPlayerList().getPlayer(by));
			}
			return;
		}
		if (smith == null || captain == null) {
			// (a raider got one of them first: there's nothing left to settle)
			level.setAttached(HOUR, hour.now("done", 0L, ""));
			PowersCompat.gunSlowed(server);
			return;
		}
		if (Staging.held(smith) || Staging.held(captain)) {
			return;
		}
		if (gun[3] >= TOO_LATE) {
			alone(level, hour);
			return;
		}
		at(smith, captain);
		at(captain, smith);
		if (server.getTickCount() % SHOUTS_EVERY == 0) {
			int n = level.getRandom().nextInt(SHOUTS);
			Speech.say(level, n % 2 == 0 ? captain : smith, Component.translatable(KEY + "shout." + n), COLOR, SEEN);
		}
		Vec3 middle = smith.position().add(captain.position()).scale(0.5);
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceTo(middle) < NEAR && StoryScenes.fit(p) && !Menus.asking(p)) {
				play(level, p, middle, smith, captain);
				return;
			}
		}
	}

	/** The two of them in front of the gun. */
	private static void begin(ServerLevel level, BlockPos gun) {
		double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
		BlockPos spot = Construction.standable(level, gun.offset((int)Math.round(Math.cos(turn) * OFF), 0, (int)Math.round(Math.sin(turn) * OFF)), 4);
		Villager smith = McaCompat.talePerson(level, Vec3.atBottomCenterOf(spot), TaleCast.profession("toolsmith"), false, SMITH, false);
		Villager captain = McaCompat.talePerson(level, Vec3.atBottomCenterOf(Construction.standable(level, spot.offset(2, 0, 0), 2)), TaleCast.profession("weaponsmith"), false,
			CAPTAIN, false);
		if (smith == null || captain == null) {
			if (smith != null) {
				McaCompat.vanish(smith);
			}
			return;
		}
		smith.setPersistenceRequired();
		captain.setPersistenceRequired();
		level.setAttached(HOUR, new Hour("out", smith.getUUID().toString(), captain.getUUID().toString(), 0L, ""));
	}

	/** {@code one} keeps at {@code other}, whatever else goes on. */
	private static void at(Mob one, Mob other) {
		one.getLookControl().setLookAt(other);
		if (one.distanceTo(other) > 2.6F) {
			one.getNavigation().moveTo(other, 0.7);
		}
	}

	private static void play(ServerLevel level, ServerPlayer player, Vec3 middle, Villager smith, Villager captain) {
		List<ServerPlayer> watching = new ArrayList<>(List.of(player));
		for (ServerPlayer p : level.players()) {
			if (p != player && watching.size() < 2 && p.distanceTo(player) < TOGETHER && StoryScenes.fit(p)) {
				watching.add(p);
			}
		}
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		cast.put("smith", smith);
		cast.put("captain", captain);
		Vec3 way = middle.subtract(player.position());
		float yaw = way.horizontalDistanceSqr() > 1.0 ? (float)Math.toDegrees(Math.atan2(way.z, way.x)) - 90.0F : player.getYRot();
		StoryScenes.play(watching, "last_hour", middle, yaw, cast, (who, result, finished) -> {
			Hour hour = level.getAttached(HOUR);
			if (finished && hour != null && hour.how().equals("out")) {
				over(level, hour, watching, result);
			}
		});
	}

	/** What came of it: {@code both} (they go to the gun), {@code smith} or {@code captain} (that one was backed, and the other is dead), or {@code walk}. */
	private static void over(ServerLevel level, Hour hour, List<ServerPlayer> players, String result) {
		Villager smith = who(level, hour.smith()), captain = who(level, hour.captain());
		if (smith == null || captain == null) {
			return;
		}
		if (result.equals("both")) {
			level.setAttached(HOUR, hour.now("loading", level.getGameTime() + TO_THE_GUN, players.get(0).getUUID().toString()));
			double[] gun = PowersCompat.gunHour(level.getServer());
			for (Villager v : List.of(smith, captain)) {
				if (gun != null) {
					v.getNavigation().moveTo(gun[0], gun[1], gun[2], 1.0);
				}
				for (ServerPlayer p : players) {
					Recollections.remember(v, p, Recollections.Kind.MADE_PEACE, (v == smith ? captain : smith).getName());
				}
			}
			return;
		}
		boolean smithDies = result.equals("captain") || result.equals("walk") && level.getRandom().nextBoolean();
		Villager left = smithDies ? captain : smith;
		if (result.equals("walk")) {
			for (ServerPlayer p : players) {
				Recollections.remember(left, p, Recollections.Kind.WALKED_BY, (smithDies ? smith : captain).getName());
			}
		}
		dies(level, hour, smithDies ? smith : captain);
	}

	/** Nobody came: one of them, and nobody will ever know which way it might have gone. */
	private static void alone(ServerLevel level, Hour hour) {
		Villager smith = who(level, hour.smith()), captain = who(level, hour.captain());
		dies(level, hour, level.getRandom().nextBoolean() ? smith : captain);
	}

	private static void dies(ServerLevel level, Hour hour, @Nullable Villager who) {
		level.setAttached(HOUR, hour.now("done", 0L, ""));
		if (who != null) {
			who.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
			if (who.isAlive()) {
				who.kill(level);
			}
		}
		PowersCompat.gunSlowed(level.getServer());
	}

	/** {@code e} is one of the two at it by the gun. */
	static boolean has(ServerLevel level, net.minecraft.world.entity.Entity e) {
		Hour hour = level.getAttached(HOUR);
		String id = e.getUUID().toString();
		return hour != null && (hour.smith().equals(id) || hour.captain().equals(id));
	}

	private static @Nullable UUID id(String s) {
		return s.isEmpty() ? null : UUID.fromString(s);
	}

	private static @Nullable Villager who(ServerLevel level, String id) {
		return id(id) instanceof UUID u && level.getEntity(u) instanceof Villager v && v.isAlive() ? v : null;
	}
}
