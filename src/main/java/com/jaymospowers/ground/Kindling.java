package com.jaymospowers.ground;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Two small ways round a fire:
 * <ul>
 * <li><b>Kindling</b>: two sticks side by side make a bundle. Right-clicked on an unlit campfire, {@link FirepitBlock
 * firepit} or {@link BonfireBlock bonfire} it is tucked in, and lies there to be seen; the first strike at that fire
 * always catches, flint on a rock or two rocks alike ({@link FirstTools}). It feeds a firepit or bonfire as its two sticks
 * would. However the fire is lit, the kindling's burnt; broken unlit, it drops.</li>
 * <li><b>A torch from a stick</b>: a stick left on any lit one of them for {@link #TORCH_TICKS} is a torch. On a campfire a
 * right click sets it over the flames (a cooking recipe); on a firepit or bonfire that has all the fuel it can hold, too.
 * And a stick dropped onto any of them lies in the fire and does the same, one at a time ({@link #lies}).</li>
 * </ul>
 */
public final class Kindling {
	/** How long a stick lies in a fire before it's a torch: half a minute (the campfire recipe's cooking time too). */
	public static final int TORCH_TICKS = 600;
	/** A dropped stick not touched by the fire for this long starts again (an item that lies still only looks round it now and then). */
	private static final int LEFT = 20;
	/** What a bundle gives a firepit or bonfire: its two sticks. */
	static final int FUEL = 2;

	/** On a campfire, firepit or bonfire: kindling's tucked in it (saved; synced, to be drawn). */
	public static final AttachmentType<Boolean> KINDLED = AttachmentRegistry.create(JaymosPowers.id("kindled"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** On a stick lying in a fire: since when, and when the fire last touched it (game time). */
	private static final AttachmentType<Lying> LYING = AttachmentRegistry.create(JaymosPowers.id("stick_in_fire"));

	private record Lying(long since, long last) {
	}

	public static Item KINDLING;

	private Kindling() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("kindling"));
		KINDLING = Registry.register(BuiltInRegistries.ITEM, key, new Bundle(new Item.Properties().setId(key)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.insertAfter(Items.STICK, KINDLING));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.is(KINDLING) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			BlockPos pos = fire(level, hit.getBlockPos());
			if (!takes(level, pos) || !level.mayInteract(player, pos)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				tuck(level, pos);
				stack.consume(1, player);
				level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			}
			return InteractionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!level.isClientSide() && blockEntity instanceof CampfireBlockEntity campfire && campfire.hasAttached(KINDLED)
				&& !player.getAbilities().instabuild) {
				Block.popResource(level, pos, new ItemStack(KINDLING));
			}
		});
	}

	/** Where the fire is of the block at {@code pos}: a bonfire's ring answers for its middle. */
	private static BlockPos fire(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(GroundSticks.BONFIRE_EDGE) ? BonfireEdgeBlock.centre(pos, state) : pos;
	}

	/** Whether the fire at {@code pos} is out, dry, and has no kindling in it yet. */
	private static boolean takes(Level level, BlockPos pos) {
		return CampfireBlock.canLight(level.getBlockState(pos)) && level.getBlockEntity(pos) instanceof CampfireBlockEntity campfire
			&& !campfire.hasAttached(KINDLED);
	}

	/** Tucks a bundle into the fire at {@code pos}. */
	static void tuck(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.is(GroundSticks.FIREPIT)) {
			fuel(level, pos, state, FirepitBlock.FUEL, FirepitBlock.MAX_FUEL);
		} else if (state.is(GroundSticks.BONFIRE)) {
			fuel(level, pos, state, BonfireBlock.FUEL, BonfireBlock.MAX_FUEL);
		}
		if (level.getBlockEntity(pos) instanceof CampfireBlockEntity campfire) {
			campfire.setAttached(KINDLED, true);
		}
		level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6F, 1.4F);
	}

	private static void fuel(Level level, BlockPos pos, BlockState state, IntegerProperty fuel, int most) {
		level.setBlock(pos, state.setValue(fuel, Math.min(most, state.getValue(fuel) + FUEL)), Block.UPDATE_ALL);
	}

	/** Whether a strike at the block at {@code pos} is at a fire with kindling in it, so it can't miss. */
	static boolean catches(Level level, BlockPos pos) {
		BlockPos fire = fire(level, pos);
		return CampfireBlock.canLight(level.getBlockState(fire)) && level.getBlockEntity(fire) instanceof CampfireBlockEntity campfire
			&& campfire.hasAttached(KINDLED);
	}

	/** Each tick a fire burns ({@code mixin/ground/CampfireKindlingMixin}): whatever lit it, its kindling is gone. */
	public static void burns(CampfireBlockEntity campfire) {
		if (campfire.hasAttached(KINDLED)) {
			campfire.removeAttached(KINDLED);
		}
	}

	/** A dropped item touched by a lit campfire, firepit or bonfire: a stick that has lain there long enough is a torch. */
	public static void lies(ServerLevel level, ItemEntity item) {
		if (!item.getItem().is(Items.STICK) || !item.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		Lying lying = item.getAttached(LYING);
		if (lying == null || now - lying.last() > LEFT) {
			item.setAttached(LYING, new Lying(now, now));
			return;
		}
		if (now - lying.since() < TORCH_TICKS) {
			item.setAttached(LYING, new Lying(lying.since(), now));
			return;
		}
		// one of them's done; the rest go on
		ItemStack sticks = item.getItem().copy();
		sticks.shrink(1);
		if (sticks.isEmpty()) {
			item.discard();
		} else {
			item.setItem(sticks);
			item.setAttached(LYING, new Lying(now, now));
		}
		ItemEntity torch = new ItemEntity(level, item.getX(), item.getY() + 0.2, item.getZ(), new ItemStack(Items.TORCH));
		torch.setDefaultPickUpDelay();
		level.addFreshEntity(torch);
		level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.4F, 1.6F);
	}

	/** The bundle in hand: its one line of help. */
	private static final class Bundle extends Item {
		Bundle(Properties properties) {
			super(properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.kindling.hint").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
