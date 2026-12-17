package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.combat.Fighting;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bayonet musket's string when it's empty (Andy, 2026-12-09: "adapt it to the combat mode strings when empty and
 * locked"). With one of our bayonet muskets in hand, unloaded, in combat mode with a lock-on, each blow of the
 * 4-hit string is a move of the musket and its blade: a thrust, a butt-stroke across the head that dazes, a second
 * thrust, and for the fourth the run-through, a deep lunge that opens a bleeding wound and throws the foe back. The blow
 * strikes for its blade's metal ({@link #HIT}: WeaponMod's own knife damage), times the move's share ({@link #SHARE}).
 * <p>
 * The swinger sees the gun's own first-person clip (TaCZ's melee states, sent as {@link Stab} and played by
 * {@code client.armory.BayonetClient}); everyone else sees a two-handed Better Combat swing. Out of the string (no lock,
 * or a round in the barrel) the musket is TaCZ's: the melee key thrusts, the click fires, and an empty click thrusts too
 * ({@code BayonetClient}).
 */
public final class BayonetClash {
	/** Server to the swinger: play the gun's first-person melee state {@code state} (TaCZ's {@code bayonet_push}, {@code bayonet_stock}, {@code bayonet_muzzle}). */
	public record Stab(String state) implements CustomPacketPayload {
		public static final Type<Stab> TYPE = new Type<>(JaymosPowers.id("bayonet_stab"));
		public static final StreamCodec<ByteBuf, Stab> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Stab::state, Stab::new);

		@Override
		public Type<Stab> type() {
			return TYPE;
		}
	}

	/** A blade's blow by metal: WeaponMod's knife of that metal in hand (3 + the metal's bonus + 1). */
	static final Map<String, Float> HIT = Map.of("wood", 4.0F, "stone", 5.0F, "copper", 5.0F, "iron", 6.0F, "gold", 4.0F,
		"diamond", 7.0F, "netherite", 8.0F);
	/** Each move's share of the blade's blow: thrust, butt-stroke, thrust, run-through. */
	static final float[] SHARE = {1.0F, 0.8F, 1.0F, 1.5F};
	/** A held (heavy) blow strikes this much harder. */
	static final float HELD_SHARE = 1.4F;
	/** How long the butt-stroke dazes (ticks). */
	static final int BUTT_DAZE = 30;
	/** How hard the butt-stroke and the run-through throw the foe back. */
	static final double BUTT_KNOCK = 0.5, RUN_KNOCK = 1.1;
	/** How far the string's moves reach (blocks), for the swing's warning. */
	static final double REACH = 3.5;

	/** The move each player's blow under way is (0 thrust, 1 butt-stroke, 2 thrust, 3 run-through). */
	private static final Map<UUID, Integer> MOVE = new HashMap<>();

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			ItemStack held = player.getMainHandItem();
			if (!empty(held) || com.jaymospowers.core.LockOn.target(player) == null) {
				MOVE.remove(player.getUUID());
				return Fighting.NOT_OURS;
			}
			// (steered by a movement key, combat.strings.Steer: W and S thrust, A and D the butt-stroke across)
			int keyed = blow.fourth() ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			int move = blow.fourth() ? 3 : switch (keyed) {
				case com.jaymospowers.combat.strings.Steer.W -> 0;
				case com.jaymospowers.combat.strings.Steer.A, com.jaymospowers.combat.strings.Steer.D -> 1;
				case com.jaymospowers.combat.strings.Steer.S -> 2;
				default -> Math.floorMod(Fighting.blowNumber(player) - 1, 3);
			};
			MOVE.put(player.getUUID(), move);
			com.jaymospowers.combat.moves.MoveData.thrown(player, "bayonet_musket", move);
			String gun = TaczGuns.gunId(held);
			switch (move) {
				case 1 -> {
					send(player, "bayonet_stock");
					TaczGuns.gunSound(player, gun, "melee_stock", 16, 1.0F, 1.0F);
					com.jaymospowers.compat.BetterCombatClash.play(player, "bettercombat:two_handed_slash_horizontal_left", blow.impact(), REACH);
				}
				case 3 -> {
					send(player, "bayonet_muzzle");
					TaczGuns.gunSound(player, gun, "melee_bayonet", 16, 1.0F, 0.85F);
					com.jaymospowers.compat.BetterCombatClash.play(player, "bettercombat:spear_stab", blow.impact(), REACH);
				}
				default -> {
					send(player, "bayonet_push");
					TaczGuns.gunSound(player, gun, "melee_push", 16, 1.0F, 1.0F);
					com.jaymospowers.compat.BetterCombatClash.play(player, "bettercombat:two_handed_stab_right", blow.impact(), REACH);
				}
			}
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			MOVE.remove(player.getUUID());
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			String metal = TaczFlintlocks.bayonetMetal(player.getMainHandItem());
			Integer move = MOVE.get(player.getUUID());
			if (metal == null || move == null) {
				return damage;
			}
			float hit = HIT.getOrDefault(metal, 6.0F) * SHARE[move];
			return held ? hit * HELD_SHARE : hit;
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Integer move = MOVE.get(player.getUUID());
			if (move == null) {
				return;
			}
			Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (move == 1) {
				com.jaymospowers.combat.Tempo.daze(target, BUTT_DAZE);
				knock(target, away, BUTT_KNOCK);
			} else if (move == 3) {
				com.jaymospowers.core.wounds.Bleeding.openStruck(target, com.jaymospowers.core.wounds.BodyPart.BODY, false);
				knock(target, away, RUN_KNOCK);
			}
		}
	};

	private BayonetClash() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Stab.TYPE, Stab.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MOVE.remove(handler.player.getUUID()));
	}

	/** One of our bayonet muskets with no round in it. */
	public static boolean empty(ItemStack stack) {
		return TaczFlintlocks.bayonetMetal(stack) != null && TaczGuns.ammo(stack) <= 0;
	}

	private static void send(ServerPlayer player, String state) {
		if (ServerPlayNetworking.canSend(player, Stab.TYPE)) {
			ServerPlayNetworking.send(player, new Stab(state));
		}
	}

	private static void knock(LivingEntity target, @Nullable Vec3 away, double strength) {
		if (away == null || away.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 dir = away.normalize();
		target.push(dir.x * strength, 0.15 * strength, dir.z * strength);
		target.needsSync = true;
	}
}
