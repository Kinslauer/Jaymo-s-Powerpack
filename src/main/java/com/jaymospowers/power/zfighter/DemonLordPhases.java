package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Master of the Abyss's stages (Andy's picks, 2026-12-15): what he calls up at each turn of the fight, and the staged
 * boss bar Jaymo's Kingdoms draws for him ({@code com.jaymoskingdoms.bosses.BossStages}, reached by reflection; without
 * Kingdoms the vanilla bar stands alone).
 * <ul>
 * <li><b>The decoys</b> ({@link DemonLord#DECOYS}): everyone near is blinded, and copies of the players, in their own skins and
 * gear, stand round the floor; he hides among them. A struck copy bursts and burns its striker.</li>
 * <li><b>The guards</b>: wither-boned guards stand round the floor, joined to him by soul trails; he can't be hurt while any
 * stands.</li>
 * <li><b>The riders</b>: he takes wing out of reach while riders on bone horses knock the players about.</li>
 * <li><b>The fake win</b>: he falls, the bar goes, and he rises huge.</li>
 * </ul>
 * Everything he calls up carries {@link #TAG}: it never outlives him, a save or a restart.
 */
final class DemonLordPhases {
	static final String TAG = "jaymospowers.demon_summon";
	/** The staged bar: one gem per stage (opening, decoys, guards, riders, risen); four notches until he rises. */
	static final int GEMS = 5, PARTS = 4;
	static final String BOSS = "jaymospowers:demon_lord";
	static final float DECOY_BURN = 3.0F;
	static final int DECOY_BURN_SECONDS = 3;
	static final float RIDER_KNOCKBACK = 3.0F;
	static final double GUARD_HEALTH = 40.0, RIDER_HEALTH = 30.0;

	/** What a lord has called up and still stands (the rest are discarded when they load). */
	private static final Set<UUID> LIVE = new HashSet<>();
	private static @Nullable Method show;
	private static boolean looked;

	private DemonLordPhases() {
	}

	/** Mannequin skins, which only a mannequin's own code may set: read through a subclass that's never made (as RigDecoy). */
	private abstract static class Profile extends Mannequin {
		private Profile(Level level) {
			super(level);
		}

		static EntityDataAccessor<ResolvableProfile> key() {
			return DATA_PROFILE;
		}
	}

	static void init() {
		// a struck decoy bursts and burns whoever struck it; nothing else it takes counts
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof Mannequin) || !entity.entityTags().contains(TAG) || !(entity.level() instanceof ServerLevel level)) {
				return true;
			}
			if (source.getEntity() instanceof LivingEntity striker && !(striker instanceof DemonLord)) {
				striker.hurtServer(level, level.damageSources().magic(), DECOY_BURN);
				striker.igniteForSeconds(DECOY_BURN_SECONDS);
			}
			pop(level, entity);
			return false;
		});
		// the fake win: the first time he'd fall for good, he only seems to
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof DemonLord lord && !lord.copy() && entity.level() instanceof ServerLevel level && lord.feigns()
				&& !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				lord.fall(level);
				return false;
			}
			return true;
		});
		// a decoy's gear is a picture of the player's: not to be taken off it
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			entity instanceof Mannequin && entity.entityTags().contains(TAG) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !LIVE.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LIVE.clear());
	}

	// ---- the decoys -----------------------------------------------------------------------------------------------------

	/** A copy of {@code player} in their skin and gear at {@code at}, facing {@code yaw}; null if it couldn't be made. */
	static @Nullable Mannequin decoy(ServerLevel level, ServerPlayer player, Vec3 at, float yaw) {
		Mannequin copy = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (copy == null) {
			return null;
		}
		copy.getEntityData().set(Profile.key(), ResolvableProfile.createResolved(player.getGameProfile()));
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot.getType() == EquipmentSlot.Type.HAND || slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
				copy.setItemSlot(slot, player.getItemBySlot(slot).copy());
			}
		}
		copy.addTag(TAG);
		copy.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		copy.setYHeadRot(yaw);
		copy.setYBodyRot(yaw);
		return add(level, copy) ? copy : null;
	}

	/** A decoy or anything else he called up, gone in a puff. */
	static void pop(ServerLevel level, Entity entity) {
		MagicFx.blast(level, entity.position().add(0.0, 1.0, 0.0), 1.0F, DemonLord.BRUISE);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0F, 1.4F);
		LIVE.remove(entity.getUUID());
		entity.discard();
	}

	// ---- the guards and the riders --------------------------------------------------------------------------------------

	/** A guard of the floor at {@code at}, after {@code target}. */
	static @Nullable Mob guard(ServerLevel level, Vec3 at, @Nullable LivingEntity target) {
		Mob guard = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (guard == null) {
			return null;
		}
		arm(guard, Items.STONE_SWORD, GUARD_HEALTH);
		guard.setCustomName(Component.translatable("entity.jaymospowers.demon_guard"));
		guard.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		guard.setTarget(target);
		return add(level, guard) ? guard : null;
	}

	/** A rider on a bone horse at {@code at}, after {@code target}: the rider (the horse goes when he's done with). */
	static @Nullable Mob rider(ServerLevel level, Vec3 at, @Nullable LivingEntity target, List<UUID> horses) {
		Mob horse = EntityTypes.SKELETON_HORSE.create(level, EntitySpawnReason.MOB_SUMMONED);
		Mob rider = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (horse == null || rider == null) {
			return null;
		}
		if (horse instanceof AbstractHorse tame) {
			// (as a skeleton trap's: a tamed horse goes where its rider steers)
			tame.setTamed(true);
		}
		horse.addTag(TAG);
		horse.setPersistenceRequired();
		float yaw = level.getRandom().nextFloat() * 360.0F;
		horse.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		if (!add(level, horse)) {
			return null;
		}
		horses.add(horse.getUUID());
		arm(rider, Items.IRON_SWORD, RIDER_HEALTH);
		AttributeInstance knock = rider.getAttribute(Attributes.ATTACK_KNOCKBACK);
		if (knock != null) {
			knock.setBaseValue(RIDER_KNOCKBACK);
		}
		rider.setCustomName(Component.translatable("entity.jaymospowers.demon_rider"));
		rider.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		rider.setTarget(target);
		if (!rider.startRiding(horse, true, true) || !add(level, rider)) {
			pop(level, horse);
			horses.remove(horse.getUUID());
			return null;
		}
		return rider;
	}

	private static void arm(Mob mob, net.minecraft.world.item.Item weapon, double health) {
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		AttributeInstance max = mob.getAttribute(Attributes.MAX_HEALTH);
		if (max != null) {
			max.setBaseValue(health);
			mob.setHealth((float)health);
		}
		mob.addTag(TAG);
		mob.setPersistenceRequired();
	}

	private static boolean add(ServerLevel level, Entity entity) {
		LIVE.add(entity.getUUID());
		if (level.addFreshEntity(entity)) {
			return true;
		}
		LIVE.remove(entity.getUUID());
		return false;
	}

	/** Whatever of {@code ids} still stands, gone. */
	static void clear(ServerLevel level, List<UUID> ids) {
		for (UUID id : ids) {
			Entity entity = level.getEntity(id);
			if (entity != null && entity.isAlive()) {
				pop(level, entity);
			}
			LIVE.remove(id);
		}
		ids.clear();
	}

	/** Drops from {@code ids} whatever has died or gone; true if any still stands. */
	static boolean prune(ServerLevel level, List<UUID> ids) {
		ids.removeIf(id -> {
			Entity entity = level.getEntity(id);
			if (entity == null || !entity.isAlive()) {
				LIVE.remove(id);
				return true;
			}
			return false;
		});
		return !ids.isEmpty();
	}

	// ---- the staged bar ------------------------------------------------------------------------------------------------

	/**
	 * Tells {@code player}'s game, if it has Jaymo's Kingdoms, that {@code lord}'s bar is staged: {@code stage} from 0 of
	 * {@link #GEMS}, notched into {@code parts} (0: none); {@code announce} slides in the stage's banner.
	 */
	static void show(ServerPlayer player, DemonLord lord, int stage, int parts, boolean announce) {
		if (!looked) {
			looked = true;
			try {
				show = Class.forName("com.jaymoskingdoms.bosses.BossStages").getMethod("show", ServerPlayer.class, UUID.class, String.class,
					int.class, int.class, int.class, int.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				show = null;
			}
		}
		if (show == null) {
			return;
		}
		try {
			show.invoke(null, player, lord.getUUID(), BOSS, stage, GEMS, parts, DemonLord.HELLFIRE, announce);
		} catch (ReflectiveOperationException | RuntimeException e) {
			show = null;
		}
	}
}
