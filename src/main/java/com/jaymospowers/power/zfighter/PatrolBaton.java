package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * The Patrol's baton (Andy's pick, 2026-12-29: Rookies and Officers "have no powers, carry a baton that stuns"). A blow with it stuns whoever it lands
 * on, small or large, and then its head needs a moment to charge again. The Patrol's own without a gift fight with it ({@link #fight}); a player is
 * given theirs as they're sworn in.
 */
public final class PatrolBaton extends Item {
	// ---- tuning ----
	/** How long a blow stuns, how long it slows a player instead, and how long till it does so again (ticks). */
	private static final int STUNS = 40, SLOWS = 50, CHARGES = 100;
	private static final double DAMAGE = 4.0, SPEED = -2.2;
	/** One of the Patrol: how often he swings, how far he reaches, and one blow in this many stuns. */
	private static final int SWINGS = 18, ONE_IN = 4;
	private static final double REACH = 2.4;
	/** What he won't bring a player under: they're brought in, not killed (health). */
	private static final float SPARES = 6.0F;

	public static Item ITEM;

	private PatrolBaton(Properties properties) {
		super(properties);
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("patrol_baton"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new PatrolBaton(new Item.Properties().setId(key).stacksTo(1)
			.component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.patrol_baton.desc").withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))))
			.attributes(ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, SPEED, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build())));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(ITEM));
	}

	@Override
	public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.hurtEnemy(stack, target, attacker);
		if (attacker instanceof Player player && target.level() instanceof ServerLevel level && target.isAlive() && !player.getCooldowns().isOnCooldown(stack)) {
			stuns(level, target);
			player.getCooldowns().addCooldown(stack, CHARGES);
		}
	}

	/** The head goes off against {@code target}: they stand where they are for a moment (a player is slowed instead). */
	static void stuns(ServerLevel level, LivingEntity target) {
		if (target instanceof Player) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOWS, 3));
		} else {
			DarktideStatus.stun(target, STUNS);
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY(0.7), target.getZ(), 18, target.getBbWidth() * 0.4, target.getBbHeight() * 0.25, target.getBbWidth() * 0.4, 0.3);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 1.7F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	/** {@code man}, one of the Patrol with no gift, closes on {@code foe} and lays into them with his baton for {@code damage} a blow. */
	static void fight(ServerLevel level, PathfinderMob man, LivingEntity foe, float damage) {
		man.setTarget(foe);
		man.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (man.distanceTo(foe) > REACH + foe.getBbWidth() * 0.5) {
			man.getNavigation().moveTo(foe, 1.15);
			return;
		}
		man.getNavigation().stop();
		// (he thinks every ZFighterPatrol.THINK_EVERY ticks: a blow every other time)
		if ((level.getGameTime() / ZFighterPatrol.THINK_EVERY + man.getId()) % (SWINGS / ZFighterPatrol.THINK_EVERY + 1) != 0 || !man.hasLineOfSight(foe)
			|| foe instanceof Player && foe.getHealth() - damage < SPARES) {
			return;
		}
		man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (foe.hurtServer(level, level.damageSources().mobAttack(man), damage) && man.getRandom().nextInt(ONE_IN) == 0) {
			stuns(level, foe);
		}
	}
}
