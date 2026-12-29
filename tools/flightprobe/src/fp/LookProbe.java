package fp;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Scratch: goes to each of the times on the ring with a stand-in player, says what goes on there, and draws it. */
public final class LookProbe implements ModInitializer {
	static void say(String s) { System.out.println("[fp] " + s); }
	ServerPlayer player; EmbeddedChannel channel; int t = -1; boolean joined;
	String[] keys = System.getProperty("fp.times", "long,tink").split(","); int which = -1, slot; ServerLevel level; Object time; Vec3 stand;
	static volatile long beat; static volatile Thread main;
	/** What the workers are at: the deepest ten frames of ours or the game's that say most, counted. */
	static final Map<String, Integer> WORK = new java.util.concurrent.ConcurrentHashMap<>(); static volatile int looks;
	static void work() { Thread w = new Thread(() -> { while (true) { try { Thread.sleep(250); } catch (InterruptedException e) { return; } looks++; Thread.getAllStackTraces().forEach((th, st) -> { if (th == main || th.getState() != Thread.State.RUNNABLE || st.length < 6) return; String n = th.getName().replaceAll("[0-9]+", "#"); if (!n.toLowerCase().matches(".*(c2me|worker|chunk|forkjoin|fork).*")) return; StringBuilder o = new StringBuilder(n); int k = 0; String last = ""; for (var e : st) { String c = e.getClassName(); if (c.startsWith("java") || c.startsWith("jdk") || c.startsWith("it.unimi")) continue; String x = c.substring(c.lastIndexOf('.') + 1) + "." + e.getMethodName().replaceAll("[$][a-z0-9]{6,8}[$]", "~"); if (x.equals(last)) continue; last = x; o.append(" < ").append(x); if (++k > 9) break; } WORK.merge(o.toString(), 1, Integer::sum); }); } }, "work"); w.setDaemon(true); w.start(); }
	static void worked(String when) { say("WORK " + when + " looks " + looks); WORK.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(28).forEach(e -> say("  " + e.getValue() + " " + e.getKey())); WORK.clear(); looks = 0; }
	static void watch() { work(); Thread w = new Thread(() -> { int told = 0; long last = 0; while (told < 14) { try { Thread.sleep(700); } catch (InterruptedException e) { return; } long b = beat; if (b == 0 || System.nanoTime() - b < 1_500_000_000L) continue; told++; StringBuilder o = new StringBuilder("[fp] STALL " + (System.nanoTime() - b) / 1_000_000 + " ms"); int i = 0; for (StackTraceElement e : main.getStackTrace()) { if (i++ > 34) break; o.append("\n[fp]    ").append(e); } System.out.println(o); try { Thread.sleep(b == last ? 5000 : 0); } catch (InterruptedException e) { return; } last = b; } }, "watch"); w.setDaemon(true); w.start(); }
	@Override public void onInitialize() {
		watch();
		ServerTickEvents.END_SERVER_TICK.register(s -> { try { if (!joined) { joined = true; join(s); } else tick(s); main = Thread.currentThread(); beat = System.nanoTime(); } catch (Throwable x) { for (Throwable c = x; c != null; c = c.getCause()) { say("FAIL " + c); for (int i = 0; i < Math.min(14, c.getStackTrace().length); i++) say("  " + c.getStackTrace()[i]); } s.halt(false); } });
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.INIT.register((handler, server) -> { try { channels(handler); } catch (Throwable x) { say("channels " + x); } });
	}
	static void channels(ServerGamePacketListenerImpl handler) throws Throwable {
		Set<Identifier> ids = new LinkedHashSet<>(); Class<?> reg = Class.forName("net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl");
		for (var f : reg.getDeclaredFields()) { if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType() != reg) continue; f.setAccessible(true); Object r = f.get(null);
			for (var g : reg.getDeclaredFields()) { if (!Map.class.isAssignableFrom(g.getType()) || java.lang.reflect.Modifier.isStatic(g.getModifiers())) continue; g.setAccessible(true); for (Object k : ((Map<?, ?>) g.get(r)).keySet()) if (k instanceof Identifier i) ids.add(i); } }
		Object addon = Class.forName("net.fabricmc.fabric.impl.networking.server.ServerNetworkingImpl").getMethod("getAddon", ServerGamePacketListenerImpl.class).invoke(null, handler);
		for (Class<?> c = addon.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) if (Collection.class.isAssignableFrom(f.getType()) && f.getName().toLowerCase().contains("channel")) { f.setAccessible(true); @SuppressWarnings("unchecked") Collection<Object> all = (Collection<Object>) f.get(addon); all.addAll(ids); }
	}
	void join(MinecraftServer server) throws Throwable {
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes("probe".getBytes()), "probe"); CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation()); Connection connection = new Connection(PacketFlow.SERVERBOUND); channel = new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie); server.getConnection().getConnections().add(connection);
		try { for (var f : Class.forName("fuzs.forgeconfigapiport.fabric.impl.network.ConfigSync").getDeclaredFields()) if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) { f.setAccessible(true); @SuppressWarnings("unchecked") Map<Object, Object> all = (Map<Object, Object>) f.get(null); boolean set = f.getGenericType().toString().replaceFirst(".*?<", "").contains("java.util.Set"); for (Object key : new Object[] {player, connection, player.connection, player.getUUID()}) all.put(key, set ? new HashSet<>() : new LinkedHashMap<>()); } } catch (ClassNotFoundException none) { }
		player.setGameMode(GameType.CREATIVE); say("joined"); next(server);
	}
	void one(Object o) {
		if (o instanceof ClientboundBundlePacket b) for (var p : b.subPackets()) one(p);
		else if (o instanceof ClientboundChunkBatchFinishedPacket) player.connection.chunkSender.onChunkBatchReceivedByClient(20);
		else if (o instanceof ClientboundKeepAlivePacket k) player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
		else if (o instanceof ClientboundPlayerPositionPacket p) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(p.id(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()));
		else if (o instanceof ClientboundDisconnectPacket d) say("KICKED " + d.reason().getString());
	}
	static Object ask(String cls, String name, Class<?>[] types, Object on, Object... args) throws Throwable { var m = Class.forName(cls).getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(on, args); }
	/** Each look: name, place, from (off its middle and ground), to. */
	static final Object[][] LOOKS = {
		{"city", "CITY", -150, 46, -110, -40, 0, -10}, {"gate", "CITY", -112, 5, -44, -70, 4, -38}, {"citytop", "CITY", 0, 150, 60, 0, 0, 0},
		{"town", "TOWN", 62, 26, 34, 0, 2, 0}, {"war", "TOWN", 4, 3, -22, 0, 3, -40}, {"towntop", "TOWN", 0, 95, 30, 0, 0, 0},
		{"foundry", "FOUNDRY", -76, 34, 40, 0, 6, 0}, {"hall", "FOUNDRY", -26, 4, 6, -26, 3, -22},
		{"field", "FIELD", 34, 14, 26, 0, 1, 0}, {"line", "FIELD", 60, 60, 150, -10, 0, 20}, {"ridge", "RIDGE", 40, 14, 40, 0, 6, 0},
		{"prison", "PRISON", 6, 12, 44, 0, 5, 0}, {"under", "UNDER", -12, -29, 6, 4, -31, -2}, {"stair", "UNDER", -62, 6, 10, -46, 0, 0}};
	String[] places = {"CITY", "TOWN", "FOUNDRY", "FIELD", "RIDGE", "PRISON", "UNDER"}; Object land; long began; static final String S = "com.jaymoskingdoms.spared.";
	void next(MinecraftServer server) throws Throwable {
		if (++which >= places.length) { say("DONE"); server.halt(false); joined = true; player = null; return; }
		level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymoskingdoms", "spared")));
		if (land == null) { long n = System.nanoTime(); land = ask(S + "SparedPlan", "now", new Class<?>[0], null); say("laid out in " + (System.nanoTime() - n) / 1000000 + " ms: " + land); }
		@SuppressWarnings({"unchecked", "rawtypes"}) Object place = Enum.valueOf((Class) Class.forName(S + "SparedPlan$Place"), places[which]);
		BlockPos at = (BlockPos) ask(S + "SparedPlan$Country", "at", new Class<?>[] {place.getClass()}, land, place); stand = new Vec3(at.getX() + 0.5, 150, at.getZ() + 0.5); began = System.nanoTime();
		say("##### " + places[which] + " at " + at); t = 0; player.getAbilities().flying = true; player.teleportTo(level, stand.x, stand.y, stand.z, Set.of(), 0, 0, true);
	}
	void tick(MinecraftServer server) throws Throwable {
		if (player == null) return;
		for (Object o; (o = channel.readOutbound()) != null; ) one(o);
		if (player == null) return;
		t++; if (player.level() != level) { say("player is in " + player.level().dimension().identifier() + " at " + t); next(server); return; }
		player.setPos(stand); player.setDeltaMovement(Vec3.ZERO); player.fallDistance = 0;
		int r = 8, have = 0, all = 0; for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) { all++; if (level.getChunkSource().getChunkNow(((int) stand.x >> 4) + x, ((int) stand.z >> 4) + z) != null) have++; }
		if (t % 20 == 1) { var keep = Class.forName("com.jaymospowers.power.zfighter.SpaceFlight").getDeclaredField("KEEP"); keep.setAccessible(true); level.getChunkSource().addTicketWithRadius((TicketType) keep.get(null), new ChunkPos((int) Math.floor(stand.x) >> 4, (int) Math.floor(stand.z) >> 4), 11); }
		if (t % 200 == 0) say(t + " chunks " + have + "/" + all + " mspt " + server.getAverageTickTimeNanos() / 1000000);
		if (have < all && t < 3000) return;
		say("made in " + (System.nanoTime() - began) / 1000000000 + " s, " + have + "/" + all);
		int ground = 64; for (var e : ((Map<?, ?>) level.getChunk((int) Math.floor(stand.x) >> 4, (int) Math.floor(stand.z) >> 4).getAllStarts()).entrySet()) { Object start = e.getValue(); if (e.getKey().getClass().getName().contains("spared")) { for (Object piece : (List<?>) ((net.minecraft.world.level.levelgen.structure.StructureStart) start).getPieces()) if (piece.getClass().getName().contains("Drawn")) { var f = piece.getClass().getDeclaredField("middle"); f.setAccessible(true); ground = ((BlockPos) f.get(piece)).getY(); } } }
		say("ground " + ground); Map<String, Integer> n = new TreeMap<>(); for (Entity e : level.getAllEntities()) n.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum); say("there: " + n);
		for (Object[] l : LOOKS) if (l[1].equals(places[which])) draw((String) l[0], new Vec3(stand.x + (int) l[2], ground + (int) l[3], stand.z + (int) l[4]), new Vec3(stand.x + (int) l[5], ground + (int) l[6], stand.z + (int) l[7]));
		next(server);
	}
	int over;
	/** A picture from {@code from} to {@code to} of the blocks there, in their map colours; people as posts. Printed as a PNG in base64. */
	void draw(String name, Vec3 from, Vec3 to) throws Throwable {
		int w = 640, h = 360; var img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB); Vec3 f = to.subtract(from).normalize(), r = f.cross(new Vec3(0, 1, 0)).normalize(), u = r.cross(f); long t0 = System.nanoTime();
		var pos = new BlockPos.MutableBlockPos(); List<Object[]> folk = new ArrayList<>(); for (Entity e : level.getAllEntities()) if (e != player) folk.add(new Object[] {e.getBoundingBox(), e instanceof net.minecraft.world.entity.Mob ? 0xFF3030 : 0x30FFFF});
		for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
			Vec3 d = f.add(r.scale((px - w / 2.0) / (h * 0.62))).add(u.scale((h / 2.0 - py) / (h * 0.62))).normalize(); double best = 260; int colour = 0x9CC0E0; double shade = 1;
			int x = (int) Math.floor(from.x), y = (int) Math.floor(from.y), z = (int) Math.floor(from.z), sx = d.x > 0 ? 1 : -1, sy = d.y > 0 ? 1 : -1, sz = d.z > 0 ? 1 : -1, side = 0;
			double dx = Math.abs(1 / d.x), dy = Math.abs(1 / d.y), dz = Math.abs(1 / d.z), tx = (sx > 0 ? x + 1 - from.x : from.x - x) * dx, ty = (sy > 0 ? y + 1 - from.y : from.y - y) * dy, tz = (sz > 0 ? z + 1 - from.z : from.z - z) * dz, far = 0; double glass = 0;
			while (far < 260) { if (tx < ty && tx < tz) { far = tx; tx += dx; x += sx; side = 0; } else if (ty < tz) { far = ty; ty += dy; y += sy; side = 1; } else { far = tz; tz += dz; z += sz; side = 2; }
				if (y < -50 || y > 300) { if (y < -50 && sy < 0 || y > 300 && sy > 0) break; continue; }
				var c = level.getChunkSource().getChunkNow(x >> 4, z >> 4); if (c == null) break; BlockState s = c.getBlockState(pos.set(x, y, z)); if (s.isAir()) continue; int m = s.getMapColor(level, pos).col; String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
				if (id.contains("glass")) { glass += 0.25; if (glass < 0.8) continue; m = 0xA0D0F0; } if (m == 0) { if (id.contains("lantern") || id.contains("torch")) m = 0xFFE060; else continue; }
				best = far; colour = m; shade = side == 1 ? (sy < 0 ? 1.0 : 0.5) : side == 0 ? 0.8 : 0.65; if (id.contains("lantern") || id.contains("torch") || id.contains("froglight")) { colour = 0xFFE060; shade = 1; } break; }
			for (Object[] one : folk) { var hit = ((net.minecraft.world.phys.AABB) one[0]).clip(from, from.add(d.scale(260))); if (hit.isPresent() && hit.get().distanceTo(from) < best) { best = hit.get().distanceTo(from); colour = (int) one[1]; shade = 1; } }
			double fog = Math.min(0.75, best / 260); int out = 0; for (int k = 16; k >= 0; k -= 8) { double v = (colour >> k & 255) * shade * (1 - fog) + (0x9CC0E0 >> k & 255) * fog + (glass > 0 && best < 260 ? 12 * glass : 0); out |= (int) Math.min(255, v) << k; } img.setRGB(px, py, out);
		}
		var b = new java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(img, "png", b); String s = Base64.getEncoder().encodeToString(b.toByteArray()); say("drew " + name + " " + b.size() + " in " + (System.nanoTime() - t0) / 1000000 + " ms");
		for (int i = 0; i < s.length(); i += 4000) say("PNG " + name + " " + s.substring(i, Math.min(s.length(), i + 4000)));
	}
}
