package com.jaymospowers.power.darktide;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A bell rung inside the Maelstrom's dome (Andy's picks, 2027-01-01). One stroke is for one drowned in the water, the nearest to the bell,
 * and which way it goes is the caster's road ({@link Roads}): on the light road the man he was comes back into him, and he hangs asleep in
 * the water until it falls and wakes on the ground as an ordinary person; on the dark road he goes to his caster as a shadow.
 * <p>
 * Any bell counts, whoever rings it. So does the caster's own blade, struck like a tuning fork (sneaking, the attack key, {@link #press})
 * on the shield in their other hand if there's one there; and so does any blow of it a shield stops ({@link #stopped}).
 */
public final class DarktideBells {
	/** The least time between two strokes a dome answers (ticks). */
	static final int GAP = 12;
	/** How far under himself a cured man is set down (blocks), and how long he lies there (ticks). */
	static final int DROP = 14, LIES = 60;
	static final int WARM = 0xFFE3A3;

	private DarktideBells() {
	}

	/** A stroke at {@code at}: every dome it's inside hears it. Kingdoms' own bells call this by name. */
	public static void rung(ServerLevel level, Vec3 at) {
		for (DarktideMaelstrom.Dome dome : DarktideMaelstrom.domes()) {
			if (dome.level == level && DarktideMaelstrom.inside(dome, at)) {
				stroke(dome, at);
			}
		}
	}

	/** Sneaking and the attack key inside his own dome: the blade's struck, and no cut is made. True if it was. */
	public static boolean press(ServerPlayer player) {
		DarktideLive live = player.isShiftKeyDown() ? DarktidePower.liveIfAny(player) : null;
		if (live == null || live.maelstrom == null || !DarktideWeapons.inked(player, player.getMainHandItem())
			|| !DarktideMaelstrom.inside(live.maelstrom, player.position().add(0.0, player.getBbHeight() / 2.0, 0.0))) {
			return false;
		}
		if (player.level().getGameTime() - live.maelstrom.rung < GAP) {
			return true;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.7)).add(0.0, -0.3, 0.0);
		if (com.jaymospowers.fight.Shields.isShield(player.getOffhandItem())) {
			player.level().playSound(null, hand.x, hand.y, hand.z, SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		struck(player, hand);
		return true;
	}

	/** (after any damage) A blow of the caster's blade a shield stopped, inside his dome, rings it too. */
	static void stopped(LivingEntity hit, DamageSource source, boolean blocked) {
		if (blocked && source.getDirectEntity() instanceof ServerPlayer player && source.getEntity() == player && DarktideWeapons.inked(player, player.getMainHandItem())) {
			DarktideLive live = DarktidePower.liveIfAny(player);
			if (live != null && live.maelstrom != null && com.jaymospowers.fight.Shields.isShield(hit.getUseItem())) {
				struck(player, hit.getEyePosition());
			}
		}
	}

	private static void struck(ServerPlayer player, Vec3 at) {
		ServerLevel level = player.level();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.6F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.7F, 1.6F);
		rung(level, at);
	}

