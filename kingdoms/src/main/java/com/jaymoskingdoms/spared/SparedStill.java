package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Still: the one thing that silences a gift till it's cured. There's only the one, it can't be made, and whoever takes it from under the
 * line has it. Held up at somebody ({@link #AIMS} ticks, in plain sight) it goes off along the look; then it's quiet for a good while.
 */
public final class SparedStill extends Item {
	// ---- tuning ----
	/** How long it's held up (ticks), how far it reaches (blocks), and how long before it can be used again (ticks). */
	static final int AIMS = 30;
	private static final double REACH = 16.0, WIDE = 0.35;
	private static final int REST = 20 * 60 * 10;
	private static final int PALE = 0xDCE4EA;

	public static Item ITEM;

	private SparedStill(Item.Properties properties) {
		super(properties);
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("spared_still"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new SparedStill(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ITEM));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return AIMS;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.BOW;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
		if (level instanceof ServerLevel server && left % 4 == 0) {
			Vec3 from = user.getEyePosition();
			line(server, from, end(server, user, from), left < AIMS / 3);
		}
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
		if (level instanceof ServerLevel server && user instanceof ServerPlayer player) {
			LivingEntity hit = fire(server, player, end(server, player, player.getEyePosition()), WIDE);
			if (hit != null) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared.stilled", hit.getDisplayName()).withStyle(ChatFormatting.GRAY));
			}
			if (!player.isCreative()) {
				// (a miss doesn't use it up, only the moment)
				player.getCooldowns().addCooldown(stack, hit != null ? REST : 40);
			}
		}
		return stack;
	}

	private static Vec3 end(ServerLevel level, LivingEntity user, Vec3 from) {
		return level.clip(new ClipContext(from, from.add(user.getLookAngle().scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user)).getLocation();
	}

	/** Where it's about to go. */
	static void line(ServerLevel level, Vec3 from, Vec3 to, boolean sure) {
		Vec3 way = to.subtract(from);
		double far = way.length();
		DustParticleOptions dot = new DustParticleOptions(PALE, sure ? 1.1F : 0.6F);
		for (double d = 1.0; d < far; d += sure ? 0.6 : 1.4) {
			Vec3 p = from.add(way.scale(d / far));
			level.sendParticles(dot, p.x, p.y - 0.15, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** It goes off from {@code by} towards {@code to}. Whoever's silenced by it: the first with anything to silence within {@code wide} of the line. */
	static @Nullable LivingEntity fire(ServerLevel level, LivingEntity by, Vec3 to, double wide) {
		Vec3 from = by.getEyePosition(), way = to.subtract(from).normalize().scale(REACH);
		Vec3 end = level.clip(new ClipContext(from, from.add(way), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by)).getLocation();
		line(level, from, end, true);
		level.playSound(null, by.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.8F, 1.8F);
		LivingEntity best = null;
		for (Entity e : level.getEntities(by, new AABB(from, end).inflate(wide + 1.0), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator())) {
			if (e instanceof LivingEntity one && e.getBoundingBox().inflate(wide - 0.3).clip(from, end).isPresent() && (best == null || e.distanceToSqr(by) < best.distanceToSqr(by))
				&& !(e instanceof Player player && player.isCreative())) {
				best = one;
			}
		}
		return best != null && PowersCompat.silence(best) ? best : null;
	}
}
