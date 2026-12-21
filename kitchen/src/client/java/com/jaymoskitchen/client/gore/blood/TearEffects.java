/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/TearEffects.java (TearEffects#tear, #cry,
 * #sounds: the moment a part is torn off as a client sees it).
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: told by our own packet (com.jaymoskitchen.blood.Tear) with the body's blood and what it's made of; no burst of
 * drops (Powers and Kitchen already throw the tear's own blood) and no bone shards (both already chip bone), only the bits of
 * flesh (FleshBits); the tearing sound left out where the server already played one; the red flash is a screen flash for the one
 * who lost the part (RedFlash) instead of the body's hurt tint; everything but the jolt and the sounds follows the blood settings.
 */
package com.jaymoskitchen.client.gore.blood;

import com.jaymoskitchen.blood.Tear;
import com.jaymoskitchen.mixin.LivingEntityCryAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The moment a part comes off a body, as this client sees and hears it (Andy's picks, 2026-12-21): the body cries out
 * (its own hurt sound), the joint cracks and tears, and it jolts away from the wound ({@link Jolt}); a body that bleeds throws
 * bits of flesh out of the tear ({@link FleshBits}) and its stump starts to bleed ({@link Heartbeat}), and the one who lost it
 * sees a short red flash ({@link RedFlash}).
 *
 * <p>The blood settings: with blood off, streamer safe on or gore switched off ({@code StreamerSafe}), no bits, bleeding,
 * run or flash; the jolt, the cry and the crack stay, as every other sound of a fight does with blood off.
 */
final class TearEffects {
	/** Wound place and way out, reused: x, y, z, then the way it opens. */
	private static final double[] WOUND = new double[6];

	private TearEffects() {
	}

	/** The server's word ({@link Tear}): a tear, or a stump's heartbeat. */
	static void on(Tear tear) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Entity found = level.getEntity(tear.entity());
		LivingEntity body = found instanceof LivingEntity living ? living : null;
		if (tear.kind() == Tear.BEAT) {
			if (body != null && body.isAlive()) {
				Heartbeat.beat(body, tear.parts(), tear.color(), tear.strength());
			}
			return;
		}
		torn(minecraft, level, body, tear);
	}

	private static void torn(Minecraft minecraft, ClientLevel level, LivingEntity body, Tear tear) {
		int flags = tear.flags();
		boolean flesh = (flags & Tear.FLESH) != 0, bone = (flags & Tear.BONE) != 0;
		boolean blood = flesh && Heartbeat.shown();
		float lean = 0.0F;
		boolean heard = false;
		for (int part = 1; part <= Tear.LEFT_LEG; part <<= 1) {
			if ((tear.parts() & part) == 0) {
				continue;
			}
			if (body != null) {
				Heartbeat.wound(body, part, 1.0F, WOUND);
			} else {
				Heartbeat.wound(tear.x(), tear.y(), tear.z(), tear.yaw() * net.minecraft.util.Mth.DEG_TO_RAD, tear.height(), tear.width(), part, true,
					WOUND);
			}
			if (!heard) {
				// once for the tear, however many parts went
				heard = true;
				sounds(level, body, flags, bone, blood);
			}
			if (blood) {
				double moveX = body == null ? 0.0 : body.getX() - body.xo, moveY = body == null ? 0.0 : body.getY() - body.yo,
					moveZ = body == null ? 0.0 : body.getZ() - body.zo;
				FleshBits.burst(WOUND[0], WOUND[1], WOUND[2], WOUND[3], WOUND[4], WOUND[5], moveX, moveY, moveZ, tear.color(),
					Heartbeat.thin() ? TearTuning.BURST_BITS_REDUCED : TearTuning.BURST_BITS);
			}
			if (flesh && body != null && body.isAlive()) {
				Heartbeat.start(body, part, tear.color());
			}
			// away from a torn arm, towards a lost leg (the body loses its footing there); a head jolts it back only
			if (part != Tear.HEAD) {
				boolean right = part == Tear.RIGHT_ARM || part == Tear.RIGHT_LEG;
				boolean arm = part == Tear.RIGHT_ARM || part == Tear.LEFT_ARM;
				lean += (right ? 1.0F : -1.0F) * (arm ? 1.0F : -0.6F);
			}
		}
		if (body != null) {
			Jolt.start(body, lean);
			if (blood && body == minecraft.player) {
				RedFlash.flash();
			}
		}
	}

	/** The cry, the crack and the tearing, at the first wound. */
	private static void sounds(ClientLevel level, LivingEntity body, int flags, boolean bone, boolean blood) {
		SoundSource source = body != null ? body.getSoundSource() : SoundSource.HOSTILE;
		if ((flags & Tear.CRY) != 0 && body != null && body.isAlive()) {
			SoundEvent cry = cry(body);
			if (cry != null) {
				play(level, cry, source, 1.0F, 0.85F);
			}
		}
		if (bone) {
			play(level, SoundEvents.BONE_BLOCK_BREAK, source, 1.0F, 0.8F);
			play(level, SoundEvents.TURTLE_EGG_CRACK, source, 1.0F, 0.7F);
			return;
		}
		if ((flags & Tear.FLESH) == 0 && (flags & Tear.CRY) == 0) {
			// a machine's part, sparks and torn metal: the server's own sounds are enough
			return;
		}
		play(level, SoundEvents.TURTLE_EGG_CRACK, source, 1.0F, 0.55F);
		if ((flags & Tear.SOUNDED) == 0) {
			if (blood) {
				play(level, SoundEvents.HONEY_BLOCK_BREAK, source, 1.0F, 0.5F);
				play(level, SoundEvents.SLIME_BLOCK_BREAK, source, 0.9F, 0.6F);
			} else {
				play(level, SoundEvents.WOOL_BREAK, source, 1.0F, 0.8F);
			}
		}
	}

	/** The cry {@code body} gives when a part is torn off it: its own hurt sound, a player's for a player. */
	private static SoundEvent cry(LivingEntity body) {
		if (body instanceof Player) {
			return SoundEvents.PLAYER_HURT;
		}
		try {
			SoundEvent own = ((LivingEntityCryAccessor) body).jaymoskitchen$hurtSound(body.damageSources().generic());
			return own != null ? own : SoundEvents.PLAYER_HURT;
		} catch (RuntimeException | LinkageError e) {
			return SoundEvents.PLAYER_HURT;
		}
	}

	private static void play(ClientLevel level, SoundEvent sound, SoundSource source, float volume, float pitch) {
		level.playLocalSound(WOUND[0], WOUND[1], WOUND[2], sound, source, volume, pitch, false);
	}
}
