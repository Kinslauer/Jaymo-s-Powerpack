package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

/**
 * The cyclebow (Hunter's Road, patch 8, "T-E4"): a one-handed repeating crossbow with a revolving drum of {@link #CHAMBERS}
 * chambers and the cartridge ({@link CartridgeItem}) that fills it. What is in it is the {@link #LOAD} component: the bolts in the
 * order they were loaded (the first loaded is the first fired), and whether the string is spanned. {@link CyclebowItem} works it;
 * the model ({@code gun_cyclebow}) shows it, playing the {@link Move} the holder last made ({@link #MOVED}, synced to every client).
 * Every bolt that leaves it was put in from a real stack of bolts, and flies as its own {@link BoltProjectile}.
 * <p>The tuning lives here: how fast and how true it shoots, and how long each move takes (the cooldown after it is the length of
 * its animation).
 */
public final class Cyclebow {
	// ---- tuning ----
	/** Bolts the drum and a cartridge hold. */
	public static final int CHAMBERS = 3;
	/** A bolt's launch speed and its spread (a vanilla crossbow's are 3.15 and 1.0; one hand holds the cyclebow less true). */
	static final float SPEED = 2.9F, SPREAD = 1.5F;
	/** Ticks the gun cannot be used after each move: the length of its animation. */
	static final int FIRE_TICKS = 20, FIRE_LAST_TICKS = 8, LOAD_TICKS = 16, LOAD_LAST_TICKS = 26, SPAN_ONE_TICKS = 24, SPAN_TWO_TICKS = 16,
		CARTRIDGE_TICKS = 28;
	/** Ticks between two bolts going into a cartridge. */
	static final int FILL_TICKS = 4;
	/** A move's animation keeps playing this long (ticks) after it starts: longer than the longest. */
	public static final int MOVE_WINDOW = 40;

	/** What the gun holds: the bolts, in the order loaded (one of each template), and whether its string is spanned (ready to fire). */
	public record Load(List<ItemStackTemplate> bolts, boolean drawn) {
		public static final Load EMPTY = new Load(List.of(), false);
		public static final Codec<Load> CODEC = RecordCodecBuilder.create(i -> i.group(
			ItemStackTemplate.CODEC.listOf().fieldOf("bolts").forGetter(Load::bolts),
			Codec.BOOL.fieldOf("drawn").forGetter(Load::drawn)).apply(i, Load::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Load> STREAM = StreamCodec.composite(
			ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list(CHAMBERS)), Load::bolts,
			ByteBufCodecs.BOOL, Load::drawn,
			Load::new);

		public int rounds() {
			return this.bolts.size();
		}
	}

	/** What a cartridge holds: up to {@link #CHAMBERS} bolts, in the order they went in. */
	public record Clip(List<ItemStackTemplate> bolts) {
		public static final Clip EMPTY = new Clip(List.of());
		public static final Codec<Clip> CODEC = ItemStackTemplate.CODEC.listOf().xmap(Clip::new, Clip::bolts);
		public static final StreamCodec<RegistryFriendlyByteBuf, Clip> STREAM = ItemStackTemplate.STREAM_CODEC
			.apply(ByteBufCodecs.list(CHAMBERS)).map(Clip::new, Clip::bolts);

		public boolean full() {
			return this.bolts.size() >= CHAMBERS;
		}
	}

	/** The gun's moves, each the name of an animation of {@code gun_cyclebow}. */
	public enum Move {
		LOAD_1("load_1", LOAD_TICKS), LOAD_2("load_2", LOAD_TICKS), LOAD_3("load_3", LOAD_LAST_TICKS),
		SPAN_1("span_1", SPAN_ONE_TICKS), SPAN_2("span_2", SPAN_TWO_TICKS),
		FIRE("fire", FIRE_TICKS), FIRE_2("fire_2", FIRE_TICKS), FIRE_1("fire_1", FIRE_LAST_TICKS),
		CARTRIDGE_LOAD("cartridge_load", CARTRIDGE_TICKS);

