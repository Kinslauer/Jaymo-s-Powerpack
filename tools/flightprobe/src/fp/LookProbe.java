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
		ids.removeIf(i -> i.getNamespace().equals("jaymoskingdoms") && i.getPath().contains("story")); Object addon = Class.forName("net.fabricmc.fabric.impl.networking.server.ServerNetworkingImpl").getMethod("getAddon", ServerGamePacketListenerImpl.class).invoke(null, handler);
		for (Class<?> c = addon.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) if (Collection.class.isAssignableFrom(f.getType()) && f.getName().toLowerCase().contains("channel")) { f.setAccessible(true); @SuppressWarnings("unchecked") Collection<Object> all = (Collection<Object>) f.get(addon); all.addAll(ids); }
	}
	void join(MinecraftServer server) throws Throwable {
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes("probe".getBytes()), "probe"); CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation()); Connection connection = new Connection(PacketFlow.SERVERBOUND); channel = new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie); server.getConnection().getConnections().add(connection);
		try { for (var f : Class.forName("fuzs.forgeconfigapiport.fabric.impl.network.ConfigSync").getDeclaredFields()) if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) { f.setAccessible(true); @SuppressWarnings("unchecked") Map<Object, Object> all = (Map<Object, Object>) f.get(null); boolean set = f.getGenericType().toString().replaceFirst(".*?<", "").contains("java.util.Set"); for (Object key : new Object[] {player, connection, player.connection, player.getUUID()}) all.put(key, set ? new HashSet<>() : new LinkedHashMap<>()); } } catch (ClassNotFoundException none) { }
		player.setGameMode(GameType.CREATIVE); try { Object save = Class.forName("net.conczin.mca.server.world.data.PlayerSaveData").getMethod("get", ServerPlayer.class).invoke(null, player); save.getClass().getMethod("setEntityDataSet", boolean.class).invoke(save, true); } catch (Throwable x) { say("mca " + x); } say("held " + ask("com.jaymoskingdoms.StoryStasis", "owed", new Class<?>[] {ServerPlayer.class}, null, player)); say("joined"); next(server);
	}
	void one(Object o) {
		if (o instanceof ClientboundBundlePacket b) for (var p : b.subPackets()) one(p);
		else if (o instanceof ClientboundChunkBatchFinishedPacket) player.connection.chunkSender.onChunkBatchReceivedByClient(20);
		else if (o instanceof ClientboundKeepAlivePacket k) player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
		else if (o instanceof ClientboundPlayerPositionPacket p) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(p.id(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()));
		else if (o instanceof ClientboundDisconnectPacket d) say("KICKED " + d.reason().getString());
	}
	static Object ask(String cls, String name, Class<?>[] types, Object on, Object... args) throws Throwable { var m = Class.forName(cls).getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(on, args); }
	static final String S = "com.jaymoskingdoms.spared."; static final Identifier SPARED = Identifier.fromNamespaceAndPath("jaymoskingdoms", "spared");
	int step, waited, ground; BlockPos gate, mid; long at0; int last = -1;
	void next(MinecraftServer server) throws Throwable { level = server.getLevel(ResourceKey.create(Registries.DIMENSION, SPARED)); var land = ask(S + "SparedPlan", "now", new Class<?>[0], null);
		@SuppressWarnings({"unchecked", "rawtypes"}) Object place = Enum.valueOf((Class) Class.forName(S + "SparedPlan$Place"), "PRISON"); gate = (BlockPos) ask(S + "SparedPlan$Country", "at", new Class<?>[] {place.getClass()}, land, place);
		var f = Class.forName(S + "SparedPrison").getDeclaredField("MIDDLE"); f.setAccessible(true); mid = (BlockPos) f.get(null);
		stand = new Vec3(gate.getX() + 0.5, 150, gate.getZ() + 20.5); player.getAbilities().flying = true; player.teleportTo(level, stand.x, stand.y, stand.z, Set.of(), 0, 0, true); say("gate at " + gate + " prison at " + mid); step = 1; }
	static final String D = "com.jaymospowers.core.wounds.Downed";
	static Object field(String name) throws Throwable { var f = Class.forName(S + "SparedPrison").getDeclaredField(name); f.setAccessible(true); return f.get(null); }
	static net.minecraft.world.entity.LivingEntity body(String id) throws Throwable { return (net.minecraft.world.entity.LivingEntity) ((Map<?, ?>) field("ABOUT")).get(id); }
	static Object dead(ServerLevel l, String id) throws Throwable { return ask(S + "SparedPrison", "dead", new Class<?>[] {ServerLevel.class, String.class}, null, l, id); }
	void use(int x, int y, int z) throws Throwable { say("use " + ask(S + "SparedPrison", "use", new Class<?>[] {ServerPlayer.class, BlockPos.class}, null, player, mid.offset(x, y, z))); }
	void door(int i) throws Throwable { use((i - 2) * 6, 1, 8); }
	void how(String when) throws Throwable { say(when + ": alive " + player.isAlive() + " down " + ask(D, "isDowned", new Class<?>[] {Entity.class}, null, player) + " hp " + player.getHealth() + "/" + player.getMaxHealth() + " at " + player.position().subtract(Vec3.atLowerCornerOf(mid)) + " pack empty " + player.getInventory().isEmpty()); }
	void go(int to) { step = to; waited = 0; }
	void cmd(MinecraftServer server, String c) { say("> " + c); server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER), c); }
	boolean made(ServerLevel l, int x, int z, int r) { for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) if (l.getChunkSource().getChunkNow((x >> 4) + i, (z >> 4) + j) == null) return false; return true; }
	void hold(ServerLevel l, int x, int z, int r) throws Throwable { if (waited % 20 == 1) { var keep = Class.forName("com.jaymospowers.power.zfighter.SpaceFlight").getDeclaredField("KEEP"); keep.setAccessible(true); l.getChunkSource().addTicketWithRadius((TicketType) keep.get(null), new ChunkPos(x >> 4, z >> 4), r); } }
	void who(String when) { Map<String, String> n = new TreeMap<>(); for (Entity e : player.level().getAllEntities()) if (e instanceof net.minecraft.world.entity.Mob m && e.distanceTo(player) < 160) n.put(e.getName().getString() + "#" + e.getId(), String.format("%.0f,%.0f,%.0f hp %.0f holds %s target %s", e.getX() - mid.getX(), e.getY() - mid.getY(), e.getZ() - mid.getZ(), m.getHealth(), m.getMainHandItem(), m.getTarget() == null ? "-" : m.getTarget().getName().getString())); say(when + " player " + player.position().subtract(Vec3.atLowerCornerOf(mid)) + " hp " + player.getHealth() + " in " + player.level().dimension().identifier() + " there " + n.size()); n.entrySet().stream().limit(24).forEach(e -> say("   " + e)); }
	Vec3 off(double x, double y, double z) { return new Vec3(mid.getX() + 0.5 + x, mid.getY() + y, mid.getZ() + 0.5 + z); }
	void tick(MinecraftServer server) throws Throwable {
		if (player == null) return;
		for (Object o; (o = channel.readOutbound()) != null; ) one(o);
		if (player == null) return;
		waited++; ServerLevel now = player.level(); boolean prison = now.dimension().identifier().getPath().equals("guttering");
		if (waited % 200 == 0) say("at " + player.position() + " owed " + ask("com.jaymoskingdoms.StoryStasis", "owed", new Class<?>[] {ServerPlayer.class}, null, player) + " step " + step + " waited " + waited + " in " + now.dimension().identifier() + " mspt " + server.getAverageTickTimeNanos() / 1000000);
		if (waited > 2400) { say("STUCK at " + step); who("stuck"); server.halt(false); player = null; return; }
		switch (step) {
			case 1 -> { player.setPos(stand); player.setDeltaMovement(Vec3.ZERO); hold(level, gate.getX(), gate.getZ(), 7); if (!made(level, gate.getX(), gate.getZ(), 4) || waited < 40) return;
				Class<?> pl = Class.forName(S + "SparedPlan$Place"), co = Class.forName(S + "SparedPlan$Country"); @SuppressWarnings({"unchecked", "rawtypes"}) Object place = Enum.valueOf((Class) pl, "PRISON");
				ground = (int) ask(S + "SparedFolk", "ground", new Class<?>[] {ServerLevel.class, co, pl}, null, level, ask(S + "SparedPlan", "now", new Class<?>[0], null), place); level = now; draw("before", new Vec3(gate.getX() + 6, ground + 12, gate.getZ() + 44), new Vec3(gate.getX(), ground + 5, gate.getZ()));
				player.setGameMode(GameType.SURVIVAL); player.getInventory().setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD)); player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 100000, 3));
				// (walks through the gate itself)
				player.teleportTo(level, gate.getX() + 0.5, ground + 1, gate.getZ() + 0.5, Set.of(), 180, 0, true); go(2); }
			case 2 -> { if (!prison) return; if (waited == 1 || last < 0) { last = waited; say("inside after " + waited); } if (waited < last + 60) return; level = now; who("in the cell"); say("pack empty " + player.getInventory().isEmpty() + " silenced " + ask("com.jaymospowers.core.Silence", "is", new Class<?>[] {Entity.class}, null, player));
				draw("prison", off(34, 26, 34), off(0, 0, -4)); draw("yard", off(0, 7, 6), off(0, 3, -18)); draw("cells", off(0, 8, -14), off(0, 2, 9)); draw("cell", player.getEyePosition().add(0, 0, 1.2), player.getEyePosition().add(0, -0.3, -4)); draw("hole", player.getEyePosition().add(-1, 0, 0), player.getEyePosition().add(4, -0.2, 0));
				boolean open = (boolean) ask(S + "SparedPrison", "shot", new Class<?>[] {ServerPlayer.class, BlockPos.class}, null, player, new BlockPos(player.getBlockX(), mid.getY() + 2, mid.getZ() + 8)); say("shot " + open); go(3); }
			case 3 -> {
				if (waited % 20 == 1) player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
				if (waited == 5) player.teleportTo(now, mid.getX() + 0.5 - 6, mid.getY() + 1, mid.getZ() + 5.5, Set.of(), 180, 0, true);
				if (waited == 40) { door(0); door(2); door(4); say("store pack " + player.getInventory().getItem(4)); use(22, 1, 0); say("now " + player.getInventory().getItem(4)); }
				if (waited == 60) { player.removeAllEffects(); who("out"); body("ice").kill(now); }
				if (waited == 90) { say("ice dead " + dead(now, "ice") + " freed " + field("FREED")); }
				if (waited == 94) { var src = now.damageSources().mobAttack(body("warden")); say("safe " + player.isInvulnerableTo(now, src) + " changing " + player.isChangingDimension() + " loaded " + player.connection.hasClientLoaded() + " moves " + field("MOVES") + " cooldown " + player.damageCooldownTime + " abilities " + player.getAbilities().invulnerable); player.hasChangedDimension();
					var ev = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE; for (Class<?> c = ev.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) if (f.getName().equals("handlers")) { f.setAccessible(true); for (Object h : (Object[]) f.get(ev)) try { if (!((net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AllowDamage) h).allowDamage(player, src, 5F)) say("kept safe by " + h.getClass().getName()); } catch (Throwable x) { say("threw " + h.getClass().getName()); } } }
				if (waited == 95) player.hurtServer(now, now.damageSources().mobAttack(body("warden")), 100000F);
				if (waited == 100) { how("caught"); say("about " + ((Map<?, ?>) field("ABOUT")).keySet() + " freed " + field("FREED")); }
				if (waited == 140) { say("knocked " + ask(D, "knockOut", new Class<?>[] {ServerLevel.class, net.minecraft.world.entity.LivingEntity.class, int.class}, null, now, player, 2000)); how("down"); }
				if (waited == 145) { ask(D, "letDie", new Class<?>[] {ServerLevel.class, net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.damagesource.DamageSource.class}, null, now, player, now.damageSources().generic()); how("let die"); }
				if (waited == 150) how("after that");
				if (waited == 200) { ask(D, "knockOut", new Class<?>[] {ServerLevel.class, net.minecraft.world.entity.LivingEntity.class, int.class}, null, now, player, 2000); how("down again"); player.damageCooldownTime = 0; player.hurtServer(now, now.damageSources().fellOutOfWorld(), 100000F); how("struck"); }
				if (waited == 206) how("after that too");
				if (waited == 220) body("old").kill(now);
				if (waited == 250) { say("old dead " + dead(now, "old")); use(-3, 1, 11); say("brick too soon " + player.getInventory().isEmpty()); }
				if (waited == 320) { use(-3, 1, 11); say("brick " + player.getInventory().getNonEquipmentItems().stream().filter(s -> !s.isEmpty()).toList()); }
				if (waited == 340) { say("shot " + ask(S + "SparedPrison", "shot", new Class<?>[] {ServerPlayer.class, BlockPos.class}, null, player, new BlockPos(player.getBlockX(), mid.getY() + 2, mid.getZ() + 8))); door(0); door(2); door(4); say("freed " + field("FREED")); player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 100000, 4)); }
				if (waited >= 370 && waited % 20 == 10) { BlockPos[] stones = (BlockPos[]) field("STONES"); int i = (waited - 370) / 20; if (i < stones.length) { BlockPos p = mid.offset(stones[i]); player.teleportTo(now, p.getX() + 0.5, p.getY(), p.getZ() + 2.5, Set.of(), 180, 0, true); say("stone " + i + " " + player.gameMode.destroyBlock(p)); } }
				if (waited == 490) { go(4); last = -1; } }
			case 4 -> { if (prison) return; if (last < 0) { last = waited; how("back"); } if (waited < last + 120) return; who("after"); say("pack " + player.getInventory().getItem(4) + " book " + ask(S + "SparedBook", "read", new Class<?>[] {ServerLevel.class}, null, now).toString().replaceAll("look:\\{.*?\\},", "")); say("DONE"); server.halt(false); player = null; }
			case 5 -> { if (waited == 1) cmd(server, "pangaea walk spared_east"); if (waited < 40 || now == level) return; hold(now, player.getBlockX(), player.getBlockZ(), 9); if (!made(now, player.getBlockX(), player.getBlockZ(), 7)) return; level = now; cmd(server, "pangaea here"); say("walked to " + player.position()); go(6); }
			case 6 -> { hold(now, player.getBlockX(), player.getBlockZ(), 9); player.getAbilities().flying = true; if (waited == 900) { mid = player.blockPosition(); who("the east's hold"); cmd(server, "pangaea raid"); } if (waited == 1300) { who("raided"); Vec3 a = player.position(); draw("joined", a.add(70, 60, 70), a); go(7); } }
			default -> { say("DONE"); server.halt(false); player = null; }
		}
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
