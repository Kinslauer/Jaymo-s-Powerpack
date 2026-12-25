package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.gui.components.AbstractButton;

/**
 * A talk screen's own buttons (MCA's Gift and Trade) taken out of their column to sit small at the end of the who-they-are
 * line over the answers (Andy's pick t7, 2026-12-25, {@link TalkList.Head}): the list draws them, a click on one presses it.
 */
public interface TalkChips {
	/** The buttons, top of the column first (hidden as widgets: the list draws them). */
	List<AbstractButton> jaymoskingdoms$chips();
}
