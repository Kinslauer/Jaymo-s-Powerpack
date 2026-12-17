package com.jaymoskingdoms.gritshell;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

/**
 * What the gritshell's mud does to a player (the mod's three, all picked): three random slots of their inventory are
 * mucked up for {@link #SLOT_TICKS} (nothing in them can be taken out, put in or used; it adds up if hit again, and water
 * washes it off), their hearts go swampy and they're slowed while the mud's on them ({@link #HEART_TICKS}), and their sight
 * is smeared (drawn on the client from the same {@link Muck}). The gritshell's crush also locks their hands for a while
 * ({@link #lockUse}). Kept as game times, so it needs no syncing as it runs out.
 */
public final class Mudding {
	public static final int SLOT_TICKS = 200, HEART_TICKS = 200, SLOTS = 3, MAIN_SLOTS = 36, OFFHAND_SLOT = 40;
	static final double SLOW = -0.15;
	static final net.minecraft.resources.Identifier SLOW_ID = Gritshells.id("muddy_slow");

	/**
	 * Until when (game time) their hearts are muddy, their hands can't use anything, and each of the 36 main slots is mucked up;
	 * {@code smeared} is when their sight was last smeared.
	 */
	public record Muck(long hearts, long lock, long smeared, long[] slots) {
		static final StreamCodec<FriendlyByteBuf, Muck> CODEC = StreamCodec.of((buf, m) -> {
			buf.writeLong(m.hearts);
			buf.writeLong(m.lock);
			buf.writeLong(m.smeared);
			buf.writeLongArray(m.slots);
		}, buf -> new Muck(buf.readLong(), buf.readLong(), buf.readLong(), buf.readLongArray()));

		static Muck none() {
			return new Muck(0L, 0L, 0L, new long[MAIN_SLOTS]);
		}

		public boolean slot(int index, long now) {
			return index >= 0 && index < this.slots.length && this.slots[index] > now;
		}

		boolean over(long now) {
			if (this.hearts > now || this.lock > now) {
				return false;
			}
			for (long until : this.slots) {
				if (until > now) {
					return false;
				}
			}
			return true;
		}
	}

	/** Synced to the player it's on alone. */
	public static final AttachmentType<Muck> MUCK = AttachmentRegistry.create(Gritshells.id("muck"),
		builder -> builder.syncWith(Muck.CODEC.cast(), AttachmentSyncPredicate.targetOnly()));

	private Mudding() {
	}

	static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> handMucky(player, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> handMucky(player, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> handMucky(player, hand) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			slotMucky(player, player.getInventory().getSelectedSlot()) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerTickEvents.END_SERVER_TICK.register(Mudding::tick);
	}

	/** Mud landed on {@code player}: three slots, their hearts and their sight. */
	public static void mudded(ServerPlayer player) {
		long now = player.level().getGameTime();
		Muck old = muck(player);
		long[] slots = old.slots().clone();
		for (int i = 0; i < SLOTS; i++) {
			int slot = player.getRandom().nextInt(MAIN_SLOTS);
			slots[slot] = Math.max(slots[slot], now) + SLOT_TICKS;
		}
		player.setAttached(MUCK, new Muck(now + HEART_TICKS, old.lock(), now, slots));
	}

	/** The gritshell's crush: {@code player}'s hands can't use anything for {@code ticks}. */
	public static void lockUse(Player player, int ticks) {
		if (!(player instanceof ServerPlayer server)) {
			return;
		}
		long now = server.level().getGameTime();
		Muck old = muck(server);
		server.setAttached(MUCK, new Muck(old.hearts(), Math.max(old.lock(), now + ticks), old.smeared(), old.slots()));
	}

	public static Muck muck(Player player) {
		Muck muck = player.getAttached(MUCK);
		return muck == null ? Muck.none() : muck;
	}

	/** Whether inventory slot {@code index} of {@code player}'s is mucked up (both sides). */
	public static boolean slotMucky(Player player, int index) {
		Muck muck = player.getAttached(MUCK);
		return muck != null && muck.slot(index, player.level().getGameTime());
	}

	/** Whether {@code player}'s hearts are muddy (both sides). */
	public static boolean heartsMucky(Player player) {
		Muck muck = player.getAttached(MUCK);
		return muck != null && muck.hearts() > player.level().getGameTime();
	}

	/** Whether {@code player} can't use what's in {@code hand}: it's in a mucked slot, or the crush locked their hands. */
	public static boolean handMucky(Player player, InteractionHand hand) {
		Muck muck = player.getAttached(MUCK);
		if (muck == null) {
			return false;
		}
		long now = player.level().getGameTime();
		if (muck.lock() > now) {
			return true;
		}
		return hand == InteractionHand.MAIN_HAND && muck.slot(player.getInventory().getSelectedSlot(), now);
	}

	/** Whether a slot of {@code container} at {@code index} is a mucked slot of {@code player}'s own inventory. */
	public static boolean slotMucky(Player player, Object container, int index) {
		return container instanceof Inventory && slotMucky(player, index);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Muck muck = player.getAttached(MUCK);
			AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
			long now = player.level().getGameTime();
			boolean slow = muck != null && muck.hearts() > now;
			if (speed != null) {
				if (slow && !speed.hasModifier(SLOW_ID)) {
					speed.addTransientModifier(new AttributeModifier(SLOW_ID, SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				} else if (!slow && speed.hasModifier(SLOW_ID)) {
					speed.removeModifier(SLOW_ID);
				}
			}
			if (muck == null) {
				continue;
			}
			if (muck.over(now)) {
				player.removeAttached(MUCK);
			} else if (player.isInWater() && hasMuckySlot(muck, now)) {
				// water washes the mud off their things
				player.setAttached(MUCK, new Muck(muck.hearts(), muck.lock(), muck.smeared(), new long[MAIN_SLOTS]));
			}
		}
	}

	private static boolean hasMuckySlot(Muck muck, long now) {
		for (long until : muck.slots()) {
			if (until > now) {
				return true;
			}
		}
		return false;
	}
}
