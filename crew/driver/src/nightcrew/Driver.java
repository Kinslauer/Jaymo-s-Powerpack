package nightcrew;
import com.google.gson.*;
import com.mojang.blaze3d.platform.*;
import com.sun.net.httpserver.*;
import java.io.File;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;

/** A door for a tester outside the game: presses real keys, moves the mouse, reads the screen and films. Local only. */
public class Driver implements ClientModInitializer {
	public static final Set<Integer> HELD = ConcurrentHashMap.newKeySet();
	static final ScheduledExecutorService CLOCK = Executors.newScheduledThreadPool(2, r -> { Thread t = new Thread(r, "nightcrew"); t.setDaemon(true); return t; });
	static volatile boolean filming; static volatile int frame; static volatile int pending;
	interface Call { JsonElement go(Map<String, String> q) throws Exception; }

	@Override public void onInitializeClient() {
		try {
			HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.getInteger("nightcrew.port", 8790)), 0);
			s.setExecutor(Executors.newFixedThreadPool(6, r -> { Thread t = new Thread(r, "nightcrew-http"); t.setDaemon(true); return t; }));
			on(s, "/state", q -> game(() -> state(q)));
			on(s, "/screen", q -> game(Driver::screen));
			on(s, "/keys", q -> game(() -> keys(q.getOrDefault("q", ""))));
			on(s, "/key", q -> key(q));
			on(s, "/mouse", q -> mouse(q));
			on(s, "/scroll", q -> game(() -> { mc().mouseHandler.onScroll(win(), 0, d(q, "by", 1)); return ok(); }));
			on(s, "/cursor", q -> game(() -> { cursor(d(q, "x", 0), d(q, "y", 0)); return ok(); }));
			on(s, "/type", q -> game(() -> { q.get("text").codePoints().forEach(c -> mc().keyboardHandler.charTyped(win(), new CharacterEvent(c))); return ok(); }));
			on(s, "/look", q -> look(q));
			on(s, "/cmd", q -> game(() -> { mc().player.connection.sendCommand(q.get("c")); return ok(); }));
			on(s, "/say", q -> game(() -> { mc().player.connection.sendChat(q.get("c")); return ok(); }));
			on(s, "/shot", q -> shot(new File(q.get("file"))));
			on(s, "/film", q -> film(q));
			on(s, "/cut", q -> { filming = false; JsonObject o = ok(); o.addProperty("frames", frame); return o; });
			// (as Esc does it: the screen tells the server it is shut, or whoever you talked to goes on standing there)
			on(s, "/close", q -> game(() -> { Screen open = mc().gui.screen(); if (open != null) open.onClose(); mc().gui.setScreen(null); return ok(); }));
			on(s, "/hud", q -> game(() -> { if (q.containsKey("show") && Boolean.parseBoolean(q.get("show")) == mc().gui.hud.isHidden()) mc().gui.hud.toggle(); JsonObject o = ok(); o.addProperty("shown", !mc().gui.hud.isHidden()); return o; }));
			on(s, "/camera", q -> game(() -> { JsonObject o = ok(); o.addProperty("camera", mc().options.getCameraType().name()); return o; }));
			on(s, "/peek", q -> game(() -> { JsonObject o = ok(); o.addProperty("value", Peek.read(q.get("class"), q.get("field"))); return o; }));
			on(s, "/mute", q -> game(() -> { // every shared key counts as kept, in this run only: nothing is written to the player's file
				java.lang.reflect.Field k = Class.forName("com.jaymospowers.client.KeyClashes").getDeclaredField("keep"); k.setAccessible(true);
				k.set(null, new HashSet<String>() { @Override public boolean contains(Object o) { return true; } }); return ok(); }));
			on(s, "/join", q -> game(() -> { if (mc().gui.overlay() != null) throw new IllegalStateException("still loading");
				String a = q.getOrDefault("at", "127.0.0.1:25565");
				var d = new net.minecraft.client.multiplayer.ServerData("Crew", a, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
				d.setResourcePackStatus(net.minecraft.client.multiplayer.ServerData.ServerPackStatus.ENABLED);
				net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc(), net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(a), d, false, null); return ok(); }));
			s.start();
		} catch (Exception e) { throw new RuntimeException(e); }
	}
	static Minecraft mc() { return Minecraft.getInstance(); }
	static long win() { return mc().getWindow().handle(); }
	static JsonObject ok() { JsonObject o = new JsonObject(); o.addProperty("ok", true); return o; }
	static double d(Map<String, String> q, String k, double v) { return q.containsKey(k) ? Double.parseDouble(q.get(k)) : v; }
	static JsonElement game(Callable<JsonElement> c) throws Exception {
		CompletableFuture<JsonElement> f = new CompletableFuture<>();
		mc().execute(() -> { try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); } });
		return f.get(60, TimeUnit.SECONDS);
	}
	static void on(HttpServer s, String path, Call c) {
		s.createContext(path, x -> {
			int code = 200; String out;
			try {
				Map<String, String> q = new HashMap<>();
				String raw = x.getRequestURI().getRawQuery();
				if (raw != null) for (String p : raw.split("&")) { int i = p.indexOf('='); if (i > 0) q.put(p.substring(0, i), URLDecoder.decode(p.substring(i + 1), StandardCharsets.UTF_8)); }
				out = c.go(q).toString();
			} catch (Throwable t) { code = 500; Throwable r = t instanceof ExecutionException && t.getCause() != null ? t.getCause() : t; JsonObject o = new JsonObject(); o.addProperty("error", r.toString()); out = o.toString(); }
			byte[] b = out.getBytes(StandardCharsets.UTF_8);
			x.getResponseHeaders().add("Content-Type", "application/json"); x.sendResponseHeaders(code, b.length);
			try (var os = x.getResponseBody()) { os.write(b); }
		});
	}

	// ---- hands
	static int mods() { int m = 0; if (HELD.contains(InputConstants.KEY_LSHIFT)) m |= InputConstants.MOD_SHIFT; if (HELD.contains(InputConstants.KEY_LCONTROL)) m |= InputConstants.MOD_CONTROL; if (HELD.contains(InputConstants.KEY_LALT)) m |= InputConstants.MOD_ALT; return m; }
	static void press(int scan, int action) {
		if (action == 1) HELD.add(scan); else HELD.remove(scan);
		int code = org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyFromScancode(scan, (short) 0, true);
		mc().keyboardHandler.keyPress(win(), action, new KeyEvent(scan, code, mods()));
	}
	/** key=key.keyboard.g (or a control's own name, such as key.jump); ms to hold, or action=down/up. */
	static JsonElement key(Map<String, String> q) throws Exception {
		String n = q.get("key"); InputConstants.Key k = null;
		KeyMapping m = KeyMapping.get(n);
		if (m != null) k = InputConstants.getKey(m.saveString());
		if (k == null) k = InputConstants.getKey(n);
		if (k.getType() == InputConstants.Type.MOUSE) { Map<String, String> r = new HashMap<>(q); r.put("button", "" + k.getValue()); return mouse(r); }
		if (k.getValue() <= 0) throw new IllegalArgumentException(n + " has no key");
		int v = k.getValue(); String a = q.getOrDefault("action", "tap");
		if (!a.equals("up")) game(() -> { press(v, 1); return ok(); });
		if (a.equals("tap")) { Thread.sleep((long) d(q, "ms", 80)); ticked(); }
		if (!a.equals("down")) { game(() -> { press(v, 0); return ok(); }); ticked(); }
		JsonObject o = ok(); o.addProperty("key", k.getName()); return o;
	}
	/** Until the game has run a tick of its own, so that what is held now was held in one: at 3 frames a second a short tap, or the gap between two, fell between two ticks and never was. */
	static void ticked() throws Exception {
		int was = age(); long end = System.currentTimeMillis() + 1500;
		while (age() == was && System.currentTimeMillis() < end) Thread.sleep(10);
	}
	static int age() { LocalPlayer p = mc().player; return p == null ? -1 : p.tickCount; }
	static JsonElement mouse(Map<String, String> q) throws Exception {
		String b = q.getOrDefault("button", "left");
		int v = switch (b) { case "left" -> InputConstants.MOUSE_BUTTON_LEFT; case "right" -> InputConstants.MOUSE_BUTTON_RIGHT; case "middle" -> InputConstants.MOUSE_BUTTON_MIDDLE; default -> Integer.parseInt(b); };
		if (q.containsKey("x")) { game(() -> { cursor(d(q, "x", 0), d(q, "y", 0)); return ok(); }); Thread.sleep(60); }
		String a = q.getOrDefault("action", "tap");
		if (!a.equals("up")) game(() -> { mc().mouseHandler.onButton(win(), new MouseButtonInfo(v, mods()), 1); return ok(); });
		if (a.equals("tap")) Thread.sleep((long) d(q, "ms", 80));
		if (!a.equals("down")) game(() -> { mc().mouseHandler.onButton(win(), new MouseButtonInfo(v, mods()), 0); return ok(); });
		return ok();
	}
	/** In the screen's own units (what /screen gives). */
	static void cursor(double x, double y) {
		Window w = mc().getWindow();
		double px = x * w.getScreenWidth() / w.getGuiScaledWidth(), py = y * w.getScreenHeight() / w.getGuiScaledHeight();
		mc().mouseHandler.onMove(win(), px, py, px - mc().mouseHandler.xpos(), py - mc().mouseHandler.ypos());
	}
	static JsonElement look(Map<String, String> q) throws Exception {
		float[] to = new float[2], from = new float[2];
		game(() -> {
			LocalPlayer p = mc().player; from[0] = p.getYRot(); from[1] = p.getXRot();
			if (q.containsKey("x")) { Vec3 v = new Vec3(d(q, "x", 0), d(q, "y", 0), d(q, "z", 0)).subtract(eyes(p)); to[0] = (float) Math.toDegrees(Math.atan2(-v.x, v.z)); to[1] = (float) -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z))); }
			else if (q.containsKey("id")) { Entity e = mc().level.getEntity((int) d(q, "id", 0)); Vec3 v = e.getBoundingBox().getCenter().subtract(eyes(p)); to[0] = (float) Math.toDegrees(Math.atan2(-v.x, v.z)); to[1] = (float) -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z))); }
			else { to[0] = (float) d(q, "yaw", from[0]) + (float) d(q, "dyaw", 0); to[1] = (float) d(q, "pitch", from[1]) + (float) d(q, "dpitch", 0); }
			return ok(); });
		// (by the clock, not by frames: at 5 frames a second a counted turn goes on long after its time, and spoils the next aim)
		double ms = d(q, "ms", 0); long start = System.currentTimeMillis(); float turn = net.minecraft.util.Mth.wrapDegrees(to[0] - from[0]);
		for (float t = 0; t < 1;) { t = ms <= 0 ? 1 : (float) Math.min(1, (System.currentTimeMillis() - start) / ms); float ft = t * t * (3 - 2 * t);
			game(() -> { aim(mc().player, from[0] + turn * ft, from[1] + (to[1] - from[1]) * ft); return ok(); }); if (t < 1) Thread.sleep(20); }
		return ok();
	}

	/** Where the crosshair starts from. MCA scales the eyes' height to the character's, and only getEyePosition(float) asks for that: the plain one left every aim of a short one a quarter of a block too low. */
	static Vec3 eyes(LocalPlayer p) { return p.getEyePosition(1); }
	/** As the mouse turns him, so a camera of another mod's comes along; then exactly, whatever that made of it. */
	static void aim(LocalPlayer p, float yaw, float pitch) {
		p.turn(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot()) / 0.15, (pitch - p.getXRot()) / 0.15);
		p.setYRot(yaw); p.setXRot(pitch);
	}

	// ---- eyes
	static JsonElement shot(File f) throws Exception {
		CompletableFuture<JsonElement> done = new CompletableFuture<>();
		f.getParentFile().mkdirs();
		mc().execute(() -> Screenshot.takeScreenshot(mc().gameRenderer.mainRenderTarget(), img -> CLOCK.execute(() -> {
			try (img) { img.writeToFile(f); JsonObject o = ok(); o.addProperty("file", f.getPath()); done.complete(o); } catch (Throwable t) { done.completeExceptionally(t); } })));
		return done.get(60, TimeUnit.SECONDS);
	}
	/** Saves numbered pictures into dir, every "every" ms, until /cut; stamps.txt holds when each was taken. */
	static JsonElement film(Map<String, String> q) {
		File dir = new File(q.get("dir")); dir.mkdirs(); filming = true; frame = 0; pending = 0; long start = System.currentTimeMillis();
		Runnable[] r = new Runnable[1]; long every = (long) d(q, "every", 100);
		r[0] = () -> { if (!filming) return;
			if (pending < 4) { pending++; mc().execute(() -> { int n = frame++; long at = System.currentTimeMillis() - start;
				Screenshot.takeScreenshot(mc().gameRenderer.mainRenderTarget(), img -> CLOCK.execute(() -> { try (img) { img.writeToFile(new File(dir, String.format("%05d.png", n)));
					synchronized (Driver.class) { java.nio.file.Files.writeString(dir.toPath().resolve("stamps.txt"), n + " " + at + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND); } } catch (Exception e) { e.printStackTrace(); } finally { pending--; } })); }); }
			CLOCK.schedule(r[0], every, TimeUnit.MILLISECONDS); };
		CLOCK.execute(r[0]); return ok();
	}
	static JsonArray nums(double... v) { JsonArray a = new JsonArray(); for (double x : v) a.add(Math.round(x * 100) / 100.0); return a; }
	static String item(ItemStack s) { return s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()) + (s.getCount() > 1 ? " x" + s.getCount() : "") + " \"" + s.getHoverName().getString() + "\""; }
	static JsonObject state(Map<String, String> q) {
		JsonObject o = new JsonObject(); Minecraft mc = mc(); o.addProperty("fps", mc.getFps());
		Screen sc = mc.gui.screen(); o.addProperty("screen", sc == null ? null : sc.getClass().getName() + " \"" + sc.getTitle().getString() + "\"");
		o.addProperty("loading", mc.gui.overlay() != null);
		LocalPlayer p = mc.player; if (p == null) return o;
		o.add("pos", nums(p.getX(), p.getY(), p.getZ())); o.add("look", nums(net.minecraft.util.Mth.wrapDegrees(p.getYRot()), p.getXRot())); o.addProperty("world", mc.level.dimension().identifier().toString());
		o.addProperty("biome", mc.level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
		o.addProperty("light", mc.level.getMaxLocalRawBrightness(p.blockPosition())); o.addProperty("ground", p.onGround()); o.addProperty("pose", p.getPose().name());
		o.addProperty("health", p.getHealth() + "/" + p.getMaxHealth()); o.addProperty("food", p.getFoodData().getFoodLevel()); o.addProperty("dead", p.isDeadOrDying());
		o.addProperty("hand", item(p.getMainHandItem())); o.addProperty("offhand", item(p.getOffhandItem()));
		JsonArray ef = new JsonArray(); p.getActiveEffects().forEach(e -> ef.add(e.getEffect().getRegisteredName() + " " + e.getAmplifier() + " " + e.getDuration())); o.add("effects", ef);
		JsonArray bag = new JsonArray(); for (int i = 0; i < p.getInventory().getContainerSize(); i++) { String s = item(p.getInventory().getItem(i)); if (!s.isEmpty()) bag.add(i + ": " + s); } o.add("bag", bag);
		HitResult h = mc.hitResult;
		if (h instanceof EntityHitResult e) o.addProperty("aim", "entity " + e.getEntity().getId() + " " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType()));
		else if (h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK) o.addProperty("aim", "block " + BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(b.getBlockPos()).getBlock()) + " at " + b.getBlockPos().toShortString());
		double r = d(q, "r", 32); List<Entity> near = new ArrayList<>(); for (Entity e : mc.level.entitiesForRendering()) if (e != p && e.distanceTo(p) <= r && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().contains(q.getOrDefault("kind", ""))) near.add(e);
		near.sort(Comparator.comparingDouble(e -> e.distanceTo(p))); JsonArray en = new JsonArray(); int n = 0;
		for (Entity e : near) { if (++n > 40) { en.add("... " + (near.size() - 40) + " more"); break; } en.add(e.getId() + " " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + " \"" + e.getName().getString() + "\" " + nums(e.getX(), e.getY(), e.getZ()) + " d=" + Math.round(e.distanceTo(p) * 10) / 10.0 + (e instanceof LivingEntity l ? " hp=" + l.getHealth() + "/" + l.getMaxHealth() : "")); }
		o.add("near", en);
		o.addProperty("riding", p.getVehicle() == null ? "" : BuiltInRegistries.ENTITY_TYPE.getKey(p.getVehicle().getType()).toString());
		// (the line over the hotbar, while it shows)
		try { var w = mc.gui.hud.getClass().getDeclaredField("overlayMessageString"); w.setAccessible(true); var left = mc.gui.hud.getClass().getDeclaredField("overlayMessageTime"); left.setAccessible(true);
			Object v = w.get(mc.gui.hud); o.addProperty("words", v != null && left.getInt(mc.gui.hud) > 0 ? ((net.minecraft.network.chat.Component) v).getString() : ""); } catch (ReflectiveOperationException e) { o.addProperty("words", "?" + e); }
		JsonArray chat = new JsonArray();
		try { var f = ChatComponent.class.getDeclaredField("allMessages"); f.setAccessible(true); Object hud = mc.gui.hud; ChatComponent cc = null;
			for (var m : hud.getClass().getMethods()) if (m.getReturnType() == ChatComponent.class && m.getParameterCount() == 0) cc = (ChatComponent) m.invoke(hud);
			List<?> l = (List<?>) f.get(cc); for (int i = Math.min((int) d(q, "chat", 8), l.size()) - 1; i >= 0; i--) chat.add(((net.minecraft.client.multiplayer.chat.GuiMessage) l.get(i)).content().getString());
		} catch (Throwable t) { chat.add("?" + t); } o.add("chat", chat);
		return o;
	}
	static void walk(GuiEventListener g, JsonArray a, int deep) {
		if (deep > 8 || a.size() > 250) return;
		JsonObject o = new JsonObject(); var r = g.getRectangle(); String text = null;
		if (g instanceof AbstractWidget w) { if (!w.visible) return; text = w.getMessage().getString(); if (!w.active) o.addProperty("off", true); if (g instanceof EditBox e) o.addProperty("value", e.getValue()); }
		if (!(g instanceof Screen)) { o.addProperty("is", g.getClass().getSimpleName()); if (text != null) o.addProperty("text", text); o.add("at", nums(r.left() + r.width() / 2.0, r.top() + r.height() / 2.0)); o.add("size", nums(r.width(), r.height())); a.add(o); }
		if (g instanceof ContainerEventHandler c) for (GuiEventListener k : List.copyOf(c.children())) walk(k, a, deep + 1);
	}
	static JsonElement screen() {
		JsonObject o = new JsonObject(); Screen s = mc().gui.screen(); if (s == null) { o.addProperty("screen", "none"); return o; }
		o.addProperty("screen", s.getClass().getName()); o.addProperty("title", s.getTitle().getString()); o.add("size", nums(s.width, s.height));
		JsonArray a = new JsonArray(); walk(s, a, 0); o.add("parts", a);
		if (s instanceof AbstractContainerScreen<?> c) { int l = 0, t = 0; try { for (String[] n : new String[][] {{"leftPos", "topPos"}}) { var f = AbstractContainerScreen.class.getDeclaredField(n[0]); f.setAccessible(true); l = f.getInt(c); f = AbstractContainerScreen.class.getDeclaredField(n[1]); f.setAccessible(true); t = f.getInt(c); } } catch (Exception e) { o.addProperty("slotError", e.toString()); }
			JsonArray sl = new JsonArray(); for (Slot x : c.getMenu().slots) if (x.isActive() && x.hasItem()) sl.add(x.index + " @" + (l + x.x + 8) + "," + (t + x.y + 8) + " " + item(x.getItem())); o.add("slots", sl); }
		return o;
	}
	static JsonElement keys(String find) {
		JsonArray a = new JsonArray(); String f = find.toLowerCase(Locale.ROOT);
		for (KeyMapping k : mc().options.keyMappings) { String s = k.getName() + " | " + net.minecraft.network.chat.Component.translatable(k.getName()).getString() + " | " + k.saveString() + " | " + k.getCategory().label().getString(); if (s.toLowerCase(Locale.ROOT).contains(f)) a.add(s); }
		return a;
	}
}
