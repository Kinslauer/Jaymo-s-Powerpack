package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The Mad Tinkerer's containment canister: sealed glass and iron with a cold core a symbiote cannot climb out of. Used on
 * a loose symbiote ({@link WebSymbioteBlob}) it scoops it in; held to yourself (use held for {@link #RIP_TICKS}) it tears
 * a bonded one off, at any bond, and seals it in, which costs blood ({@link #RIP_DAMAGE}), trust ({@link #RIP_TRUST})
 * and bond ({@link #RIP_BOND}). The sealed canister holds what {@link WebSymbioteJar.Jarred} holds (strain, bond, satiety
 * and the hand that sealed it), and used on yourself with no symbiote on, lets it back in through
 * {@link WebSymbioteJar#letIn}, leaving the empty canister. Kingdoms' Mad Tinkerer sells the empty ones.
 */
public final class WebSymbioteCanister {
	/** How long (ticks) the canister is held to you before it tears a bonded symbiote off. */
	public static final int RIP_TICKS = 40;
	/** What tearing it off costs: the host's health, its trust in them, and bond kept in the canister. */
	public static final float RIP_DAMAGE = 6.0F;
	public static final int RIP_TRUST = 40, RIP_BOND = 20;
	/** Its hold on the host (WebSymbioteHunger) it takes with it when torn off. */
	public static final int RIP_HUNGER_LOSS = 30;
	/** Lines it says as it is torn off (canister.rip.1..N). */
	private static final int LINES = 3;

	public static Item EMPTY;
	public static Item SEALED;

	private WebSymbioteCanister() {
	}

	static void register() {
		ResourceKey<Item> emptyKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("containment_canister"));
		EMPTY = Registry.register(BuiltInRegistries.ITEM, emptyKey, new CanisterItem(new Item.Properties().setId(emptyKey).stacksTo(16)));
		ResourceKey<Item> sealedKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("sealed_canister"));
		SEALED = Registry.register(BuiltInRegistries.ITEM, sealedKey, new SealedItem(new Item.Properties().setId(sealedKey).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(new ItemStack(EMPTY)));
	}

	/** A sealed canister holding a symbiote. */
	public static ItemStack sealed(int strain, int bond, int satiety, String keeper) {
		ItemStack stack = new ItemStack(SEALED);
		stack.set(WebSymbioteJar.JARRED, new WebSymbioteJar.Jarred(strain, bond, satiety, keeper));
		return stack;
	}

	static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** A loose symbiote scooped in. */
	private static InteractionResult scoop(ServerPlayer player, ItemStack held, WebSymbioteBlob blob) {
		if (!blob.isAlive() || blob.isRemoved()) {
			return InteractionResult.PASS;
		}
		ServerLevel level = player.level();
		int bond = 0;
		WebSymbioteLife.Remains remains = blob.remains;
		if (remains != null) {
			// it was keeping someone's things: they stay behind, with its old host if that's who holds the glass
			blob.remains = null;
			boolean owner = remains.owner().equals(player.getUUID());
			if (owner) {
				bond = remains.state().bond();
				WebSymbioteLife.giveBack(player, remains.items());
			} else {
				for (WebSymbioteLife.Held left : remains.items()) {
					blob.spawnAtLocation(level, left.stack().copy());
				}
			}
		}
		ItemStack sealed = sealed(blob.strain().id(), bond, WebSymbiote.SATIETY_START, player.getUUID().toString());
		level.sendParticles(ParticleTypes.SQUID_INK, blob.getX(), blob.getY() + 0.3, blob.getZ(), 20, 0.3, 0.2, 0.3, 0.05);
		level.playSound(null, blob.getX(), blob.getY(), blob.getZ(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.NEUTRAL, 1.0F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 1.0F, 0.7F);
		blob.discard();
		held.shrink(1);
		give(player, sealed);
		return InteractionResult.SUCCESS;
	}

	/** A bonded symbiote torn off its host and sealed in, bond or no bond. */
	private static void rip(ServerPlayer player, ItemStack held) {
		if (!WebSymbiote.isBonded(player) || !player.isAlive()) {
			return;
		}
		WebSymbioteState state = WebSymbiote.state(player);
		// what it says as it goes, in its own voice while it still has one
		WebSymbiote.whisper(player, "canister.rip." + (1 + player.getRandom().nextInt(LINES)));
		WebSymbioteMind.addTrust(player, -RIP_TRUST);
		ItemStack sealed = sealed(state.strain(), Math.max(0, state.bond() - RIP_BOND), state.satiety(), player.getUUID().toString());
		WebSymbioteBlob blob = WebSymbiote.withdraw(player);
		blob.discard();
		WebSymbioteHunger.sealedAway(player, RIP_HUNGER_LOSS);
		ServerLevel level = player.level();
		player.hurtServer(level, level.damageSources().magic(), RIP_DAMAGE);
		held.shrink(1);
		give(player, sealed);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_AGITATED, SoundSource.PLAYERS, 1.0F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.1, player.getZ(), 40, 0.4, 0.6, 0.4, 0.08);
		com.jaymospowers.core.Shakes.send(player, 0.8F, null);
	}

	/** The empty canister: scoop a loose one in, or hold it to yourself to tear yours off. */
	public static final class CanisterItem extends Item {
		CanisterItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
			if (!(target instanceof WebSymbioteBlob blob)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				return scoop(server, stack, blob);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!WebSymbiote.isBonded(player)) {
				return InteractionResult.PASS;
			}
			if (player.isShiftKeyDown() && ReefHosts.wears(player, WebSymbioteStrain.WHITE)) {
				// (the white gives a little of itself, and stays on)
				return player instanceof ServerPlayer server ? WhiteCapsule.draw(server) : InteractionResult.SUCCESS;
			}
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return RIP_TICKS;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.BOW;
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
			if (user instanceof ServerPlayer player) {
				rip(player, stack);
			}
			return stack;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.containment_canister.hint").withStyle(ChatFormatting.DARK_GRAY));
			builder.accept(Component.translatable("item.jaymospowers.containment_canister.white").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/** The sealed canister: open it against the skin and it goes back in. */
	public static final class SealedItem extends Item {
		SealedItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			WebSymbioteJar.Jarred within = player.getItemInHand(hand).get(WebSymbioteJar.JARRED);
			if (player.isShiftKeyDown() && within != null && WebSymbioteStrain.of(within.strain()) == WebSymbioteStrain.WHITE) {
				return player instanceof ServerPlayer server ? WhiteCapsule.draw(server) : InteractionResult.SUCCESS;
			}
			if (player instanceof ServerPlayer server) {
				return WebSymbioteJar.letIn(server, player.getItemInHand(hand), new ItemStack(EMPTY));
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			WebSymbioteJar.Jarred jarred = stack.get(WebSymbioteJar.JARRED);
			if (jarred != null) {
				builder.accept(Component.translatable("item.jaymospowers.jarred_symbiote.kind." + WebSymbioteStrain.of(jarred.strain()).name().toLowerCase(Locale.ROOT))
					.withStyle(ChatFormatting.GRAY));
				if (WebSymbioteStrain.of(jarred.strain()) == WebSymbioteStrain.WHITE) {
					builder.accept(Component.translatable("item.jaymospowers.sealed_canister.white").withStyle(ChatFormatting.DARK_GRAY));
				}
			}
			builder.accept(Component.translatable("item.jaymospowers.sealed_canister.hint").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
