package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What the air of the giants does ({@link OuterKind#GIANT}). The wind has the islands: every so often a gust shoves whoever is standing in the
 * open, unless they've ducked. Below them the air thickens till it holds you up as you fall ({@link #THICK}); right down in the dark it
 * presses on you ({@link #PRESSES}), and it rains diamonds. Here and there on the floor the hot air goes back up in a column
 * ({@link #rise}), and takes you with it.
 */
public final class OuterAir {
	// ---- tuning ----
	/** Under this height the air holds you up as you fall; under this it presses on you; and as high as a column of it goes. */
	public static final int THICK = 78, PRESSES = 8;
	private static final int TOPS = OddLand.ISLES + 22;
	/** How often it hurts down there (ticks), and how often through good armour ({@link #ARMOURED} points of it). */
	private static final int HURTS = 60, HURTS_LESS = 160, ARMOURED = 15;
	/** A diamond comes down near each player once in about this many ticks, and no more than this many for anybody in a day. */
	private static final int DIAMOND = 260, A_DAY = 40;
	/** A gust comes once in about this many ticks, blows this long and this hard. */
	private static final int GUST = 500, BLOWS = 14;
	private static final double SHOVE = 0.085;
	/** One column of rising air to a square this wide, this far round, and how hard it lifts. */
	private static final int APART = 88;
	private static final double ROUND = 3.6;
	private static final int LIFT = 13;

	private static final class Blow {
		final double x, z;
		int left = BLOWS;

		Blow(double x, double z) {
			this.x = x;
			this.z = z;
		}
	}

	private static final Map<UUID, Blow> BLOWING = new HashMap<>();
	/** How many diamonds have come down for each today, and which day that is. */
	private static final Map<UUID, int[]> CAME = new HashMap<>();
	private static final Map<UUID, Integer> PRESSED = new HashMap<>();

	private OuterAir() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Outer.level(server);
			if (level == null) {
				return;
			}
			for (ServerPlayer player : level.players()) {
				if (OuterWorld.at(player.getX()).kind == OuterKind.GIANT && player.isAlive() && !player.isSpectator()) {
					giant(level, player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BLOWING.clear();
			CAME.clear();
			PRESSED.clear();
		});
	}

	/** The middle (x, z) of the column of rising air nearest a place on a giant; the same on both sides. */
	public static double[] rise(double x, double z) {
		int cx = Math.floorDiv((int) Math.floor(x), APART), cz = Math.floorDiv((int) Math.floor(z), APART);
		double[] best = null;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				long h = (cx + i) * 0x9E3779B97F4A7C15L ^ (cz + j) * 0xC2B2AE3D27D4EB4FL;
				h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
				h ^= h >>> 29;
				double px = (cx + i) * APART + 10 + (h & 1023) / 1023.0 * (APART - 20), pz = (cz + j) * APART + 10 + (h >>> 20 & 1023) / 1023.0 * (APART - 20);
				if (best == null || Math.hypot(x - px, z - pz) < Math.hypot(x - best[0], z - best[1])) {
					best = new double[] {px, pz};
				}
			}
		}
		return best;
	}

	/** How deep in the dark of a giant {@code y} is: 0 up among the islands, 1 right down in it. */
	public static double deep(double y) {
		return Math.clamp((THICK + 14.0 - y) / 80.0, 0.0, 1.0);
	}

	private static boolean aboard(Player player) {
		return player.getVehicle() instanceof PodEntity;
	}

	private static void giant(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		double y = player.getY();
		gust(level, player, random);
		if (y > THICK && !player.hasEffect(MobEffects.LEVITATION)) {
			return;
		}
		if (!player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying()) {
			double[] rise = rise(player.getX(), player.getZ());
			if (y < TOPS && Math.hypot(player.getX() - rise[0], player.getZ() - rise[1]) < ROUND && !player.isShiftKeyDown()) {
				if (!player.hasEffect(MobEffects.LEVITATION)) {
					level.playSound(null, player.blockPosition(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.WEATHER, 1.0F, 0.6F);
				}
				player.resetFallDistance();
				player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 8, LIFT, false, false, false));
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 160, 0, false, false, true));
			} else if (y < THICK && now % 10 == 0) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false, false));
			}
		}
		if (y > PRESSES || aboard(player)) {
			PRESSED.remove(player.getUUID());
			return;
		}
		if (!player.isCreative()) {
			int pressed = PRESSED.merge(player.getUUID(), 1, Integer::sum);
			if (pressed == 1) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.outer.press").withStyle(ChatFormatting.GOLD));
			}
			if (pressed % (player.getArmorValue() >= ARMOURED ? HURTS_LESS : HURTS) == 0) {
				player.hurtServer(level, player.damageSources().cramming(), 1.0F);
			}
		}
		if (random.nextInt(DIAMOND) == 0) {
			diamond(level, player, random);
		}
	}

	private static void diamond(ServerLevel level, ServerPlayer player, RandomSource random) {
		int day = (int) (level.getGameTime() / 24000L);
		int[] came = CAME.computeIfAbsent(player.getUUID(), id -> new int[] {day, 0});
		if (came[0] != day) {
			came[0] = day;
			came[1] = 0;
		}
		double turn = random.nextDouble() * Math.PI * 2.0, off = 3.0 + 11.0 * random.nextDouble();
		BlockPos at = BlockPos.containing(player.getX() + Math.cos(turn) * off, player.getY() + 16.0 + random.nextInt(6), player.getZ() + Math.sin(turn) * off);
		if (came[1] >= A_DAY || !level.isLoaded(at) || !level.getBlockState(at).isAir()) {
			return;
		}
		came[1]++;
		ItemEntity falls = new ItemEntity(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, new ItemStack(Items.DIAMOND));
		falls.setDeltaMovement(0.0, -0.4, 0.0);
		level.addFreshEntity(falls);
		level.sendParticles(ParticleTypes.END_ROD, falls.getX(), falls.getY(), falls.getZ(), 6, 0.2, 0.6, 0.2, 0.01);
		level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.WEATHER, 2.0F, 0.6F + random.nextFloat() * 0.5F);
	}

	private static void gust(ServerLevel level, ServerPlayer player, RandomSource random) {
		@Nullable Blow blow = BLOWING.get(player.getUUID());
		if (blow == null) {
			if (player.getY() < THICK || random.nextInt(GUST) != 0 || !level.canSeeSky(player.blockPosition().above())) {
				return;
			}
			double turn = random.nextDouble() * Math.PI * 2.0;
			BLOWING.put(player.getUUID(), new Blow(Math.cos(turn), Math.sin(turn)));
			level.playSound(null, player.blockPosition(), SoundEvents.BREEZE_INHALE, SoundSource.WEATHER, 1.2F, 0.5F);
			return;
		}
		if (blow.left-- <= 0) {
			BLOWING.remove(player.getUUID());
			return;
		}
		level.sendParticles(ParticleTypes.CLOUD, player.getX() - blow.x * 4.0, player.getY() + 1.0, player.getZ() - blow.z * 4.0, 0, blow.x, 0.05, blow.z, 0.9);
		// (ducking down, flying your own way or being aboard keeps you where you are)
		if (!player.isShiftKeyDown() && !player.isPassenger() && !player.getAbilities().flying) {
			player.push(blow.x * SHOVE, 0.0, blow.z * SHOVE);
			player.syncVelocity = true;
		}
	}
}
