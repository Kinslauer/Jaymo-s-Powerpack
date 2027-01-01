package com.jaymospowers.soulslike;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Calculated Fall (their effect and DetonateGround ability): a leap's landing blasts the ground, the further the fall the
 * wider and harder. Held per player while they're in the air ({@link #leap}), and set off on landing ({@code SoulsFallMixin},
 * which spares them the fall's damage) or at once ({@link #detonate}).
 */
public final class SoulsFall {
	/** A weapon's blast: radius {@code base + spread * min(maxSpread, fall / 10)}, damage {@code min(maxDamage, power + fall * fallDamage)}. */
	public record Blast(float base, float spread, float maxSpread, float launch, float maxLaunch, float maxDamage, float fallDamage,
		float heal, ParticleOptions particle) {
	}

	private record Fall(Blast blast, float power, ItemStack stack, long since, long until) {
	}

	/** Ticks after the leap before a landing counts (they're still on the ground as it starts). */
	static final int LIFT_TICKS = 3;
	/** And after this many, standing there with no fall behind them still counts: till then they may just be far from the server. */
	static final int LIFT_WAIT = 12;
	private static final Map<UUID, Fall> FALLING = new HashMap<>();

	private SoulsFall() {
	}

	/** {@code player} leaps with {@code stack}: their landing, within {@code ticks}, blasts with {@code power}. */
	static void leap(ServerPlayer player, ItemStack stack, Blast blast, float power, int ticks) {
		long now = player.level().getGameTime();
		FALLING.put(player.getUUID(), new Fall(blast, power, stack.copy(), now, now + ticks));
	}

	/** {@code player} landed after falling {@code fall} blocks: whether their leap's blast went off (and the fall hurts nothing). */
	public static boolean landed(ServerPlayer player, float fall) {
		Fall leap = FALLING.get(player.getUUID());
		long now = player.level().getGameTime();
		if (leap == null || now - leap.since() < (fall > 0.0F ? LIFT_TICKS : LIFT_WAIT)) {
			return false;
		}
		FALLING.remove(player.getUUID());
		if (now > leap.until()) {
			return false;
		}
		detonate(player, leap.blast(), leap.power(), fall);
		return true;
	}

	/** The blast around {@code user}, as from a fall of {@code fall} blocks. */
	static void detonate(ServerPlayer user, Blast blast, float power, float fall) {
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}
		float radius = blast.base() + blast.spread() * Math.min(blast.maxSpread(), fall / 10.0F);
		float damage = Math.min(blast.maxDamage(), power + fall * blast.fallDamage());
		AABB box = user.getBoundingBox().inflate(radius);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != user && e.isAlive() && !e.isAlliedTo(user))) {
			if (victim.hurtServer(level, level.damageSources().playerAttack(user), damage)) {
				victim.push(0.0, Math.min(fall * blast.launch(), blast.maxLaunch()), 0.0);
				victim.needsSync = true;
				if (blast.heal() > 0) {
					user.heal(damage * blast.heal());
				}
			}
		}
		level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
		float scale = fall >= 25.0F ? fall / 25.0F : 1.0F;
		int count = Mth.floor(120 * Math.min(scale, 3.0F));
		level.sendParticles(ParticleTypes.EXPLOSION, user.getX(), user.getY(), user.getZ(), 3, radius * 0.3, 0.1, radius * 0.3, 0.0);
		level.sendParticles(blast.particle(), user.getX(), user.getY() + 0.1, user.getZ(), count, radius * 0.4, 0.1, radius * 0.4, 0.15);
	}

	/** Whether {@code player} is in a leap now. */
	static boolean leaping(@Nullable ServerPlayer player) {
		return player != null && FALLING.containsKey(player.getUUID());
	}
}
