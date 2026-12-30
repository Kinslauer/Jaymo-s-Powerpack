package com.jaymospowers.power.zfighter.galaxy;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The galaxies of deep space, and the dark between them (Andy, 2026-12-30: "you should be able to leave the galaxy by flight, not just
 * tears"). Each lies in the same deep space as ours, much too far off for anybody to fly the whole of it. So they are seen, and flown
 * between, as if they lay round one another as {@link #map} has them: from anywhere in one, each of the others is a small light out one
 * way ({@link #way}). Fly out past the {@link #EDGE} toward one and it grows ahead while your own shrinks behind, and
 * {@link #HALF} way over you are out in front of the other ({@link #across}), still going, with the very same sky round you: nothing loads
 * and nothing jumps. The tears are still the short way.
 * <p>
 * The Black Reef's has no light of its own, so only those the Reef knows ({@link ReefWorld#charted}) can make it out, or come to it.
 */
public enum Galaxy {
	OURS("ours", new Vec3(0.0, 0.0, 0.0), 0xBFD4FF, 0xFFF0D8),
	SHORE("shore", new Vec3(10.4, 5.9, 2.5), 0xE0603C, 0xFFC08A),
	REEF("reef", new Vec3(4.1, -3.8, 5.3), 0x6A2430, 0xB03A30),
	HUSH("hush", new Vec3(1.3, 2.3, 9.6), 0xBFE8C8, 0xFFF3D6),
	WROTH("wroth", new Vec3(8.0, -0.4, -0.5), 0x8E48C0, 0xE0A0F0),
	SPARED("spared", new Vec3(4.2, 5.9, -1.8), 0xE8B860, 0xFFE8B0),
	/** The three nobody had been to (Andy's picks, 2026-12-29): no tear leads there, and what's in them is {@link OuterWorld}'s. */
	CORVID("corvid", new Vec3(-1.4, 6.2, 3.6), 0x4C6EE0, 0xC4DCFF, new Vec3(-360000.0, 0.0, 0.0), 300.0),
	TESSALY("tessaly", new Vec3(5.0, 8.3, 7.0), 0x3CC8A8, 0xE4FFE0, new Vec3(-480000.0, 0.0, 0.0), 440.0),
	CROWN("crown", new Vec3(8.5, 1.9, 8.6), 0xD8689C, 0xFFE0C0, new Vec3(-600000.0, 0.0, 0.0), 560.0);

	// ---- tuning ----
	/** How far out from its middle a galaxy ends: past all that goes round it (blocks). */
	public static final double EDGE = 7000.0;
	/** How far out from the middle of the one you leave you are halfway to any other, and cross over (blocks). */
	public static final double HALF = 8500.0;
	/** How nearly at another you must be going to come to it (cosine). */
	private static final double AIMED = 0.92;
	/** Where a ship bound for another galaxy steers: this far past halfway, so it never slows for it. */
	private static final double PAST = 4000.0;
	/** The other side is made ready with somebody this near halfway. */
	private static final double READY = 500.0;
	/** The new ones all lie past here, and each is this far across at the most (blocks). */
	private static final double FRESH = -300000.0, WIDE = 60000.0;
	/** The way back in is told this far inside the edge. */
	private static final double INSIDE = 300.0;

	private final String key;
	/** Where it lies among the others, for which way each is from each (never two less than 34 degrees apart on any sky): nothing else goes by it. */
	private final Vec3 map;
	private final int rgb, core;
	/** Where its sun hangs, and how big it is, for one with no class of its own; null for the rest. */
	private final @Nullable Vec3 sun;
	private final double sunRadius;

	Galaxy(String key, Vec3 map, int rgb, int core) {
		this(key, map, rgb, core, null, 0.0);
	}

	Galaxy(String key, Vec3 map, int rgb, int core, @Nullable Vec3 sun, double sunRadius) {
		this.sun = sun;
		this.sunRadius = sunRadius;
		this.key = key;
		this.map = map;
		this.rgb = rgb;
		this.core = core;
	}

	/** On a player: they crossed the dark to where they are, so a tear's shutting is nothing to them. Gone once they're home. */
	private static final AttachmentType<Boolean> FLEW = AttachmentRegistry.create(JaymosPowers.id("galaxy_flew"), b -> b.persistent(Codec.BOOL));

	/** Server → client: which galaxies this player can make out from the others, a bit each. */
	public record Seen(int which) implements CustomPacketPayload {
		public static final Type<Seen> TYPE = new Type<>(JaymosPowers.id("galaxies_seen"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Seen> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.which), buf -> new Seen(buf.readVarInt()));

		@Override
		public Type<Seen> type() {
			return TYPE;
		}
	}

	/** What each player was last sent, and which of them are out past an edge. */
	private static final Map<UUID, Integer> TOLD = new HashMap<>();
	private static final Map<UUID, Galaxy> OUT = new HashMap<>();
	/** (Client) as last told. */
	private static volatile int seen = all() & ~(1 << REEF.ordinal());

	private static int all() {
		return (1 << values().length) - 1;
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Seen.TYPE, Seen.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Galaxy::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			TOLD.remove(handler.getPlayer().getUUID());
			OUT.remove(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TOLD.clear();
			OUT.clear();
		});
	}

	// ---------------------------------------------------------------- where they are

	/** The one {@code at} (in deep space) is in, or out from. */
	public static Galaxy at(Vec3 at) {
		OtherSun other = OtherSun.at(at);
		if (at.x < FRESH) {
			for (Galaxy one : values()) {
				if (one.sun != null && Math.abs(at.x - one.sun.x) < WIDE) {
					return one;
				}
			}
		}
		return FarShore.over(at) ? SHORE : Hollow.over(at) ? REEF : other != null ? of(other) : OURS;
	}

	private static Galaxy of(OtherSun other) {
		return switch (other) {
			case HUSH -> HUSH;
			case WROTH -> WROTH;
			case SPARED -> SPARED;
		};
	}

	/** Its middle: its sun, or the Reef where there is none. */
	public Vec3 centre() {
		return switch (this) {
			case OURS -> SpaceFlight.SUN;
			case SHORE -> FarShore.SUN;
			case REEF -> Hollow.REEF;
			case HUSH -> OtherSun.HUSH.sun;
			case WROTH -> OtherSun.WROTH.sun;
			case SPARED -> OtherSun.SPARED.sun;
			case CORVID, TESSALY, CROWN -> this.sun;
		};
	}

	/** Whether it's one of the three that only the dark leads to. */
	public boolean fresh() {
		return this.sun != null;
	}

	/** How big the sun of a {@link #fresh} one is. */
	public double sunRadius() {
		return this.sunRadius;
	}

	/** The colours of its arms and of its middle, from outside. */
	public int rgb() {
		return this.rgb;
	}

	public int core() {
		return this.core;
	}

	public Component title() {
		return Component.translatable("space.jaymospowers.galaxy." + this.key);
	}

	/** Which way {@code to} is from anywhere in this one (a unit vector). */
	public Vec3 way(Galaxy to) {
		return to.map.subtract(this.map).normalize();
	}

	/** Where the middle of {@code to} seems to be from this one: twice {@link #HALF} off its way. */
	public Vec3 seems(Galaxy to) {
		return this.centre().add(way(to).scale(HALF * 2.0));
	}

	/** How far out from its galaxy's middle {@code at} is. */
	public static double out(Vec3 at) {
		return at.distanceTo(at(at).centre());
	}

	// ---------------------------------------------------------------- who can make them out

	/** The ones {@code player} can make out, a bit each. */
	private static int seen(ServerPlayer player) {
		return all() & ~(player.isCreative() || ReefWorld.charted(player) ? 0 : 1 << REEF.ordinal());
	}

	/** (Client) whether this one can be made out from another. */
	public boolean seen() {
		return (seen & 1 << ordinal()) != 0;
	}

	public static void seen(int now) {
		seen = now;
	}

	/** Whether {@code player} can come to this one through the dark. */
	public boolean lets(ServerPlayer player) {
		return (seen(player) & 1 << ordinal()) != 0;
	}

	// ---------------------------------------------------------------- across

	/** Which one something at {@code at} (past its own's {@link #EDGE}) going {@code motion} is bound for, or null. */
	public static @Nullable Galaxy bound(Vec3 at, Vec3 motion) {
		Galaxy from = at(at);
		if (motion.lengthSqr() < 1.0E-6 || at.distanceToSqr(from.centre()) < EDGE * EDGE) {
			return null;
		}
		Vec3 going = motion.normalize();
		Galaxy best = null;
		double nearest = AIMED;
		for (Galaxy to : values()) {
			double aim = to == from ? -1.0 : going.dot(from.way(to));
			if (aim > nearest) {
				nearest = aim;
				best = to;
			}
		}
		return best;
	}

	/** Where something at {@code at} going {@code motion} comes out if it has just passed halfway to another galaxy: the same place, seen from there. Null when it hasn't. */
	public static @Nullable Vec3 across(Vec3 at, Vec3 motion) {
		Galaxy from = at(at), to = bound(at, motion);
		if (to == null || at.subtract(from.centre()).dot(from.way(to)) < HALF) {
			return null;
		}
		return at.subtract(from.seems(to)).add(to.centre());
	}

	/** The other side's chunks made ready for somebody nearing halfway, now and then. */
	public static void ready(ServerLevel space, Vec3 at, Vec3 motion, int now) {
		Galaxy from = at(at), to = now % 10 == 0 ? bound(at, motion) : null;
		if (to != null && at.subtract(from.centre()).dot(from.way(to)) > HALF - READY) {
			Vec3 there = at.add(motion.scale(10.0)).subtract(from.seems(to)).add(to.centre());
			space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(there)), 3);
		}
	}

	/** {@code player} has come across to {@code at}. */
	public static void came(ServerPlayer player, Vec3 at) {
		Galaxy to = at(at);
		player.setAttached(FLEW, true);
		if (to == SHORE) {
			player.setAttached(FarShore.BEEN, true);
		}
		OUT.put(player.getUUID(), to);
	}

	/** Whether {@code player} got to where they are across the dark. */
	public static boolean flew(ServerPlayer player) {
		return player.getAttachedOrElse(FLEW, false);
	}

	// ---------------------------------------------------------------- the way from one to another

	/** Whether the way from {@code from} to {@code to} is through the dark: there's no tear open that leads there, or it's most of the way already. */
	public static boolean dark(Vec3 from, Vec3 to) {
		Galaxy a = at(from), b = at(to);
		if (a == b) {
			return false;
		}
		return a.fresh() || b.fresh() || FarShore.shut() && (a == SHORE || b == SHORE) || from.subtract(a.centre()).dot(a.way(b)) > EDGE;
	}

	/** Where to steer for from {@code from}, bound through the dark for {@code to}. */
	public static Vec3 steer(Vec3 from, Vec3 to) {
		Galaxy a = at(from);
		return a.centre().add(a.way(at(to)).scale(HALF + PAST));
	}

	/** How far it is through the dark from {@code from} to {@code to} (blocks). */
	public static double far(Vec3 from, Vec3 to) {
		Galaxy a = at(from), b = at(to);
		return from.distanceTo(a.centre().add(a.way(b).scale(HALF))) + to.distanceTo(b.centre().add(b.way(a).scale(HALF)));
	}

	// ---------------------------------------------------------------- telling them

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() != SpaceFlight.DEEP_SPACE) {
				OUT.remove(player.getUUID());
				if (player.level() == server.overworld() && flew(player)) {
					player.removeAttached(FLEW);
				}
				continue;
			}
			int sees = seen(player);
			if (!Integer.valueOf(sees).equals(TOLD.get(player.getUUID())) && ServerPlayNetworking.canSend(player, Seen.TYPE)) {
				ServerPlayNetworking.send(player, new Seen(sees));
				TOLD.put(player.getUUID(), sees);
			}
			Vec3 at = player.position();
			Galaxy here = at(at), was = OUT.get(player.getUUID());
			double out = out(at);
			if (was == null && out > EDGE) {
				OUT.put(player.getUUID(), here);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.galaxy.leaving", here.title()).withStyle(ChatFormatting.GRAY));
			} else if (was != null && out < EDGE - INSIDE) {
				OUT.remove(player.getUUID());
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.galaxy.into", here.title()).withStyle(ChatFormatting.AQUA));
			}
		}
	}
}
