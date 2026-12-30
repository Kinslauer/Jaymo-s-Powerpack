package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a falling world sends down as it closes in (Andy's pick: sirens, bombers and landing parties). Every few minutes the
 * horns sound over somebody on the world it's falling on, and {@link #WARNING} ticks later either three {@link RaidBomber
 * bombers} cross over abreast or a party of its soldiers comes down out of the sky. Both go for the {@link StarGun gun} if
 * it's near. The flight of the bombers is ported from Incursions: Colliding Worlds 1.6.2 ({@code Raids}, davit), with
 * their leave.
 */
public final class Raids {
	// ---- tuning ----
	/** From the horns to the raid (ticks), and how often they sound till then. */
	private static final int WARNING = 160, HORN_EVERY = 40;
	/** How long between raids (ticks), at least and at most. */
	private static final int LEAST = 5000, MOST = 9000;
	/** The horns are heard this far off, and a raid goes for a gun within this of whoever it's sent at (blocks). */
	private static final double HEARD = 160.0, GUN_WITHIN = 160.0;
	/** Bombers: their speed, how high over the ground, how far apart, and how far off they start (blocks, at most). */
	private static final double SPEED = 1.15;
	private static final int HIGH = 42, APART = 13, FAR_LEAST = 48, FAR_MOST = 120;
	/** A landing party: how many (and how many more for each other player), from how high, and how far off they land. */
	private static final int PARTY = 4, EACH_MORE = 2, PARTY_MOST = 10, DROP = 26;
	private static final double LAND_LEAST = 18.0, LAND_MOST = 32.0;

	/** On those who came down in a raid. */
	public static final String TAG = "jaymospowers_incursion_raider";

	public static EntityType<RaidBomber> BOMBER;
	public static EntityType<RaidBomb> BOMB;

	private record Coming(UUID over, int world, int at, boolean bombs) {
	}

	private static final List<Coming> COMING = new ArrayList<>();
	/** The next raid on each world that one's closing in on, by the server's ticks. */
	private static final Map<Integer, Integer> NEXT = new HashMap<>();

	private Raids() {
	}

