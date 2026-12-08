package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairCuts;
import com.jaymoskingdoms.HairGrowth;
import com.jaymoskingdoms.client.MenuCompat;
import com.jaymoskingdoms.client.Ui;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Your hair page (Andy's pick B5), opened from a link on the Character page of the H menu (Andy: "this should be accessed
 * from the character page then, not a key"), and back there on Escape: how long your
 * hair is, roughly when it next grows, any tie or dye on it, and what the tools you carry let you do with it (all of them
 * in creative). The numbers come from the server ({@link HairGrowth.Info}), asked for when the page opens.
 */
public final class HairScreen extends Screen {
	private static final int W = 270, H = 244, PAD = 10, ROW = 18, HEAD = 36;
	private static final Identifier COMB = Identifier.fromNamespaceAndPath("mca", "comb");
	/** Jaymo's Powers' menu, reached by reflection ({@code MenuCompat}). */
	private static final String MENU = "com.jaymospowers.client.menu.MenuTabs";

	public HairScreen() {
		super(Component.translatable("menu.jaymoskingdoms.tab.hair"));
	}

	/** Whether the page is there: with MCA, whose look the hair is on. */
	public static boolean available() {
		return FabricLoader.getInstance().isModLoaded("mca");
	}

	@Override
	protected void init() {
		HairClient.info = null;
		ClientPlayNetworking.send(new HairGrowth.Ask());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Back to the Character page it was opened from. */
	@Override
	public void onClose() {
		try {
			Class.forName(MENU).getMethod("open", String.class).invoke(null, "character");
		} catch (ReflectiveOperationException | LinkageError e) {
			super.onClose();
		}
	}

	/** Puts "Your hair" on the Character page's Record panel (Jaymo's Powers' {@code MenuTabs.characterLink}), with MCA. */
	public static void link(Class<?> menu) {
		if (!available()) {
			return;
		}
		try {
			menu.getMethod("characterLink", java.util.function.Supplier.class, Runnable.class).invoke(null,
				(java.util.function.Supplier<Component>)() -> Component.translatable("gui.jaymoskingdoms.hair.link"),
				(Runnable)() -> Minecraft.getInstance().gui.setScreen(new HairScreen()));
		} catch (ReflectiveOperationException | LinkageError e) {
			// an older Powers without links: the hair page isn't reachable, but hair still grows and is cut
		}
	}

	private int left() {
		return MenuCompat.centre(this.width, W);
	}

	private int top() {
		return Math.max(MenuCompat.STRIP + 4, (this.height - H) / 2);
	}

	public int[] corner() {
		return new int[] {left(), top()};
	}

	private List<Component[]> rows(HairGrowth.Info info) {
		List<Component[]> rows = new ArrayList<>();
		float length = info.length();
		rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.length"), HairGrowth.lengthName(length)});
		if (info.rate() <= 0) {
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.grows"), Component.translatable("gui.jaymoskingdoms.hair.no_growth")});
		} else if (length >= HairCuts.BODY_ROWS) {
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.grows"), Component.translatable("gui.jaymoskingdoms.hair.full")});
		} else {
			float next = nextStep(length);
			int days = Math.max(1, Mth.ceil((next - length) / info.rate()));
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.grows"),
				Component.translatable("gui.jaymoskingdoms.hair.next", HairGrowth.lengthName(next), days)});
		}
		if (info.tie() != HairGrowth.UNTIED) {
			String tie = switch (info.tie()) {
				case HairGrowth.BUN -> "bun";
				case HairGrowth.TWO_TAILS -> "two_tails";
				case HairGrowth.BRAID -> "braid";
				case HairGrowth.TWO_BRAIDS -> "two_braids";
				case HairGrowth.TOPKNOT -> "topknot";
				case HairGrowth.QUEUE -> "queue";
				case HairGrowth.TWO_BUNS -> "two_buns";
				default -> "ponytail";
			};
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.tied"), Component.translatable("gui.jaymoskingdoms.hair.tie." + tie)});
		}
		if (info.beard() >= 0) {
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.beard"), HairGrowth.beardName(info.beard())});
		}
		if (info.dyeDays() > 0) {
			rows.add(new Component[] {Component.translatable("gui.jaymoskingdoms.hair.dye"), Component.translatable("gui.jaymoskingdoms.hair.dye_days", info.dyeDays())});
		}
		LocalPlayer player = Minecraft.getInstance().player;
		boolean all = player != null && player.isCreative();
		if (all || carries(HairGrowth.SCISSORS) || carries(Items.SHEARS)) {
			rows.add(tool("cut"));
		}
		if (info.beard() >= 0 && (all || carries(HairGrowth.RAZOR) || carries(HairGrowth.SCISSORS))) {
			rows.add(tool("shave"));
		}
		if (all || carries(HairGrowth.HAIR_TIE)) {
			rows.add(tool(length >= HairGrowth.TIE_LENGTH ? "tie" : "tie_short"));
		}
		if (all || BuiltInRegistries.ITEM.getOptional(COMB).map(this::carries).orElse(false)) {
			rows.add(tool("comb"));
		}
		if (all || carries(HairGrowth.SCISSORS) || carries(Items.SHEARS) || carries(HairGrowth.HAIR_TIE) || carries(HairGrowth.RAZOR)) {
			rows.add(tool("others"));
		}
		rows.add(tool("tailor"));
		return rows;
	}

	private static Component[] tool(String key) {
		return new Component[] {Component.translatable("gui.jaymoskingdoms.hair.tool." + key), Component.empty()};
	}

	/** The next length word up from {@code length} (rows). */
	private static float nextStep(float length) {
		float[] steps = {HairGrowth.FRINGE, 1.0F, HairGrowth.TIE_LENGTH, 7.0F, 10.0F, HairCuts.BODY_ROWS};
		for (float s : steps) {
			if (s > length) {
				return s;
			}
		}
		return HairCuts.BODY_ROWS;
	}

	private boolean carries(Item item) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && player.getInventory().contains(stack -> stack.is(item));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), w = W - 2 * PAD;
		Ui.panel(graphics, x, y, W, H, Ui.GOLD);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.hair.title"), x + PAD, y + 8, w, Ui.GOLD);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.hair.subtitle"), x + PAD, y + 20, w, Ui.DIM);
		Ui.rule(graphics, x + 6, x + W - 6, y + HEAD - 5);
		HairGrowth.Info info = HairClient.info;
		if (info == null || !info.mca()) {
			Ui.line(graphics, this.font, Component.translatable(info == null ? "gui.jaymoskingdoms.hair.asking" : "gui.jaymoskingdoms.hair.no_look"),
				x + PAD, y + HEAD + 4, w, Ui.DIM);
			return;
		}
		List<Component[]> rows = rows(info);
		for (int i = 0; i < rows.size(); i++) {
			int ry = y + HEAD + i * ROW;
			if (ry + ROW > y + H - 4) {
				break;
			}
			Component[] r = rows.get(i);
			Ui.row(graphics, x + PAD, ry, x + W - PAD, ry + ROW - 2, i, false);
			boolean tool = r[1].getString().isEmpty();
			Ui.line(graphics, this.font, r[0], x + PAD + 4, ry + 4, tool ? w - 8 : 90, tool ? Ui.TEXT : Ui.DIM);
			if (!tool) {
				Ui.lineRight(graphics, this.font, r[1], x + W - PAD - 4, ry + 4, w - 100, Ui.TEXT);
			}
		}
	}
}
