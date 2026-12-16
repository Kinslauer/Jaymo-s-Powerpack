package com.jaymospowers.power.nanite.server;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitRules;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/**
 * The suit called on piece by piece (Andy's ask): the helmet, chest, legs and boots each have a key of their own, and
 * each pours on or off by itself, the way the whole suit does. Standing, walking or falling: the boots coming on in a
 * fall fire the jets and catch you (with flight, you fly; without it, the boots brake the fall once and you drop on
 * softly).
 *
 * The gloves are a piece too, and the flight set (Andy: "a seperate boots and gloves that you can call on for just flight
 * and thrusting") calls just the boots and gloves together: called in the air, their jets light at once.
 *
 * The pieces are kept in {@link NanoAttachments#SUIT_PIECES}; the suit is on ({@code suited}) while any piece is. The
 * whole-suit key puts every piece on (or the missing ones, when only some are), and takes them all off.
 */
public final class SuitCall {
	private SuitCall() {
	}

	/** Falling at least this fast (blocks a tick, downwards) and this far counts as a fall to catch. */
	private static final double CATCH_SPEED = -0.35, CATCH_DROP = 2.0;
	/** The boots' brake without flight: the fall slows to this, and can't be braked again for a second. */
	private static final double BRAKE_SPEED = -0.12;
	private static final int BRAKE_GAP = 20;

	private static final Map<UUID, Long> BRAKED = new WeakHashMap<>();

	/** The piece's bit for one of the piece actions, or 0. */
	public static int bitFor(final int action) {
		return switch (action) {
			case NanoPayloads.Action.SUIT_HELMET -> SuitRules.bit(EquipmentSlot.HEAD);
			case NanoPayloads.Action.SUIT_CHEST -> SuitRules.bit(EquipmentSlot.CHEST);
			case NanoPayloads.Action.SUIT_LEGS -> SuitRules.bit(EquipmentSlot.LEGS);
			case NanoPayloads.Action.SUIT_BOOTS -> SuitRules.bit(EquipmentSlot.FEET);
			case NanoPayloads.Action.SUIT_GLOVES -> NanoAttachments.SUIT_GLOVES;
			case NanoPayloads.Action.SUIT_FLIGHT -> NanoAttachments.SUIT_FLIGHT;
			default -> 0;
		};
	}

	/** The whole-suit key: everything on (or the rest on, when only some pieces are), or everything off. */
	static void whole(final ServerPlayer player, final NanoState state) {
		final int pieces = NanoAttachments.suitPieces(player);
		if (state.suited() && pieces == NanoAttachments.SUIT_ALL) {
			NanoServer.setForm(player, state.withSuited(false));
			play(player, NanoSounds.SUIT_DOWN, 0.8F, 1.0F);
			return;
		}
		if (!state.feature(NanoFeatures.SUIT) || player.isSpectator()) {
			return;
		}
		NanoAttachments.setSuitPieces(player, NanoAttachments.SUIT_ALL);
		if (!state.suited()) {
			NanoServer.setForm(player, state.withSuited(true));
		}
		play(player, NanoSounds.SUIT_UP, 0.9F, 1.0F);
		called(player, 0);
		if ((pieces & SuitRules.bit(EquipmentSlot.FEET)) == 0 || !state.suited()) {
			catchFall(player);
		}
	}

	/**
	 * One piece's key (or the flight set's, {@code bit} then holding both its pieces): on if it's off, off if it's on (a set
	 * goes off only when all of it is on, else the rest of it comes on).
	 */
	static void piece(final ServerPlayer player, final NanoState state, final int bit) {
		if (bit == 0) {
			return;
		}
		if (player.isShiftKeyDown() && SuitWork.offer(player, bit)) return;
		final int pieces = state.suited() ? NanoAttachments.suitPieces(player) : 0;
		if ((pieces & bit) == bit) {
			final int left = pieces & ~bit;
			if (left == 0) {
				// the last piece off: the suit is off (the suit key brings it back whole, a piece key just that piece)
				NanoAttachments.setSuitPieces(player, 0);
				NanoServer.setForm(player, state.withSuited(false));
			} else {
				NanoAttachments.setSuitPieces(player, left);
			}
			play(player, NanoSounds.SUIT_DOWN, 0.55F, pitch(bit));
			return;
		}
		if (!state.feature(NanoFeatures.SUIT) || player.isSpectator()) {
			return;
		}
		NanoAttachments.setSuitPieces(player, pieces | bit);
		if (!state.suited()) {
			NanoServer.setForm(player, state.withSuited(true));
		}
		play(player, NanoSounds.SUIT_UP, 0.65F, pitch(bit));
		called(player, bit);
		if (bit == NanoAttachments.SUIT_FLIGHT) {
			lightJets(player);
		} else if ((bit & SuitRules.bit(EquipmentSlot.FEET)) != 0) {
			catchFall(player);
		}
	}