	private static void stroke(DarktideMaelstrom.Dome dome, Vec3 at) {
		long now = dome.level.getGameTime();
		if (now - dome.rung < GAP) {
			return;
		}
		dome.rung = now;
		ServerLevel level = dome.level;
		MagicFx.ring(level, at, null, (float) com.jaymospowers.core.AbilityPower.size(dome.owner, DarktideMaelstrom.RADIUS), DarktideLooks.PALE, 18);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.4F, 0.6F);
		Drowned man = nearest(dome, at);
		if (man == null) {
			return;
		}
		if (Roads.dark(dome.owner, DarktidePower.INSTANCE)) {
			shadow(dome, man);
		} else {
			cure(dome, man);
		}
	}

	private static @Nullable Drowned nearest(DarktideMaelstrom.Dome dome, Vec3 at) {
		Drowned best = null;
		for (Drowned man : drowned(dome)) {
			if (best == null || man.distanceToSqr(at) < best.distanceToSqr(at)) {
				best = man;
			}
		}
		return best;
	}

	/** The drowned in the water a stroke could still be for: not the caster's own risen, and not one already asleep in it. */
	static List<Drowned> drowned(DarktideMaelstrom.Dome dome) {
		return dome.level.getEntitiesOfClass(Drowned.class, new net.minecraft.world.phys.AABB(dome.center, dome.center)
			.inflate(com.jaymospowers.core.AbilityPower.size(dome.owner, DarktideMaelstrom.RADIUS) + 1.0), man -> man.isAlive() && !dome.asleep.contains(man)
				&& !DarktideMoves.friendly(dome.owner, man) && DarktideMaelstrom.inside(dome, man.getBoundingBox().getCenter()));
	}

	// ---- the dark road ------------------------------------------------------------------------------------------------

	private static void shadow(DarktideMaelstrom.Dome dome, Drowned man) {
		ServerPlayer owner = dome.owner;
		List<String> shadows = DarktideState.mutable(DarktideState.save(owner).shadows());
		if (shadows.size() + DarktideTide.risenShadows(owner).size() >= DarktideTide.MAX_SHADOWS) {
			owner.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.bell_full").withStyle(ChatFormatting.GRAY));
			return;
		}
		shadows.add(DarktideShadow.fresh(BuiltInRegistries.ENTITY_TYPE.getKey(man.getType()).toString(), null).write());
		DarktideSouls.counted(owner);
		com.jaymospowers.core.trials.PowerTrials.count(owner, "darktide.shadow", 1);
		owner.setAttached(DarktideState.SAVE, DarktideState.save(owner).withShadows(shadows));
		Vec3 from = man.getBoundingBox().getCenter();
		DarktideLooks.strands(dome.level, from, owner.getEyePosition().add(0.0, -0.4, 0.0), 7);
		dome.level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), from.x, from.y, from.z, 16, 0.3, 0.5, 0.3, 0.03);
		dome.level.playSound(null, from.x, from.y, from.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
		owner.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_taken", man.getType().getDescription(), shadows.size(),
			DarktideTide.MAX_SHADOWS).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		gone(man);
	}

	// ---- the light road -----------------------------------------------------------------------------------------------

	private static void cure(DarktideMaelstrom.Dome dome, Drowned man) {
		dome.asleep.add(man);
		man.setTarget(null);
		man.getNavigation().stop();
		man.setNoAi(true);
		man.setNoGravity(true);
		man.setSilent(true);
		man.setPermanentlyInvulnerable(true);
		man.setDeltaMovement(Vec3.ZERO);
		Vec3 at = man.getBoundingBox().getCenter();
		dome.level.sendParticles(MagicFx.mote(WARM, 1.0F), at.x, at.y, at.z, 24, 0.35, 0.6, 0.35, 0.02);
		dome.level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.x, at.y, at.z, 30, 0.3, 0.6, 0.3, 0.05);
		dome.level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 0.6F, 1.5F);
		dome.owner.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.bell_cured").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
	}

	/** Each tick, the cured hang in the water with a little warmth round them. */
	static void drift(DarktideMaelstrom.Dome dome, long now) {
		for (Mob man : dome.asleep) {
			if (man.isAlive() && now % 8 == 0) {
				Vec3 at = man.getBoundingBox().getCenter();
				dome.level.sendParticles(MagicFx.mote(WARM, 0.7F), at.x, at.y, at.z, 2, 0.3, 0.5, 0.3, 0.005);
			}
		}
	}

	/** The water's fallen, however it ended: everyone cured in it wakes on the ground under where they hung. */
	static void wake(DarktideMaelstrom.Dome dome) {
		for (Mob man : dome.asleep) {
			if (man.isRemoved()) {
				continue;
			}
			Vec3 at = ground(dome.level, man);
			LivingEntity person = KingdomsCompat.call("WokenDrowned", "wake", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, Entity.class}, null,
				dome.level, at, man.getYRot(), man) instanceof LivingEntity one ? one : plain(dome.level, at, man.getYRot());
			if (person == null) {
				// (nobody could be made of him: he's let go as he was)
				man.setNoAi(false);
				man.setNoGravity(false);
				man.setSilent(false);
				man.setPermanentlyInvulnerable(false);
				continue;
			}
			if (man.isBaby() && person instanceof Mob child) {
				child.setBaby(true);
			}
			com.jaymospowers.core.wounds.Tripped.lay(person, LIES);
			dome.level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.2, at.z, 20, 0.4, 0.1, 0.4, 0.0);
			dome.level.sendParticles(MagicFx.mote(WARM, 0.9F), at.x, at.y + 0.5, at.z, 12, 0.4, 0.3, 0.4, 0.02);
			dome.level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.NEUTRAL, 0.8F, 1.2F);
			gone(man);
		}
		dome.asleep.clear();
	}

	private static @Nullable LivingEntity plain(ServerLevel level, Vec3 at, float yaw) {
		Villager one = EntityTypes.VILLAGER.create(level, EntitySpawnReason.CONVERSION);
		if (one == null) {
			return null;
		}
		one.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		return level.addFreshEntity(one) ? one : null;
	}

	private static Vec3 ground(ServerLevel level, Mob man) {
		BlockPos.MutableBlockPos at = man.blockPosition().mutable();
		for (int i = 0; i < DROP; i++) {
			if (!level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) {
				return new Vec3(man.getX(), at.getY(), man.getZ());
			}
			at.move(0, -1, 0);
		}
		return man.position();
	}

	/** What he was is gone from the world: what he held is left there, and Kingdoms hears if he was one of the Hind's men. */
	private static void gone(Mob man) {
		if (man.level() instanceof ServerLevel level) {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				ItemStack held = man.getItemBySlot(slot);
				if (!held.isEmpty()) {
					man.spawnAtLocation(level, held.copy());
					man.setItemSlot(slot, ItemStack.EMPTY);
				}
			}
			KingdomsCompat.call("HindsMen", "taken", new Class<?>[] {ServerLevel.class, Entity.class}, null, level, man);
		}
		man.discard();
	}
}
