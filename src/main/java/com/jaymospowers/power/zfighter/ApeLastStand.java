package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlastGore;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy's pick from Integrated Superheroes (our own code): a blow that would have downed or killed a Warrior-born throws
 * them into the Great Ape instead, whatever the moon is doing, once a day ({@link #EVERY}). It lasts {@link #TICKS}, then
 * ends as the moon's ape ends (unless a full moon is out to keep it). A wrapped tail tears loose for it; a cut tail can't
 * turn. A Z Fighter steers their ape as ever, and one with no Z Fighter power is the wild ape, berserk.
 *
 * <p>It answers in the default phase of the death check, after the last hold ({@code LastHold}) and beside Kingdoms'
 * Last Stand, and leaves a blast that blows them apart or a blow that halves them alone.
 */
final class ApeLastStand {
	/** How long the rage holds them in the ape whatever the moon (ticks), and how often it can (a day). */
	static final long TICKS = 1200L, EVERY = 24000L;

	/** Game time it last answered. Kept, and kept through death, so dying doesn't give it back. */
	static final AttachmentType<Long> USED = AttachmentRegistry.create(JaymosPowers.id("zfighter_ape_last_stand"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private ApeLastStand() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof ServerPlayer player) || !answer(player, source, amount));
	}

	/** The rage still holds them in the ape (a moonless sky and daylight can't end it yet). */
	static boolean holds(ZFighterPower.Live live, long now) {
		return now < live.lastStandUntil;
	}

	private static boolean answer(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source, float amount) {
		long now = player.level().getGameTime();
		if (ZFighterLineage.of(player) != ZFighterLineage.WARRIOR || ZFighterLineage.tailCut(player) || ZFighterLineage.ape(player)
			|| !Downed.attack(source) || Downed.isDowned(player) || Downed.finishing(player)
			|| now - player.getAttachedOrElse(USED, Long.MIN_VALUE / 2) < EVERY
			|| BlastGore.gibs(player, source, amount) || Dismember.halvable(player, source, amount)) {
			return false;
		}
		ZFighterPower.Live live = ZFighterPower.live(player);
		if (live.apeSize > 0.0F) {
			// still shrinking back from the last one
			return false;
		}
		player.setAttached(USED, now);
		// the rage tears a wrapped tail loose
		player.removeAttached(ZFighterLineage.TAIL_WRAPPED);
		live.lastStandUntil = now + TICKS;
		ZFighterLineage.lastStand(player, live);
		player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.zfighter_ape_last_stand")
			.withStyle(net.minecraft.ChatFormatting.DARK_RED));
		return true;
	}
}
