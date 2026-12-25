package com.jaymospowers.power.nanite.camp;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.server.NaniteDeeds;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

/**
 * The star-watcher's Field Notes, on the lectern of every abandoned nanite camp: five short pages, the last saying where
 * they went. The words are Andy's approved lore. Reading them, in the hand or on the lectern, is Someone Else's Notes.
 */
public final class FieldNotes {
	private static final String MARK = "jaymosnanites_field_notes";

	private FieldNotes() {
	}

	static List<Component> pages() {
		return List.of(
			Txt.t("field_notes.page1", "First day.\n\nThe star came down past the trees. I reached the crater before it cooled. There are cubes in it, finer than sand, packed like seeds in a husk.\n\nWhen I look away and look back, they have moved."),
			Txt.t("field_notes.page2", "Ninth day.\n\nThey followed me home. There was a thin trail of them in the dust, from the crater to my tent.\n\nBy morning they were in my knife, filling the nicks in the blade."),
			Txt.t("field_notes.page3", "Twentieth day.\n\nThey have learned my shape. I found my own hand on the workbench, made of cubes. I waved, and it waved back.\n\nI think they want somewhere to live."),
			Txt.t("field_notes.page4", "What I know.\n\nViolet ones are hungry. Red ones are angry. Silver ones are kind, and I have seen two.\n\nThey cannot stand the cold. I pack snow round the tank every night."),
			Txt.t("field_notes.page5", "The snow melted. The tank has cracked.\n\nI am going under the hill, where it is cold.\n\nDo not follow."));
	}

	/** A copy of the notes. */
	public static ItemStack book() {
		final ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT,
			new WrittenBookContent(Filterable.passThrough("Field Notes"), "?", 0, pages().stream().map(Filterable::passThrough).toList(), true));
		// (its name in the reader's own language: a book's own title can't be translated)
		book.set(DataComponents.CUSTOM_NAME, Txt.t("field_notes.title", "Field Notes").withStyle(style -> style.withItalic(false)));
		final CompoundTag mark = new CompoundTag();
		mark.putBoolean(MARK, true);
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
		return book;
	}

	/** Is this a copy of the notes? */
	public static boolean is(final ItemStack stack) {
		final CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return stack.is(Items.WRITTEN_BOOK) && data != null && data.copyTag().getBooleanOr(MARK, false);
	}

	/** Someone opened a book, in the hand or on a lectern. */
	public static void opened(final ServerPlayer player, final ItemStack stack) {
		if (is(stack)) {
			NaniteDeeds.award(player, "someone_elses_notes");
		}
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer reader && level.getBlockEntity(hit.getBlockPos()) instanceof LecternBlockEntity lectern && lectern.hasBook()) {
				opened(reader, lectern.getBook());
			}
			return InteractionResult.PASS;
		});
	}
}
