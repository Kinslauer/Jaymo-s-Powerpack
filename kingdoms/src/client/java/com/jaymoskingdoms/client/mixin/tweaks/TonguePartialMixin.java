package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.Languages;
import com.jaymoskingdoms.TongueWords;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A townsperson's line to one who doesn't speak their tongue yet ({@link Languages#FOREIGN_LINE},
 * {@link Languages#PARTIAL_LINE}) is put into the words this player hears ({@link TongueWords}): the line looked up in
 * this client's own language, then the words they've learned kept and the rest put into the speaker's tongue, its names
 * and gestures as they are. Done where any line is turned into text, so it holds in our bubbles and talk box, in MCA's
 * talk box and in chat alike (Andy's picks l1-l3, 2026-12-18).
 */
@Mixin(TranslatableContents.class)
abstract class TonguePartialMixin {
	@Shadow
	@Final
	private String key;

	@Shadow
	@Final
	private Object[] args;

	@ModifyArg(method = "decompose", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/chat/contents/TranslatableContents;decomposeTemplate(Ljava/lang/String;Ljava/util/function/Consumer;)V"), index = 0)
	private String jaymoskingdoms$heard(String template) {
		if (!this.key.equals(Languages.FOREIGN_LINE) && !this.key.equals(Languages.PARTIAL_LINE) || this.args.length < 3) {
			return template;
		}
		Languages.Tongue tongue = null;
		String id = jaymoskingdoms$text(this.args[0]);
		for (Languages.Tongue t : Languages.Tongue.values()) {
			if (t.id().equals(id)) {
				tongue = t;
			}
		}
		int points;
		try {
			points = Integer.parseInt(jaymoskingdoms$text(this.args[1]).strip());
		} catch (NumberFormatException e) {
			return template;
		}
		if (tongue == null || !(this.args[2] instanceof Component words)) {
			return template;
		}
		Set<String> names = new HashSet<>();
		jaymoskingdoms$names(words, names, 0);
		// (the line is a template no more: its own % signs kept as they are)
		return TongueWords.heard(tongue, points, words.getString(), names).replace("%", "%%");
	}

	/** An argument as text. */
	@Unique
	private static String jaymoskingdoms$text(Object arg) {
		return arg instanceof Component c ? c.getString() : String.valueOf(arg);
	}

	/** The names {@code words} was given (a town, a person: the arguments that are capitalised words), into {@code names}. */
	@Unique
	private static void jaymoskingdoms$names(Component words, Set<String> names, int depth) {
		if (depth > 4) {
			return;
		}
		if (words.getContents() instanceof TranslatableContents tc) {
			for (Object arg : tc.getArgs()) {
				for (String w : jaymoskingdoms$text(arg).split("\\s+")) {
					String core = w.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
					if (!core.isEmpty() && Character.isUpperCase(core.charAt(0))) {
						names.add(core);
					}
				}
				if (arg instanceof Component c) {
					jaymoskingdoms$names(c, names, depth + 1);
				}
			}
		}
		for (Component part : words.getSiblings()) {
			jaymoskingdoms$names(part, names, depth + 1);
		}
	}
}
