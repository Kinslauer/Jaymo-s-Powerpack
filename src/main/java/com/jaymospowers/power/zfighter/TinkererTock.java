package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.nanite.tock.TockWorks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tock, the Mad Tinkerer's AI, working beside him (Andy's nanite picks A1, A2 and A7; every line approved 2026-12-09):
 * <ul>
 * <li><b>The first meeting at his tower</b> (S1 to S7): the first time you walk into his workshop, he's at the bench with his
 * back to you and Tock helping him: pliers, a weld, a test piece that pops behind a shield wall, a crate fetched across a
 * bridge, a box scanned, some sums, and then he notices you. Cutscene rules: no change of view, you can't be hurt while
 * it plays, and he stands still to talk. It plays once for you.</li>
 * <li><b>On the road and in his lab</b> (R1): the swarm hangs at his side wherever he is, and the first time you come near
 * him on a visit or at the lab: "Tock, kettle."</li>
 * <li><b>His echoes fight with it</b> (R3): hurt by someone, he calls for "the usual": a shield wall goes up between them
 * and a decoy of him runs off, drawing his attackers after it.</li>
 * </ul>
 */
final class TinkererTock {
	/** Whether you've seen the first meeting at his tower (kept with you). */
	static final AttachmentType<Boolean> MET = AttachmentRegistry.create(JaymosPowers.id("tinkerer_tock_met"),
		builder -> builder.initializer(() -> false).persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath());

	/** How near his tower copy (blocks) the first meeting starts, and how far you can go before it stops. */
	static final double MEET = 7.0, LEAVE = 20.0;
	/** Who sees the bubbles (blocks). */
	static final double HEARD = 16.0;
	/** His swarm is kept while someone is this near (blocks), looked at this often (ticks). */
	static final double SWARM_NEAR = 24.0;
	static final int EVERY = 10;
	/** "Tock, kettle": said when you first come this near him on the road or at the lab. */
	static final double KETTLE_NEAR = 10.0;
	/** "The usual" in a fight: not again for this long (ticks). */
	static final int USUAL_AGAIN = 1200;
	/** The wall: how far out from him, how long up (ticks). */
	static final double WALL_OUT = 1.6;
	static final int WALL_TICKS = 120;
	/** His bubbles' colour. */
	static final int HIS_COLOR = 0xFFFFFF;

	/** A line: who says it ("him" or Tock), and its key under {@code tock.jaymosnanites.scene.}. */
	private record Beat(int at, boolean tock, String key) {
	}

	/** The first meeting's lines, and when (ticks from the start). Actions go with some of them (see {@link #act}). */
	private static final Beat[] SCENE = {
		new Beat(10, false, "s1.him"), new Beat(70, true, "s1.tock"),
		new Beat(140, false, "s2.him"), new Beat(190, true, "s2.tock"), new Beat(260, false, "s2.him2"), new Beat(310, true, "s2.tock2"),
		new Beat(380, true, "s3.tock"), new Beat(430, false, "s3.him"), new Beat(480, true, "s3.tock2"),
		new Beat(550, false, "s4.him"), new Beat(600, true, "s4.tock"),
		new Beat(730, false, "s5.him"), new Beat(780, true, "s5.tock"),
		new Beat(870, false, "s6.him"), new Beat(930, true, "s6.tock"), new Beat(970, false, "s6.him2"), new Beat(1020, true, "s6.tock2"),
		new Beat(1090, false, "s7.him"), new Beat(1150, true, "s7.tock"), new Beat(1210, false, "s7.him2")};
	static final int SCENE_END = 1330;

	private static final class Scene {
		final Mob him;
		final ServerPlayer guest;
		final Vec3 bench;
		final Vec3 away;
		final ItemStack heldBefore;
		int age;
		int next;
		Display.@Nullable BlockDisplay box;

