package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Quiet One learns you (Andy, 2026-12-08, spirit-stands pick f3: "each kind of foe it has met hurts you a little less, then
 * it parries them, then counters; nobody is told"). While it is out, every blow a kind of foe (a zombie, a skeleton, a
 * player...) lands on its keeper is one more it has met ({@link #LEARNED}, saved, kept through death). Nothing says so; it
 * only shows.
 * <ul>
 * <li>From {@link #KNOWS} blows of a kind, that kind hurts {@link #KNOWN_HURT} as much.</li>
 * <li>From {@link #PARRIES}, now and then ({@link #PARRY_CHANCE}, one in {@link #PARRY_REST} ticks at most) it turns a blow of
 * that kind whole.</li>
 * <li>From {@link #COUNTERS}, a turned blow is answered with a cut ({@link #COUNTER_DAMAGE} at its level).</li>
 * </ul>
 */
public final class QuietLearning {
	static final int KNOWS = 8, PARRIES = 20, COUNTERS = 40;
	static final float KNOWN_HURT = 0.85F, PARRY_CHANCE = 0.3F, COUNTER_DAMAGE = 5.0F;
	static final int PARRY_REST = 60;
	/** The most it counts of one kind (no need to go past where it counters). */
	static final int MOST = COUNTERS;

	/** Blows met, by the kind of foe (its entity type's id); saved, kept through death. */
	public static final AttachmentType<Map<String, Integer>> LEARNED = AttachmentRegistry.create(JaymosKingdoms.id("quiet_learned"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** Game time each keeper's next parry may come. */
	private static final Map<UUID, Long> NEXT_PARRY = new HashMap<>();

	private QuietLearning() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("quiet one's learning: {}", LEARNED);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && parry(player, source, amount)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0.0F) {
				met(player, source);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> NEXT_PARRY.clear());
	}

	static void forget(UUID id) {
		NEXT_PARRY.remove(id);
	}

	/** Whether {@code e}'s spirit is the Quiet One, out, and itself (not the Grue's). */
	private static boolean quiet(LivingEntity e) {
		SpiritState state = Spirits.state(e);
		return state != null && state.out() && state.kind() == Spirits.QUIET && !Grue.born(state) && !Grue.taken(e);
	}

	/** The kind of {@code source}'s attacker, or null when there is none to learn. */
	private static @Nullable String kind(LivingEntity self, DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity by) || by == self) {
			return null;
		}
		return BuiltInRegistries.ENTITY_TYPE.getKey(by.getType()).toString();
	}

	private static int met(LivingEntity self, String kind) {
		Map<String, Integer> learned = self.getAttached(LEARNED);
		return learned == null ? 0 : learned.getOrDefault(kind, 0);
	}

	private static void met(ServerPlayer player, DamageSource source) {
		if (!quiet(player)) {
			return;
		}
		String kind = kind(player, source);
		if (kind == null) {
			return;
		}
		Map<String, Integer> learned = new HashMap<>(player.getAttachedOrElse(LEARNED, Map.of()));
		int n = learned.getOrDefault(kind, 0);
		if (n < MOST) {
			learned.put(kind, n + 1);
			player.setAttached(LEARNED, learned);
		}
	}

	/** What a blow on {@code self} is multiplied by: less for a kind of foe the Quiet One knows. */
	static float hurtTimes(LivingEntity self, DamageSource source) {
		if (!(self instanceof ServerPlayer) || !quiet(self)) {
			return 1.0F;
		}
		String kind = kind(self, source);
		return kind != null && met(self, kind) >= KNOWS ? KNOWN_HURT : 1.0F;
	}

	/** A blow on {@code player}: the Quiet One may turn it (and answer it). True when it did. */
	private static boolean parry(ServerPlayer player, DamageSource source, float amount) {
		if (amount <= 0.0F || !quiet(player) || SpiritStance.strikesSpirit(source) || SpiritStance.broken(player)) {
			return false;
		}
		String kind = kind(player, source);
		if (kind == null || !(source.getEntity() instanceof LivingEntity by)) {
			return false;
		}
		int n = met(player, kind);
		long now = player.level().getGameTime();
		if (n < PARRIES || now < NEXT_PARRY.getOrDefault(player.getUUID(), 0L) || player.getRandom().nextFloat() >= PARRY_CHANCE) {
			return false;
		}
		NEXT_PARRY.put(player.getUUID(), now + PARRY_REST);
		ServerLevel level = (ServerLevel)player.level();
		Spirits.show(player, Poses.PARRY);
		Vec3 at = player.position().add(by.position()).scale(0.5).add(0.0, 1.0, 0.0);
		com.jaymoskingdoms.Fx.burst(level, at.x, at.y, at.z, Spirits.of(Spirits.QUIET).color() & 0xFFFFFF, 0.6F, 8, 0.2, 0.2, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.8F, 0.6F);
		if (n >= COUNTERS && by.isAlive() && by.distanceTo(player) <= 5.0F && SpiritFoes.foe(player, by, true)) {
			SpiritState state = Spirits.state(player);
			by.setInvulnerableTime(0);
			SpiritFoes.strike(level, player, by, COUNTER_DAMAGE * (state == null ? 1.0F : Spirits.damageScale(state)));
			Spirits.show(player, Poses.SWORD, player.distanceTo(by));
			level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.3F);
		}
		player.setInvulnerableTime(10);
		return true;
	}
}
