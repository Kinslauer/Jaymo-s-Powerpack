package com.jaymospowers.implant;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.combat.Fighting;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Spring blades: three steel blades that spring out of a forearm bracer (Dege's picks, steam town implants). They are
 * a weapon of their own: with the blades in the main hand's arm and that hand empty, in combat mode, each blow of Combo
 * Clash's 4-hit string is a move of the blades ({@link #SET}): a cut, a backhand cut, a cross cut, and for the fourth a
 * thrust through that opens a bleeding wound and throws the foe back. A stealth kill made with them is a dagger's,
 * silent ({@code core.finisher.StealthArms#family(Player)}), and a drop onto someone is a blade's.
 * <p>
 * The blades show out of the bracer while their owner is in combat mode with that hand empty (drawn by
 * {@code client.implant.ImplantLayer}, first person too).
 */
public final class SpringBlades {
	/** Each move's blow: cut, backhand, cross cut, thrust through. */
	static final float[] HIT = {5.0F, 5.0F, 5.5F, 8.0F};
	/** A held (heavy) blow strikes this much harder. */
	static final float HELD_SHARE = 1.4F;
	/** How hard the thrust through throws the foe back. */
	static final double THRUST_KNOCK = 0.8;
	/** How far the moves reach (blocks), for the swing's warning. */
	static final double REACH = 3.0;

	/** The move each player's blow under way is (0 cut, 1 backhand, 2 cross cut, 3 thrust). */
	private static final Map<UUID, Integer> MOVE = new HashMap<>();

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!out(player)) {
				MOVE.remove(player.getUUID());
				return Fighting.NOT_OURS;
			}
			boolean right = player.getMainArm() == HumanoidArm.RIGHT;
			// (steered by a movement key, combat.strings.Steer: W the cross cut, A and D the cut from that side, S the thrust)
			int keyed = blow.fourth() ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			int move = blow.fourth() ? 3 : switch (keyed) {
				case com.jaymospowers.combat.strings.Steer.W -> 2;
				case com.jaymospowers.combat.strings.Steer.A -> right ? 1 : 0;
				case com.jaymospowers.combat.strings.Steer.D -> right ? 0 : 1;
				case com.jaymospowers.combat.strings.Steer.S -> 3;
				default -> Math.floorMod(Fighting.blowNumber(player) - 1, 3);
			};
			MOVE.put(player.getUUID(), move);
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", 11 + move);
			String animation = switch (move) {
				case 1 -> right ? "bettercombat:one_handed_slash_horizontal_left" : "bettercombat:one_handed_slash_horizontal_right";
				case 2 -> "bettercombat:one_handed_slash_switch_blade_right";
				case 3 -> "bettercombat:one_handed_stab";
				default -> right ? "bettercombat:one_handed_slash_horizontal_right" : "bettercombat:one_handed_slash_horizontal_left";
			};
			com.jaymospowers.compat.BetterCombatClash.play(player, animation, blow.impact(), REACH);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS,
				0.6F, move == 3 ? 0.8F : 1.3F + player.getRandom().nextFloat() * 0.2F);
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			MOVE.remove(player.getUUID());
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			Integer move = MOVE.get(player.getUUID());
			if (move == null) {
				return damage;
			}
			// (an S thrust in the string's light places lands as a cut; the run-through is the finisher's)
			int at = move == 3 && variant < Fighting.FOURTH ? 0 : move;
			return held ? HIT[at] * HELD_SHARE : HIT[at];
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Integer move = MOVE.get(player.getUUID());
			if (move == null || !(player.level() instanceof ServerLevel level)) {
				return;
			}
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F);
			if (move == 3 && variant >= Fighting.FOURTH) {
				com.jaymospowers.core.wounds.Bleeding.openStruck(target, com.jaymospowers.core.wounds.BodyPart.BODY, false);
				Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() > 1.0E-4) {
					Vec3 dir = away.normalize();
					target.push(dir.x * THRUST_KNOCK, 0.12, dir.z * THRUST_KNOCK);
					target.needsSync = true;
				}
			}
		}
	};

	private SpringBlades() {
	}

	static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MOVE.remove(handler.player.getUUID()));
	}

	/** The arm slot of {@code player}'s main hand. */
	public static ImplantSlot mainArm(Player player) {
		return player.getMainArm() == HumanoidArm.RIGHT ? ImplantSlot.RIGHT_ARM : ImplantSlot.LEFT_ARM;
	}

	/** Whether {@code player} fights with the blades: fitted in the main hand's arm, and that hand empty. Both sides. */
	public static boolean out(Player player) {
		return player.getMainHandItem().isEmpty() && Implants.shownKind(player, mainArm(player)) == ImplantKind.BLADES;
	}
}
