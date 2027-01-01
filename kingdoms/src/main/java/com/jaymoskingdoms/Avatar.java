package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.storm.StormShock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Avatar (RPG classes patch 7, E23): a late perk on the Sorcerer's tree ({@link #AVATAR}). A spell of the Sorcerer's that
 * lands (their magic striking a foe, or their healing taking) has a {@link #CHANCE} chance to wake the element's echo where it
 * landed:
 * <ul>
 * <li>water: a fountain bursts up, striking and soaking the foes round it and putting out the fires;</li>
 * <li>earth: stones fall from the air on the foes round it;</li>
 * <li>air: a lifting wind throws them up and holds them aloft;</li>
 * <li>fire: a pillar of flame sets them alight;</li>
 * <li>ice: a bloom of frost freezes them;</li>
 * <li>lightning: a bolt from the sky;</li>
 * <li>restoration: a pool of healing light at the Sorcerer's feet a while, mending friends who stand in it;</li>
 * <li>death: a shade draws the life out of the foe and into the Sorcerer;</li>
 * <li>blood: the wound wells open, bleeding the foe and feeding the Sorcerer;</li>
 * <li>wild: one of the others, at a whim.</li>
 * </ul>
 * An echo's own harm never wakes another, and a Sorcerer's echoes come at most every {@link #ECHO_GAP} ticks, so a spell that
 * strikes a crowd doesn't wake one on each.
 */
public final class Avatar {
	/** The perk's key on the Sorcerer's tree. */
	public static final String AVATAR = "sor_avatar";
	/** The chance a spell that lands wakes an echo, and the least wait between two of a Sorcerer's echoes (ticks). */
	static final float CHANCE = 0.15F;
	static final int ECHO_GAP = 40;
	/** How far round where it landed an echo reaches (blocks), and its harm. */
	static final double ECHO_RADIUS = 3.0;
	static final float ECHO_DAMAGE = 4.0F;
	/** The healing pool: how wide, how long (ticks), and its heal every second. */
	static final double POOL_RADIUS = 3.0;
	static final int POOL_TICKS = 20 * 6;
	static final float POOL_HEAL = 1.5F;
	/** Fire's burn (seconds), ice's freeze and slow (ticks), air's float (ticks) and lift, blood's bleed (seconds), death's and blood's draw back. */
	static final int FIRE_SECONDS = 4, ICE_FREEZE = 200, ICE_SLOW = 60, AIR_FLOAT = 40, BLOOD_BLEED = 4;
	static final double AIR_LIFT = 0.8;
	static final float DRAW_BACK = 0.5F;
	/** The elements a wild Sorcerer's echo picks among. */
	static final List<String> WILD = List.of("water", "earth", "air", "fire", "ice", "lightning", "restoration", "death", "blood");

	private record Pool(ServerLevel level, UUID owner, Vec3 at, long until) {
	}

	private static final List<Pool> POOLS = new ArrayList<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** True while an echo strikes, so its harm wakes no echo of its own. */
	private static boolean echoing;

	private Avatar() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Avatar::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			POOLS.clear();
			LAST.clear();
		});
		// a Sorcerer who leaves takes their pools and their wait with them
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			LAST.remove(id);
			POOLS.removeIf(p -> p.owner().equals(id));
		});
		// a spell that lands: the Sorcerer's magic striking (not a blade's blow, a thorn or a fall)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (taken > 0.0F && !blocked && !echoing && source.getEntity() instanceof ServerPlayer caster && victim != caster
				&& (source.is(DamageTypes.INDIRECT_MAGIC) || source.is(DamageTypes.MAGIC) || source.is(DamageTypeTags.IS_LIGHTNING))
				&& caster.level() instanceof ServerLevel level) {
				landed(caster, level, victim, Classes.optionOf(caster, PlayerClass.SORCERER));
			}
		});
	}

	/** Whether {@code player} has the Avatar. */
	static boolean has(ServerPlayer player) {
		return Classes.is(player, PlayerClass.SORCERER) && ClassTrees.has(player, AVATAR) > 0;
	}

	/** {@code caster}'s spell of {@code element} landed on {@code on}: maybe its echo wakes. */
	static void landed(ServerPlayer caster, ServerLevel level, LivingEntity on, String element) {
		if (echoing || element.isEmpty() || !has(caster)) {
			return;
		}
		long now = level.getGameTime();
		if (now - LAST.getOrDefault(caster.getUUID(), -ECHO_GAP * 2L) < ECHO_GAP || caster.getRandom().nextFloat() >= CHANCE) {
			return;
		}
		LAST.put(caster.getUUID(), now);
		String mine = Classes.optionOf(caster, PlayerClass.SORCERER);
		if (mine.equals(WildMagic.WILD)) {
			element = WILD.get(caster.getRandom().nextInt(WILD.size()));
		} else if (!mine.isEmpty()) {
			element = mine;
		}
		echoing = true;
		try {
			echo(caster, level, on, element);
		} finally {
			echoing = false;
		}
	}

	/** After a cast: a restoration Sorcerer's healing has landed (its harm is caught by the hurt above). */
	static void afterCast(ServerPlayer caster, ServerLevel level, String spellOrElement) {
		if ("restoration".equals(spellOrElement) && Restoration.restorer(caster)) {
			landed(caster, level, caster, "restoration");
		}
	}

	private static List<LivingEntity> foesNear(ServerLevel level, ServerPlayer caster, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(ECHO_RADIUS), e -> ElementArts.foe(caster, e)
			&& e.distanceToSqr(at) <= ECHO_RADIUS * ECHO_RADIUS);
	}

	private static void echo(ServerPlayer caster, ServerLevel level, LivingEntity on, String element) {
		Vec3 at = on.position();
		int colour = Absorption.colour(element);
		switch (element) {
			case "water" -> {
				Fx.wave(level, at, new Vec3(0.0, 1.0, 0.0), 3.0, 1.5F, colour, 14);
				level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.5, at.z, 50, 1.2, 0.5, 1.2, 0.2);
				for (LivingEntity e : foesNear(level, caster, at)) {
					e.damageCooldownTime = 0;
					ElementArts.harm(level, caster, e, ECHO_DAMAGE);
					WaterArts.soak(level, caster, e);
				}
				WaterArts.douse(level, at, ECHO_RADIUS * 1.5);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.4F, 0.8F);
			}
			case "earth" -> {
				for (int i = 0; i < 3; i++) {
					Vec3 drop = at.add((level.getRandom().nextDouble() - 0.5) * ECHO_RADIUS, 0.0, (level.getRandom().nextDouble() - 0.5) * ECHO_RADIUS);
					Fx.beam(level, drop.add(0.0, 6.0, 0.0), drop, 0.35F, colour, 6);
					Fx.blast(level, drop, 1.0F, colour);
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState()), drop.x, drop.y + 0.3, drop.z, 16,
						0.3, 0.2, 0.3, 0.1);
				}
				for (LivingEntity e : foesNear(level, caster, at)) {
					e.damageCooldownTime = 0;
					ElementArts.harm(level, caster, e, ECHO_DAMAGE);
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1), caster);
				}
				level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.5F, 0.5F);
			}
			case "air" -> {
				Fx.spectacle("D1", level, at, "nextsoft01/magictornade", 0.4F, colour, 20, Fx.RING, Vec3.ZERO, (float) ECHO_RADIUS);
				for (LivingEntity e : foesNear(level, caster, at)) {
					e.setDeltaMovement(e.getDeltaMovement().x * 0.3, AIR_LIFT, e.getDeltaMovement().z * 0.3);
					e.syncVelocity = true;
					e.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, AIR_FLOAT, 0), caster);
				}
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
			}
			case "fire" -> {
				Fx.beam(level, at, at.add(0.0, 4.0, 0.0), 0.8F, colour, 16);
				Fx.spectacle("D1", level, at, "nextsoft01/magicfire1", 0.7F, 22);
				for (LivingEntity e : foesNear(level, caster, at)) {
					e.damageCooldownTime = 0;
					e.igniteForSeconds(FIRE_SECONDS);
					ElementArts.harm(level, caster, e, ECHO_DAMAGE);
				}
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2F, 0.7F);
			}
			case "ice" -> {
				Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) ECHO_RADIUS, colour);
				Fx.spectacle("D1", level, at, "nextsoft01/magiccold", 0.4F, 28);
				for (LivingEntity e : foesNear(level, caster, at)) {
					e.setTicksFrozen(Math.max(e.getTicksFrozen(), ICE_FREEZE));
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ICE_SLOW, 2), caster);
				}
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.6F);
			}
			case "lightning" -> {
				if (StormShock.lightningProof(on)) {
					return;
				}
				LightningBolt flash = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
				if (flash != null) {
					flash.setVisualOnly(true);
					flash.setPos(at.x, at.y, at.z);
					level.addFreshEntity(flash);
				}
				if (ElementArts.foe(caster, on)) {
					on.damageCooldownTime = 0;
					ElementArts.harm(level, caster, on, ECHO_DAMAGE * 1.25F);
				}
			}
			case "restoration" -> {
				Vec3 feet = caster.position();
				POOLS.add(new Pool(level, caster.getUUID(), feet, level.getGameTime() + POOL_TICKS));
				Fx.pool(level, feet.add(0.0, 0.05, 0.0), (float) POOL_RADIUS, colour, POOL_TICKS);
				level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.2F);
			}
			case "death" -> {
				if (ElementArts.foe(caster, on)) {
					Fx.beam(level, on.getBoundingBox().getCenter(), caster.getBoundingBox().getCenter(), 0.12F, colour, 10);
					on.damageCooldownTime = 0;
					if (ElementArts.harm(level, caster, on, ECHO_DAMAGE)) {
						caster.heal(ECHO_DAMAGE * DRAW_BACK);
					}
					level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 1.0, at.z, 10, 0.3, 0.4, 0.3, 0.02);
				}
			}
			case "blood" -> {
				if (ElementArts.foe(caster, on)) {
					CombatArts.bleed(level, caster, on, BLOOD_BLEED);
					caster.heal(ECHO_DAMAGE * DRAW_BACK);
					Fx.beam(level, on.getBoundingBox().getCenter(), caster.getBoundingBox().getCenter(), 0.1F, colour, 10);
				}
			}
			default -> {
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (POOLS.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (Iterator<Pool> it = POOLS.iterator(); it.hasNext();) {
			Pool p = it.next();
			ServerPlayer owner = p.level().getPlayerByUUID(p.owner()) instanceof ServerPlayer sp ? sp : null;
			if (owner == null || p.level().getGameTime() >= p.until()) {
				it.remove();
				continue;
			}
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(p.at(), p.at()).inflate(POOL_RADIUS, 1.5, POOL_RADIUS),
				e -> ElementArts.friend(owner, e))) {
				if (e.getHealth() < e.getMaxHealth()) {
					e.heal(POOL_HEAL);
					p.level().sendParticles(Restoration.GOLD_MOTE, e.getX(), e.getY(0.5), e.getZ(), 4, 0.3, 0.4, 0.3, 0.01);
				}
			}
		}
	}
}
