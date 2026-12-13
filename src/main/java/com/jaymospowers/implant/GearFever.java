package com.jaymospowers.implant;

import java.util.List;

import com.jaymospowers.JaymosPowers;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * Gear fever: what too many parts do to a body. Past {@link Implants#limit} the strain shows as a level, 1 to 3:
 * <ol>
 * <li>a ticking in the ears now and then (a sound only its player hears),</li>
 * <li>and shaky aim (the client nudges the view while {@link #LEVEL} is 2 or more),</li>
 * <li>and now and then an arm implant lashes out at whoever stands nearest, or at its owner when no one does.</li>
 * </ol>
 * Taking a part out lowers the strain. Nothing is said in chat; the fitting menu shows the strain against the limit.
 */
public final class GearFever {
	/** How far over the limit each level starts. */
	public static final int SHAKY_OVER = 3, LASH_OVER = 5;
	/** One in this many checks (each {@link Implants#CHECK_EVERY} ticks) ticks in the ears, at level 1 and up. */
	public static final int TICK_ODDS = 3;
	/** One in this many checks lashes out, at level 3. */
	public static final int LASH_ODDS = 30;
	/** How far a lashing arm reaches, and what it deals (to another, then to its owner). */
	public static final double LASH_REACH = 2.5;
	public static final float LASH_HURT = 4.0F, SELF_HURT = 2.0F;

	/** 0 (none) to 3, synced to its own player for the shaky aim. */
	public static final AttachmentType<Integer> LEVEL = AttachmentRegistry.create(JaymosPowers.id("gear_fever"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private GearFever() {
	}

	/** {@code entity}'s gear fever level, from how far its strain runs past its limit. */
	public static int level(LivingEntity entity) {
		return levelFor(Implants.strain(entity) - Implants.limit(entity));
	}

	/** The level for being {@code over} the limit. */
	public static int levelFor(int over) {
		return over <= 0 ? 0 : over < SHAKY_OVER ? 1 : over < LASH_OVER ? 2 : 3;
	}

	/** Called from {@link Implants}' check for each player: sets the level and plays it out. */
	static void check(ServerPlayer player) {
		int level = player.isCreative() || player.isSpectator() ? 0 : level(player);
		Integer was = player.getAttached(LEVEL);
		if (level == 0) {
			if (was != null) {
				player.removeAttached(LEVEL);
			}
			return;
		}
		if (was == null || was != level) {
			player.setAttached(LEVEL, level);
		}
		RandomSource random = player.getRandom();
		if (random.nextInt(TICK_ODDS) == 0) {
			// a clock ticking somewhere inside: only they hear it
			player.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_HAT, SoundSource.PLAYERS, player.getX(), player.getEyeY(),
				player.getZ(), 0.35F + 0.1F * level, 1.7F + random.nextFloat() * 0.3F, random.nextLong()));
		}
		if (level >= 3 && random.nextInt(LASH_ODDS) == 0) {
			lash(player);
		}
	}

	/** An arm implant jerks: it strikes whoever is nearest, or its owner. Nothing happens without an arm implant. */
	static void lash(ServerPlayer player) {
		ImplantSlot arm = !Implants.in(player, ImplantSlot.RIGHT_ARM).isEmpty() ? ImplantSlot.RIGHT_ARM
			: !Implants.in(player, ImplantSlot.LEFT_ARM).isEmpty() ? ImplantSlot.LEFT_ARM : null;
		if (arm == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		InteractionHand hand = (arm == ImplantSlot.RIGHT_ARM) == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)
			? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		player.swing(hand, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.7F, 1.4F);
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(LASH_REACH),
			e -> e != player && e.isAlive() && !e.isSpectator());
		LivingEntity nearest = null;
		for (LivingEntity e : near) {
			if (nearest == null || e.distanceToSqr(player) < nearest.distanceToSqr(player)) {
				nearest = e;
			}
		}
		if (nearest != null) {
			nearest.hurtServer(level, level.damageSources().playerAttack(player), LASH_HURT);
		} else {
			player.hurtServer(level, level.damageSources().generic(), SELF_HURT);
		}
	}
}
