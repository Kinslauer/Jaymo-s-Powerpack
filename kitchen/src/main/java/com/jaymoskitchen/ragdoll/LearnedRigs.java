package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;

/**
 * Bodies measured in play: a mob nobody measured beforehand (a modded one, a GeckoLib one) is measured from its model by
 * the first client that draws it ({@code client/ragdoll/RigMeasure}, {@link ModelMeasure}), and the server keeps the
 * line, builds that mob's bodies from it ({@link MeasuredRig}) and hands it to every client so they draw the same body.
 * Kept in {@code config/jaymoskitchen/learned_rigs.txt}, so a mob is measured once for good; the file starts over when
 * the measuring changes ({@link #MEASURER}).
 */
public final class LearnedRigs {
	private LearnedRigs() {
	}

	/** Bumped whenever {@link ModelMeasure} measures differently: lines kept by an older one are dropped. */
	static final int MEASURER = 1;
	private static final String HEADER = "# measurer ";
	/** How many new bodies one player may teach in a session (a client gone wrong can't fill the file). */
	private static final int PER_PLAYER = 96;
	private static final int LONGEST = 1024;

	private static final Map<String, String> LINES = new LinkedHashMap<>();
	private static final Map<UUID, Integer> TAUGHT = new java.util.HashMap<>();

	/** Client → server: a body this client measured from the model it draws. */
	public record Measured(String line) implements CustomPacketPayload {
		public static final Type<Measured> TYPE = new Type<>(JaymosKitchen.id("rig_measured"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Measured> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeUtf(p.line, LONGEST),
			buf -> new Measured(buf.readUtf(LONGEST)));

		@Override
		public Type<Measured> type() {
			return TYPE;
		}
	}

	/** Server → client: bodies measured in play, to build and draw those mobs' bodies by. */
	public record Rigs(List<String> lines) implements CustomPacketPayload {
		public static final Type<Rigs> TYPE = new Type<>(JaymosKitchen.id("rigs_learned"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Rigs> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.lines.size());
				for (String line : p.lines) {
					buf.writeUtf(line, LONGEST);
				}
			},
			buf -> {
				int n = Math.min(buf.readVarInt(), 256);
				List<String> lines = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					lines.add(buf.readUtf(LONGEST));
				}
				return new Rigs(lines);
			});

		@Override
		public Type<Rigs> type() {
			return TYPE;
		}
	}

	/** Called with the other ragdoll packets, before any receiver. */
	public static void registerPayloads() {
		PayloadTypeRegistry.serverboundPlay().register(Measured.TYPE, Measured.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Rigs.TYPE, Rigs.CODEC);
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> load());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			synchronized (LINES) {
				LINES.clear();
			}
			TAUGHT.clear();
			MeasuredRig.forgetLearned();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			List<String> all;
			synchronized (LINES) {
				all = new ArrayList<>(LINES.values());
			}
			for (int i = 0; i < all.size(); i += 200) {
				sender.sendPacket(new Rigs(List.copyOf(all.subList(i, Math.min(all.size(), i + 200)))));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Measured.TYPE, (payload, ctx) -> offer(ctx.player(), payload.line()));
	}

	/** A client's measured body: kept and passed on to everyone if it is believable and its mob isn't measured yet. */
	static void offer(ServerPlayer player, String line) {
		MinecraftServer server = player.level().getServer();
		int taught = TAUGHT.getOrDefault(player.getUUID(), 0);
		if (server == null || taught >= PER_PLAYER || line == null || line.length() > LONGEST) {
			return;
		}
		String clean = line.trim();
		if (!believable(clean)) {
			return;
		}
		String id = clean.substring(0, clean.indexOf('|')).trim();
		synchronized (LINES) {
			if (LINES.containsKey(id) || !MeasuredRig.learn(clean)) {
				return;
			}
			LINES.put(id, clean);
		}
		TAUGHT.put(player.getUUID(), taught + 1);
		save();
		Rigs news = new Rigs(List.of(clean));
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(other, news);
		}
	}

	/**
	 * Whether a line can be a real mob's body: a living mob the game knows, not a player and not one measured
	 * beforehand, of the shape its bodies are built as, its size in proportion to the mob's, and every part within reach
	 * of it.
	 */
	static boolean believable(String line) {
		MeasuredRig rig = MeasuredRig.parse(line);
		if (rig == null || MeasuredRig.known(rig.id) || rig.id.indexOf('#') >= 0) {
			return false;
		}
		Identifier key = Identifier.tryParse(rig.id);
		EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
		if (type == null || type == EntityTypes.PLAYER) {
			return false;
		}
		float w = type.getWidth(), h = type.getHeight();
		if (!(w > 0.0F && h > 0.0F) || RagdollShapes.of(type, w, h) != rig.shape) {
			return false;
		}
		// the measured size is the mob's over how much bigger it's drawn: in the same proportion
		float ratio = (rig.width / rig.height) / (w / h);
		if (ratio < 0.95F || ratio > 1.05F) {
			return false;
		}
		float most = 3.0F * Math.max(rig.width, rig.height);
		if (!within(rig.trunk, most) || rig.head != null && !within(rig.head, most)
			|| Math.abs(rig.neckX) > most || Math.abs(rig.neckY) > most || Math.abs(rig.neckZ) > most) {
			return false;
		}
		for (MeasuredRig.Limb limb : rig.limbs) {
			if (limb != null && (Math.abs(limb.px()) > most || Math.abs(limb.py()) > most || Math.abs(limb.pz()) > most
				|| limb.hx() <= 0.0F || limb.hz() <= 0.0F || limb.hx() > most || limb.hz() > most
				|| limb.reach() <= 0.0F || limb.reach() > most || limb.over() < 0.0F || limb.over() > most || !(limb.mass() >= 0.0F))) {
				return false;
			}
		}
		return true;
	}

	private static boolean within(MeasuredRig.Box b, float most) {
		return Math.abs(b.cx()) <= most && Math.abs(b.cy()) <= most && Math.abs(b.cz()) <= most && b.hx() > 0.0F && b.hy() > 0.0F
			&& b.hz() > 0.0F && b.hx() <= most && b.hy() <= most && b.hz() <= most && b.mass() >= 0.0F && b.mass() <= 1.0F;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskitchen").resolve("learned_rigs.txt");
	}

	private static void load() {
		synchronized (LINES) {
			LINES.clear();
			MeasuredRig.forgetLearned();
			TAUGHT.clear();
			Path file = file();
			if (!Files.isRegularFile(file)) {
				return;
			}
			try {
				List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
				if (lines.isEmpty() || !lines.get(0).trim().equals(HEADER + MEASURER)) {
					// measured the old way: measured again as they're seen
					return;
				}
				for (String line : lines) {
					line = line.trim();
					if (line.isEmpty() || line.startsWith("#") || !believable(line)) {
						continue;
					}
					String id = line.substring(0, line.indexOf('|')).trim();
					if (MeasuredRig.learn(line)) {
						LINES.put(id, line);
					}
				}
			} catch (IOException | RuntimeException e) {
				JaymosKitchen.LOGGER.warn("Couldn't read the measured bodies in {}", file, e);
			}
		}
	}

	private static void save() {
		List<String> out = new ArrayList<>();
		out.add(HEADER + MEASURER);
		out.add("# Bodies measured from their models in play (see LearnedRigs). Delete this file to measure them again.");
		synchronized (LINES) {
			out.addAll(LINES.values());
		}
		Path file = file();
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, out, StandardCharsets.UTF_8);
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't keep the measured bodies in {}", file, e);
		}
	}
}
