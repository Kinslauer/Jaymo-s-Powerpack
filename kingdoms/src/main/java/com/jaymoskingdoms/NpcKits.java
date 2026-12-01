package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "All npcs should use all the skills that they have available, for example you should see dawnborn
 * sunflaring especially guards against undead, and any powers other NPCs may have." Every villager and realm's folk is of
 * some blood ({@link VillagerHeritage}), and until now they had its gifts and flaws but never its ability. Now, in a fight,
 * they use it as a player would, with the player's own numbers and cooldowns (never awakened):
 * <ul>
 * <li><b>The kit's ability</b> ({@link HeritageKits.Move}, the heritage key's for a player): each move has its moment
 * ({@link #fits}): a heal when hurt, a ward or a rallying cry as the foe closes, a leap or a dash or a step at a foe
 * a way off, a breath or a snare at one in front, a veil or a phase to get clear when badly hurt. Cast by
 * {@link HeritageKits#castNpc}.</li>
 * <li><b>The blood's own holds</b> (Jaymo's Powers' left mouse holds for a player): a Dawnborn's <b>Sunflare</b> by day
 * when the undead come near (a guard, or anyone of that blood, whether or not it is fighting them yet) or its foe is
 * close; a Stormborn's <b>Thunderclap</b> on a foe under open sky a way off; a Frostborn's <b>ice prison</b> on its foe,
 * once a day as a player's; a Verdant's <b>stretch punch</b> at a foe just out of reach; an Emberborn's <b>Kindle</b>, a
 * gush of flame from the palm at a foe up close (only the foe catches: no fires started in town).</li>
 * <li><b>Engulfing</b> (the Bio-built and the Rubber-folk): a monster that is down or weak enough close by is drawn in and
 * shrinks away over a few seconds, and mends them as it does a player; harm breaks it off. Never a person.</li>
 * </ul>
 * The sunflare and the thunderclap gather for a second first ({@link #WINDUP}), so they are seen coming. A child, the downed
 * and the bound use nothing. The Sylvan's wood path (a way through the trees, not a fighting move) is not used.
 */
final class NpcKits {
	/** How far off a foe may be for anything to be used on it (blocks). */
	static final double REACH = 24.0;
	/** Between any two of one villager's abilities (ticks), so a fight isn't all powers. */
	static final int GAP = 60;
	/** Hurt enough to heal (a share of their health), badly enough to get clear. */
	static final float HURT = 0.5F, BADLY = 0.35F;
	/** Sunflare and Thunderclap gather this long before they go off (ticks; the driver runs every second). */
	static final int WINDUP = 20;
	/** Sunflare's reach and cooldown (Powers' HeritageMoves: FLARE_RADIUS, FLARE_COOLDOWN), Thunderclap's (CLAP_RANGE, plain and in a storm). */
	static final double FLARE_RADIUS = 6.0, CLAP_MIN = 5.0, CLAP_RANGE = 32.0;
	static final int FLARE_COOLDOWN = 1200, CLAP_COOLDOWN = 1200, CLAP_STORM_COOLDOWN = 400;
	/** The stretch punch (Powers' RaceMoves: STRETCH_RANGE, STRETCH_COOLDOWN). */
	static final double STRETCH_MIN = 3.0, STRETCH_RANGE = 6.0;
	static final int STRETCH_COOLDOWN = 40;
	/** Kindle at a foe up close: its reach, how long the foe burns (seconds), the fire's harm, and how often. */
	static final double KINDLE_RANGE = 4.0;
	static final int KINDLE_BURN = 4, KINDLE_COOLDOWN = 160;
	static final float KINDLE_DAMAGE = 2.0F;
	/** Engulfing: how long it takes (ticks), and how often. */
	static final int ENGULF_TICKS = 60, ENGULF_COOLDOWN = 600;

	/** The keys of the cooldowns kept for each villager beside their kit's move. */
	private static final String FLARE = "sunflare", CLAP = "thunderclap", FROST = "frostbind", STRETCH = "stretch", KINDLE = "kindle", ENGULF = "engulf";
	/** A cast gathering: what, at whom, and when it goes off. */
	private record Gathering(String what, LivingEntity foe, long at) {
	}

	/** An engulfing under way: the monster, and when it began. */
	private record Engulfing(LivingEntity foe, long since, float health) {
	}

	private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final Map<UUID, Gathering> GATHERING = new HashMap<>();
	private static final Map<UUID, Engulfing> ENGULFING = new HashMap<>();
	private static final DustParticleOptions SLIME_GREEN = new DustParticleOptions(0x6FBF3A, 0.9F);
	private static final DustParticleOptions BIO = new DustParticleOptions(0xE8A23C, 0.8F), PINK = new DustParticleOptions(0xF08CB8, 0.8F);

	private NpcKits() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> forget(entity.getUUID(), entity));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Engulfing e : ENGULFING.values()) {
				HeritageHold.shrink(e.foe(), 0.0);
			}
			READY.clear();
			NEXT.clear();
			GATHERING.clear();
			ENGULFING.clear();
		});
	}

	private static void forget(UUID id, net.minecraft.world.entity.Entity entity) {
		READY.remove(id);
		NEXT.remove(id);
		GATHERING.remove(id);
		Engulfing e = ENGULFING.remove(id);
		if (e != null) {
			HeritageHold.shrink(e.foe(), 0.0);
		}
	}

	// ---- whose side -----------------------------------------------------------------------------------------------------

	/** The foe {@code npc} is fighting now (the one it's set on, or who hurt it last a moment ago), or null. */
	static @Nullable LivingEntity foeOf(Mob npc) {
		LivingEntity foe = Comrades.target(npc);
		if (foe == null) {
			LivingEntity hurtBy = npc.getLastHurtByMob();
			if (hurtBy != null && npc.tickCount - npc.getLastHurtByMobTimestamp() <= 100) {
				foe = hurtBy;
			}
		}
		if (foe == null || foe == npc || !foe.isAlive() || foe.level() != npc.level() || Downed.isDowned(foe) || npc.distanceTo(foe) > REACH
			|| foe instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return null;
		}
		return foe;
	}

	/**
	 * Whether {@code e} is on the other side of {@code npc}'s fight: the one it's set on, anything set on it, a realm's
	 * folk's foes ({@link MobCombat#foe}), or a monster not of its own side (a thrall, a risen skeleton). A player is a foe
	 * only when it's set on them, or they on it.
	 */
	static boolean foe(Mob npc, LivingEntity e) {
		if (e == npc || !e.isAlive() || Downed.isDowned(e) || e.entityTags().contains(HeritageKits.CONSCRIPT_TAG)) {
			// (a skeleton someone called up fights monsters on their side, for its half minute)
			return false;
		}
		if (e == Comrades.target(npc) || e instanceof Mob m && Comrades.target(m) == npc) {
			return true;
		}
		if (npc instanceof Folk) {
			return MobCombat.foe(npc, e);
		}
		if (e instanceof Player) {
			return false;
		}
		return e instanceof Enemy && !Comrades.side(e).equals(Comrades.side(npc));
	}

	/** Whether {@code e} stands with {@code npc}: its own side, or players, villagers, townsfolk and golems not in the fight against it. */
	static boolean ally(Mob npc, LivingEntity e) {
		if (e == npc || !e.isAlive() || foe(npc, e)) {
			return false;
		}
		if (Comrades.side(e).equals(Comrades.side(npc))) {
			return true;
		}
		return e instanceof Player || e instanceof AbstractVillager || e instanceof Folk folk && VillagerHeritage.humanFolk(folk.role()) || e instanceof IronGolem
			|| e instanceof OwnableEntity owned && owned.getOwner() instanceof Player;
	}

	// ---- every second ---------------------------------------------------------------------------------------------------

	/** Called every second for each villager and townsfolk of a blood ({@link VillagerHeritage}). */
	static void tick(LivingEntity body, Heritage.Kind kind) {
		if (!(body instanceof Mob npc) || !(npc.level() instanceof ServerLevel level) || npc.isBaby() || npc.isNoAi() || !npc.isAlive()
			|| Downed.isDowned(npc) || npc.isPassenger()) {
			return;
		}
		long now = level.getGameTime();
		UUID id = npc.getUUID();
		if (engulfing(level, npc, kind, now)) {
			return;
		}
		Gathering gathering = GATHERING.remove(id);
		if (gathering != null) {
			release(level, npc, gathering, now);
			return;
		}
		if (NEXT.getOrDefault(id, 0L) > now) {
			return;
		}
		LivingEntity foe = foeOf(npc);
		// a Dawnborn's light goes up against the undead coming, whether or not it's fighting them yet
		if (kind == Heritage.Kind.DAWNBORN && ready(id, FLARE, now) && level.isBrightOutside()) {
			LivingEntity dead = nearestUndead(level, npc);
			if (dead != null || foe != null && npc.distanceTo(foe) <= FLARE_RADIUS) {
				gather(level, npc, FLARE, dead != null ? dead : foe, now);
				return;
			}
		}
		if (foe == null) {
			return;
		}
		if (blood(level, npc, kind, foe, now) || kit(level, npc, foe, now)) {
			NEXT.put(id, now + GAP);
		}
	}

	private static boolean ready(UUID id, String what, long now) {
		return READY.getOrDefault(id, Map.of()).getOrDefault(what, 0L) <= now;
	}

	private static void cool(UUID id, String what, long until) {
		READY.computeIfAbsent(id, k -> new HashMap<>()).put(what, until);
	}

	private static @Nullable LivingEntity nearestUndead(ServerLevel level, Mob npc) {
		LivingEntity best = null;
		double d = FLARE_RADIUS * FLARE_RADIUS;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(FLARE_RADIUS),
			e -> e.isAlive() && e.is(EntityTypeTags.UNDEAD) && e instanceof Enemy && foe(npc, e))) {
			if (e.distanceToSqr(npc) < d) {
				d = e.distanceToSqr(npc);
				best = e;
			}
		}
		return best;
	}

	/** Turned to face {@code foe} square, so a look-aimed move goes its way. */
	private static void face(Mob npc, LivingEntity foe) {
		npc.lookAt(foe, 360.0F, 360.0F);
		npc.setYHeadRot(npc.getYRot());
		npc.yBodyRot = npc.getYRot();
		npc.getLookControl().setLookAt(foe, 30.0F, 30.0F);
	}

	/** Turned away from {@code foe}, to get clear of it. */
	private static void faceAway(Mob npc, LivingEntity foe) {
		Vec3 away = npc.position().subtract(foe.position());
		float yaw = (float)(Math.atan2(away.z, away.x) * 180.0 / Math.PI) - 90.0F;
		npc.setYRot(yaw);
		npc.setXRot(0.0F);
		npc.setYHeadRot(yaw);
		npc.yBodyRot = yaw;
	}

	// ---- the blood's own holds ------------------------------------------------------------------------------------------

	private static boolean blood(ServerLevel level, Mob npc, Heritage.Kind kind, LivingEntity foe, long now) {
		UUID id = npc.getUUID();
		double d = npc.distanceTo(foe);
		boolean seen = npc.getSensing().hasLineOfSight(foe);
		switch (kind) {
			case STORMBORN -> {
				if (ready(id, CLAP, now) && d >= CLAP_MIN && d <= CLAP_RANGE && seen && level.canSeeSky(foe.blockPosition().above())) {
					gather(level, npc, CLAP, foe, now);
					return true;
				}
			}
			case FROSTBORN -> {
				if (ready(id, FROST, now) && seen && d <= 16.0 && !FrostPrison.jailed(foe)) {
					face(npc, foe);
					if (FrostPrison.castNpc(npc, foe)) {
						npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						return true;
					}
					// the day's ice is spent: asked again in a while, not every second
					cool(id, FROST, now + 1200);
				}
			}
			case VERDANT -> {
				if (ready(id, STRETCH, now) && seen && d >= STRETCH_MIN && d <= STRETCH_RANGE) {
					stretch(level, npc, foe);
					cool(id, STRETCH, now + STRETCH_COOLDOWN);
					// the stretch is a blow, not a power: it doesn't hold back the next one
					return false;
				}
			}
			case EMBERBORN -> {
				if (ready(id, KINDLE, now) && seen && d <= KINDLE_RANGE && !npc.isInWaterOrRain()) {
					kindle(level, npc, foe);
					cool(id, KINDLE, now + KINDLE_COOLDOWN);
					return true;
				}
			}
			case BIOBUILT, RUBBERFOLK -> {
				if (ready(id, ENGULF, now)) {
					LivingEntity meal = meal(level, npc, kind);
					if (meal != null) {
						ENGULFING.put(id, new Engulfing(meal, now, npc.getHealth()));
						npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						cool(id, ENGULF, now + ENGULF_COOLDOWN);
						return true;
					}
				}
			}
			default -> {
			}
		}
		return false;
	}

	/** The gathering before a Sunflare or a Thunderclap: light, or sparks, round the hands, and a sound. */
	private static void gather(ServerLevel level, Mob npc, String what, LivingEntity foe, long now) {
		face(npc, foe);
		GATHERING.put(npc.getUUID(), new Gathering(what, foe, now + WINDUP));
		NEXT.put(npc.getUUID(), now + GAP);
		boolean flare = FLARE.equals(what);
		Casting.gesture(npc, flare ? Casting.Gesture.RAISE : Casting.Gesture.PUSH, flare ? 0xFFE9A0 : 0x9FD8FF);
		level.sendParticles(flare ? Fx.LIGHT : Fx.CRACKLE, npc.getX(), npc.getY(0.6), npc.getZ(), 14, 0.35, 0.4, 0.35, 0.02);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), flare ? SoundEvents.BEACON_AMBIENT : SoundEvents.TRIDENT_THUNDER.value(),
			SoundSource.HOSTILE, flare ? 1.0F : 0.4F, flare ? 1.6F : 1.8F);
	}

	/** It goes off, if it still can. */
	private static void release(ServerLevel level, Mob npc, Gathering g, long now) {
		UUID id = npc.getUUID();
		if (FLARE.equals(g.what())) {
			if (PowersCompat.npcSunflare(npc, foeOf(npc))) {
				cool(id, FLARE, now + FLARE_COOLDOWN);
			} else {
				// (no Powers, or the sun went down) not asked again every second
				cool(id, FLARE, now + 200);
			}
		} else if (g.foe().isAlive() && !Downed.isDowned(g.foe())) {
			face(npc, g.foe());
			if (PowersCompat.npcThunderclap(npc, g.foe())) {
				cool(id, CLAP, now + (level.isThundering() ? CLAP_STORM_COOLDOWN : CLAP_COOLDOWN));
			} else {
				cool(id, CLAP, now + 200);
			}
		}
	}

	/** A Verdant's arm shoots out to a foe a few blocks off, and strikes it as a blow would. */
	private static void stretch(ServerLevel level, Mob npc, LivingEntity foe) {
		face(npc, foe);
		npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 from = npc.getEyePosition().add(0.0, -0.3, 0.0), to = foe.getBoundingBox().getCenter();
		for (int i = 0; i <= 10; i++) {
			Vec3 at = from.lerp(to, i / 10.0);
			level.sendParticles(SLIME_GREEN, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.SLIME_JUMP_SMALL, SoundSource.HOSTILE, 0.8F, 1.6F);
		npc.doHurtTarget(level, foe);
	}

	/** An Emberborn's palm gushes flame at a foe up close: it catches, and takes a little harm; nothing else is lit. */
	private static void kindle(ServerLevel level, Mob npc, LivingEntity foe) {
		face(npc, foe);
		npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 from = npc.getEyePosition().add(0.0, -0.4, 0.0), to = foe.getBoundingBox().getCenter();
		for (int i = 1; i <= 12; i++) {
			double t = i / 12.0;
			Vec3 at = from.lerp(to, t);
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 2, 0.06 + t * 0.2, 0.06 + t * 0.2, 0.06 + t * 0.2, 0.01);
		}
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.8F, 1.2F);
		foe.igniteForSeconds(KINDLE_BURN);
		foe.hurtServer(level, level.damageSources().onFire(), KINDLE_DAMAGE);
	}

	/** A monster close by that a Bio-built may take in (down or crippled) or a Rubber-folk swallow (small, or down). */
	private static @Nullable LivingEntity meal(ServerLevel level, Mob npc, Heritage.Kind kind) {
		double reach = kind == Heritage.Kind.BIOBUILT ? BioBuilt.ABSORB_REACH : RubberFolk.ABSORB_REACH;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(reach),
			e -> e != npc && e.isAlive() && e instanceof Enemy && !(e instanceof Player) && !(e instanceof Villager) && !(e instanceof Folk)
				&& !(e instanceof OwnableEntity owned && owned.getOwner() != null) && e.distanceTo(npc) <= reach
				&& (kind == Heritage.Kind.BIOBUILT ? BioBuilt.helpless(e) : RubberFolk.weak(e)))) {
			return e;
		}
		return null;
	}

	/** One second of an engulfing: drawn in, shrinking; done, it's gone and they're mended. Harm breaks it off. True while it runs. */
	private static boolean engulfing(ServerLevel level, Mob npc, Heritage.Kind kind, long now) {
		Engulfing e = ENGULFING.get(npc.getUUID());
		if (e == null) {
			return false;
		}
		LivingEntity foe = e.foe();
		double reach = kind == Heritage.Kind.BIOBUILT ? BioBuilt.ABSORB_REACH : RubberFolk.ABSORB_REACH;
		if (!foe.isAlive() || foe.level() != level || npc.distanceTo(foe) > reach + 1.5 || npc.getHealth() < e.health()) {
			ENGULFING.remove(npc.getUUID());
			HeritageHold.shrink(foe, 0.0);
			return false;
		}
		DustParticleOptions fx = kind == Heritage.Kind.BIOBUILT ? BIO : PINK;
		double progress = Math.min(1.0, (now - e.since()) / (double)ENGULF_TICKS);
		face(npc, foe);
		foe.setDeltaMovement(npc.position().subtract(foe.position()).multiply(0.15, 0.0, 0.15));
		foe.needsSync = true;
		HeritageHold.shrink(foe, progress * HeritageHold.SHRINK);
		HeritageHold.pull(level, foe, npc, fx, progress);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), kind == Heritage.Kind.BIOBUILT ? SoundEvents.SCULK_BLOCK_SPREAD : SoundEvents.SLIME_SQUISH_SMALL,
			SoundSource.HOSTILE, 0.6F, 0.5F + (float)progress * 0.8F);
		if (progress < 1.0) {
			return true;
		}
		ENGULFING.remove(npc.getUUID());
		float heal = kind == Heritage.Kind.BIOBUILT ? Math.min(BioBuilt.ABSORB_HEAL_MAX, foe.getMaxHealth() * BioBuilt.ABSORB_HEAL_SHARE)
			: Math.clamp(foe.getMaxHealth() * RubberFolk.ABSORB_HEAL_SHARE, RubberFolk.ABSORB_HEAL_MIN, RubberFolk.ABSORB_HEAL_MAX);
		level.sendParticles(fx, foe.getX(), foe.getY(0.5), foe.getZ(), 20, 0.3, 0.3, 0.3, 0.0);
		foe.discard();
		npc.heal(heal);
		return true;
	}

	// ---- the kit's ability ----------------------------------------------------------------------------------------------

	private static boolean kit(ServerLevel level, Mob npc, LivingEntity foe, long now) {
		HeritageKits.Kit kit = HeritageKits.kit(npc);
		if (kit == null || kit.move() == HeritageKits.Move.NONE || kit.move().existing()) {
			return false;
		}
		HeritageKits.Move move = kit.move();
		UUID id = npc.getUUID();
		if (!ready(id, move.key(), now) || !fits(level, npc, move, foe)) {
			return false;
		}
		if (escape(move)) {
			faceAway(npc, foe);
		} else {
			face(npc, foe);
		}
		if (!HeritageKits.castNpc(npc, level, move, foe)) {
			// it found nothing to work on: asked again in a few seconds
			cool(id, move.key(), now + 100);
			return false;
		}
		cool(id, move.key(), now + move.cooldown * 20L);
		Casting.Gesture gesture = gesture(move);
		if (gesture != null) {
			Casting.gesture(npc, gesture, 0xE4DCFF);
		} else {
			npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		return true;
	}

	/** The moves cast to get clear of a foe (turned away from it first). */
	private static boolean escape(HeritageKits.Move move) {
		return switch (move) {
			case PHASE_SHIFT, WIND_BURST -> true;
			default -> false;
		};
	}

	/** The worked spells' gestures (the hands as a caster's); the rest is a body's own doing, and only swings. */
	private static Casting.@Nullable Gesture gesture(HeritageKits.Move move) {
		return switch (move) {
			case RUNE_OF_WARDING, ARCANE_REFLEX -> Casting.Gesture.WARD;
			case ARCANE_OVERFLOW, STROKE_OF_FORTUNE, FAERIE_BARGAIN -> Casting.Gesture.RAISE;
			case HALO_PULSE, VERDANT_BLOOM -> Casting.Gesture.GIVE;
			case CONSCRIPT_THE_DEAD, GRAVE_CHILL, ROOT_SNARE -> Casting.Gesture.GROUND;
			case SOUL_HARVEST, UNDYING_HUNGER -> Casting.Gesture.DRAW;
			case FOXFIRE, SIRENS_CHARM, WEB_SNARE -> Casting.Gesture.PUSH;
			default -> null;
		};
	}

	/** Whether now is the moment for {@code move}, against {@code foe}. */
	private static boolean fits(ServerLevel level, Mob npc, HeritageKits.Move move, LivingEntity foe) {
		double d = npc.distanceTo(foe);
		boolean seen = npc.getSensing().hasLineOfSight(foe);
		float health = npc.getHealth() / npc.getMaxHealth();
		boolean hurt = health <= HURT, badly = health <= BADLY;
		return switch (move) {
			// heals: once hurt
			case SECOND_WIND -> hurt;
			case SHED_SKIN -> badly || npc.isOnFire() || harmed(npc);
			case TIDAL_BREATH -> hurt || npc.isOnFire() || npc.getAirSupply() < npc.getMaxAirSupply() / 3;
			case VERDANT_BLOOM -> hurt || allyHurt(level, npc, HeritageKits.BLOOM_RANGE);
			case HALO_PULSE -> hurt || allyHurt(level, npc, HeritageKits.HALO_RANGE)
				|| foe.is(EntityTypeTags.UNDEAD) && d <= HeritageKits.HALO_SMITE_RANGE;
			// getting clear: badly hurt
			case SHADOWMELD, MOONLIT_VEIL, SPECTRAL_PHASE, FOXFIRE, PHASE_SHIFT -> badly;
			case WIND_BURST -> badly && d <= 4.0;
			case MIRROR_SHIFT -> badly && foe instanceof Mob && d <= HeritageKits.MIRROR_RANGE;
			case SIRENS_CHARM -> (badly || foes(level, npc, HeritageKits.CHARM_RANGE) >= 3) && d <= HeritageKits.CHARM_RANGE;
			// readying for the blows: the foe close
			case SHIELD_WALL, UNBREAKABLE_STAND, RUNE_OF_WARDING, ARCANE_REFLEX -> d <= 4.0;
			case FORGE_BLESSING, ARCANE_OVERFLOW, STROKE_OF_FORTUNE, BLOOD_FRENZY, UNDYING_HUNGER -> d <= 5.0;
			case FAERIE_BARGAIN -> d <= 5.0 && npc.getHealth() > HeritageKits.BARGAIN_FLOOR + HeritageKits.BARGAIN_COST;
			case WAR_CRY -> d <= HeritageKits.CRY_RANGE;
			case HOWL -> d <= HeritageKits.HOWL_RANGE;
			// closing in: the foe a way off
			case MOUNTAIN_LEAP, MESSENGERS_DASH, FERAL_SPRINT -> d >= 5.0 && d <= 14.0 && seen;
			case POUNCE -> d >= 3.0 && d <= 8.0 && seen;
			case ENDER_STEP -> d >= 5.0 && d <= HeritageKits.STEP_RANGE && seen;
			// at the foe
			case FIRE_BREATH, FROST_BREATH, STORM_BREATH, ACID_BREATH -> d <= HeritageKits.BREATH_RANGE - 1.0 && seen;
			case WEB_SNARE -> d <= HeritageKits.WEB_RANGE && seen;
			case TERRA_QUAKE -> d <= HeritageKits.QUAKE_RANGE;
			case ROOT_SNARE -> d <= HeritageKits.SNARE_RANGE;
			case GRAVE_CHILL -> d <= HeritageKits.CHILL_RANGE;
			case SOUL_HARVEST -> d <= HeritageKits.REAP_RANGE;
			case TREMORSENSE -> !seen || foe.isInvisible();
			// the risen fight monsters only (they never harm a player): called against a monster
			case CONSCRIPT_THE_DEAD -> foe instanceof Enemy && d <= HeritageKits.CONSCRIPT_REACH;
			default -> false;
		};
	}

	private static boolean harmed(LivingEntity npc) {
		for (MobEffectInstance e : npc.getActiveEffects()) {
			if (!e.getEffect().value().isBeneficial()) {
				return true;
			}
		}
		return false;
	}

	private static boolean allyHurt(ServerLevel level, Mob npc, double range) {
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(range),
			e -> e != npc && e.distanceToSqr(npc) <= range * range && e.getHealth() <= e.getMaxHealth() * HURT && ally(npc, e));
		return !near.isEmpty();
	}

	private static int foes(ServerLevel level, Mob npc, double range) {
		return level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(range),
			e -> e.distanceToSqr(npc) <= range * range && foe(npc, e)).size();
	}
}
