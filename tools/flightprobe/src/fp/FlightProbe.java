package fp;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.management.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;

/** Scratch: flies a stand-in player over land and says where the server thread's time goes. */
public final class FlightProbe implements ModInitializer {
	static void say(String s) { System.out.println("[fp] " + s); }
	record Leg(String name, double speed, int ticks, double x, double z, double dx, boolean jump) {}
	int preTicks, gen0; long lastGen;
	final List<Leg> legs = new ArrayList<>();
	int leg = -1, t, settle;
	double px, pz;
	static final double Y = Double.parseDouble(System.getProperty("fp.y", "170"));
	ServerPlayer player; EmbeddedChannel channel;
	volatile Thread main; volatile boolean sampling; volatile long tickStart;
	long lastStart; final List<long[]> ticks = new ArrayList<>();
	final AtomicInteger gen = new AtomicInteger(), load = new AtomicInteger(), unload = new AtomicInteger(), ents = new AtomicInteger();
	final Map<String, Integer> packets = new TreeMap<>(); long chunkPackets;
	long viewSum, viewN, aheadSum; int noGround;
	long gc0, gcN0; Map<Long, Long> cpu0; long wall0;
	/** collapsed stacks: whole leg, and by tick start for the slow ones */
	final Map<String, Integer> stacks = new HashMap<>(), slow = new HashMap<>(), workers = new HashMap<>(), idle = new HashMap<>();
	final ConcurrentLinkedQueue<Object[]> samples = new ConcurrentLinkedQueue<>();

