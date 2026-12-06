package com.jaymospowers.combat;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.mortal.AirCombo;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.chrono.ChronoPower;
import com.jaymospowers.power.cryo.CryoPower;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.resonance.ResonancePower;
import com.jaymospowers.power.smoke.SmokePower;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.zfighter.ZFighterPower;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The twin strike and power-pair finishers:
 * <ul>
 * <li><b>Launch team-up:</b> a foe thrown up by one player's launcher ({@link AirCombo#onLaunch}) and struck by an
 * ally's blow within {@link #WINDOW} ticks lands {@link #TEAM} times harder, and both fill their Flourish meter by
 * {@link #METER}.</li>
 * <li><b>Power pair finishers:</b> any two allied power users hitting the same foe within {@link #HIT_WINDOW} ticks
 * (melee, launcher, or power moves) trigger a joint finisher from {@link #PAIRS}, or the shared {@link #fallback}
 * finisher if that pair has no custom entry, on a per-foe {@link #PAIR_COOLDOWN} tick cooldown.</li>
 * </ul>
 * Allies: a team, a Kingdoms party, or the same side ({@code TeamTime}).
 */
public final class TwinStrike {
	// ===== the knobs ================================================================================================
	public static final int WINDOW = 30, HIT_WINDOW = 60, PAIR_COOLDOWN = 120, METER = 40;
	public static final float TEAM = 1.5F, FALLBACK = 1.75F, PAIR = 2.0F, BONUS_DAMAGE = 4.0F;
	public static final double SPIT_UP = 5.0, SHOCK_RADIUS = 5.0;
	public static final int FREEZE_TICKS = 200, SLOW_TICKS = 80;
	// ================================================================================================================

	/** A joint finisher executed on {@code foe} when {@code first} and {@code second} combine their powers. */
	@FunctionalInterface
	public interface Finisher {
		void run(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second);
	}

	/** Order-independent key for a pair of power ids. */
	private record PairKey(Identifier first, Identifier second) {
		static PairKey of(Identifier a, Identifier b) {
			return a.compareTo(b) <= 0 ? new PairKey(a, b) : new PairKey(b, a);
		}
	}

	private record Entry(String messageKey, Finisher finisher) {
	}

	private record Mark(UUID by, long at) {
	}

	private record Pending(LivingEntity foe, UUID first, UUID second, Finisher finisher, boolean bonusDamage) {
	}

	private static final Map<PairKey, Entry> PAIRS = new HashMap<>();
	private static final Entry FALLBACK_ENTRY = new Entry("message.jaymospowers.twin_strike.fallback", TwinStrike::fallback);

	private static final Map<LivingEntity, Mark> LAUNCHES = new WeakHashMap<>();
	private static final Map<LivingEntity, Mark> HITS = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> LAST_PAIR = new WeakHashMap<>();
	/** Finishers queued to run on the next server tick. */
	private static final List<Pending> PENDING = new ArrayList<>();

	private TwinStrike() {
	}

	/** Registers a custom joint finisher for the unordered pair of powers {@code a} and {@code b}. */
	public static void register(Identifier a, Identifier b, String messageKey, Finisher finisher) {
		PAIRS.put(PairKey.of(a, b), new Entry(messageKey, finisher));
	}

	public static void init() {
		registerDefaults();
		AirCombo.onLaunch = (player, target) -> LAUNCHES.put(target, new Mark(player.getUUID(), player.level().getGameTime()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register(TwinStrike::afterDamage);
		ServerTickEvents.END_SERVER_TICK.register(TwinStrike::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAUNCHES.clear();
			HITS.clear();
			LAST_PAIR.clear();
			PENDING.clear();
		});
	}

	private static void registerDefaults() {
		PAIRS.clear();
		register(DarktidePower.ID, ArsenalPower.ID, "message.jaymospowers.twin_strike.pair", TwinStrike::spit);
		register(CryoPower.ID, SmokePower.ID, "message.jaymospowers.twin_strike.cryo_smoke", TwinStrike::freezingFog);
		register(GravityPower.ID, WindPower.ID, "message.jaymospowers.twin_strike.gravity_wind", TwinStrike::squallSlam);
		register(ChronoPower.ID, ZFighterPower.ID, "message.jaymospowers.twin_strike.chrono_zfighter", TwinStrike::frozenRush);
		register(WebPower.ID, CryoPower.ID, "message.jaymospowers.twin_strike.web_cryo", TwinStrike::rimeSnare);
		register(ResonancePower.ID, GravityPower.ID, "message.jaymospowers.twin_strike.resonance_gravity", TwinStrike::crushingChord);
		register(ZFighterPower.ID, WindPower.ID, "message.jaymospowers.twin_strike.zfighter_wind", TwinStrike::galeUppercut);
		register(DarktidePower.ID, SmokePower.ID, "message.jaymospowers.twin_strike.darktide_smoke", TwinStrike::blackSquall);
	}

	/** (the damage hook, {@code GuardRiposteMixin}) An ally's blow on a launched or power-tagged foe lands harder. */
	public static float modify(LivingEntity target, DamageSource source, float damage) {
		if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer by) || !(target.level() instanceof ServerLevel level)) {
			return damage;
		}
		long now = level.getGameTime();
		Mark launch = LAUNCHES.get(target);
		if (launch != null && !launch.by().equals(by.getUUID()) && now - launch.at() <= WINDOW) {
			ServerPlayer launcher = level.getServer().getPlayerList().getPlayer(launch.by());
			if (launcher != null && allied(launcher, by)) {
				LAUNCHES.remove(target);
				HITS.remove(target);
				if (Powers.of(launcher) != null && Powers.of(by) != null && pairReady(target, now)) {
					boolean custom = triggerPair(level, target, launcher, by, now, false);
					return damage * (custom ? PAIR : FALLBACK);
				}
				rewardLaunchOnly(level, target, launcher, by);
				return damage * TEAM;
			}
		}
		if (Powers.of(by) != null && pairReady(target, now)) {
			Mark hit = HITS.get(target);
			if (hit != null && !hit.by().equals(by.getUUID()) && now - hit.at() <= HIT_WINDOW) {
				ServerPlayer first = level.getServer().getPlayerList().getPlayer(hit.by());
				if (first != null && Powers.of(first) != null && allied(first, by)) {
					HITS.remove(target);
					boolean custom = triggerPair(level, target, first, by, now, false);
					return damage * (custom ? PAIR : FALLBACK);
				}
			}
		}
		return damage;
	}

	/** Tracks power-user hits and triggers pair finishers when the second hit is an ability or projectile. */
	private static void afterDamage(LivingEntity target, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer by) || target == by || !(target.level() instanceof ServerLevel level)) {
			return;
		}
		if (Powers.of(by) == null) {
			return;
		}
		long now = level.getGameTime();
		if (pairReady(target, now)) {
			Mark hit = HITS.get(target);
			if (hit != null && !hit.by().equals(by.getUUID()) && now - hit.at() <= HIT_WINDOW) {
				ServerPlayer first = level.getServer().getPlayerList().getPlayer(hit.by());
				if (first != null && Powers.of(first) != null && allied(first, by)) {
					HITS.remove(target);
					triggerPair(level, target, first, by, now, true);
					return;
				}
			}
		}
		HITS.put(target, new Mark(by.getUUID(), now));
	}

	private static boolean pairReady(LivingEntity target, long now) {
		Long last = LAST_PAIR.get(target);
		return last == null || now - last >= PAIR_COOLDOWN;
	}

	private static void rewardLaunchOnly(ServerLevel level, LivingEntity target, ServerPlayer launcher, ServerPlayer by) {
		Flourish.add(launcher, METER);
		Flourish.add(by, METER);
		Vec3 at = target.getBoundingBox().getCenter();
		ClashFx.sparks(level, at, null, ClashFx.PARRY_SPARKS, 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2F, 0.8F);
		for (ServerPlayer p : new ServerPlayer[] {launcher, by}) {
			p.sendOverlayMessage(Component.translatable("message.jaymospowers.twin_strike").withStyle(ChatFormatting.GOLD));
		}
	}

	/** Triggers the pair finisher for {@code first} and {@code second}; returns true if it was a custom pair entry. */
	private static boolean triggerPair(ServerLevel level, LivingEntity target, ServerPlayer first, ServerPlayer second, long now, boolean bonusDamage) {
		Power powerA = Powers.of(first);
		Power powerB = Powers.of(second);
		if (powerA == null || powerB == null) {
			return false;
		}
		LAST_PAIR.put(target, now);
		Flourish.add(first, METER);
		Flourish.add(second, METER);
		Entry custom = PAIRS.get(PairKey.of(powerA.id(), powerB.id()));
		Entry entry = custom != null ? custom : FALLBACK_ENTRY;
		Vec3 at = target.getBoundingBox().getCenter();
		ClashFx.sparks(level, at, null, ClashFx.PARRY_SPARKS, 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2F, 0.8F);
		for (ServerPlayer p : new ServerPlayer[] {first, second}) {
			p.sendOverlayMessage(Component.translatable(entry.messageKey()).withStyle(ChatFormatting.GOLD));
		}
		PENDING.add(new Pending(target, first.getUUID(), second.getUUID(), entry.finisher(), bonusDamage));
		return custom != null;
	}

	private static void tick(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		List<Pending> batch = new ArrayList<>(PENDING);
		PENDING.clear();
		for (Pending item : batch) {
			LivingEntity foe = item.foe();
			if (!foe.isAlive() || !(foe.level() instanceof ServerLevel level)) {
				continue;
			}
			ServerPlayer first = server.getPlayerList().getPlayer(item.first());
			ServerPlayer second = server.getPlayerList().getPlayer(item.second());
			if (first == null || second == null) {
				continue;
			}
			if (item.bonusDamage()) {
				foe.hurtServer(level, second.damageSources().indirectMagic(second, first), BONUS_DAMAGE);
				if (!foe.isAlive()) {
					continue;
				}
			}
			item.finisher().run(level, foe, first, second);
		}
	}

	/** Two players on the same side. */
	static boolean allied(ServerPlayer a, ServerPlayer b) {
		return a.isAlliedTo(b) || com.jaymospowers.core.TeamTime.allied(a, b);
	}

	// ---- Pair finishers --------------------------------------------------------------------------------------------

	/** Shared fallback finisher for any power pair without a custom entry: twin-coloured shockwave and stagger pop. */
	private static void fallback(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Power a = Powers.of(first);
		Power b = Powers.of(second);
		int colorA = a != null ? a.color() : 0xFFD060;
		int colorB = b != null ? b.color() : 0xD8DCE4;
		Vec3 at = foe.getBoundingBox().getCenter();
		MagicFx.ring(level, at, null, 1.4F, colorA, 10);
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 1.8F, colorB, 12);
		MagicFx.burst(level, at.x, at.y, at.z, colorA, 1.2F, 18, 0.4, 0.4, 0.4);
		MagicFx.burst(level, at.x, at.y, at.z, colorB, 1.2F, 18, 0.4, 0.4, 0.4);
		foe.setDeltaMovement(foe.getDeltaMovement().x * 0.4, 0.45, foe.getDeltaMovement().z * 0.4);
		foe.syncVelocity = true;
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.65F, 1.5F);
	}

	/** Darktide + Arsenal: the foe drops into a rift in a splash of ink and is spat back out above. */
	private static void spit(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 from = foe.position();
		level.sendParticles(MagicFx.VOID, from.x, from.y + 0.2, from.z, 40, 0.5, 0.1, 0.5, 0.05);
		level.sendParticles(ParticleTypes.SQUID_INK, from.x, from.y + 0.3, from.z, 24, 0.5, 0.2, 0.5, 0.05);
		Vec3 to = from;
		for (double up = SPIT_UP; up >= 1.0; up -= 1.0) {
			Vec3 spot = from.add(0.0, up, 0.0);
			if (level.noCollision(foe, foe.getBoundingBox().move(spot.subtract(from)))) {
				to = spot;
				break;
			}
		}
		foe.teleportTo(to.x, to.y, to.z);
		foe.setDeltaMovement(0.0, 0.3, 0.0);
		foe.syncVelocity = true;
		foe.resetFallDistance();
		level.sendParticles(MagicFx.VOID, to.x, to.y + foe.getBbHeight() * 0.5, to.z, 40, 0.5, 0.5, 0.5, 0.08);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 0.6F);
	}

	/** Cryo + Smoke: chilled fog engulfs and freezes the foe. */
	private static void freezingFog(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), FREEZE_TICKS));
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 2, false, true));
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 26, 0.8, 0.5, 0.8, 0.04);
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 32, 0.7, 0.6, 0.7, 0.06);
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 2.0F, CryoPower.INSTANCE.color(), 14);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/** Gravity + Wind: a wind vortex whips the foe down into a heavy gravity slam. */
	private static void squallSlam(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.setDeltaMovement(0.0, -1.2, 0.0);
		foe.syncVelocity = true;
		level.sendParticles(ParticleTypes.GUST, at.x, at.y, at.z, 3, 0.3, 0.3, 0.3, 0.0);
		MagicFx.ring(level, foe.position().add(0.0, 0.2, 0.0), new Vec3(0.0, 1.0, 0.0), 2.4F, GravityPower.INSTANCE.color(), 12);
		MagicFx.burst(level, at.x, at.y, at.z, WindPower.INSTANCE.color(), 1.3F, 24, 0.6, 0.3, 0.6);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 1.0F, 0.9F);
	}

	/** Chrono + Z Fighter: time stutters around the foe before a golden ki blast knocks it back. */
	private static void frozenRush(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS / 2, 3, false, true));
		Vec3 away = foe.position().subtract(second.position());
		Vec3 push = away.horizontalDistanceSqr() > 1.0E-4 ? away.normalize() : second.getLookAngle();
		foe.setDeltaMovement(push.x * 0.9, 0.35, push.z * 0.9);
		foe.syncVelocity = true;
		MagicFx.ring(level, at, push, 1.6F, ChronoPower.INSTANCE.color(), 12);
		MagicFx.burst(level, at.x, at.y, at.z, ZFighterPower.INSTANCE.color(), 1.4F, 28, 0.5, 0.5, 0.5);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.1F, 1.4F);
	}

	/** Web + Cryo: frozen silk locks the foe in place. */
	private static void rimeSnare(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), FREEZE_TICKS));
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 4, false, true));
		foe.setDeltaMovement(Vec3.ZERO);
		foe.syncVelocity = true;
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 1.5F, WebPower.INSTANCE.color(), 14);
		MagicFx.ring(level, at.add(0.0, 0.3, 0.0), new Vec3(0.0, 1.0, 0.0), 1.2F, CryoPower.INSTANCE.color(), 14);
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 24, 0.4, 0.5, 0.4, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.3F);
	}

	/** Resonance + Gravity: a crushing sonic pulse pulls nearby foes inward. */
	private static void crushingChord(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 2.5F, ResonancePower.INSTANCE.color(), 14);
		MagicFx.burst(level, at.x, at.y, at.z, GravityPower.INSTANCE.color(), 1.3F, 24, 0.5, 0.4, 0.5);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(SHOCK_RADIUS),
			e -> e != foe && e != first && e != second && e.isAlive() && !(e instanceof ServerPlayer p && (allied(first, p) || allied(second, p))))) {
			Vec3 pull = at.subtract(near.getBoundingBox().getCenter());
			if (pull.lengthSqr() > 0.01) {
				near.setDeltaMovement(near.getDeltaMovement().add(pull.normalize().scale(0.55)));
				near.syncVelocity = true;
			}
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.7F, 1.2F);
	}

	/** Z Fighter + Wind: a spiralling ki-and-wind updraft launches the foe high for an air chase. */
	private static void galeUppercut(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.setDeltaMovement(foe.getDeltaMovement().x * 0.2, 1.05, foe.getDeltaMovement().z * 0.2);
		foe.syncVelocity = true;
		level.sendParticles(ParticleTypes.GUST, at.x, at.y, at.z, 2, 0.2, 0.2, 0.2, 0.0);
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 1.6F, WindPower.INSTANCE.color(), 12);
		MagicFx.burst(level, at.x, at.y, at.z, ZFighterPower.INSTANCE.color(), 1.3F, 24, 0.3, 0.7, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** Darktide + Smoke: blinding ink and thick smoke overwhelm the foe. */
	private static void blackSquall(ServerLevel level, LivingEntity foe, ServerPlayer first, ServerPlayer second) {
		Vec3 at = foe.getBoundingBox().getCenter();
		foe.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, SLOW_TICKS, 0, false, true));
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, 1, false, true));
		level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 28, 0.6, 0.4, 0.6, 0.06);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 28, 0.7, 0.5, 0.7, 0.05);
		MagicFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 2.0F, DarktidePower.INSTANCE.color(), 14);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.9F, 0.5F);
	}
}
