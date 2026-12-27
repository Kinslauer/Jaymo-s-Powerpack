package com.jaymospowers.fight;

import com.google.common.collect.MapMaker;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * What a boxer's blows do past the hurt. A <b>counter</b> out of a perfect evade ({@link Evade}) blurs a player's sight and
 * dazes anyone else (never the undead, a boss only {@link #BOSS_DAZE}), once in {@link #AGAIN}. The <b>combo breaker</b>:
 * {@link #BREAKER_HITS} punches landed in a row on a player or a boss throw them clear of the next.
 */
public final class Counters {
	/** The longest a boss is dazed, and how long from one daze to the next (ticks). */
	static final int BOSS_DAZE = 30, AGAIN = 100;
	/** The breaker: punches in a row, the pause that ends a row (ticks), and the shove (blocks a tick). */
	static final int BREAKER_HITS = 6, BREAKER_RESET = 40;
	static final double BREAKER_SHOVE = 0.7, BREAKER_UP = 0.1;

	/** The game time until which a player's sight is blurred (told to them alone, not saved). */
	public static final AttachmentType<Long> BLUR = AttachmentRegistry.create(JaymosPowers.id("boxing_blur"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** When each was last dazed (their own ticks). */
	private static final Map<LivingEntity, Integer> DAZED = new MapMaker().weakKeys().makeMap();

	/** The punches in a row on each: whose, how many, and when the last landed (the struck one's ticks). */
	private record Row(int by, int count, int last) {
	}

	private static final Map<LivingEntity, Row> ROWS = new MapMaker().weakKeys().makeMap();

	private Counters() {
	}

	/** Makes the attachment known before anyone joins. */
	static void init() {
	}

	/** A punch of {@code swing}'s has hurt {@code target}. */
	static void landed(Swing swing, LivingEntity target) {
		if (!target.isAlive()) {
			return;
		}
		if (swing.counter != null && swing.counter.daze > 0) {
			daze(target, swing.counter.daze);
		}
		if (Evade.on && swing.owner instanceof ServerPlayer && (target instanceof Player || Mortality.boss(target))) {
			flurry(swing, target);
		}
	}

	/** {@code target} dazed for {@code ticks}: a player's sight blurs, anyone else is stunned; never the undead, nor again too soon. */
	static void daze(LivingEntity target, int ticks) {
		Integer last = DAZED.get(target);
		if (last != null && target.tickCount - last < AGAIN || target.is(EntityTypeTags.UNDEAD)) {
			return;
		}
		DAZED.put(target, target.tickCount);
		if (target instanceof ServerPlayer player) {
			player.setAttached(BLUR, player.level().getGameTime() + ticks);
		} else {
			DarktideStatus.stun(target, Mortality.boss(target) ? Math.min(BOSS_DAZE, ticks) : ticks);
		}
	}

	private static void flurry(Swing swing, LivingEntity target) {
		Row row = ROWS.get(target);
		int count = row != null && row.by() == swing.owner.getId() && target.tickCount - row.last() <= BREAKER_RESET ? row.count() + 1 : 1;
		if (count < BREAKER_HITS) {
			ROWS.put(target, new Row(swing.owner.getId(), count, target.tickCount));
			return;
		}
		ROWS.remove(target);
		Vec3 away = target.position().subtract(swing.owner.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, swing.owner.getYRot()) : away.normalize();
		double push = 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		target.setDeltaMovement(away.x * BREAKER_SHOVE * push, BREAKER_UP * push, away.z * BREAKER_SHOVE * push);
		target.syncVelocity = true;
		if (target instanceof ServerPlayer player) {
			player.removeAttached(BLUR);
		}
		swing.sound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 1.2F);
	}
}
