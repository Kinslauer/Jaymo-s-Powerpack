package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11, nonhuman starts b2 to b4) The Hornkin blood ({@link Heritage.Kind#HORNKIN}): the Nether's bull-folk
 * ({@link com.jaymoskingdoms.nether.Hornkin}) as a player's people. Earned, never offered on the first page: the "Raised by
 * another people" road makes you one, and your children carry it ({@link VillagerHeritage#passed}).
 *
 * <ul>
 * <li><b>Body:</b> brute-sized, half as big again as a person ({@link #BODY_SCALE}); the bull's head over the MCA body is
 * drawn by the client ({@code HornkinPlayerLook}).</li>
 * <li><b>Gift, the horn charge</b> (the heritage key, {@link HeritageKits.Move#HORN_CHARGE}): run straight ahead with the
 * head down; the first foe in the way is gored for half again your blow and thrown, as a Hornkin warrior does. Fire does
 * them half harm (they are not immune), and cold and water sap them the way the Emberborn's chill does.</li>
 * <li><b>Flaw, the Nether sickness:</b> out of the Nether they slowly sicken, in growing stages (weaker, then slower, then
 * hungrier, then no natural healing), until they go back to the Nether (which mends them) or drink fire resistance (which
 * stops it and eases it). Counted in seconds, saved on the player ({@link #SICK}).</li>
 * <li><b>Folk:</b> Hornkin leave them alone unless struck first ({@link #kin}), piglins take them as foes, and towns mind
 * them hard, like a half-orc ({@link #PREJUDICE}); a full mask hides it ({@link Prejudice}).</li>
 * </ul>
 * No chat text: the sickness shows in ash and a cough, and on the card.
 */
public final class HornkinBlood {
	/** Brute-sized: half as big again as a person (a share of the base size added). */
	static final double BODY_SCALE = 0.5;
	/** How far from human the towns hold a Hornkin (like a half-orc: {@link GreenskinLife}). */
	static final int PREJUDICE = 5;
	/** Fire does them this share of its harm (not immune). */
	static final float FIRE_TAKEN = 0.5F;
	/**
	 * The chill (cold lands, freezing, water or rain), as the Emberborn's: blows and walking speed lost (shares); freezing takes
	 * the bigger ones. Knitted wool keeps some of the cold's off, never the water's.
	 */
	static final double CHILL_WEAK = Heritage.EMBER_COLD_WEAK, CHILL_SLOW = Heritage.EMBER_COLD_SLOW;
	static final double FREEZING_WEAK = Heritage.EMBER_FREEZING_WEAK, FREEZING_SLOW = Heritage.EMBER_FREEZING_SLOW;

	// ---- the horn charge
	/** Blocks a tick it runs, ticks it lasts (twice as long awakened), how far in front of them a foe is gored, and the heritage key's wait (seconds). */
	static final double CHARGE_SPEED = 0.8, GORE_REACH = 0.9, GORE_THROW = 1.4, GORE_LIFT = 0.5;
	static final int CHARGE_TICKS = 14, CHARGE_AWAKENED_TICKS = 24;
	/** The gore: the share more than a blow ({@code Hornkin#GORE_BONUS}), and the least a blow counts for (bare hands). */
	static final float GORE_BONUS = 1.5F, GORE_LEAST = 6.0F;

	// ---- the Nether sickness
	/**
	 * Seconds out of the Nether at which each stage sets in (1 weaker, 2 slower, 3 hungrier, 4 no natural healing), the most
	 * counted, how fast the Nether mends (seconds off a second), and how fast fire resistance eases it anywhere.
	 */
	static final int[] STAGE_AT = {300, 600, 900, 1200};
	static final int SICK_MOST = 1500, MEND_IN_NETHER = 4, MEND_FIRE_RESISTANT = 2;
	/** By stage (0 well): the blows lost and the speed lost (shares). */
	static final double[] SICK_WEAK = {0.0, 0.10, 0.15, 0.20, 0.25}, SICK_SLOW = {0.0, 0.0, 0.08, 0.12, 0.15};
	/** The hunger drain, as a factor, from stage 3. */
	static final float SICK_HUNGER = 1.5F;
	/** Stage 4: a gain of health between two seconds this small (not a potion's) with no regeneration on them is undone. */
	static final float NATURAL_HEAL_MOST = 2.0F;
	/** Piglins this near that see a Hornkin player turn on them. */
	static final double FEUD_RANGE = 16.0;
	/** How often, in seconds, the sickness shows (ash; a cough from stage 2). */
	static final int ASH_EVERY = 4, COUGH_EVERY = 30;

	/** Seconds spent out of the Nether, less the mending. Saved, kept through death. */
	static final AttachmentType<Integer> SICK = AttachmentRegistry.create(JaymosKingdoms.id("hornkin_sick"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** Each charging player: the game tick it ends and the way it runs. */
	private record Charge(long until, Vec3 way) {
	}

	private static final Map<UUID, Charge> CHARGING = new HashMap<>();
	/** Each Hornkin player's health as it stood last second (stage 4's undone healing). */
	private static final Map<UUID, Float> HEALTH = new HashMap<>();

	private HornkinBlood() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HornkinBlood::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && HEALTH.containsKey(player.getUUID())) {
				HEALTH.put(player.getUUID(), player.getHealth());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CHARGING.remove(handler.player.getUUID());
			HEALTH.remove(handler.player.getUUID());
		});
	}

	public static boolean is(@Nullable LivingEntity entity) {
		return entity instanceof Player player && Heritage.is(player, Heritage.Kind.HORNKIN);
	}

	/** Whether Hornkin leave {@code player} be: they are of the blood (unless struck first, which the mob's own revenge handles). */
	public static boolean kin(Player player) {
		return Heritage.is(player, Heritage.Kind.HORNKIN);
	}

	// ---- body

	/** (From {@link Heritage#attributes}) the body, and the sickness and chill taken off everyone else. */
	static void attributes(ServerPlayer player, Heritage.@Nullable Kind kind) {
		boolean mine = kind == Heritage.Kind.HORNKIN;
		Skills.modifier(player, Attributes.SCALE, "heritage_hornkin_scale", mine ? BODY_SCALE : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		if (!mine) {
			sicken(player, 0);
			chill(player, 0.0, 0.0);
			HEALTH.remove(player.getUUID());
		}
	}

	// ---- folk

	/** (From {@code Heritage.dealt}) fire does a Hornkin half harm. */
	static float taken(LivingEntity target, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_FIRE) && VillagerHeritage.of(target) == Heritage.Kind.HORNKIN) {
			return amount * Heritage.saving(target, FIRE_TAKEN);
		}
		return amount;
	}

	/** (From {@code Heritage.exhaustion}) the sick are hungrier from stage 3. */
	static float hunger(ServerPlayer player) {
		return stage(player) >= 3 ? SICK_HUNGER : 1.0F;
	}

	// ---- the nether sickness

	/** Out of the Nether (the pack's own test: a stacked world's band counts) is where the sickness grows. */
	static boolean home(Player player) {
		return Stacked.in(player, Level.NETHER);
	}

	/** Which stage {@code seconds} out of the Nether has come to (0 well). */
	static int stage(int seconds) {
		int stage = 0;
		for (int at : STAGE_AT) {
			if (seconds >= at) {
				stage++;
			}
		}
		return stage;
	}

	/** {@code player}'s stage of sickness (0 well; always 0 for anyone not Hornkin). */
	public static int stage(Player player) {
		return is(player) ? stage(player.getAttachedOrElse(SICK, 0)) : 0;
	}

	private static void sicken(ServerPlayer player, int stage) {
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "hornkin_sick_weak", -SICK_WEAK[stage], AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.MOVEMENT_SPEED, "hornkin_sick_slow", -SICK_SLOW[stage], AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static void chill(ServerPlayer player, double weak, double slow) {
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "hornkin_chill_weak", -weak, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.MOVEMENT_SPEED, "hornkin_chill_slow", -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		if (!CHARGING.isEmpty()) {
			Iterator<Map.Entry<UUID, Charge>> it = CHARGING.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Charge> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || !run(player, level, e.getValue(), now)) {
					it.remove();
				}
			}
		}
		if (now % Heritage.TICK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!is(player)) {
				continue;
			}
			chill(player);
			sickness(player, now);
			provokePiglins(player);
		}
	}

	/** Cold lands, freezing, and water or rain sap them as they sap an Emberborn (wool keeps some of the cold off). */
	private static void chill(ServerPlayer player) {
		double weak = 0.0, slow = 0.0;
		double bare = 1.0 - WoolClothes.warmth(player);
		if (player.getTicksFrozen() > 0) {
			weak = FREEZING_WEAK * bare;
			slow = FREEZING_SLOW * bare;
		} else if (Heritage.chilled(player)) {
			weak = CHILL_WEAK * bare;
			slow = CHILL_SLOW * bare;
		}
		if (player.isInWaterOrRain()) {
			weak = Math.max(weak, CHILL_WEAK);
			slow = Math.max(slow, CHILL_SLOW);
		}
		chill(player, weak, slow);
	}

	/** A second of the sickness: it grows out of the Nether, mends in it or on fire resistance; its stage is put on them. */
	private static void sickness(ServerPlayer player, long now) {
		int seconds = player.getAttachedOrElse(SICK, 0);
		boolean resistant = player.hasEffect(MobEffects.FIRE_RESISTANCE);
		boolean well = player.isCreative() || player.isSpectator();
		int before = seconds;
		if (home(player)) {
			seconds = Math.max(0, seconds - MEND_IN_NETHER);
		} else if (resistant) {
			seconds = Math.max(0, seconds - MEND_FIRE_RESISTANT);
		} else if (!well) {
			seconds = Math.min(SICK_MOST, seconds + 1);
		}
		if (seconds != before) {
			if (seconds == 0) {
				player.removeAttached(SICK);
			} else {
				player.setAttached(SICK, seconds);
			}
		}
		int stage = stage(seconds);
		sicken(player, stage);
		if (stage >= 1 && !resistant && player.level() instanceof ServerLevel level) {
			long second = now / Heritage.TICK_EVERY;
			if (second % ASH_EVERY == 0) {
				level.sendParticles(ParticleTypes.ASH, player.getX(), player.getY(0.8), player.getZ(), 4 * stage, 0.5, 0.7, 0.5, 0.02);
			}
			if (stage >= 2 && second % COUGH_EVERY == 0) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HOGLIN_HURT, SoundSource.PLAYERS, 0.6F, 0.7F);
			}
		}
		// stage 4: what mends them by itself is undone (a potion's or a spell's bigger gain stands)
		float health = player.getHealth();
		Float last = HEALTH.get(player.getUUID());
		if (stage >= STAGE_AT.length && last != null && player.isAlive() && health > last + 0.05F && health - last <= NATURAL_HEAL_MOST
			&& !player.hasEffect(MobEffects.REGENERATION)) {
			health = last;
			player.setHealth(last);
		}
		HEALTH.put(player.getUUID(), health);
	}

	/** Piglins see a Hornkin as they see a Hornkin: every one near that sees them goes for them, gold on them or not. */
	private static void provokePiglins(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		for (AbstractPiglin piglin : level.getEntitiesOfClass(AbstractPiglin.class, player.getBoundingBox().inflate(FEUD_RANGE),
			p -> p.isAlive() && !p.isBaby() && p.hasLineOfSight(player))) {
			if (!piglin.getBrain().hasMemoryValue(MemoryModuleType.ANGRY_AT)) {
				piglin.getBrain().setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, player.getUUID(), 600L);
			}
		}
	}

	// ---- the horn charge

	/**
	 * (The heritage key, {@link HeritageKits.Move#HORN_CHARGE}) {@code p} lowers their head and runs straight at what they face;
	 * false when it can't start (not a player, or already running).
	 */
	static boolean charge(LivingEntity p, ServerLevel level, long now, boolean awakened) {
		if (!(p instanceof ServerPlayer player) || CHARGING.containsKey(player.getUUID())) {
			return false;
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		Vec3 way = look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : look.normalize();
		CHARGING.put(player.getUUID(), new Charge(now + (awakened ? CHARGE_AWAKENED_TICKS : CHARGE_TICKS), way));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HOGLIN_ANGRY, SoundSource.PLAYERS, 1.2F, 0.7F);
		return true;
	}

	/** A tick of a charge: run on, and gore the first foe in the way. False once it is over. */
	private static boolean run(ServerPlayer player, ServerLevel level, Charge charge, long now) {
		if (now >= charge.until || player.isSpectator() || player.isPassenger() || player.isFallFlying()) {
			return false;
		}
		Vec3 run = charge.way.scale(CHARGE_SPEED);
		player.setDeltaMovement(run.x, player.getDeltaMovement().y, run.z);
		player.syncVelocity = true;
		player.resetFallDistance();
		AABB path = player.getBoundingBox().expandTowards(charge.way.scale(GORE_REACH)).inflate(0.3, 0.1, 0.3);
		LivingEntity foe = null;
		double nearest = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, path, e -> e != player && e.isAlive() && gored(player, e))) {
			double d = e.distanceToSqr(player);
			if (d < nearest) {
				nearest = d;
				foe = e;
			}
		}
		if (foe != null) {
			float damage = (float) Math.max(GORE_LEAST, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * GORE_BONUS;
			if (foe.hurtServer(level, level.damageSources().playerAttack(player), damage)) {
				foe.setDeltaMovement(charge.way.x * GORE_THROW, GORE_LIFT, charge.way.z * GORE_THROW);
				foe.syncVelocity = true;
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ATTACK, SoundSource.PLAYERS, 1.0F, 1.2F);
			level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.5), foe.getZ(), 12, 0.4, 0.5, 0.4, 0.2);
			player.setDeltaMovement(charge.way.scale(0.2));
			return false;
		}
		if (now % 3 == 0) {
			level.sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 0.1, player.getZ(), 4, 0.3, 0.05, 0.3, 0.0);
		}
		return true;
	}

	/** What a charge gores: a monster (not a Hornkin: they are kin) or whatever is hunting {@code player}; never a player, a villager or a pet. */
	private static boolean gored(ServerPlayer player, LivingEntity e) {
		if (e instanceof Player || e instanceof com.jaymoskingdoms.nether.Hornkin) {
			return false;
		}
		return e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player;
	}
}
