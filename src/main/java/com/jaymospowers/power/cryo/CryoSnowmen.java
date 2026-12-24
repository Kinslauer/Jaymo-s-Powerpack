package com.jaymospowers.power.cryo;

import com.jaymospowers.compat.KitchenSnow;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Training;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Sneak + Z, the cold wakes a snowman. Looking at one that was built, it comes awake with no pumpkin; on open snow, one of
 * two balls stands up out of it. It goes with you, fights what you fight, and throws snowballs in Snow mode or ice shards
 * out of it, until it melts (it keeps where snow lies). One at a fresh awakening, three at the top Mastery rank. Riding
 * one, Sneak + R (the giant ball's key) puts one more ball under it. The Blizzard raises a few of its own, gone with it.
 * The snowmen are Jaymo's Kitchen's ({@link KitchenSnow}); without Kitchen there are none.
 */
public final class CryoSnowmen {
	/** At once: a fresh awakening's, and how many more at the top Mastery rank. */
	static final int FIRST = 1, MORE = 2;
	/** How far off (blocks) one is woken, and how far off one stands up. */
	static final double WAKES_FROM = 6.0, RISES_FROM = 6.0;
	/** Layers of snow one takes to stand up, and how few will do. */
	static final int LAYERS = 12, ENOUGH = 6;
	/** The foot of one raised: this share of your biggest giant ball, between these. */
	static final float SHARE = 0.55F, SMALLEST = 1.0F, BIGGEST = 2.4F;
	static final int COOLDOWN = 200, GROW_COOLDOWN = 60;
	/** Hunger for waking or raising one, and for a ball more (less with snow pulled in). */
	static final float EXHAUSTION = 3.0F, GROW_EXHAUSTION = 2.0F;
	static final int MIN_FOOD = 6;
	/** One a snowman throws shards for you: a share of your own shard's harm. */
	static final float SHARD_SHARE = 0.75F;
	/** The Blizzard's: how many, how far from you, how big, and how often it looks for room for one it still owes (ticks). */
	static final int STORM_FIRST = 2, STORM_MORE = 2, STORM_EVERY = 10, STORM_UNTIL = 100;
	static final double STORM_NEAR = 3.5, STORM_FAR = 8.0;

	private CryoSnowmen() {
	}

	/** How many {@code player} keeps awake at once. */
	public static int most(Player player) {
		return FIRST + Math.round(MORE * rank(player));
	}

	private static float rank(Player player) {
		return Math.min(1.0F, Mastery.rank(player) / (float)Training.RANKS);
	}

	/** Sneak + Z. */
	static void press(ServerPlayer player) {
		if (!KitchenSnow.snowmen() || player.isPassenger() || CryoGiant.holding(player) || !CryoPower.ready(player, CryoState.SNOWMAN)) {
			return;
		}
		if (CryoPower.spent(player, MIN_FOOD)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cryo_hungry").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (KitchenSnow.wake(player, WAKES_FROM, most(player))) {
			done(player, EXHAUSTION, 0.0F);
			return;
		}
		int lying = CryoReserve.lying(player);
		if (lying < ENOUGH && !CryoReserve.inSnow(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cryo_no_snow").withStyle(ChatFormatting.GRAY));
			return;
		}
		Vec3 at = ground(player);
		float share = Math.min(1.0F, lying / (float)LAYERS);
		float base = Math.clamp(CryoGiant.most(player) * SHARE, SMALLEST, BIGGEST) * (0.75F + 0.25F * share);
		if (at != null && KitchenSnow.raiseSnowman(player, at, base, most(player), false)) {
			CryoReserve.draw(player, LAYERS);
			done(player, EXHAUSTION, share);
		}
	}

	private static void done(ServerPlayer player, float exhaustion, float share) {
		player.causeFoodExhaustion(exhaustion * (1.0F - 0.5F * share));
		CryoPower.cooldown(player, CryoState.SNOWMAN, CryoReserve.wait(COOLDOWN, share));
		CryoMoves.begin(player, CryoMoves.WALL);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** Where {@code player} looks, on a floor near them; straight ahead of their feet if they look at none. Never through a wall or a ceiling. */
	private static @org.jspecify.annotations.Nullable Vec3 ground(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 at = before(player, eye, player.getLookAngle().scale(RISES_FROM));
		if (at == null || at.subtract(player.position()).horizontalDistance() < 2.5) {
			Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(3.0);
			at = before(player, eye, ahead);
			at = at == null ? eye.add(ahead) : at;
		}
		return floor(level, at, 5);
	}

	/** Just short of the block {@code way} from {@code eye} meets; null if it meets none. */
	private static @org.jspecify.annotations.Nullable Vec3 before(ServerPlayer player, Vec3 eye, Vec3 way) {
		BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(way), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.6)) : null;
	}

	/** The top of the floor under {@code from}, no more than {@code down} below; null if there is none, or {@code from} is in something. */
	private static @org.jspecify.annotations.Nullable Vec3 floor(ServerLevel level, Vec3 from, int down) {
		BlockHitResult hit = level.clip(new ClipContext(from, from.subtract(0.0, down, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == HitResult.Type.BLOCK && !hit.isInside() ? hit.getLocation() : null;
	}

	/** On a snowman, Sneak + R: one more ball under it. True if they ride one (so the key was meant for it). */
	static boolean grow(ServerPlayer player) {
		if (!KitchenSnow.ask(player)) {
			return false;
		}
		if (CryoPower.ready(player, CryoState.GIANT) && !CryoPower.spent(player, MIN_FOOD) && KitchenSnow.growRidden(player, Math.max(BIGGEST, CryoGiant.most(player)))) {
			float share = CryoReserve.draw(player, LAYERS) / (float)LAYERS;
			player.causeFoodExhaustion(GROW_EXHAUSTION * (1.0F - 0.5F * share) * CryoReserve.landCost(player));
			CryoPower.cooldown(player, CryoState.GIANT, CryoReserve.wait(GROW_COOLDOWN, share));
		}
		return true;
	}

	/** {@code snowman}, awake for {@code maker}, throws at {@code target}: an ice shard, unless they are in Snow mode (then its own snowball: false). */
	public static boolean throwsFor(ServerPlayer maker, LivingEntity snowman, LivingEntity target) {
		if (!KitchenSnow.cryo(maker) || CryoPower.snow(maker)) {
			return false;
		}
		CryoShards.throwFrom(maker, snowman, target, SHARD_SHARE);
		return true;
	}

	// ---- the Blizzard's own ----

	/** While the Blizzard rages at {@code age} ticks old: its snowmen stand up round {@code player}, those there's room for. */
	static void storm(ServerPlayer player, long age) {
		if (!KitchenSnow.snowmen() || age % STORM_EVERY != 5 || age > STORM_UNTIL) {
			return;
		}
		if (age / STORM_EVERY >= STORM_FIRST + Math.round(STORM_MORE * rank(player))) {
			return;
		}
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		for (int i = 0; i < 8; i++) {
			double turn = random.nextDouble() * Math.PI * 2.0, far = STORM_NEAR + random.nextDouble() * (STORM_FAR - STORM_NEAR);
			Vec3 at = floor(level, player.position().add(Math.cos(turn) * far, 1.5, Math.sin(turn) * far), 6);
			if (at != null && level.isLoaded(BlockPos.containing(at)) && KitchenSnow.raiseSnowman(player, at, 1.0F + random.nextFloat() * 0.5F, most(player), true)) {
				return;
			}
		}
	}
}
