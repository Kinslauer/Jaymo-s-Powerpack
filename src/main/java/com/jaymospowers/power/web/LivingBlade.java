package com.jaymospowers.power.web;

import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * The living blade (Black Panther port, row B7; its picture is the Black Panther Mod's black sword icon, CC0 1.0; what it does is
 * ours): the {@link ReefKing}'s sword, dropped when the King goes down, and found nowhere else. A sword of the black symbiote
 * itself, still alive. Every life taken with it in hand <b>feeds</b> it ({@link #FED}, up to {@link #MAX_FED}), each feeding
 * {@link #PER_FED} more damage. Held in hand and unfed for {@link #HUNGRY_TICKS}, it grows dull by one feeding; with nothing left
 * to lose it <b>bites</b> the hand that holds it ({@link #BITE}) every {@link #BITE_EVERY} until it is fed again.
 * <p>
 * It can be <b>woken</b> (Andy's pick, 2026-12-30): held up (use), it drinks from whoever holds it, and if they haven't let go by the time
 * they're down to half a heart, it's awake for good. Then a blow held to the full throws a black cut that goes through whatever it
 * meets and splits the Reef King's plate.
 */
public final class LivingBlade {
	// ---- tuning ----
	/** Its blow and speed unfed (on top of a netherite sword's), the most it can be fed, and what each feeding adds. */
	static final float DAMAGE = 4.0F, SPEED = -2.4F;
	static final int MAX_FED = 6;
	static final double PER_FED = 1.0;
	/** Held unfed this long (ticks: five minutes), it dulls; with nothing to lose it bites this hard, this often. */
	static final long HUNGRY_TICKS = 6000L, BITE_EVERY = 1200L;
	static final float BITE = 2.0F;

	/** How fed it is, and when it last fed (game time). */
	public static DataComponentType<Integer> FED;
	public static DataComponentType<Long> FED_AT;

	/** Woken ({@link #drinks}): held up to it, it bites this often (ticks) for this much, down to half a heart and no further. */
	static final int DRINKS_EVERY = 8;
	static final float DRINKS = 1.5F, LEAVES = 1.0F;
	/** Its black cut, off a blow held to the full: how fast and far it goes (blocks a tick, ticks), how wide, what it does (and more for each feeding), and how long between two (ticks). */
	private static final double CUT_SPEED = 1.9, CUT_WIDE = 1.7;
	private static final int CUT_TICKS = 13, CUT_BETWEEN = 50;
	private static final float CUT_DAMAGE = 9.0F, CUT_FED = 1.0F;

	/** It has had all you had to give, and it's awake. */
	public static DataComponentType<Boolean> AWAKE;

	private static final class Cut {
		final ServerPlayer by;
		final Vec3 way;
		final float damage;
		final java.util.Set<Integer> struck = new java.util.HashSet<>();
		Vec3 at;
		int left = CUT_TICKS;

		Cut(ServerPlayer by, float damage) {
			this.by = by;
			this.way = by.getLookAngle().scale(CUT_SPEED);
			this.at = by.getEyePosition().add(0.0, -0.4, 0.0);
			this.damage = damage;
		}
	}

	private static final java.util.List<Cut> CUTS = new java.util.ArrayList<>();

	private LivingBlade() {
	}

	static Item register() {
		FED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("living_blade_fed"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		FED_AT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("living_blade_fed_at"),
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
		AWAKE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("living_blade_awake"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		com.jaymospowers.fight.Hold.FULLY.add(LivingBlade::cut);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> CUTS.clear());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("living_blade"));
		Item blade = Registry.register(BuiltInRegistries.ITEM, key, new BladeItem(new Item.Properties().setId(key)
			.sword(ToolMaterial.NETHERITE, DAMAGE, SPEED).rarity(Rarity.EPIC).fireResistant()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof LivingEntity killer && killer != entity) {
				ItemStack held = killer.getMainHandItem();
				if (held.is(blade)) {
					feed(killer, held);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(LivingBlade::tick);
		return blade;
	}

	/** It takes a life: fed by one, keener, and no longer hungry. */
	static void feed(LivingEntity holder, ItemStack stack) {
		int fed = Math.min(MAX_FED, stack.getOrDefault(FED, 0) + 1);
		set(stack, fed);
		stack.set(FED_AT, holder.level().getGameTime());
		holder.level().playSound(null, holder.getX(), holder.getY() + 1.0, holder.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8F, 1.4F);
	}

	/** Sets how fed it is, and its blow with it. */
	static void set(ItemStack stack, int fed) {
		stack.set(FED, fed);
		double damage = ToolMaterial.NETHERITE.attackDamageBonus() + DAMAGE + fed * PER_FED;
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
			.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.MAINHAND)
			.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, SPEED, AttributeModifier.Operation.ADD_VALUE),
				EquipmentSlotGroup.MAINHAND)
			.build());
	}

	/** Once a second: a hungry blade in hand dulls, then bites. */
	private static void tick(MinecraftServer server) {
		CUTS.removeIf(cut -> !flies(cut));
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack held = player.getMainHandItem();
			// (it never turns on whoever it answers to)
			if (!held.is(ReefWorld.LIVING_BLADE) || ReefCrown.has(player) || !player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			long now = player.level().getGameTime();
			if (!held.has(FED_AT)) {
				held.set(FED_AT, now);
				continue;
			}
			if (now - held.getOrDefault(FED_AT, now) < HUNGRY_TICKS) {
				continue;
			}
			int fed = held.getOrDefault(FED, 0);
			if (fed > 0) {
				set(held, fed - 1);
				held.set(FED_AT, now);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.living_blade.dull").withStyle(ChatFormatting.DARK_GRAY));
			} else {
				held.set(FED_AT, now - HUNGRY_TICKS + BITE_EVERY);
				player.hurtServer(player.level(), player.damageSources().magic(), BITE);
				player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 0.6F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.living_blade.bite").withStyle(ChatFormatting.DARK_RED));
			}
		}
	}

	/** Held up to it: a bite, and at half a heart, if they still haven't let go, it wakes. */
	static void drinks(ServerPlayer player, ItemStack blade) {
		ServerLevel level = player.level();
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.4, 0.0);
		if (player.getHealth() <= LEAVES + 0.01F) {
			blade.set(AWAKE, true);
			set(blade, MAX_FED);
			blade.set(FED_AT, level.getGameTime());
			player.stopUsingItem();
			player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 160, 2, false, false));
			MagicFx.ring(level, hand, 4.0F, 0xD91622);
			MagicFx.blast(level, hand, 2.6F, 0x16121C);
			level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.WARDEN_ROAR, SoundSource.PLAYERS, 1.6F, 1.5F);
			com.jaymospowers.core.Shakes.around(level, hand, 12.0, 0.9F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.living_blade.awake").withStyle(ChatFormatting.DARK_RED));
			return;
		}
		// (it's their own life it's drawing: no armour keeps it out, and it never takes the last of it)
		player.setHealth(Math.max(LEAVES, player.getHealth() - DRINKS));
		level.sendParticles(MagicFx.wisp(0xD91622, 1.0F), hand.x, hand.y, hand.z, 6, 0.15, 0.15, 0.15, 0.02);
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 0.7F, 1.3F + 0.02F * player.getHealth());
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 1.3F);
		com.jaymospowers.core.Shakes.send(player, 0.35F);
	}

	/** A blow held to the full, let go with a woken blade in hand: the black goes out of it. */
	static void cut(ServerPlayer player) {
		ItemStack blade = player.getMainHandItem();
		if (!blade.is(ReefWorld.LIVING_BLADE) || !blade.getOrDefault(AWAKE, false) || player.getCooldowns().isOnCooldown(blade)) {
			return;
		}
		player.getCooldowns().addCooldown(blade, CUT_BETWEEN);
		CUTS.add(new Cut(player, CUT_DAMAGE + CUT_FED * blade.getOrDefault(FED, 0)));
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.2F, 1.8F);
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.6F, 0.5F);
	}

	/** One tick of a cut's flight; false when it's spent. */
	private static boolean flies(Cut cut) {
		if (!cut.by.isAlive() || cut.by.isRemoved() || --cut.left < 0) {
			return false;
		}
		ServerLevel level = cut.by.level();
		Vec3 from = cut.at, to = from.add(cut.way), side = new Vec3(-cut.way.z, 0.0, cut.way.x).normalize();
		net.minecraft.world.phys.HitResult wall = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, cut.by));
		cut.at = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? to : wall.getLocation();
		Vec3 ahead = cut.way.normalize();
		MagicFx.swing(level, cut.at.subtract(ahead.scale(1.4)), ahead, side.add(0.0, 0.5, 0.0).normalize(), CUT_WIDE, 130.0, 0.8F, 0x16121C, 4);
		MagicFx.swing(level, cut.at.subtract(ahead.scale(1.2)), ahead, side.add(0.0, 0.5, 0.0).normalize(), CUT_WIDE, 130.0, 0.2F, 0xD91622, 4);
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(from, cut.at).inflate(CUT_WIDE), body -> body != cut.by && body.isAlive() && !body.isSpectator() && body != cut.by.getVehicle())) {
			if (!cut.struck.add(body.getId()) || body instanceof net.minecraft.world.entity.player.Player other && !cut.by.canHarmPlayer(other)) {
				continue;
			}
			if (body instanceof net.minecraft.world.entity.Mob king && ReefKing.is(king)) {
				ReefKing.split(level, king);
			}
			body.hurtServer(level, level.damageSources().playerAttack(cut.by), cut.damage);
		}
		return wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	/** The blade: how fed it is under its name. */
	static final class BladeItem extends Item {
		BladeItem(Item.Properties properties) {
			super(properties);
		}

		/** Raised by whoever has the Reef King's place: it calls, or sets free ({@link ReefCrown}). In anybody else's hand it does nothing. */
		@Override
		public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
			if (!ReefCrown.has(player)) {
				if (player.getItemInHand(hand).getOrDefault(AWAKE, false) || hand != net.minecraft.world.InteractionHand.MAIN_HAND) {
					return net.minecraft.world.InteractionResult.PASS;
				}
				// (held up to it, it drinks, till they let go or it's had enough)
				player.startUsingItem(hand);
				return net.minecraft.world.InteractionResult.CONSUME;
			}
			if (player instanceof ServerPlayer server) {
				ReefCrown.raise(server, player.getItemInHand(hand));
			}
			return net.minecraft.world.InteractionResult.SUCCESS;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return 72_000;
		}

		@Override
		public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
			return net.minecraft.world.item.ItemUseAnimation.BOW;
		}

		@Override
		public void onUseTick(net.minecraft.world.level.Level level, LivingEntity user, ItemStack stack, int remaining) {
			if (user instanceof ServerPlayer player && (this.getUseDuration(stack, user) - remaining) % DRINKS_EVERY == DRINKS_EVERY - 1) {
				drinks(player, stack);
			}
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.living_blade.desc").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable(stack.getOrDefault(AWAKE, false) ? "item.jaymospowers.living_blade.awake" : "item.jaymospowers.living_blade.asleep").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("item.jaymospowers.living_blade.fed", stack.getOrDefault(FED, 0), MAX_FED).withStyle(ChatFormatting.DARK_RED));
		}
	}
}
