package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Visceral pick (2026-12-01): "a limb hangs by a strip before it comes off". A blade's cut on an arm or a leg that
 * comes close to taking it off ({@link Dismember#severOnOverkill}: the roll missed, but by less than {@link #NEAR}) leaves
 * it hanging from the joint by a strip: limp, dangling, no use to the hand. The next blade's cut on it takes it off without
 * a roll, and if none does, it tears off by itself after {@link #TEAR_TICKS}. Synced ({@link #HANGING}), so every client
 * draws it hanging (the client's {@code HangingLimbPose}).
 */
public final class HangingLimbs {
	/** A missed sever roll within this many times its chance leaves the limb hanging. */
	static final float NEAR = 1.8F;
	/** A hanging limb tears off by itself after this long (ticks). */
	public static final int TEAR_TICKS = 600;
	/** The hanging limbs ({@link Dismember} bits). Synced to all, not saved: a reload tears nothing off and hangs nothing. */
	public static final AttachmentType<Integer> HANGING = AttachmentRegistry.create(JaymosPowers.id("hanging_limbs"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Body → game time its oldest hanging limb tears off. */
	private static final Map<LivingEntity, Long> TEARS = new WeakHashMap<>();

	private HangingLimbs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(HangingLimbs::tick);
	}

	/** The limbs hanging on {@code entity} (bits). */
	public static int hanging(LivingEntity entity) {
		Integer mask = entity.getAttached(HANGING);
		return mask == null ? 0 : mask;
	}

	/** Whether {@code part} hangs on {@code entity}. */
	public static boolean hangs(LivingEntity entity, int part) {
		return (hanging(entity) & part) != 0;
	}

	/** {@code part} (an arm or leg) is cut almost through by {@code by}: it hangs. */
	static void hang(ServerLevel level, LivingEntity target, int part, @Nullable LivingEntity by) {
		if (!target.isAlive() || (part & (Dismember.ARMS | Dismember.LEGS)) == 0 || (Dismember.missing(target) & part) != 0 || hangs(target, part)) {
			return;
		}
		target.setAttached(HANGING, hanging(target) | part);
		TEARS.putIfAbsent(target, level.getGameTime() + TEAR_TICKS);
		if ((part & Dismember.ARMS) != 0) {
			Dismember.emptyHand(level, target, part);
		}
		Vec3 at = Dismember.stump(target, part);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 0.8F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 0.9F, 0.6F);
		BladeBlood.blunt(target, 10.0F);
	}

	/** {@code part} is no longer hanging (it came off, or was healed). */
	public static void clear(LivingEntity target, int part) {
		int mask = hanging(target) & ~part;
		if (mask == 0) {
			target.removeAttached(HANGING);
			TEARS.remove(target);
		} else {
			target.setAttached(HANGING, mask);
		}
	}

	private static void tick(MinecraftServer server) {
		if (TEARS.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<LivingEntity, Long>> it = TEARS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Long> entry = it.next();
			LivingEntity body = entry.getKey();
			if (body == null || body.isRemoved() || !body.isAlive()) {
				it.remove();
				continue;
			}
			int mask = hanging(body) & ~Dismember.missing(body);
			if (mask == 0) {
				body.removeAttached(HANGING);
				it.remove();
				continue;
			}
			if (body.level().getGameTime() < entry.getValue()) {
				continue;
			}
			// the strip gives: the first hanging limb tears off; the next has its own while
			int part = Integer.lowestOneBit(mask);
			it.remove();
			clear(body, part);
			Dismember.sever(body, part, null);
			if (hanging(body) != 0) {
				TEARS.put(body, body.level().getGameTime() + TEAR_TICKS);
			}
			return;
		}
	}
}
