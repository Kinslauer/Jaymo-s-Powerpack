package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Feats;
import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.player.skills.Paths;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * The feats and paths screen ({@link Feats}, {@link Paths}), a tab of the H menu. Feats: one for each knowledge level reached, picked
 * from the list. Paths: for each class held (the first, and a second learned from a master), one path, picked once.
 */
final class GrowthScreen extends Screen {
	static final int W = 400, H = 240, LIST_W = 140, HEADER = 34, ROW = 16, FOOTER = 24;

	private boolean feats = true;
	private int scroll;
	private int pickedFeat = -1;
	private @Nullable PlayerClass pickedClass;
	private int pickedPath = -1;
	private Button take;
	private Button featsTab, pathsTab;

	GrowthScreen() {
		super(Component.translatable("menu.jaymoskingdoms.tab.growth"));
	}

	int[] corner() {
		return new int[] {left(), top()};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelW() {
		return Math.min(W, this.width - 12 - MenuCompat.SIDE);
	}

	private int panelH() {
		return Math.min(H, this.height - 8 - MenuCompat.STRIP);
	}

	private int left() {
		return MenuCompat.centre(this.width, panelW());
	}

	private int top() {
		return Math.max(4 + MenuCompat.STRIP, (this.height - panelH()) / 2);
	}

	@Override
	protected void init() {
		// (Andy: H after a hint goes to exactly what it named) the Paths list on the class whose path is ready, or the Feats
		HintLinks.Link link = HintLinks.take(HintLinks.Page.GROWTH);
		if (link != null && this.minecraft.player != null) {
			this.feats = !HintLinks.PATHS.equals(link.target());
			this.scroll = 0;
			List<PlayerClass> owed = this.feats ? List.of() : Paths.owed(this.minecraft.player);
			if (!owed.isEmpty()) {
				this.pickedClass = owed.getFirst();
				this.pickedPath = -1;
			}
		}
		int y = top() + panelH() - FOOTER + 4;
		this.featsTab = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.growth.feats"), b -> {
			this.feats = true;
			this.scroll = 0;
		}).bounds(left() + panelW() - 150, top() + 7, 68, 16).build());
		this.pathsTab = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.growth.paths"), b -> {
			this.feats = false;
			this.scroll = 0;
		}).bounds(left() + panelW() - 78, top() + 7, 68, 16).build());
		this.take = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.growth.take"), b -> confirm())
			.bounds(left() + panelW() - 130, y, 120, 16).build());
	}

	private void confirm() {
		if (this.feats && this.pickedFeat >= 0) {
			ClientPlayNetworking.send(new Feats.Pick(this.pickedFeat));
		} else if (!this.feats && this.pickedClass != null && this.pickedPath >= 0) {
			ClientPlayNetworking.send(new Paths.Pick(this.pickedClass.ordinal(), this.pickedPath));
		}
	}

	private int fits() {
		return Math.max(1, (panelH() - HEADER - FOOTER - 4) / ROW);
	}

	/** The rows of the left list: feats, or the classes held. */
	private int rows() {
		return this.feats ? Feats.Feat.values().length : Classes.both(this.minecraft.player).size();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX < left() + LIST_W) {
			this.scroll = Math.max(0, Math.min(Math.max(0, rows() - fits()), this.scroll - (int) Math.signum(scrollY)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private int rowAt(double mx, double my) {
		for (int i = this.scroll; i < rows() && i < this.scroll + fits(); i++) {
			if (Ui.over((int) mx, (int) my, left() + 4, top() + HEADER + (i - this.scroll) * ROW, LIST_W - 8, ROW - 1)) {
				return i;
			}
		}
		return -1;
	}

	/** Where the path chips sit down the right pane (class picked): {x, y, w}. */
	private List<int[]> pathRows() {
		List<int[]> out = new ArrayList<>();
		if (this.pickedClass == null) {
			return out;
		}
		int x = left() + LIST_W + 9, y = top() + HEADER + 16;
		for (int i = 0; i < Paths.of(this.pickedClass).size(); i++) {
			out.add(new int[] {x, y + i * 17, panelW() - LIST_W - 18});
		}
		return out;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int row = rowAt(event.x(), event.y());
		if (row >= 0) {
			if (this.feats) {
				this.pickedFeat = row;
			} else {
				this.pickedClass = Classes.both(this.minecraft.player).get(row);
				this.pickedPath = -1;
			}
			click();
			return true;
		}
		if (!this.feats) {
			List<int[]> rows = pathRows();
			for (int i = 0; i < rows.size(); i++) {
				if (Ui.over((int) event.x(), (int) event.y(), rows.get(i)[0], rows.get(i)[1], rows.get(i)[2], 15)) {
					this.pickedPath = i;
					click();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		var player = this.minecraft.player;
		if (player == null) {
			return;
		}
		int x = left(), y = top(), w = panelW(), h = panelH(), px = x + LIST_W, pw = w - LIST_W;
		Ui.window(graphics, x, y, w, h);
		Ui.line(graphics, this.font, this.title, x + 9, y + 8, LIST_W - 12, Ui.GOLD);
		int owed = Feats.owed(player);
		Ui.line(graphics, this.font, this.feats ? Component.translatable("gui.jaymoskingdoms.growth.owed", owed, Knowledge.level(player))
			: Component.translatable("gui.jaymoskingdoms.growth.paths_sub"), x + 8, y + 19, LIST_W - 12, owed > 0 && this.feats ? Ui.GOOD : Ui.DIM);
		graphics.fill(x + LIST_W - 1, y + 4, x + LIST_W, y + h - 4, Ui.ROW);
		int hover = rowAt(mouseX, mouseY);
		List<PlayerClass> held = Classes.both(player);
		for (int i = this.scroll; i < rows() && i < this.scroll + fits(); i++) {
			int ry = y + HEADER + (i - this.scroll) * ROW;
			boolean picked = this.feats ? i == this.pickedFeat : held.get(i) == this.pickedClass;
			graphics.fill(x + 4, ry, x + LIST_W - 4, ry + ROW - 1, picked ? Ui.ROW_PICKED : i == hover ? Ui.ROW_HOVER : i % 2 == 0 ? Ui.ROW_ALT : 0x0CFFFFFF);
			if (this.feats) {
				Feats.Feat f = Feats.Feat.values()[i];
				boolean has = Feats.has(player, f);
				Ui.line(graphics, this.font, Component.translatable("feat.jaymoskingdoms." + f.key()), x + 9, ry + 4, LIST_W - 22, has ? Ui.GOOD : picked ? Ui.GOLD : Ui.TEXT);
				if (has) {
					graphics.text(this.font, "✓", x + LIST_W - 14, ry + 4, Ui.GOOD);
				}
			} else {
				PlayerClass c = held.get(i);
				Ui.line(graphics, this.font, Component.translatable("class.jaymoskingdoms." + c.key()), x + 9, ry + 4, LIST_W - 22, picked ? Ui.GOLD : Ui.TEXT);
			}
		}
		// (Andy's menu picks, 2026-12-03) the right side keeps the picked feat's or path's name, its state and the button;
		// what it does is the hover box of its row (or chip) and its name, how feats and paths work the title's
		Component hoverTitle = null;
		List<Component> hoverText = List.of();
		if (this.feats && hover >= 0 && hover < Feats.Feat.values().length) {
			Feats.Feat f = Feats.Feat.values()[hover];
			hoverTitle = Component.translatable("feat.jaymoskingdoms." + f.key());
			hoverText = List.of(Component.translatable("feat.jaymoskingdoms." + f.key() + ".desc"));
		}
		boolean ready = false;
		if (this.feats) {
			if (this.pickedFeat >= 0) {
				Feats.Feat f = Feats.Feat.values()[this.pickedFeat];
				Component name = Component.translatable("feat.jaymoskingdoms." + f.key());
				Ui.line(graphics, this.font, name, px + 9, y + HEADER + 2, pw - 18, Ui.GOLD);
				boolean has = Feats.has(player, f);
				if (has || owed == 0) {
					Ui.line(graphics, this.font, Component.translatable(has ? "gui.jaymoskingdoms.growth.taken" : "gui.jaymoskingdoms.growth.none_owed"),
						px + 9, y + HEADER + 14, pw - 18, has ? Ui.GOOD : Ui.DIM);
				}
				if (Ui.over(mouseX, mouseY, px + 9, y + HEADER, pw - 18, 12)) {
					hoverTitle = name;
					hoverText = List.of(Component.translatable("feat.jaymoskingdoms." + f.key() + ".desc"));
				}
				ready = owed > 0 && !has;
			}
		} else if (this.pickedClass != null) {
			PlayerClass c = this.pickedClass;
			String have = Paths.chosen(player, c);
			Ui.line(graphics, this.font, Component.translatable(have.isEmpty() ? "gui.jaymoskingdoms.growth.path_for" : "gui.jaymoskingdoms.growth.path_is",
				Component.translatable("class.jaymoskingdoms." + c.key())), px + 9, y + HEADER + 2, pw - 18, Ui.DIM);
			List<int[]> rows = pathRows();
			List<String> paths = Paths.of(c);
			for (int i = 0; i < rows.size(); i++) {
				int[] r = rows.get(i);
				boolean mine = paths.get(i).equals(have), sel = i == this.pickedPath;
				boolean on = Ui.over(mouseX, mouseY, r[0], r[1], r[2], 15);
				graphics.fill(r[0], r[1], r[0] + r[2], r[1] + 15, sel ? Ui.ROW_PICKED : on ? Ui.ROW_HOVER : Ui.CHIP);
				Component name = Component.translatable("path.jaymoskingdoms." + c.key() + "." + paths.get(i));
				Ui.line(graphics, this.font, name, r[0] + 5, r[1] + 4, r[2] - 10, mine ? Ui.GOOD : sel ? Ui.GOLD : Ui.TEXT);
				if (on) {
					hoverTitle = name;
					hoverText = pathAbout(player, c, paths.get(i));
				}
			}
			int below = y + HEADER + 16 + rows.size() * 17 + 4;
			if (this.pickedPath >= 0) {
				String p = paths.get(this.pickedPath);
				// (Andy's skill-tree locks) walking a path is learned: a path perk in the tree
				boolean may = Paths.mayWalk(player);
				Component name = Component.translatable("path.jaymoskingdoms." + c.key() + "." + p);
				Ui.line(graphics, this.font, name, px + 9, below + 2, pw - 18, may ? Ui.GOLD : Ui.DIM);
				if (!may) {
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.growth.locked"), px + 9, below + 14, pw - 18, Ui.BAD);
				}
				if (Ui.over(mouseX, mouseY, px + 9, below, pw - 18, may ? 12 : 24)) {
					hoverTitle = name;
					hoverText = pathAbout(player, c, p);
				}
				ready = have.isEmpty() && may;
			}
		}
		if (hoverTitle == null && Ui.over(mouseX, mouseY, x, y, LIST_W, HEADER)) {
			hoverTitle = this.title;
			hoverText = List.of(Component.translatable(this.feats ? "gui.jaymoskingdoms.growth.feats_help" : "gui.jaymoskingdoms.growth.paths_help"));
		}
		this.take.active = ready;
		this.take.setMessage(Component.translatable(this.feats ? "gui.jaymoskingdoms.growth.take" : "gui.jaymoskingdoms.growth.walk"));
		this.featsTab.active = !this.feats;
		this.pathsTab.active = this.feats;
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (hoverTitle != null) {
			Ui.hover(graphics, this.font, hoverTitle, hoverText, mouseX, mouseY);
		}
	}

	/** A path's hover box: what it does, and (until a Path perk is learned) why it can't be walked yet. */
	private static List<Component> pathAbout(net.minecraft.world.entity.player.Player player, PlayerClass c, String path) {
		Component desc = Component.translatable("path.jaymoskingdoms." + c.key() + "." + path + ".desc");
		return Paths.mayWalk(player) ? List.of(desc) : List.of(desc, Component.translatable("gui.jaymoskingdoms.growth.path_locked").withColor(Ui.LOCKED_WHY));
	}
}
