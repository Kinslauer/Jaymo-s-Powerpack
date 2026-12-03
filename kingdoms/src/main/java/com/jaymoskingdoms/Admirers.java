package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Followers and admirers (Andy's pick E8, 2026-12-03, after Fable II: "admirers trail after you and Follow me leads anyone
 * who likes you"). Someone who loves you ({@link #LOVES} hearts) or is smitten (finds you {@link #SMITTEN} attractive,
 * {@link Opinions}) now and then falls in behind you about town; the Follow me expression ({@link #followMe}) asks anyone
 * who likes you enough ({@link #LIKES} hearts, or attractive at {@link Opinions#ATTRACTIVE_AT}) to come along. Andy's
 * answer: up to {@link #MOST} at once, for half a day or until you're {@link #HOME_REACH} blocks from where they live
 * (where they fell in); each brings you one small gift on the way.
 */
public final class Admirers {
	static final int MOST = 3;
	static final long LASTS = 12000L;
	static final double HOME_REACH = 64.0, LOST = 40.0, NOTICE = 16.0;
	/** Hearts at which someone loves you; at which they like you enough to come when asked. */
	static final int LOVES = 75, LIKES = 25;
	/** Found this attractive: smitten. */
	static final int SMITTEN = 60;
	/** One in this many checks (every {@link #CHECK} ticks) that someone who loves you falls in behind you. */
	static final int FALL_IN_ODDS = 30, CHECK = 200;
	/** A gift comes after this many ticks of following, and up to this many more. */
	static final int GIFT_AFTER = 1200, GIFT_SPREAD = 2400;
	static final int LINES = 3;

	private static final class Follow {
		final UUID player;
		final BlockPos home;
		final long until;
		final long giftAt;
		boolean gifted;

		Follow(UUID player, BlockPos home, long until, long giftAt) {
			this.player = player;
			this.home = home;
			this.until = until;
			this.giftAt = giftAt;
		}
	}

	/** Follower → their following. Not kept (a restart sends them home). */
	private static final Map<UUID, Follow> FOLLOWING = new HashMap<>();

	private Admirers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Admirers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FOLLOWING.clear());
	}

	/** How many follow {@code player} now. */
	static int count(ServerPlayer player) {
		int n = 0;
		for (Follow f : FOLLOWING.values()) {
			if (f.player.equals(player.getUUID())) {
				n++;
			}
		}
		return n;
	}

	/** {@code who} is following someone. */
	static boolean following(Mob who) {
		return FOLLOWING.containsKey(who.getUUID());
	}

	/** Follow me: those in {@code crowd} who like {@code player} enough come along, nearest first, while there's room. */
	static void followMe(ServerPlayer player, List<Mob> crowd) {
		List<Villager> willing = new ArrayList<>();
		for (Mob m : crowd) {
			if (m instanceof Villager v && fit(v, player) && (hearts(v, player) >= LIKES || Opinions.allure(v, player) >= Opinions.ATTRACTIVE_AT)) {
				willing.add(v);
			}
		}
		willing.sort(Comparator.comparingDouble(v -> v.distanceToSqr(player)));
		ServerLevel level = player.level();
		for (Villager v : willing) {
			if (count(player) >= MOST) {
				return;
			}
			start(level, player, v, "come");
		}
	}

	private static int hearts(Villager v, ServerPlayer player) {
		return McaCompat.isMca(v) ? McaCompat.heartsOf(v, player) : 0;
	}

	/** {@code v} may follow {@code player}: grown, free, not their family (who walk hand in hand instead), not already following. */
	private static boolean fit(Villager v, ServerPlayer player) {
		return v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !FOLLOWING.containsKey(v.getUUID()) && !HandInHand.held(v)
			&& !TalkBusy.occupied(v) && !McaCompat.family(v, player) && !Hails.foe(v, player);
	}

	private static void start(ServerLevel level, ServerPlayer player, Villager v, String why) {
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		FOLLOWING.put(v.getUUID(), new Follow(player.getUUID(), v.blockPosition(), now + LASTS, now + GIFT_AFTER + random.nextInt(GIFT_SPREAD)));
		Speech.say(level, v, Component.translatable("admirer.jaymoskingdoms." + why + "." + random.nextInt(LINES)), Speech.WHITE, NOTICE);
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 10L == 0L) {
			for (Iterator<Map.Entry<UUID, Follow>> it = FOLLOWING.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Follow> e = it.next();
				Follow f = e.getValue();
				ServerPlayer player = server.getPlayerList().getPlayer(f.player);
				if (player == null || !(player.level().getEntity(e.getKey()) instanceof Villager v) || !v.isAlive()) {
					it.remove();
					continue;
				}
				ServerLevel level = player.level();
				boolean far = v.distanceTo(player) > LOST || player.blockPosition().distSqr(f.home) > HOME_REACH * HOME_REACH;
				if (level.getGameTime() >= f.until || far || player.isSleeping() || !player.isAlive() || Downed.isDowned(v) || v.isSleeping()) {
					it.remove();
					v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					Speech.say(level, v, Component.translatable("admirer.jaymoskingdoms.leave." + level.getRandom().nextInt(LINES)), Speech.WHITE, NOTICE);
					continue;
				}
				if (HandInHand.held(v)) {
					// (walking hand in hand with you now: HandInHand leads)
					continue;
				}
				// a step or two behind
				v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(player, false), 0.6F, 2));
				v.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), 40L);
				if (!f.gifted && level.getGameTime() >= f.giftAt && v.distanceTo(player) < 4.0F) {
					f.gifted = true;
					give(level, player, v);
				}
			}
		}
		if (now % CHECK != 0L) {
			return;
		}
		// now and then someone who loves you falls in behind you
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			if (count(player) >= MOST || player.isSpectator() || Theft.lawAt(level, player.blockPosition()) == null) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NOTICE),
				v -> fit(v, player) && v.hasLineOfSight(player))) {
				if ((hearts(v, player) >= LOVES || Opinions.allure(v, player) >= SMITTEN) && level.getRandom().nextInt(FALL_IN_ODDS) == 0) {
					start(level, player, v, "start");
					break;
				}
			}
		}
	}

	/** One small gift: a flower, something sweet, a bit of food. */
	private static void give(ServerLevel level, ServerPlayer player, Villager v) {
		RandomSource random = level.getRandom();
		ItemStack gift = new ItemStack(switch (random.nextInt(5)) {
			case 0 -> Items.POPPY;
			case 1 -> Items.DANDELION;
			case 2 -> Items.COOKIE;
			case 3 -> Items.APPLE;
			default -> Items.SWEET_BERRIES;
		});
		if (!player.getInventory().add(gift)) {
			player.spawnAtLocation(player.level(), gift);
		}
		Speech.say(level, v, Component.translatable("admirer.jaymoskingdoms.gift." + random.nextInt(LINES)), Speech.WHITE, NOTICE);
	}
}
