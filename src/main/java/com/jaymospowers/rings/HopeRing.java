package com.jaymospowers.rings;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.TeamTime;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Azure Hope, the water ring: it mends, washes and wards. Worn, it slowly closes its wearer's hurts ({@link #passive}). Its four powers
 * are on the skill bar ({@code combat/Takedowns}), whatever is in hand:
 * <ul>
 * <li><b>Mend</b>: heals everyone on your side near you.</li>
 * <li><b>Sanctuary</b>: a circle that stays where it was laid. Monsters are pushed out of it (not bosses), and friends in it are hurt less.</li>
 * <li><b>Ward</b>: for a moment, foes' shots coming at you go back the way they came. A friend's never do.</li>
 * <li><b>Cleanse</b>: puts out friends who burn, and washes off poison, wither, weakness, slowness and blindness.</li>
 * </ul>
 * One that would do nothing costs nothing. Beside a power of the wearer's own, each does {@link WatchRings#WITH_POWER} as much: a weaker
 * Mend, a shorter Sanctuary and Ward, a smaller Cleanse.
 */
public final class HopeRing {
	public static final String MEND = "ring_hope_mend", SANCTUARY = "ring_hope_sanctuary", WARD = "ring_hope_ward", CLEANSE = "ring_hope_cleanse";
	static final List<String> MOVES = List.of(MEND, SANCTUARY, WARD, CLEANSE);

	// ---- tuning (each wait is the bar's: data/jaymoskingdoms/spell/move_ring_hope_*.json) ----
	static final int MEND_COST = 26, SANCTUARY_COST = 42, WARD_COST = 32, CLEANSE_COST = 28;
	static final float MEND_HEAL = 6.0F;
	static final double MEND_RADIUS = 10.0, SANCTUARY_RADIUS = 8.0, WARD_RADIUS = 10.0, CLEANSE_RADIUS = 10.0;
	static final int SANCTUARY_TICKS = 160, WARD_TICKS = 40;
	/** How hard a sanctuary pushes a monster out (blocks a tick), and how often it pushes and blesses (ticks). */
	static final double PUSH = 0.45;
	static final int PUSH_EVERY = 2, BLESS_EVERY = 20;
	/** How much faster a turned shot flies. */
	static final double TURNED = 1.25;
	/** The passive: every so many ticks, this much health, for this much charge. */
	static final int PASSIVE_EVERY = 60, PASSIVE_COST = 2;
	static final float PASSIVE_HEAL = 1.0F;
	static final List<Holder<MobEffect>> WASHED = List.of(MobEffects.POISON, MobEffects.WITHER, MobEffects.WEAKNESS, MobEffects.SLOWNESS, MobEffects.BLINDNESS);

	/** A sanctuary laid at {@code at}, or a ward round its maker ({@code at} null), till {@code until} (game time). */
	private record Working(UUID by, ServerLevel level, @Nullable Vec3 at, long until, boolean whole) {
	}

	private static final List<Working> WORKINGS = new ArrayList<>();

	private HopeRing() {
	}

	// ---- the bar ------------------------------------------------------------------------------------------------------

	/** The powers {@code player}'s ring puts on the skill bar (either side). */
	public static List<String> moves(Player player) {
		return WatchRings.worn(player, WatchRing.HOPE).isEmpty() ? List.of() : MOVES;
	}

	public static boolean owns(String move) {
		return MOVES.contains(move);
	}

