package com.jaymospowers.client.power.xenoform;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.level.LevelPages;
import com.jaymospowers.client.level.RowsPage;
import com.jaymospowers.power.xenoform.BandStyle;
import com.jaymospowers.power.xenoform.BandUpgrades;
import com.jaymospowers.power.xenoform.XenoBandItem;
import com.jaymospowers.power.xenoform.XenoForm;
import com.jaymospowers.power.xenoform.XenoForms;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.xenoform.XenoformState;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.123, Xeno-Band patch 7) The band's page (B as yourself), now a tab of the leveling window beside your power (Andy's
 * leveling picks, 2026-12-26: "bring Xenoform into the new window"). <b>Skills</b>: band points (from mastery) spent on quick
 * change, the death save, scan reach, a bigger charge and a faster recharge. <b>Modules</b>: the modules the band has learned
 * from plans, fitted into its {@link BandUpgrades#SLOTS} slots once reforged. <b>Aliens</b>: forget one, or wipe the band clean (each asks twice).
 * (0.18.126, patch 9) <b>Looks</b>: the band's glow, its face plate and spikes, and each alien's look ({@link BandStyle}), on
 * you beside it. Every button goes to the server ({@link BandUpgrades.Action}), which only listens while you are yourself.
 */
public final class BandPage extends RowsPage {
	private static final String ID = "band";
	private static final int COLOUR = 0x5CF07A, ACCENT = 0xFF000000 | COLOUR;
	private static final String[] LISTS = {"skills", "modules", "aliens", "looks"};
	private static final int SKILLS = 0, MODULES = 1, ALIENS = 2;

	/** An alien (or "wipe") clicked once: the next click on it does it. */
	private @Nullable String armed;

	private BandPage() {
	}

	static void register() {
		new BandPage().register(ID, 1, () -> new ItemStack(XenoBandItem.BAND), Component.translatable("screen.jaymospowers.band"), () -> COLOUR,
			() -> Minecraft.getInstance().player != null && XenoformPower.has(Minecraft.getInstance().player),
			() -> Component.translatable("screen.jaymospowers.level.customize"),
			() -> Minecraft.getInstance().gui.setScreen(com.jaymospowers.client.costume.CostumeScreen.plan(Minecraft.getInstance().gui.screen())));
		// (the server answers every button with this too: the window is already up then)
		ClientPlayNetworking.registerGlobalReceiver(BandUpgrades.Open.TYPE, (payload, context) -> {
			if (!LevelPages.showing(ID)) {
				LevelPages.open(ID);
			}
		});
	}

	private static Component text(String key, Object... args) {
		return Component.translatable("screen.jaymospowers.band." + key, args);
	}

	private Act act(Component label, boolean active, LocalPlayer player, String what, String arg) {
		return new Act(label, active && !XenoformState.transformed(player), () -> {
			this.armed = null;
			ClientPlayNetworking.send(new BandUpgrades.Action(what, arg));
		});
	}

	/** A button that asks twice. */
	private Act sure(String key, String sureKey, LocalPlayer player, String what, String arg) {
		String mark = arg.isEmpty() ? what : arg;
		return mark.equals(this.armed) ? act(text(sureKey).copy().withStyle(ChatFormatting.RED), true, player, what, arg)
			: new Act(text(key), !XenoformState.transformed(player), () -> this.armed = mark);
	}

	@Override
	protected void turned() {
		this.armed = null;
	}

	@Override
	protected List<Component> lists() {
		List<Component> out = new ArrayList<>();
		for (String list : LISTS) {
			out.add(text("tab." + list));
		}
		return out;
	}

	@Override
	protected Component help(LocalPlayer player, int list) {
		return text("help." + LISTS[list]);
	}

	@Override
	protected Component purse(LocalPlayer player, int list) {
		if (XenoformState.transformed(player)) {
			return text("as_yourself");
		}
		BandUpgrades.Upgrades up = BandUpgrades.get(player);
		return switch (list) {
			case SKILLS -> text("sub.points", BandUpgrades.points(player), BandUpgrades.earned(player));
			case MODULES -> up.reforged() ? text("sub.slots", up.fitted().size(), BandUpgrades.SLOTS) : text("sub.unforged");
			case ALIENS -> text("sub.aliens", XenoformState.band(player).unlocked().size());
			default -> text("sub.looks");
		};
	}

	@Override
	protected List<Act> extras(LocalPlayer player, int list) {
		return list == ALIENS ? List.of(sure("wipe", "wipe_sure", player, "wipe", "")) : List.of();
	}

	@Override
	protected List<Row> rows(LocalPlayer player, int list) {
		List<Row> rows = new ArrayList<>();
		BandUpgrades.Upgrades up = BandUpgrades.get(player);
		switch (list) {
			case SKILLS -> {
				int points = BandUpgrades.points(player);
				for (BandUpgrades.Skill s : BandUpgrades.Skill.values()) {
					int rank = up.rank(s);
					boolean owned = rank >= s.ranks;
					rows.add(new Row(s.id, s.title(), rank > 0 ? ACCENT : UiStyle.TEXT, Component.literal(rank + "/" + s.ranks), rank / (float)s.ranks,
						Component.translatable("band.jaymospowers.skill." + s.id + ".desc"),
						List.of(act(owned ? text("owned") : text("buy", s.cost), !owned && points >= s.cost, player, "buy", s.id))));
				}
			}
			case MODULES -> {
				for (BandUpgrades.Module m : BandUpgrades.Module.values()) {
					boolean known = up.knows(m), fitted = up.fitted().contains(m.id);
					rows.add(new Row(m.id, known ? m.title() : text("unknown"), up.fits(m) ? ACCENT : known ? UiStyle.TEXT : UiStyle.HINT, Component.empty(), -1.0F,
						known ? Component.translatable("band.jaymospowers.module." + m.id + ".desc") : text("unknown.desc"),
						List.of(act(text(fitted ? "unfit" : "fit"), up.reforged() && known && (fitted || up.fitted().size() < BandUpgrades.SLOTS), player,
							fitted ? "unfit" : "fit", m.id))));
				}
			}
			case ALIENS -> {
				for (String id : XenoformState.band(player).unlocked()) {
					XenoForm form = XenoForms.get(id);
					rows.add(new Row(id, form == null ? Component.literal(id) : form.name(), form == null ? UiStyle.TEXT : 0xFF000000 | form.color,
						Component.empty(), -1.0F, text("forget.desc"), List.of(sure("forget", "sure", player, "forget", id))));
				}
			}
			default -> looks(rows, player);
		}
		return rows;
	}

	/** (0.18.126) The glow, the plate, the spikes, then each of the band's aliens and its look. */
	private void looks(List<Row> rows, LocalPlayer player) {
		BandStyle.Style style = BandStyle.get(player);
		rows.add(new Row("glow", text("glow", Component.literal("\u25A0").withColor(BandStyle.glow(player))), ACCENT, Component.empty(), -1.0F, text("glow.desc"),
			List.of(act(text("change"), true, player, "glow", ""))));
		rows.add(new Row("plate", text("plate", Component.translatable("band.jaymospowers.plate." + style.plate())), ACCENT, Component.empty(), -1.0F, text("plate.desc"),
			List.of(act(text("change"), true, player, "plate", ""))));
		rows.add(new Row("spikes", text("spikes", text(style.spikes() ? "on" : "off")), ACCENT, Component.empty(), -1.0F, text("spikes.desc"),
			List.of(act(text(style.spikes() ? "take_off" : "put_on"), true, player, "spikes", ""))));
		for (String id : XenoformState.band(player).unlocked()) {
			XenoForm form = XenoForms.get(id);
			BandStyle.Look look = style.look(id);
			rows.add(new Row("look_" + id, form == null ? Component.literal(id) : form.name(), UiStyle.TEXT, Component.translatable("band.jaymospowers.look." + look.id),
				-1.0F, text("look.desc"), List.of(act(text("change"), true, player, "look", id))));
		}
	}
}
