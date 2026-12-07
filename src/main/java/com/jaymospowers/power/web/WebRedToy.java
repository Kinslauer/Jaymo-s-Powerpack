package com.jaymospowers.power.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-07): "red should analyze you on first attachment like they all do, but red should toy with you and remove
 * maybe your helmet and or harness and hold them in front of you, asking a variation of, 'why do you need these?', or
 * 'you'll see, im MORE than enough.'"
 * <p>
 * A red symbiote that has just taken a host lets its first look at them ({@code dormant.N}, {@link WebSymbioteBond}) come
 * first, then pulls their helmet off and the outermost piece of Jaymo's Kingdoms' harness ({@code Harness.takeOuter}),
 * whichever they wear, and holds them up in its tendrils in front of them ({@link WebTendrils#grab}), staring at them
 * ({@link WebSymbiote#STARING}). It asks why they need them ({@code red_toy.ask.N}, the pieces named), then
 * {@code SCORN_AT} later tells them it is all they need ({@code red_toy.enough.N}) and, at {@code DROP_AT}, lets them fall
 * at their feet. Nothing is lost: the pieces are on the ground to pick up and put back on (the bond ending, dying or
 * logging out lets go of them at once). A host wearing neither is only looked over.
 * <p>
 * Andy (2026-12-07): "This symbiote is the only one that differentiates itself, it doesnt like you, it uses you, because the
 * bind WORKS. It also has a chance to throw your gear extremely far and taunt you as he does it." So it speaks as "I", and
 * one time in {@code THROW_ODDS} it hurls the pieces off in a random direction instead of dropping them
 * ({@code red_toy.throw.N}). They land tens of blocks away and stay until picked up (they don't despawn).
 */
public final class WebRedToy {
	/** It starts this long after the bond (after the bond's whisper and its first look at you, {@code WebSymbioteBond.DORMANT_FIRST}). */
	static final int START_AFTER = WebSymbiote.BOND_TICKS + WebSymbioteBond.DORMANT_FIRST + 120;
	/** From when it holds them up: the scorn, and the drop. */
	static final int SCORN_AT = 70, DROP_AT = 130;
	/** How far in front of your eyes it pulls them to, and how many lines each step has. */
	static final double HOLD_OUT = 0.9;
	static final int LINES = 3;
	/** One time in this many it throws them far away; how hard (blocks a tick, sideways and up), and how many taunts. */
	static final int THROW_ODDS = 3;
	static final double THROW_SPEED = 2.4, THROW_LIFT = 0.9;
	static final int THROW_LINES = 4;

	private static final class Toy {
		long startAt;
		long heldAt = -1L;
		boolean scorned;
		final List<Integer> items = new ArrayList<>();
	}

	private static final Map<UUID, Toy> TOYS = new HashMap<>();

	private WebRedToy() {
	}

	/** A red symbiote took {@code player} (from {@link WebSymbiote#bond}): it will toy with what they wear shortly. */
	static void onBond(ServerPlayer player, WebSymbioteStrain strain) {
		forget(player);
		if (strain != WebSymbioteStrain.RED) {
			return;
		}
		Toy toy = new Toy();
		toy.startAt = player.level().getGameTime() + START_AFTER;
		TOYS.put(player.getUUID(), toy);
	}

	/** From the symbiote's tick (bonded, alive). */
	static void tick(ServerPlayer player, long now) {
		Toy toy = TOYS.get(player.getUUID());
		if (toy == null) {
			return;
		}
		if (WebSymbiote.state(player).kind() != WebSymbioteStrain.RED || !player.isAlive()) {
			forget(player);
			return;
		}
		if (toy.heldAt < 0L) {
			if (now >= toy.startAt && !WebSymbiote.driving(player) && !WebSymbioteRescue.rescuing(player)) {
				take(player, toy, now);
			}
			return;
		}
		long age = now - toy.heldAt;
		if (!toy.scorned && age >= SCORN_AT) {
			toy.scorned = true;
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.PLAYERS, 1.0F, 0.6F);
			WebSymbiote.whisper(player, "red_toy.enough." + (1 + player.getRandom().nextInt(LINES)));
		}
		if (age >= DROP_AT) {
			forget(player, player.getRandom().nextInt(THROW_ODDS) == 0);
		}
	}

	/** Pulls the helmet and a harness piece off and holds them up in front of you; with neither, it's done with you. */
	private static void take(ServerPlayer player, Toy toy, long now) {
		List<ItemStack> pieces = new ArrayList<>();
		ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
		if (!helmet.isEmpty()) {
			pieces.add(helmet.copy());
			player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		}
		ItemStack harness = com.jaymospowers.compat.KingdomsCompat.takeHarnessPiece(player);
		if (!harness.isEmpty()) {
			pieces.add(harness);
		}
		if (pieces.isEmpty()) {
			TOYS.remove(player.getUUID());
			return;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		MutableComponent names = null;
		for (int i = 0; i < pieces.size(); i++) {
			ItemStack piece = pieces.get(i);
			// (the first in the right tendril, the second in the left: either side of your view)
			int hand = i == 0 ? WebNet.MAIN : WebNet.OFF;
			Vec3 at = eye.add(look.scale(HOLD_OUT)).add(0.0, -0.3, 0.0);
			ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, piece);
			item.setDeltaMovement(Vec3.ZERO);
			// (not yours again until it lets go)
			item.setPickUpDelay(DROP_AT + 40);
			level.addFreshEntity(item);
			WebTendrils.grab(player, hand, item, -1L, true);
			toy.items.add(item.getId());
			names = names == null ? piece.getHoverName().copy() : Component.translatable("message.jaymospowers.web_symbiote.red_toy.and", names, piece.getHoverName());
		}
		toy.heldAt = now;
		player.setAttached(WebSymbiote.STARING, now);
		player.setAttached(WebSymbiote.TENDRILS_OUT, now + DROP_AT + 10);
		WebSymbiote.hush(player, now + DROP_AT + 40);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.WARDEN_SNIFF, SoundSource.PLAYERS, 1.0F, 0.9F);
		WebSymbiote.whisper(player, "red_toy.ask." + (1 + player.getRandom().nextInt(LINES)), names);
	}

	/** Lets go of whatever it holds up (dropped at your feet, free to pick up) and forgets the toying. */
	public static void forget(ServerPlayer player) {
		forget(player, false);
	}

	/** Lets go: at your feet, or ({@code fling}) thrown far off in a random direction with a taunt. */
	private static void forget(ServerPlayer player, boolean fling) {
		Toy toy = TOYS.remove(player.getUUID());
		if (toy == null || toy.heldAt < 0L) {
			return;
		}
		player.removeAttached(WebSymbiote.STARING);
		// (all of it the same way: one heading to go and look in)
		double heading = player.getRandom().nextDouble() * Math.PI * 2.0;
		boolean flung = false;
		for (int id : toy.items) {
			if (player.level().getEntity(id) instanceof ItemEntity item && item.isAlive()) {
				WebTendrils.letGoOf(player, item);
				item.setPickUpDelay(10);
				if (fling) {
					// (from over your head, so it clears you and the ground near you)
					item.setPos(player.getX(), player.getEyeY() + 0.5, player.getZ());
					double spread = (player.getRandom().nextDouble() - 0.5) * 0.2;
					item.setDeltaMovement(Math.cos(heading + spread) * THROW_SPEED, THROW_LIFT, Math.sin(heading + spread) * THROW_SPEED);
					item.setUnlimitedLifetime();
					flung = true;
				} else {
					item.setPos(player.getX(), player.getY() + 0.3, player.getZ());
					item.setDeltaMovement(Vec3.ZERO);
				}
			}
		}
		if (flung) {
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.PLAYERS, 0.9F, 1.3F);
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
			WebSymbiote.whisper(player, "red_toy.throw." + (1 + player.getRandom().nextInt(THROW_LINES)));
			return;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
	}
}
