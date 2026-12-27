package com.jaymospowers.farland;

import com.jaymospowers.client.LowEndMode;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.block.state.BlockState;

/** Scratch: says what Distant Horizons has round the player, and takes pictures. */
public class FarProbeClient implements ClientModInitializer {
	private int t, all;
	private Thread looker;

	static void say(String s) { System.out.println("[far] " + s); }

	@Override
	public void onInitializeClient() {
		if (!FabricLoader.getInstance().isModLoaded("distanthorizons")) return;
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (++all % 200 == 0) say("client " + all + " screen " + mc.gui.screen() + " level " + mc.level);
			if (mc.player == null || mc.level == null) { if (all > 6000) mc.stop(); return; }
			t++;
			if (t % 200 == 0) say("low-end " + LowEndMode.on() + " fps " + mc.getFps());
			if (t == 40) { mc.player.connection.sendCommand("gamemode spectator"); mc.player.connection.sendCommand("tp @s 0 170 0 -90 10"); }
			if (mc.gui.screen() != null && t % 20 == 0) mc.gui.setScreen(null);
			if (t % 400 == 0 && (looker == null || !looker.isAlive())) { looker = new Thread(() -> { try { look(mc); } catch (Throwable e) { say("look " + e); e.printStackTrace(); } }, "far-look"); looker.setDaemon(true); looker.start(); }
			else if (t % 400 == 0) { StringBuilder b = new StringBuilder("look is stuck:"); for (var e : looker.getStackTrace()) b.append("\n  ").append(e); say(b.toString()); }
			if (t % 200 == 0) try {
				Class<?> c = Class.forName("com.jaymospowers.client.farland.FarLandClient"); StringBuilder b = new StringBuilder("client has");
				for (String n : new String[] {"world", "file", "HAVE", "UNFINISHED", "ASKED"}) { var f = c.getDeclaredField(n); f.setAccessible(true); Object v = f.get(null); b.append(' ').append(n).append('=').append(v instanceof java.util.Collection<?> q ? q.size() : v); }
				say(b.toString());
			} catch (Exception e) { say("" + e); }
			if (t == 1200 || t == 3300) Screenshot.grab(mc.gameDirectory, mc.gameRenderer.mainRenderTarget(), m -> say("shot " + m.getString()));
			if (t >= 3400) { say("DONE"); mc.stop(); }
		});
	}

	static void look(Minecraft mc) {
		IDhApiLevelWrapper w = null;
		for (IDhApiLevelWrapper o : DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()) if (o.getWrappedMcObject() == mc.level) w = o;
		if (w == null) { say("no level wrapper, world " + DhApi.Delayed.worldProxy.worldLoaded()); return; }
		var cache = DhApi.Delayed.terrainRepo.createSoftCache();
		StringBuilder b = new StringBuilder("at " + mc.player.blockPosition() + " folder " + w.getDhSaveFolder() + "\n");
		for (int cz = -22; cz <= 22; cz += 2) {
			for (int cx = -22; cx <= 22; cx += 2) {
				var r = DhApi.Delayed.terrainRepo.getColumnDataAtBlockPos(w, cx * 16 + 8, cz * 16 + 8, cache);
				b.append(!r.success ? '!' : r.payload == null || r.payload.length == 0 ? '.' : r.payload.length < 3 ? 'o' : '#');
			}
			b.append('\n');
		}
		var r = DhApi.Delayed.terrainRepo.getColumnDataAtBlockPos(w, 208, 0, cache);
		b.append("tower: ").append(r.success).append(' ').append(r.message);
		if (r.payload != null) for (DhApiTerrainDataPoint p : r.payload) b.append(" [").append(p.bottomYBlockPos).append("..").append(p.topYBlockPos).append(' ').append(p.blockStateWrapper == null ? null : p.blockStateWrapper.getWrappedMcObject() instanceof BlockState s ? s.getBlock() : "?").append(" sky ").append(p.skyLightLevel).append(']');
		say(b.toString());
	}
}
