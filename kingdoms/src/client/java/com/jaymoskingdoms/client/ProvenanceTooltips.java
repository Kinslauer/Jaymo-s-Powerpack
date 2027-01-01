package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Artworks;
import com.jaymoskingdoms.player.gear.Heirlooms;
import com.jaymoskingdoms.player.gear.Provenance;
import com.jaymoskingdoms.Statues;
import com.jaymoskingdoms.StolenGoods;
import com.jaymoskingdoms.TakenGear;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The tooltip lines for where a thing came from ({@link Provenance}): one small line (how it was come by), and on Shift
 * the day, the place, the biome, the structure and who found it. Under it a stolen mark ({@link StolenGoods}) and an
 * heirloom's forebears ({@link Heirlooms}).
 */
final class ProvenanceTooltips {
	private ProvenanceTooltips() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			List<String> forebears = Heirlooms.FOREBEARS == null ? null : stack.get(Heirlooms.FOREBEARS);
			if (forebears != null && !forebears.isEmpty()) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.heirloom", String.join(", ", forebears)).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
			}
			Artworks.Work work = Artworks.WORK == null ? null : stack.get(Artworks.WORK);
			if (work != null) {
				// (a work of art: its grade and who painted or carved it, and on Shift the day it was finished)
				lines.add(Component.translatable("tooltip.jaymoskingdoms.work", Statues.isStatue(stack) ? Statues.gradeName(work) : Artworks.gradeName(work),
					Artworks.painterName(work))
					.withStyle(work.gradeOf() == Artworks.Grade.MASTER ? ChatFormatting.GOLD : ChatFormatting.GRAY));
				if (Minecraft.getInstance().hasShiftDown()) {
					lines.add(Component.translatable("tooltip.jaymoskingdoms.work.day", work.day()).withStyle(ChatFormatting.DARK_GRAY));
				}
			}
			Artworks.Canvas canvas = Artworks.CANVAS == null ? null : stack.get(Artworks.CANVAS);
			if (canvas != null) {
				// (a canvas from our easel with Immersive Paintings: its size, and the picture on it once painted)
				lines.add((canvas.painted()
					? Component.translatable("tooltip.jaymoskingdoms.canvas.painted", canvas.name().isBlank() ? "?" : canvas.name(), canvas.width(), canvas.height())
					: Component.translatable("tooltip.jaymoskingdoms.canvas.blank", canvas.width(), canvas.height())).withStyle(ChatFormatting.GRAY));
			}
			StolenGoods.Mark stolen = StolenGoods.STOLEN == null ? null : stack.get(StolenGoods.STOLEN);
			if (stolen != null) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.stolen", stolen.day()).withStyle(ChatFormatting.DARK_RED));
			}
			TakenGear.Taken taken = TakenGear.TAKEN == null ? null : stack.get(TakenGear.TAKEN);
			if (taken != null) {
				// (gear a looter, mugger, captor or goblin took off a player: whose it is, and where it was carried off to)
				var me = Minecraft.getInstance().player;
				lines.add((me != null && me.getUUID().equals(taken.owner())
					? Component.translatable("tooltip.jaymoskingdoms.taken.yours", taken.day())
					: Component.translatable("tooltip.jaymoskingdoms.taken.theirs", taken.name(), taken.day())).withStyle(ChatFormatting.DARK_RED));
				if (!taken.by().isEmpty()) {
					lines.add(Component.translatable("tooltip.jaymoskingdoms.taken.by", taken.by()).withStyle(ChatFormatting.DARK_GRAY));
				}
			}
			Provenance.Origin o = Provenance.ORIGIN == null ? null : stack.get(Provenance.ORIGIN);
			if (o == null) {
				return;
			}
			lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance." + o.source(), what(o)).withStyle(o.famous() ? ChatFormatting.GOLD : ChatFormatting.GRAY));
			if (!Minecraft.getInstance().hasShiftDown()) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.more").withStyle(ChatFormatting.DARK_GRAY));
				return;
			}
			lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.day", o.day()).withStyle(ChatFormatting.DARK_GRAY));
			o.pos().ifPresent(p -> lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.where", pretty(o.dimension()), p.getX(), p.getY(), p.getZ())
				.withStyle(ChatFormatting.DARK_GRAY)));
			if (!o.biome().isEmpty()) {
				Identifier biome = Identifier.tryParse(o.biome());
				lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.biome", biome == null ? Component.literal(o.biome())
					: Component.translatable("biome." + biome.getNamespace() + "." + biome.getPath())).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (!o.structure().isEmpty()) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.structure", pretty(o.structure())).withStyle(ChatFormatting.DARK_GRAY));
			}
			if (!o.finder().isEmpty() && !made(o.source())) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.provenance.finder", o.finder()).withStyle(ChatFormatting.DARK_GRAY));
			}
		});
	}

	/** Made by someone: the small line names them already. */
	private static boolean made(String source) {
		return Provenance.CRAFTED.equals(source) || Provenance.SMELTED.equals(source) || Provenance.SMITHED.equals(source);
	}

	/** The small line's one argument: the maker, the merchant, or the mob. */
	private static Component what(Provenance.Origin o) {
		if (made(o.source())) {
			return Component.literal(o.finder());
		}
		if (Provenance.MOB.equals(o.source()) || Provenance.BOSS.equals(o.source())) {
			Identifier id = Identifier.tryParse(o.detail());
			return id == null ? Component.literal(o.detail()) : Component.translatable("entity." + id.getNamespace() + "." + id.getPath());
		}
		return Component.literal(o.detail());
	}

	/** An id for showing: {@code minecraft:ancient_city} as "Ancient City". */
	private static String pretty(String id) {
		String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		path = path.substring(path.lastIndexOf('/') + 1);
		StringBuilder out = new StringBuilder();
		for (String word : path.split("_")) {
			if (!word.isEmpty()) {
				out.append(out.isEmpty() ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
			}
		}
		return out.toString();
	}
}
