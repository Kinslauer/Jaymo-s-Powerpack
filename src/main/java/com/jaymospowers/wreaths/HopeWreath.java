package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Holder;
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
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Azure Hope, the water wreath: it mends, washes and wards. Worn, it slowly closes its wearer's hurts ({@link #passive}). Its four powers
 * are on the skill bar ({@code combat/Takedowns}), whatever is in hand:
 * <ul>
 * <li><b>Mend</b>: heals everyone on your side near you.</li>
 * <li><b>Sanctuary</b>: a circle that stays where it was laid. Monsters are pushed out of it (not bosses), and friends in it are hurt less.</li>
 * <li><b>Ward</b>: for a moment, foes' shots coming at you go back the way they came. A friend's never do.</li>
 * <li><b>Cleanse</b>: puts out friends who burn, and washes off poison, wither, weakness, slowness and blindness.</li>
 * </ul>
 * One that would do nothing costs nothing. Beside a power of the wearer's own, each does {@link SigilWreaths#WITH_POWER} as much: a weaker
 * Mend, a shorter Sanctuary and Ward, a smaller Cleanse.
 */
final class HopeWreath implements WreathKit {
	static final String MEND = "wreath_hope_mend", SANCTUARY = "wreath_hope_sanctuary", WARD = "wreath_hope_ward", CLEANSE = "wreath_hope_cleanse";
	static final List<String> MOVES = List.of(MEND, SANCTUARY, WARD, CLEANSE);

	// ---- tuning (each wait is the bar's: data/jaymoskingdoms/spell/move_wreath_hope_*.json) ----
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

