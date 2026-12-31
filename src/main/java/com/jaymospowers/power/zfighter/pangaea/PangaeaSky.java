package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Each piece of the joined land has its own world's sky over it (Andy's pick: "weight, heat and sky change at the border"): the
 * server says whose piece somebody's on, and their own sky and far haze go over to that world's in a couple of seconds, with
 * the stars out at noon over the Moon's. Only what's seen changes, and only for whoever is standing there.
 */
public final class PangaeaSky {
	private static final int LOOKS_EVERY = 10;
	/** How long one sky takes to go over to the next (milliseconds). */
	private static final double TURNS = 2600.0;
	/** How much of the sky and of the haze is the piece's own. */
	private static final float SKY = 0.9F, HAZE = 0.75F;

	/** Server to client: whose piece you're on (which of {@link World}, and one more), or 0 for none with a sky of its own; and what the land weighs there ({@link PangaeaRules#weight}). */
	public record Over(int world, float weight) implements CustomPacketPayload {
		private static final Over NONE = new Over(0, 1.0F);
		public static final Type<Over> TYPE = new Type<>(JaymosPowers.id("pangaea_sky"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Over> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.world);
			buf.writeFloat(p.weight);
		}, buf -> new Over(buf.readVarInt(), buf.readFloat()));

		@Override
		public Type<Over> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Over> TOLD = new HashMap<>();

	/** (Client) The sky as it was, the one it's going over to, and when that began. */
	private static volatile int before, now;
	private static volatile long turned;

	private PangaeaSky() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Over.TYPE, Over.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TOLD.remove(handler.player.getUUID()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> TOLD.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOKS_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Spot spot = PangaeaRules.spot(player);
				// (the weight in twentieths, so crossing a border sends a few and not one each step)
				Over over = new Over(spot == null || spot.world() == World.OVERWORLD ? 0 : spot.world().ordinal() + 1, Math.round(PangaeaRules.weight(player) * 20.0) / 20.0F);
				if (!TOLD.getOrDefault(player.getUUID(), Over.NONE).equals(over) && ServerPlayNetworking.canSend(player, Over.TYPE)) {
					TOLD.put(player.getUUID(), over);
					ServerPlayNetworking.send(player, over);
				}
			}
		});
	}

	/** (Client) Whose piece they're on now. */
	public static void seen(Over over) {
		PangaeaRules.feel(over.weight());
		if (over.world() != now) {
			before = now;
			now = over.world();
			turned = System.currentTimeMillis();
		}
	}

	/** (Client) They've left: whatever sky comes next is its own. */
	public static void forget() {
		before = 0;
		now = 0;
		PangaeaRules.feel(1.0);
	}

	private static float turn() {
		float t = (float) Mth.clamp((System.currentTimeMillis() - turned) / TURNS, 0.0, 1.0);
		return t * t * (3.0F - 2.0F * t);
	}

	/** A piece's sky, its haze, and how bright its stars are by day. Null: the sky as it is. */
	private record Look(Vector3f sky, Vector3f haze, float stars) {
		static Look of(int sky, int haze, float stars) {
			return new Look(ARGB.vector3fFromRGB24(sky), ARGB.vector3fFromRGB24(haze), stars);
		}
	}

	private static final Look[] LOOKS = looks();

	private static Look[] looks() {
		Look[] out = new Look[World.values().length + 1];
		out[World.NETHER.ordinal() + 1] = Look.of(0x8A3A2C, 0x7A2A22, 0.0F);
		out[World.AETHER.ordinal() + 1] = Look.of(0xC8DCF4, 0xF2EFD8, 0.0F);
		out[World.FELL.ordinal() + 1] = Look.of(0x6A6078, 0x8A7C86, 0.0F);
		out[World.MOON.ordinal() + 1] = Look.of(0x04040A, 0x16161E, 1.0F);
		out[World.RUSTFALL.ordinal() + 1] = Look.of(0xD9805F, 0xB9684A, 0.0F);
		out[World.GLACIA.ordinal() + 1] = Look.of(0xA9D6FF, 0xDFF0FF, 0.0F);
		out[World.CINDER.ordinal() + 1] = Look.of(0x5A2C1C, 0x6E3420, 0.0F);
		out[World.VERDANT.ordinal() + 1] = Look.of(0x8FE3A0, 0xB8F0C0, 0.0F);
		out[World.SOLMERE.ordinal() + 1] = Look.of(0x78A7FF, 0xC0D8FF, 0.0F);
		out[World.WROTH.ordinal() + 1] = Look.of(0x6E1C14, 0x5A1F16, 0.0F);
		out[World.HALFDAY.ordinal() + 1] = Look.of(0xD08A78, 0xE0A080, 0.25F);
		out[World.FATHOM.ordinal() + 1] = Look.of(0x7FA8B0, 0x9FC0BE, 0.0F);
		out[World.TWAIN.ordinal() + 1] = Look.of(0xC9A0B0, 0xD8B8B0, 0.0F);
		out[World.CULLET.ordinal() + 1] = Look.of(0xA8B4C8, 0xC8D0DA, 0.0F);
		out[World.LONGBONE.ordinal() + 1] = Look.of(0xB07A6A, 0xB88A74, 0.0F);
		out[World.WORKS.ordinal() + 1] = Look.of(0x6A5A50, 0x7A6452, 0.0F);
		out[World.MAW.ordinal() + 1] = Look.of(0x1E1612, 0x33251D, 0.7F);
		out[World.PERRITO.ordinal() + 1] = Look.of(0x2A1E1A, 0x45322A, 0.45F);
		return out;
	}

	private static Look look(int over) {
		return over >= 0 && over < LOOKS.length ? LOOKS[over] : null;
	}

	/** {@code was} under the piece {@code over}: its own colour, as light as the time of day has the sky, {@code much} of it. */
	private static Vector3fc under(Vector3fc was, int over, float much, boolean sky) {
		Look look = look(over);
		if (look == null) {
			return was;
		}
		float light = Math.min(1.0F, Math.max(was.x(), Math.max(was.y(), was.z())) * 1.05F);
		Vector3f own = new Vector3f(sky ? look.sky : look.haze).mul(light);
		return ARGB.srgbLerp(much, was, own);
	}

	private static Vector3fc tint(Level level, Vector3fc was, float much, boolean sky) {
		if (now == 0 && before == 0 || level.dimension() != Level.OVERWORLD && level.dimension() != Pangaea.TRIAL) {
			return was;
		}
		float t = turn();
		return t >= 1.0F ? under(was, now, much, sky) : ARGB.srgbLerp(t, under(was, before, much, sky), under(was, now, much, sky));
	}

	/** (From the environment's own layers, for every level as it's made.) */
	public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
		if (!level.isClientSide()) {
			return;
		}
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (sky, tick) -> tint(level, sky, SKY, true));
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (fog, tick) -> tint(level, fog, HAZE, false));
		builder.addTimeBasedLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (stars, tick) -> {
			if (level.dimension() != Level.OVERWORLD && level.dimension() != Pangaea.TRIAL) {
				return stars;
			}
			Look was = look(before), is = look(now);
			return Math.max(stars, Mth.lerp(turn(), was == null ? 0.0F : was.stars, is == null ? 0.0F : is.stars));
		});
	}
}
