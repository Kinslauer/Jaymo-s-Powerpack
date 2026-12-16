package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.level.Level;
import com.mojang.serialization.Codec;

/**
 * Soulslike relic arms (their WeaponRegistry), with the old mod's stats and moves: the three Translucent weapons, the
 * Hellforge Blade, Dragonbane, Featherlight, and Skofnung with its stone.
 */
public final class RelicArms {
	/** A Translucent weapon hidden from sight (its item model's condition). */
	public static DataComponentType<Unit> INVISIBLE;
	/** Skofnung's sharpened strikes left (and its sharpened look while any are). */
	public static DataComponentType<Integer> SHARPENED;
	static final int SHARPENED_STRIKES = 16;

	public static Item TRANSLUCENT_SWORD, TRANSLUCENT_GLAIVE, TRANSLUCENT_DOUBLE_GREATSWORD, HELLFORGE_BLADE, DRAGONBANE, FEATHERLIGHT, SKOFNUNG,
		SKOFNUNG_STONE;

	private RelicArms() {
	}

	static void init() {
		INVISIBLE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("souls_invisible"),
			DataComponentType.<Unit>builder().persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC).build());
		SHARPENED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("souls_sharpened"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(1, SHARPENED_STRIKES)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		TRANSLUCENT_SWORD = translucent("translucent_sword", 6, 1.6F);
		TRANSLUCENT_GLAIVE = translucent("translucent_glaive", 7, 1.4F);
		TRANSLUCENT_DOUBLE_GREATSWORD = translucent("translucent_double_greatsword", 8, 1.2F);
		HELLFORGE_BLADE = weapon("hellforge_blade", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 9, 1.6F, false, true, new SoulsWeapon.Moves()
			.bonus((p, s, t) -> p.getCooldowns().isOnCooldown(s) ? 0.0F : SoulsLevel.scaled(s, 21.0F, 3.0F)).hit(RelicArms::doom)
			.tip("doom", 2));
		DRAGONBANE = weapon("dragonbane", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 9, 1.6F, false, true, new SoulsWeapon.Moves()
			.bonus((p, s, t) -> t.getType() == net.minecraft.world.entity.EntityTypes.ENDER_DRAGON ? SoulsLevel.scaled(s, 20.0F, 5.0F) : 0.0F)
			.hit(RelicArms::chainLightning).tip("dragons_scourge", 1).tip("chain_lightning", 1));
		FEATHERLIGHT = weapon("featherlight", Rarity.RARE, SoulsArms.MOONSTONE_OR_VERGLAS, 8, 1.6F, true, true, new SoulsWeapon.Moves()
			.hit(BossArms::ultraHeavy).tip("ultra_heavy", 2).tip("featherlight", 1));
		SKOFNUNG = weapon("skofnung", Rarity.EPIC, SoulsArms.MOONSTONE_OR_VERGLAS, 8, 1.6F, false, true, new SoulsWeapon.Moves()
			.bonus((p, s, t) -> s.has(SHARPENED) ? SoulsLevel.scaled(s, 2.0F, 0.6F) : 0.0F).hit(RelicArms::skofnungStrike)
			.tip("no_healing", 1).tip("sharpened", 2));
		SKOFNUNG_STONE = Soulslike.item("skofnung_stone", SkofnungStone::new, p -> p.durability(20).rarity(Rarity.EPIC));
	}

	private static Item translucent(String id, int damage, float speed) {
		return weapon(id, Rarity.RARE, DarkArms.LOST_SOUL, damage, speed, false, false, new SoulsWeapon.Moves().use(RelicArms::fade)
			.tip("translucent", 1));
	}

	private static Item weapon(String id, Rarity rarity, ToolMaterial material, int damage, float speed, boolean ultraHeavy, boolean fireproof,
		SoulsWeapon.Moves moves) {
		return SoulsLevel.melee(Soulslike.item(id, p -> new SoulsWeapon(p, moves), p -> {
			Item.Properties q = p.sword(material, damage, speed - SoulsArms.BASE_SPEED).rarity(rarity);
			if (fireproof) {
				q = q.fireResistant();
			}
			return ultraHeavy ? q.component(DataComponents.WEAPON, new Weapon(1, BossArms.ULTRA_HEAVY_SHIELD)) : q;
		}));
	}

	/** Translucent (use): the blade fades from sight, or comes back. */
	static boolean fade(ServerPlayer player, ItemStack stack) {
		if (stack.has(INVISIBLE)) {
			stack.remove(INVISIBLE);
		} else {
			stack.set(INVISIBLE, Unit.INSTANCE);
		}
		player.getCooldowns().addCooldown(stack, 20);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 0.75F);
		return true;
	}

	/**
	 * Doom: its first strike after a rest strikes for 21 more (+3 a level); then it rests 15 s (less a level, and far less
	 * in the Nether).
	 */
	static void doom(ServerPlayer player, ItemStack stack, LivingEntity target) {
		if (player.getCooldowns().isOnCooldown(stack)) {
			return;
		}
		int ticks = 300 - 40 * SoulsLevel.of(stack);
		if (player.level().dimension() == Level.NETHER) {
			ticks = (int) (ticks * 0.4F);
		}
		player.getCooldowns().addCooldown(stack, Math.max(100, ticks));
		if (player.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.LAVA, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 12, 0.3, 0.3, 0.3, 0.0);
		}
	}

	/** Chain Lightning: a strike leaps to every other foe within 2.5 blocks (+1.3 a level), 6 damage (+4 a level). */
	static void chainLightning(ServerPlayer player, ItemStack stack, LivingEntity target) {
		int lvl = SoulsLevel.of(stack);
		chain(player, target, 2.5 + 1.3 * lvl, 6.0F + 4.0F * lvl);
	}

	/** Lightning from {@code target} to every other foe of {@code player}'s within {@code range}, {@code damage} each. */
	static void chain(ServerPlayer player, LivingEntity target, double range, float damage) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		for (LivingEntity next : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(range),
			e -> e != target && e != player && e.isAlive() && !e.isAlliedTo(player) && !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)))) {
			next.hurtServer(level, level.damageSources().indirectMagic(player, player), damage);
			double dx = next.getX() - target.getX(), dy = next.getY(0.5) - target.getY(0.5), dz = next.getZ() - target.getZ();
			for (int i = 0; i <= 8; i++) {
				double f = i / 8.0;
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX() + dx * f, target.getY(0.5) + dy * f, target.getZ() + dz * f, 1, 0.05, 0.05,
					0.05, 0.0);
			}
			level.playSound(null, next.getX(), next.getY(), next.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.5F, 1.6F);
		}
	}

	/**
	 * Skofnung's strikes: the foe can't heal for 5 s (+2 s a level; Powers' Unhealing, as their Disable Heal), and while
	 * sharpened by its stone, harder strikes that bleed (Powers' wounds), one fewer each time.
	 */
	static void skofnungStrike(ServerPlayer player, ItemStack stack, LivingEntity target) {
		if (com.jaymospowers.alchemy.bomb.BombStatus.UNHEALING != null) {
			target.addEffect(new MobEffectInstance(com.jaymospowers.alchemy.bomb.BombStatus.UNHEALING, 100 + 40 * SoulsLevel.of(stack), 0), player);
		}
		Integer left = stack.get(SHARPENED);
		if (left == null) {
			return;
		}
		Bleeding.openStruck(target, BodyPart.BODY, false);
		if (left <= 1) {
			stack.remove(SHARPENED);
		} else {
			stack.set(SHARPENED, left - 1);
		}
	}

	/** Skofnung's stone: hones a dull Skofnung in either hand back to its edge; else it cleanses you of harmful effects. */
	static final class SkofnungStone extends Item {
		SkofnungStone(Properties properties) {
			super(properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display,
			java.util.function.Consumer<net.minecraft.network.chat.Component> builder, net.minecraft.world.item.TooltipFlag flag) {
			builder.accept(net.minecraft.network.chat.Component.translatable("tooltip.jaymospowers.skofnung_stone.hint")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stone = player.getItemInHand(hand);
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			for (InteractionHand other : InteractionHand.values()) {
				ItemStack sword = player.getItemInHand(other);
				if (sword.is(SKOFNUNG) && !sword.has(SHARPENED)) {
					sword.set(SHARPENED, SHARPENED_STRIKES);
					stone.hurtAndBreak(1, server, hand);
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.5F, 1.0F);
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 0.5F, 1.0F);
					return InteractionResult.SUCCESS;
				}
			}
			List<Holder<MobEffect>> harmful = new ArrayList<>();
			for (MobEffectInstance effect : player.getActiveEffects()) {
				if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
					harmful.add(effect.getEffect());
				}
			}
			if (harmful.isEmpty()) {
				return InteractionResult.FAIL;
			}
			harmful.forEach(player::removeEffect);
			stone.hurtAndBreak(1, server, hand);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.4F);
			return InteractionResult.SUCCESS;
		}
	}
}
