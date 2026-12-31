package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.animals.AnimalHails;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.Likes;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Temperaments;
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
	/** What you've found out they like: their temper, likes, dislikes, favourite gifts. */
	static final int TEMPER = 0xFFC8C0E8, LIKED = 0xFFA8E0A0, DISLIKED = 0xFFE8A090, GIFTS = 0xFFF0D080;

	private WheelCentre() {
	}

	/** One line: words and colour. */
	public record Line(Component text, int colour) {
	}

	/**
	 * Who they are in one line (Andy's picks h5 and t6, 2026-12-25: the card folded to a line): their name, a mood dot's
	 * colour and the mood's word (null when there's none to tell), your hearts with them (null: none to show) and the latest
	 * change in them (0: none lately).
	 */
	public record Brief(Component name, int mood, @Nullable Component feeling, @Nullable Integer hearts, int recent) {
	}

	/** {@code who} in one line; {@code tension} as for {@link #lines}. */
	public static Brief brief(LivingEntity who, int tension) {
		long known = HailsClient.known(who);
		if ((known & AnimalHails.ANIMAL) != 0L) {
			if ((known & AnimalHails.FRIGHTENED) != 0L) {
				return new Brief(who.getDisplayName(), HailsClient.SQUARED, Component.translatable("gui.jaymoskingdoms.wheel.animal.frightened"), null, 0);
			}
			if ((known & AnimalHails.WARY) != 0L) {
				return new Brief(who.getDisplayName(), HailsClient.TENSE, Component.translatable("gui.jaymoskingdoms.wheel.animal.wary"), null, 0);
			}
			return new Brief(who.getDisplayName(), LIKED, Component.translatable("gui.jaymoskingdoms.wheel.mood.calm"), null, 0);
		}
		Player me = Minecraft.getInstance().player;
		Component mood = McaCompat.LOADED ? McaTalkFace.mood(who) : null;
		int colour = LIKED;
		Component feeling = null;
		if (tension >= Hails.SQUARE) {
			colour = HailsClient.SQUARED;
			feeling = Component.translatable("gui.jaymoskingdoms.wheel.mood.squared");
		} else if (tension >= Hails.TENSE) {
			colour = HailsClient.TENSE;
			feeling = Component.translatable("gui.jaymoskingdoms.wheel.mood.tense");
		} else if (mood != null) {
			var c = mood.getStyle().getColor();
			colour = c == null ? PLAIN : 0xFF000000 | c.getValue();
			feeling = mood;
		} else if (tension >= 0) {
			feeling = Component.translatable("gui.jaymoskingdoms.wheel.mood.calm");
		}
		Integer hearts = McaCompat.LOADED && me != null ? McaTalkFace.hearts(who, me) : null;
		return new Brief(who.getDisplayName(), colour, feeling, hearts, hearts == null ? 0 : HeartPopsClient.recent(who.getId()));
	}

	/** The lines for {@code who}; {@code tension} (0 to {@link Hails#MOST}, -1 unknown) words their mood when MCA has none. */
	public static List<Line> lines(LivingEntity who, int tension) {
		List<Line> out = new ArrayList<>();
		Player me = Minecraft.getInstance().player;
		out.add(new Line(who.getDisplayName(), NAME));
		long known = HailsClient.known(who);
		if ((known & AnimalHails.ANIMAL) != 0L) {
			// (Andy, 2026-12-04: an animal on the wheel) whose it is, and how it feels about you
			animal(out, known);
			return out;
		}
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
		likes(out, known);
		return out;
	}

	/** An animal's lines (AnimalHails#packed): yours or someone's, then calm, wary of you or frightened. */
	private static void animal(List<Line> out, long known) {
		if ((known & AnimalHails.YOURS) != 0L) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.animal.yours"), PLAIN));
		} else if ((known & AnimalHails.THEIRS) != 0L) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.animal.theirs"), PLAIN));
		}
		if ((known & AnimalHails.FRIGHTENED) != 0L) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.animal.frightened"), HailsClient.SQUARED));
		} else if ((known & AnimalHails.WARY) != 0L) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.animal.wary"), HailsClient.TENSE));
		} else {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.mood.calm"), PLAIN));
		}
	}

	/**
	 * (Andy's picks E5 and E7) What you've found out of what they like, only here (Andy: "shown on the wheel centre only"):
	 * their temper, then a line each of likes, dislikes and favourite gifts, as far as you know them.
	 */
	private static void likes(List<Line> out, long known) {
		if (known == 0L) {
			return;
		}
		Temperaments.Temperament t = Likes.unpackTemper(known);
		if (t != null) {
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel.temper", Component.translatable("temperament.jaymoskingdoms." + t.key())), TEMPER));
		}
		String[] heads = {"likes", "dislikes", "gifts"};
		int[] colours = {LIKED, DISLIKED, GIFTS};
		for (int h = 0; h < heads.length; h++) {
			Likes.Thing a = Likes.unpack(known, h * 2), b = Likes.unpack(known, h * 2 + 1);
			if (a == null && b == null) {
				continue;
			}
			Component things = a != null && b != null
				? Component.translatable("gui.jaymoskingdoms.wheel.and", thing(a), thing(b))
				: thing(a != null ? a : b);
			out.add(new Line(Component.translatable("gui.jaymoskingdoms.wheel." + heads[h], things), colours[h]));
		}
	}

	private static Component thing(Likes.Thing t) {
		return Component.translatable("likes.jaymoskingdoms.thing." + t.key());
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
			// (darkened to read on the vanilla look's grey disc, TalkLook)
			TalkLook.text(g, font, s, cx - font.width(s) / 2, y, l.colour());
			y += high;
		}
	}
}
