package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Looking over your weapon (Andy's pick, 2026-12-17: the inspect plays "from the ] wheel's Utility page, only out of a
 * fight", and "it also plays by itself if you stand for a while"). The wheel's Inspect, or a client that has stood still
 * a while ({@code client.combat.WeaponShowClient}), asks for it; the server marks when it began, told to everyone, and
 * every client draws the weapon's own inspect clip from then ({@code fiery_<stance>_inspect}, only for the weapons that
 * have one, combat.Longswords; a boxer's fists are posed in code instead, client BoxingPoses). The draw on taking the weapon in hand needs nothing from here: each
 * client sees the hand change.
 */
public final class WeaponShow {
	/** When the inspect under way began (game time), on everyone who has looked over their weapon; told to all. */
	public static final AttachmentType<Long> INSPECTING = AttachmentRegistry.create(JaymosPowers.id("inspecting"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** The inspect's length (ticks: its clip's 3.2 seconds), and the least time between two. */
	public static final int INSPECT_TICKS = 64, GAP = 20;

	/** Client to server: look over the weapon in hand. */
	public record Inspect() implements CustomPacketPayload {
		public static final Type<Inspect> TYPE = new Type<>(JaymosPowers.id("weapon_inspect"));
		public static final StreamCodec<ByteBuf, Inspect> CODEC = StreamCodec.unit(new Inspect());

		@Override
		public Type<Inspect> type() {
			return TYPE;
		}
	}

	private WeaponShow() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Inspect.TYPE, Inspect.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Inspect.TYPE, (payload, ctx) -> inspect(ctx.player()));
	}

	/** {@code player} looks over the weapon in hand, if it has an inspect, they're out of a fight and not already at it. */
	static void inspect(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long began = player.getAttached(INSPECTING);
		if (KatanaForms.isKatana(player.getMainHandItem()) && !KatanaForms.kendo(player) && KatanaForms.sheathed(player)) {
			// (Iai with the blade home: nothing to look over until it is out)
			return;
		}
		if (!player.isAlive() || player.isSpectator() || CombatStance.fighting(player) || !inspectable(player)
			|| began != null && now >= began && now - began < INSPECT_TICKS + GAP) {
			return;
		}
		player.setAttached(INSPECTING, now);
	}

	/**
	 * Whether {@code player} has something to look over: a weapon with an inspect clip, or (Andy, 2026-12-17) a boxer's
	 * fists (cracked, the wrists rolled, the guard raised: client {@code BoxingPoses}). Either side.
	 */
	public static boolean inspectable(net.minecraft.world.entity.player.Player player) {
		return Longswords.shows(player.getMainHandItem()) || com.jaymospowers.boxing.Boxing.boxing(player);
	}

	/** When {@code player}'s inspect under way began, or -1 for none. Either side. */
	public static long inspecting(net.minecraft.world.entity.LivingEntity entity) {
		Long began = entity.getAttached(INSPECTING);
		if (began == null) {
			return -1L;
		}
		long age = entity.level().getGameTime() - began;
		return age >= 0 && age < INSPECT_TICKS ? began : -1L;
	}
}