		Scene(final Mob him, final ServerPlayer guest) {
			this.him = him;
			this.guest = guest;
			// his bench is the way he faces when he has his back to you
			final Vec3 d = him.position().subtract(guest.position()).multiply(1.0, 0.0, 1.0);
			this.away = d.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, him.getYRot()) : d.normalize();
			this.bench = him.position().add(this.away.scale(0.9)).add(0.0, 1.0, 0.0);
			this.heldBefore = him.getMainHandItem().copy();
		}
	}

	private static final Map<UUID, Scene> SCENES = new HashMap<>();
	/** Everyone in a scene right now (they can't be hurt). */
	private static final Set<UUID> WATCHING = new HashSet<>();
	/** Him (by visit) and the players he's already said "kettle" near. */
	private static final Map<UUID, Set<UUID>> KETTLED = new HashMap<>();
	private static final Map<UUID, Long> USUAL = new HashMap<>();

	private TinkererTock() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TinkererTock::tick);
		ServerTickEvents.END_SERVER_TICK.register(TinkererTock::runLater);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !WATCHING.contains(entity.getUUID()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob him && him.entityTags().contains(ZFighterAndroid.TAG) && him.isAlive()
				&& source.getEntity() instanceof LivingEntity foe && foe != him) {
				usual(him, foe);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SCENES.clear();
			WATCHING.clear();
			KETTLED.clear();
			USUAL.clear();
			QUEUE.clear();
		});
	}

	private static void tick(final MinecraftServer server) {
		if (!SCENES.isEmpty()) {
			// A copy: play() takes a finished scene out of SCENES itself, mid-walk.
			for (Map.Entry<UUID, Scene> e : new ArrayList<>(SCENES.entrySet())) {
				final Scene scene = e.getValue();
				if (SCENES.get(e.getKey()) != scene) {
					continue;
				}
				if (!play(scene)) {
					end(scene, false);
					SCENES.remove(e.getKey(), scene);
				}
			}
		}
		if (server.overworld().getGameTime() % EVERY != 0) {
			return;
		}
		final Set<Mob> near = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			for (Mob him : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SWARM_NEAR),
				e -> e.isAlive() && e.entityTags().contains(ZFighterAndroid.TAG))) {
				near.add(him);
				final double d2 = him.distanceToSqr(player);
				if (TinkererVisits.atTower(him) && !SCENES.containsKey(him.getUUID()) && d2 < MEET * MEET
					&& !player.getAttachedOrElse(MET, false) && player.hasLineOfSight(him) && !ZFighterAndroid.operating(player)) {
					start(him, player);
				} else if ((TinkererVisits.onRoad(him) || him.entityTags().contains(TinkererLabs.LAB_TAG)) && d2 < KETTLE_NEAR * KETTLE_NEAR
					&& KETTLED.computeIfAbsent(him.getUUID(), u -> new HashSet<>()).add(player.getUUID())) {
					kettle(him);
				}
			}
		}
		for (Mob him : near) {
			TockWorks.swarm(him);
		}
		KETTLED.keySet().removeIf(id -> near.stream().noneMatch(m -> m.getUUID().equals(id)));
	}

	// ---- the first meeting -------------------------------------------------------------------------------------------

	private static void start(final Mob him, final ServerPlayer guest) {
		final Scene scene = new Scene(him, guest);
		SCENES.put(him.getUUID(), scene);
		WATCHING.add(guest.getUUID());
		him.getNavigation().stop();
		face(him, scene.away);
		TockWorks.swarm(him);
		TockWorks.pin(him, scene.bench.add(0.0, 0.2, 0.0));
	}

	/** One tick of the scene; false when it's over (or can't go on). */
	private static boolean play(final Scene scene) {
		final Mob him = scene.him;
		final ServerPlayer guest = scene.guest;
		if (!him.isAlive() || him.isRemoved() || guest.isRemoved() || !guest.isAlive() || guest.level() != him.level()
			|| guest.distanceToSqr(him) > LEAVE * LEAVE) {
			return false;
		}
		final ServerLevel level = (ServerLevel) him.level();
		scene.age++;
		him.getNavigation().stop();
		if (scene.age < SCENE[SCENE.length - 3].at()) {
			face(him, scene.away);
		} else {
			face(him, guest.position().subtract(him.position()));
		}
		act(scene, level);
		while (scene.next < SCENE.length && SCENE[scene.next].at() <= scene.age) {
			final Beat beat = SCENE[scene.next++];
			speak(level, beat.tock() ? TockWorks.swarm(him) : him, beat.tock(), "scene." + beat.key());
		}
		if (scene.age >= SCENE_END) {
			end(scene, true);
			SCENES.remove(him.getUUID());
			return true;
		}
		return true;
	}

	/** What goes with the lines: the pliers, the sparks, the pop and the wall, the bridge and crate, the scan, the turn. */
	private static void act(final Scene scene, final ServerLevel level) {
		final Mob him = scene.him;
		final Vec3 bench = scene.bench;
		final Vec3 side = new Vec3(-scene.away.z, 0.0, scene.away.x);
		switch (scene.age) {
			// S1: the swarm becomes pliers in his hand
			case 66 -> {
				him.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SHEARS));
				TockWorks.unpin(him);
				level.playSound(null, him.getX(), him.getY(), him.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.8F, 1.4F);
			}
			// S2: a nanite hand holds the part while he welds
			case 186 -> TockWorks.pin(him, bench.add(side.scale(0.3)));
			case 330 -> TockWorks.unpin(him);
			// S3: a test piece on the far bench pops; a wall goes up between him and it
			case 340 -> TockWorks.prop(level, test(scene), Blocks.REDSTONE_LAMP.defaultBlockState(), 0.4F, 60);
			case 376 -> {
				final Vec3 at = test(scene);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 12, 0.2, 0.2, 0.2, 0.02);
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 0.3, at.z, 10, 0.2, 0.2, 0.2, 0.2);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.6F, 1.6F);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 0.7F, 1.2F);
			}
			case 380 -> TockWorks.wall(him, test(scene), WALL_OUT, 90);
			// S4: a bridge runs out to the blue crate and brings it back
			case 600 -> TockWorks.bridge(level, him.position().add(side.scale(1.2)).add(0.0, 0.1, 0.0),
				him.position().add(side.scale(6.0)), 5, Blocks.DYED_SHULKER_BOX.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState(), 110);
			// S5: a scan pulse runs over the box, and lights it
			case 700 -> scene.box = TockWorks.prop(level, bench.add(side.scale(-0.6)).add(0.0, -0.05, 0.0), Blocks.BARREL.defaultBlockState(), 0.45F, 200);
			case 780 -> {
				TockWorks.pulse(level, bench.add(0.0, -1.0, 0.0), 3.0F);
				if (scene.box != null) {
					TockWorks.light(scene.box);
				}
			}
			// S7: the shears go back; he turns round
			case 1086 -> him.setItemSlot(EquipmentSlot.MAINHAND, scene.heldBefore.copy());
			default -> {
			}
		}
		// S2: sparks off the bench while he welds
		if (scene.age >= 190 && scene.age < 320 && scene.age % 4 == 0) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, bench.x, bench.y, bench.z, 3, 0.1, 0.05, 0.1, 0.15);
			if (scene.age % 16 == 0) {
				level.playSound(null, bench.x, bench.y, bench.z, SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 0.3F, 1.8F);
			}
		}
	}

	/** Where the test piece sits: the far bench, on his other side from you. */
	private static Vec3 test(final Scene scene) {
		final Vec3 side = new Vec3(-scene.away.z, 0.0, scene.away.x);
		return scene.him.position().add(scene.away.scale(2.5)).add(side.scale(-2.5)).add(0.0, 1.0, 0.0);
	}

	private static void end(final Scene scene, final boolean seen) {
		WATCHING.remove(scene.guest.getUUID());
		TockWorks.unpin(scene.him);
		if (scene.him.isAlive() && scene.him.getMainHandItem().is(Items.SHEARS) && !scene.heldBefore.is(Items.SHEARS)) {
			scene.him.setItemSlot(EquipmentSlot.MAINHAND, scene.heldBefore.copy());
		}
		if (seen && scene.him.level() instanceof ServerLevel level) {
			// everyone who stood and watched has met Tock now
			for (ServerPlayer p : level.players()) {
				if (p.distanceToSqr(scene.him) < LEAVE * LEAVE) {
					p.setAttached(MET, true);
				}
			}
		}
	}

	// ---- on the road and in his lab ---------------------------------------------------------------------------------

	private static void kettle(final Mob him) {
		if (!(him.level() instanceof ServerLevel level)) {
			return;
		}
		speak(level, him, false, "road.him");
		final UUID id = him.getUUID();
		later(level, 50, () -> {
			if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
				final Entity swarm = TockWorks.swarm(m);
				if (swarm != null) {
					level.sendParticles(ParticleTypes.CLOUD, swarm.getX(), swarm.getY() + 0.2, swarm.getZ(), 6, 0.1, 0.1, 0.1, 0.02);
				}
				speak(level, swarm != null ? swarm : m, true, "road.tock");
			}
		});
	}

	// ---- his echoes fight with it -----------------------------------------------------------------------------------

	/** Hurt by {@code foe}: "Tock, the usual." A wall between them, a decoy of him running off. Not again for a minute. */
	private static void usual(final Mob him, final LivingEntity foe) {
		if (!(him.level() instanceof ServerLevel level)) {
			return;
		}
		final long now = level.getGameTime();
		final Long last = USUAL.get(him.getUUID());
		if (last != null && now - last < USUAL_AGAIN && now >= last) {
			return;
		}
		USUAL.put(him.getUUID(), now);
		speak(level, him, false, "echo.him");
		final UUID id = him.getUUID();
		later(level, 15, () -> {
			if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
				final Entity swarm = TockWorks.swarm(m);
				speak(level, swarm != null ? swarm : m, true, "echo.tock");
				TockWorks.wall(m, foe.isAlive() ? foe.position() : m.position().add(Vec3.directionFromRotation(0.0F, m.getYRot())), WALL_OUT, WALL_TICKS);
				TockWorks.decoy(m, foe.isAlive() ? foe : null);
			}
		});
	}

	// ---- helpers -----------------------------------------------------------------------------------------------------

	private record Later(ServerLevel level, long at, Runnable then) {
	}

	private static final List<Later> QUEUE = new ArrayList<>();

	private static void later(final ServerLevel level, final int ticks, final Runnable then) {
		QUEUE.add(new Later(level, level.getGameTime() + ticks, then));
	}

	private static void runLater(final MinecraftServer server) {
		for (Iterator<Later> it = QUEUE.iterator(); it.hasNext();) {
			final Later l = it.next();
			if (l.level.getGameTime() >= l.at) {
				it.remove();
				l.then.run();
			}
		}
	}

	/** {@code who} says the line {@code key} in a bubble (Tock's amethyst, his white); without Kingdoms, in nearby chat. */
	private static void speak(final ServerLevel level, final @Nullable Entity who, final boolean tock, final String key) {
		if (who == null) {
			return;
		}
		final Component words = Component.translatable("tock.jaymosnanites." + key);
		if (ZFighterKingdoms.say(who, words, tock ? TockWorks.COLOR : HIS_COLOR, HEARD)) {
			return;
		}
		final Component name = tock ? Component.translatable("tock.jaymosnanites.name") : who.getDisplayName();
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(who) < HEARD * HEARD) {
				p.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", name, words));
			}
		}
	}

	private static void face(final Mob him, final Vec3 d) {
		if (d.horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		final float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
		him.setYRot(yaw);
		him.setYBodyRot(yaw);
		him.setYHeadRot(yaw);
	}
}
