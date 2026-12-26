package com.jaymoskingdoms;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Scratch: runs the Wroth on a real server from tools/wroth-probe.txt and writes what stands there. */
public final class WrothProbe implements ModInitializer {
	private ServerPlayer player;
	private ServerLevel level;
	private BlockPos at = BlockPos.ZERO;
	private List<String> script;
	private int line, wait, slow;
	private final Set<Long> forced = new HashSet<>();
	private static void say(String s) { System.out.println("[probe] " + s); }

	private int ticks;
	public void onInitialize() {
		if (!Boolean.getBoolean("wroth.probe")) return;
		// (ahead of the mods' own ticks: the connection puts a player who never answers back where they were, every tick)
		var first = net.minecraft.resources.Identifier.fromNamespaceAndPath("wroth", "probe");
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.register(first, s -> safe(s, () -> tick(s)));
	}
	private interface Act { void run() throws Exception; }
	private static void safe(MinecraftServer s, Act a) {
		try { a.run(); } catch (Throwable t) {
			for (Throwable c = t; c != null; c = c.getCause()) { say("FAIL " + c); for (int i = 0; i < Math.min(14, c.getStackTrace().length); i++) say("  " + c.getStackTrace()[i]); }
			Runtime.getRuntime().halt(1);
		}
	}
	private void started(MinecraftServer server) throws Exception {
		script = Files.readAllLines(Path.of("../../../tools/wroth-probe.txt"));
		level = server.getLevel(WrothSoul.WROTH);
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "probe"), false);
		player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.CREATIVE);
		player.setNoGravity(true);
		var gen = level.getChunkSource().getGenerator();
		say("sea " + level.getSeaLevel() + " gen " + gen.getSeaLevel() + " base " + gen.getBaseHeight(0, 0, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState())
			+ " ocean floor " + gen.getBaseHeight(0, 0, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState()) + " real " + level.getChunk(0, 0).getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0)
			+ " base at 352 288 " + gen.getBaseHeight(352, 288, Heightmap.Types.WORLD_SURFACE_WG, level, level.getChunkSource().randomState()) + " " + gen);
	}
	private void go(BlockPos to) {
		at = to;
		for (int cx = -5; cx <= 5; cx++) for (int cz = -5; cz <= 5; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, true);
		player.teleportTo(level, at.getX() + 0.5, 200, at.getZ() + 0.5, Set.of(), 0, 0, true);
	}
	private void tick(MinecraftServer server) throws Exception {
		if (++ticks == 20) started(server);
		if (player == null) return;
		if (player.level() == level) {
			player.snapTo(at.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) + 3, at.getZ() + 0.5, 0, 0);
			// (as if the player's own game had answered, or the server puts them back where they were)
			for (var f : player.connection.getClass().getDeclaredFields()) if (f.getName().equals("awaitingPositionFromClient")) { f.setAccessible(true); f.set(player.connection, null); }
			player.connection.resetPosition();
			level.getChunkSource().move(player);
			if (!level.isPositionEntityTicking(at) && slow++ < 6000) return;
		}
		if (wait > 0) { wait--; return; }
		if (line >= script.size()) { say("done"); player = null; Runtime.getRuntime().halt(0); return; }
		String l = script.get(line++).strip();
		if (l.isEmpty() || l.startsWith("#")) return;
		String[] p = l.split(" ");
		say("> " + l);
		slow = 0;
		switch (p[0]) {
			case "village" -> {
				BlockPos from = player.level() == level && p.length > 1 ? at.offset(Integer.parseInt(p[1]), 0, Integer.parseInt(p[2])) : server.overworld().getRespawnData().pos();
				BlockPos v = level.findNearestMapStructure(StructureTags.VILLAGE, from, 40, false);
				say("village " + v + " from " + from);
				if (v != null) go(v);
			}
			case "biome" -> {
				var tag = p[1].equals("ocean") ? BiomeTags.IS_OCEAN : p[1].equals("river") ? BiomeTags.IS_RIVER : BiomeTags.IS_MOUNTAIN;
				var found = level.findClosestBiome3d(h -> h.is(tag), server.overworld().getRespawnData().pos(), 3000, 64, 64);
				say(p[1] + " " + (found == null ? null : found.getFirst()));
				if (found != null) go(found.getFirst());
			}
			case "goto" -> go(new BlockPos(Integer.parseInt(p[1]), 0, Integer.parseInt(p[2])));
			case "run" -> { wait = Integer.parseInt(p[1]); server.tickRateManager().requestGameToSprint(wait); }
			case "cmd" -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "execute as probe at probe run " + l.substring(4));
			case "jump" -> { server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "execute as probe at probe run " + l.substring(5)); go(player.blockPosition()); }
			case "raw" -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), l.substring(4));
			case "mode" -> player.setGameMode(p[1].equals("survival") ? GameType.SURVIVAL : GameType.CREATIVE);
			case "who" -> {
				TreeMap<String, Integer> by = new TreeMap<>();
				for (Entity e : level.getAllEntities()) if (e.distanceToSqr(at.getX(), e.getY(), at.getZ()) < 96 * 96) {
					String side = e.entityTags().stream().filter(t -> t.startsWith("jaymospowers_wroth_side_")).map(t -> t.substring(24)).findFirst().orElse("");
					by.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + (side.isEmpty() ? "" : "/" + side + "/" + VillagerHeritage.of(e)), 1, Integer::sum);
				}
				say("player " + player + " removed " + player.isRemoved() + " " + player.getRemovalReason() + " level " + player.level().dimension() + " in list " + level.players().contains(player) + " spectator " + player.isSpectator() + " alive " + player.isAlive());
				int hung = 0, carried = 0, asleep = 0; TreeMap<String, Integer> hands = new TreeMap<>(); StringBuilder caps = new StringBuilder();
				for (Entity e : level.getAllEntities()) if (e.distanceToSqr(at.getX(), e.getY(), at.getZ()) < 96 * 96) {
					if (e.getClass().getSimpleName().equals("CorpseEntity")) { Object hook = e.getClass().getMethod("hook").invoke(e), carrier = e.getClass().getMethod("carrier").invoke(e); hung += hook != null ? 1 : 0; carried += carrier != null ? 1 : 0; if (hook != null) caps.append(" stage" + e.getClass().getMethod("butcherStage").invoke(e)); }
					if (e instanceof LivingEntity who && e.entityTags().stream().anyMatch(t -> t.startsWith("jaymospowers_wroth_"))) {
						if (who.getPose() == Pose.SLEEPING) asleep++;
						if (!who.getMainHandItem().isEmpty()) hands.merge(BuiltInRegistries.ITEM.getKey(who.getMainHandItem().getItem()).getPath(), 1, Integer::sum);
						if (!who.getOffhandItem().isEmpty()) hands.merge("off:" + BuiltInRegistries.ITEM.getKey(who.getOffhandItem().getItem()).getPath(), 1, Integer::sum);
						if (e.entityTags().stream().anyMatch(t -> t.contains("captive"))) caps.append(" captive@" + e.blockPosition().toShortString());
					}
				}
				say("doing: hung " + hung + " carried " + carried + " asleep " + asleep + " hands " + hands + caps + " clock " + level.getOverworldClockTime() % 24000);
				say("who " + by + " mspt " + server.getAverageTickTimeNanos() / 1e6);
			}
			case "water" -> {
				int[] n = new int[2]; int r = 72;
				for (BlockPos b : BlockPos.betweenClosed(at.getX() - r, 0, at.getZ() - r, at.getX() + r, 140, at.getZ() + r)) if (level.getFluidState(b).is(FluidTags.WATER)) { n[0]++; if (n[0] < 6) say("  water at " + b.toShortString() + " " + level.getBlockState(b)); }
				say("water blocks above 0: " + n[0]);
			}
			case "dump" -> dump(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]));
			default -> say("? " + l);
		}
	}
	/** Everything within r of the spot, from low below its ground to high above it. */
	private void dump(String name, int r, int low, int high) throws Exception {
		int g = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()), y0 = g - low, n = r * 2 + 1, h = low + high;
		LinkedHashMap<BlockState, Integer> palette = new LinkedHashMap<>();
		ByteArrayOutputStream raw = new ByteArrayOutputStream();
		for (int y = 0; y < h; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			BlockState s = level.getBlockState(new BlockPos(at.getX() - r + x, y0 + y, at.getZ() - r + z));
			int i = palette.computeIfAbsent(s, k -> palette.size());
			raw.write(i >> 8); raw.write(i);
		}
		Files.createDirectories(Path.of("dumps"));
		try (PrintWriter w = new PrintWriter("dumps/" + name + ".txt")) {
			w.println(n + " " + h + " " + (at.getX() - r) + " " + y0 + " " + (at.getZ() - r));
			for (BlockState s : palette.keySet()) w.println(BuiltInRegistries.BLOCK.getKey(s.getBlock()) + " " + Integer.toHexString(s.getMapColor(level, at).col) + " " + (s.isAir() ? "air" : s.isSolidRender() ? "full" : "part") + " " + s.toString().replaceAll(".*\\[", "[").replace(' ', '_'));
			for (Entity e : level.getAllEntities()) if (e != player && Math.abs(e.getX() - at.getX()) < r && Math.abs(e.getZ() - at.getZ()) < r)
				w.println("@ " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + " " + (int)Math.floor(e.getX()) + " " + (int)Math.floor(e.getY()) + " " + (int)Math.floor(e.getZ()) + " " + String.join(",", e.entityTags()).replace(' ', '_') + " " + e.getPose());
		}
		try (OutputStream o = new GZIPOutputStream(new FileOutputStream("dumps/" + name + ".bin.gz"))) { raw.writeTo(o); }
		say("dumped " + name + " ground " + g);
		for (String f : List.of(name + ".txt", name + ".bin.gz")) {
			byte[] b = Files.readAllBytes(Path.of("dumps/" + f));
			if (f.endsWith(".txt")) { ByteArrayOutputStream z = new ByteArrayOutputStream(); try (OutputStream o = new GZIPOutputStream(z)) { o.write(b); } b = z.toByteArray(); f += ".gz"; }
			String t = Base64.getEncoder().encodeToString(b);
			for (int i = 0; i < t.length(); i += 4000) say("file " + f + " " + t.substring(i, Math.min(t.length(), i + 4000)));
		}
	}
}
