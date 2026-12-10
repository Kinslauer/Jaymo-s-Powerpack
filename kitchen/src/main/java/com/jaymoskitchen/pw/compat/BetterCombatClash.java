package com.jaymoskitchen.pw.compat;

import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Better Combat's weapon swings in Combo Clash's 4-hit string (Andy, 2026-11-29). With a weapon Better Combat knows in
 * hand (and none of our own weapon sets taking it first: the katana forms, Sword Technique), each blow of the string is
 * one of that weapon's own Better Combat attacks, drawn by Better Combat in first and third person: the first three step
 * through its attacks (all but the last, when it has more than one), and the fourth is its last, its heaviest. Each swing
 * peaks as Combo Clash's blow lands, and the one it's aimed at is warned as for any swing ({@code IncomingBlows}). The
 * attack's damage share applies to Combo Clash's damage. A work tool swings this way only while locked on, as it does
 * Better Combat's own way ({@code RegionSwings#tool}).
 * <p>
 * Better Combat's clients play its swing packet for everyone but the swinger themselves (who plays their own swing as
 * they click), so the swinger is sent {@link Swing} and plays it ({@code client.compat.BetterCombatClashClient}).
 * Better Combat is "Better Combat" by ZsoltMolnarrr; nothing of it is copied, only its API called. Only ever loaded with it.
 */
public final class BetterCombatClash {
	/** Server to the swinger: play this Better Combat attack animation on yourself ({@code length} ticks, peaking at {@code upswing}). */
	public record Swing(String animation, boolean twoHanded, float length, float upswing) implements CustomPacketPayload {
		public static final Type<Swing> TYPE = new Type<>(JaymosPowers.id("combo_clash_bc_swing"));
		public static final StreamCodec<ByteBuf, Swing> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Swing::animation,
			ByteBufCodecs.BOOL, Swing::twoHanded, ByteBufCodecs.FLOAT, Swing::length, ByteBufCodecs.FLOAT, Swing::upswing, Swing::new);

