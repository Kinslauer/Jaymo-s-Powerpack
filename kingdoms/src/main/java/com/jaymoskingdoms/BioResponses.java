package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.player.skills.Skills;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Seamed grows a defence against the last injury. Brassbound banks heat for its next held strike. */
public final class BioResponses {
	private static final int MEMORY = 160, LAYERS = 3, CAPACITY = 4, HOT = 120;
	private static final float RESIST = 0.10F;
	private static final double DRIVE = 0.25;
	private static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	private record Adaptation(String type, int layers, long until) {}
	private record Boiler(int pressure, long lastHit, long until) {}
	private static final AttachmentType<Adaptation> MEMORY_OF = AttachmentRegistry.create(JaymosKingdoms.id("bio_memory"));
	private static final AttachmentType<Boiler> BOILER = AttachmentRegistry.create(JaymosKingdoms.id("bio_boiler"));
	/** Sync the layer count and growth start only when the visible plates change. */
	public static final AttachmentType<Long> PLATES = AttachmentRegistry.create(JaymosKingdoms.id("bio_plates"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private BioResponses() {}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			if (taken > 0 && !blocked && (target instanceof ServerPlayer || source.getEntity() instanceof ServerPlayer)) {
				landed(target, source);
			}
		});
	}

	private static boolean seamed(ServerPlayer player) {
		return Heritage.is(player, Heritage.Kind.BIOBUILT)
			&& HeritageVariants.BASE.equals(player.getAttachedOrElse(HeritageVariants.VARIANT, HeritageVariants.BASE));
	}

	private static boolean brass(ServerPlayer player) {
		return Heritage.is(player, Heritage.Kind.BIOBUILT) && HeritageVariants.of(player) == HeritageVariants.Variant.BRASSBOUND;
	}

	private static boolean adaptable(DamageSource source) {
		return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(DamageTypeTags.BYPASSES_RESISTANCE);
	}

	private static int matching(ServerPlayer player, String type, long now) {
		Adaptation last = player.getAttached(MEMORY_OF);
		return last != null && now < last.until && last.type.equals(type) ? last.layers : 0;
	}

	/** Read before damage. The first hit of a new type always lands at full strength. */
	static float taken(ServerPlayer player, DamageSource source, float amount) {
		if (!player.hasAttached(MEMORY_OF) || !seamed(player) || !adaptable(source)) {
			return amount;
		}
		int layers = matching(player, source.typeHolder().getRegisteredName(), player.level().getGameTime());
		return amount * (1 - RESIST * layers);
	}

	/** Only real injuries teach the shell. A sweep can fill the boiler just once per tick. */
	private static void landed(LivingEntity target, DamageSource source) {
		if (target instanceof ServerPlayer victim && victim.isAlive() && seamed(victim) && adaptable(source)) {
			long now = victim.level().getGameTime();
			String type = source.typeHolder().getRegisteredName();
			int layers = Math.min(LAYERS, matching(victim, type, now) + 1);
			victim.setAttached(MEMORY_OF, new Adaptation(type, layers, now + MEMORY));
			if ((victim.getAttachedOrElse(PLATES, 0L) & 3) != layers) {
				victim.setAttached(PLATES, (now << 2) | layers);
				victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.35F, 0.75F + layers * 0.12F);
			}
		}
		if (!(source.getEntity() instanceof LivingEntity attacker) || target == attacker || source.getDirectEntity() != attacker
			|| !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) {
			return;
		}
		if (target instanceof ServerPlayer victim && victim.isAlive() && brass(victim)) {
			stoke(victim);
		}
		if (attacker instanceof ServerPlayer player && brass(player)) {
			// Without the held-blow module, a fully recovered vanilla swing vents a full boiler.
			if (!POWERS && pressure(player) == CAPACITY && CombatArts.fullStrength(player, player.level().getGameTime())) {
				vent(player, 1);
			} else {
				stoke(player);
			}
		}
	}

	private static int pressure(ServerPlayer player) {
		Boiler boiler = player.getAttached(BOILER);
		return boiler != null && player.level().getGameTime() - boiler.lastHit < MEMORY ? boiler.pressure : 0;
	}

	private static void stoke(ServerPlayer player) {
		long now = player.level().getGameTime();
		Boiler old = player.getAttached(BOILER);
		if (old != null && (old.until > 0 || old.lastHit == now)) {
			return;
		}
		int before = pressure(player);
		int next = Math.min(CAPACITY, before + 1);
		player.setAttached(BOILER, new Boiler(next, now, 0));
		if (next != before) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bio.pressure", next, CAPACITY));
		}
	}

	/** Called by the server's held melee stroke, before it goes live. True trips the catch at full draw. */
	public static boolean vent(ServerPlayer player, float charge) {
		if (!player.isAlive() || !brass(player) || charge <= 0) {
			return false;
		}
		long now = player.level().getGameTime();
		Boiler old = player.getAttached(BOILER);
		boolean hot = old != null && now < old.until;
		int bank = pressure(player);
		if (charge < 1 && (hot || bank == 0)) {
			return false;
		}
		if (!hot) {
			int duration = Math.round((40 + bank * 20) * charge);
			player.setAttached(BOILER, new Boiler(0, now, now + Math.clamp(duration, 20, HOT)));
			drive(player, DRIVE);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bio.overdrive"));
		}
		puff(player, charge);
		return true;
	}

	private static void drive(ServerPlayer player, double amount) {
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "bio_furnace_force", amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.ATTACK_SPEED, "bio_furnace_speed", amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.ATTACK_KNOCKBACK, "bio_furnace_push", amount, AttributeModifier.Operation.ADD_VALUE);
	}

	private static void puff(ServerPlayer player, float charge) {
		ServerLevel level = player.level();
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		double sin = Mth.sin(yaw), cos = Mth.cos(yaw), scale = player.getScale();
		double height = player.getY(0.87);
		for (int side = -1; side <= 1; side += 2) {
			double x = player.getX() + scale * (sin * 0.19 + cos * side * 0.38);
			double z = player.getZ() + scale * (-cos * 0.19 + sin * side * 0.38);
			level.sendParticles(ParticleTypes.CLOUD, x, height, z, 3 + Math.round(charge * 5), 0.085, 0.12, 0.085, 0.055);
			level.sendParticles(ParticleTypes.CLOUD, x, height, z, 0, sin * 0.6 + cos * side * 0.35, 0.9, -cos * 0.6 + sin * side * 0.35, 0.19);
		}
		level.playSound(null, player.getX(), height, player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.65F, 1.45F - charge * 0.5F);
	}

	static void tick(ServerPlayer player) {
		Adaptation memory = player.getAttached(MEMORY_OF);
		Boiler boiler = player.getAttached(BOILER);
		if (memory == null && boiler == null) {
			return;
		}
		long now = player.level().getGameTime();
		if (memory != null && (!player.isAlive() || now >= memory.until || !seamed(player))) {
			player.removeAttached(MEMORY_OF);
			player.removeAttached(PLATES);
		}
		if (boiler != null && (!player.isAlive() || !brass(player) || now >= (boiler.until > 0 ? boiler.until : boiler.lastHit + MEMORY))) {
			if (boiler.until > 0) {
				drive(player, 0);
			}
			player.removeAttached(BOILER);
		}
	}
}
