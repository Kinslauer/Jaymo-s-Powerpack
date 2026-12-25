package com.jaymospowers.armory;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Morning Star, from the Gritshell mod (MIT; art by Rofoo, code by Monkey_Biznec, sounds by Kerdo:
 * licenses/gritshell): a spiked ball of gritshell core on a chain, forged at the Tinker's Anvil from the Morning Star Core
 * (Jaymo's Kingdoms), an iron chain and a tool handle ({@code ToolBuilds}).
 * <ul>
 * <li>It is a ball flail ({@link Lash}): its left click winds the ball up and swings it or jabs, the chain and ball
 * hanging and swinging off the handle as every flail's do.</li>
 * <li>Andy (2026-12-17): "we raise guard with F, right click should be the whirl, or for the morning star it's knock
 * down". So its right click is not the whirl but the <b>knock-down</b> ({@link #knockDown}): one heavy blow at what is
 * in front of you that beats down a raised shield and puts it on the ground ({@code Tripped.knockDown}).</li>
 * <li>Its blows are the mod's: half-strength or so ({@link #WEAK_LEAST}-{@link #WEAK_MOST}) unless built up by holding
 * a shield up ({@link FlailBuildUp}), then {@link FlailBuildUp#STRONG_LEAST}-{@link FlailBuildUp#STRONG_MOST}.</li>
 * <li>Its Scaring is built in (Andy's pick; the mod's enchantment): in the off hand with a shield in the main hand,
 * right click bangs it on the shield and the weaker monsters near run from you ({@link #scare}).</li>
 * </ul>
 */
public final class MorningStarItem extends Item {
	/** The knock-down: its reach (blocks), how wide in front (degrees), the guard it beats down (seconds), down for (ticks), and the wait after. */
	static final double KNOCK_REACH = 3.5, KNOCK_ANGLE = 50.0;
	static final float GUARD_DOWN_SECONDS = 5.0F;
	static final int KNOCK_COOLDOWN = 60, KNOCKDOWN = 40;
	/** An unbuilt blow's share of its damage (the mod's 0.5-0.75), and a shield's share of that (the mod's half). */
	static final float WEAK_LEAST = 0.5F, WEAK_MOST = 0.75F, SHIELDED = 0.5F;
	/** The shield bang: how far it carries, how tough a monster it frightens (the mod's max health x (1 + armour / 5)), for how long, and the wait (the mod's at level I). */
	static final double SCARE_RANGE = 15.0, SCARE_TOUGHEST = 100.0;
	static final int SCARE_TICKS = 60, SCARE_COOLDOWN = 170, SCARE_WEAR = 3;

	public MorningStarItem(Properties properties) {
		super(properties);
	}

	public static boolean is(ItemStack stack) {
		return stack.getItem() instanceof MorningStarItem;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack star = player.getItemInHand(hand);
		if (player.getCooldowns().isOnCooldown(star)) {
			return InteractionResult.FAIL;
		}
		if (hand == InteractionHand.OFF_HAND) {
			ItemStack shield = player.getMainHandItem();
			if (!shield.has(DataComponents.BLOCKS_ATTACKS) || shield.has(DataComponents.WEAPON) || player.getCooldowns().isOnCooldown(shield)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				scare(server, star, shield);
			}
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer server) {
			knockDown(server, star);
		}
		player.swing(hand, SwingAnimation.DEFAULT, true);
		return InteractionResult.SUCCESS;
	}

	/** The right click: a heavy blow at the nearest foe in front that beats its guard down and puts it on the ground. */
	static void knockDown(ServerPlayer player, ItemStack star) {
		ServerLevel level = player.level();
		player.getCooldowns().addCooldown(star, KNOCK_COOLDOWN);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), MorningStars.CHAIN, SoundSource.PLAYERS, 1.0F, 0.8F + player.getRandom().nextFloat() * 0.2F);
		LivingEntity target = inFront(player);
		if (target == null) {
			return;
		}
		boolean guarded = target.isUsingItem() && target.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
		if (guarded) {
			ItemStack guard = target.getUseItem();
			net.minecraft.world.item.component.BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
			if (blocks != null) {
				blocks.disable(level, target, GUARD_DOWN_SECONDS, guard);
			}
			target.stopUsingItem();
		}
		float damage = (float) Math.max(2.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
		target.hurtServer(level, level.damageSources().playerAttack(player), damage);
		com.jaymospowers.core.wounds.Tripped.knockDown(target, KNOCKDOWN);
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), MorningStars.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, guarded ? 0.7F : 1.0F);
		if (guarded) {
			level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		star.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
	}

	private static @Nullable LivingEntity inFront(ServerPlayer player) {
		Vec3 eye = player.getEyePosition(), look = player.getViewVector(1.0F);
		double cos = Math.cos(Math.toRadians(KNOCK_ANGLE));
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(KNOCK_REACH),
			e -> Lash.struck(player, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double dist = to.length();
			if (dist > KNOCK_REACH + e.getBbWidth() / 2.0 || dist > 1.0E-4 && to.normalize().dot(look) < cos || !player.hasLineOfSight(e)) {
				continue;
			}
			if (dist < bestDist) {
				best = e;
				bestDist = dist;
			}
		}
		return best;
	}

	/** The shield bang: the weaker monsters near run from {@code player} for a while. */
	static void scare(ServerPlayer player, ItemStack star, ItemStack shield) {
		ServerLevel level = player.level();
		player.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.2F, 0.7F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), MorningStars.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		player.getCooldowns().addCooldown(star, SCARE_COOLDOWN);
		player.getCooldowns().addCooldown(shield, SCARE_COOLDOWN);
		star.hurtAndBreak(SCARE_WEAR, player, EquipmentSlot.OFFHAND);
		shield.hurtAndBreak(SCARE_WEAR, player, EquipmentSlot.MAINHAND);
		long until = level.getGameTime() + SCARE_TICKS;
		AABB around = player.getBoundingBox().inflate(SCARE_RANGE);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, around, m -> m instanceof Enemy && m.isAlive())) {
			if (mob.distanceTo(player) > SCARE_RANGE) {
				continue;
			}
			double tough = mob.getMaxHealth() * (1.0 + mob.getArmorValue() / 5.0);
			if (tough <= SCARE_TOUGHEST) {
				com.jaymospowers.power.web.WebFear.scare(mob, player, until);
				if (mob.getTarget() == player) {
					mob.setTarget(null);
				}
			}
		}
	}

	/** An unbuilt Morning Star blow's share (0.5-0.75), halved again on a raised shield. */
	static float weak(Player player, LivingEntity victim) {
		float share = Mth.lerp(player.getRandom().nextFloat(), WEAK_LEAST, WEAK_MOST);
		return victim.isBlocking() ? share * SHIELDED : share;
	}
}