		@Override
		public Type<Swing> type() {
			return TYPE;
		}
	}

	/** The damage share of each player's blow under way (its Better Combat attack's). */
	private static final Map<UUID, Double> SHARE = new HashMap<>();
	/** The swing's length is kept between this many times its wind-up to its peak (ticks): Better Combat's own paces vary. */
	static final float MIN_LENGTH_SHARE = 1.4F, MAX_LENGTH_SHARE = 3.0F;

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			ItemStack held = player.getMainHandItem();
			if (held.isEmpty() || com.jaymoskitchen.pw.combat.RegionSwings.tool(held) && !com.jaymoskitchen.pw.combat.RegionSwings.lockedOn(player)) {
				return ComboClashCompat.NOT_OURS;
			}
			Double share = Bc.swing(player, held, blow);
			if (share == null) {
				SHARE.remove(player.getUUID());
				return ComboClashCompat.NOT_OURS;
			}
			SHARE.put(player.getUUID(), share);
			return blow.outOfDash() && player.onGround() ? ComboClashCompat.LUNGE : ComboClashCompat.THROWN;
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			Double share = SHARE.get(player.getUUID());
			return share == null || share <= 0.0 ? damage : (float)(damage * share);
		}
	};

	private BetterCombatClash() {
	}

	/** Only with Better Combat loaded ({@code ComboClashCompat}). */
	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Swing.TYPE, Swing.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SHARE.remove(handler.player.getUUID()));
	}

	/**
	 * The animation of each of {@code stack}'s Better Combat attacks, in its own order (empty without Better Combat, or for
	 * a weapon it doesn't know). Either side.
	 */
	public static java.util.List<String> attacks(ItemStack stack) {
		return BetterCombatWeapons.LOADED && !stack.isEmpty() ? Bc.attacks(stack) : java.util.List.of();
	}

	/**
	 * Plays Better Combat's {@code animation} (two-handed) on {@code player} as a blow landing in {@code impact} ticks, for
	 * everyone watching and for the swinger themselves (whose client may leave it out where its own first-person draw
	 * stands in: {@code client.compat.BetterCombatClashClient}). For our own sets whose weapon Better Combat doesn't know,
	 * such as the bayonet musket's string ({@code armory.BayonetClash}). Does nothing without Better Combat.
	 */
	public static void play(ServerPlayer player, String animation, int impact, double range) {
		if (BetterCombatWeapons.LOADED) {
			Bc.play(player, animation, Math.max(1, impact), range);
		}
	}

	/** Better Combat's own classes, only ever loaded when it is. */
	private static final class Bc {
		static java.util.List<String> attacks(ItemStack stack) {
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(stack);
			} catch (RuntimeException e) {
				return java.util.List.of();
			}
			net.bettercombat.api.WeaponAttributes.Attack[] attacks = attributes == null ? null : attributes.attacks();
			if (attacks == null) {
				return java.util.List.of();
			}
			java.util.List<String> out = new java.util.ArrayList<>(attacks.length);
			for (net.bettercombat.api.WeaponAttributes.Attack attack : attacks) {
				out.add(attack.animation() == null ? "" : attack.animation());
			}
			return out;
		}

		/** Throws {@code held}'s attack for {@code blow}, drawn for everyone; its damage share, or null if Better Combat doesn't know the weapon. */
		static Double swing(ServerPlayer player, ItemStack held, ClashMoveSet.Blow blow) {
			net.bettercombat.api.WeaponAttributes attributes;
			try {
				attributes = net.bettercombat.logic.WeaponRegistry.getAttributes(held);
			} catch (RuntimeException e) {
				return null;
			}
			net.bettercombat.api.WeaponAttributes.Attack[] attacks = attributes == null ? null : attributes.attacks();
			if (attacks == null || attacks.length == 0) {
				return null;
			}
			int light = Math.max(1, attacks.length - 1);
			net.bettercombat.api.WeaponAttributes.Attack attack;
			// (Weapon Forms: the attack picked for this place of the string, com.jaymoskitchen.pw.combat.StringPicks)
			Integer picked = com.jaymoskitchen.pw.combat.StringPicks.picked(player, held, ComboClashCompat.blowNumber(player), blow.fourth(), attacks.length);
			if (picked != null) {
				attack = attacks[picked];
			} else if (blow.fourth()) {
				attack = attacks[attacks.length - 1];
			} else {
				int step = STEP.merge(player.getUUID(), 1, Integer::sum) - 1;
				attack = attacks[Math.floorMod(step, light)];
			}
			String animation = attack.animation();
			if (animation == null || animation.isEmpty()) {
				return null;
			}
			int impact = Math.max(1, blow.impact());
			float upswing = (float)net.minecraft.util.Mth.clamp(attack.upswing(), 1.0 / MAX_LENGTH_SHARE, 1.0 / MIN_LENGTH_SHARE);
			float length = impact / upswing;
			boolean twoHanded = attributes.isTwoHanded();
			double range = BetterCombatWeapons.reach(player, held);
			com.jaymoskitchen.pw.combat.IncomingBlows.swing(player, impact, range);
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				twoHanded ? net.bettercombat.logic.AnimatedHand.TWO_HANDED : net.bettercombat.logic.AnimatedHand.MAIN_HAND, animation,
				length, upswing, (float)range, impact, net.bettercombat.network.Packets.SwingParticles.EMPTY);
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, twoHanded, length, upswing));
			}
			return attack.damageMultiplier();
		}

		static void play(ServerPlayer player, String animation, int impact, double range) {
			float upswing = 1.0F / 2.0F;
			float length = impact / upswing;
			com.jaymoskitchen.pw.combat.IncomingBlows.swing(player, impact, range);
			net.bettercombat.network.Packets.AttackAnimation packet = new net.bettercombat.network.Packets.AttackAnimation(player.getId(),
				net.bettercombat.logic.AnimatedHand.TWO_HANDED, animation, length, upswing, (float)range, impact,
				net.bettercombat.network.Packets.SwingParticles.EMPTY);
			for (ServerPlayer viewer : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
				if (viewer != player && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(viewer, net.bettercombat.network.Packets.AttackAnimation.PACKET_ID)) {
					net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(viewer, packet);
				}
			}
			if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, Swing.TYPE)) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new Swing(animation, true, length, upswing));
			}
		}

		/** Where each player's light blows stand in their weapon's attacks. */
		private static final Map<UUID, Integer> STEP = new HashMap<>();
	}
}
