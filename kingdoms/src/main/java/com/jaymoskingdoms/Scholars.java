package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spirits.SpiritTablets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wandering scholar (Andy's tablet pick q1, 2026-12-17: the tablets can be "bought from a wandering scholar"). Now and
 * then, by day, out on the roads, a scholar of the old runes crosses a traveller's way with one of Jung's tablets
 * ({@link SpiritTablets}) in their pack. Speak with them and they offer it for {@link #PRICE} (coin's worth of emeralds);
 * once it's sold they have no other. Like any sage, they'll read a tablet you hold out to them. A scholar is gone again
 * after {@link #LIFE}, as a pilgrim is ({@link Pilgrims}, whose ways these follow).
 */
public final class Scholars {
	/** How often a scholar may turn up (ticks between tries), the chance each try for each player out of town, how long one stays. */
	static final int EVERY = 1200;
	static final float CHANCE = 0.02F;
	static final long LIFE = 24000L;
	/** The least time between scholars for one player (ticks). */
	static final long COOLDOWN = 24000L * 5;
	/** How far from a player a scholar turns up (blocks), and how far from any town the player must be. */
	static final int SPAWN_NEAR = 24, SPAWN_FAR = 40;
	static final double TOWN_RANGE = 96.0;
	/** What the tablet costs (emeralds' worth of coin). */
	static final int PRICE = 18;
	static final String[] NAMES = {"Corvin", "Idra", "Baldric", "Senna", "Peregrin", "Maud", "Anselm", "Ottilie"};

	static final String TAG = "jaymoskingdoms.scholar", SOLD = "jaymoskingdoms.scholar_sold";

	private static final Map<UUID, Long> ABOUT = new HashMap<>();
	private static final Map<UUID, Long> MET = new HashMap<>();

	private Scholars() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				ServerLevel level = Factions.level(server);
				gone(level);
				come(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			MET.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (is(entity) && !ABOUT.containsKey(entity.getUUID())) {
				ABOUT.put(entity.getUUID(), -LIFE);
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !is(entity)
				|| !(entity instanceof Villager scholar) || !(world instanceof ServerLevel level) || player.getItemInHand(hand).is(SpiritTablets.TABLET)) {
				return InteractionResult.PASS;
			}
			offer(level, sp, scholar);
			return InteractionResult.SUCCESS;
		});
	}

	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** The scholar's wares: the tablet while they still have it. */
	static void offer(ServerLevel level, ServerPlayer player, Villager scholar) {
		if (scholar.entityTags().contains(SOLD)) {
			Speech.tell(level, scholar, player, Component.translatable("scholar.jaymoskingdoms.sold_out"), Speech.WHITE);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("scholar.jaymoskingdoms.buy", Money.text(player, Money.worth(PRICE))), Money.canPay(player, Money.worth(PRICE)), p -> {
			if (!scholar.isAlive() || scholar.entityTags().contains(SOLD) || !Money.charge(p, Money.worth(PRICE))) {
				return;
			}
			scholar.addTag(SOLD);
			p.getInventory().placeItemBackInInventory(SpiritTablets.make(level.getRandom()), net.minecraft.util.Prediction.SERVER_ONLY);
			Speech.tell(level, scholar, p, Component.translatable("scholar.jaymoskingdoms.bought"), Speech.WHITE);
		}));
		choices.add(Menus.Choice.of(Component.translatable("scholar.jaymoskingdoms.leave"), p -> {
		}));
		Menus.ask(player, scholar, Component.translatable("scholar.jaymoskingdoms.offer"), choices);
	}

	/** Scholars whose day is over walk out of the world, unseen. */
	private static void gone(ServerLevel level) {
		long now = level.getGameTime();
		for (Iterator<Map.Entry<UUID, Long>> it = ABOUT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			Entity scholar = level.getEntity(e.getKey());
			if (scholar == null) {
				// (its chunk is unloaded: long past its day it's let go, so another can come; if it loads again it's sent off then)
				if (now - e.getValue() > LIFE * 2) {
					it.remove();
				}
				continue;
			}
			if (!scholar.isAlive()) {
				it.remove();
			} else if (now - e.getValue() > LIFE && level.getNearestPlayer(scholar, SPAWN_NEAR) == null) {
				McaCompat.vanish(scholar);
				it.remove();
			}
		}
	}

	/** By day, now and then, a scholar near a player out on the road (one at a time). */
	private static void come(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		if (!level.isBrightOutside() || !ABOUT.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (player.isCreative() || player.isSpectator() || !player.isAlive() || now - MET.getOrDefault(player.getUUID(), -COOLDOWN) < COOLDOWN
				|| random.nextFloat() >= CHANCE || Factions.around(server, level, player.blockPosition(), TOWN_RANGE) != null) {
				continue;
			}
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = SPAWN_NEAR + random.nextInt(SPAWN_FAR - SPAWN_NEAR);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * r, player.getY(), player.getZ() + Math.sin(angle) * r);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			Villager scholar = McaCompat.visitor(level, Vec3.atBottomCenterOf(ground), null, false);
			if (scholar == null) {
				continue;
			}
			scholar.addTag(TAG);
			McaCompat.rename(scholar, NAMES[random.nextInt(NAMES.length)] + " the Scholar");
			ABOUT.put(scholar.getUUID(), now);
			MET.put(player.getUUID(), now);
			JaymosKingdoms.LOGGER.info("A wandering scholar turns up near {}", player.getName().getString());
			return;
		}
	}
}
