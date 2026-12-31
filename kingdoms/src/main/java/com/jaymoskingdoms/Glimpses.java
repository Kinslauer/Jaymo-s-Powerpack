package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Notice;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A glimpse (Andy's note on the beat sheet, 2026-12-02): a moment in a tale you could easily miss (someone slipping
 * away, a door closing, a figure leaving) is rolled for, silently, against your Perception ({@link Notice#chance}). A
 * sound plays either way, one for noticing and one for not. Noticed, your game gives it a subtle film: thin black bars,
 * the camera drawn a little way toward it (a dolly in, never a change of field of view) and the edges of the view
 * softened, for a moment, then back to you ({@code GlimpseClient}). Missed, nothing but the sound.
 */
public final class Glimpses {
	/** How long a glimpse lasts, if not said (ticks). */
	public static final int TICKS = 40;

	/**
	 * Server → one player: they noticed ({@code seen}) or didn't; what (an entity, or -1 and a place), for how long. {@code shown}:
	 * not a roll at all but something shown to them on purpose (someone pointing it out): the film without a sound or haze.
	 */
	public record Glimpse(boolean seen, int entityId, double x, double y, double z, int ticks, boolean shown) implements CustomPacketPayload {
		public static final Type<Glimpse> TYPE = new Type<>(JaymosKingdoms.id("glimpse"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Glimpse> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBoolean(p.seen);
				buf.writeVarInt(p.entityId);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeVarInt(p.ticks);
				buf.writeBoolean(p.shown);
			},
			buf -> new Glimpse(buf.readBoolean(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Glimpse> type() {
			return TYPE;
		}
	}

	private Glimpses() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Glimpse.TYPE, Glimpse.CODEC);
	}

	/** {@code player} may catch {@code focus} (or the place {@code at}) doing something easily missed: rolled now. True if they did. */
	public static boolean roll(ServerPlayer player, @Nullable Entity focus, Vec3 at, int ticks) {
		if (!ServerPlayNetworking.canSend(player, Glimpse.TYPE) || Approaches.unreachable(player) || player.containerMenu != player.inventoryMenu) {
			return false;
		}
		boolean seen = player.getRandom().nextFloat() < Notice.chance(player);
		Vec3 p = focus != null ? focus.getEyePosition() : at;
		ServerPlayNetworking.send(player, new Glimpse(seen, focus != null ? focus.getId() : -1, p.x, p.y, p.z, ticks, false));
		return seen;
	}

	/** {@code player} is shown {@code focus} (or the place {@code at}) by someone pointing it out: the same film, no roll, no sound. */
	public static void show(ServerPlayer player, @Nullable Entity focus, Vec3 at, int ticks) {
		if (!ServerPlayNetworking.canSend(player, Glimpse.TYPE) || player.containerMenu != player.inventoryMenu) {
			return;
		}
		Vec3 p = focus != null ? focus.getEyePosition() : at;
		ServerPlayNetworking.send(player, new Glimpse(true, focus != null ? focus.getId() : -1, p.x, p.y, p.z, ticks, true));
	}
}
