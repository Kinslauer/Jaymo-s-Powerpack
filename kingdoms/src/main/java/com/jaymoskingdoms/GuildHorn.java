package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.combat.Fear;
import com.jaymoskingdoms.player.gear.Gadgets;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * The wayfarer's horn (Andy's RPG ports pick ga-horn, 2026-12-28): the guild's own, handed to anyone of the second rank or
 * better ({@link GuildRank}). Blown, the members of your guild who are travelling with you ({@link TavernMembers},
 * {@link TavernTrips}) and within {@link #RANGE} blocks leave what they're at and come to your side, and are steadied:
 * whatever fright is on them goes, and none takes hold for {@link #STEADY} ticks. It heals nobody.
 * <p>It's an item of its own, so it is neither the goat horn's rally and howl nor {@link RecallHorn}, which fetches everyone
 * who takes your orders and steadies nobody. How they answer and find their way is the recall horn's.
 */
public final class GuildHorn {
	static final double RANGE = 96.0;
	/** The blow, the wait before it can be blown again, and how long they stay steady (ticks). */
	static final int BLOW_TICKS = 60, REST = 1200, STEADY = 600;
	/** The goat horn call it sounds (the "sing" of the eight), a little higher than a goat's. */
	private static final int CALL = 1;
	private static final float PITCH = 1.15F;
	static Item ITEM;

	/** Those steadied, and until when (their level's game time). */
	private static final Map<LivingEntity, Long> STEADIED = new WeakHashMap<>();

	private GuildHorn() {
	}

	static void register() {
		ITEM = Gadgets.item("wayfarers_horn", Rarity.UNCOMMON, Horn::new);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ITEM));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STEADIED.clear());
	}

	/** No fright takes hold of {@code who} just now. */
	public static boolean steadied(LivingEntity who) {
		Long until = STEADIED.get(who);
		return until != null && who.level().getGameTime() < until;
	}

	/** Whatever fright is on {@code who} goes, and none comes for a while. */
	static void steady(LivingEntity who) {
		STEADIED.put(who, who.level().getGameTime() + STEADY);
		Fear.calm(who);
		Frights.calm(who.getUUID());
		if (who instanceof PathfinderMob mob) {
			Dread.calm(mob);
		}
	}

	static void blow(ServerLevel level, ServerPlayer player) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(CALL).value(), SoundSource.PLAYERS,
			(float)(RANGE / 16.0), PITCH);
		player.gameEvent(GameEvent.INSTRUMENT_PLAY);
		if (!McaCompat.LOADED || !player.isAlive() || player.isSpectator()) {
			return;
		}
		List<Villager> company = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE),
			v -> v.isAlive() && !Downed.isDowned(v) && v.distanceToSqr(player) <= RANGE * RANGE && TavernMembers.of(v, player)
				&& player.getUUID().equals(McaCompat.following(v)));
		int heard = 0;
		for (Villager v : company) {
			// (steadied first: one running from something can't answer till it's let go of them)
			steady(v);
			if (v.isSleeping() || !RecallHorn.answers(v, player)) {
				continue;
			}
			v.setTarget(null);
			RecallHorn.call(level, v, player);
			level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY(1.0) + 0.4, v.getZ(), 1, 0.2, 0.1, 0.2, 0.0);
			heard++;
		}
		player.sendOverlayMessage((heard == 0 ? Component.translatable("message.jaymoskingdoms.wayfarers_horn.none")
			: heard == 1 ? Component.translatable("message.jaymoskingdoms.wayfarers_horn.one") : Component.translatable("message.jaymoskingdoms.wayfarers_horn.heard", heard))
			.withStyle(heard == 0 ? ChatFormatting.GRAY : ChatFormatting.GOLD));
	}

	static final class Horn extends Item {
		Horn(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			player.startUsingItem(hand);
			player.getCooldowns().addCooldown(stack, REST);
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				blow(server, sp);
				sp.awardStat(Stats.ITEM_USED.get(this));
			}
			return InteractionResult.CONSUME;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.TOOT_HORN;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return BLOW_TICKS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.wayfarers_horn").withStyle(ChatFormatting.GRAY));
		}
	}
}
