package com.jaymospowers.core.wounds;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fractures;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Andy's Visceral pick (2026-12-01): "crushed for a while". A big blast, or a crushing blunt blow to the body, that the
 * target lives through leaves it crippled for about a minute ({@link #TICKS}): slow, weak in its swings, and unable to
 * sprint (a mob too: it can't run either). A blast counts at {@link #BLAST_SHARE} of the most health, a blunt blow to the
 * trunk at {@link #BLOW_SHARE}.
 */
public final class Crushed {
	/** How long it lasts (ticks): about a minute. */
	public static final int TICKS = 1200;
	/** A blast taking this share of the most health crushes; a blunt blow to the trunk this share. */
	static final float BLAST_SHARE = 0.3F, BLOW_SHARE = 0.3F;

	private static final Map<LivingEntity, Long> UNTIL = new WeakHashMap<>();

	private Crushed() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(Crushed::afterDamage);
		ServerTickEvents.END_SERVER_TICK.register(Crushed::tick);
	}

	/** Whether {@code entity} is crushed now (no sprinting). */
	public static boolean crushed(LivingEntity entity) {
		Long until = UNTIL.get(entity);
		return until != null && entity.level().getGameTime() < until;
	}

	private static void afterDamage(LivingEntity target, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !target.isAlive() || !(target.level() instanceof ServerLevel level) || Downed.isDowned(target)
			|| target instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return;
		}
		float share = taken / Math.max(1.0F, target.getMaxHealth());
		boolean blast = source.is(DamageTypeTags.IS_EXPLOSION) && share >= BLAST_SHARE;
		boolean blow = !blast && share >= BLOW_SHARE && source.getDirectEntity() instanceof LivingEntity attacker && source.getEntity() == attacker
			&& attacker != target && Fractures.blunt(attacker.getMainHandItem()) && Dismember.aimedPart(attacker, target) == 0;
		if (blast || blow) {
			crush(level, target);
		}
	}

	/** Cripples {@code target} for {@link #TICKS}. */
	public static void crush(ServerLevel level, LivingEntity target) {
		boolean fresh = !crushed(target);
		UNTIL.put(target, level.getGameTime() + TICKS);
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, TICKS, 1, false, false, true));
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, TICKS, 1, false, false, true));
		target.setSprinting(false);
		if (fresh && target instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.crushed").withStyle(ChatFormatting.RED));
		}
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<LivingEntity, Long>> it = UNTIL.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Long> entry = it.next();
			LivingEntity entity = entry.getKey();
			if (entity == null || !entity.isAlive() || entity.level().getGameTime() >= entry.getValue()) {
				it.remove();
				continue;
			}
			if (entity.isSprinting()) {
				entity.setSprinting(false);
			}
		}
	}
}
