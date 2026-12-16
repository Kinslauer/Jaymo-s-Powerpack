package com.jaymoskingdoms.client;

import java.util.Optional;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Feeling written into a line (Andy's pick d2, after the inline tags of Mebahel's quest talk; ideas only): a talk line can
 * carry {@code {shake}scared words{/shake}}, {@code {sway}drunk or sung words{/sway}} and {@code {item:minecraft:bread}}
 * (the thing's own name, in colour). In a talk box ({@link TypedLine}) shaking words tremble and swaying ones bob; a pause
 * on "..." and a jolt on a "!" need no mark. Everywhere else the line turns up (a bubble, the chat) the marks are taken
 * out and the words read plain ({@link #plain}). Meant to be used sparingly.
 */
public final class TalkMarks {
	/** The marks on a styled run of letters (kept in the style's insertion, which a talk line never uses otherwise). */
	public static final String SHAKE = "jk:shake", SWAY = "jk:sway";
	/** An item named in a line. */
	static final ChatFormatting ITEM = ChatFormatting.GOLD;

	private TalkMarks() {
	}

	static void register() {
		ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> marked(message.getString()) ? plain(message) : message);
	}

	/** Whether {@code s} has a mark in it. */
	static boolean marked(String s) {
		return s.indexOf('{') >= 0 && (s.contains("{shake}") || s.contains("{sway}") || s.contains("{item:"));
	}

	/** {@code text} with its marks made into styles (shake, sway, an item's name in colour); unmarked text as it is. */
	public static Component parse(Component text) {
		String s = text.getString();
		if (!marked(s)) {
			return text;
		}
		MutableComponent out = Component.empty().withStyle(text.getStyle());
		String mark = null;
		int i = 0;
		StringBuilder run = new StringBuilder();
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == '{') {
				int end = s.indexOf('}', i);
				if (end > i) {
					String tag = s.substring(i + 1, end);
					if (tag.equals("shake") || tag.equals("sway") || tag.equals("/shake") || tag.equals("/sway") || tag.startsWith("item:")) {
						flush(out, run, mark);
						if (tag.startsWith("item:")) {
							out.append(item(tag.substring(5)).withStyle(st -> st.withColor(ITEM).withInsertion(null)));
						} else {
							mark = tag.startsWith("/") ? null : "jk:" + tag;
						}
						i = end + 1;
						continue;
					}
				}
			}
			run.append(c);
			i++;
		}
		flush(out, run, mark);
		return out;
	}

	private static void flush(MutableComponent out, StringBuilder run, String mark) {
		if (run.length() > 0) {
			String words = run.toString();
			out.append(Component.literal(words).withStyle(st -> st.withInsertion(mark)));
			run.setLength(0);
		}
	}

	private static MutableComponent item(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? Component.literal(id) : BuiltInRegistries.ITEM.getOptional(key).map(i -> Component.translatable(i.getDescriptionId())).orElse(Component.literal(id));
	}

	/** {@code text} with its marks taken out (an item's mark becomes its name), each run keeping its own style. */
	public static Component plain(Component text) {
		if (!marked(text.getString())) {
			return text;
		}
		MutableComponent out = Component.empty();
		text.visit((style, words) -> {
			out.append(Component.literal(strip(words)).withStyle(style));
			return Optional.empty();
		}, Style.EMPTY);
		return out;
	}

	/** {@code s} with its marks taken out. */
	static String strip(String s) {
		if (!marked(s)) {
			return s;
		}
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < s.length()) {
			int end = s.charAt(i) == '{' ? s.indexOf('}', i) : -1;
			if (end > i) {
				String tag = s.substring(i + 1, end);
				if (tag.startsWith("item:")) {
					out.append(item(tag.substring(5)).getString());
					i = end + 1;
					continue;
				}
				if (tag.equals("shake") || tag.equals("sway") || tag.equals("/shake") || tag.equals("/sway")) {
					i = end + 1;
					continue;
				}
			}
			out.append(s.charAt(i));
			i++;
		}
		return out.toString();
	}

	/** How far (GUI pixels, x then y) letter {@code index} of a run marked {@code mark} stands off its place at {@code millis}. */
	static int[] offset(String mark, int index, long millis) {
		float t = millis / 1000.0F;
		if (SHAKE.equals(mark)) {
			// a tremble: each letter its own, quick and small
			int h = (int) (millis / 50L) * 31 + index * 17;
			return new int[] {Math.floorMod(h * 7, 3) - 1, Math.floorMod(h * 13, 3) - 1};
		}
		if (SWAY.equals(mark)) {
			// a slow bob along the words, as a song or a drink carries them
			return new int[] {0, Math.round(Mth.sin(t * 4.0F + index * 0.45F) * 1.5F)};
		}
		return new int[] {0, 0};
	}

	/** Whether any letter of {@code row} is marked to move. */
	static boolean moves(net.minecraft.util.FormattedCharSequence row) {
		boolean[] any = {false};
		row.accept((index, style, codePoint) -> {
			String ins = style.getInsertion();
			if (SHAKE.equals(ins) || SWAY.equals(ins)) {
				any[0] = true;
				return false;
			}
			return true;
		});
		return any[0];
	}

}
