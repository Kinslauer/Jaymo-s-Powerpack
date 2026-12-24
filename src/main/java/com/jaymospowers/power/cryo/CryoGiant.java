package com.jaymospowers.power.cryo;

import com.jaymospowers.compat.KitchenSnow;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.wounds.Downed;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sneak + R, the giant ball: snow gathers into a ball over your head and grows while the key is held. Let go and it's
 * thrown; tapped instead, it stays up, and Sneak + R sets it down while R throws it. Looking at a loose ball, Sneak + R
 * takes that one up instead, with whoever is rolled up in it. The ball itself is Jaymo's Kitchen's (its big snowball,
 * {@link KitchenSnow}); without Kitchen there is none.
 * <p>
 * Ice mode packs it hard: it hurts by its size, smashes glass, lays Frostbite, and from 3 blocks across freezes solid
 * whoever it strikes. Snow mode keeps it soft: it never hurts, it knocks people down, rolls on and swallows them; on the
 * light road a foe downed inside is taken alive. Lying snow round you is pulled into it ({@link CryoReserve}).
 */
public final class CryoGiant {
	/** Across (blocks): when it appears, a fresh awakening's biggest, every ability learned, the top Mastery rank, in your Blizzard. */
	static final float START = 0.5F, FRESH = 1.0F, LEARNED = 2.0F, PARAGON = 5.0F, STORM = 8.0F;
	/** How much it grows a tick from the air, and more with snow pulled in. */
	static final float GROW = 0.035F, GROW_SNOW = 0.035F;
	/** Every so many ticks of growing it pulls this many layers of snow. */
	static final int DRAW_EVERY = 4, DRAW = 2;
	/** Hunger a tick while it grows (half with snow pulled in, more in a hot land), and just held up. */
	static final float EXHAUSTION = 0.03F, HOLD_EXHAUSTION = 0.004F;
	static final int MIN_FOOD = 6;
	/** Let go within this many ticks, it was a tap: the ball stays up. */
	static final int TAP = 6;
	static final int COOLDOWN = 160;
	/** Packed: damage, and how much more a block across. */
	static final float DAMAGE = 4.0F, DAMAGE_PER_BLOCK = 3.2F;
	/** How far (blocks) a loose ball is taken up from. */
	static final double LIFT_REACH = 4.5;
	/** How long after a ball swallowed them a foe downed in it is still taken alive (ticks). */
	static final int SWALLOWED_TICKS = 600;

	private static final class Hold {
		final long since;
		/** The key is down, and the ball made (not picked up): it grows. */
		boolean down = true;
		final boolean made;
		/** How many times it pulled at the snow, and how many layers came. */
		int pulls, layers;

		Hold(long since, boolean made) {
			this.since = since;
			this.made = made;
		}

		float share() {
			return this.pulls == 0 ? 0.0F : Math.min(1.0F, this.layers / (float)(this.pulls * DRAW));
		}
	}

	private record Swallowed(UUID by, long until) {
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Map<LivingEntity, Swallowed> INSIDE = new WeakHashMap<>();

	private CryoGiant() {
	}

	/** The biggest ball {@code player} can make or roll (blocks across). */
	public static float most(Player player) {
		if (CryoBlizzard.raging(player)) {
			return STORM;
		}
		float learned = FRESH + (LEARNED - FRESH) * Math.min(1.0F, Mastery.unlocked(player) / (float)Mastery.ALL);
		return CryoLent.lent(player) ? LEARNED : learned + (PARAGON - LEARNED) * Math.min(1.0F, Mastery.rank(player) / (float)com.jaymospowers.core.Training.RANKS);
	}

	/** Holding a ball up (either side). */
	public static boolean holding(Player player) {
		return KitchenSnow.held(player) > 0.0F;
	}

	/** Sneak + R down: a ball up is set down; a loose one looked at is taken up; else a new one gathers. */
	static void press(ServerPlayer player) {
		if (holding(player)) {
			setDown(player);
			return;
		}
		if (!KitchenSnow.giant()) {
			return;
		}
		long now = player.level().getGameTime();
		if (KitchenSnow.lift(player, LIFT_REACH)) {
			Hold hold = new Hold(now, false);
			HOLDS.put(player.getUUID(), hold);
			return;
		}
		if (!CryoPower.ready(player, CryoState.GIANT) || player.isPassenger()) {
			return;
		}
		if (CryoPower.spent(player, MIN_FOOD)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cryo_hungry").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (KitchenSnow.raise(player, START, !CryoPower.snow(player))) {
			HOLDS.put(player.getUUID(), new Hold(now, true));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
		}
	}

	/** The key let go: after a hold the ball is thrown, after a tap it stays up. */
	static void release(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null || !hold.down) {
			return;
		}
		hold.down = false;
		if (player.level().getGameTime() - hold.since > TAP) {
			hurl(player);
		}
	}

