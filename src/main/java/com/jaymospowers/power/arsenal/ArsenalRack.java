package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The rift rack (stylish combat, Andy's pick {@code ar-rack}): "Up to four weapons kept ready in the rift (two close, two
 * ranged); a tap swaps to the next mid-string with a small rift flash."
 * <ul>
 * <li>Up to {@link #CLOSE_MOST} close weapons and {@link #RANGED_MOST} ranged ones wait in the rift ({@link #RACK}, kept
 * through death; a pulled weapon in it still goes home when its time is up).</li>
 * <li>The weapon wheel's key tapped ({@code WeaponWheelScreen}; held, the wheel opens as ever) swaps: what's in hand goes
 * into the rift and the next one waiting comes out. The swap keeps the string like any other
 * ({@code combat.SwapString}). With nothing waiting, the tap puts what's in hand away.</li>
 * <li>A Reach Through pull with a weapon already in hand racks that one first, if there's room for its kind
 * ({@link #offer}).</li>
 * <li>A weapon with no room for its kind goes back to the pack instead.</li>
 * </ul>
 */
public final class ArsenalRack {
	// ===== the knobs ================================================================================================
	public static final int CLOSE_MOST = 2, RANGED_MOST = 2;
	// ================================================================================================================

	/** What waits in the rift, next first. Saved, kept through death, synced to its owner. */
	public static final AttachmentType<List<ItemStack>> RACK = AttachmentRegistry.create(JaymosPowers.id("arsenal_rack"),
		builder -> builder.persistent(ItemStack.CODEC.listOf()).copyOnDeath()
			.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** The client tapped the weapon wheel's key. */
	public record Cycle() implements CustomPacketPayload {
		public static final Type<Cycle> TYPE = new Type<>(JaymosPowers.id("arsenal_rack_cycle"));
		public static final StreamCodec<ByteBuf, Cycle> CODEC = StreamCodec.unit(new Cycle());

		@Override
		public Type<Cycle> type() {
			return TYPE;
		}
	}

	private ArsenalRack() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Cycle.TYPE, Cycle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Cycle.TYPE, (payload, ctx) -> cycle(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				expire(player);
			}
		});
	}

	/** Whether {@code player} racks on the wheel's tap (both sides): an Arsenal. */
	public static boolean racks(Player player) {
		return Powers.has(player, ArsenalPower.INSTANCE) && player.isAlive() && !player.isSpectator();
	}

	/** What waits in {@code player}'s rift (both sides). */
	public static List<ItemStack> of(Player player) {
		List<ItemStack> rack = player.getAttached(RACK);
		return rack == null ? List.of() : rack;
	}

	/** A ranged weapon (a bow, crossbow, trident, flintlock, gun). */
	static boolean ranged(ItemStack stack) {
		return ArsenalAirGuns.gun(stack);
	}

	/** A weapon the rack takes: a ranged one, or a close one (a blade, an axe, a spear or polearm). */
	static boolean rackable(ItemStack stack) {
		if (stack.isEmpty() || com.jaymospowers.power.nanite.server.InsideHand.is(stack)) {
			return false;
		}
		if (ranged(stack)) {
			return true;
		}
		BodyWeapons.Kind kind = BodyWeapons.kind(stack);
		return kind == BodyWeapons.Kind.BLADE || kind == BodyWeapons.Kind.AXE || kind == BodyWeapons.Kind.LONG;
	}

	private static boolean room(List<ItemStack> rack, ItemStack stack) {
		boolean ranged = ranged(stack);
		long same = rack.stream().filter(s -> ranged(s) == ranged).count();
		return same < (ranged ? RANGED_MOST : CLOSE_MOST);
	}

	/** Before a Reach puts a new weapon in hand: the one in hand goes into the rack if it's a weapon and there's room. Whether it did. */
	static boolean offer(ServerPlayer player, ItemStack held) {
		if (!rackable(held)) {
			return false;
		}
		List<ItemStack> rack = new ArrayList<>(of(player));
		if (!room(rack, held)) {
			return false;
		}
		rack.add(held.copy());
		player.setAttached(RACK, rack);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		flash(player, false);
		return true;
	}

	/** The tap: what's in hand into the rift, the next one waiting out of it. */
	static void cycle(ServerPlayer player) {
		if (!racks(player)) {
			return;
		}
		List<ItemStack> rack = new ArrayList<>(of(player));
		ItemStack held = player.getMainHandItem();
		boolean racked = rackable(held);
		if (rack.isEmpty() && !racked) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.rack_empty").withStyle(ChatFormatting.GRAY));
			return;
		}
		ItemStack out = rack.isEmpty() ? ItemStack.EMPTY : rack.removeFirst();
		if (!held.isEmpty()) {
			if (racked && room(rack, held)) {
				rack.add(held.copy());
			} else {
				// no room for its kind (or not a weapon): back into the pack
				player.getInventory().placeItemBackInInventory(held.copy(), Prediction.SERVER_ONLY);
			}
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, out);
		player.setAttached(RACK, rack);
		flash(player, !out.isEmpty());
		player.sendOverlayMessage((out.isEmpty() ? Component.translatable("message.jaymospowers.arsenal.rack_away")
			: Component.translatable("message.jaymospowers.arsenal.rack_out", out.getHoverName()))
			.append(Component.translatable("message.jaymospowers.arsenal.rack_count", rack.size()).withStyle(ChatFormatting.DARK_GRAY))
			.withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** A small rift at the weapon hand as a weapon goes in or comes out. */
	private static void flash(ServerPlayer player, boolean out) {
		ServerLevel level = player.level();
		Vec3 look = player.getLookAngle();
		Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
		Vec3 hand = player.getEyePosition().add(look.scale(0.6)).add(right.scale(0.4)).add(0.0, -0.45, 0.0);
		level.sendParticles(MagicFx.VOID, hand.x, hand.y, hand.z, 10, 0.08, 0.12, 0.08, 0.02);
		level.sendParticles(MagicFx.mote(MagicFx.VOID_COLOR, 1.2F), hand.x, hand.y, hand.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.25F, out ? 1.8F : 1.5F);
	}

	/** A pulled weapon in the rack whose time is up goes home like any other. */
	private static void expire(ServerPlayer player) {
		List<ItemStack> rack = player.getAttached(RACK);
		if (rack == null || rack.isEmpty()) {
			return;
		}
		long now = player.level().getGameTime();
		List<ItemStack> kept = new ArrayList<>();
		for (ItemStack stack : rack) {
			Summoned s = Summoned.of(stack);
			if (s == null || now < s.expires()) {
				kept.add(stack);
			} else {
				ArsenalRelics.reclaim(player.level().getServer(), stack);
			}
		}
		if (kept.size() != rack.size()) {
			player.setAttached(RACK, kept);
		}
	}

	/** The power is lost: what waits in the rift comes back to the pack (pulled weapons go home). */
	static void onLost(ServerPlayer player) {
		List<ItemStack> rack = player.removeAttached(RACK);
		if (rack == null) {
			return;
		}
		for (ItemStack stack : rack) {
			if (Summoned.of(stack) == null) {
				player.getInventory().placeItemBackInInventory(stack.copy(), Prediction.SERVER_ONLY);
			} else {
				ArsenalRelics.reclaim(player.level().getServer(), stack);
			}
		}
	}
}
