package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Landmarks;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A landmark's screen ({@link Landmarks}): its name and what kind of place it is. Whoever put the post down names it and
 * picks the kind and its song (one press after another goes through the songs, then none); anyone else only reads it.
 * Saving sends the name, kind and song to the server, which keeps them.
 */
final class LandmarkScreen extends Screen {
	static final int W = 260, PAD = 10, BOX_H = 18, GAP = 4, CELL_H = 16, COLS = 3, BUTTON_H = 16;

	private final BlockPos pos;
	private final boolean mine;
	private final String startName;
	private Landmarks.Kind kind;
	private String song;
	private @Nullable EditBox name;
	private final List<FlatButton> kinds = new ArrayList<>();

	private LandmarkScreen(Landmarks.Open open) {
		super(Component.translatable("gui.jaymoskingdoms.landmark.title"));
		this.pos = open.pos();
		this.mine = open.mine();
		this.startName = open.name();
		this.kind = Landmarks.Kind.of(open.kind());
		this.song = open.song();
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Landmarks.Open.TYPE, (payload, context) -> context.client().gui.setScreen(new LandmarkScreen(payload)));
	}

	private int rows() {
		return (Landmarks.Kind.values().length + COLS - 1) / COLS;
	}

	private int panelH() {
		return this.mine ? 30 + BOX_H + 18 + rows() * (CELL_H + GAP) + 4 + BUTTON_H + 8 + BUTTON_H + PAD : 30 + 14 + 14 + 14 + PAD;
	}

	@Override
	protected void init() {
		this.kinds.clear();
		if (!this.mine) {
			return;
		}
		int left = (this.width - W) / 2, top = (this.height - panelH()) / 2;
		int y = top + 30;
		this.name = new EditBox(this.font, left + PAD, y, W - 2 * PAD, BOX_H, Component.translatable("gui.jaymoskingdoms.landmark.name"));
		this.name.setMaxLength(Landmarks.NAME_MAX);
		this.name.setHint(Component.translatable("gui.jaymoskingdoms.landmark.name_hint"));
		this.name.setValue(this.startName);
		addRenderableWidget(this.name);
		y += BOX_H + 18;
		int cellW = (W - 2 * PAD - (COLS - 1) * GAP) / COLS;
		Landmarks.Kind[] all = Landmarks.Kind.values();
		for (int i = 0; i < all.length; i++) {
			Landmarks.Kind k = all[i];
			int x = left + PAD + (i % COLS) * (cellW + GAP), yy = y + (i / COLS) * (CELL_H + GAP);
			FlatButton b = addRenderableWidget(FlatButton.builder(Component.translatable("landmark.jaymoskingdoms.kind." + k.key()), button -> {
				this.kind = k;
				refresh();
			}).bounds(x, yy, cellW, CELL_H).build());
			this.kinds.add(b);
		}
		y += rows() * (CELL_H + GAP) + 4;
		addRenderableWidget(FlatButton.builder(songLabel(), b -> {
			int i = Landmarks.SONGS.indexOf(this.song);
			this.song = i + 1 >= Landmarks.SONGS.size() ? "" : Landmarks.SONGS.get(i + 1);
			b.setMessage(songLabel());
		}).bounds(left + PAD, y, W - 2 * PAD, BUTTON_H).build());
		y += BUTTON_H + 8;
		int half = (W - 2 * PAD - GAP) / 2;
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.landmark.save"), b -> save())
			.bounds(left + PAD, y, half, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.landmark.cancel"), b -> onClose())
			.bounds(left + PAD + half + GAP, y, half, BUTTON_H).build());
		setInitialFocus(this.name);
		refresh();
	}

	/** "Song: Greenlands", or "Song: none". */
	private Component songLabel() {
		return Component.translatable("gui.jaymoskingdoms.landmark.song", songName(this.song));
	}

	static Component songName(String song) {
		return Component.translatable(song.isEmpty() ? "gui.jaymoskingdoms.landmark.no_song" : "landmark.jaymoskingdoms.song." + song);
	}

	/** The chosen kind's button can't be pressed again, so it reads as the one picked. */
	private void refresh() {
		Landmarks.Kind[] all = Landmarks.Kind.values();
		for (int i = 0; i < this.kinds.size() && i < all.length; i++) {
			this.kinds.get(i).active = all[i] != this.kind;
		}
	}

	private void save() {
		ClientPlayNetworking.send(new Landmarks.Save(this.pos, this.name == null ? this.startName : this.name.getValue(), this.kind.key(), this.song));
		onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int left = (this.width - W) / 2, top = (this.height - panelH()) / 2;
		Ui.panel(graphics, left, top, W, panelH(), Ui.GOLD);
		Ui.line(graphics, this.font, this.title, left + PAD, top + 8, W - 2 * PAD, Ui.GOLD);
		Component kindName = Component.translatable("landmark.jaymoskingdoms.kind." + this.kind.key());
		if (this.mine) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.landmark.why"), left + PAD, top + 18, W - 2 * PAD, Ui.DIM);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.landmark.kind", kindName), left + PAD, top + 30 + BOX_H + 5,
				W - 2 * PAD, Ui.DIM);
		} else {
			Component shown = this.startName.isBlank() ? Component.translatable("gui.jaymoskingdoms.landmark.unnamed") : Component.literal(this.startName);
			Ui.line(graphics, this.font, shown, left + PAD, top + 30, W - 2 * PAD, Ui.GOLD);
			Ui.line(graphics, this.font, kindName, left + PAD, top + 44, W - 2 * PAD, Ui.DIM);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.landmark.song", songName(this.song)), left + PAD, top + 58,
				W - 2 * PAD, Ui.DIM);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
