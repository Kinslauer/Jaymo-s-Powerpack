package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * Symbiote-bonded companion pets (Wolf, Cat, Parrot): a bonded host sneak-right-clicking their own tamed pet with an
 * empty main hand shares a tendril of their symbiote with it (persisted across saves, synced to all clients so the
 * ported Blockbench symbiote pet model renders on it). Sneak-right-click again to recall it.
 */
public final class WebSymbiotePets {
	private static final Identifier HEALTH_ID = JaymosPowers.id("web_pet_health");
	private static final Identifier SPEED_ID = JaymosPowers.id("web_pet_speed");
	private static final Identifier FALL_ID = JaymosPowers.id("web_pet_fall");
	private static final Identifier DAMAGE_ID = JaymosPowers.id("web_pet_damage");

	/** Strain ordinal of the symbiote sharing this pet's body (persisted and synced to all clients). */
	public static final AttachmentType<Integer> PET = AttachmentRegistry.create(JaymosPowers.id("web_symbiote_pet"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private WebSymbiotePets() {
	}

	/** Whether this entity is one of the three supported symbiote pet species (Wolf, Cat, Parrot). */
	public static boolean isSupportedPet(Object entity) {
		return entity instanceof Wolf || entity instanceof Cat || entity instanceof Parrot;
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) {
				return InteractionResult.PASS;
			}
			if (!isSupportedPet(entity) || !(entity instanceof TamableAnimal pet) || !pet.isTame() || !pet.isOwnedBy(player)) {
				return InteractionResult.PASS;
			}
			if (!WebSymbiote.isBonded(player)) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
				toggle(serverPlayer, serverLevel, pet);
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static void toggle(ServerPlayer owner, ServerLevel level, TamableAnimal pet) {
		if (pet.hasAttached(PET)) {
			pet.removeAttached(PET);
			removeModifiers(pet);
			level.playSound(null, pet.blockPosition(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8F, 0.7F);
			level.sendParticles(ParticleTypes.SQUID_INK, pet.getX(), pet.getY() + pet.getBbHeight() * 0.5, pet.getZ(),
				12, 0.25, 0.25, 0.25, 0.04);
			return;
		}
		WebSymbioteStrain strain = WebSymbioteStrains.of(owner);
		pet.setAttached(PET, strain.id());
		applyModifiers(pet);
		pet.setHealth(pet.getMaxHealth());
		level.playSound(null, pet.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.9F, 0.6F);
		level.sendParticles(ParticleTypes.SQUID_INK, pet.getX(), pet.getY() + pet.getBbHeight() * 0.5, pet.getZ(),
			20, 0.3, 0.3, 0.3, 0.06);
	}

	private static void applyModifiers(TamableAnimal pet) {
		double healthBonus = pet instanceof Wolf ? 12.0 : pet instanceof Cat ? 8.0 : 6.0;
		addModifier(pet.getAttribute(Attributes.MAX_HEALTH), HEALTH_ID, healthBonus);
		addModifier(pet.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID, 0.05);
		addModifier(pet.getAttribute(Attributes.SAFE_FALL_DISTANCE), FALL_ID, 256.0);
		if (pet instanceof Wolf) {
			addModifier(pet.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, 3.0);
		}
	}

	private static void removeModifiers(TamableAnimal pet) {
		removeModifier(pet.getAttribute(Attributes.MAX_HEALTH), HEALTH_ID);
		removeModifier(pet.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID);
		removeModifier(pet.getAttribute(Attributes.SAFE_FALL_DISTANCE), FALL_ID);
		removeModifier(pet.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID);
		if (pet.getHealth() > pet.getMaxHealth()) {
			pet.setHealth(pet.getMaxHealth());
		}
	}

	private static void addModifier(AttributeInstance inst, Identifier id, double amount) {
		if (inst != null && !inst.hasModifier(id)) {
			inst.addPermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	private static void removeModifier(AttributeInstance inst, Identifier id) {
		if (inst != null) {
			inst.removeModifier(id);
		}
	}
}
