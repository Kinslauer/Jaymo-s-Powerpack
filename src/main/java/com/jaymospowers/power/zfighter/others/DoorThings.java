package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.mojang.serialization.Codec;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What opens a {@link WorldDoors world's door} (Andy's picks: "The Latchlight", "Add the waydial too"), and what it's made with.
 * <ul>
 * <li><b>A spared light</b>: the light of another world, given to each of those who sent a living one home whole; or stolen
 * ("You can also steal the lights"), off one of its champions, killed.</li>
 * <li><b>The Latchlight</b>: a brass lantern lit from it. Held up, it asks which world, and its light falls on the air as a door.</li>
 * <li><b>The Waydial</b>: a pocket piece with a ring turned to one world (sneak and use to turn it). Use it and a round gate opens
 * there at once, with nothing to choose.</li>
 * </ul>
 */
public final class DoorThings {
	public static Item LATCHLIGHT, WAYDIAL, SPARED_LIGHT;
	/** On a Waydial: the world its ring is turned to. */
	public static DataComponentType<String> SET_TO;

	private DoorThings() {
	}

	static void init() {
		SET_TO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("waydial_world"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		LATCHLIGHT = register("latchlight", p -> new Opener(p.stacksTo(1).rarity(Rarity.RARE), WorldDoors.LATCH));
		WAYDIAL = register("waydial", p -> new Opener(p.stacksTo(1).rarity(Rarity.RARE), WorldDoors.DIAL));
		SPARED_LIGHT = register("spared_light", p -> new Told(p.stacksTo(16).rarity(Rarity.UNCOMMON), "tooltip.jaymospowers.spared_light"));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(LATCHLIGHT);
			output.accept(WAYDIAL);
			output.accept(SPARED_LIGHT);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player) {
				stolen(entity, player);
			}
		});
	}

	private static Item register(String name, java.util.function.Function<Item.Properties, Item> item) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, item.apply(new Item.Properties().setId(key)));
	}

	// ---------------------------------------------------------------- the light

	/** A falling world has gone home whole: if there were people on it, everyone who sent it ({@code by}) is given a light of it. */
	public static void spared(MinecraftServer server, Incursion.State state, Collection<UUID> by) {
		if (state.what() != Incursion.Kind.LIVING) {
			return;
		}
		for (UUID id : by) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				give(player, new ItemStack(SPARED_LIGHT));
				player.sendSystemMessage(Component.translatable("message.jaymospowers.spared_light.given").withStyle(ChatFormatting.GOLD));
			}
		}
	}

	/** {@code dead} was one of a living world's champions, and {@code by} killed them: the light they carried falls. */
	private static void stolen(LivingEntity dead, ServerPlayer by) {
		if (!Landing.champion(dead) || !(dead.level() instanceof ServerLevel level) || Landing.at(level, dead.position()).what() != Incursion.Kind.LIVING
			|| !Landing.at(level, dead.position()).on()) {
			return;
		}
		ItemEntity light = new ItemEntity(level, dead.getX(), dead.getY() + 0.5, dead.getZ(), new ItemStack(SPARED_LIGHT));
		light.setGlowingTag(true);
		level.addFreshEntity(light);
		level.playSound(null, dead.getX(), dead.getY(), dead.getZ(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.NEUTRAL, 1.4F, 0.6F);
		by.sendOverlayMessage(Component.translatable("message.jaymospowers.spared_light.stolen").withStyle(ChatFormatting.GOLD));
	}

	static void give(ServerPlayer player, ItemStack stack) {
		if (!player.addItem(stack) && !stack.isEmpty()) {
			ItemEntity dropped = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), stack);
			player.level().addFreshEntity(dropped);
		}
	}

	// ---------------------------------------------------------------- the openers

	private static @Nullable ItemStack held(Player player, int how) {
		Item wanted = how == WorldDoors.DIAL ? WAYDIAL : LATCHLIGHT;
		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).is(wanted)) {
				return player.getItemInHand(hand);
			}
		}
		return null;
	}

	/** Whether {@code player} has what opens one {@code how} in hand. */
	static boolean holds(Player player, int how) {
		return held(player, how) != null;
	}

	/** The Waydial in {@code player}'s hand is turned to {@code world}. */
	static void set(ServerPlayer player, String world) {
		ItemStack dial = held(player, WorldDoors.DIAL);
		if (dial != null) {
			dial.set(SET_TO, world);
		}
	}

	/** Both openers show how long is left till the next door ({@code ticks}; 0: none). */
	static void wait(ServerPlayer player, int ticks) {
		if (!player.isCreative() || ticks == 0) {
			player.getCooldowns().addCooldown(new ItemStack(LATCHLIGHT), ticks);
			player.getCooldowns().addCooldown(new ItemStack(WAYDIAL), ticks);
		}
	}

	/** Something with a line on what it is. */
	private static class Told extends Item {
		private final String line;

		Told(Properties properties, String line) {
			super(properties);
			this.line = line;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable(this.line).withStyle(ChatFormatting.GRAY));
		}
	}

	private static final class Opener extends Told {
		private final int how;

		Opener(Properties properties, int how) {
			super(properties, how == WorldDoors.DIAL ? "tooltip.jaymospowers.waydial" : "tooltip.jaymospowers.latchlight");
			this.how = how;
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			String set = stack.get(SET_TO);
			if (set != null) {
				builder.accept(Component.translatable("tooltip.jaymospowers.waydial.set", WorldDoors.name(set)).withStyle(ChatFormatting.GOLD));
			}
			super.appendHoverText(stack, context, display, builder, flag);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			String set = player.getItemInHand(hand).get(SET_TO);
			if (this.how == WorldDoors.DIAL && set != null && !player.isShiftKeyDown()) {
				for (ResourceKey<Level> realm : WorldDoors.worlds(server, this.how)) {
					if (realm.identifier().toString().equals(set)) {
						WorldDoors.open(server, realm, this.how);
						return InteractionResult.SUCCESS_SERVER;
					}
				}
				if ((set.startsWith(WorldDoors.DAY) || set.startsWith(WorldDoors.TIME)) && WorldDoors.day(server, set)) {
					return InteractionResult.SUCCESS_SERVER;
				}
				// (you're in the world it's turned to, or that one's gone: turn it)
			}
			WorldDoors.ask(server, this.how);
			return InteractionResult.SUCCESS_SERVER;
		}
	}
}
