package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A capsule of the white symbiote (Andy's pick, 2026-12-30): a little of it, drawn off whoever wears the white, or out of a canister with
 * a white one in it ({@link #draw}), once a day. Anybody can break one over themselves: for {@link #LASTS} its light is round them, the
 * living black lets them through as if it weren't there, and a cocoon ({@link ReefCocoon}) opens at a touch.
 */
public final class WhiteCapsule {
	// ---- tuning ----
	/** How long it lasts, when it warns it's going, and how long before the white has any more to spare (ticks). */
	static final int LASTS = 1200, WARNS = 200;
	private static final long SPARES = 24_000L;
	private static final int PALE = 0xF4F7FF;

	/** On a player: till when its light is round them (their world's time). */
	private static final AttachmentType<Long> LIT = AttachmentRegistry.create(JaymosPowers.id("white_capsule_lit"),
		b -> b.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a player: when the white has some to spare again. */
	private static final AttachmentType<Long> SPARE = AttachmentRegistry.create(JaymosPowers.id("white_capsule_spare"), b -> b.persistent(Codec.LONG).copyOnDeath());

	public static Item CAPSULE;

	private WhiteCapsule() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("white_capsule"));
		CAPSULE = Registry.register(BuiltInRegistries.ITEM, key, new CapsuleItem(new Item.Properties().setId(key).stacksTo(4)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(new ItemStack(CAPSULE)));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Long till = player.getAttached(LIT);
				if (till != null) {
					glows(player, till - player.level().getGameTime());
				}
			}
		});
	}

	/** Whether its light is round {@code entity}. */
	public static boolean on(Entity entity) {
		Long till = entity instanceof Player ? entity.getAttached(LIT) : null;
		return till != null && entity.level().getGameTime() < till;
	}

	static void wear(ServerPlayer player) {
		ServerLevel level = player.level();
		player.setAttached(LIT, level.getGameTime() + LASTS);
		MagicFx.ring(level, player.position().add(0.0, 0.2, 0.0), 2.4F, PALE);
		MagicFx.blast(level, player.position().add(0.0, 1.0, 0.0), 1.6F, PALE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9F, 1.7F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.0F, 1.4F);
	}

	private static void glows(ServerPlayer player, long left) {
		ServerLevel level = player.level();
		// (more left than one can hold: they've come from a world whose clock is ahead)
		if (left <= 0 || left > LASTS || !player.isAlive()) {
			player.removeAttached(LIT);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8F, 1.7F);
			return;
		}
		if (left == WARNS) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.white_capsule.going").withStyle(ChatFormatting.WHITE));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		// (it flickers as it goes)
		if (left % 4 == 0 && (left > WARNS || left % 12 != 0)) {
			level.sendParticles(MagicFx.wisp(PALE, 0.9F), player.getX(), player.getY() + 1.0, player.getZ(), 3, 0.35, 0.6, 0.35, 0.0);
		}
		if (left % 20 == 0) {
			MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.3F, PALE);
		}
	}

	/** {@code player} asks the white, on them or in the canister in their hand, for a little of itself. */
	static InteractionResult draw(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getServer().overworld().getGameTime();
		if (now < player.getAttachedOrElse(SPARE, 0L)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.white_capsule.spent").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		player.setAttached(SPARE, now + SPARES);
		WebSymbioteCanister.give(player, new ItemStack(CAPSULE));
		level.sendParticles(MagicFx.wisp(PALE, 1.0F), player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.4, 0.3, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 1.0F, 1.2F);
		return InteractionResult.SUCCESS;
	}

	static final class CapsuleItem extends Item {
		CapsuleItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer server) {
				wear(server);
				player.getItemInHand(hand).consume(1, player);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.white_capsule.hint").withStyle(ChatFormatting.GRAY));
		}
	}
}
