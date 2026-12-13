package com.jaymospowers.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.CombatStance;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dege's pick for arm implants ("use: mode"): in combat mode an arm implant takes that hand's click, the hand being
 * empty. The main hand's arm takes the attack click, the off hand's arm takes the use click
 * ({@code client.implant.ArmToolsClient} takes the click and sends {@link Use}). What the click does is the implant's:
 * <ul>
 * <li>Wrist mortar: fires one of the powder bombs you carry (Jaymo's Kingdoms' {@code powder.Explosives#armFire}) from the
 * forearm where you look, every {@link #MORTAR_WAIT} ticks. With none carried it clicks empty.</li>
 * <li>Tuning key: jams the machine, gun, cannon or airship you look at ({@link TuningKey}), every {@link #KEY_WAIT}
 * ticks.</li>
 * <li>Spring blades in the off hand's arm: a backhand cut at whoever is in front within {@link #CUT_REACH}. (In the main
 * hand's arm they are Combo Clash's string instead, {@link SpringBlades}.)</li>
 * </ul>
 */
public final class ArmTools {
	/** Ticks between a wrist mortar's shots. */
	static final int MORTAR_WAIT = 30;
	/** Ticks between turns of a tuning key ({@link TuningKey}), and after one that found nothing to jam. */
	static final int KEY_WAIT = 200, KEY_MISS_WAIT = 20;
	/** Ticks between the off arm's blade cuts, and how far and how hard they cut. */
	static final int CUT_WAIT = 10;
	static final double CUT_REACH = 3.0;
	static final float CUT_HIT = 5.0F;

	/** When each player's arms may next fire (game time), keyed by player and arm. */
	private static final Map<UUID, long[]> READY = new HashMap<>();

	private ArmTools() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, ctx) -> use(ctx.player(), payload.off()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> READY.remove(handler.player.getUUID()));
	}

	/** The arm slot of the main hand ({@code off} false) or the off hand. */
	public static ImplantSlot arm(Player player, boolean off) {
		ImplantSlot main = SpringBlades.mainArm(player);
		return off ? (main == ImplantSlot.RIGHT_ARM ? ImplantSlot.LEFT_ARM : ImplantSlot.RIGHT_ARM) : main;
	}

	/**
	 * The implant that takes that hand's click just now, or null: in combat mode, the hand empty, and one there that has a
	 * click of its own (the main arm's blades are Combo Clash's string, so they aren't). Both sides.
	 */
	public static @Nullable ImplantKind takes(Player player, boolean off) {
		if (!player.isAlive() || player.isSpectator() || !CombatStance.on(player)
			|| !player.getItemInHand(off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND).isEmpty()) {
			return null;
		}
		ImplantKind kind = Implants.shownKind(player, arm(player, off));
		if (kind == ImplantKind.MORTAR || kind == ImplantKind.KEY || off && kind == ImplantKind.BLADES) {
			return kind;
		}
		return null;
	}

	static void use(ServerPlayer player, boolean off) {
		ImplantKind kind = takes(player, off);
		if (kind == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long[] ready = READY.computeIfAbsent(player.getUUID(), k -> new long[2]);
		int which = off ? 1 : 0;
		long now = level.getGameTime();
		if (now < ready[which]) {
			return;
		}
		ImplantSlot slot = arm(player, off);
		InteractionHand hand = off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		switch (kind) {
			case MORTAR -> {
				ready[which] = now + MORTAR_WAIT;
				player.swing(hand, SwingAnimation.DEFAULT, true);
				Vec3 from = Implants.at(player, slot).add(player.getViewVector(1.0F).scale(0.6));
				Object fired = com.jaymospowers.compat.KingdomsCompat.call("powder.Explosives", "armFire",
					new Class<?>[] {ServerPlayer.class, Vec3.class}, false, player, from);
				if (!Boolean.TRUE.equals(fired)) {
					level.playSound(null, from.x, from.y, from.z, SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6F, 1.4F);
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.mortar_empty"));
				}
			}
			case KEY -> {
				player.swing(hand, SwingAnimation.DEFAULT, true);
				ready[which] = now + (TuningKey.turn(player, slot, level) ? KEY_WAIT : KEY_MISS_WAIT);
			}
			case BLADES -> {
				ready[which] = now + CUT_WAIT;
				player.swing(hand, SwingAnimation.DEFAULT, true);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6F, 1.4F);
				LivingEntity target = inFront(player, level);
				if (target != null && target.hurtServer(level, level.damageSources().playerAttack(player), CUT_HIT)) {
					level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F);
				}
			}
			default -> {
			}
		}
	}

	/** The living thing nearest in front of {@code player}'s eyes, within reach, or null. */
	private static @Nullable LivingEntity inFront(ServerPlayer player, ServerLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(CUT_REACH),
			e -> e != player && e.isAlive() && !e.isSpectator())) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double dist = to.length();
			if (dist <= CUT_REACH + e.getBbWidth() * 0.5 && dist > 1.0E-4 && to.scale(1.0 / dist).dot(look) > 0.75 && dist < bestDist
				&& player.hasLineOfSight(e)) {
				best = e;
				bestDist = dist;
			}
		}
		return best;
	}

	/** A click of an arm implant's hand: the off hand's ({@code off}) or the main hand's. */
	public record Use(boolean off) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("implant_arm_use"));
		public static final StreamCodec<ByteBuf, Use> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Use::off, Use::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
