package com.jaymospowers.client.power.darktide;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.power.darktide.DarktideNet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Darktide's soul menu (sprint + Z): the shadows you hold on the left, the one picked on the right.
 * <ul>
 * <li>Three wave tabs along the top: the tab left open is the wave a tap of C raises.</li>
 * <li>Click a shadow to look at it: give it a name, put it in the open wave (up to as many as can stand at once), set its
 * order (follow you, hold where it rises, guard where it rises) and its temper (fight what you fight, go for monsters,
 * never fight), or give it up into another of its kind (half its kills go to that one).</li>
 * </ul>
 * Closing the menu sends it all.
 */
public class DarktideSoulScreen extends Screen {
	private static final int ROW = 18, COLUMN_W = 128, PER_COLUMN = 8, DETAIL_W = 176, TABS = 20;
	private static final int ACCENT = 0xFF2E6FB0;
	private static final String[] NUMERALS = {"I", "II", "III"};

	private final List<DarktideNet.Soul> souls;
	private final List<TreeSet<Integer>> waves = new ArrayList<>();
	private final List<String> names = new ArrayList<>();
	private final List<Integer> orders = new ArrayList<>();
	private final List<Integer> tempers = new ArrayList<>();
	private final List<Integer> fusions = new ArrayList<>();
	/** Shadows given up into others (their places): hidden from the list. */
	private final Set<Integer> given = new HashSet<>();
	private final int max;
	/** For each wave, how many of it are up already (they keep their room in it). */
	private final List<Integer> up;
	private int active;
	private int selected = -1;
	/** Picking which shadow the selected one is given up into. */
	private boolean fusing;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): a right click off the buttons steps back to it. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();

	public DarktideSoulScreen(DarktideNet.Souls souls) {
		super(Component.translatable("screen.jaymospowers.darktide_souls"));
		this.souls = souls.souls();
		for (int w = 0; w < NUMERALS.length; w++) {
			this.waves.add(new TreeSet<>(w < souls.waves().size() ? souls.waves().get(w) : List.of()));
		}
		for (DarktideNet.Soul soul : this.souls) {
			this.names.add(soul.name());
			this.orders.add(soul.order());
			this.tempers.add(soul.temper());
		}
		this.max = souls.max();
		this.up = souls.up();
		this.active = Math.floorMod(souls.active(), NUMERALS.length);
		this.selected = this.souls.isEmpty() ? -1 : 0;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(DarktideNet.Souls.TYPE, (payload, ctx) -> ctx.client().gui.setScreen(new DarktideSoulScreen(payload)));
	}

	private int columns() {
		return Math.max(1, (this.souls.size() + PER_COLUMN - 1) / PER_COLUMN);
	}

	private int panelW() {
		return columns() * COLUMN_W + DETAIL_W + 16;
	}

	private int panelH() {
		return UiStyle.HEADER + TABS + Math.max(PER_COLUMN * ROW, 8 * ROW) + 10;
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int detailX() {
		return left() + 8 + columns() * COLUMN_W + 4;
	}

	private Component kind(int i) {
		Identifier id = Identifier.tryParse(this.souls.get(i).type());
		return id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id) ? BuiltInRegistries.ENTITY_TYPE.getValue(id).getDescription()
			: Component.literal(this.souls.get(i).type());
	}

	private Component label(int i) {
		Component name = this.names.get(i).isEmpty() ? kind(i) : Component.literal(this.names.get(i));
		Component shown = this.souls.get(i).rank() > 0 ? Component.translatable("screen.jaymospowers.darktide_souls.ranked", name, "*".repeat(this.souls.get(i).rank()))
			: name;
		return this.waves.get(this.active).contains(i) ? Component.translatable("screen.jaymospowers.darktide_souls.in_wave", shown) : shown;
	}

	@Override
	protected void init() {
		int x = left();
		int y = top() + UiStyle.HEADER;
		for (int w = 0; w < NUMERALS.length; w++) {
			int wave = w;
			FlatButton tab = FlatButton.builder(Component.translatable(w == this.active ? "screen.jaymospowers.darktide_souls.tab_open"
				: "screen.jaymospowers.darktide_souls.tab", NUMERALS[w], this.waves.get(w).size() + up(w), this.max), b -> {
					this.active = wave;
					this.fusing = false;
					rebuildWidgets();
				}).bounds(x + 8 + w * 88, y, 84, 16).build();
			if (w == this.active) {
				tab.accent(ACCENT);
			}
			addRenderableWidget(tab);
		}
		y += TABS;
		for (int i = 0; i < this.souls.size(); i++) {
			if (this.given.contains(i)) {
				continue;
			}
			int index = i;
			FlatButton row = FlatButton.builder(label(i), b -> pick(index))
				.bounds(x + 8 + (i / PER_COLUMN) * COLUMN_W, y + (i % PER_COLUMN) * ROW, COLUMN_W - 4, ROW - 2).build();
			if (index == this.selected) {
				row.accent(ACCENT);
			}
			addRenderableWidget(row);
		}
		if (this.selected < 0 || this.given.contains(this.selected)) {
			return;
		}
		int dx = detailX();
		int s = this.selected;
		EditBox name = new EditBox(this.font, dx, y, DETAIL_W - 8, 16, Component.translatable("screen.jaymospowers.darktide_souls.name"));
		name.setMaxLength(24);
		name.setHint(kind(s));
		name.setValue(this.names.get(s));
		name.setResponder(value -> this.names.set(s, value));
		addRenderableWidget(name);
		int by = y + 34;
		boolean in = this.waves.get(this.active).contains(s);
		addRenderableWidget(FlatButton.builder(Component.translatable(in ? "screen.jaymospowers.darktide_souls.wave_out" : "screen.jaymospowers.darktide_souls.wave_in",
			NUMERALS[this.active]), b -> {
				TreeSet<Integer> wave = this.waves.get(this.active);
				if (!wave.remove(s) && wave.size() + up(this.active) < this.max) {
					wave.add(s);
				}
				rebuildWidgets();
			}).bounds(dx, by, DETAIL_W - 8, 16).build());
		by += ROW;
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.darktide_souls.order." + this.orders.get(s)), b -> {
			this.orders.set(s, (this.orders.get(s) + 1) % 3);
			rebuildWidgets();
		}).bounds(dx, by, DETAIL_W - 8, 16).build());
		by += ROW;
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.darktide_souls.temper." + this.tempers.get(s)), b -> {
			this.tempers.set(s, (this.tempers.get(s) + 1) % 3);
			rebuildWidgets();
		}).bounds(dx, by, DETAIL_W - 8, 16).build());
		by += ROW;
		if (kin(s)) {
			FlatButton give = FlatButton.builder(Component.translatable(this.fusing ? "screen.jaymospowers.darktide_souls.give_pick"
				: "screen.jaymospowers.darktide_souls.give"), b -> {
					this.fusing = !this.fusing;
					rebuildWidgets();
				}).bounds(dx, by, DETAIL_W - 8, 16).build();
			if (this.fusing) {
				give.accent(ACCENT);
			}
			addRenderableWidget(give);
		}
	}

	private int up(int wave) {
		return wave < this.up.size() ? this.up.get(wave) : 0;
	}

	/** Whether two listed shadows can be one given up into the other: the same kind, and neither a villager's. */
	private boolean fusable(int a, int b) {
		return a != b && !this.given.contains(a) && !this.given.contains(b) && !this.souls.get(a).villager() && !this.souls.get(b).villager()
			&& this.souls.get(a).type().equals(this.souls.get(b).type());
	}

	/** Whether another shadow of the selected one's kind is still listed (so it can be given up into one). */
	private boolean kin(int s) {
		for (int i = 0; i < this.souls.size(); i++) {
			if (fusable(s, i)) {
				return true;
			}
		}
		return false;
	}

	/** A shadow clicked in the list: picked to look at, or (giving one up) the one it goes into. */
	private void pick(int index) {
		if (this.fusing && this.selected >= 0 && fusable(this.selected, index)) {
			this.fusions.add(this.selected);
			this.fusions.add(index);
			this.given.add(this.selected);
			for (TreeSet<Integer> wave : this.waves) {
				wave.remove(this.selected);
			}
			this.selected = index;
		} else {
			this.selected = index;
		}
		this.fusing = false;
		rebuildWidgets();
	}

	@Override
	public void removed() {
		if (ClientPlayNetworking.canSend(DarktideNet.SoulsDone.TYPE)) {
			List<List<Integer>> picked = new ArrayList<>();
			for (TreeSet<Integer> wave : this.waves) {
				picked.add(new ArrayList<>(wave));
			}
			ClientPlayNetworking.send(new DarktideNet.SoulsDone(new ArrayList<>(this.names), new ArrayList<>(this.orders), new ArrayList<>(this.tempers),
				new ArrayList<>(this.fusions), picked, this.active));
		}
		super.removed();
	}

	@Override
	public boolean mouseClicked(final net.minecraft.client.input.MouseButtonEvent event, final boolean doubleClick) {
		if (getChildAt(event.x(), event.y()).isEmpty() && com.jaymospowers.client.WheelMenu.back(fromWheel, event)) {
			// opened from the ] wheel: a right click off the buttons steps back out to it (what was changed is kept, as on Esc)
			onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Asks the server for the soul menu, as Sneak + Z does: the ] wheel's Utility ring (it opens when the server answers). */
	public static void request() {
		if (ClientPlayNetworking.canSend(DarktideNet.OpenSouls.TYPE)) {
			ClientPlayNetworking.send(new DarktideNet.OpenSouls());
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		UiStyle.panel(graphics, x, y, panelW(), panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, panelW(), null, this.title,
			Component.translatable(this.souls.isEmpty() ? "screen.jaymospowers.darktide_souls.none" : "screen.jaymospowers.darktide_souls.sub", this.max), ACCENT, 0);
		if (this.selected >= 0 && !this.given.contains(this.selected)) {
			DarktideNet.Soul soul = this.souls.get(this.selected);
			Component rank = Component.translatable("screen.jaymospowers.darktide_souls.rank", kind(this.selected), soul.rank(), soul.kills());
			graphics.text(this.font, rank, detailX(), y + UiStyle.HEADER + TABS + 20, 0xFFB8C8E0);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