	@Override public void onInitialize() {
    if (Boolean.getBoolean("fp.sheet")) Sheet.init();
		com.jaymospowers.farland.FarLand.init();
		String spec = System.getProperty("fp.legs", "");
		if (spec.isEmpty()) return;
		for (String s : spec.split(";")) { String[] p = s.split(","); legs.add(new Leg(p[0], Double.parseDouble(p[1]), Integer.parseInt(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]), Double.parseDouble(p[5]), p.length > 6)); }
		ServerChunkEvents.CHUNK_LOAD.register((l, c, g) -> { if (g) gen.incrementAndGet(); else load.incrementAndGet(); });
		ServerChunkEvents.CHUNK_UNLOAD.register((l, c) -> unload.incrementAndGet());
		ServerEntityEvents.ENTITY_LOAD.register((e, l) -> ents.incrementAndGet());
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.INIT.register((handler, server) -> guard(server, () -> channels(handler)));
		ServerLifecycleEvents.SERVER_STARTED.register(s -> guard(s, () -> started(s)));
		ServerTickEvents.START_SERVER_TICK.register(s -> { long n = System.nanoTime(); tickStart = n; if (sampling && lastStart != 0) ticks.add(new long[] {lastStart, n - lastStart, 0}); lastStart = n; guard(s, () -> before(s)); });
		ServerTickEvents.END_SERVER_TICK.register(s -> guard(s, () -> after(s)));
	}
	interface Body { void run() throws Throwable; }
	static void guard(MinecraftServer s, Body b) { try { b.run(); } catch (Throwable x) { for (Throwable c = x; c != null; c = c.getCause()) { say("FAIL " + c); for (int i = 0; i < Math.min(18, c.getStackTrace().length); i++) say("  " + c.getStackTrace()[i]); } s.halt(false); } }

	/** Lets Chunky make a stretch, and says how fast and where the workers' time goes. */
	void pregen(MinecraftServer server) {
		Leg l = legs.get(0); preTicks++;
		if (preTicks == 200) {
			for (String c : System.getProperty("fp.commands").split(";")) { say("> " + c); server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c); }
			begin(); wall0 = System.nanoTime();
		}
		if (preTicks > 200 && preTicks % 600 == 0) {
			long g = gen.get(); say("made " + g + " chunks, " + String.format("%.2f", g / ((System.nanoTime() - wall0) / 1e9)) + " a second; last 30 s " + (g - lastGen) + "; heap " + ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20));
			if (g - lastGen == 0 && preTicks > 3000) preTicks = l.ticks; lastGen = g;
		}
		if (preTicks == 6200) { end(server, l); sampling = false; samples.clear(); workTimes.clear(); }
		if (preTicks >= l.ticks) { say("DONE pregen"); server.halt(false); preTicks = Integer.MIN_VALUE; }
	}
	void started(MinecraftServer server) throws Throwable { }
	int up;
	void join(MinecraftServer server) throws Throwable {
		main = Thread.currentThread();
		if (System.getProperty("fp.commands") != null) { Thread sampler = new Thread(this::sample, "fp-sampler"); sampler.setDaemon(true); sampler.start(); return; }
		ServerLevel level = server.overworld();
		say("level y " + level.getMinY() + ".." + level.getMaxY() + " sections " + level.getSectionsCount() + " view " + server.getPlayerList().getViewDistance() + " sim " + server.getPlayerList().getSimulationDistance() + " cpus " + Runtime.getRuntime().availableProcessors());
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes("probe".getBytes()), "probe");
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		player = new ServerPlayer(server, level, profile, cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		channel = new EmbeddedChannel(connection);
		try {
			Class<?> sync = Class.forName("fuzs.forgeconfigapiport.fabric.impl.network.ConfigSync");
			for (var f : sync.getDeclaredFields()) if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
				f.setAccessible(true); say("config sync " + f.getName() + " " + f.getGenericType());
				@SuppressWarnings("unchecked") Map<Object, Object> m = (Map<Object, Object>) f.get(null);
				if (f.getName().equals("configsToSync")) m.put(connection, new LinkedHashMap<>());
			}
		} catch (ClassNotFoundException e) { }
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		server.getConnection().getConnections().add(connection);
		player.setGameMode(GameType.CREATIVE);
		player.getAbilities().flying = true;
		player.setNoGravity(true);
		next(server);
		Thread sampler = new Thread(this::sample, "fp-sampler"); sampler.setDaemon(true); sampler.setPriority(Thread.MAX_PRIORITY); sampler.start();
	}
	/** Says yes to every channel, as a client with the pack does. */
	static void channels(ServerGamePacketListenerImpl handler) throws Throwable {
		Set<net.minecraft.resources.Identifier> ids = new LinkedHashSet<>();
		Class<?> reg = Class.forName("net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl");
		for (var f : reg.getDeclaredFields()) {
			if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType() != reg) continue;
			f.setAccessible(true); Object r = f.get(null);
			for (var g : reg.getDeclaredFields()) { if (!Map.class.isAssignableFrom(g.getType()) || java.lang.reflect.Modifier.isStatic(g.getModifiers())) continue; g.setAccessible(true); for (Object k : ((Map<?, ?>) g.get(r)).keySet()) if (k instanceof net.minecraft.resources.Identifier i) ids.add(i); }
		}
		Object addon = Class.forName("net.fabricmc.fabric.impl.networking.server.ServerNetworkingImpl").getMethod("getAddon", ServerGamePacketListenerImpl.class).invoke(null, handler);
		for (Class<?> c = addon.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) if (Collection.class.isAssignableFrom(f.getType()) && f.getName().toLowerCase().contains("channel")) { f.setAccessible(true); @SuppressWarnings("unchecked") Collection<Object> have = (Collection<Object>) f.get(addon); have.addAll(ids); say("channels " + f.getName() + " " + have.size()); }
	}
	void next(MinecraftServer server) {
		leg++;
		if (leg >= legs.size()) { say("DONE"); player = null; server.halt(false); return; }
		Leg l = legs.get(leg); t = 0; settle = 0; if (l.jump) { begin(); t = 1; return; } px = l.x; pz = l.z;
	}
	void place(ServerLevel level) {
		if (player.level() != level) { say("player is in " + player.level().dimension().identifier()); player.teleportTo(level, px, Y, pz, Set.of(), 0, 0, true); }
		if (player.isDeadOrDying()) { say("player died"); player.setHealth(20); }
		player.snapTo(px, Y, pz, legs.get(leg).dx > 0 ? -90 : 90, 10);
		player.setDeltaMovement(0, 0, 0);
		level.getChunkSource().move(player);
		if (player.connection != null) player.connection.resetPosition();
	}
	void before(MinecraftServer server) {
		if (player == null) return;
		Leg l = legs.get(leg);
		if (t > 0) px += l.dx * pace(server.overworld(), l);
		if (t > 0 && AHEAD > 0 && t % 10 == 1) ahead(server.overworld(), l);
		place(server.overworld());
	}
	/** The speed the pack's own client flies at (TerrainAhead): slowed to reach unready ground no sooner than in a second, never under fp.min. */
	double pace(ServerLevel level, Leg l) {
		double min = Double.parseDouble(System.getProperty("fp.min", "-1")); if (min < 0) return l.speed;
		double reach = Math.min(l.speed * 20, (level.getServer().getPlayerList().getViewDistance() - 1) * 16.0), ready = reach;
		for (double d = 0; d <= reach; d += 8) if (level.getChunkSource().getChunkNow((int) Math.floor(px + l.dx * d) >> 4, (int) Math.floor(pz) >> 4) == null) { ready = d; break; }
		double v = Math.min(l.speed, Math.max(min, ready <= 8 && min == 0 ? 0 : ready / 20)); flown += v; return v;
	}
	double flown;
	static final int AHEAD = Integer.getInteger("fp.ahead", 0);
	static final net.minecraft.server.level.TicketType ROAD = new net.minecraft.server.level.TicketType(40L, net.minecraft.server.level.TicketType.FLAG_LOADING);
	/** land straight ahead asked for before the land beside and behind: a chunk i ahead is as urgent as one i / 2 away */
	void ahead(ServerLevel level, Leg l) {
		int sim = level.getServer().getPlayerList().getSimulationDistance(), cx = (int) Math.floor(px) >> 4, cz = (int) Math.floor(pz) >> 4, dir = l.dx > 0 ? 1 : -1;
		for (int i = 1; i <= AHEAD; i++) level.getChunkSource().addTicketWithRadius(ROAD, new net.minecraft.world.level.ChunkPos(cx + dir * i, cz), Math.max(1, sim + 2 - i / 2));
	}
	void after(MinecraftServer server) throws Throwable {
		if (++up < 100) return; if (up == 100) { join(server); return; }
		if (System.getProperty("fp.commands") != null) { workTimes.add(System.nanoTime() - tickStart); if (preTicks >= 0) pregen(server); return; }
		if (player == null) return;
		if (up % 600 == 0) say("up " + up + " probe at " + player.blockPosition() + " removed " + player.isRemoved() + " on the list " + server.getPlayerList().getPlayers().stream().map(p -> p == player ? "same" : "other " + p.blockPosition()).toList() + " view " + view(server.overworld())[0]);
		drain(); if (player == null) return;
		ServerLevel level = server.overworld();
		Leg l = legs.get(leg);
		if (sampling && !ticks.isEmpty()) { /* own work time, filled below */ }
		workTimes.add(System.nanoTime() - tickStart);
		if (t == 0) {
			// waits for the view round the start to be there, and for things to calm down
			settle++;
			if (settle % 400 == 0) say("settling " + l.name + " " + settle + " view " + view(level)[0] + "% mspt " + server.getAverageTickTimeNanos() / 1000000);
			if ((view(level)[0] >= 100 && settle > 300) || settle > Integer.getInteger("fp.settle", 3600)) { say("start " + l.name + " after " + settle + " ticks, view " + view(level)[0] + "%"); begin(); t = 1; }
			return;
		}
		t++; if (Boolean.getBoolean("fp.far")) far();
		if (t % 10 == 0) { int[] v = view(level); viewSum += v[0]; aheadSum += v[1]; viewN++; if (v[2] == 0) noGround++; }
		if (t >= l.ticks) { end(server, l); if (Boolean.getBoolean("fp.post")) Post.say(); if (Marks.ON) { Marks.say(); Marks.disks(server.registryAccess()); } next(server); }
	}
	final List<Long> workTimes = new ArrayList<>();
	/** % of the player's view that is loaded, how many chunks ahead are loaded in a row, whether the one underfoot is */
	int[] view(ServerLevel level) {
		int cx = (int) Math.floor(px) >> 4, cz = (int) Math.floor(pz) >> 4, n = 0, have = 0, vd = level.getServer().getPlayerList().getViewDistance();
		for (int x = -vd; x <= vd; x++) for (int z = -vd; z <= vd; z++) if (ChunkTrackingView.isInViewDistance(cx, cz, vd, cx + x, cz + z)) { n++; if (level.getChunkSource().getChunkNow(cx + x, cz + z) != null) have++; }
		int ahead = 0, dir = legs.get(leg).dx > 0 ? 1 : -1; while (ahead <= vd && level.getChunkSource().getChunkNow(cx + dir * ahead, cz) != null) ahead++;
		return new int[] {have * 100 / n, ahead, level.getChunkSource().getChunkNow(cx, cz) == null ? 0 : 1};
	}
	void drain() {
		for (Object o; player != null && (o = channel.readOutbound()) != null; ) one(o);
	}
	final Set<Long> farHave = new HashSet<>(), farAsked = new HashSet<>(); long farBytes, farMost; int farDone, farNone, farPacked;
	void far() throws Throwable {
		if (t % 400 == 0) say("far: " + farDone + " chunks, " + farNone + " not finished, " + (farDone == 0 ? 0 : farBytes / farDone) + " bytes each (" + (farDone == 0 ? 0 : farPacked / farDone) + " packed), most " + farMost + ", mspt " + player.level().getServer().getAverageTickTimeNanos() / 1000000.0);
		if (!farAsked.isEmpty() || t % 10 != 0) return;
		int cx = (int) Math.floor(px) >> 4, cz = (int) Math.floor(pz) >> 4; List<long[]> all = new ArrayList<>();
		for (int x = -64; x <= 64; x++) for (int z = -64; z <= 64; z++) if (x * x + z * z <= 64 * 64) { long k = net.minecraft.world.level.ChunkPos.pack(cx + x, cz + z); if (!farHave.contains(k)) all.add(new long[] {x * x + z * z, k}); }
		all.sort((a, b) -> Long.compare(a[0], b[0])); for (int i = 0; i < Math.min(32, all.size()); i++) farAsked.add(all.get(i)[1]);
		var m = com.jaymospowers.farland.FarLand.class.getDeclaredMethod("asked", ServerPlayer.class, List.class); m.setAccessible(true); List<Long> l = new ArrayList<>(); for (int i = 0; i < Math.min(32, all.size()); i++) l.add(all.get(i)[1]); m.invoke(null, player, l);
	}
	void one(Object o) {
		if (o instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket c && c.payload() instanceof com.jaymospowers.farland.FarLand.Land l) {
			farAsked.remove(l.chunk()); farHave.add(l.chunk()); int n = l.land().length; if (n == 0) farNone++; else { farDone++; farBytes += n; farMost = Math.max(farMost, n); java.util.zip.Deflater d = new java.util.zip.Deflater(); d.setInput(l.land()); d.finish(); farPacked += d.deflate(new byte[1 << 20]); d.end(); }
		}
		if (sampling) packets.merge(o.getClass().getSimpleName(), 1, Integer::sum);
		if (o instanceof ClientboundBundlePacket b) for (var p : b.subPackets()) one(p);
		else if (o instanceof ClientboundLevelChunkWithLightPacket c) { if (sampling && chunkPackets++ % 25 == 0) weigh(c); }
		else if (o instanceof ClientboundChunkBatchFinishedPacket) player.connection.chunkSender.onChunkBatchReceivedByClient(Float.parseFloat(System.getProperty("fp.rate", "20")));
		else if (o instanceof ClientboundKeepAlivePacket k) player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
		else if (o instanceof ClientboundPlayerPositionPacket p) { if (Boolean.getBoolean("fp.ack")) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(p.id(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot())); }
		else if (o instanceof ClientboundDisconnectPacket d) { say("KICKED " + d.reason().getString()); player.level().getServer().halt(false); player = null; }
	}
	/** The light layers sent, by list. */
	static int[] lights(Object packet) throws Exception {
		for (var f : packet.getClass().getDeclaredFields()) if (f.getType().getSimpleName().contains("LightUpdate")) {
			f.setAccessible(true); Object d = f.get(packet); int[] n = new int[2]; int i = 0;
			for (var g : d.getClass().getDeclaredFields()) if (List.class.isAssignableFrom(g.getType()) && i < 2) { g.setAccessible(true); n[i++] = ((List<?>) g.get(d)).size(); }
			return n;
		}
		return new int[2];
	}
	long wRaw, wZip, wLight, wSky, wN, wMade;
	/** How big a chunk's packet is, plain and packed, and how much of it is light. */
	void weigh(ClientboundLevelChunkWithLightPacket c) {
		try {
			var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), player.registryAccess());
			ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buf, c); byte[] raw = new byte[buf.readableBytes()]; buf.readBytes(raw);
			var d = new java.util.zip.Deflater(); d.setInput(raw); d.finish(); byte[] out = new byte[raw.length + 100]; int n = 0; while (!d.finished()) n += d.deflate(out); d.end();
			wRaw += raw.length; wZip += n; int[] li = lights(c); wLight += 2048L * (li[0] + li[1]); wSky += Math.max(li[0], li[1]); wN++;
		} catch (Throwable t) { say("weigh " + t); wN++; }
	}
	static final ThreadMXBean TH = ManagementFactory.getThreadMXBean();
	Map<Long, Long> cpu() { Map<Long, Long> m = new HashMap<>(); for (long id : TH.getAllThreadIds()) m.put(id, TH.getThreadCpuTime(id)); return m; }
	static long[] gc() { long a = 0, n = 0; for (var g : ManagementFactory.getGarbageCollectorMXBeans()) { if (g.getName().contains("Concurrent")) continue; a += g.getCollectionTime(); n += g.getCollectionCount(); } return new long[] {a, n}; }
	void begin() {
		ticks.clear(); workTimes.clear(); samples.clear(); stacks.clear(); slow.clear(); workers.clear(); packets.clear();
		chunkPackets = wRaw = wZip = wLight = wSky = wN = 0; load.set(0); gen0 = gen.get(); unload.set(0); ents.set(0); viewSum = viewN = aheadSum = noGround = 0;
		long[] g = gc(); gc0 = g[0]; gcN0 = g[1]; cpu0 = cpu(); wall0 = System.nanoTime(); lastStart = 0; sampling = true;
	}
	static String group(String n) { return n.replaceAll("[0-9]+", "#").replaceAll("(#[-_ ]?)+$", "#"); }
	void end(MinecraftServer server, Leg l) {
		sampling = false;
		double wall = (System.nanoTime() - wall0) / 1e9;
		say("=== " + l.name + ": " + l.speed * 20 + " blocks/s wanted, " + l.ticks + " ticks in " + String.format("%.1f s (%.1f tps)", wall, l.ticks / wall) + (flown > 0 ? String.format(", flew %.0f blocks = %.1f a second", flown, flown / wall) : "")); flown = 0;
		long[] w = workTimes.stream().mapToLong(x -> x).sorted().toArray(), iv = ticks.stream().mapToLong(x -> x[1]).sorted().toArray();
		say("  work a tick ms: mean " + ms(Arrays.stream(w).average().orElse(0)) + " p50 " + ms(q(w, .5)) + " p90 " + ms(q(w, .9)) + " p99 " + ms(q(w, .99)) + " max " + ms(q(w, 1)));
		say("  tick to tick ms: mean " + ms(Arrays.stream(iv).average().orElse(0)) + " p50 " + ms(q(iv, .5)) + " p90 " + ms(q(iv, .9)) + " p99 " + ms(q(iv, .99)) + " max " + ms(q(iv, 1)) + "; over 60 ms: " + over(iv, 60) + ", over 100: " + over(iv, 100) + ", over 250: " + over(iv, 250) + ", over 1000: " + over(iv, 1000));
		say("  chunks: new " + (gen.get() - gen0) + ", loaded " + load + ", unloaded " + unload + "; entities in " + ents + "; now loaded " + server.overworld().getChunkSource().getLoadedChunksCount() + "; view there " + viewSum / Math.max(1, viewN) + "%, chunks ready ahead " + String.format("%.1f", aheadSum / (double) Math.max(1, viewN)) + ", no ground underfoot in " + noGround + " of " + viewN + " looks");
		say("  over unmade land: ticks skipped " + Fix.skipped + ", moves held " + Fix.held + "; teleports " + Fix.tele); Fix.skipped = Fix.held = Fix.tele = 0;
		long[] g = gc(); Runtime r = Runtime.getRuntime();
		say("  gc " + (g[0] - gc0) + " ms in " + (g[1] - gcN0) + "; heap " + ((r.totalMemory() - r.freeMemory()) >> 20) + " MB");
		Map<String, Long> by = new HashMap<>(); Map<String, Integer> cnt = new HashMap<>(); long all = 0;
		for (var e : cpu().entrySet()) { ThreadInfo i = TH.getThreadInfo(e.getKey()); long d = e.getValue() - cpu0.getOrDefault(e.getKey(), 0L); all += d; if (i == null) continue; by.merge(group(i.getThreadName()), d, Long::sum); cnt.merge(group(i.getThreadName()), 1, Integer::sum); }
		long os = 0; 
		say("  cpu cores in use (java threads) " + String.format("%.2f", all / 1e9 / wall) + ": " + top(by, 9, wall * 1e9 / 100, cnt));
		if (wN > 0) say("  a chunk's packet: " + wRaw / wN / 1024 + " KB (" + wZip / wN / 1024 + " KB packed), light " + wLight / wN / 1024 + " KB of it, sky sections " + wSky / wN);
		say("  packets: " + new TreeMap<>(packets).entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12).toList());
		Map<String, Integer> ec = new HashMap<>(); int en = 0; for (Entity e : server.overworld().getAllEntities()) { en++; ec.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(), 1, Integer::sum); }
		say("  entities " + en + ": " + ec.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(14).toList());
		// samples: by the tick they fell in
		long[] starts = ticks.stream().mapToLong(x -> x[0]).toArray(); int total = 0, slowTotal = 0; List<Object[]> kept = new ArrayList<>(samples);
		for (Object[] s : kept) {
			if (s.length == 3) { workers.merge((String) s[2], 1, Integer::sum); continue; }
			total++; stacks.merge((String) s[1], 1, Integer::sum);
			int i = Arrays.binarySearch(starts, (Long) s[0]); if (i < 0) i = -i - 2;
			if (i >= 0 && ticks.get(i)[1] > 100_000_000L) { slowTotal++; slow.merge((String) s[1], 1, Integer::sum); }
		}
		dump(l.name + "-server", stacks); dump(l.name + "-slow", slow); dump(l.name + "-workers", workers);
		say("  samples " + total + ", in ticks over 100 ms " + slowTotal);
		// worst ticks: what each was doing
		Integer[] idx = new Integer[starts.length]; for (int i = 0; i < idx.length; i++) idx[i] = i;
		Arrays.sort(idx, (a, b) -> Long.compare(ticks.get(b)[1], ticks.get(a)[1]));
		for (int k = 0; k < Math.min(8, idx.length); k++) {
			long a = ticks.get(idx[k])[0], b = a + ticks.get(idx[k])[1]; Map<String, Integer> m = new HashMap<>(); int n = 0;
			for (Object[] s : kept) if (s.length == 2 && (Long) s[0] >= a && (Long) s[0] < b) { n++; m.merge((String) s[1], 1, Integer::sum); }
			dump(l.name + "-tick" + k + "-" + ms(b - a) + "ms", m);
		}
	}
	static void dump(String name, Map<String, Integer> m) {
		try { java.nio.file.Path d = java.nio.file.Path.of("fp"); java.nio.file.Files.createDirectories(d); StringBuilder b = new StringBuilder(); m.forEach((k, v) -> b.append(k).append(' ').append(v).append('\n')); java.nio.file.Files.writeString(d.resolve(System.getProperty("fp.run", "run") + "-" + name + ".txt"), b.toString()); } catch (Exception e) { say("dump " + e); }
	}
	static String top(Map<String, Long> m, int n, double per, Map<String, Integer> cnt) { StringBuilder b = new StringBuilder(); m.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue(), x.getValue())).limit(n).forEach(e -> b.append(e.getKey()).append(" x").append(cnt.get(e.getKey())).append(' ').append(String.format("%.0f%%", e.getValue() / per)).append(", ")); return b.toString(); }
	static long q(long[] a, double p) { return a.length == 0 ? 0 : a[(int) Math.min(a.length - 1, Math.floor(p * a.length))]; }
	static String ms(double n) { return String.format("%.1f", n / 1e6); }
	static long over(long[] a, long ms) { return Arrays.stream(a).filter(x -> x > ms * 1_000_000L).count(); }

	void sample() {
		int n = 0;
		while (true) {
			try { Thread.sleep(4); } catch (InterruptedException e) { return; }
			if (!sampling) continue;
			long now = System.nanoTime();
			samples.add(new Object[] {now, fold(main.getStackTrace(), 400)});
			if (++n % 12 == 0) for (var e : Thread.getAllStackTraces().entrySet()) {
				Thread th = e.getKey(); if (th == main || th.getState() != Thread.State.RUNNABLE || th == Thread.currentThread()) continue;
				String g = group(th.getName()); StackTraceElement[] s = e.getValue(); if (s.length < 3) continue;
				String tn = th.getName().toLowerCase(); if (tn.contains("netty") || !(tn.contains("c2me") || tn.contains("overworld") || tn.contains("moogs") || tn.contains("dynamicwaters") || tn.contains("country"))) continue;
				samples.add(new Object[] {now, null, g + ";" + fold(s, 400)});
			}
		}
	}
	static String fold(StackTraceElement[] s, int max) {
		StringBuilder b = new StringBuilder();
		for (int i = Math.min(s.length, max) - 1; i >= 0; i--) { String c = s[i].getClassName(); b.append(c).append('.').append(s[i].getMethodName().replace(' ', '_').replace(';', '_')); if (i > 0) b.append(';'); }
		return b.toString();
	}
}
