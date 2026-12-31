package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.TreeLocks;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * (Andy 2026-12-13) The heritage wheel: Jaymo's Powers' ] wheel has a Heritage slice of its own, a tile for each thing the
 * heritage key does for {@code player}'s blood and look, with nothing held ({@link Heritage#gift} splits them by Sneak and
 * Sprint). Andy: "there should be another wheel un utilities for heritage utilities specifically ... make a list of all the
 * heritage abilities that we can put on there", then picked the list (his heritage wheel page, 2026-12-13): its own slice
 * on the first ring, the waits shown on the tiles.
 * <p>
 * The server works out the tiles ({@link #entries}) and their waits, and sends them ({@link State}) when asked
 * ({@link Ask}: the wheel opened, or the player joined), after a tile is used, and every {@link #EVERY} ticks while they
 * change. A tile picked comes back as {@link Use}; it is checked against the player's tiles again before it goes off.
 */
public final class HeritageWheel {
	/** The tiles, in the order the wheel shows them. */
	public static final String KIT = "kit", SEARCH = "search", VINES = "vines", GRAB = "grab", REGROW = "regrow", CRASH = "crash",
		WARD = "ward", ALIGHT = "alight", TAIL = "tail", ABSORB = "absorb", BUD = "bud", SWALLOW = "swallow", GRAVITAS = "all_of_it";
	/** All of them. */
	public static final List<String> ALL = List.of(KIT, SEARCH, VINES, GRAB, REGROW, CRASH, WARD, ALIGHT, TAIL, ABSORB, BUD, SWALLOW, GRAVITAS);
	/** How often (ticks) a player's tiles are looked at again, and sent if they changed. */
	static final int EVERY = 20;

	/** Player → server: what the wheel shows, please. */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("heritage_wheel_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Player → server: a tile picked. */
	public record Use(String id) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosKingdoms.id("heritage_wheel_use"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUtf(p.id, 32),
			buf -> new Use(buf.readUtf(32)));

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	/** One tile: its id, and its wait in ticks (left, and how long it runs; both 0 when ready). */
	public record Tile(String id, int left, int total) {
	}

	/** Server → player: the tiles, in order. */
	public record State(List<Tile> tiles) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(JaymosKingdoms.id("heritage_wheel_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.tiles.size());
			for (Tile tile : p.tiles) {
				buf.writeUtf(tile.id, 32);
				buf.writeVarInt(tile.left);
				buf.writeVarInt(tile.total);
			}
		}, buf -> {
			int n = Math.min(buf.readVarInt(), 32);
			List<Tile> tiles = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				tiles.add(new Tile(buf.readUtf(32), buf.readVarInt(), buf.readVarInt()));
			}
			return new State(tiles);
		});

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** What each player was last sent (only the ids and whether each was waiting, so a running wait isn't sent every second). */
	private static final java.util.Map<java.util.UUID, String> SENT = new java.util.HashMap<>();

	private HeritageWheel() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> send(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player(), payload.id()));
		ServerTickEvents.END_SERVER_TICK.register(HeritageWheel::tick);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.player.getUUID()));
	}

	/** {@code player}'s tiles now, in order: none without a heritage. */
	public static List<String> entries(ServerPlayer player) {
		List<String> out = new ArrayList<>();
		Heritage.Kind kind = Heritage.of(player);
		if (!player.isAlive() || player.isSpectator()) {
			return out;
		}
		if (Gravitas.of(player) != null) {
			// (whatever their own blood: it woke in them at the throne of Solmere)
			out.add(GRAVITAS);
		}
		if (kind == null) {
			return out;
		}
		boolean divine = kind == Heritage.Kind.DIVINE || PowersCompat.stayedDivine(player);
		HeritageKits.Kit kit = HeritageKits.kit(player);
		if (kit != null && kit.move() != HeritageKits.Move.NONE && kit.move() != HeritageKits.Move.STRETCH && kit.move() != HeritageKits.Move.ENGULF) {
			out.add(KIT);
		}
		if (kind == Heritage.Kind.STONEBORN) {
			out.add(SEARCH);
		}
		if (kind == Heritage.Kind.SYLVAN) {
			out.add(VINES);
		}
		if (kind == Heritage.Kind.VERDANT || kind == Heritage.Kind.RUBBERFOLK) {
			out.add(GRAB);
		}
		if (kind == Heritage.Kind.VERDANT && TreeLocks.awakened(player)
			&& PowersCompat.intMove("com.jaymospowers.power.zfighter.ZFighterLineage", "missingLimbs", player) > 0) {
			out.add(REGROW);
		}
		if (kind == Heritage.Kind.EMBERBORN && PowersCompat.intMove("com.jaymospowers.power.ember.EmberCrash", "able", player) > 0) {
			out.add(CRASH);
		}
		if (divine) {
			out.add(WARD);
			out.add(ALIGHT);
		}
		if (kind == Heritage.Kind.WARRIORBORN) {
			out.add(TAIL);
		}
		if (kind == Heritage.Kind.BIOBUILT) {
			out.add(ABSORB);
			if (BioBuilt.form(player) == BioBuilt.FORM_AT.length - 1) {
				out.add(BUD);
			}
		}
		if (kind == Heritage.Kind.RUBBERFOLK) {
			out.add(SWALLOW);
		}
		return out;
	}

	/** A tile's wait: {@code {ticks left, ticks it runs}}; the moves that say their own wait when pressed show none here. */
	private static int[] wait(ServerPlayer player, String id) {
		return switch (id) {
			case KIT -> HeritageKits.wait(player);
			case GRAVITAS -> new int[] {GravitasPlayers.wait(player), GravitasPlayers.ALL + GravitasPlayers.SPENT};
			case WARD -> new int[] {PowersCompat.intMove("com.jaymospowers.divine.DivineWard", "readyIn", player), 0};
			case CRASH -> new int[] {PowersCompat.intMove("com.jaymospowers.power.ember.EmberCrash", "readyIn", player), 0};
			default -> new int[] {0, 0};
		};
	}

	private static List<Tile> tiles(ServerPlayer player) {
		List<Tile> out = new ArrayList<>();
		for (String id : entries(player)) {
			int[] wait = wait(player, id);
			out.add(new Tile(id, Math.max(0, wait[0]), Math.max(0, wait[1])));
		}
		return out;
	}

	private static String shape(List<Tile> tiles) {
		StringBuilder b = new StringBuilder();
		for (Tile tile : tiles) {
			b.append(tile.id).append(tile.left > 0 ? '+' : '-').append(',');
		}
		return b.toString();
	}

	static void send(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, State.TYPE)) {
			return;
		}
		List<Tile> tiles = tiles(player);
		SENT.put(player.getUUID(), shape(tiles));
		ServerPlayNetworking.send(player, new State(tiles));
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((player.tickCount + player.getId()) % EVERY != 0) {
				continue;
			}
			String was = SENT.get(player.getUUID());
			if (was == null) {
				// never asked: their client has no wheel (or hasn't opened it), nothing to keep fresh
				continue;
			}
			List<Tile> tiles = tiles(player);
			if (!shape(tiles).equals(was) && ServerPlayNetworking.canSend(player, State.TYPE)) {
				SENT.put(player.getUUID(), shape(tiles));
				ServerPlayNetworking.send(player, new State(tiles));
			}
		}
	}

	/** A tile picked: what the heritage key does for it, with nothing held. */
	public static void use(ServerPlayer player, String id) {
		if (!entries(player).contains(id)) {
			send(player);
			return;
		}
		// (Limb by Limb picks) a body that reforms gets its legs back on its ability (Heritage#gift)
		PowersCompat.sprintMove(Heritage.REGENERATORS, "abilityUsed", player);
		switch (id) {
			case KIT -> HeritageKits.press(player);
			case GRAVITAS -> GravitasPlayers.all(player);
			case SEARCH -> StoneSense.search(player);
			case VINES -> VineArts.sylvan(player);
			case GRAB -> PowersCompat.reel(player);
			case REGROW -> PowersCompat.sprintMove("com.jaymospowers.power.zfighter.ZFighterLineage", "regrowNow", player);
			case CRASH -> PowersCompat.sprintMove("com.jaymospowers.power.ember.EmberCrash", "crash", player);
			case WARD -> PowersCompat.sprintMove("com.jaymospowers.divine.DivineWard", "ward", player);
			case ALIGHT -> PowersCompat.alight(player);
			case TAIL -> player.addTag(Heritage.TAIL_TOGGLE_TAG);
			case ABSORB -> BioBuilt.press(player);
			case BUD -> BioBuilt.bud(player);
			case SWALLOW -> RubberFolk.press(player);
			default -> {
			}
		}
		send(player);
	}
}
