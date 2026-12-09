package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Z Fighter beat sheet V1, V3) What Jaymo's Powers needs from MCA for the people of a demon village: three to five of
 * them in each, MCA villagers of no settlement in a look of their own (ash skin, small horns: the client's
 * {@code VillagerLooks}); and one who asked to be taken out, come to live in the nearest town, still ashen. Read by
 * reflection.
 */
public final class DemonFolk {
	/** Ash-skinned and small-horned: a demon village's people, and those of them who left (kept, and synced for the look). */
	public static final AttachmentType<Boolean> ASHEN = AttachmentRegistry.create(JaymosKingdoms.id("demon_ashen"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private DemonFolk() {
	}

	static void register() {
		java.util.Objects.requireNonNull(ASHEN);
	}

	/** {@code e} wears the demon look. */
	public static boolean ashen(Entity e) {
		return Boolean.TRUE.equals(e.getAttached(ASHEN));
	}

	/** The palest and the darkest ash a skin can be (MCA's skin layer is drawn in it, {@code McaVerdantSkinMixin}). */
	static final int PALE_ASH = 0xFF8A8480, DARK_ASH = 0xFF47423F;

	/** {@code e}'s ash skin (no two quite the same, by their UUID), or 0 if they aren't {@link #ashen}. */
	public static int skin(Entity e) {
		if (!ashen(e)) {
			return 0;
		}
		float s = (e.getUUID().getLeastSignificantBits() >>> 40 & 0xFF) / 255.0F;
		return ARGB.color(255, Math.round(Mth.lerp(s, ARGB.red(PALE_ASH), ARGB.red(DARK_ASH))), Math.round(Mth.lerp(s, ARGB.green(PALE_ASH), ARGB.green(DARK_ASH))),
			Math.round(Mth.lerp(s, ARGB.blue(PALE_ASH), ARGB.blue(DARK_ASH))));
	}

	/**
	 * One of a demon village's people at {@code at} facing {@code yaw}: an MCA villager tagged {@link ZFighterFolk#DEMON_TAG},
	 * kept for good, out of MCA's family tree; a child stays a child. Powers walks them. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob one = McaBridge.demon(level, at, yaw, female, child);
		if (one != null) {
			one.setAttached(ASHEN, true);
		}
		return one;
	}

	/** How {@code e} looks (MCA's genes, clothes, hair, gender), to be worn again by {@link #settle}. Empty without MCA. */
	public static CompoundTag look(Entity e) {
		return McaCompat.LOADED ? McaBridge.look(e) : new CompoundTag();
	}

	/**
	 * One who asked to leave a demon village, come to {@code at} in a town: a grown MCA villager named {@code name}, in the
	 * look kept by {@link #look}, still ashen; MCA takes them in as any newcomer. Null without MCA.
	 */
	public static @Nullable LivingEntity settle(ServerLevel level, Vec3 at, String name, CompoundTag look) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob one = McaBridge.settler(level, at, name, look);
		if (one != null) {
			one.setAttached(ASHEN, true);
		}
		return one;
	}
}
