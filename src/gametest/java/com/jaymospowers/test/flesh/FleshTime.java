package com.jaymospowers.test.flesh;

import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only, with FLESH_TIME set: what twenty fighters cost to draw. Ten armed pairs in a yard, seen whole by one still camera, stand
 * idle, then fight, then fight with a shove by the game's own code every few ticks. For three pictures a tick, for the client's own
 * tick and for the server's it writes down the time passed, the thread's own processor time and the memory asked for
 * (time.tsv in FLESH_OUT). Nothing is recorded or saved as a picture meanwhile. Needs Powers.
 */
@SuppressWarnings("UnstableApiUsage")
public final class FleshTime implements FabricClientGameTest {
	private static final int FIGHTERS = 20, HALF = 10, SHOVE_EVERY = 5, PICTURES = 3;
	private static final List<EntityType<? extends Mob>> KINDS = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.VINDICATOR, EntityTypes.WITHER_SKELETON, EntityTypes.HUSK);
	private static final List<String> HELD = List.of("minecraft:iron_sword", "minecraft:iron_axe", "jaymospowers:iron_quarterstaff", "jaymospowers:iron_dagger");
	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("flesh-time", "first"), LAST = Identifier.fromNamespaceAndPath("flesh-time", "last");
	private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

	private record Part(String name, int warm, int ticks, boolean crowd, boolean fighting, boolean shoving) {
	}

	/** What one stretch of work, begun and ended on the same thread, took. */
	private static final class Meter {
		private final List<long[]> rows = new ArrayList<>();
		private long wall, cpu, bytes;
		private boolean open;

		void start() {
			this.open = true;
			this.bytes = THREADS.getCurrentThreadAllocatedBytes();
			this.cpu = THREADS.getCurrentThreadCpuTime();
			this.wall = System.nanoTime();
		}

		void stop() {
			if (this.open) {
				this.open = false;
				this.rows.add(new long[] {System.nanoTime() - this.wall, THREADS.getCurrentThreadCpuTime() - this.cpu, THREADS.getCurrentThreadAllocatedBytes() - this.bytes});
			}
		}

		void write(final StringBuilder to, final String what, final String part) {
			for (long[] row : this.rows) {
				to.append(part).append('\t').append(what).append('\t').append(row[0]).append('\t').append(row[1]).append('\t').append(row[2]).append('\n');
			}
			this.rows.clear();
		}
	}

	private static final Meter PICTURE = new Meter(), CLIENT = new Meter(), SERVER = new Meter();
	private static volatile boolean measuring;

	private final Mob[] bodies = new Mob[FIGHTERS];
	private final Vec3[] last = new Vec3[FIGHTERS];
	private int shoves, moved, unsteady, replaced;

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (System.getenv("FLESH_TIME") == null) {
			return;
		}
		ClientTickEvents.START_CLIENT_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ClientTickEvents.END_CLIENT_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		ClientTickEvents.START_CLIENT_TICK.register(FIRST, client -> {
			if (measuring) {
				CLIENT.start();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(LAST, client -> CLIENT.stop());
		ServerTickEvents.START_SERVER_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		ServerTickEvents.START_SERVER_TICK.register(FIRST, server -> {
			if (measuring) {
				SERVER.start();
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(LAST, server -> SERVER.stop());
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
				final ServerPlayer player = FleshShots.player(s);
				yard(player.level(), floor);
				player.setGameMode(GameType.CREATIVE);
				FleshShots.place(player, new Vec3(0.5, 107.0, -18.5), 0.0F);
				// (every kind of them fights with what it holds, as armed people do)
				Mods.setStatic("com.jaymospowers.fight.ArmedHumanoids", "testArmed", true);
			});
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				final Options o = client.options;
				o.setCameraType(CameraType.THIRD_PERSON_BACK);
				o.cloudStatus().set(CloudStatus.OFF);
				o.bobView().set(false);
				o.fovEffectScale().set(0.0);
				o.fov().set(50);
				o.framerateLimit().set(260);
				o.enableVsync().set(false);
				o.pauseOnLostFocus = false;
				FleshCamera.round(0.5, 101.0, 0.5, 180.0F, 0.0, 28.0, 30.0);
				Recorder.HIDDEN.add(client.player.getId());
				FleshClock.start();
			});
			context.waitTicks(60);
			final StringBuilder out = new StringBuilder();
			// (the first is thrown away by the report: the machine is still learning the work)
			for (Part part : List.of(new Part("warm", 0, 300, true, true, true), new Part("empty", 20, 60, false, false, false), new Part("standing", 40, 200, true, false, false),
				new Part("fighting", 40, 300, true, true, false), new Part("shoving", 40, 300, true, true, true))) {
				this.play(context, server, floor, part, out);
			}
			final Path to = Path.of(System.getenv("FLESH_OUT"));
			Files.createDirectories(to);
			Files.writeString(to.resolve("time.tsv"), out, StandardCharsets.UTF_8);
			FleshCamera.on = false;
			System.out.println("[flesh-time] done");
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private void play(final ClientGameTestContext context, final TestServerContext server, final BlockPos floor, final Part part, final StringBuilder out) {
		this.shoves = this.moved = this.unsteady = this.replaced = 0;
		if (part.crowd) {
			server.runOnServer(s -> {
				for (int i = 0; i < FIGHTERS; i++) {
					this.spawn(FleshShots.player(s).level(), floor, i, part.fighting);
				}
			});
		}
		final int[] seen = new int[1];
		for (int tick = 0; tick < part.warm + part.ticks; tick++) {
			final int now = tick;
			if (part.crowd) {
				// (between two ticks, and no part of what's measured, but for what a shove goes on to cost)
				server.runOnServer(s -> this.ready(FleshShots.player(s).level(), floor, part, now));
			}
			if (tick == part.warm) {
				measuring = true;
			}
			context.waitTicks(1);
			context.runOnClient(client -> {
				FleshShots.tidy(client);
				for (int i = 1; i <= PICTURES; i++) {
					FleshClock.part(i / (double) PICTURES);
					if (measuring) {
						PICTURE.start();
					}
					Film.draw(client, i / (float) PICTURES, 1.0F / PICTURES);
					PICTURE.stop();
				}
				if (now >= part.warm) {
					for (Entity one : client.level.entitiesForRendering()) {
						seen[0] += one instanceof Mob ? 1 : 0;
					}
				}
			});
		}
		measuring = false;
		context.waitTicks(1);
		server.runOnServer(s -> FleshShots.player(s).level().getEntitiesOfClass(Entity.class, new AABB(floor).inflate(60.0), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard));
		context.waitTicks(20);
		PICTURE.write(out, "picture", part.name);
		CLIENT.write(out, "client tick", part.name);
		SERVER.write(out, "server tick", part.name);
		final double each = part.warm + part.ticks;
		System.out.println(String.format(Locale.ROOT, "[flesh-time] %s: %.1f fighters there, %d shoves, %.3f of them moving, %.3f not standing, %d replaced", part.name,
			seen[0] / (double) part.ticks, this.shoves, this.moved / each / FIGHTERS, this.unsteady / each / FIGHTERS, this.replaced));
		if (part.crowd && seen[0] < part.ticks * (FIGHTERS - 1)) {
			throw new IllegalStateException("Only " + seen[0] / (double) part.ticks + " fighters were there to draw in " + part.name);
		}
	}

	/** A stone floor with a glass wall round it, open above. */
	private static void yard(final ServerLevel level, final BlockPos floor) {
		for (BlockPos p : BlockPos.betweenClosed(floor.offset(-HALF - 1, 0, -HALF - 1), floor.offset(HALF + 1, 8, HALF + 1))) {
			final int y = p.getY() - floor.getY();
			final boolean edge = Math.abs(p.getX()) > HALF || Math.abs(p.getZ()) > HALF;
			level.setBlock(p, y == 0 ? Blocks.STONE.defaultBlockState() : edge && y < 4 ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
		}
		level.setBlock(new BlockPos(0, 106, -19), Blocks.GLASS.defaultBlockState(), 3);
	}

	private void spawn(final ServerLevel level, final BlockPos floor, final int i, final boolean fighting) {
		final Mob body = KINDS.get(i % KINDS.size()).create(level, EntitySpawnReason.MOB_SUMMONED);
		final int pair = i / 2;
		final Vec3 at = new Vec3(floor.getX() + 0.5 + (pair % 5 - 2) * 3.5, floor.getY() + 1, floor.getZ() + 0.5 + (pair / 5 == 0 ? -4.0 : 3.0) + i % 2 * 1.7);
		body.setBaby(false);
		body.snapTo(at.x, at.y, at.z, i % 2 == 0 ? 0.0F : 180.0F, 0.0F);
		body.setYBodyRot(body.getYRot());
		body.setYHeadRot(body.getYRot());
		body.setPersistenceRequired();
		body.setSilent(true);
		body.getRandom().setSeed(4619L * 31 + i);
		body.setLeftHanded(false);
		body.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(HELD.get(pair % HELD.size())))));
		if (body.getMainHandItem().isEmpty()) {
			throw new IllegalStateException("No " + HELD.get(pair % HELD.size()));
		}
		body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		body.setHealth(body.getMaxHealth());
		if (!fighting) {
			body.removeFreeWill();
		}
		level.addFreshEntity(body);
		this.bodies[i] = body;
		this.last[i] = at;
	}

	/** Whoever died or got out is put back, everyone knows their foe, and now and then one shoves theirs. */
	private void ready(final ServerLevel level, final BlockPos floor, final Part part, final int tick) {
		for (int i = 0; i < FIGHTERS; i++) {
			Mob body = this.bodies[i];
			if (!body.isAlive() || body.isRemoved() || Math.abs(body.getX()) > HALF + 1 || Math.abs(body.getZ()) > HALF + 1 || body.getY() < floor.getY()) {
				body.discard();
				this.spawn(level, floor, i, part.fighting);
				this.replaced++;
				body = this.bodies[i];
			}
			body.setHealth(body.getMaxHealth());
			body.clearFire();
			this.moved += body.position().distanceToSqr(this.last[i]) > 1.0E-4 ? 1 : 0;
			this.last[i] = body.position();
			this.unsteady += Mods.state(body).equals("standing") && !Mods.catching(body) ? 0 : 1;
		}
		for (int i = 0; part.fighting && i < FIGHTERS; i++) {
			this.bodies[i].setTarget(this.bodies[i ^ 1]);
		}
		if (part.shoving && tick % SHOVE_EVERY == 0) {
			final int at = tick / SHOVE_EVERY * 7 % FIGHTERS;
			final Mob owner = this.bodies[at], foe = this.bodies[at ^ 1];
			if (foe.distanceToSqr(owner) > 4.0) {
				// (by the wall they turn inward, so nobody is stood in it)
				final double yaw = Math.max(Math.abs(owner.getX()), Math.abs(owner.getZ())) > HALF - 3 ? Math.atan2(owner.getX(), -owner.getZ()) : Math.toRadians(owner.getYRot());
				foe.snapTo(owner.getX() - Math.sin(yaw) * 1.3, owner.getY(), owner.getZ() + Math.cos(yaw) * 1.3, foe.getYRot(), 0.0F);
			}
			final Vec3 to = foe.position().subtract(owner.position());
			final float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			owner.setYRot(yaw);
			owner.setYBodyRot(yaw);
			owner.setYHeadRot(yaw);
			Mods.on(Mods.call("com.jaymospowers.fight.Guard", "of", (LivingEntity) owner), "shove");
			this.shoves++;
		}
	}
}
