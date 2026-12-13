package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Stand-in for Powers' carrying: Kitchen's players aren't carried by one another, and a body "thrown" (knocked off a
 * ledge or a wall) goes into Kitchen's own ragdoll (Andy's Vanilla+ pick: "Use Kitchen's own ragdoll for the fall"), set
 * by {@link com.jaymoskitchen.pw.core.Ledge}; {@link #THROWN} still marks the moment so no grab is tried while it lasts.
 * <p>
 * (Vanilla+ fishing, 2026-12-10) The one thing Kitchen's players do carry: a live fish, as in Powers (Andy: "you should be
 * able to grab and display your catch and then throw it back"). F + a tap of attack at a live fish takes it by the tail
 * in the right hand ({@link #grabFish}, from Bash's tap); a tap of attack with it held knocks it dead
 * ({@link com.jaymoskitchen.pw.fishing.LiveFish#whack}); right-click lets it go (into the water looked at, or a landed
 * one back in the pack), sneak and right-click throws it. Drawn hanging from the hand by {@code FishCarryPose}.
 * <p>
 * (Andy, 2026-12-13) And a small wild animal taken by the tail ({@link #grabByTail}, {@link TailHold}), hung upside down
 * from the same hand. With either hung there, a click of attack shakes it and holding attack kills it.
 */
public final class Carry {
	/** Game time the body was knocked off a wall (synced): no grabbing for a moment after. */
	public static final AttachmentType<Long> THROWN = AttachmentRegistry.create(JaymosPowers.id("carry_thrown"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** How long after the knock a body counts as thrown, unless Kitchen's ragdoll still holds it (ticks). */
	static final int THROWN_TICKS = 20;

	/** What a player holds by the tail (the fish's entity id, synced to everyone so it's drawn in the hand). */
	public static final AttachmentType<Integer> CARRYING = AttachmentRegistry.create(JaymosPowers.id("carry_carrying"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** Who holds this fish (the carrier's entity id, synced). */
	public static final AttachmentType<Integer> CARRIED_BY = AttachmentRegistry.create(JaymosPowers.id("carry_carried_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** A thrown fish leaves the hand this fast, and a little up (blocks a tick). */
	static final double THROW_SPEED = 0.7, THROW_LIFT = 0.25;
	/** Too far from its holder (a teleport, say), the fish drops (blocks). */
	static final double LOST_AT = 8.0;

	/** Each carrier's fish, server side. */
	private static final Map<UUID, Entity> HELD = new HashMap<>();

	private Carry() {
	}

	public static boolean isCarried(Entity entity) {
		return entity.hasAttached(CARRIED_BY);
	}

	public static boolean isCarrying(Entity entity) {
		return entity.hasAttached(CARRYING);
	}

	public static boolean isThrown(Entity entity) {
		Long at = entity.getAttached(THROWN);
		return LivingRagdolls.isLimp(entity) || at != null && entity.level().getGameTime() - at < THROWN_TICKS;
	}

	/** Nobody is tied up in Kitchen. */
	public static boolean bound(Entity entity) {
		return false;
	}

	/** Players don't carry one another in Kitchen (Kitchen's own corpse hauling is apart from this). */
	public static boolean canBeCarriedBy(net.minecraft.world.entity.player.Player player, Entity entity) {
		return false;
	}

	/** A villager: vanilla's or a wandering trader (and anything else filed as a villager). */
	public static boolean isVillager(Entity entity) {
		return entity instanceof net.minecraft.world.entity.npc.villager.AbstractVillager;
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Carry::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> end(handler.player, Let.SET_DOWN));
		// right-click with a fish in hand lets it go (sneaking, throws it); nothing else is used meanwhile
		UseItemCallback.EVENT.register((player, level, hand) -> used(player, hand));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> used(player, hand));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> isCarrying(player) ? used(player, hand) : takeByTail(player, hand, entity));
	}

	/**
	 * (Andy, 2026-12-13: "right click should still set it down and pick them up, the same way grabbing works now") sneak +
	 * right-click on a small wild animal with a bare hand takes it up by the tail, as F + a tap does ({@link #grabByTail}).
	 */
	private static InteractionResult takeByTail(Player player, InteractionHand hand, Entity target) {
		if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator() || !TailHold.takes(target)
			|| isCarried(target) || isCarrying(target) || target.isPassenger() || target.isVehicle()) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer sp) {
			if (!armsFree(sp) || sp.distanceTo(target) > TailHold.GRAB_GAP + target.getBbWidth()) {
				return InteractionResult.PASS;
			}
			pickUp(sp, target);
			TailHold.hang(target);
		} else if (!player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		return InteractionResult.SUCCESS;
	}

	private static InteractionResult used(Player player, InteractionHand hand) {
		if (!isCarrying(player)) {
			return InteractionResult.PASS;
		}
		if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) {
			end(sp, sp.isShiftKeyDown() ? Let.THROW : Let.DROP);
		}
		return InteractionResult.SUCCESS;
	}

	/** {@code player}'s hand is free for a fish: nothing in the main hand, nothing held already. */
	public static boolean armsFree(ServerPlayer player) {
		return !isCarrying(player) && !isCarried(player) && player.getMainHandItem().isEmpty() && player.isAlive();
	}

	/** F + a tap of attack: the live fish aimed at (or nearest in front) is taken by the tail. False if none. */
	public static boolean grabFish(ServerPlayer player) {
		if (!armsFree(player)) {
			return false;
		}
		Entity fish = com.jaymoskitchen.pw.fishing.LiveFish.inReach(player);
		if (fish == null || isCarried(fish) || fish.isPassenger() || fish.isVehicle()
			|| player.distanceTo(fish) > com.jaymoskitchen.pw.fishing.LiveFish.GRAB_GAP + fish.getBbWidth()) {
			return false;
		}
		pickUp(player, fish);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/**
	 * (Andy, 2026-12-13: "You should be able to grab foxes racoons or any animal carrying something by the tail or hang them
	 * upside down") F + a tap of attack at a small wild animal ({@link TailHold#takes}) with a bare hand: the one aimed at,
	 * or the nearest in front within a grab, is hung upside down by the tail from the right hand. False if there's none.
	 */
	public static boolean grabByTail(ServerPlayer player) {
		if (!armsFree(player)) {
			return false;
		}
		Entity animal = TailHold.inReach(player);
		if (animal == null || isCarried(animal) || isCarrying(animal) || animal.isPassenger() || animal.isVehicle()
			|| player.distanceTo(animal) > TailHold.GRAB_GAP + animal.getBbWidth()) {
			return false;
		}
		pickUp(player, animal);
		TailHold.hang(animal);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/** {@code player} takes up {@code target} (a fish held up out of the pack), if their hand is free. */
	public static void takeUp(ServerPlayer player, Entity target) {
		if (armsFree(player)) {
			pickUp(player, target);
		}
	}

	/** The fish {@code player} holds, if any. */
	public static @Nullable Entity inArms(ServerPlayer player) {
		return HELD.get(player.getUUID());
	}

	/** {@code player} puts down what they hold where they stand (one out of the pack goes back in it). */
	public static void putBack(ServerPlayer player) {
		end(player, Let.SET_DOWN);
	}

	/** The one holding {@code entity}, or null (either side). */
	public static @Nullable LivingEntity holderOf(Entity entity) {
		Integer id = entity.getAttached(CARRIED_BY);
		return id != null && entity.level().getEntity(id) instanceof LivingEntity holder ? holder : null;
	}

	private static void pickUp(ServerPlayer carrier, Entity fish) {
		HELD.put(carrier.getUUID(), fish);
		carrier.setAttached(CARRYING, fish.getId());
		fish.setAttached(CARRIED_BY, carrier.getId());
		fish.stopRiding();
		fish.resetFallDistance();
		if (fish instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		place(carrier, fish);
		carrier.level().playSound(null, carrier.getX(), carrier.getY(), carrier.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.5F, 0.6F);
		if (fish instanceof Mob mob) {
			mob.setTarget(null);
		}
		boolean isFish = com.jaymoskitchen.pw.fishing.LiveFish.isFish(fish);
		carrier.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(isFish ? "message.jaymoskitchen.carry.carrying_fish" : "message.jaymoskitchen.carry.by_tail")
			.withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	/** The held fish (or animal) stands at its holder's feet (it's drawn up in the hand), still. */
	private static void place(ServerPlayer carrier, Entity fish) {
		fish.setPos(carrier.getX(), carrier.getY(), carrier.getZ());
		fish.setDeltaMovement(Vec3.ZERO);
		fish.resetFallDistance();
		if (fish instanceof Mob mob) {
			// hung by the tail it goes nowhere and goes for no one
			mob.getNavigation().stop();
			mob.setTarget(null);
			mob.setZza(0.0F);
			mob.setXxa(0.0F);
			mob.setJumping(false);
		}
	}

	private enum Let { SET_DOWN, DROP, THROW }

	private static void end(ServerPlayer carrier, Let how) {
		Entity fish = HELD.remove(carrier.getUUID());
		carrier.removeAttached(CARRYING);
		if (fish == null) {
			return;
		}
		fish.removeAttached(CARRIED_BY);
		if (fish.isRemoved()) {
			return;
		}
		Vec3 look = carrier.getViewVector(1.0F);
		// out in front of the hand, not in the holder's feet
		fish.setPos(carrier.getX() + look.x * 0.6, carrier.getY() + 1.0, carrier.getZ() + look.z * 0.6);
		if (how == Let.THROW) {
			fish.setDeltaMovement(look.x * THROW_SPEED, look.y * THROW_SPEED + THROW_LIFT, look.z * THROW_SPEED);
			carrier.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
		fish.needsSync = true;
		if (com.jaymoskitchen.pw.fishing.LiveFish.isFish(fish)) {
			com.jaymoskitchen.pw.fishing.LiveFish.letGo(carrier, fish, how == Let.THROW, how == Let.DROP);
		}
	}

	private static void tick(MinecraftServer server) {
		if (HELD.isEmpty()) {
			return;
		}
		for (UUID id : java.util.List.copyOf(HELD.keySet())) {
			ServerPlayer carrier = server.getPlayerList().getPlayer(id);
			Entity fish = HELD.get(id);
			if (carrier == null) {
				HELD.remove(id);
				if (fish != null) {
					fish.removeAttached(CARRIED_BY);
				}
				continue;
			}
			if (fish == null || fish.isRemoved() || !fish.isAlive() || !carrier.isAlive() || fish.level() != carrier.level()
				|| fish.distanceTo(carrier) > LOST_AT || !carrier.getMainHandItem().isEmpty()) {
				end(carrier, Let.SET_DOWN);
				continue;
			}
			if (com.jaymoskitchen.pw.fishing.LiveFish.isFish(fish) && com.jaymoskitchen.pw.fishing.LiveFish.held(carrier, fish)) {
				end(carrier, Let.SET_DOWN);
				continue;
			}
			place(carrier, fish);
		}
	}
}
