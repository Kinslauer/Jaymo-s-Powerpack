package com.jaymospowers.client.tinkering;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import slimeknights.mantle.client.book.BookLoader;
import slimeknights.mantle.client.book.data.BookData;
import slimeknights.mantle.client.book.data.SectionData;
import slimeknights.mantle.client.book.repository.FileRepository;
import slimeknights.tconstruct.library.client.book.TinkerBook;

/**
 * Our own chapters in Tinkers' books (Andy: "tie in our mechanics to the books"): crude tools, forging, the dangers of
 * the hearth and the kiln (the smeltery's are in Tinkers' own chapters) and the towns' smelteries. They lie under
 * {@code assets/jaymospowers/book/tinkers/}: {@code <book>.json} lists the chapters a book gets (after its own),
 * {@code sections/} each chapter's pages, {@code en_us/} the pages and the chapters' names, so another language only
 * needs a folder beside it.
 */
final class PackPages extends FileRepository {
	private final String book;

	private PackPages(String book) {
		super(JaymosPowers.id("book/tinkers"));
		this.book = book;
	}

	static void init() {
		// once every mod has started, so that Tinkers' own chapters come first
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			add(TinkerBook.MATERIALS_AND_YOU, "materials_and_you");
			add(TinkerBook.PUNY_SMELTING, "puny_smelting");
			add(TinkerBook.MIGHTY_SMELTING, "mighty_smelting");
			add(TinkerBook.ENCYCLOPEDIA, "encyclopedia");
		});
	}

	private static void add(BookData book, String name) {
		book.addRepository(new PackPages(name));
	}

	@Override
	public List<SectionData> getSections() {
		return new ArrayList<>(List.of(BookLoader.getGson().fromJson(resourceToString(getResource(getResourceLocation(book + ".json"))), SectionData[].class)));
	}
}
