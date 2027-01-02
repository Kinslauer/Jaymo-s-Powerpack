package com.jaymospowers.client.hud;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BodyMenu;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.finisher.Finishers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Andy (2026-11-23): "the player should now be prompted on screen for a stealth kill when eligible, actually, to reduce
 * confusion maybe a low profile floating menu with all the possible controls when in context, for example corpse lifting
 * looting, villager greetings and pickpocketing along with the aforementioned stealth kills". With the crosshair on
 * someone or something you can act on, a small see-through list at the right edge of the screen
 * ({@link HudZones#EDGE}, row {@link #ROW}; Andy, 2026-12-21, after OpenWar -
 * Z's hints: "put hints at the right"), each line hugging the edge, says what each key does to them now, in
 * {@link MoveHints}' look: "Shift + hold Left Button: stealth kill". Keys are the player's own bindings. It settles for
 * {@link #SETTLE_TICKS} before showing and fades out when the crosshair leaves, so a glance past someone shows nothing.
 * <p>
 * Powers' own lines: someone downed, tied or out cold (revive, drag, the body menu: {@link #body}), the stealth kill
 * (sneaking, behind one {@link Finishers#stealthKillable} who isn't after you) and a body lying loose (Jaymo's
 * Kitchen's {@link CorpseEntity}, an empty hand): drag it with a tap, lift it into your arms with sneak and a hold.
 * (Andy's picks, 2026-12-13) The interact key's prompt comes first ({@link #prompt}), on blocks too: search, pat out, open. Jaymo's Kingdoms adds its own (talking, trading, busy, picking a
 * pocket) through {@link #SHARE} in Fabric Loader's object share, as it does for the body menu: an
 * {@code Object[]} of {id, {@code BiFunction<Player, Entity, List<String[]>>}}, each line a {@link #line} array.
 */
public final class ContextHints {
	// ===== the knobs ================================================================================================
	/** The edge zone's row (rows are only an order: alone in the zone, the hints sit at its top). */
	public static final int ROW = 40;
	/** Ticks the same lines must hold before showing, and ticks to fade in or out. */
	static final int SETTLE_TICKS = 4, FADE_TICKS = 6;
	/** The most lines at once. */
	static final int MAX_LINES = 5;
	/** Line height and padding (gui pixels), and the opacity of the whole list (0-1). */
	static final int LINE = 10, PAD = 3;
	static final float OPACITY = 0.8F;
	// ================================================================================================================

	/** Where other mods hand in their lines (see the class note). */
	public static final String SHARE = "jaymos:context_hints";
	/** How a line's keys are worked: pressed once, or held. */
	public static final String TAP = "tap", HOLD = "hold";
	/**
	 * A line's tone, after {@link #TONE} on its {@code how} ({@code "hold:kill"}): what it does is drawn red for a kill,
	 * blue for a takedown, instead of white. Lines without one (other mods' too) stay as they were.
	 */
	public static final String TONE = ":", KILL = "kill", TAKEDOWN = "takedown";
	/**
	 * (Andy, 2026-12-17) Shift + hold left click: Kill, in red; Shift + hold right click: Spare, in blue, or with questioning
	 * there, "spare (hold on: question)" (finisher.TakedownsClient).
	 */
	static final String[] KILL_LINE = {HOLD + TONE + KILL, "jaymospowers.context.kill", "key.sneak", "key.attack"},
		SPARE_LINE = {HOLD + TONE + TAKEDOWN, "jaymospowers.context.spare", "key.sneak", "key.use"},
		QUESTION_LINE = {HOLD + TONE + TAKEDOWN, "jaymospowers.context.spare_question", "key.sneak", "key.use"};
	/** The kill's red and the takedown's blue. */
	private static final int KILL_COLOUR = 0xFF5050, TAKEDOWN_COLOUR = 0x5AA8FF;

	/** Lines from other mods, in the order they came. */
	private static final List<BiFunction<Player, Entity, List<String[]>>> SOURCES = new CopyOnWriteArrayList<>();

	private static String signature = "";
	private static List<String[]> shown = List.of();
	private static int steady;
	private static float fade, lastFade;
	/** The list's top as last drawn (gui px), and when (ms). */
	private static int topAt;
	private static long drawnAt;

	private ContextHints() {
	}

	/**
	 * A line: {@code how} ({@link #TAP} or {@link #HOLD}, the last key held), the lang key of what it does, and the
	 * key bindings pressed together by name ({@code key.sneak}, {@code key.use}).
	 */
	public static String[] line(String how, String action, String... keys) {
		String[] line = new String[keys.length + 2];
		line[0] = how;
		line[1] = action;
		System.arraycopy(keys, 0, line, 2, keys.length);
		return line;
	}

	/** From {@code JaymosPowersClient}. */
	@SuppressWarnings("unchecked")
	public static void init() {
		FabricLoader.getInstance().getObjectShare().put(SHARE, (Consumer<Object[]>) o -> SOURCES.add((BiFunction<Player, Entity, List<String[]>>) o[1]));
		ClientTickEvents.END_CLIENT_TICK.register(ContextHints::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("context_hints"), ContextHints::draw);
	}

	private static void tick(Minecraft minecraft) {
		lastFade = fade;
		LocalPlayer player = minecraft.player;
		List<String[]> now;
		if (player == null || !TipCard.enabled() || minecraft.gui.screen() != null || !player.isAlive() || player.isSpectator() || Finishers.busy(player)) {
			now = List.of();
		} else {
			// (Andy's picks, 2026-12-13) the interact key's prompt comes first, for whatever it's on, block or body
			String prompt = prompt();
			List<String[]> lines = minecraft.hitResult instanceof EntityHitResult hit ? lines(player, hit.getEntity()) : List.of();
			if (prompt == null) {
				now = lines;
			} else {
				now = new ArrayList<>();
				now.add(line(TAP, prompt, INTERACT_KEY));
				now.addAll(lines.size() >= MAX_LINES ? lines.subList(0, MAX_LINES - 1) : lines);
			}
			if (com.jaymospowers.client.finisher.TakedownsClient.available(minecraft)) {
				// (Andy, 2026-12-17) someone to take down in reach: Shift + left click kills (red), Shift + right click
				// spares (blue), first, each only when it can go
				List<String[]> with = new ArrayList<>();
				if (com.jaymospowers.client.finisher.TakedownsClient.killOffered(minecraft)) {
					with.add(KILL_LINE);
				}
				if (com.jaymospowers.client.finisher.TakedownsClient.spareOffered(minecraft)) {
					with.add(com.jaymospowers.client.finisher.TakedownsClient.questionOffered(minecraft) ? QUESTION_LINE : SPARE_LINE);
				}
				for (String[] line : now) {
					if (with.size() < MAX_LINES && !java.util.Arrays.equals(line, KILL_LINE) && !java.util.Arrays.equals(line, SPARE_LINE)
						&& !java.util.Arrays.equals(line, QUESTION_LINE)) {
						with.add(line);
					}
				}
				now = with;
			}
		}
		if (!now.isEmpty() && com.jaymospowers.client.fight.FightModeClient.active() && !downedInSights(minecraft)) {
			// (Andy 2026-12-19, pick c6) in combat mode the list only comes up over a downed foe (kill, spare, search), never
			// beside the crosshair on one still standing
			now = List.of();
		}
		if (!now.isEmpty() && com.jaymospowers.client.power.web.WebPowerClient.ticksLit(minecraft.player)) {
			// (Andy 2026-12-19, pick w4) Web's ticks gold or red (a web or the tendrils would take what's aimed at): the list
			// stands aside, so only the one mark is by the crosshair
			now = List.of();
		}
		StringBuilder sig = new StringBuilder();
		for (String[] line : now) {
			sig.append(String.join(",", line)).append(';');
		}
		steady = sig.toString().equals(signature) ? steady + 1 : 0;
		signature = sig.toString();
		boolean show = !now.isEmpty() && steady >= SETTLE_TICKS;
		if (show) {
			shown = now;
		}
		fade = Mth.clamp(fade + (show ? 1.0F : -1.0F) / FADE_TICKS, 0.0F, 1.0F);
		if (fade <= 0.0F) {
			shown = List.of();
		}
	}

	/** Whether the one under the crosshair, or the one a takedown would go on, is down (downed, tied, out cold). */
	private static boolean downedInSights(Minecraft minecraft) {
		if (minecraft.hitResult instanceof EntityHitResult hit && BodyMenu.body(hit.getEntity())) {
			return true;
		}
		LivingEntity candidate = com.jaymospowers.client.finisher.TakedownsClient.candidate(minecraft);
		return candidate != null && BodyMenu.body(candidate);
	}

	/** Kitchen's interact key ({@code com.jaymoskitchen.client.interact.InteractKey}). */
	static final String INTERACT_KEY = "key.jaymoskitchen.interact", PROMPT = "jaymoskitchen:interact_prompt";

	/** What the interact key does now (a lang key or text), as Kitchen shares it; an older Kitchen: nothing. */
	@SuppressWarnings("unchecked")
	private static @org.jspecify.annotations.Nullable String prompt() {
		try {
			if (FabricLoader.getInstance().getObjectShare().get(PROMPT) instanceof java.util.function.Supplier<?> f
				&& ((java.util.function.Supplier<Object[]>) f).get() instanceof Object[] o && o.length > 0 && o[0] instanceof String label) {
				return label;
			}
		} catch (RuntimeException e) {
			// (Kitchen's prompt failed: none this tick)
		}
		return null;
	}

	/** Everything the keys do to {@code target} now (at most {@link #MAX_LINES}). */
	private static List<String[]> lines(LocalPlayer player, Entity target) {
		List<String[]> list = new ArrayList<>();
		if (target == player || !player.isWithinEntityInteractionRange(target, 0.0)) {
			return list;
		}
		if (target instanceof com.jaymospowers.core.hats.LooseHat) {
			// a hat on the ground: on the head, or into the bag
			list.add(line(TAP, "jaymospowers.context.hat_on", "key.use"));
			list.add(line(TAP, "jaymospowers.context.hat_bag", "key.sneak", "key.use"));
			return list;
		}
		if (target instanceof CorpseEntity corpse) {
			corpse(player, corpse, list);
		} else if (BodyMenu.body(target) && player.getMainHandItem().isEmpty()) {
			// someone downed, tied up or out cold: what's done to them is a body's, so the other mods' lines (talk, trade) are left out
			body(player, (LivingEntity) target, list);
			return list.size() > MAX_LINES ? list.subList(0, MAX_LINES) : list;
		} else if (target instanceof LivingEntity body && !(body instanceof Mob mob && mob.isAggressive())) {
			// Andy (2026-12-08): "it is supposed to appear in the option box when it becomes possible, with a red or blue text
			// highlight for kill or takedown respectively": shown as soon as you stand behind them, sneaking or not, so you
			// know to crouch. Quiet Word's choke (the empty hand's, they live to be questioned) is the takedown; a weapon's
			// stealth kill, and Silent Snap's bare-handed one, the kill. The server also asks that they never saw you; a mob
			// that's after you shows it, the rest it keeps to itself.
			// (Andy, 2026-12-17) the kill on Shift + left click, the choke hold on Shift + right click
			if (Finishers.stealthKillable(player, body)) {
				list.add(KILL_LINE);
			}
			if (Finishers.canChoke(player, body)) {
				list.add(SPARE_LINE);
			}
		}
		// Andy (2026-11-26): "make it all empty hand": with something in hand (a fight, most likely) the people lines stay
		// away, though the clicks still work; only the stealth kill, which is the weapon's, shows then
		if (!player.getMainHandItem().isEmpty()) {
			return list;
		}
		if (target instanceof LivingEntity held && !(target instanceof CorpseEntity) && Carry.netted(held) && !Carry.isCarried(held)
			&& !Downed.isDowned(player) && !Carry.isCarried(player)) {
			// (Andy, 2026-12-13: "dragging netted or hogtied standing enemy mobs and players") netted: a click drags them
			list.add(line(TAP, "jaymospowers.context.drag", "key.use"));
		}
		for (BiFunction<Player, Entity, List<String[]>> source : SOURCES) {
			try {
				List<String[]> more = source.apply(player, target);
				if (more != null) {
					list.addAll(more);
				}
			} catch (RuntimeException e) {
				// (another mod's lines failed: leave them out this tick)
			}
		}
		return list.size() > MAX_LINES ? list.subList(0, MAX_LINES) : list;
	}

	/** A body lying loose, as Kitchen's {@code CorpseEntity#interact} answers an empty hand. */
	private static void corpse(LocalPlayer player, CorpseEntity corpse, List<String[]> list) {
		if (!player.getMainHandItem().isEmpty() || corpse.carrier() != null || corpse.dragger() != null || corpse.isTumbling() || corpse.falling()) {
			return;
		}
		if (corpse.isOnFire() && corpse.burns()) {
			// (patted out with the interact key: its prompt says so)
			return;
		}
		// Andy (2026-11-25): a body that can't be opened or has nothing left shows no search line, so nobody taps on and
		// on at it; arrows come out first, a tap each, and a picked-clean skeleton gives up its bones
		boolean animal = !corpse.isFish() && !corpse.isMachine() && corpse.clientBody() instanceof Animal;
		if (handSized(corpse)) {
			// Andy (2026-11-27): "there shouldnt be a lift prompt for something so light you could grab in hand like any
			// other item": a click takes it into the pack (any arrows out of it first), nothing to hold
			list.add(line(TAP, com.jaymoskitchen.archery.StuckArrows.total(corpse.arrows()) > 0
				? "jaymospowers.context.pull_arrow" : "jaymospowers.context.pick_up", "key.use"));
			return;
		}
		// Andy (2026-12-01): "there needs to be consistency": what's on it, always the same way, arrows in it or not
		// (Andy, 2026-12-04: "sneak right click tap should pull arrows and bone") sneak and a tap pulls an arrow, then a
		// skeleton's bone, and loots anything else
		int tap = tapDoes(corpse);
		boolean arrows = com.jaymoskitchen.archery.StuckArrows.total(corpse.arrows()) > 0;
		if (arrows) {
			list.add(line(TAP, "jaymospowers.context.pull_arrow", "key.sneak", "key.use"));
		} else if (!animal && tap == CORPSE_BONE) {
			list.add(line(TAP, "jaymospowers.context.take_bone", "key.sneak", "key.use"));
		} else if (!animal && tap == CORPSE_LOOT) {
			list.add(line(TAP, "jaymospowers.context.loot_always", "key.sneak", "key.use"));
		}
		// (Andy's picks, 2026-12-13) searching it is the interact key's now (its prompt), and a tap of right-click drags it
		if (corpse.isHeavy()) {
			return;
		}
		list.add(line(TAP, corpse.oneHanded() && !corpse.isPlayerCorpse() ? "jaymospowers.context.pick_up" : "jaymospowers.context.drag", "key.use"));
		if (!corpse.tooBigToLift()) {
			list.add(line(HOLD, "jaymospowers.context.lift", "key.sneak", "key.use"));
		}
	}

	/**
	 * Andy (2026-11-26): "a similar box should appear when interacting with npcs, like corpses, that tells you all the
	 * controls, such as ... revive". Someone alive and down, tied up or out cold, as {@code Downed}'s and {@link BodyMenu}'s
	 * clicks answer: (Andy's picks, 2026-12-13) the interact key opens the body menu (revive, untie, pockets, weapons...),
	 * and, downed or hogtied, a tap of right-click drags them; downed, sneak and a hold brings them round.
	 */
	private static void body(LocalPlayer player, LivingEntity body, List<String[]> list) {
		if (Downed.isDowned(player) || Carry.isCarried(player) || Carry.isCarried(body)) {
			return;
		}
		// (Andy's card, 2026-12-17) while Shift + right click spares them, it's the spare's: reviving is the body menu's then
		boolean spare = com.jaymospowers.client.finisher.TakedownsClient.spareOffered(Minecraft.getInstance());
		if (Downed.isDowned(body)) {
			if (!spare && !com.jaymospowers.client.finisher.TakedownsClient.searchOwns(player, body)) {
				list.add(line(HOLD, "jaymospowers.context.revive", "key.sneak", "key.use"));
			}
			// (Andy's picks, 2026-12-13: "a tap of right-click drags a body"; the body menu is the interact key's, its prompt)
			list.add(line(TAP, "jaymospowers.context.drag", "key.use"));
		} else if (Carry.bound(body)) {
			// (Andy, 2026-12-13) hogtied on their feet: a tap drags them too
			list.add(line(TAP, "jaymospowers.context.drag", "key.use"));
		}
		if (player.getMainHandItem().isEmpty()) {
			list.add(line(TAP, "jaymospowers.context.loot_always", "key.sneak", "key.use"));
		}
	}

	/** Whether Kitchen picks this body up like an item ({@code Corpses.SHARE_HAND_SIZED}); an older Kitchen: never. */
	@SuppressWarnings("unchecked")
	private static boolean handSized(CorpseEntity corpse) {
		return FabricLoader.getInstance().getObjectShare().get("jaymoskitchen:corpse_hand_sized") instanceof java.util.function.Predicate<?> f
			&& ((java.util.function.Predicate<Entity>) f).test(corpse);
	}

	/** Kitchen's {@code CorpseEntity.TAP_LOOT} and {@code TAP_BONE}. */
	private static final int CORPSE_LOOT = 1, CORPSE_BONE = 2;

	/** What a tap does to the body now, as Kitchen shares it ({@code Corpses.SHARE_TAP}); an older Kitchen: a search. */
	@SuppressWarnings("unchecked")
	private static int tapDoes(CorpseEntity corpse) {
		return FabricLoader.getInstance().getObjectShare().get("jaymoskitchen:corpse_tap") instanceof java.util.function.ToIntFunction<?> f
			? ((java.util.function.ToIntFunction<Entity>) f).applyAsInt(corpse) : CORPSE_LOOT;
	}

		/** "Shift + hold Right Button: lift": the keys in gold, the last one held if the line says so. */
	private static Component text(String[] line) {
		int gold = HudStyle.GOLD & 0xFFFFFF, dim = HudStyle.DIM & 0xFFFFFF;
		MutableComponent out = Component.empty();
		for (int i = 2; i < line.length; i++) {
			if (i > 2) {
				out.append(Component.literal(" + ").withColor(dim));
			}
			if (i == line.length - 1 && HOLD.equals(how(line))) {
				out.append(Component.translatable("jaymospowers.context.hold").withColor(dim)).append(" ");
			}
			out.append(Component.keybind(line[i]).withColor(gold));
		}
		out.append(Component.literal(": ").withColor(dim)).append(Component.translatable(line[1]).withColor(colour(line)));
		return out;
	}

	/** How the line's keys are worked ({@link #TAP} or {@link #HOLD}), its tone left off. */
	private static String how(String[] line) {
		int at = line[0].indexOf(TONE);
		return at < 0 ? line[0] : line[0].substring(0, at);
	}

	/** The line's tone ({@link #KILL}, {@link #TAKEDOWN}), or "" for none. */
	private static String tone(String[] line) {
		int at = line[0].indexOf(TONE);
		return at < 0 ? "" : line[0].substring(at + TONE.length());
	}

	/** What the line does is drawn in: red for a kill, blue for a takedown, else white. */
	private static int colour(String[] line) {
		return switch (tone(line)) {
			case KILL -> KILL_COLOUR;
			case TAKEDOWN -> TAKEDOWN_COLOUR;
			default -> HudStyle.TEXT & 0xFFFFFF;
		};
	}

	/** The top of the list while it's up (gui px), else far below any screen ({@link TipCard} keeps off it). */
	static int top() {
		return net.minecraft.util.Util.getMillis() - drawnAt < 250L ? topAt : Integer.MAX_VALUE;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float visible = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), lastFade, fade) * OPACITY;
		if (visible <= 0.02F || shown.isEmpty() || MessageLine.fighting()) {
			// (quiet in a fight, Andy's pick v2: no prompts from your first blow until 5 s after the last)
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		List<Component> lines = new ArrayList<>();
		int width = 0;
		for (String[] line : shown) {
			Component text = text(line);
			lines.add(text);
			width = Math.max(width, minecraft.font.width(text));
		}
		int w = width + PAD * 2, h = lines.size() * LINE + PAD * 2 - 1;
		int[] at = HudZones.place(HudZones.EDGE, "jaymospowers:context_hints", ROW, w, h);
		if (at == null) {
			return;
		}
		topAt = at[1];
		drawnAt = net.minecraft.util.Util.getMillis();
		int alpha = Math.round(255.0F * visible);
		graphics.fill(at[0], at[1], at[0] + w, at[1] + h, HudStyle.PLATE_SOFT & 0xFFFFFF | Math.round(0x60 * visible) << 24);
		int y = at[1] + PAD;
		for (Component line : lines) {
			// right-aligned, so each line ends at the screen's edge whatever its length
			graphics.text(minecraft.font, line, at[0] + w - PAD - minecraft.font.width(line), y, alpha << 24 | 0xFFFFFF, true);
			y += LINE;
		}
	}
}
