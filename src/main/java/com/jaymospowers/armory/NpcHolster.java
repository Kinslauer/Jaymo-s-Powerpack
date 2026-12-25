package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * NPCs draw and holster their weapons as a player does (Andy, 2026-12-01: "NPCs should holster and unholster their weapons
 * the same way we can. giving a visual indicator of when they are aggrod"). Any armed mob (a guard, a raider, a villager
 * with a blade, a skeleton with its bow, a piglin with its sword) that has nobody to fight carries its weapon holstered: at
 * its home on the body ({@link BodyWeapons}: a blade at the hip, a bow, gun or spear on the back, a shield over them), its
 * hands empty. The moment it is set on someone, turns aggressive or is hurt, it draws (a reach for the weapon and a sweep
 * out, {@code client/armory/NpcHolsterClient}, with a ring of steel for a blade); once it has had nobody to fight for
 * {@link #CALM_TICKS}, it puts it away again with the leather sound of a player's tool belt.
 * <p>It is only the look: the weapon stays in the mob's hand on the server, so every goal, brain and mod that asks what it
 * holds still sees it, and nothing is moved, made or lost. The server decides ({@link #SHEATHED}, synced to everyone); the
 * client hides the hand's item and hangs it at its home. Bodies the game doesn't draw as a humanoid (illagers) keep theirs
 * in hand as before. Tools are never put away (a farmer's hoe, a miner's pick), nor the axe of one that works with it
 * ({@link #WORKING_TAG}, given by Jaymo's Kingdoms to its working folk), nor a polearm, which a guard already holds at
 * attention while calm and levels when roused ({@code AttentionPose}).
 */
public final class NpcHolster {
	// ===== the knobs ================================================================================================
	/** How often (ticks) a mob is looked at, and how long (ticks) with nobody to fight before it puts its weapon away. */
	static final int CHECK_EVERY = 5, CALM_TICKS = 120;
	/** How long (ticks) a mob just spawned or loaded is left as it was, so other mods have marked it first ({@link #WORKING_TAG}). */
	static final int SETTLE_TICKS = 40;
	/** The draw's and the holstering's loudness. */
	static final float DRAW_VOLUME = 0.45F, HOLSTER_VOLUME = 0.5F;
	// ================================================================================================================

	/** On a mob: its weapon is holstered (present) rather than drawn. Saved, synced to everyone. */
	public static final AttachmentType<Boolean> SHEATHED = AttachmentRegistry.create(JaymosPowers.id("npc_holstered"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** On a mob (server only, not saved): the game time it last had someone to fight. */
	static final AttachmentType<Long> ROUSED = AttachmentRegistry.create(JaymosPowers.id("npc_roused"));
	/**
	 * On a mob (server only, not saved): the tick ({@code tickCount}) it put its weapon away of its own accord to greet
	 * someone ({@link #standDown}); a blow given or taken before then no longer keeps it drawn.
	 */
	static final AttachmentType<Integer> STOOD_DOWN = AttachmentRegistry.create(JaymosPowers.id("npc_stood_down"));
	/** {@link #standDown}'s answers: nothing was drawn; it has just put its weapon away; it keeps it drawn. */
	public static final int NOTHING_DRAWN = 0, PUT_AWAY = 1, KEPT_DRAWN = 2;
	/** On a mob whose axe is a working tool (a woodcutter's): it is never holstered. */
	public static final String WORKING_TAG = "jaymospowers.working_hands";

	/** The ring of steel a player's draw makes ({@code ArmedPose}). */
	private static final SoundEvent DRAW_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("armed.draw"));

	private NpcHolster() {
	}

	/** Whether {@code body}'s weapons are holstered just now (client and server). */
	public static boolean sheathed(LivingEntity body) {
		return body.hasAttached(SHEATHED);
	}

	/** Whether {@code stack}, held by {@code mob}, is put away when it's calm: a weapon or shield with a home on the body. */
	public static boolean holsters(LivingEntity mob, ItemStack stack) {
		BodyWeapons.Kind kind = BodyWeapons.kind(stack);
		return kind != null && kind != BodyWeapons.Kind.TOOL && !(kind == BodyWeapons.Kind.AXE && mob.entityTags().contains(WORKING_TAG))
			// (a polearm stands at attention in the hand, and is levelled when roused: AttentionPose)
			&& com.jaymospowers.gear.WeaponKind.carry(stack) != com.jaymospowers.gear.WeaponKind.Carry.POLE;
	}

	/** Whether {@code body} has a weapon out in its hands just now: one it would holster ({@link #holsters}), not put away. */
	public static boolean drawn(LivingEntity body) {
		return !sheathed(body) && (holsters(body, body.getMainHandItem()) || holsters(body, body.getOffhandItem()));
	}

	/**
	 * Andy, 2026-12-07: "guards should holster their weapons before introductions ... if they keep it out, they'll wave,
	 * salute or otherwise acknowledge". {@code mob} is about to take someone's hand: if its weapon is out only because of a
	 * fight now over (blows given or taken lately), it puts it away now, with the holstering's sound ({@link #PUT_AWAY}); if
	 * it still has someone to fight (a live target, its aggressive pose) it keeps it drawn ({@link #KEPT_DRAWN}). Server only.
	 */
	public static int standDown(Mob mob) {
		if (mob.level().isClientSide() || !drawn(mob)) {
			return NOTHING_DRAWN;
		}
		LivingEntity target = target(mob);
		if (target != null && target.isAlive() || mob.isAggressive()) {
			return KEPT_DRAWN;
		}
		mob.setAttached(STOOD_DOWN, mob.tickCount);
		mob.setAttached(ROUSED, mob.level().getGameTime() - CALM_TICKS);
		mob.setAttached(SHEATHED, true);
		mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), source(mob), HOLSTER_VOLUME, 1.0F);
		return PUT_AWAY;
	}

	/** From {@code NpcHolsterMobMixin}, as every mob's aiStep ends. */
	public static void tick(Mob mob) {
		if ((mob.tickCount + mob.getId()) % CHECK_EVERY != 0 || mob.tickCount < SETTLE_TICKS || mob.level().isClientSide() || !mob.isAlive()
			|| com.jaymospowers.core.wounds.Downed.isDowned(mob)) {
			return;
		}
		boolean main = holsters(mob, mob.getMainHandItem()), off = holsters(mob, mob.getOffhandItem());
		if (!main && !off) {
			// (nothing to put away: whatever comes to hand next starts drawn)
			if (sheathed(mob)) {
				mob.removeAttached(SHEATHED);
			}
			if (mob.hasAttached(ROUSED)) {
				mob.removeAttached(ROUSED);
			}
			return;
		}
		long now = mob.level().getGameTime();
		if (roused(mob)) {
			mob.setAttached(ROUSED, now);
			if (sheathed(mob)) {
				mob.removeAttached(SHEATHED);
				ItemStack drawn = main ? mob.getMainHandItem() : mob.getOffhandItem();
				BodyWeapons.Kind kind = BodyWeapons.kind(drawn);
				boolean blade = kind == BodyWeapons.Kind.BLADE || kind == BodyWeapons.Kind.AXE;
				mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(),
					blade ? DRAW_SOUND : SoundEvents.ARMOR_EQUIP_GENERIC.value(), source(mob), DRAW_VOLUME,
					(blade ? 1.15F : 1.1F) + (mob.getRandom().nextFloat() - 0.5F) * 0.1F);
			}
			return;
		}
		if (sheathed(mob)) {
			return;
		}
		Long roused = mob.getAttached(ROUSED);
		if (roused == null) {
			// first seen calm (just spawned, or just loaded): it was carrying it put away all along
			mob.setAttached(SHEATHED, true);
		} else if (now - roused >= CALM_TICKS || now < roused) {
			mob.setAttached(SHEATHED, true);
			mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), source(mob),
				HOLSTER_VOLUME, 1.0F);
		}
	}

	/** Whether {@code mob} has someone to fight: a target (its goals' or its brain's), its aggressive pose, or a blow given or taken lately. */
	static boolean roused(Mob mob) {
		LivingEntity target = target(mob);
		if (target != null && target.isAlive() || mob.isAggressive()) {
			return true;
		}
		// (put away to greet someone: the blows before it don't draw it again, only new ones: standDown)
		Integer stoodDown = mob.getAttached(STOOD_DOWN);
		int since = stoodDown == null || stoodDown > mob.tickCount ? Integer.MIN_VALUE : stoodDown;
		if (mob.getLastHurtByMob() != null && mob.getLastHurtByMobTimestamp() > since && mob.tickCount - mob.getLastHurtByMobTimestamp() < CALM_TICKS) {
			return true;
		}
		return mob.getLastHurtMobTimestamp() > 0 && mob.getLastHurtMobTimestamp() > since && mob.tickCount - mob.getLastHurtMobTimestamp() < CALM_TICKS;
	}

	/** {@code mob}'s goal target, else its brain's attack target (only asked of a brain that keeps one). */
	private static @Nullable LivingEntity target(Mob mob) {
		LivingEntity target = mob.getTarget();
		if (target != null) {
			return target;
		}
		return mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
			? mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) : null;
	}

	private static SoundSource source(Mob mob) {
		return mob instanceof Enemy ? SoundSource.HOSTILE : SoundSource.NEUTRAL;
	}
}
