package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * The Arsenal's four stances (stylish combat, pick {@code ar-leanings}; Andy, 2026-12-02): one is always held, picked
 * with the arrow keys, right Close, left Far, up Footwork, down Guard (the client's {@code ArsenalStanceKeys}). Close is
 * the sword master's: only in it do weapons show their own arts (Andy: "all weapon abilities should only be accessible
 * through sword master"), which are the relics' right clicks, the Grand Shield's throwback and Sunfang's spinning throw
 * ({@link RelicWeapons#arts}).
 * <p>
 * <b>One stance button</b> (Andy, 2026-12-03: "a single button to activate the stance abilities ... make it F"): the
 * guard key (F) is each stance's move while there is one to make ({@link #ownsGuardKey}), and the plain guard otherwise.
 * Close: the held relic's art (Sneak + F throws Sunfang spinning; the Grand Shield is still raised on F like any shield,
 * and turns shots back), and right click raises the guard of whatever in hand blocks ({@code GuardKeyClient}). Far: held, it draws the ranged weapon in hand and charges the shot; let go, it looses
 * ({@link ArsenalFar}). Footwork: the rift step ({@link ArsenalFootwork}). Guard: the rift arms ({@link ArsenalGuard}).
 */
public final class ArsenalLeaning {
	public static final int CLOSE = 0, FAR = 1, FOOTWORK = 2, GUARD = 3, COUNT = 4;
	private static final String[] NAMES = {"close", "far", "footwork", "guard"};
	private static final ChatFormatting[] COLOURS = {ChatFormatting.AQUA, ChatFormatting.GOLD, ChatFormatting.GREEN, ChatFormatting.BLUE};

	/** Synced to everyone: other players draw the stance's portal light on the weapons in hand ({@link ArsenalImbue}). */
	public static final AttachmentType<Integer> LEANING = AttachmentRegistry.create(JaymosPowers.id("arsenal_leaning"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** The client picked a stance (one of the arrow keys). */
	public record Pick(int stance) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("arsenal_stance"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::stance, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private ArsenalLeaning() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> pick(ctx.player(), payload.stance()));
	}

	/** {@code player}'s stance (Close until they change it). */
	public static int of(Player player) {
		Integer leaning = player.getAttached(LEANING);
		return leaning == null ? CLOSE : Math.floorMod(leaning, COUNT);
	}

	/** Whether {@code player} is an Arsenal in {@code stance}. */
	public static boolean in(Player player, int stance) {
		return Powers.has(player, ArsenalPower.INSTANCE) && of(player) == stance;
	}

	/** Whether {@code player} is an Arsenal in the Close stance. */
	public static boolean close(Player player) {
		return in(player, CLOSE);
	}

	/**
	 * Whether the guard key (F) is {@code player}'s stance move just now instead of the plain guard: Close with a relic
	 * that has an art in hand (not the Grand Shield, which F raises), Far with a weapon that is held to shoot, Footwork and
	 * Guard always.
	 */
	public static boolean ownsGuardKey(Player player) {
		if (!Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		return switch (of(player)) {
			case CLOSE -> RelicWeapons.artHand(player) != null;
			case FAR -> ArsenalFar.heldShot(player.getMainHandItem()) || ArsenalFar.heldShot(player.getOffhandItem());
			default -> true;
		};
	}

	/** The guard key went down for {@code player} (told by the client, {@link ArsenalGuard.Hold}): Close and Footwork's moves. */
	static void guardPressed(ServerPlayer player) {
		if (!ownsGuardKey(player)) {
			return;
		}
		switch (of(player)) {
			case CLOSE -> RelicWeapons.art(player);
			case FOOTWORK -> ArsenalFootwork.step(player);
			default -> {
			}
		}
	}

	private static void pick(ServerPlayer player, int stance) {
		if (stance < 0 || stance >= COUNT || !Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive() || of(player) == stance) {
			return;
		}
		player.setAttached(LEANING, stance);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.leaning",
			Component.translatable("arsenal.jaymospowers.leaning." + NAMES[stance]).withStyle(COLOURS[stance])).withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.7F,
			0.9F + stance * 0.12F);
	}
}
