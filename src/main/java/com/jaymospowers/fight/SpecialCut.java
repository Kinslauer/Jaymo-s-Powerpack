package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The body at one of the special cuts (Kingdoms' blade and staff forms, which call this by name): the Wheel Cut, the Figure
 * Eight, a hurled blade, the Mill Charge. Kingdoms lands the blows; this only tells everyone which cut a body is at and since
 * when, and {@code client.fight.SpecialCutPose} draws it on a player.
 *
 * @param start when it began (game time)
 * @param kind  which cut
 * @param ticks how long it is drawn
 */
public record SpecialCut(long start, int kind, int ticks) {
	/** Which cut; Kingdoms' {@code PowersCompat} has the same numbers. */
	public static final int WHEEL = 0, EIGHT = 1, HURL = 2, MILL = 4;

	private static final StreamCodec<ByteBuf, SpecialCut> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, SpecialCut::start, ByteBufCodecs.VAR_INT,
		SpecialCut::kind, ByteBufCodecs.VAR_INT, SpecialCut::ticks, SpecialCut::new);

	/** On a body making a special cut; synced to everyone. Not saved. */
	private static final AttachmentType<SpecialCut> CUT = AttachmentRegistry.create(JaymosPowers.id("special_cut"),
		builder -> builder.syncWith(CODEC, AttachmentSyncPredicate.all()));

	/**
	 * {@code body} is drawn making the cut {@code kind} for {@code ticks}, as if it had begun {@code skip} ticks ago (a cut
	 * whose wind-up was skipped goes straight to its blow).
	 */
	public static void cut(LivingEntity body, int kind, int ticks, int skip) {
		body.setAttached(CUT, new SpecialCut(body.level().getGameTime() - skip, kind, ticks));
	}

	/** {@code body}'s special cut is over (stopped short, or interrupted). */
	public static void endCut(LivingEntity body) {
		body.removeAttached(CUT);
	}

	/** The cut {@code body} is at now, or null (both sides). */
	public static @Nullable SpecialCut of(LivingEntity body) {
		SpecialCut cut = body.getAttached(CUT);
		if (cut == null || !body.isAlive()) {
			return null;
		}
		long since = body.level().getGameTime() - cut.start;
		return since >= 0 && since < cut.ticks ? cut : null;
	}
}