		public final String animation;
		public final int ticks;

		Move(String animation, int ticks) {
			this.animation = animation;
			this.ticks = ticks;
		}
	}

	/** The last move a holder made: game time, whether in the main hand, and which ({@link Move#ordinal}). Synced, so the model plays it. */
	public record Moved(long time, boolean mainHand, int move) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Moved> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Moved::time,
			ByteBufCodecs.BOOL, Moved::mainHand,
			ByteBufCodecs.VAR_INT, Moved::move,
			Moved::new);

		public Move which() {
			Move[] all = Move.values();
			return all[Math.max(0, Math.min(all.length - 1, this.move))];
		}
	}

	public static final AttachmentType<Moved> MOVED = AttachmentRegistry.create(JaymosPowers.id("cyclebow_move"),
		builder -> builder.syncWith(Moved.STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static DataComponentType<Load> LOAD;
	public static DataComponentType<Clip> CLIP;
	public static Item CYCLEBOW, CARTRIDGE;

	private Cyclebow() {
	}

	static void init() {
		LOAD = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("cyclebow_load"),
			DataComponentType.<Load>builder().persistent(Load.CODEC).networkSynchronized(Load.STREAM).build());
		CLIP = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("cyclebow_clip"),
			DataComponentType.<Clip>builder().persistent(Clip.CODEC).networkSynchronized(Clip.STREAM).build());
		CYCLEBOW = Armory.item("cyclebow", CyclebowItem::new, p -> p.stacksTo(1).rarity(Rarity.UNCOMMON).component(LOAD, Load.EMPTY)
			.component(DataComponents.LORE, hint("cyclebow")));
		CARTRIDGE = Armory.item("cyclebow_cartridge", CartridgeItem::new, p -> p.stacksTo(1).component(CLIP, Clip.EMPTY)
			.component(DataComponents.LORE, hint("cyclebow_cartridge")));
	}

	private static ItemLore hint(String id) {
		return new ItemLore(List.of(Component.translatable("item.jaymospowers." + id + ".hint").withStyle(ChatFormatting.GRAY)));
	}

	/** What a cyclebow stack holds. */
	public static Load load(ItemStack gun) {
		return gun.getOrDefault(LOAD, Load.EMPTY);
	}

	/** What a cartridge stack holds. */
	public static Clip clip(ItemStack cartridge) {
		return cartridge.getOrDefault(CLIP, Clip.EMPTY);
	}

	/** {@code bolts} with {@code add} on the end. */
	static List<ItemStackTemplate> plus(List<ItemStackTemplate> bolts, ItemStackTemplate add) {
		List<ItemStackTemplate> out = new ArrayList<>(bolts);
		out.add(add);
		return out;
	}

	/** One of the bolt in {@code stack} as a template, or null if {@code stack} is no bolt. */
	static @Nullable ItemStackTemplate template(ItemStack stack) {
		return stack.getItem() instanceof BoltItem ? ItemStackTemplate.fromNonEmptyStack(stack.copyWithCount(1)) : null;
	}

	/** Lines naming the bolts in the chambers, the first to fire first. */
	public static void describe(List<ItemStackTemplate> bolts, Consumer<Component> builder) {
		for (int i = 0; i < bolts.size(); i++) {
			builder.accept(Component.translatable("tooltip.jaymospowers.cyclebow.chamber", i + 1, bolts.get(i).create().getHoverName())
				.withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/**
	 * The stack the next bolt comes from: the stack of bolts in {@code other} (the hand not holding the gun or cartridge) if it is
	 * one, else the first stack of bolts in the pack; empty if the player has none.
	 */
	static ItemStack findBolts(Player player, ItemStack other) {
		if (other.getItem() instanceof BoltItem && !other.isEmpty()) {
			return other;
		}
		Inventory pack = player.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			if (stack.getItem() instanceof BoltItem && !stack.isEmpty()) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Gives {@code stack} back to the player: into the pack, or onto the ground if it is full. */
	static void giveBack(Player player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
	}
}