	/**
	 * {@code bits} poured on by Tock, not by a key (Andy's nanite suit pick a4: helmet and chest when its host blacks out): the
	 * pieces missing come on, none come off. False if the suit isn't theirs to call.
	 */
	public static boolean pourOn(final ServerPlayer player, final int bits) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || !state.feature(NanoFeatures.SUIT) || player.isSpectator()) {
			return false;
		}
		final int pieces = state.suited() ? NanoAttachments.suitPieces(player) : 0;
		if ((pieces & bits) == bits) {
			return true;
		}
		NanoAttachments.setSuitPieces(player, pieces | bits);
		if (!state.suited()) {
			NanoServer.setForm(player, state.withSuited(true));
		}
		play(player, NanoSounds.SUIT_UP, 0.7F, 1.1F);
		called(player, bits);
		return true;
	}

	/** The flight set called in the air: the jets light straight away (any fall it catches is forgiven). */
	private static void lightJets(final ServerPlayer player) {
		if (!player.onGround() && NanoAttachments.get(player).feature(NanoFeatures.THRUST)) {
			NanoServer.act(player, NanoPayloads.Action.THRUST);
			if (NanoAttachments.get(player).form() == com.jaymospowers.power.nanite.form.NanoForm.THRUST) {
				player.resetFallDistance();
				return;
			}
		}
		catchFall(player);
	}

	/** Marks the call for everyone's view of the body's reaction, and gives the wearer a small jolt as it locks. */
	private static void called(final ServerPlayer player, final int bit) {
		player.setAttached(NanoAttachments.SUIT_CALL, player.level().getGameTime() * 64L + bit);
		Shakes.send(player, bit == 0 ? 0.6F : 0.3F);
	}

	/** The boots came on in a fall: the jets catch you. */
	private static void catchFall(final ServerPlayer player) {
		final Vec3 motion = player.getDeltaMovement();
		if (player.onGround() || player.isPassenger() || player.getAbilities().flying || player.isInWater() || player.isFallFlying()
			|| motion.y > CATCH_SPEED || player.fallDistance < CATCH_DROP) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (state.feature(NanoFeatures.THRUST)) {
			// with flight: the jets light and you fly, the way a double jump does
			NanoServer.act(player, NanoPayloads.Action.THRUST);
			if (NanoAttachments.get(player).form() == com.jaymospowers.power.nanite.form.NanoForm.THRUST) {
				player.resetFallDistance();
				return;
			}
		}
		final long now = player.level().getGameTime();
		final Long last = BRAKED.get(player.getUUID());
		if (last != null && now - last < BRAKE_GAP) {
			return;
		}
		BRAKED.put(player.getUUID(), now);
		// without flight: one hard burst from the boots, the fall slowed to a drift and forgiven
		player.setDeltaMovement(motion.x * 0.6, BRAKE_SPEED, motion.z * 0.6);
		player.needsSync = true;
		player.syncVelocity = true;
		player.resetFallDistance();
		play(player, NanoSounds.THRUST_START, 0.8F, 1.25F);
	}

	/** The piece's name, for labels and the wheel. */
	public static Component name(final int bit) {
		return switch (bit) {
			case 1 -> Txt.t("power.suit_helmet", "Helmet");
			case 2 -> Txt.t("power.suit_chest", "Chest");
			case 4 -> Txt.t("power.suit_legs", "Legs");
			case NanoAttachments.SUIT_GLOVES -> Txt.t("power.suit_gloves", "Gloves");
			case NanoAttachments.SUIT_FLIGHT -> Txt.t("power.suit_flight", "Flight set");
			default -> Txt.t("power.suit_boots", "Boots");
		};
	}

	/** Each piece sounds a little different: the helmet highest, the boots lowest. */
	private static float pitch(final int bit) {
		return switch (bit) {
			case 1 -> 1.3F;
			case 2 -> 1.0F;
			case 4 -> 0.9F;
			case NanoAttachments.SUIT_GLOVES -> 1.15F;
			case NanoAttachments.SUIT_FLIGHT -> 0.85F;
			default -> 0.8F;
		};
	}

	private static void play(final ServerPlayer player, final net.minecraft.sounds.SoundEvent sound, final float volume, final float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}
}
