package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * (Dege's picks: "towns") Home's city lights from deep space stand on the real Kingdoms towns and villages: where each
 * standing settlement's seat is, and how big it is (a kingdom's seat shines most, a camp least). Sent on joining and again
 * when a town is founded or falls. Without Kingdoms there are none.
 */
public final class HomeMapTowns {
	/** Ticks between looks for towns founded or fallen. */
	private static final int LOOK_EVERY = 1200;
	/** The most towns sent. */
	private static final int MOST = 2048;

	private static Towns known = new Towns(new int[0], new int[0], new byte[0]);
	private static int clock;

	private HomeMapTowns() {
	}

	/** Server → client: each town's seat (x, z) and its size (1 to 4: a camp, a village, a fiefdom, a kingdom). */
	public record Towns(int[] x, int[] z, byte[] size) implements CustomPacketPayload {
		public static final Type<Towns> TYPE = new Type<>(JaymosPowers.id("home_map_towns"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Towns> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.x.length);
				for (int k = 0; k < p.x.length; k++) {
					buf.writeInt(p.x[k]);
					buf.writeInt(p.z[k]);
					buf.writeByte(p.size[k]);
				}
			},
			buf -> {
				int count = Math.min(buf.readVarInt(), MOST);
				int[] x = new int[count], z = new int[count];
				byte[] size = new byte[count];
				for (int k = 0; k < count; k++) {
					x[k] = buf.readInt();
					z[k] = buf.readInt();
					size[k] = buf.readByte();
				}
				return new Towns(x, z, size);
			});

		@Override
		public Type<Towns> type() {
			return TYPE;
		}

		boolean same(Towns other) {
			return java.util.Arrays.equals(this.x, other.x) && java.util.Arrays.equals(this.z, other.z) && java.util.Arrays.equals(this.size, other.size);
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Towns.TYPE, Towns.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			clock = 0;
			known = look(server);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++clock % LOOK_EVERY != 0) {
				return;
			}
			Towns now = look(server);
			if (!now.same(known)) {
				known = now;
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					send(player, now);
				}
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer(), known));
	}

	private static void send(ServerPlayer player, Towns towns) {
		if (ServerPlayNetworking.canSend(player, Towns.TYPE)) {
			ServerPlayNetworking.send(player, towns);
		}
	}

	/** Every standing settlement now: its seat's x and z, and its size (1 to 4, as in {@link Towns}). */
	public static List<int[]> seats(MinecraftServer server) {
		Towns now = look(server);
		List<int[]> out = new ArrayList<>(now.x.length);
		for (int k = 0; k < now.x.length; k++) {
			out.add(new int[] {now.x[k], now.z[k], now.size[k]});
		}
		return out;
	}

	private static Towns look(MinecraftServer server) {
		List<ZFighterKingdoms.Settlement> all = ZFighterKingdoms.settlements(server);
		List<ZFighterKingdoms.Settlement> kept = new ArrayList<>(all.subList(0, Math.min(all.size(), MOST)));
		int[] x = new int[kept.size()], z = new int[kept.size()];
		byte[] size = new byte[kept.size()];
		for (int k = 0; k < kept.size(); k++) {
			ZFighterKingdoms.Settlement town = kept.get(k);
			x[k] = town.seat().getX();
			z[k] = town.seat().getZ();
			size[k] = (byte) switch (town.type()) {
				case "KINGDOM" -> 4;
				case "FIEFDOM" -> 3;
				case "VILLAGE" -> 2;
				default -> 1;
			};
		}
		return new Towns(x, z, size);
	}
}
