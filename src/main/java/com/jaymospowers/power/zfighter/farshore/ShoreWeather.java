package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * What two of the Far Shore's worlds do to whoever is on them (Andy's page: "you always get a warning", "not quite dead").
 * <p>
 * <b>Cullet's storm.</b> The lightning there never stops, and the ground tells you first: where it's about to come down it hums and
 * sparks for {@link #WARNS} ticks. Where it hits open sand it leaves a small spire of glass, never near anything somebody built.
 * <p>
 * <b>Longbone's heart.</b> Every few minutes something far down beats, once. The ground jumps, a low swell runs through it ({@link ShoreSwell}), and anyone deep in its caves is
 * swept along by what comes through them.
 */
public final class ShoreWeather {
	// ---- tuning ----
	/** The ground hums this long before a strike, and they come this far apart for each player (ticks, the least and as much again). */
	private static final int WARNS = 60, BETWEEN = 360;
	/** How near a strike may be to somebody, and how far (blocks). */
	private static final double NEAR = 5.0, FAR = 34.0;
	/** One strike in this many leaves glass, and nothing built may be this near it. */
	private static final int GLASS = 3, CLEAR = 7;
	/** How many rods stand round Rodfield (tools/gen_shore_camps.py). */
	private static final int RODS = 9;
	/** Longbone's heart beats once in this many ticks; caves under this height are swept, this hard. */
	private static final int BEAT = 4800, DEEP = 18;
	private static final double SWEEPS = 1.1;
	private static final float SWEPT = 4.0F;

	private static final class Strike {
		final BlockPos at;
		int left = WARNS;

		Strike(BlockPos at) {
			this.at = at;
		}
	}

	private static final List<Strike> COMING = new ArrayList<>();

	private ShoreWeather() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel cullet = server.getLevel(ShoreWorld.CULLET.level());
			if (cullet != null) {
				storm(cullet, server.getTickCount());
			}
			ServerLevel longbone = server.getLevel(ShoreWorld.LONGBONE.level());
			if (longbone != null && !longbone.players().isEmpty()) {
				ShoreSwell.tick(longbone);
				long beat = longbone.getGameTime() % BEAT;
				if (beat == 0L || beat == 9L) {
					beats(longbone, beat == 0L);
				}
				if (beat == 9L) {
					ShoreSwell.beats(longbone);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> COMING.clear());
	}

	// ---------------------------------------------------------------- Cullet

	private static void storm(ServerLevel level, int now) {
		if (now % 20 == 0) {
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && level.getRandom().nextInt(BETWEEN / 10) == 0) {
					near(level, player);
				}
			}
		}
		for (Iterator<Strike> it = COMING.iterator(); it.hasNext(); ) {
			Strike strike = it.next();
			if (!level.isLoaded(strike.at)) {
				it.remove();
				continue;
			}
			strike.left--;
			if (strike.left > 0) {
				hums(level, strike);
			} else {
				it.remove();
				lands(level, strike.at);
			}
		}
	}

	private static void near(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		double turn = random.nextDouble() * Math.PI * 2.0, off = NEAR + (FAR - NEAR) * random.nextDouble();
		int x = (int) Math.floor(player.getX() + Math.cos(turn) * off), z = (int) Math.floor(player.getZ() + Math.sin(turn) * off);
		ShoreCamp camp = ShoreCamp.CULLET;
		if (camp.off(x, z) < ShoreCamp.REACH + 3) {
			// (Rodfield: its rods have it, high over everyone's heads)
			int rod = random.nextInt(RODS);
			double way = Math.PI * 2.0 * rod / RODS + 0.2;
			BlockPos top = new BlockPos(camp.x + (int) Math.rint(Math.cos(way) * 18.0), camp.y + 24, camp.z + (int) Math.rint(Math.sin(way) * 18.0));
			LightningBolt bolt = level.isLoaded(top) ? EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED) : null;
			if (bolt != null) {
				bolt.snapTo(Vec3.atBottomCenterOf(top));
				bolt.setVisualOnly(true);
				level.addFreshEntity(bolt);
			}
			return;
		}
		if (level.isLoaded(new BlockPos(x, player.getBlockY(), z))) {
			comes(level, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z));
		}
	}

	/** The next one will come down at {@code at}; the ground begins to hum. */
	public static void comes(ServerLevel level, BlockPos at) {
		COMING.add(new Strike(at));
		level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.WEATHER, 2.0F, 0.5F);
	}

	private static void hums(ServerLevel level, Strike strike) {
		if (strike.left % 5 != 0) {
			return;
		}
		double near = 1.0 - strike.left / (double) WARNS;
		level.playSound(null, strike.at, SoundEvents.BEE_LOOP, SoundSource.WEATHER, 1.6F, (float) (0.5 + near));
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, strike.at.getX() + 0.5, strike.at.getY() + 0.2, strike.at.getZ() + 0.5, 3 + (int) (near * 12), 1.6 - near, 0.1, 1.6 - near, 0.05);
		if (strike.left % 20 == 0) {
			MagicFx.ring(level, Vec3.atBottomCenterOf(strike.at).add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), 3.0F, 0x9FE8FF, 16);
		}
	}

	private static void lands(ServerLevel level, BlockPos at) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt != null) {
			bolt.snapTo(Vec3.atBottomCenterOf(at));
			level.addFreshEntity(bolt);
		}
		if (level.getRandom().nextInt(GLASS) == 0 && wild(level, at)) {
			spire(level, at);
		}
	}

	/** Whether there's nothing but the desert's own ground round there. */
	private static boolean wild(ServerLevel level, BlockPos at) {
		if (!ground(level.getBlockState(at.below()))) {
			return false;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = -CLEAR; x <= CLEAR; x++) {
			for (int z = -CLEAR; z <= CLEAR; z++) {
				for (int y = -2; y <= 6; y++) {
					BlockState state = level.getBlockState(pos.setWithOffset(at, x, y, z));
					if (!state.isAir() && !ground(state)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private static boolean ground(BlockState state) {
		return state.is(Blocks.SAND) || state.is(Blocks.SANDSTONE) || state.is(Blocks.GLASS) || state.is(ShoreLand.Of.PALE_GLASS.getBlock()) || state.is(ShoreLand.Of.WHITE_GLASS.getBlock())
			|| state.is(ShoreLand.Of.CYAN_GLASS.getBlock());
	}

	private static void spire(ServerLevel level, BlockPos at) {
		RandomSource random = level.getRandom();
		int tall = 2 + random.nextInt(4);
		for (int y = -1; y < tall; y++) {
			level.setBlockAndUpdate(at.above(y), random.nextInt(3) == 0 ? ShoreLand.Of.CYAN_GLASS : ShoreLand.Of.PALE_GLASS);
		}
		level.playSound(null, at, SoundEvents.GLASS_PLACE, SoundSource.WEATHER, 1.4F, 0.6F);
	}

	// ---------------------------------------------------------------- Longbone

	private static void beats(ServerLevel level, boolean first) {
		for (ServerPlayer player : level.players()) {
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT),
				SoundSource.AMBIENT, player.getX(), player.getY() - 12.0, player.getZ(), 4.0F, first ? 0.5F : 0.42F, level.getRandom().nextLong()));
			Shakes.send(player, first ? 0.9F : 0.5F);
			if (!first || player.isSpectator() || player.isCreative() || player.getY() > DEEP || level.canSeeSky(player.blockPosition())) {
				continue;
			}
			// (what comes through the deep ones comes along the way they run: down the body)
			Vec3 push = new Vec3((level.getRandom().nextDouble() - 0.5) * 0.4, 0.35, player.getX() % 2.0 == 0.0 ? SWEEPS : -SWEEPS);
			player.setDeltaMovement(player.getDeltaMovement().add(push));
			player.syncVelocity = true;
			player.hurtServer(level, level.damageSources().drown(), SWEPT);
			level.sendParticles(MagicFx.mote(0x9A1E22, 2.4F), player.getX(), player.getY() + 1.0, player.getZ(), 90, 2.4, 1.2, 2.4, 0.3);
			level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.AMBIENT, 1.4F, 0.5F);
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.far_shore.beat").withStyle(net.minecraft.ChatFormatting.DARK_RED));
		}
	}
}
