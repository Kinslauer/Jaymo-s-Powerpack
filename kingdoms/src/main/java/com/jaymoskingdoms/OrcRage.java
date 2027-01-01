package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.blasts.BlastWave;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (Black Panther pick A6): "this should be a form orc npcs can do." An orc grunt's or warchief's rage: a meter
 * ({@link #MAX}) it fills with every blow it takes ({@link #PER_HURT} a point of damage) and gives ({@link #PER_BLOW}),
 * and a little for every moment it fights ({@link #PER_FIGHT}). Out of a fight it cools ({@link #COOL}). Past
 * {@link #FORM_AT} it takes the rage brute form: bigger ({@link #FORM_SCALE}), harder hitting, armoured, and never
 * thrown back; filled to the brim ({@link #MAX}) it grows bigger still ({@link #FURY_SCALE}, Strength), until the meter
 * falls back under {@link #FURY_UNTIL}. The form burns the meter down ({@link #BURN}) and ends under {@link #FORM_UNTIL}.
 * In the form it has three moves of its own, each on its own cooldown:
 * <ul>
 * <li>the leap ({@link #LEAP_FROM} to {@link #LEAP_TO} blocks away): up and over, coming down on its foe like a falling
 * stone, everyone near thrown off their feet and the ground cratered (soft ground, outside claimed land, with
 * mobGriefing on);</li>
 * <li>the thunderclap (a foe within {@link #CLAP_NEAR}): its hands clapped together, a shockwave that hurts, throws and
 * stuns everyone near ({@link BlastWave});</li>
 * <li>the boulder ({@link #BOULDER_FROM} to {@link #BOULDER_TO} blocks away): the ground in front of it torn up and held
 * over its head, then thrown (Jaymo's Powers' torn-out ground, so only with Powers, and only where it may crater).</li>
 * </ul>
 * NPCs only: a player never takes the form. Not the warchief's ground slam ({@link Orcs}), which he keeps.
 */
public final class OrcRage {
	/** The meter: its top, where the form starts and ends, and where the stronger form starts and ends. */
	public static final float MAX = 100.0F, FORM_AT = 45.0F, FORM_UNTIL = 15.0F, FURY_UNTIL = 70.0F;
	/** What fills it: per point of damage taken, per blow landed, and every half second in a fight. */
	static final float PER_HURT = 3.0F, PER_BLOW = 4.0F, PER_FIGHT = 0.6F;
	/** What empties it every half second: out of a fight, and the form's own burn. */
	static final float COOL = 3.0F, BURN = 1.2F;
	/** How much bigger the form is, and the stronger one (share of its size added). */
	static final double FORM_SCALE = 0.25, FURY_SCALE = 0.5;
	/** The form's blows (share added), armour, and pace (share added); the stronger form's the same again. */
	static final double FORM_DAMAGE = 0.3, FORM_ARMOR = 4.0, FORM_SPEED = 0.1;
	/** The leap: how far its foe must be, how long it may be in the air (ticks), its arc, the landing's reach and hurt, and its cooldown. */
	static final double LEAP_FROM = 7.0, LEAP_TO = 18.0, LEAP_ARC = 0.9, LAND_RADIUS = 4.0;
	static final float LAND_DAMAGE = 7.0F;
	static final int LEAP_LONGEST = 60, LEAP_COOLDOWN = 20 * 9;
	/** What a body keeps of its pace along the ground each tick in the air (vanilla's). */
	static final double AIR_DRAG = 0.91;
	/** The crater the leap leaves: how many blocks at most, and the hardest it breaks (dirt, sand, gravel and the like). */
	static final int CRATER_BLOCKS = 7;
	static final float CRATER_HARDEST = 0.8F;
	/** The thunderclap: a foe this near sets it off, its reach, hurt and stun (ticks), and its cooldown. */
	static final double CLAP_NEAR = 4.0, CLAP_RADIUS = 6.0;
	static final float CLAP_DAMAGE = 5.0F;
	static final int CLAP_STUN = 40, CLAP_COOLDOWN = 20 * 10;
	/** The boulder: how far its foe must be, the most blocks torn up, the hardest, how long it is held up (ticks), its speed and cooldown. */
	static final double BOULDER_FROM = 6.0, BOULDER_TO = 24.0, BOULDER_SPEED = 1.4;
	static final int BOULDER_BLOCKS = 6, BOULDER_HOLD = 15, BOULDER_COOLDOWN = 20 * 12;
	static final float BOULDER_HARDEST = 1.6F;
	/** The form's red, for its breath of heat (Fx motes, more the fuller the meter). */
	static final int RAGE_COLOR = 0xC0281A, FURY_COLOR = 0xFF5A1A;
	/** An orc not seen this long (ticks) is forgotten. */
	static final int FORGET_TICKS = 20 * 60;

	private static final Identifier SCALE_ID = JaymosKingdoms.id("orc_rage_scale"), DAMAGE_ID = JaymosKingdoms.id("orc_rage_damage"),
		ARMOR_ID = JaymosKingdoms.id("orc_rage_armor"), SPEED_ID = JaymosKingdoms.id("orc_rage_speed"), STEADY_ID = JaymosKingdoms.id("orc_rage_steady");

	/** Each orc's rage: its meter, its form (0 none, 1 the form, 2 the stronger), its moves' cooldowns and what it is in the middle of. */
	private static final class Rage {
		float meter;
		int form;
		long seen, leapReady, clapReady, boulderReady;
		/** In the air since (game time), 0 when not leaping. */
		long leapAt;
		/** The ground it holds over its head, until when, and at whom. */
		@Nullable Entity boulder;
		long throwAt;
		@Nullable LivingEntity aim;
	}

	private static final Map<UUID, Rage> RAGES = new HashMap<>();

	private OrcRage() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(entity.level() instanceof ServerLevel)) {
				return;
			}
			if (rager(entity)) {
				fill(entity, taken * PER_HURT);
			}
			if (source.getEntity() instanceof LivingEntity hitter && hitter != entity && rager(hitter)) {
				fill(hitter, PER_BLOW);
			}
		});
		// one that falls holding the ground up lets it drop
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Rage rage = RAGES.remove(entity.getUUID());
			if (rage != null && PowersCompat.chunkAbout(rage.boulder)) {
				PowersCompat.hurl(rage.boulder, entity, Vec3.ZERO);
			}
		});
	}

	/** A grunt or the warchief: the orcs who rage (rangers and shamans keep their distance). */
	static boolean rager(LivingEntity e) {
		return e instanceof Worker w && e instanceof PathfinderMob && Orcs.brawler(w.role());
	}

	/** How full {@code orc}'s rage is (0 to {@link #MAX}). */
	public static float meter(LivingEntity orc) {
		Rage rage = RAGES.get(orc.getUUID());
		return rage == null ? 0.0F : rage.meter;
	}

	/** Whether {@code orc} is in the rage form (1) or the stronger one (2); 0 if not. */
	public static int form(LivingEntity orc) {
		Rage rage = RAGES.get(orc.getUUID());
		return rage == null ? 0 : rage.form;
	}

	private static void fill(LivingEntity orc, float amount) {
		Rage rage = RAGES.computeIfAbsent(orc.getUUID(), id -> new Rage());
		rage.meter = Math.min(MAX, rage.meter + amount);
		rage.seen = orc.level().getGameTime();
	}

	/** Every tick, for an orc grunt or warchief (from {@link Orcs#tick}): the meter, the form, and its moves. */
	static void tick(ServerLevel level, PathfinderMob orc, int role, int camp) {
		if (level.getGameTime() % FORGET_TICKS == 0L) {
			forgetStale(level.getGameTime());
		}
		if (!Orcs.brawler(role) || !orc.isAlive()) {
			return;
		}
		Rage rage = RAGES.get(orc.getUUID());
		if (rage == null) {
			if (orc.tickCount % 10 == 0 && Rulers.target(orc) != null) {
				fill(orc, PER_FIGHT);
			}
			return;
		}
		long now = level.getGameTime();
		rage.seen = now;
		LivingEntity target = Rulers.target(orc);
		boolean fighting = target != null && target.isAlive();
		// in the air, or holding the ground up: every tick
		if (rage.leapAt > 0L) {
			leaping(level, orc, rage, camp, now);
		}
		if (rage.boulder != null) {
			holding(level, orc, rage, now);
		}
		if (orc.tickCount % 10 != 0) {
			return;
		}
		if (fighting) {
			rage.meter = Math.min(MAX, rage.meter + PER_FIGHT);
		} else {
			rage.meter = Math.max(0.0F, rage.meter - COOL);
		}
		if (rage.form > 0) {
			rage.meter = Math.max(0.0F, rage.meter - BURN);
		}
		int form = rage.form == 0 ? (rage.meter >= FORM_AT ? 1 : 0)
			: rage.meter < FORM_UNTIL ? 0 : rage.meter >= MAX ? 2 : rage.form == 2 && rage.meter >= FURY_UNTIL ? 2 : 1;
		if (form != rage.form) {
			change(level, orc, rage.form, form);
			rage.form = form;
		}
		if (rage.form == 0) {
			if (rage.meter <= 0.0F && rage.leapAt == 0L && rage.boulder == null) {
				RAGES.remove(orc.getUUID());
			}
			return;
		}
		// the heat coming off it, more the fuller it is
		int puffs = 1 + (int)(rage.meter / 25.0F);
		level.sendParticles(Fx.mote(rage.form == 2 ? FURY_COLOR : RAGE_COLOR, 0.6F + rage.form * 0.2F), orc.getX(), orc.getY() + orc.getBbHeight() * 0.7,
			orc.getZ(), puffs, orc.getBbWidth() * 0.4, orc.getBbHeight() * 0.3, orc.getBbWidth() * 0.4, 0.01);
		if (!fighting || Brutality.fighting(orc) || rage.leapAt > 0L || rage.boulder != null || orc.isPassenger()) {
			return;
		}
		double range = orc.distanceTo(target);
		if (range <= CLAP_NEAR && now >= rage.clapReady) {
			clap(level, orc, rage, camp, now);
		} else if (range >= LEAP_FROM && range <= LEAP_TO && orc.onGround() && now >= rage.leapReady && orc.hasLineOfSight(target)) {
			leap(level, orc, rage, target, now);
		} else if (range >= BOULDER_FROM && range <= BOULDER_TO && orc.onGround() && now >= rage.boulderReady && orc.hasLineOfSight(target)) {
			tearUp(level, orc, rage, target, now);
		}
	}

	// ---- the form ------------------------------------------------------------------------------------------------------------

	private static void change(ServerLevel level, PathfinderMob orc, int from, int to) {
		modifier(orc, Attributes.SCALE, SCALE_ID, to == 0 ? 0.0 : to == 2 ? FURY_SCALE : FORM_SCALE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(orc, Attributes.ATTACK_DAMAGE, DAMAGE_ID, FORM_DAMAGE * to, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		modifier(orc, Attributes.ARMOR, ARMOR_ID, FORM_ARMOR * to, AttributeModifier.Operation.ADD_VALUE);
		modifier(orc, Attributes.MOVEMENT_SPEED, SPEED_ID, FORM_SPEED * to, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		// never thrown back while it rages
		modifier(orc, Attributes.KNOCKBACK_RESISTANCE, STEADY_ID, to == 0 ? 0.0 : 1.0, AttributeModifier.Operation.ADD_VALUE);
		if (to > from) {
			level.playSound(null, orc.getX(), orc.getY(), orc.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.4F, to == 2 ? 0.6F : 0.8F);
			level.sendParticles(Fx.mote(to == 2 ? FURY_COLOR : RAGE_COLOR, 1.2F), orc.getX(), orc.getY() + 1.0, orc.getZ(), 24, 0.6, 0.8, 0.6, 0.05);
			Speech.say(level, orc, Dialects.trBrood(Dialects.ORC, "speech.jaymoskingdoms.orc." + (to == 2 ? "fury_" : "form_") + level.getRandom().nextInt(3)),
				Speech.RED, 20.0);
			if (to == 2) {
				orc.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20 * 20, 1));
			}
		} else if (to == 0) {
			level.playSound(null, orc.getX(), orc.getY(), orc.getZ(), SoundEvents.PIGLIN_BRUTE_HURT, SoundSource.HOSTILE, 1.0F, 0.6F);
		}
	}

	private static void modifier(LivingEntity e, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = e.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			instance.removeModifier(id);
		} else {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}

	/** Whom its moves hurt: its foe and the folk, villagers, golems and players near, never its own camp. */
	private static boolean foe(PathfinderMob orc, int camp, LivingEntity e) {
		if (e == orc || !e.isAlive() || e instanceof Worker w && w.factionId() == camp || e instanceof Folk f && orc instanceof Folk c && c.sameSide(f)
			|| e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		return e instanceof ServerPlayer || e instanceof Folk || e instanceof Villager || e instanceof IronGolem || e == Rulers.target(orc);
	}

	private static void hurtAround(ServerLevel level, PathfinderMob orc, int camp, Vec3 at, double radius, float damage) {
		DamageSource source = level.damageSources().mobAttack(orc);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, orc.getBoundingBox().move(at.subtract(orc.position())).inflate(radius, 2.0, radius),
			e -> foe(orc, camp, e) && e.position().distanceTo(at) <= radius)) {
			e.hurtServer(level, source, damage);
		}
	}

	// ---- the leap ------------------------------------------------------------------------------------------------------------

	private static void leap(ServerLevel level, PathfinderMob orc, Rage rage, LivingEntity target, long now) {
		Vec3 to = target.position().subtract(orc.position());
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		// up and over, landing where its foe stands (gravity 0.08 a tick, the arc's height from LEAP_ARC)
		double up = LEAP_ARC + flat * 0.02;
		double airTicks = 2.0 * up / 0.08;
		// (in the air a body keeps 0.91 of its pace along the ground each tick: what it covers is the start times this sum)
		double covered = (1.0 - Math.pow(AIR_DRAG, airTicks)) / (1.0 - AIR_DRAG);
		Vec3 along = flat < 1.0E-4 ? Vec3.ZERO : new Vec3(to.x / flat, 0.0, to.z / flat).scale(flat / covered);
		orc.setDeltaMovement(along.x, up, along.z);
		orc.syncVelocity = true;
		orc.getNavigation().stop();
		rage.leapAt = now;
		rage.leapReady = now + LEAP_COOLDOWN;
		Bodies.act(level, orc, "slam");
		level.playSound(null, orc.getX(), orc.getY(), orc.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.2F, 1.0F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(orc.blockPosition().below())), orc.getX(), orc.getY() + 0.1,
			orc.getZ(), 20, 0.6, 0.1, 0.6, 0.1);
	}

	private static void leaping(ServerLevel level, PathfinderMob orc, Rage rage, int camp, long now) {
		orc.resetFallDistance();
		if (now - rage.leapAt < 5 || !orc.onGround() && now - rage.leapAt < LEAP_LONGEST && !orc.isInWater()) {
			return;
		}
		rage.leapAt = 0L;
		Vec3 at = orc.position();
		hurtAround(level, orc, camp, at, LAND_RADIUS, LAND_DAMAGE);
		BlastWave.wave(level, at, LAND_RADIUS * 0.6, 1.0F, 1.0, false);
		crater(level, orc, orc.blockPosition().below());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(orc.blockPosition().below())), at.x, at.y + 0.1, at.z, 60,
			LAND_RADIUS * 0.4, 0.1, LAND_RADIUS * 0.4, 0.15);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2F, 0.5F);
	}

	/** Where it may break the ground: mobGriefing on, outside every realm's and homestead's land. */
	private static boolean mayBreak(ServerLevel level, BlockPos at) {
		return level.getGameRules().get(GameRules.MOB_GRIEFING) && Factions.at(level.getServer(), level, at) == null && Homesteads.ownerAt(level, at) == null;
	}

	/** A ragged hole of soft ground under where it came down (nothing dropped: it is packed down, not dug). */
	private static void crater(ServerLevel level, PathfinderMob orc, BlockPos center) {
		if (!mayBreak(level, center)) {
			return;
		}
		int broken = 0;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
			if (broken >= CRATER_BLOCKS) {
				break;
			}
			if (level.getRandom().nextFloat() < 0.25F && !pos.equals(center)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			float hardness = state.getDestroySpeed(level, pos);
			if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity() || hardness < 0.0F || hardness > CRATER_HARDEST
				|| !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
				continue;
			}
			level.destroyBlock(pos.immutable(), false, orc);
			broken++;
		}
	}

	// ---- the thunderclap -----------------------------------------------------------------------------------------------------

	private static void clap(ServerLevel level, PathfinderMob orc, Rage rage, int camp, long now) {
		rage.clapReady = now + CLAP_COOLDOWN;
		Bodies.act(level, orc, "slam");
		orc.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Vec3 at = orc.position().add(0.0, orc.getBbHeight() * 0.6, 0.0);
		hurtAround(level, orc, camp, orc.position(), CLAP_RADIUS, CLAP_DAMAGE);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, orc.getBoundingBox().inflate(CLAP_RADIUS, 2.0, CLAP_RADIUS),
			e -> foe(orc, camp, e) && e.distanceTo(orc) <= CLAP_RADIUS)) {
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CLAP_STUN, 3));
			e.addEffect(new MobEffectInstance(MobEffects.NAUSEA, CLAP_STUN * 2, 0));
		}
		// the air knocked flat round it (and the ears of anyone close ringing)
		BlastWave.wave(level, orc.position(), CLAP_RADIUS * 0.6, 1.2F, 1.6, true);
		level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, orc.getX(), orc.getY() + 0.2, orc.getZ(), 40, CLAP_RADIUS * 0.4, 0.1, CLAP_RADIUS * 0.4, 0.2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 1.2F, 1.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.5F);
	}

	// ---- the boulder ---------------------------------------------------------------------------------------------------------

	private static void tearUp(ServerLevel level, PathfinderMob orc, Rage rage, LivingEntity target, long now) {
		rage.boulderReady = now + BOULDER_COOLDOWN;
		if (!PowersCompat.canTearUp()) {
			return;
		}
		Vec3 ahead = target.position().subtract(orc.position()).multiply(1.0, 0.0, 1.0).normalize().scale(1.5);
		BlockPos ground = BlockPos.containing(orc.position().add(ahead)).below();
		if (!mayBreak(level, ground)) {
			return;
		}
		Entity chunk = PowersCompat.tearUp(level, ground, BOULDER_BLOCKS, BOULDER_HARDEST);
		if (chunk == null) {
			return;
		}
		rage.boulder = chunk;
		rage.throwAt = now + BOULDER_HOLD;
		rage.aim = target;
		orc.getNavigation().stop();
		Bodies.act(level, orc, "slam");
		level.playSound(null, orc.getX(), orc.getY(), orc.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.2F, 0.7F);
	}

	private static void holding(ServerLevel level, PathfinderMob orc, Rage rage, long now) {
		Entity chunk = rage.boulder;
		if (!PowersCompat.chunkAbout(chunk)) {
			rage.boulder = null;
			return;
		}
		// over its head, until it throws
		Vec3 over = orc.position().add(0.0, orc.getBbHeight() + 1.0, 0.0);
		chunk.setPos(over);
		chunk.setDeltaMovement(Vec3.ZERO);
		LivingEntity aim = rage.aim;
		if (aim != null && aim.isAlive()) {
			orc.getLookControl().setLookAt(aim, 30.0F, 30.0F);
		}
		if (now < rage.throwAt) {
			return;
		}
		rage.boulder = null;
		rage.aim = null;
		Vec3 to = aim != null && aim.isAlive() ? aim.getBoundingBox().getCenter().subtract(over) : orc.getLookAngle().scale(10.0);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		// a flat throw at its foe, lifted a little for the drop over the distance
		Vec3 velocity = to.normalize().scale(BOULDER_SPEED).add(0.0, Mth.clamp(flat * 0.012, 0.0, 0.4), 0.0);
		orc.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		PowersCompat.hurl(chunk, orc, velocity);
		level.playSound(null, orc.getX(), orc.getY(), orc.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.2F, 0.5F);
	}

	/** Forgets orcs long gone (from {@link Orcs}' tick) and everything at a server's stop. */
	static void forgetStale(long now) {
		RAGES.values().removeIf(r -> now - r.seen > FORGET_TICKS);
	}

	static void clear() {
		RAGES.clear();
	}
}
