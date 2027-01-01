package com.jaymospowers.test.perf;

import com.jaymoskitchen.pw.combat.PerfKitchen;
import com.jaymospowers.fight.PerfPowers;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only, on a bare test server with the mods as built jars (tools/flesh/perf/README.md). FLESH_JOB=grid writes down what the
 * fight works out over a wide grid; FLESH_JOB=bench times the server's ticks with the big fight and counts what it sends.
 */
public final class PerfServer {
	private static final String JOB = System.getenv().getOrDefault("FLESH_JOB", "");
	static final Path OUT = Path.of(System.getenv().getOrDefault("FLESH_OUT", "out"));
	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("flesh-perf", "first"), LAST = Identifier.fromNamespaceAndPath("flesh-perf", "last");

	private static void floor(final ServerLevel level, final BlockPos at) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				level.getChunk(at.offset(x * 16, 0, z * 16));
				level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, true);
			}
		}
		Crowd.yard(level, at);
	}

	@GameTest(maxTicks = 40)
	public void grid(final GameTestHelper helper) throws Exception {
		if (!JOB.equals("grid")) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos at = new BlockPos(5000, 100, 5000);
		floor(level, at);
		final Vec3 middle = new Vec3(5000.5, 101.0, 5000.5);
		final Sums out = new Sums();
		final long began = System.nanoTime();
		if (Crowd.POWERS) {
			PerfPowers.poses(out);
			said("poses", began);
			PerfPowers.guards(out, level, middle);
			said("guards", began);
			PerfPowers.bouts(out, level, middle, Integer.parseInt(System.getenv().getOrDefault("FLESH_BOUTS", "6")));
			said("bouts", began);
			PerfPowers.breaks(out, level, middle);
			out.write(OUT, "powers");
		} else {
			PerfKitchen.limbs(out, level, middle);
			PerfKitchen.guards(out, level, middle);
			PerfKitchen.shoves(out, level, middle);
			out.write(OUT, "kitchen");
		}
		said("done", began);
		helper.succeed();
	}

	private static void said(final String what, final long began) {
		System.out.println("[flesh-perf] " + what + " " + (System.nanoTime() - began) / 1_000_000L + " ms");
	}

	// ---------------------------------------------------------------- the clock

	/** The whole of a server tick, every mod's own work at either end of it too. */
	public static final Meter TICK = new Meter();
	/** Runs as the tick begins, inside what's measured; and after it, outside. */
	static Runnable during, after, before;
	static boolean measuring;

	public static void listen() {
		ServerTickEvents.START_SERVER_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		ServerTickEvents.START_SERVER_TICK.register(FIRST, server -> {
			if (before != null) {
				before.run();
			}
			if (measuring) {
				TICK.start();
			}
			if (during != null) {
				during.run();
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(LAST, server -> {
			TICK.stop();
			if (after != null) {
				after.run();
			}
		});
	}

	static void fight(final Crowd crowd, final boolean shoving) {
		before = crowd::ready;
		during = shoving ? crowd::shove : null;
		after = crowd::count;
	}

	static void still() {
		before = during = after = null;
		measuring = false;
	}

	// ---------------------------------------------------------------- the bench

	/** A player the server takes for a real one, standing by; what it's sent is dropped, or counted first. */
	private static Wire watcher(final MinecraftServer server, final ServerLevel level, final Vec3 at, final int number) {
		final GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("flesh_watcher" + number).getBytes(StandardCharsets.UTF_8)), "watcher" + number);
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		final ServerPlayer player = new ServerPlayer(server, level, profile, cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		final EmbeddedChannel channel = new EmbeddedChannel(connection);
		final Wire wire = new Wire(server.registryAccess(), true);
		channel.pipeline().addFirst("flesh_wire", wire);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		wire.player = player;
		player.setGameMode(GameType.CREATIVE);
		player.getAbilities().flying = true;
		player.teleportTo(at.x, at.y, at.z);
		return wire;
	}

	private record Part(String name, int warm, int ticks, boolean crowd, boolean shoving) {
	}

	@GameTest(maxTicks = 100000)
	public void bench(final GameTestHelper helper) {
		if (!JOB.equals("bench")) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos at = new BlockPos(5000, 100, 5000);
		floor(level, at);
		final List<Wire> wires = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			wires.add(watcher(server, level, new Vec3(5000.5 + (i % 2 * 2 - 1) * 15.5, 106.0, 5000.5 + (i / 2 * 2 - 1) * 15.5), i));
		}
		if (Crowd.POWERS) {
			PerfPowers.crowd(true);
		}
		// (the first is thrown away: the machine is still learning the work)
		final List<Part> parts = List.of(new Part("warm", 0, 700, true, true), new Part("shoving", 100, 700, true, true), new Part("fighting", 100, 400, true, false),
			new Part("counted", 40, 200, true, true));
		final int[] now = {0, 0};
		final Crowd[] crowd = new Crowd[1];
		helper.onEachTick(() -> {
			if (now[0] >= parts.size()) {
				return;
			}
			final Part part = parts.get(now[0]);
			try {
				final int tick = now[1]++;
				if (tick == 0) {
					crowd[0] = new Crowd(level, at);
					TICK.clear();
					fight(crowd[0], part.shoving);
				}
				if (tick == part.warm) {
					measuring = true;
					for (Wire wire : wires) {
						wire.take();
						wire.counting = part.name.equals("counted");
					}
				}
				if (tick == part.warm + part.ticks) {
					still();
					TICK.write(OUT.resolve("server.tsv"), part.name);
					said(part.name + " " + crowd[0].told());
					crowd[0].clear();
					if (part.name.equals("counted")) {
						sent(wires.get(0), "crowd", part.ticks);
						for (Wire wire : wires) {
							wire.counting = false;
						}
					}
				}
				if (tick >= part.warm + part.ticks + 20) {
					now[0]++;
					now[1] = 0;
					if (now[0] == parts.size()) {
						alone(helper, level, at, wires.get(0));
					}
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	static void said(final String text) throws IOException {
		System.out.println("[flesh-perf] " + text);
		Files.createDirectories(OUT);
		Files.writeString(OUT.resolve("told.txt"), text + "\n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
	}

	static void sent(final Wire wire, final String when, final int per) throws IOException {
		final StringBuilder out = new StringBuilder();
		for (Map.Entry<String, long[]> each : wire.take().entrySet()) {
			out.append(when).append('\t').append(each.getKey()).append('\t').append(each.getValue()[0]).append('\t').append(each.getValue()[1]).append('\t').append(per).append('\n');
		}
		Files.writeString(OUT.resolve("sent.tsv"), out, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
	}

	/** One shove at a time, at one body with no mind of its own: all one player standing by is sent from the shove to a second after, and the same with no shove. */
	private static void alone(final GameTestHelper helper, final ServerLevel level, final BlockPos at, final Wire wire) {
		final int each = 40, rounds = 40;
		final int[] tick = {0};
		final Mob[] two = new Mob[2];
		helper.onEachTick(() -> {
			try {
				final int round = tick[0] / each, in = tick[0]++ % each;
				if (round >= rounds) {
					if (round == rounds && in == 0) {
						micro(level, at);
						if (Crowd.POWERS) {
							PerfPowers.crowd(false);
						}
						helper.succeed();
					}
					return;
				}
				final boolean shoved = round % 2 == 0, beast = round % 4 >= 2;
				if (in == 0) {
					final Vec3 middle = new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
					two[0] = body(level, EntityTypes.VINDICATOR, middle, 0.0F);
					two[1] = body(level, beast ? EntityTypes.COW : EntityTypes.PILLAGER, middle.add(0.0, 0.0, 1.6), 180.0F);
				} else if (in == 15) {
					wire.take();
					wire.counting = true;
					if (shoved) {
						if (Crowd.POWERS) {
							PerfPowers.guardBash(two[0]);
						} else {
							PerfKitchen.shove(two[0], round / 4);
						}
					}
				} else if (in == 35) {
					wire.counting = false;
					sent(wire, "one " + (beast ? "beast" : "person") + (shoved ? " shoved" : " left alone"), rounds / 4);
					two[0].discard();
					two[1].discard();
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static Mob body(final ServerLevel level, final net.minecraft.world.entity.EntityType<? extends Mob> type, final Vec3 at, final float yaw) {
		final Mob body = type.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
		body.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		body.setYBodyRot(yaw);
		body.setYHeadRot(yaw);
		body.setPersistenceRequired();
		body.setBaby(false);
		body.removeFreeWill();
		level.addFreshEntity(body);
		return body;
	}

	/** What telling everyone of one shove costs the server by itself, where the version has it (four players by). */
	private static void micro(final ServerLevel level, final BlockPos at) throws IOException {
		final java.lang.reflect.Method shove;
		try {
			shove = Class.forName("com.jaymoskitchen.ragdoll.BalanceShoves").getMethod("shove", net.minecraft.world.entity.LivingEntity.class, double.class, double.class, double.class,
				double.class, float.class, int.class);
		} catch (ReflectiveOperationException e) {
			said("one telling: this version has none");
			return;
		}
		final Mob[] some = {body(level, EntityTypes.PILLAGER, Vec3.atBottomCenterOf(at.above()), 0.0F), body(level, EntityTypes.COW, Vec3.atBottomCenterOf(at.offset(3, 1, 0)), 0.0F)};
		for (Mob one : some) {
			long best = Long.MAX_VALUE;
			int told = 0;
			for (int batch = 0; batch < 40; batch++) {
				final long began = System.nanoTime();
				for (int i = 0; i < 1000; i++) {
					try {
						told += Boolean.TRUE.equals(shove.invoke(null, one, 0.3, 0.1, 0.1, 0.6, 0.5F, 10)) ? 1 : 0;
					} catch (ReflectiveOperationException e) {
						throw new IllegalStateException(e);
					}
				}
				best = Math.min(best, System.nanoTime() - began);
			}
			said("one telling: " + one.getType().toShortString() + " " + best / 1000 + " ns at best, told " + told + " of 40000");
			one.discard();
		}
	}
}
