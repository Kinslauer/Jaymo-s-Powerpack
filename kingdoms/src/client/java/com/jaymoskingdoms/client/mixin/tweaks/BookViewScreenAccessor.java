package com.jaymoskingdoms.client.mixin.tweaks;

import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The page a book is open at, and how many it has ({@code TaleBookShot}: a tale's book read to its last page). */
@Mixin(BookViewScreen.class)
public interface BookViewScreenAccessor {
	@Accessor("currentPage")
	int jaymoskingdoms$currentPage();

	@Invoker("getNumPages")
	int jaymoskingdoms$numPages();
}
