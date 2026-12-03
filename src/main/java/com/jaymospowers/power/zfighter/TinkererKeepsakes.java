package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.WrittenBookContent;

/**
 * What a player brings back from the Mad Tinkerer's ruined workshop in the future, and what it buys them (Andy,
 * 2026-12-03: "a book or clock or literally anything of seeming value"; his yes to Claude's picks: one keepsake per player,
 * one of three at random; shown to any copy of him, he keeps it, and from then on that player may press him with
 * questions; five now and a sixth at Legend, every answer his to approve; the bug stays secret even then).
 * <ul>
 * <li><b>The keepsakes</b> ({@link Kind}): a piece of his clock-machine, a book of his drawings, his pocket watch,
 * stopped. Found on his remains at the desk ({@code TinkererWorkshop}), one at a time, until it's been shown to him.</li>
 * <li><b>Showing him</b> one (any copy: road, tower, lab or a workshop camp) takes it and opens his questions to that
 * player for good ({@link #ASKS}, kept through death).</li>
 * <li><b>The questions</b> ({@link #QUESTIONS}): each its own answer; the last only once the world is at Legend
 * ({@link #LEGEND}).</li>
 * </ul>
 */
public final class TinkererKeepsakes {
	/** The three keepsakes. */
	public enum Kind {
		PIECE, BOOK, WATCH;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** On a player: they showed him a keepsake, and may ask him questions. */
	public static final AttachmentType<Boolean> ASKS = AttachmentRegistry.create(JaymosPowers.id("tinkerer_asks"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** The keepsake mark on a stack (its {@link Kind}), so the book is told from any other book. */
	static final String MARK = "jaymospowers_tinkerer_keepsake";
	/** The questions: the first {@link #OPEN} always, the last at Legend. */
	static final int QUESTIONS = 6, OPEN = 5;
	/** Kingdoms' world tier Legend (Hearth 0 ... Legend 4). */
	static final int LEGEND = 4;
	/** The drawings book's pages. */
	static final int PAGES = 5;

	public static Item PIECE, WATCH;

	private TinkererKeepsakes() {
	}

	static void init() {
		PIECE = item("tinkerer_clockwork", Kind.PIECE);
		WATCH = item("tinkerer_pocket_watch", Kind.WATCH);
	}

	private static Item item(String id, Kind kind) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Keepsake(kind, new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)));
	}

	/** A keepsake item (the piece and the watch): inert, with a line of what it looks like. */
	static final class Keepsake extends Item {
		final Kind kind;

		Keepsake(Kind kind, Item.Properties properties) {
			super(properties);
			this.kind = kind;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.tinkerer_keepsake." + kind.key() + ".lore").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
		}
	}

	/** The keepsake {@code stack} is, or null. */
	static Kind kind(ItemStack stack) {
		if (stack.getItem() instanceof Keepsake k) {
			return k.kind;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data != null && stack.is(Items.WRITTEN_BOOK)) {
			String mark = data.copyTag().getStringOr(MARK, "");
			if (mark.equals(Kind.BOOK.key())) {
				return Kind.BOOK;
			}
		}
		return null;
	}

	/** A new keepsake of {@code kind}. */
	static ItemStack make(Kind kind) {
		return switch (kind) {
			case PIECE -> new ItemStack(PIECE);
			case WATCH -> new ItemStack(WATCH);
			case BOOK -> book();
		};
	}

	/** His drawings: a few water-stained pages (written in the lang file), the name scraped off the cover. */
	private static ItemStack book() {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = new ArrayList<>();
		for (int i = 1; i <= PAGES; i++) {
			pages.add(Filterable.passThrough(Component.translatable("book.jaymospowers.tinkerer_drawings.page" + i)));
		}
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Drawings"), "~", 3, pages, true));
		CompoundTag mark = new CompoundTag();
		mark.putString(MARK, Kind.BOOK.key());
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
		return book;
	}

	/** Whether {@code player} carries a keepsake. */
	static int carried(ServerPlayer player) {
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (kind(inv.getItem(i)) != null) {
				return i;
			}
		}
		return -1;
	}

	/** Whether {@code player} has shown him a keepsake. */
	public static boolean asks(ServerPlayer player) {
		return Boolean.TRUE.equals(player.getAttached(ASKS));
	}

	/**
	 * {@code player} searches his remains: a keepsake of his, one of the three at random, if they carry none and haven't
	 * shown him one yet. False if there's nothing for them.
	 */
	public static boolean find(ServerPlayer player) {
		if (asks(player) || carried(player) >= 0) {
			return false;
		}
		Kind kind = Kind.values()[player.getRandom().nextInt(Kind.values().length)];
		ItemStack stack = make(kind);
		Component name = stack.getHoverName();
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.tinkerer_workshop.found", name).withStyle(ChatFormatting.GRAY));
		return true;
	}

	// ---------------------------------------------------------------- with him

	/**
	 * His talk options for {@code player}: show him a keepsake (if they carry one and haven't yet), or press him with
	 * questions (once they have). Empty if neither.
	 */
	static List<ZFighterNpcs.Option> options(ServerPlayer player, LivingEntity scientist, Runnable back) {
		if (asks(player)) {
			return List.of(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.press", true, () -> questions(player, scientist, back)));
		}
		int slot = carried(player);
		if (slot < 0) {
			return List.of();
		}
		// (show looks for it again: the stack may have moved by the time it's picked)
		return List.of(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.keepsake.show", true, () -> show(player, scientist, back),
			player.getInventory().getItem(slot).getHoverName()));
	}

	/** {@code player} shows him the keepsake: he takes it, says his piece, and his questions open to them. */
	private static void show(ServerPlayer player, LivingEntity scientist, Runnable back) {
		int slot = carried(player);
		if (slot < 0) {
			back.run();
			return;
		}
		Kind kind = kind(player.getInventory().getItem(slot));
		player.getInventory().removeItem(slot, 1);
		player.setAttached(ASKS, true);
		ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.keepsake." + kind.key()),
			List.of(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.press", true, () -> questions(player, scientist, back)),
				ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
	}

	/** His questions: the first five always, the last once the world is at Legend. */
	private static void questions(ServerPlayer player, LivingEntity scientist, Runnable back) {
		Runnable again = () -> questions(player, scientist, back);
		boolean legend = ZFighterKingdoms.worldTier(player) >= LEGEND;
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (int q = 1; q <= QUESTIONS; q++) {
			if (q > OPEN && !legend) {
				break;
			}
			MutableComponent answer = Component.translatable("talk.jaymospowers.tinkerer.answer." + q);
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.question." + q, true, () -> ZFighterNpcs.ask(player, scientist, answer,
				List.of(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.press.more", true, again),
					ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		}
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back));
		ZFighterNpcs.ask(player, scientist, Component.translatable(legend ? "talk.jaymospowers.tinkerer.press.greet.legend" : "talk.jaymospowers.tinkerer.press.greet"), options);
	}
}
