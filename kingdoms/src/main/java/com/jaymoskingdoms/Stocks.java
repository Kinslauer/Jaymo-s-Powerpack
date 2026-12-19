package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A village's punishment: the stocks on the green (Andy's pick c7, 2026-12-17: "villages put you in stocks on the green for a
 * few minutes, people stare, throw rotten food, then a fine"). A village has no court room and no whip, so where a realm
 * gives lashes ({@link Hearings#lash}), a village puts you in the stocks by its seat, a minute for every five lashes. You're
 * held there by the neck and wrists (you can't walk off, strike or use anything), the villagers about stop to stare and jeer,
 * and now and then one throws something rotten. When the time is up you're let out, free.
 *
 * <p>Not saved: one who leaves the game in the stocks has served it.
 */
public final class Stocks {
	/** Villagers this near stare; one this near may throw; ticks between throws (least and more). */
	static final double STARE = 16.0, THROW = 10.0;
	static final int THROW_LEAST = 60, THROW_MORE = 60;
	/** Moved this far off the spot, they're put back. */
	static final double HOLD = 0.4;
	/** Jeers (lang {@code stocks.jaymoskingdoms.jeer.<n>}); ticks between them (least and more). */
	static final int JEERS = 4, JEER_LEAST = 100, JEER_MORE = 160;

	private record Pinned(int realm, Vec3 spot, long until) {
	}

	private static final Map<UUID, Pinned> PINNED = new HashMap<>();
	private static final Map<UUID, Long> NEXT_THROW = new HashMap<>(), NEXT_JEER = new HashMap<>();

	private Stocks() {
	}

	/** The server stopped: nobody is in the stocks (else, in singleplayer, the next world opened would hold them at this one's spot). */
	static void clear() {
		PINNED.clear();
		NEXT_THROW.clear();
		NEXT_JEER.clear();
	}

	/** Whether {@code player} is in the stocks just now. */
	static boolean in(Player player) {
		return PINNED.containsKey(player.getUUID());
	}

	/** {@code player} put in {@code f}'s stocks for {@code ticks}. */
	static void put(ServerLevel level, ServerPlayer player, Faction f, long ticks) {
		Vec3 spot = Speakeasy.release(level, f);
		Hearings.frame(level, BlockPos.containing(spot));
		player.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), 180.0F, 0.0F, false);
		player.setDeltaMovement(Vec3.ZERO);
		long now = level.getGameTime();
		PINNED.put(player.getUUID(), new Pinned(f.id(), spot, now + ticks));
		NEXT_THROW.put(player.getUUID(), now + THROW_LEAST);
		NEXT_JEER.put(player.getUUID(), now + 40L);
		level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.6F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.stocks", Math.max(1L, ticks / 1200L), f.name())
			.withStyle(ChatFormatting.GOLD));
	}

	/** Each tick: held on the spot, stared at, jeered, pelted; let out when the time's up. */
	static void tick(ServerLevel level, long now) {
		if (PINNED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Pinned>> it = PINNED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Pinned> e = it.next();
			UUID id = e.getKey();
			Pinned p = e.getValue();
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive() || player.level() != level || now >= p.until()) {
				it.remove();
				NEXT_THROW.remove(id);
				NEXT_JEER.remove(id);
				if (player != null && player.isAlive()) {
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.8F);
					player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.stocks_done").withStyle(ChatFormatting.YELLOW));
				}
				continue;
			}
			if (player.position().distanceTo(p.spot()) > HOLD) {
				player.teleportTo(level, p.spot().x, p.spot().y, p.spot().z, Set.of(), player.getYRot(), player.getXRot(), false);
				player.setDeltaMovement(Vec3.ZERO);
			}
			if (now % 10L != 0L) {
				continue;
			}
			List<Villager> crowd = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(STARE),
				v -> v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && v.hasLineOfSight(player));
			for (Villager v : crowd) {
				v.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			if (crowd.isEmpty()) {
				continue;
			}
			Villager loud = crowd.get(level.getRandom().nextInt(crowd.size()));
			if (now >= NEXT_JEER.getOrDefault(id, 0L)) {
				NEXT_JEER.put(id, now + JEER_LEAST + level.getRandom().nextInt(JEER_MORE));
				Speech.say(level, loud, Component.translatable("stocks.jaymoskingdoms.jeer." + level.getRandom().nextInt(JEERS), Post.nameOf(player)),
					Speech.WHITE, STARE);
			}
			if (now >= NEXT_THROW.getOrDefault(id, 0L)) {
				NEXT_THROW.put(id, now + THROW_LEAST + level.getRandom().nextInt(THROW_MORE));
				Villager thrower = null;
				for (Villager v : crowd) {
					if (v.distanceTo(player) <= THROW) {
						thrower = v;
						break;
					}
				}
				if (thrower != null) {
					Hearings.pelt(level, thrower, player);
					// (rotten food: a moment's queasiness, nothing more)
					player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 60, 0, false, false));
				}
			}
		}
	}
}
