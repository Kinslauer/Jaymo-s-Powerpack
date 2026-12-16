package com.jaymospowers.armory;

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
 * Andy (2026-12-16, pick w11: NPCs whirl and slam the flail, "it should be a single target attack"). Jaymo's Kingdoms' fighters
 * swing Balkon's flail their own way (its {@code MobCombat.flailBlow}: a whirl overhead, then one blow at one foe); this is
 * what everyone near is told of it, so the chain and ball are drawn whirling over the fighter's head and coming down on its foe
 * ({@code client/armory/LashRenderer}), and the flail in its hand is drawn as the bare handle while they are. Only the look: the
 * blow is Kingdoms'. Called by Kingdoms by reflection ({@link #swing}).
 */
public final class NpcFlail {
	/** After the blow lands, the ball lies on the foe (or the ground) this long before the flail hangs as it was. */
	public static final int AFTER_TICKS = 8;

	/** A flail's blow: whirled from {@code from}, down at {@code hitAt} (game times) on entity {@code target}. */
	public record Swing(long from, long hitAt, int target) {
		public static final StreamCodec<ByteBuf, Swing> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Swing::from,
			ByteBufCodecs.VAR_LONG, Swing::hitAt,
			ByteBufCodecs.VAR_INT, Swing::target,
			Swing::new);
	}

	/** The blow under way (synced to everyone near; not saved: a blow lasts a second or two). */
	public static final AttachmentType<Swing> SWING = AttachmentRegistry.create(JaymosPowers.id("npc_flail"),
		builder -> builder.syncWith(Swing.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private NpcFlail() {
	}

	/** Loads the attachment (from {@link Lash#init}, on both sides). */
	static void init() {
	}

	/** (Kingdoms, by reflection) {@code mob} whirls its flail from {@code from} and brings it down on {@code target} at {@code hitAt}. */
	public static void swing(LivingEntity mob, long from, long hitAt, int target) {
		mob.setAttached(SWING, new Swing(from, hitAt, target));
	}

	/** The blow {@code mob} is drawn swinging at game time {@code now}, or null when there's none (or it's long over). */
	public static @Nullable Swing shown(LivingEntity mob, long now) {
		Swing swing = mob.getAttached(SWING);
		return swing != null && now >= swing.from() && now <= swing.hitAt() + AFTER_TICKS ? swing : null;
	}
}
