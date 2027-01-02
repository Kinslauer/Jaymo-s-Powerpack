package com.jaymospowers.core.hats;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Picking a hat up and putting it on in one move, as Andy's clip of Red Dead has it: straight down for it, the right hand takes
 * it off the ground, up with it and onto the head, and the hand rests on the brim a moment. Players ({@link LooseHat}'s click)
 * and its owner walking back for it alike. The hat rides the hand all the while (the client draws both, {@code HatPickupPose});
 * struck or knocked down half way, they drop it.
 */
public final class HatPickup {
	// ===== the knobs (ticks from the start) =========================================================================
	/** The hand is at the hat; it leaves the ground; it's on the head; the hand lets go of the brim and it's over. */
	public static final int DOWN = 8, LIFT = 10, ON = 20, OVER = 28;
	/** How much slower they go while they're at it. */
	static final double SLOWED = -0.9;
	// ================================================================================================================

	/** When it began (game time) and the hat's entity id. */
	public record Pickup(long start, int hat) {
		static final StreamCodec<ByteBuf, Pickup> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Pickup::start, ByteBufCodecs.VAR_INT, Pickup::hat,
			Pickup::new);
	}

	public static final AttachmentType<Pickup> PICKUP = AttachmentRegistry.create(JaymosPowers.id("hat_pickup"),
		builder -> builder.syncWith(Pickup.STREAM_CODEC, AttachmentSyncPredicate.all()));
	private static final Identifier SPEED_ID = JaymosPowers.id("hat_pickup_speed");

	private static final Set<LivingEntity> BUSY = new HashSet<>();

	private HatPickup() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BUSY.clear());
	}

	/** {@code who}'s move, if they're at it. */
	public static @Nullable Pickup at(LivingEntity who) {
		return who.getAttached(PICKUP);
	}

	/** Whether {@code who} can bend for a hat just now. */
	static boolean free(LivingEntity who) {
		return who.isAlive() && at(who) == null && who.onGround() && !who.isPassenger() && !who.isSwimming() && !who.isSleeping() && !Downed.isDowned(who) && !Tripped.tripped(who);
	}

	/** {@code who} bends for {@code hat}. False if they can't, or someone has it. */
	static boolean begin(LivingEntity who, LooseHat hat) {
		if (!(who.level() instanceof ServerLevel level) || !free(who) || hat.taker() != 0 || hat.isRemoved()) {
			return false;
		}
		who.setAttached(PICKUP, new Pickup(level.getGameTime(), hat.getId()));
		hat.takenBy(who);
		BUSY.add(who);
		AttributeInstance speed = who.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID, SLOWED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		who.setSprinting(false);
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(hat);
		}
		return true;
	}

	private static void tick() {
		for (LivingEntity who : new ArrayList<>(BUSY)) {
			Pickup pickup = at(who);
			if (pickup == null || who.isRemoved() || !(who.level() instanceof ServerLevel level)) {
				end(who);
				continue;
			}
			long age = level.getGameTime() - pickup.start();
			LooseHat hat = level.getEntity(pickup.hat()) instanceof LooseHat loose ? loose : null;
			if (age < ON) {
				if (hat == null || who.hurtTime > 0 || !who.isAlive() || Downed.isDowned(who) || Tripped.tripped(who)) {
					if (hat != null) {
						hat.dropped(who);
					}
					end(who);
				} else if (age == DOWN) {
					level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 1.5F);
				}
			} else if (hat != null) {
				// on it goes
				ItemStack stack = hat.stack();
				hat.discard();
				if (!wear(who, stack) && !stack.isEmpty()) {
					keep(who, level, stack);
				}
				level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 1.0F);
			}
			if (age >= OVER) {
				end(who);
			}
		}
	}

	private static void end(LivingEntity who) {
		BUSY.remove(who);
		who.removeAttached(PICKUP);
		AttributeInstance speed = who.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SPEED_ID);
		}
	}

	/** Whether the place on {@code who}'s head that {@code stack} goes is empty. */
	static boolean bare(LivingEntity who, ItemStack stack) {
		return bauble(who, stack) ? Baubles.at((Player) who, Hats.HEAD_BAUBLE).isEmpty() : who.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
	}

	private static boolean bauble(LivingEntity who, ItemStack stack) {
		return who instanceof Player && Baubles.fits(Hats.HEAD_BAUBLE, stack) && who.getEquipmentSlotForItem(stack) != EquipmentSlot.HEAD;
	}

	/** Puts {@code stack} on {@code who}'s head if it's bare. */
	private static boolean wear(LivingEntity who, ItemStack stack) {
		if (!bare(who, stack)) {
			return false;
		}
		if (bauble(who, stack)) {
			List<ItemStack> worn = Baubles.worn((ServerPlayer) who);
			worn.set(Hats.HEAD_BAUBLE, stack);
			Baubles.setWorn((ServerPlayer) who, worn);
		} else {
			who.setItemSlot(EquipmentSlot.HEAD, stack);
		}
		return true;
	}

	/** Into {@code who}'s bag, or at their feet if they have none (or it's full). */
	static void keep(LivingEntity who, ServerLevel level, ItemStack stack) {
		if (who instanceof Player player) {
			player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
		} else {
			who.spawnAtLocation(level, stack);
		}
	}
}