	/** {@code move} cast from the bar; whether it went (if not, it costs nothing and the bar's wait doesn't start). */
	public static boolean cast(ServerPlayer player, String move) {
		ItemStack ring = WatchRings.worn(player, WatchRing.HOPE);
		if (ring.isEmpty() || !player.isAlive() || Downed.isDowned(player)) {
			return false;
		}
		int cost = switch (move) {
			case MEND -> MEND_COST;
			case SANCTUARY -> SANCTUARY_COST;
			case WARD -> WARD_COST;
			default -> CLEANSE_COST;
		};
		if (!player.isCreative() && WatchRings.charge(ring) < cost) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.watch_ring.low", ring.getHoverName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		ServerLevel level = player.level();
		float strength = WatchRings.strength(player);
		boolean went = switch (move) {
			case MEND -> mend(level, player, strength);
			case SANCTUARY -> sanctuary(level, player, strength);
			case WARD -> ward(level, player, strength);
			case CLEANSE -> cleanse(level, player, strength);
			default -> false;
		};
		if (!went) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.watch_ring.no_need").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!player.isCreative()) {
			WatchRings.addCharge(ring, -cost);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.watch_ring.left", ring.getHoverName(), WatchRingItem.percent(ring))
				.withColor(WatchRing.HOPE.color));
		}
		return true;
	}

	// ---- whose side ---------------------------------------------------------------------------------------------------

	/** Whether {@code body} is on {@code wearer}'s side: themselves, a teammate or party member, their pet or mount, or a follower who takes their orders. */
	static boolean friend(ServerPlayer wearer, Entity body) {
		if (body instanceof ServerPlayer other) {
			return TeamTime.allied(wearer, other);
		}
		return body instanceof LivingEntity living && (Roads.friend(wearer, living)
			|| Boolean.TRUE.equals(KingdomsCompat.call("Followers", "takesOrders", new Class<?>[] {Entity.class, ServerPlayer.class}, false, body, wearer)));
	}

	/** Whether {@code body} is a foe of {@code wearer}'s: a monster or whoever has set on them, or a player not on their side. */
	static boolean foe(ServerPlayer wearer, Entity body) {
		return !friend(wearer, body) && (body instanceof Enemy || body instanceof Player
			|| body instanceof Mob mob && mob.getTarget() != null && friend(wearer, mob.getTarget()));
	}

	private static List<LivingEntity> friends(ServerLevel level, ServerPlayer wearer, Vec3 at, double radius) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.isAlive() && !e.isSpectator() && e.position().distanceToSqr(at) <= radius * radius && friend(wearer, e));
	}

	// ---- the powers ---------------------------------------------------------------------------------------------------

	/** Every {@link #PASSIVE_EVERY} ticks a hurt wearer heals a little, while there's charge. */
	static void passive(ServerPlayer player, int tick) {
		if (tick % PASSIVE_EVERY != 0 || player.getHealth() >= player.getMaxHealth() || Downed.isDowned(player)) {
			return;
		}
		ItemStack ring = WatchRings.worn(player, WatchRing.HOPE);
		if (ring.isEmpty() || WatchRings.charge(ring) < PASSIVE_COST) {
			return;
		}
		player.heal(PASSIVE_HEAL * WatchRings.strength(player));
		if (!player.isCreative()) {
			WatchRings.addCharge(ring, -PASSIVE_COST);
		}
		motes(player.level(), player, 2);
	}

	private static boolean mend(ServerLevel level, ServerPlayer player, float strength) {
		List<LivingEntity> hurt = friends(level, player, player.position(), MEND_RADIUS);
		hurt.removeIf(e -> e.getHealth() >= e.getMaxHealth());
		if (hurt.isEmpty()) {
			return false;
		}
		for (LivingEntity body : hurt) {
			body.heal(MEND_HEAL * strength);
			motes(level, body, 10);
		}
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), (float) MEND_RADIUS, WatchRing.HOPE.color);
		sound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.2F);
		sound(level, player, SoundEvents.PLAYER_SPLASH, 0.4F, 1.5F);
		return true;
	}

	private static boolean sanctuary(ServerLevel level, ServerPlayer player, float strength) {
		int ticks = Math.round(SANCTUARY_TICKS * strength);
		Vec3 at = player.position();
		WORKINGS.add(new Working(player.getUUID(), level, at, level.getGameTime() + ticks, strength >= 1.0F));
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), (float) SANCTUARY_RADIUS, WatchRing.HOPE.color, ticks);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) SANCTUARY_RADIUS, WatchRing.HOPE.color);
		sound(level, player, SoundEvents.CONDUIT_ACTIVATE, 1.0F, 1.2F);
		return true;
	}

	private static boolean ward(ServerLevel level, ServerPlayer player, float strength) {
		int ticks = Math.round(WARD_TICKS * strength);
		WORKINGS.add(new Working(player.getUUID(), level, null, level.getGameTime() + ticks, false));
		MagicFx.sigil(level, player.getEyePosition().add(player.getLookAngle().scale(1.5)), player.getLookAngle(), 1.4F, WatchRing.HOPE.color, ticks);
		sound(level, player, SoundEvents.BEACON_ACTIVATE, 0.7F, 1.8F);
		return true;
	}

	private static boolean cleanse(ServerLevel level, ServerPlayer player, float strength) {
		double radius = CLEANSE_RADIUS * strength;
		boolean any = false;
		for (LivingEntity body : friends(level, player, player.position(), radius)) {
			boolean washed = body.isOnFire();
			body.clearFire();
			for (Holder<MobEffect> effect : WASHED) {
				washed |= body.removeEffect(effect);
			}
			if (washed) {
				any = true;
				motes(level, body, 10);
			}
		}
		if (any) {
			MagicFx.pool(level, player.position().add(0.0, 0.05, 0.0), (float) radius, WatchRing.HOPE.color, 20);
			sound(level, player, SoundEvents.PLAYER_SPLASH, 0.8F, 1.1F);
			sound(level, player, SoundEvents.FIRE_EXTINGUISH, 0.4F, 1.4F);
		}
		return any;
	}

	// ---- what stays ---------------------------------------------------------------------------------------------------

	/** Every tick: the sanctuaries and wards still up. Nothing to do while there are none. */
	static void tick(MinecraftServer server) {
		if (!WORKINGS.isEmpty()) {
			WORKINGS.removeIf(working -> !hold(working, server.getPlayerList().getPlayer(working.by)));
		}
	}

	static void clear() {
		WORKINGS.clear();
	}

	/** One tick of every working {@code by} has up (the game tests' players aren't on the server's list). */
	static void tick(ServerPlayer by) {
		WORKINGS.removeIf(working -> working.by.equals(by.getUUID()) && !hold(working, by));
	}

	/** One tick of {@code working}; false when it's over, or whoever made it is gone. */
	private static boolean hold(Working working, @Nullable ServerPlayer by) {
		long left = working.until - working.level.getGameTime();
		if (left <= 0 || by == null || !by.isAlive() || by.level() != working.level) {
			return false;
		}
		if (working.at == null) {
			turnShots(working.level, by);
			return true;
		}
		if (left % PUSH_EVERY == 0) {
			keepOut(working.level, by, working.at);
		}
		if (left % BLESS_EVERY == 0) {
			for (LivingEntity body : friends(working.level, by, working.at, SANCTUARY_RADIUS)) {
				body.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, BLESS_EVERY * 2, working.whole ? 1 : 0, true, false, true), by);
			}
		}
		return true;
	}

	private static void keepOut(ServerLevel level, ServerPlayer by, Vec3 at) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(SANCTUARY_RADIUS), e -> e.isAlive() && foe(by, e) && !boss(e))) {
			Vec3 out = mob.position().subtract(at).multiply(1.0, 0.0, 1.0);
			if (out.lengthSqr() > SANCTUARY_RADIUS * SANCTUARY_RADIUS) {
				continue;
			}
			// (one stood right in the middle goes the way its maker looks)
			out = out.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0.0F, by.getYRot()) : out.normalize();
			mob.setDeltaMovement(out.x * PUSH, mob.onGround() ? 0.1 : mob.getDeltaMovement().y, out.z * PUSH);
			mob.needsSync = true;
		}
	}

	private static boolean boss(LivingEntity body) {
		return body.getType().builtInRegistryHolder().is(BodyPlan.BOSSES) || Mortality.boss(body);
	}

	private static void turnShots(ServerLevel level, ServerPlayer by) {
		Vec3 centre = by.getBoundingBox().getCenter();
		// (a pearl or a fishing line isn't a shot, and a pearl turned would carry the wearer off)
		for (Projectile shot : level.getEntitiesOfClass(Projectile.class, new AABB(centre, centre).inflate(WARD_RADIUS),
			p -> p.isAlive() && !(p instanceof ThrownEnderpearl) && !(p instanceof FishingHook))) {
			Vec3 way = shot.getDeltaMovement();
			Entity owner = shot.getOwner();
			if (owner == null || way.lengthSqr() < 0.01 || way.dot(centre.subtract(shot.position())) <= 0.0 || !foe(by, owner)) {
				continue;
			}
			shot.deflect((p, turner, random, blow) -> {
				p.setDeltaMovement(way.scale(-TURNED));
				p.needsSync = true;
			}, by, EntityReference.of((Entity) by), false, 1.0);
			MagicFx.blast(level, shot.position(), 0.5F, WatchRing.HOPE.color);
			level.playSound(null, shot.getX(), shot.getY(), shot.getZ(), SoundEvents.BREEZE_DEFLECT, SoundSource.PLAYERS, 0.8F, 1.3F);
		}
	}

	private static void motes(ServerLevel level, LivingEntity body, int count) {
		level.sendParticles(MagicFx.mote(WatchRing.HOPE.color, 0.8F), body.getX(), body.getY(0.6), body.getZ(), count, 0.3, 0.45, 0.3, 0.02);
	}

	private static void sound(ServerLevel level, ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}
}
