package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.McaCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The middle of a talk wheel (the lock-on's, {@link HailsClient}, and MCA's talk, {@code McaDialogueBoxMixin}), as in
 * Andy's gif (2026-12-01): who they are, their mood, and where you stand with them, with your hearts and the latest change
 * in them ({@link HeartPopsClient#recent}).
 */
public final class WheelCentre {
	/** Hearts at which one you know is an acquaintance, a friend, a close friend; below 0 they dislike you, below -20 loathe you. */
	static final int ACQUAINTANCE = 0, FRIEND = 25, CLOSE = 60, LOATHE = -20;
	static final int NAME = 0xFFFFD27A, PLAIN = 0xFFE0E0E0, HEART = 0xFFFF6A80;

	private WheelCentre() {
	}

	/** One line: words and colour. */
	public record Line(Component text, int colour) {
	}

	/** The lines for {@code who}; {@code tension} (0 to {@link Hails#MOST}, -1 unknown) words their mood when MCA has none. */
	public static List<Line> lines(LivingEntity who, int tension) {
		List<Line> out = new ArrayList<>();
		Player me = Minecraft.getInstance().player;
		out.add(new Line(who.getDisplayName(), NAME));
		Component mood = McaCompat.LOADED ? McaTalkFace.mood(who) : null;
		if (tension >= Hails.SQUARE) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.mood.squared"), HailsClient.SQUARED));
		} else if (tension >= Hails.TENSE) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.mood.tense"), HailsClient.TENSE));
		} else if (mood != null) {
			var c = mood.getStyle().getColor();
			out.add(new Line(mood, c == null ? PLAIN : 0xFF000000 | c.getValue()));
		} else if (tension >= 0) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.mood.calm"), PLAIN));
		}
		Integer hearts = McaCompat.LOADED && me != null ? McaTalkFace.hearts(who, me) : null;
		String standing = standing(who, hearts);
		if (standing != null) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.standing." + standing), PLAIN));
		}
		if (hearts != null) {
			int recent = HeartPopsClient.recent(who.getId());
			Component line = Component.translatable("gui.jaymoskingdoms.wheel.hearts", hearts);
			out.add(new Line(line, HEART));
			if (recent != 0) {
				out.add(new Line(HeartPopsClient.label(recent), 0xFF000000 | HeartPopsClient.colour(recent)));
			}
		}
		return out;
	}

	/** Stranger, acquaintance, friend and so on; null for one it means nothing to (a raider, a beast). */
	private static @Nullable String standing(LivingEntity who, @Nullable Integer hearts) {
		if (who instanceof Player) {
			return Introductions.knownHere(who) ? null : "stranger";
		}
		if (hearts == null) {
			return null;
		}
		if (!Introductions.knownHere(who)) {
			return "stranger";
		}
		return hearts < LOATHE ? "loathed" : hearts < ACQUAINTANCE ? "disliked" : hearts < FRIEND ? "acquaintance" : hearts < CLOSE ? "friend" : "close";
	}

	/** Draws {@code lines} centred on ({@code cx}, {@code cy}), each cut to {@code width}. */
	public static void draw(GuiGraphicsExtractor g, Font font, List<Line> lines, int cx, int cy, int width) {
		int high = font.lineHeight + 1;
		int y = cy - lines.size() * high / 2 + 1;
		for (Line l : lines) {
			String s = Ui.cut(font, l.text().getString(), width);
			g.text(font, s, cx - font.width(s) / 2, y, l.colour());
			y += high;
		}
	}
}