	static void init() {
		ResourceKey<EntityType<?>> bomber = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("raid_bomber"));
		BOMBER = Registry.register(BuiltInRegistries.ENTITY_TYPE, bomber, EntityType.Builder.<RaidBomber>of(RaidBomber::new, MobCategory.MISC)
			.sized(4.0F, 1.6F).fireImmune().noSave().noLootTable().clientTrackingRange(16).updateInterval(1).build(bomber));
		FabricDefaultAttributeRegistry.register(BOMBER, RaidBomber.createAttributes());
		ResourceKey<EntityType<?>> bomb = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("raid_bomb"));
		BOMB = Registry.register(BuiltInRegistries.ENTITY_TYPE, bomb, EntityType.Builder.<RaidBomb>of(RaidBomb::new, MobCategory.MISC)
			.sized(0.5F, 0.8F).fireImmune().noSave().noLootTable().clientTrackingRange(12).updateInterval(2).build(bomb));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
	}

	static void forget() {
		COMING.clear();
		NEXT.clear();
	}

	static void tick(MinecraftServer server) {
		if (!Incursion.falling(server)) {
			forget();
			return;
		}
		int now = server.getTickCount();
		NEXT.keySet().removeIf(world -> !Incursion.state(server, world).on());
		for (Coming raid : List.copyOf(COMING)) {
			ServerPlayer over = server.getPlayerList().getPlayer(raid.over());
			Incursion.State state = Incursion.state(server, raid.world());
			if (!state.on() || over == null || !over.isAlive() || over.level() != Incursion.level(server, raid.world())) {
				COMING.remove(raid);
			} else if (now >= raid.at()) {
				COMING.remove(raid);
				Vec3 at = aim(over);
				if (LastIncursion.active(server, raid.world()) && state.near() >= Upfall.Stage.FOLK.from) {
					fly(over.level(), at);
					party(over.level(), at, state.what());
				} else if (raid.bombs()) {
					fly(over.level(), at);
				} else {
					party(over.level(), at, state.what());
				}
			} else if ((raid.at() - now) % HORN_EVERY == 0) {
				horns(over);
			}
		}
		for (Incursion.State state : Incursion.all(server)) {
			StarGun.tick(server, state);
			// (its last shot may have ended it)
			if (state.closing() && Incursion.state(server, state.target()).on()) {
				sends(server, state, now);
			}
		}
	}

	/** On toward the next raid on the world {@code state} is falling on. */
	private static void sends(MinecraftServer server, Incursion.State state, int now) {
		RandomSource random = server.overworld().getRandom();
		boolean last = LastIncursion.active(server, state.target());
		boolean stripped = state.what() == Incursion.Kind.STRIPPED;
		int least = last ? LEAST / 2 : stripped ? LEAST * 3 / 4 : LEAST, most = last ? MOST / 2 : stripped ? MOST * 3 / 4 : MOST;
		Integer next = NEXT.get(state.target());
		if (next == null) {
			// (the first comes soon after it starts to close in; raiders on a stripped world are already eyeing us)
			int soon = stripped ? LEAST / 8 : least / 4;
			NEXT.put(state.target(), now + soon + random.nextInt(soon));
		} else if (now >= next) {
			NEXT.put(state.target(), now + least + random.nextInt(most - least));
			ServerLevel level = Incursion.level(server, state.target());
			List<ServerPlayer> there = level == null ? List.of() : level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
			if (!there.isEmpty()) {
				begin(there.get(random.nextInt(there.size())), random.nextBoolean());
			}
		}
	}

	/** Sounds the horns over {@code player}: bombers, or a landing party. */
	static void begin(ServerPlayer player, boolean bombs) {
		COMING.add(new Coming(player.getUUID(), Incursion.on(player.level()).target(), player.level().getServer().getTickCount() + WARNING, bombs));
		horns(player);
	}

	private static void horns(ServerPlayer over) {
		for (ServerPlayer player : over.level().players()) {
			if (player.distanceTo(over) < HEARD) {
				over.level().playSound(null, player.getX(), player.getY() + 8.0, player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 60.0F, 0.7F);
			}
		}
	}

	/** What a raid sent at {@code over} goes for: the gun if it's near, or them. */
	private static Vec3 aim(ServerPlayer over) {
		@Nullable BlockPos gun = StarGun.near(over.level(), over.position(), GUN_WITHIN);
		return gun == null ? over.position() : Vec3.atCenterOf(gun);
	}

	private static void fly(ServerLevel level, Vec3 over) {
		RandomSource random = level.getRandom();
		double a = random.nextDouble() * Math.PI * 2.0, dx = Math.cos(a), dz = Math.sin(a);
		int far = Mth.clamp(level.getServer().getPlayerList().getSimulationDistance() * 16 - 24, FAR_LEAST, FAR_MOST);
		int high = level.getMinY();
		for (int d = -FAR_LEAST; d <= FAR_LEAST; d += 12) {
			int x = Mth.floor(over.x + dx * d), z = Mth.floor(over.z + dz * d);
			if (level.hasChunk(x >> 4, z >> 4)) {
				high = Math.max(high, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
			}
		}
		Vec3 aim = new Vec3(over.x + (random.nextDouble() - 0.5) * 10.0, Math.min(level.getMaxY() + 40, high + HIGH), over.z + (random.nextDouble() - 0.5) * 10.0);
		for (int i = -1; i <= 1; i++) {
			double back = far + Math.abs(i) * 11;
			Vec3 mine = aim.add(-dz * i * APART, 0.0, dx * i * APART);
			RaidBomber.send(level, mine.add(-dx * back, 0.0, -dz * back), new Vec3(dx * SPEED, 0.0, dz * SPEED), mine, (int)((back + far) / SPEED));
		}
	}

	private static void party(ServerLevel level, Vec3 over, Incursion.Kind kind) {
		RandomSource random = level.getRandom();
		int many = Math.min(PARTY_MOST, PARTY + EACH_MORE * (level.players().size() - 1));
		double a = random.nextDouble() * Math.PI * 2.0;
		List<Mob> down = new ArrayList<>();
		for (int i = 0; i < many; i++) {
			double turn = a + (random.nextDouble() - 0.5) * 1.2, r = Mth.lerp(random.nextDouble(), LAND_LEAST, LAND_MOST);
			int x = Mth.floor(over.x + Math.cos(turn) * r), z = Mth.floor(over.z + Math.sin(turn) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + DROP + random.nextInt(8);
			Mob soldier = Landing.soldier(level, kind, x + 0.5, y, z + 0.5);
			if (soldier == null) {
				continue;
			}
			soldier.addTag(TAG);
			soldier.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false));
			level.addFreshEntity(soldier);
			down.add(soldier);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, true, false, x + 0.5, y + 1.0, z + 0.5, 20, 0.4, 0.8, 0.4, 0.02);
		}
		level.playSound(null, over.x, over.y + 20.0, over.z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 6.0F, 0.6F);
		Answer.turnOut(level, over, down);
	}
}
