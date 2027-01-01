package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * A stargazer telling the town (Andy's Sky-watchers picks, 2026-12-30). While another world can be seen falling, a stargazer out and about of a
 * night takes a telescope to it and tells whoever's nearest, who mostly doesn't believe a word till it's closing in; and a drawing of what they
 * saw goes up on the town's board.
 */
final class SkyCriers {
	// ---- tuning ----
	private static final int EVERY = 100;
	/** A stargazer near enough to a player to be heard; the neighbour they tell; and how far the talk carries (blocks). */
	private static final double HEARD = 20.0, NEIGHBOUR = 8.0, SPEECH = 16.0;
	/** The same one speaks up once in this long; the neighbour answers after so long; and the telescope is put away after so long (ticks). */
	private static final long AGAIN = 3600L;
	private static final int ANSWERS = 60, PUT_AWAY = 200;
	private static final float CHANCE = 0.25F, BELIEVED = 0.5F;
	static final int LINES = 3;
	private static final String K = "speech.jaymoskingdoms.sky_crier.";

	private static final Map<UUID, Long> SPOKE = new HashMap<>();
	/** The worlds there's a drawing up of. */
	private static final java.util.Set<Integer> PINNED = new java.util.HashSet<>();
	private static boolean started;

	private SkyCriers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SPOKE.clear();
			PINNED.clear();
			started = false;
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		List<SkyWord.Fall> falls = SkyWord.falls(server);
		pin(server, falls);
		if (falls.isEmpty()) {
			SPOKE.clear();
			return;
		}
		SkyWord.Fall fall = falls.stream().filter(SkyWord.Fall::home).findFirst().orElse(falls.get(0));
		if (!level.isDarkOutside() && !(fall.home() && fall.stage() > 1) || level.isRaining()) {
			return;
		}
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || level.getRandom().nextFloat() >= (SkyBelief.believed(server) ? BELIEVED : CHANCE)) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HEARD),
				v -> v.entityTags().contains(StarFolk.STARGAZER) && FirstSkyScene.townsperson(v) && Approaches.free(v) && level.canSeeSky(v.blockPosition().above()))) {
				Long spoke = SPOKE.get(v.getUUID());
				if (spoke == null || now - spoke >= AGAIN) {
					SPOKE.put(v.getUUID(), now);
					tell(level, v, fall);
					return;
				}
			}
		}
	}

	/** {@code gazer} puts a glass to it and tells whoever's by. */
	static void tell(ServerLevel level, Villager gazer, SkyWord.Fall fall) {
		String how = fall.home() ? fall.stage() > 1 ? "near" : "home" : "world";
		look(level, gazer);
		Component words = fall.home() ? Component.translatable(K + how + "." + gazer.getRandom().nextInt(LINES))
			: Component.translatable(K + how + "." + gazer.getRandom().nextInt(LINES), SkyWord.name(fall.target()));
		Speech.say(level, gazer, words, Speech.WHITE, SPEECH);
		Villager neighbour = level.getEntitiesOfClass(Villager.class, gazer.getBoundingBox().inflate(NEIGHBOUR),
			v -> v != gazer && FirstSkyScene.townsperson(v) && Approaches.free(v)).stream().min(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(gazer))).orElse(null);
		// (nobody laughs once one has been over us)
		String answer = !how.equals("near") && SkyBelief.believed(level.getServer()) ? ".believed." : ".answer.";
		if (neighbour != null) {
			neighbour.getLookControl().setLookAt(gazer, 30.0F, 30.0F);
			ErrandScenes.later(level, ANSWERS, () -> {
				if (neighbour.isAlive() && !neighbour.isRemoved() && !neighbour.isSleeping()) {
					neighbour.getLookControl().setLookAt(gazer, 30.0F, 30.0F);
					Speech.say(level, neighbour, Component.translatable(K + how + answer + neighbour.getRandom().nextInt(LINES), SkyWord.name(fall.target())), Speech.WHITE, SPEECH);
				}
			});
		}
	}

	/** A spyglass in their hand for a moment, if it's empty, and their eyes on the sky: the way to it if it's over us. */
	private static void look(ServerLevel level, Villager gazer) {
		gazer.getNavigation().stop();
		double[] way = PowersCompat.skyLook(level.getServer());
		Vec3 to = way == null ? new Vec3(4.0, 10.0, 0.0) : new Vec3(way[0], way[1], way[2]).scale(16.0);
		gazer.getLookControl().setLookAt(gazer.getX() + to.x, gazer.getEyeY() + to.y, gazer.getZ() + to.z);
		// (a spyglass: the telescope stands on legs)
		Item glass = Items.SPYGLASS;
		if (gazer.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
			gazer.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(glass));
			gazer.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
			ErrandScenes.later(level, PUT_AWAY, () -> {
				if (gazer.getItemBySlot(EquipmentSlot.OFFHAND).is(glass)) {
					gazer.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				}
			});
		}
	}

	/** A drawing of each new one goes up on the towns' boards, once. */
	private static void pin(MinecraftServer server, List<SkyWord.Fall> falls) {
		PINNED.removeIf(world -> falls.stream().noneMatch(f -> f.target() == world));
		for (SkyWord.Fall fall : falls) {
			// (one that was falling already as the server started had its drawing then)
			if (PINNED.add(fall.target()) && started) {
				int n = server.overworld().getRandom().nextInt(LINES);
				Post.news(server, fall.home() ? Component.translatable("news.jaymoskingdoms.sky_crier.home." + n)
					: Component.translatable("news.jaymoskingdoms.sky_crier.world." + n, SkyWord.name(fall.target())));
			}
		}
		started = true;
	}
}
