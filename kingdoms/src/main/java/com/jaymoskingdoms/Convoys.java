package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Armoured convoys (Andy's Black Panther pick C2: its guarded transports, our own carts and code).
 * <ul>
 * <li><b>Plated carts.</b> A raider camp's convoy always plates the cart at its head (the plunder it hauls home), and
 * one crown convoy in {@link #PLATED_ONE_IN} plates its lead cart on the way up to a kingdom (its tribute). A plated
 * cart ({@link Wagon#armoured}) is drawn with iron sheets over its bed, takes {@link #PLATED_HEALTH} to break, and
 * shots ring off it: it is broken up close. Broken, it spills its load as any cart does, and its plating with it:
 * {@link #PLATES} wagon plates, which a smith's blast furnace turns back into iron.</li>
 * <li><b>Ambushes.</b> When a crown convoy with a plated cart comes into the world near a player, now and then
 * ({@link #AMBUSH_CHANCE}, at most once a day for that convoy) a band of pillagers is waiting for it beside the road and
 * falls on its carters and guards. Whoever helps drive them off (lands a blow on one) earns the convoy's thanks once every
 * ambusher is down or dead: the fiefdom and its lord think better of them ({@link #REP_DEFEND}), and the head carter
 * pays them from the tribute ({@link #DEFEND_PAY}). An ambush nobody stays to see out is called off.</li>
 * </ul>
 * Robbing a convoy is {@link Caravans#robbed}'s, as before.
 */
public final class Convoys {
	// ===== the knobs ================================================================================================
	/** One crown convoy in this many plates its lead cart. */
	public static final int PLATED_ONE_IN = 2;
	/** What a plated cart takes to break (an unplated one: {@link Wagon#CART_HEALTH}). */
	public static final float PLATED_HEALTH = 60.0F;
	/** Wagon plates a broken plated cart leaves. */
	public static final int PLATES = 4;
	/** The chance a plated crown convoy is ambushed when it comes near a player, and how long before that convoy can be again (ticks). */
	public static final float AMBUSH_CHANCE = 0.3F;
	public static final long AMBUSH_COOLDOWN = 24000L;
	/** The ambushers: pillagers and vindicators, waiting this far off the road (blocks). */
	public static final int AMBUSH_PILLAGERS = 3, AMBUSH_VINDICATORS = 2;
	public static final double AMBUSH_OFF_ROAD = 18.0;
	/** An ambush is called off after this long (ticks), or once no player is this near it (blocks). */
	public static final long AMBUSH_LONGEST = 6000L;
	public static final double AMBUSH_WATCHED = 96.0;
	/** The thanks: reputation with the convoy's fiefdom and its lord, and what the head carter pays (emeralds' worth). */
	public static final int REP_DEFEND = 25;
	public static final long DEFEND_PAY = 6;
	/** How often ambushes are looked over (ticks). */
	static final int TICK = 20;
	// ================================================================================================================

	static final String AMBUSHER = "jaymoskingdoms.convoy_ambusher";

	public static Item PLATE;

	private static final class Ambush {
		final int caravan, home, lord;
		final UUID carter;
		final BlockPos at;
		final long start;
		final List<UUID> band = new ArrayList<>();
		final Set<UUID> helpers = new HashSet<>();

		Ambush(int caravan, int home, int lord, UUID carter, BlockPos at, long start) {
			this.caravan = caravan;
			this.home = home;
			this.lord = lord;
			this.carter = carter;
			this.at = at;
			this.start = start;
		}
	}

	private static final List<Ambush> AMBUSHES = new ArrayList<>();
	/** When each convoy (by caravan id) may next be ambushed. */
	private static final Map<Integer, Long> NEXT = new HashMap<>();

	private Convoys() {
	}

	static void register() {
		PLATE = Arcana.item("wagon_plate", p -> new Item(p.stacksTo(16)));
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(net.minecraft.world.item.CreativeModeTabs.INGREDIENTS)
			.register(output -> output.accept(PLATE));
		ServerTickEvents.END_SERVER_TICK.register(Convoys::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity.entityTags().contains(AMBUSHER) && source.getEntity() instanceof ServerPlayer player) {
				for (Ambush a : AMBUSHES) {
					if (a.band.contains(entity.getUUID())) {
						a.helpers.add(player.getUUID());
					}
				}
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (stray(entity)) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			AMBUSHES.clear();
			NEXT.clear();
		});
	}

	/** Whether convoy {@code c} plates its lead cart: always a raider camp's, one crown convoy in {@link #PLATED_ONE_IN} going up with its tribute. */
	static boolean plated(Caravans.Caravan c, Faction home, Faction lord) {
		if (c.smuggle() || c.hold() >= 0) {
			return false;
		}
		return home.type() == FactionType.BARBARIAN || !c.back() && lord.type() == FactionType.KINGDOM && Math.floorMod(c.id(), PLATED_ONE_IN) == 0;
	}

	/** A plated cart broke: its plating on the ground with its load. */
	static void plates(ServerLevel level, Wagon wagon) {
		if (PLATE != null) {
			Block.popResource(level, wagon.blockPosition(), new ItemStack(PLATE, PLATES));
		}
		level.playSound(null, wagon.blockPosition(), SoundEvents.ANVIL_DESTROY, SoundSource.NEUTRAL, 0.7F, 1.0F);
	}

	/** From {@link Caravans#appear}: crown convoy {@code c} has come into the world at {@code at}, its plated cart's carter {@code carter}; maybe it's waited for. */
	static void appeared(ServerLevel level, Caravans.Caravan c, Faction home, Faction lord, @Nullable Entity carter, Vec3 at, Vec3 facing) {
		if (carter == null || home.type() == FactionType.BARBARIAN || c.trade() || !plated(c, home, lord)) {
			return;
		}
		long now = level.getGameTime();
		if (now < NEXT.getOrDefault(c.id(), 0L) || level.getRandom().nextFloat() >= AMBUSH_CHANCE) {
			return;
		}
		NEXT.put(c.id(), now + AMBUSH_COOLDOWN);
		// beside the road, a little ahead of the column
		Vec3 side = new Vec3(-facing.z, 0.0, facing.x).scale(level.getRandom().nextBoolean() ? AMBUSH_OFF_ROAD : -AMBUSH_OFF_ROAD);
		Vec3 wait = at.add(side).add(facing.scale(8.0));
		Ambush ambush = new Ambush(c.id(), home.id(), lord.id(), carter.getUUID(), BlockPos.containing(wait), now);
		// (listed before they enter the world, so their loading doesn't take them for strays)
		AMBUSHES.add(ambush);
		for (int i = 0; i < AMBUSH_PILLAGERS + AMBUSH_VINDICATORS; i++) {
			EntityType<? extends Mob> type = i < AMBUSH_PILLAGERS ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR;
			Mob raider = type.create(level, EntitySpawnReason.EVENT);
			if (raider == null) {
				continue;
			}
			BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(wait.add((i % 3 - 1) * 2.0, 0.0, (i / 3) * 2.0)));
			raider.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			raider.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.EVENT, null);
			raider.addTag(AMBUSHER);
			raider.setPersistenceRequired();
			if (carter instanceof LivingEntity victim) {
				raider.setTarget(victim);
			}
			ambush.band.add(raider.getUUID());
			level.addFreshEntity(raider);
		}
		if (ambush.band.isEmpty()) {
			AMBUSHES.remove(ambush);
		} else {
			level.playSound(null, ambush.at, SoundEvents.PILLAGER_CELEBRATE, SoundSource.HOSTILE, 1.2F, 0.8F);
		}
	}

	private static void tick(MinecraftServer server) {
		if (AMBUSHES.isEmpty() || server.getTickCount() % TICK != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		for (Iterator<Ambush> it = AMBUSHES.iterator(); it.hasNext();) {
			Ambush a = it.next();
			List<Mob> standing = new ArrayList<>();
			boolean unseen = false;
			for (UUID id : a.band) {
				Entity e = level.getEntity(id);
				if (e instanceof Mob raider && raider.isAlive() && !Downed.isDowned(raider)) {
					standing.add(raider);
				}
			}
			if (!Raids.playerNear(level, a.at, AMBUSH_WATCHED) || now - a.start > AMBUSH_LONGEST) {
				unseen = true;
			}
			if (standing.isEmpty()) {
				it.remove();
				thank(level, a);
			} else if (unseen) {
				it.remove();
				for (Mob raider : standing) {
					raider.discard();
				}
			} else {
				// (a raider who lost his mark goes for the convoy's head carter again)
				Entity carter = level.getEntity(a.carter);
				for (Mob raider : standing) {
					if (raider.getTarget() == null && carter instanceof LivingEntity victim && victim.isAlive()) {
						raider.setTarget(victim);
					}
				}
			}
		}
	}

	/** Every ambusher is down: the convoy thanks whoever helped. */
	private static void thank(ServerLevel level, Ambush a) {
		MinecraftServer server = level.getServer();
		Faction home = Factions.get(server, a.home), lord = Factions.get(server, a.lord);
		Entity carter = level.getEntity(a.carter);
		for (UUID id : a.helpers) {
			if (!(server.getPlayerList().getPlayer(id) instanceof ServerPlayer player)) {
				continue;
			}
			if (home != null) {
				Reputation.change(player, home, REP_DEFEND);
				Money.pay(player, home, Money.worth(DEFEND_PAY));
			}
			if (lord != null && lord != home) {
				Reputation.change(player, lord, REP_DEFEND);
			}
			if (carter != null && carter.isAlive()) {
				Speech.sayTo(level, carter, player, Component.translatable("speech.jaymoskingdoms.convoy.thanks." + level.getRandom().nextInt(3)), Speech.GOLD);
			}
		}
	}

	/** An ambusher loaded with no ambush to belong to (a restart): sent off. */
	static boolean stray(Entity entity) {
		if (!entity.entityTags().contains(AMBUSHER)) {
			return false;
		}
		for (Ambush a : AMBUSHES) {
			if (a.band.contains(entity.getUUID())) {
				return false;
			}
		}
		return true;
	}
}
