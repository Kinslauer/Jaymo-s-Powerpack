package com.jaymospowers.combat.strings;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Andy (2026-12-23): "please animate the weapons on a visible swinging arc in front of you, the damage is either instant or
 * unreadably fast right now". The blow of the string under way, told to its thrower's own client alone so the first-person
 * view can draw the blade along it ({@code SwingArcClient}): when it started, when the blade crosses the middle of the
 * view, and its path ({@link SwingPath}: a sweep round from one side, a chop down, a thrust out).
 * <p>
 * The hit lands as the drawn blade crosses the foe (his pick a5): a thrust and a chop as they reach the middle
 * ({@link #hitAt}), a sweep on whoever stands where it passes, the start side {@link #LEAD} ticks before the middle and the far
 * side that much after ({@link StringEngine}).
 */
public final class SwingArc {
	/** A sweep's blade reaches the middle of the view this many ticks after it reaches its start side (half its sweep). */
	public static final int LEAD = SwingPath.SWEEP_TICKS / 2;

	/**
	 * The arc: started at {@code start} (game time), the blade crossing the middle at {@code hitAt}, its {@code shape}
	 * ({@link SwingPath.Shape#ordinal}), the {@code way} a sweep goes round (+1 from your right to your left), and the
	 * {@code side} the weapon is in (+1 the right hand).
	 */
	public record Arc(long start, long hitAt, int shape, int way, int side) {
		static final StreamCodec<ByteBuf, Arc> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Arc::start, ByteBufCodecs.VAR_LONG,
			Arc::hitAt, ByteBufCodecs.VAR_INT, Arc::shape, ByteBufCodecs.VAR_INT, Arc::way, ByteBufCodecs.VAR_INT, Arc::side, Arc::new);

		/** Its path's shape. */
		public SwingPath.Shape path() {
			SwingPath.Shape[] all = SwingPath.Shape.values();
			return all[Math.floorMod(this.shape, all.length)];
		}
	}

	public static final AttachmentType<Arc> ARC = AttachmentRegistry.create(JaymosPowers.id("swing_arc"),
		builder -> builder.syncWith(Arc.CODEC, AttachmentSyncPredicate.targetOnly()));

	private SwingArc() {
	}

	/** Ticks a blow on {@code path} lands before its blade reaches the middle of the view: {@link #LEAD} for a sweep, else none. */
	static int lead(SwingPath.Path path) {
		return path.shape() == SwingPath.Shape.SWEEP ? LEAD : 0;
	}

	/** {@code player}'s blow that started at {@code start} goes on {@code path}, its blade crossing the middle at {@code hitAt}. */
	static void shown(ServerPlayer player, long start, long hitAt, SwingPath.Path path) {
		Arc now = player.getAttached(ARC);
		int side = player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
		if (now != null && now.start() == start && now.hitAt() == hitAt && now.shape() == path.shape().ordinal() && now.way() == path.way()
			&& now.side() == side) {
			return;
		}
		player.setAttached(ARC, new Arc(start, hitAt, path.shape().ordinal(), path.way(), side));
	}

	/** {@code player}'s blow was cut before it came through: no arc to draw. */
	static void cut(ServerPlayer player) {
		if (player.hasAttached(ARC)) {
			player.removeAttached(ARC);
		}
	}
}
