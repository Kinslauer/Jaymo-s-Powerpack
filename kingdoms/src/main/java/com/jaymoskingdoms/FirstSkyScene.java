package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The first time a falling world shows in the Overworld's sky for a player (Andy's pick, 2026-12-28: "The first time a
 * world shows in the sky, a short scene: people stop in the street, somebody points, and you look up").
 * <p>
 * Runs once per player when they are on foot under open sky in the Overworld near townsfolk while an incursion hangs
 * overhead, using the cutscene engine ({@link StoryScenes}, {@code data/jaymoskingdoms/story_scenes/first_incursion.json})
 * oriented directly toward the falling world in the sky ({@link PowersCompat#skyLook}).
 */
final class FirstSkyScene {
	static final String SCENE = "first_incursion";
	/** How often we check while a world is falling (ticks). */
	private static final int EVERY = 20;
	/** How far off we gather nearby villagers for the street, and a second unseen player to watch along (blocks). */
	private static final double SEARCH = 32.0, TOGETHER = 24.0;

	/** On a player: whether they have already seen their first falling-sky scene. Saved across death. */
	static final AttachmentType<Boolean> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("first_incursion_seen"),
		b -> b.persistent(Codec.BOOL).copyOnDeath());

	private FirstSkyScene() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("first sky scene attachment: {}", SEEN);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
	}

	static boolean seen(ServerPlayer player) {
		return Boolean.TRUE.equals(player.getAttached(SEEN));
	}

	static void markSeen(ServerPlayer player) {
		player.setAttached(SEEN, true);
	}

	/** Horizontal yaw facing along Powers' sky direction vector {@code look}, or {@code fallback} when unavailable. */
	static float skyYaw(double @Nullable [] look, float fallback) {
		if (look == null || look.length < 3) {
			return fallback;
		}
		double flat = look[0] * look[0] + look[2] * look[2];
		return flat > 1.0E-6 ? (float)(Math.toDegrees(Math.atan2(look[2], look[0])) - 90.0) : fallback;
	}

	private static void tick(MinecraftServer server) {
		if (!PowersCompat.worldFalling(server)) {
			return;
		}
		ServerLevel level = Factions.level(server);
		SkyTalk.Sky sky = SkyTalk.sky(level);
		if (sky == null || !sky.falling()) {
			return;
		}
		double @Nullable [] look = PowersCompat.skyLook(server);
		for (ServerPlayer player : level.players()) {
			if (eligible(level, player) && play(level, player, look, false)) {
				return;
			}
		}
	}

	private static boolean eligible(ServerLevel level, ServerPlayer player) {
		return !seen(player) && player.onGround() && !player.isPassenger() && level.canSeeSky(player.blockPosition().above())
			&& StoryScenes.fit(player) && !Menus.asking(player) && !Crowd.fighting(player);
	}

	/**
	 * Whether {@code v} is one of the ordinary people of a place, up and free to stop in the street: not a bandit, not one of Powers'
	 * characters (a falling world's own people walk about down here too), not downed or in chains.
	 */
	static boolean townsperson(Villager v) {
		return v.isAlive() && !v.isBaby() && McaCompat.isMca(v) && !ZFighterFolk.is(v) && !Outlaws.is(v) && !Downed.isDowned(v) && !Captives.bound(v);
	}

	/** Gathers nearby villagers under open sky and begins the scene; {@code forTest} bypasses client-packet fit checks. */
	static boolean play(ServerLevel level, ServerPlayer player, double @Nullable [] look, boolean forTest) {
		if (seen(player) || StoryScenes.playing(player)) {
			return false;
		}
		List<Villager> locals = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SEARCH),
			v -> townsperson(v) && !Staging.held(v) && v.getTarget() == null && level.canSeeSky(v.blockPosition().above()));
		if (locals.isEmpty()) {
			return false;
		}
		locals.sort(Comparator.comparingDouble(v -> v.distanceToSqr(player)));
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		cast.put("watcher", locals.get(0));
		if (locals.size() > 1) {
			cast.put("neighbour", locals.get(1));
		}
		if (locals.size() > 2) {
			cast.put("passer", locals.get(2));
		}
		List<ServerPlayer> watching = new ArrayList<>(List.of(player));
		for (ServerPlayer other : level.players()) {
			if (other != player && watching.size() < 2 && other.distanceTo(player) < TOGETHER
				&& !seen(other) && !StoryScenes.playing(other) && (forTest || StoryScenes.fit(other) && !Menus.asking(other) && !Crowd.fighting(other))) {
				watching.add(other);
			}
		}
		float yaw = skyYaw(look, player.getYRot());
		Vec3 middle = player.position();
		StoryScenes.Ended ended = (who, result, finished) -> {
			if (finished) {
				for (ServerPlayer p : watching) {
					if (!p.isRemoved()) {
						markSeen(p);
					}
				}
			}
		};
		if (forTest) {
			StoryScenes.Scene scene = StoryScenes.scenes().get(SCENE);
			return scene != null && StoryScenes.begin(scene, watching, middle, yaw, cast, ended);
		}
		return StoryScenes.play(watching, SCENE, middle, yaw, cast, ended);
	}
}
