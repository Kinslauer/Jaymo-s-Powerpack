package com.jaymospowers.core.fx;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * One landing look for every power (Andy's nanite picks D2, F3 and Q7): a big landing cracks the ground in a ring round
 * the feet (the block-breaking cracks, fading a stage at a time), sends a shockwave ring out over it in the power's own
 * colour, kicks up the ground's dust and shakes the screens of those near. The Rig's one-knee landing and the nanites'
 * superhero landing call it with their own colours; any other power's holder who lands a big fall gets it in their power's
 * colour ({@link Power#color}), whatever caught or didn't catch the fall. The pose is each power's own (the one-knee pose
 * is shared: the client's {@code LandingLook.kneel}).
 */
public final class LandingFx {
	/** A fall this long or more (blocks) is a big landing for a power's holder; at {@link #FULL_FALL} it's as big as it gets. */
	static final double BIG_FALL = 8.0, FULL_FALL = 24.0;
	/** The cracks: how many (fewest, more with power), how far out (blocks), their stages (0-9) and how long each stage lasts as it fades (ticks). */
	static final int CRACKS = 8, CRACKS_MORE = 10, CRACK_STAGE_FROM = 4, CRACK_STAGE_TO = 9, CRACK_STEP = 14;
	static final double CRACK_RADIUS = 2.5, CRACK_RADIUS_MORE = 2.0;
	/** The shockwave ring (blocks across, more with power), the dust (puffs round the ring) and the shake. */
	static final float RING = 2.6F, RING_MORE = 3.0F, SHAKE = 0.35F, SHAKE_MORE = 0.65F;
	static final int DUST_PUFFS = 16;
	static final double SHAKE_RANGE = 20.0;

	/** A crack fading off a block. */
	private static final class Crack {
		final ServerLevel level;
		final int id;
		final BlockPos pos;
		int age, stage;

		Crack(ServerLevel level, int id, BlockPos pos, int stage) {
			this.level = level;
			this.id = id;
			this.pos = pos;
			this.stage = stage;
		}
	}

	private static final List<Crack> FADING = new ArrayList<>();
	/** Each power holder's fall so far (blocks), while in the air. */
	private static final Map<UUID, Double> FALLING = new HashMap<>();
	/** When each player last landed with the look (game time): a power's own landing and the watch never both play. */
	private static final Map<UUID, Long> LANDED = new HashMap<>();

	private LandingFx() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(LandingFx::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			FALLING.remove(handler.player.getUUID());
			LANDED.remove(handler.player.getUUID());
		});
	}

	/** How big a landing from {@code fallDistance} is (0 to 1), counted from {@code from} blocks. */
	public static float power(double fallDistance, double from) {
		return (float)Mth.clamp((fallDistance - from) / (FULL_FALL - from), 0.0, 1.0);
	}

	/**
	 * The landing look for {@code player}, {@code power} (0 to 1) big, in {@code color} (0xRRGGBB). Once a tick at most.
	 * Server.
	 */
	public static void land(ServerPlayer player, float power, int color) {
		land((net.minecraft.world.entity.LivingEntity)player, power, color);
	}

	/** {@link #land(ServerPlayer, float, int)} for anyone: also the nanite folk's own (the Mad Tinkerer's, NanoNpcs). */
	public static void land(net.minecraft.world.entity.LivingEntity player, float power, int color) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LANDED.put(player.getUUID(), now);
		if (last != null && now - last < 2 && now >= last) {
			return;
		}
		FALLING.remove(player.getUUID());
		Vec3 at = player.position();
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), RING + RING_MORE * power, color);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F + 0.4F * power, 0.7F - 0.15F * power);
		if (player instanceof ServerPlayer one) {
			Shakes.heavy(one, at, SHAKE_RANGE, SHAKE + SHAKE_MORE * power);
		} else {
			Shakes.around(level, at, SHAKE_RANGE, SHAKE + SHAKE_MORE * power);
		}
		BlockState floor = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
		if (!floor.isAir() && floor.getRenderShape() != RenderShape.INVISIBLE) {
			for (int i = 0; i < DUST_PUFFS; i++) {
				float angle = i * Mth.TWO_PI / DUST_PUFFS;
				double dx = Mth.cos(angle), dz = Mth.sin(angle);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), at.x + dx * 0.8, at.y + 0.1, at.z + dz * 0.8, 2, 0.15, 0.05, 0.15, 0.12);
			}
		}
		int cracks = CRACKS + Math.round(CRACKS_MORE * power);
		double radius = CRACK_RADIUS + CRACK_RADIUS_MORE * power;
		for (int i = 0; i < cracks; i++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			double distance = 0.5 + level.getRandom().nextDouble() * radius;
			BlockPos pos = BlockPos.containing(at.x + Math.cos(angle) * distance, at.y - 0.5, at.z + Math.sin(angle) * distance);
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) {
				continue;
			}
			int stage = CRACK_STAGE_FROM + level.getRandom().nextInt(CRACK_STAGE_TO - CRACK_STAGE_FROM + 1);
			// a unique id per block so each draws its own crack
			int id = -(pos.hashCode() & 0x3FFFFFFF) - 1;
			level.destroyBlockProgress(id, pos, stage);
			FADING.add(new Crack(level, id, pos, stage));
		}
	}

	/** {@link #land} in the colour of {@code player}'s power (white with none): for a power's own landing move. */
	public static void landAsPower(ServerPlayer player, float power) {
		Power held = Powers.of(player);
		land(player, power, held != null ? held.color() : 0xFFFFFF);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Crack> it = FADING.iterator(); it.hasNext();) {
			Crack crack = it.next();
			if (++crack.age % CRACK_STEP != 0) {
				continue;
			}
			crack.stage--;
			crack.level.destroyBlockProgress(crack.id, crack.pos, crack.stage < 0 ? -1 : crack.stage);
			if (crack.stage < 0) {
				it.remove();
			}
		}
		// every other power's holder: a big fall landed (however it was caught) gets the look in their power's colour
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Power held = Powers.of(player);
			if (held == null || player.isSpectator()) {
				FALLING.remove(player.getUUID());
				continue;
			}
			if (player.isInWater() || player.isFallFlying() || player.isPassenger() || player.getAbilities().flying) {
				FALLING.remove(player.getUUID());
				continue;
			}
			if (!player.onGround()) {
				if (player.fallDistance > 0.0) {
					FALLING.put(player.getUUID(), player.fallDistance);
				} else {
					FALLING.remove(player.getUUID());
				}
				continue;
			}
			Double fell = FALLING.remove(player.getUUID());
			if (fell != null && fell >= BIG_FALL) {
				land(player, power(fell, BIG_FALL), held.color());
			}
		}
	}
}