	/** Throws the ball held up; false if there's none. */
	static boolean hurl(ServerPlayer player) {
		float size = KitchenSnow.held(player);
		if (size <= 0.0F) {
			return false;
		}
		boolean hard = !CryoPower.snow(player);
		if (!KitchenSnow.hurl(player, hard, (DAMAGE + DAMAGE_PER_BLOCK * size) * CryoPower.strength(player), 1.0)) {
			return false;
		}
		done(player);
		return true;
	}

	private static void setDown(ServerPlayer player) {
		KitchenSnow.setDown(player);
		done(player);
	}

	private static void done(ServerPlayer player) {
		Hold hold = HOLDS.remove(player.getUUID());
		if (hold != null && hold.made) {
			CryoPower.cooldown(player, CryoState.GIANT, CryoReserve.wait(COOLDOWN, hold.share()));
		}
	}

	/** The power is gone, or its user down: the ball drops. */
	static void end(ServerPlayer player) {
		if (HOLDS.remove(player.getUUID()) != null) {
			KitchenSnow.setDown(player);
		}
	}

	static void tick(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null) {
			return;
		}
		float size = KitchenSnow.held(player);
		if (size <= 0.0F) {
			done(player);
			return;
		}
		if (player.isPassenger() || player.isSleeping() || player.isSpectator()) {
			setDown(player);
			return;
		}
		if (!hold.down || !hold.made || CryoPower.spent(player, MIN_FOOD)) {
			player.causeFoodExhaustion(HOLD_EXHAUSTION);
			return;
		}
		int age = (int)(player.level().getGameTime() - hold.since);
		float most = most(player);
		if (age % DRAW_EVERY == 0 && size < most) {
			hold.pulls++;
			hold.layers += CryoReserve.draw(player, DRAW);
		}
		float share = hold.share();
		if (!KitchenSnow.swell(player, GROW + GROW_SNOW * share, most)) {
			player.causeFoodExhaustion(HOLD_EXHAUSTION);
			return;
		}
		player.causeFoodExhaustion(EXHAUSTION * (1.0F - 0.5F * share) * CryoReserve.landCost(player));
		gather(player, size, age);
	}

	/** Snow streams up from round the feet into the ball. */
	private static void gather(ServerPlayer player, float size, int age) {
		ServerLevel level = player.level();
		Vec3 at = player.position();
		Vec3 ball = at.add(0.0, player.getBbHeight() + size * 0.5, 0.0);
		for (int i = 0; i < 3; i++) {
			double turn = age * 0.35 + i * Math.PI * 2.0 / 3.0, far = 1.2 + size * 0.5;
			Vec3 from = at.add(Math.cos(turn) * far, 0.1 + (age * 3 + i * 7) % 20 / 20.0 * (player.getBbHeight() + size * 0.3), Math.sin(turn) * far);
			Vec3 way = ball.subtract(from).normalize();
			// (a count of 0 sends one flake along the way given)
			level.sendParticles(ParticleTypes.SNOWFLAKE, from.x, from.y, from.z, 0, way.x, way.y, way.z, 0.18);
		}
		if (age % 8 == 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8F, 1.3F - size * 0.1F);
		}
	}

	// ---- what the ball does ----

	/** Whom {@code by}'s ball passes over: their pets, and players they can't harm. */
	public static boolean spares(LivingEntity by, LivingEntity target) {
		return target instanceof TamableAnimal pet && pet.isOwnedBy(by) || by instanceof Player player && target instanceof Player other && !player.canHarmPlayer(other);
	}

	/** A packed ball {@code size} across struck {@code target}: Frostbite, more for a bigger one and for a square hit. */
	public static void struck(LivingEntity target, @Nullable LivingEntity by, float size, boolean direct) {
		CryoFrostbite.bite(target, by, Math.max(1, Math.round(size * (direct ? 1.0F : 0.5F))));
	}

	/** A soft giant took {@code target} in. */
	public static void swallowed(LivingEntity target, @Nullable LivingEntity by) {
		if (by instanceof ServerPlayer player && KitchenSnow.cryo(player)) {
			INSIDE.put(target, new Swallowed(player.getUUID(), target.level().getGameTime() + SWALLOWED_TICKS));
		}
	}

	/** On the light road, whoever goes down inside a ball is taken alive. */
	static void watch(MinecraftServer server) {
		for (Iterator<Map.Entry<LivingEntity, Swallowed>> it = INSIDE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<LivingEntity, Swallowed> e = it.next();
			LivingEntity target = e.getKey();
			if (!target.isAlive() || target.isRemoved() || !KitchenSnow.inside(target) || target.level().getGameTime() > e.getValue().until) {
				it.remove();
				continue;
			}
			if (Downed.isDowned(target)) {
				ServerPlayer by = server.getPlayerList().getPlayer(e.getValue().by);
				if (by != null && Roads.chosen(by, "cryo") && !Roads.dark(by, "cryo")) {
					Roads.bindAlive((ServerLevel)target.level(), target);
				}
				it.remove();
			}
		}
	}

	static void clear() {
		HOLDS.clear();
		INSIDE.clear();
	}
}
