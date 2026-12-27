package com.jaymospowers.farland;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

/** Scratch: makes land out to 20 chunks, puts a gold tower 208 blocks off, saves it and lets it go. */
public class FarProbeServer implements DedicatedServerModInitializer {
	private int row = -20, wait, total;
	private boolean done;

	static void say(String s) { System.out.println("[far] " + s); }
	static void run(MinecraftServer server, String c) { server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c); }

	@Override
	public void onInitializeServer() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			total++;
			if (total % 200 == 0) say("tick " + total + " players " + server.getPlayerList().getPlayerCount() + " mspt " + server.getAverageTickTimeNanos() / 1000000.0);
			if (done) return;
			if (row <= 20) {
				run(server, "forceload add " + -20 * 16 + " " + row * 16 + " " + 20 * 16 + " " + row * 16);
				row++;
				return;
			}
			if (server.overworld().getChunkSource().getPendingTasksCount() > 0 && wait == 0) {
				for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) if (server.overworld().getChunkSource().getChunkNow(x, z) == null) return;
			}
			if (wait == 0) for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) if (server.overworld().getChunkSource().getChunkNow(x, z) == null) return;
			wait++;
			if (wait == 1) { run(server, "fill 204 60 -4 212 200 4 minecraft:gold_block"); run(server, "setworldspawn 0 150 0"); run(server, "time set noon"); }
			if (wait == 60) { run(server, "save-all flush"); run(server, "forceload remove all"); }
			if (wait == 300) { done = true; say("READY"); try { Files.writeString(Path.of("ready"), "x"); } catch (Exception e) { say("" + e); } }
		});
	}
}
