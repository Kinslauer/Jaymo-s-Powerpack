package com.jaymospowers.test.perf;

import com.mojang.blaze3d.systems.RenderSystem;
import com.jaymospowers.fight.PerfPowers;
import java.io.IOException;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * Test-only: the same big fight seen by a real client (FLESH_JOB=client). The drawing thread's work is timed for three pictures a
 * tick and for the client's own tick. The pictures are made by the processor here, on other threads, so what's told apart
 * is the drawing thread's own processor time: the work our code does.
 */
@SuppressWarnings("UnstableApiUsage")
public final class PerfClient implements FabricClientGameTest {
	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("flesh-perf", "first"), LAST = Identifier.fromNamespaceAndPath("flesh-perf", "last");
	private static final Meter FRAME = new Meter(), TICK = new Meter();
	private static boolean measuring;

	private record Moment(float partial, float passed) implements DeltaTracker {
		@Override
		public float getGameTimeDeltaTicks() {
			return this.passed;
		}

		@Override
		public float getGameTimeDeltaPartialTick(final boolean ignoreFrozen) {
			return this.partial;
		}

		@Override
		public float getRealtimeDeltaTicks() {
			return this.passed;
		}
	}

	private record Part(String name, int warm, int ticks, boolean crowd, boolean shoving) {
	}

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (!"client".equals(System.getenv("FLESH_JOB"))) {
			return;
		}
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ClientTickEvents.END_CLIENT_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		ClientTickEvents.START_CLIENT_TICK.register(FIRST, client -> {
			if (measuring) {
				TICK.start();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(LAST, client -> TICK.stop());
		context.getInput().resizeWindow(640, 360);
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(made -> made.setGenerateStructures(false)).create()) {
			world.getConnection().waitForChunksRender();
			final TestServerContext server = world.getServer();
			for (String command : List.of("time set noon", "weather clear", "gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_mobs false",
				"gamerule send_command_feedback false", "difficulty normal")) {
				server.runCommand(command);
			}
			final BlockPos floor = new BlockPos(0, 100, 0);
			server.runOnServer(s -> {
				final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				final ServerLevel level = player.level();
				Crowd.yard(level, floor);
				// (somewhere to stand, looking down on all of it from a corner)
				level.setBlock(new BlockPos(0, 106, -19), net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState(), 3);
				player.setGameMode(GameType.CREATIVE);
				player.teleportTo(0.5, 107.0, -18.5);
				if (Crowd.POWERS) {
					PerfPowers.crowd(true);
				}
			});
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				final Options o = client.options;
				o.cloudStatus().set(CloudStatus.OFF);
				o.bobView().set(false);
				o.framerateLimit().set(260);
				o.enableVsync().set(false);
				o.pauseOnLostFocus = false;
			});
			context.waitTicks(60);
			for (Part part : List.of(new Part("warm", 0, 350, true, true), new Part("empty", 20, 60, false, false), new Part("shoving", 60, 350, true, true), new Part("fighting", 60, 200, true, false))) {
				this.play(context, server, floor, part);
			}
			PerfServer.said("client done");
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private void play(final ClientGameTestContext context, final TestServerContext server, final BlockPos floor, final Part part) throws IOException {
		final Crowd[] crowd = new Crowd[1];
		if (part.crowd) {
			server.runOnServer(s -> {
				crowd[0] = new Crowd(s.getPlayerList().getPlayers().get(0).level(), floor);
				PerfServer.fight(crowd[0], part.shoving);
			});
		}
		final int[] seen = new int[2];
		for (int tick = 0; tick < part.warm + part.ticks; tick++) {
			if (tick == part.warm) {
				server.runOnServer(s -> {
					PerfServer.TICK.clear();
					PerfServer.measuring = true;
				});
				context.runOnClient(client -> {
					FRAME.clear();
					TICK.clear();
					measuring = true;
				});
			}
			context.waitTicks(1);
			context.runOnClient(client -> {
				client.player.setYRot(0.0F);
				client.player.setXRot(28.0F);
				client.player.setYHeadRot(0.0F);
				for (int i = 1; i <= 3; i++) {
					if (measuring) {
						FRAME.start();
					}
					draw(client, new Moment(i / 3.0F, 1.0F / 3.0F));
					FRAME.stop();
				}
				for (net.minecraft.world.entity.Entity one : client.level.entitiesForRendering()) {
					seen[0] += one instanceof net.minecraft.world.entity.LivingEntity ? 1 : 0;
				}
				seen[1]++;
			});
		}
		context.runOnClient(client -> {
			measuring = false;
			write(FRAME, "frames.tsv", part.name);
			write(TICK, "client-ticks.tsv", part.name);
		});
		server.runOnServer(s -> {
			PerfServer.still();
			write(PerfServer.TICK, "server.tsv", part.name);
			PerfServer.TICK.clear();
			if (crowd[0] != null) {
				crowd[0].clear();
			}
		});
		PerfServer.said("client " + part.name + " " + (crowd[0] == null ? "" : crowd[0].told() + " ") + "bodies the client has " + seen[0] / Math.max(1, seen[1]));
		context.waitTicks(20);
	}

	private static void write(final Meter meter, final String file, final String part) {
		try {
			meter.write(PerfServer.OUT.resolve(file), part);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The world as the game itself draws it, without letting the game go on. */
	private static void draw(final Minecraft client, final DeltaTracker moment) {
		client.gameRenderer.update(moment);
		client.gameRenderer.extract(moment, true);
		client.gameRenderer.render();
		RenderSystem.getDevice().createCommandEncoder().submit();
	}
}
