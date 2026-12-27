package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Broken bones mend tougher (Andy's picks, 2026-12-26: "Each time one breaks and heals it's harder to break again, up to five
 * times"). Every arm, leg or wing that breaks and knits ({@link Breaks#refresh}) takes {@link #HARDER} more to break from then on,
 * its share of the health that much bigger ({@link Wounds#cap}). A sprained foot is no broken bone and learns nothing, and a limb
 * that comes off and grows back starts again.
 */
public final class ToughBones {
	/** How many mendings count, and how much bigger the part's pool is for each. */
	public static final int MOST = 5;
	public static final float HARDER = 0.1F;

	private static final int BITS = 3;
	private static final long ONE = (1L << BITS) - 1L;

	/** How often each part has mended, {@link #BITS} bits a {@link BodyPart}. Saved, kept through death; everyone sees it, as the breaks. */
	public static final AttachmentType<Long> MENDED = AttachmentRegistry.create(JaymosPowers.id("wounds_mended"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath().syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private ToughBones() {
	}

	private static int at(BodyPart part) {
		return part.ordinal() * BITS;
	}

	/** Whether {@code part} has a bone to mend tougher: an arm, a leg, a wing. */
	public static boolean bone(BodyPart part) {
		return !part.vital() && part != BodyPart.LEFT_FOOT && part != BodyPart.RIGHT_FOOT;
	}

	/** How often {@code entity}'s {@code part} has broken and mended, at most {@link #MOST}. Works on both sides. */
	public static int mended(Entity entity, BodyPart part) {
		Long all = entity.getAttached(MENDED);
		return all == null ? 0 : Math.min(MOST, (int)(all >>> at(part) & ONE));
	}

	/** How much bigger {@code part}'s share of the health is for it: 1 for one that never broke. */
	static float factor(LivingEntity entity, BodyPart part) {
		return 1.0F + HARDER * mended(entity, part);
	}

	/** {@code part}'s break has knit; true if it is tougher for it. */
	static boolean knit(LivingEntity entity, BodyPart part) {
		int was = mended(entity, part);
		if (!bone(part) || was >= MOST) {
			return false;
		}
		set(entity, part, was + 1);
		return true;
	}

	/** {@code part} is gone: whatever grows back has never been broken. */
	static void lost(LivingEntity entity, BodyPart part) {
		if (mended(entity, part) > 0) {
			set(entity, part, 0);
		}
	}

	private static void set(LivingEntity entity, BodyPart part, int times) {
		long all = entity.getAttachedOrElse(MENDED, 0L) & ~(ONE << at(part)) | (long)times << at(part);
		if (all == 0L) {
			entity.removeAttached(MENDED);
		} else {
			entity.setAttached(MENDED, all);
		}
	}
}