	@Override
	public List<String> moves() {
		return MOVES;
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case MEND -> MEND_COST;
			case SANCTUARY -> SANCTUARY_COST;
			case WARD -> WARD_COST;
			default -> CLEANSE_COST;
		};
	}

	@Override
	public String idle(String move) {
		return "message.jaymospowers.sigil_wreath.no_need";
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case MEND -> mend(cast.level(), cast.player(), cast.strength());
			case SANCTUARY -> sanctuary(cast.level(), cast.player(), cast.strength());
			case WARD -> ward(cast.level(), cast.player(), cast.strength());
			case CLEANSE -> cleanse(cast.level(), cast.player(), cast.strength());
			default -> false;
		};
	}

	// ---- the powers ---------------------------------------------------------------------------------------------------

	/** Every {@link #PASSIVE_EVERY} ticks a hurt wearer heals a little, while there's charge. */
	@Override
	public void passive(ServerPlayer player, ItemStack wreath, int tick) {
		if (tick % PASSIVE_EVERY != 0 || player.getHealth() >= player.getMaxHealth() || SigilWreaths.charge(wreath) < PASSIVE_COST) {
			return;
		}
		player.heal(PASSIVE_HEAL * SigilWreaths.strength(player));
		if (!player.isCreative()) {
			SigilWreaths.addCharge(wreath, -PASSIVE_COST);
		}
		motes(player.level(), player, 2);
	}

	private static boolean mend(ServerLevel level, ServerPlayer player, float strength) {
		List<LivingEntity> hurt = WreathWork.friends(level, player, player.position(), MEND_RADIUS);
		return mends(level, hurt, player.position(), strength);
	}

	/** Heals those of {@code near} who are hurt, from {@code at}; false if none are. */
	static boolean mends(ServerLevel level, List<LivingEntity> near, Vec3 at, float strength) {
		boolean any = false;
		for (LivingEntity body : near) {
			if (WreathWork.heal(body, MEND_HEAL * strength)) {
				any = true;
				motes(level, body, 10);
			}
		}
		if (any) {
			MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) MEND_RADIUS, SigilWreath.HOPE.color);
			WreathWork.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.2F);
			WreathWork.sound(level, at, SoundEvents.PLAYER_SPLASH, 0.4F, 1.5F);
		}
		return any;
	}

	/** Puts {@code body} out and washes off what's bad on it; whether there was anything. */
	static boolean wash(LivingEntity body) {
		boolean washed = body.isOnFire();
		body.clearFire();
		for (Holder<MobEffect> effect : WASHED) {
			washed |= body.removeEffect(effect);
		}
		return washed;
	}

	private static boolean sanctuary(ServerLevel level, ServerPlayer player, float strength) {
		int ticks = Math.round(SANCTUARY_TICKS * strength);
		Vec3 at = player.position();
		WORKINGS.add(new Working(player.getUUID(), level, at, level.getGameTime() + ticks, strength >= 1.0F));
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), (float) SANCTUARY_RADIUS, SigilWreath.HOPE.color, ticks);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) SANCTUARY_RADIUS, SigilWreath.HOPE.color);
		sound(level, player, SoundEvents.CONDUIT_ACTIVATE, 1.0F, 1.2F);
		return true;
	}

	private static boolean ward(ServerLevel level, ServerPlayer player, float strength) {
		int ticks = Math.round(WARD_TICKS * strength);
		WORKINGS.add(new Working(player.getUUID(), level, null, level.getGameTime() + ticks, false));
		MagicFx.sigil(level, player.getEyePosition().add(player.getLookAngle().scale(1.5)), player.getLookAngle(), 1.4F, SigilWreath.HOPE.color, ticks);
		sound(level, player, SoundEvents.BEACON_ACTIVATE, 0.7F, 1.8F);
		return true;
	}

	private static boolean cleanse(ServerLevel level, ServerPlayer player, float strength) {
		double radius = CLEANSE_RADIUS * strength;
		boolean any = false;
		for (LivingEntity body : WreathWork.friends(level, player, player.position(), radius)) {
			if (wash(body)) {
				any = true;
				motes(level, body, 10);
			}
		}
		if (any) {
			MagicFx.pool(level, player.position().add(0.0, 0.05, 0.0), (float) radius, SigilWreath.HOPE.color, 20);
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
			for (LivingEntity body : WreathWork.friends(working.level, by, working.at, SANCTUARY_RADIUS)) {
				body.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, BLESS_EVERY * 2, working.whole ? 1 : 0, true, false, true), by);
			}
		}
		return true;
	}

	private static void keepOut(ServerLevel level, ServerPlayer by, Vec3 at) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(SANCTUARY_RADIUS), e -> e.isAlive() && WreathWork.foe(by, e) && !WreathWork.boss(e))) {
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

	private static void turnShots(ServerLevel level, ServerPlayer by) {
		Vec3 centre = by.getBoundingBox().getCenter();
		// (a pearl or a fishing line isn't a shot, and a pearl turned would carry the wearer off)
		for (Projectile shot : level.getEntitiesOfClass(Projectile.class, new AABB(centre, centre).inflate(WARD_RADIUS),
			p -> p.isAlive() && !(p instanceof ThrownEnderpearl) && !(p instanceof FishingHook))) {
			Vec3 way = shot.getDeltaMovement();
			Entity owner = shot.getOwner();
			if (owner == null || way.lengthSqr() < 0.01 || way.dot(centre.subtract(shot.position())) <= 0.0 || !WreathWork.foe(by, owner)) {
				continue;
			}
			shot.deflect((p, turner, random, blow) -> {
				p.setDeltaMovement(way.scale(-TURNED));
				p.needsSync = true;
			}, by, EntityReference.of((Entity) by), false, 1.0);
			MagicFx.blast(level, shot.position(), 0.5F, SigilWreath.HOPE.color);
			level.playSound(null, shot.getX(), shot.getY(), shot.getZ(), SoundEvents.BREEZE_DEFLECT, SoundSource.PLAYERS, 0.8F, 1.3F);
		}
	}

	private static void motes(ServerLevel level, LivingEntity body, int count) {
		WreathWork.motes(level, body, MagicFx.mote(SigilWreath.HOPE.color, 0.8F), count);
	}

	private static void sound(ServerLevel level, ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}
}
