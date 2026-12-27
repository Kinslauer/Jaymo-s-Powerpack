package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;

/** What a Solmeri's hands are busy with, for everyone to see ({@code client.fight.HandsPose} draws it): one thing, and since when. */
public record Hands(int doing, long since) {
	/** Down for a piece of the ground and up over the head with it; and flinging it. */
	public static final int BOULDER = 0, HURL = 1;
	/** Somebody held out by the throat ({@link NeckGrab}): held, punched, thrown, ridden down and dragged along; and the one held. */
	public static final int NECK = 2, NECK_PUNCH = 3, NECK_THROW = 4, NECK_DIVE = 5, NECK_DRAG = 6, CHOKED = 7;

	private static final StreamCodec<ByteBuf, Hands> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hands::doing, ByteBufCodecs.VAR_LONG, Hands::since, Hands::new);

	/** Not saved; everyone sees it. */
	public static final AttachmentType<Hands> HANDS = AttachmentRegistry.create(JaymosPowers.id("gravitas_hands"),
		builder -> builder.syncWith(CODEC, AttachmentSyncPredicate.all()));

	/**
	 * Called by Jaymo's Kingdoms (reflection): whether {@code body}'s arms are at something seen best standing up (a punch drawn back or
	 * thrown, a boulder overhead, someone held by the neck), so its flight doesn't lay it flat meanwhile. Works on both sides.
	 */
	public static boolean busy(LivingEntity body) {
		return body.hasAttached(ChargedPunch.WIND) || body.hasAttached(HANDS);
	}

	static void set(LivingEntity user, int doing) {
		user.setAttached(HANDS, new Hands(doing, user.level().getGameTime()));
	}

	static void clear(LivingEntity user) {
		user.removeAttached(HANDS);
	}

	/** Whether {@code user}'s hands are at {@code doing} now. */
	static boolean at(LivingEntity user, int doing) {
		Hands hands = user.getAttached(HANDS);
		return hands != null && hands.doing() == doing;
	}
}
