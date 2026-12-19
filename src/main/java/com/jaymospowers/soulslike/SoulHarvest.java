package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Soul Harvest (their SoulHarvestingItem): a soul weapon gathers a soul for each kill (fifty for a boss), and spends them
 * on summons, Kingdoms' soul creatures raised as its wielder's allies ({@link SoulsMagic#summon}). Each player's summons
 * are counted here (fifty at most); gathered back in (the Soul Reaper's ability), the souls they cost come back.
 */
public final class SoulHarvest {
	public static DataComponentType<Integer> SOULS;
	/** Souls for a boss, and the most summons a player may keep. */
	static final int BOSS_SOULS = 50, MOST_SUMMONS = 50;
	/** How long a summon stays (ticks): an hour. */
	static final int SUMMON_LIFE = 72000;
	/** How near summons must be to be gathered back (blocks). */
	static final double GATHER_RANGE = 8.0;

	/** {@code until}: the overworld game time its {@link #SUMMON_LIFE} runs out. */
	private record Summon(UUID id, int cost, long until) {
	}

	private static final Map<UUID, List<Summon>> SUMMONS = new HashMap<>();

	private SoulHarvest() {
	}

	static void init() {
		SOULS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("souls_harvested"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!SUMMONS.isEmpty()) {
				UUID id = entity.getUUID();
				for (List<Summon> list : SUMMONS.values()) {
					list.removeIf(s -> s.id().equals(id));
				}
			}
		});
	}

	static int of(ItemStack stack) {
		return stack.getOrDefault(SOULS, 0);
	}

	static void add(ItemStack stack, int souls) {
		stack.set(SOULS, Math.max(0, of(stack) + souls));
	}

	/** A kill's souls. */
	static void harvest(ServerPlayer player, ItemStack stack, LivingEntity victim) {
		add(stack, victim.is(ConventionalEntityTypeTags.BOSSES) ? BOSS_SOULS : 1);
	}

	/** Whether {@code player} may raise another summon (their living ones counted). */
	static boolean room(ServerPlayer player) {
		return living(player).size() < MOST_SUMMONS;
	}

	private static List<Summon> living(ServerPlayer player) {
		List<Summon> list = SUMMONS.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		if (server != null) {
			// gone only when it dies (init's death hook), is gathered, or its hour is up: one in another dimension or an
			// unloaded chunk still counts toward the cap and can be gathered back once you're near it again
			long now = server.overworld().getGameTime();
			list.removeIf(s -> now >= s.until() || dead(server, s.id()));
		}
		return list;
	}

	/** Whether the summon {@code id} is found dead or removed in a loaded level (not found anywhere: unloaded, so not dead). */
	private static boolean dead(net.minecraft.server.MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity e = level.getEntity(id);
			if (e != null) {
				return e.isRemoved() || !(e instanceof LivingEntity living) || !living.isAlive();
			}
		}
		return false;
	}

	/** Raises {@code kind} for {@code player} at {@code x, y, z}, costing {@code cost} souls if it's gathered back; the summon, or null. */
	static @Nullable Entity summon(ServerPlayer player, String kind, double x, double y, double z, float bonusHealth, float bonusAttack, int cost) {
		if (!room(player)) {
			return null;
		}
		Entity summon = SoulsMagic.summon(player, kind, x, y, z, bonusHealth, bonusAttack, SUMMON_LIFE);
		if (summon != null) {
			living(player).add(new Summon(summon.getUUID(), cost, player.level().getServer().overworld().getGameTime() + SUMMON_LIFE));
		}
		return summon;
	}

	/** Gathers {@code player}'s summons near them back into {@code stack}: their souls come back. Whether any came. */
	static boolean gather(ServerPlayer player, ItemStack stack) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		int souls = 0, count = 0;
		for (Summon s : new ArrayList<>(living(player))) {
			Entity e = level.getEntity(s.id());
			if (e != null && e.distanceTo(player) <= GATHER_RANGE) {
				level.sendParticles(ParticleTypes.SOUL, e.getX(), e.getY() + 1.0, e.getZ(), 20, 0.3, 0.6, 0.3, 0.05);
				e.discard();
				living(player).remove(s);
				souls += s.cost();
				count++;
			}
		}
		living(player);
		if (count == 0) {
			return false;
		}
		if (!player.isCreative()) {
			add(stack, souls);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}
}
