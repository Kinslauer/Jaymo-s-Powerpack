package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Journal;
import com.jaymoskingdoms.QuestNet;
import com.jaymoskingdoms.Quests;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.29) The client half of {@link Quests}: the giver's screen ({@link QuestScreen}), the marks over givers' heads (a
 * gold <b>!</b>: work on offer; a <b>?</b>: one of your quests, gold once it's ready to turn in) and the goal box on
 * the left of the screen: one quest at a time, the one pinned in the journal ({@link JournalScreen}) or else the one that
 * last moved on, with its step and roughly which way it lies.
 */
public final class QuestClient {
	/** The goal box: its text's width, and its row on the left rail (under the power badge). */
	static final int WIDTH = 140, ROW = 15;
	/** Rows a step takes at most, and what's seen on a watch, which is there to be read. */
	static final int ROWS = 2, ROWS_SEEN = 6;
	/** How long the box stays after a change and takes to fade, how long a finished step shows ticked, and a finished quest its "Done" (ms). */
	static final long STAY_MS = 12000L, FADE_MS = 1500L, TICK_MS = 2500L, OVER_MS = 4000L;
	/** A goal's rough way: under this many blocks it's "close by", then "near", "some way", "far", and past the last "very far". */
	static final double ROUGH_HERE = 24.0, ROUGH_NEAR = 100.0, ROUGH_SOME = 400.0, ROUGH_FAR = 1200.0;
	/** Marks: how big; how far over the name tag spot their foot is (blocks), clear of the name tag; over a speech bubble, this much more per line. */
	static final float MARK_SCALE = 0.065F;
	static final double MARK_LIFT = 0.8, BUBBLE_LINE = 0.25, BUBBLE_LIFT = 0.85;
	static final int GOLD = HudStyle.GOLD, GREY = 0xFFB0B0B0, ROYAL = HudStyle.WARN;

	/** The player's quests, as last sent. */
	private static List<QuestNet.Tracked> log = List.of();
	/** The id of the quest tracked alone, or "". */
	private static String pinned = "";
	/** Whether a log has come since joining: the first one is no news. */
	private static boolean joined;
	/** Givers of the player's quests → whether one's ready. */
	private static final Map<UUID, Boolean> GIVERS = new HashMap<>();

	/** {@code glow}: 0, or how bright the glow round a mark you were sent to is just now (0 to 1, pulsing). */
	private record Mark(FormattedCharSequence symbol, int color, Vec3 attachment, float glow) {
	}

	/** (Andy's pick t2) Those you were sent to in talk: their mark glows until this game time. */
	private static final Map<UUID, Long> POINTED = new HashMap<>();
	/** A glowing mark is this much bigger at the top of its pulse; its halo shows through walls. */
	static final float GLOW_GROW = 0.35F;
	static final int HALO = 0x80FFE27A;

	static final RenderStateDataKey<Mark> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:quest_mark");

	private QuestClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.Open.TYPE, (payload, context) -> context.client().gui.setScreen(new QuestScreen(payload)));
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.Log.TYPE, (payload, context) -> {
			List<QuestNet.Tracked> before = log;
			log = List.copyOf(payload.quests());
			pinned = payload.pinned();
			follow(before, log, !joined);
			if (joined && goal != null && !over && before.stream().noneMatch(t -> t.id().equals(goal.id())) && log.stream().anyMatch(t -> t.id().equals(goal.id()))) {
				// (just taken, and the one the box shows)
				QuestMarksClient.beam(goal.id());
			}
			joined = true;
			GIVERS.clear();
			for (QuestNet.Tracked t : log) {
				GIVERS.merge(t.giver(), t.ready(), Boolean::logicalOr);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.Point.TYPE, (payload, context) -> {
			if (context.client().level != null) {
				POINTED.put(payload.who(), context.client().level.getGameTime() + payload.ticks());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			POINTED.clear();
			log = List.of();
			pinned = "";
			GIVERS.clear();
			goal = null;
			finished = null;
			over = false;
			joined = false;
			off = -1;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MOB_EFFECTS, JaymosKingdoms.id("quest_tracker"), QuestClient::tracker);
	}

	/** The id of the quest tracked alone, or "". */
	static String pinned() {
		return pinned;
	}

	/** Tracks quest {@code id} alone ("": none); the server keeps it and sends the log back. */
	static void pin(String id) {
		pinned = id;
		ClientPlayNetworking.send(new Journal.Pin(id));
		if (!id.isEmpty()) {
			QuestMarksClient.beam(id);
		}
	}

	/** The id of the quest the goal box shows, or "": the one marked in the world ({@link QuestMarksClient}). */
	static String goal() {
		return goal == null || over ? "" : goal.id();
	}

	// ---- marks ---------------------------------------------------------------------------------------------------------

	/** The mark over {@code entity}'s head: '?' (they gave you one of your quests), '!' (work on offer), or 0 (none). */
	public static char mark(Entity entity) {
		if (GIVERS.containsKey(entity.getUUID())) {
			return '?';
		}
		return Boolean.TRUE.equals(entity.getAttached(Quests.MARK)) ? '!' : 0;
	}

	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		if (!(entity instanceof LivingEntity) || entity.isInvisible()) {
			state.setData(KEY, null);
			return;
		}
		Boolean ready = GIVERS.get(entity.getUUID());
		String symbol;
		int color;
		if (ready != null) {
			symbol = "?";
			color = ready ? GOLD : GREY;
		} else if (Boolean.TRUE.equals(entity.getAttached(Quests.MARK))) {
			symbol = "!";
			color = GOLD;
		} else {
			state.setData(KEY, null);
			return;
		}
		Vec3 at = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
		if (at == null) {
			at = new Vec3(0.0, entity.getBbHeight(), 0.0);
		}
		float glow = 0.0F;
		Long until = POINTED.get(entity.getUUID());
		if (until != null) {
			long now = entity.level().getGameTime();
			if (now >= until) {
				POINTED.remove(entity.getUUID());
			} else {
				glow = 0.5F + 0.5F * (float)Math.sin((now + partialTicks) * 0.2F);
			}
		}
		state.setData(KEY, new Mark(Component.literal(symbol).withStyle(ChatFormatting.BOLD).getVisualOrderText(), color, at, glow));
	}

	public static void submit(EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		@Nullable Mark mark = state.getData(KEY);
		if (mark == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		poseStack.pushPose();
		// (its foot over the name tag, or over whatever they're saying)
		SpeechBubbles.Bubble bubble = state.getData(SpeechBubbles.KEY);
		double foot = bubble == null ? MARK_LIFT : BUBBLE_LIFT + bubble.rows().size() * BUBBLE_LINE;
		poseStack.translate(mark.attachment().x, mark.attachment().y + foot + font.lineHeight * MARK_SCALE, mark.attachment().z);
		poseStack.rotate(camera.orientation);
		float scale = MARK_SCALE * (1.0F + GLOW_GROW * mark.glow());
		poseStack.scale(scale, -scale, scale);
		float x = -font.width(mark.symbol()) / 2.0F;
		if (mark.glow() > 0.0F) {
			// (a mark you were sent to: a soft halo behind it, seen through walls, so you can find them)
			poseStack.pushPose();
			poseStack.scale(1.6F, 1.6F, 1.6F);
			collector.submitText(poseStack, -font.width(mark.symbol()) / 2.0F, -1.5F, mark.symbol(), false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, HALO, 0, 0);
			poseStack.popPose();
		}
		collector.submitText(poseStack, x, 0.0F, mark.symbol(), true, Font.DisplayMode.NORMAL, 0xF000F0, mark.color(), 0, 0);
		poseStack.popPose();
	}

	// ---- the tracker ---------------------------------------------------------------------------------------------------

	/** A quest that was tracked, as the box shows it, and when its step last changed (ms). */
	private static QuestNet.@Nullable Tracked goal;
	/** The step just finished (its line shows ticked for {@link #TICK_MS}), or null. */
	private static @Nullable Component finished;
	/** The whole quest is over: the box says so, in green, for {@link #OVER_MS}. */
	private static boolean over;
	private static long changedAt, finishedAt;
	/** How far off it was when last shown, in {@link #far}'s steps (-1: not known): a step nearer or further shows the box again. */
	private static int off = -1;

	/** Fresh news of the log: which goal to show, and whether it has moved on ({@code first}: the first log after joining). */
	private static void follow(List<QuestNet.Tracked> before, List<QuestNet.Tracked> now, boolean first) {
		long ms = Util.getMillis();
		QuestNet.Tracked next = null;
		// the one pinned in the journal, else the one whose step has just changed (or is new), else the one shown already
		for (QuestNet.Tracked t : now) {
			if (!pinned.isEmpty() && t.id().equals(pinned)) {
				next = t;
			}
		}
		if (next == null && !first) {
			for (QuestNet.Tracked t : now) {
				if (moved(before, t)) {
					next = t;
					break;
				}
			}
		}
		if (next == null && goal != null) {
			for (QuestNet.Tracked t : now) {
				if (t.id().equals(goal.id())) {
					next = t;
				}
			}
		}
		if (over && !first) {
			return;
		}
		boolean gone = goal != null && now.stream().noneMatch(t -> t.id().equals(goal.id()));
		if (gone && goal.ready() && !first) {
			// (handed in: "Done", then on to the next)
			over = true;
			finished = null;
			changedAt = finishedAt = ms;
			return;
		}
		if (next == null) {
			next = now.isEmpty() ? null : now.getFirst();
		}
		boolean same = goal != null && next != null && next.id().equals(goal.id());
		if (same && !next.objective().getString().equals(goal.objective().getString())) {
			// (a count going up is the same step, further on: only a step left behind is ticked)
			if (next.ready() || !goal.watching() && !words(next.objective()).equals(words(goal.objective()))) {
				finished = goal.objective();
				finishedAt = ms;
			}
			changedAt = ms;
		} else if (!same || next.ready() != goal.ready()) {
			finished = null;
			changedAt = ms;
			off = -1;
		}
		over = false;
		goal = next;
	}

	private static boolean moved(List<QuestNet.Tracked> before, QuestNet.Tracked t) {
		for (QuestNet.Tracked old : before) {
			if (old.id().equals(t.id())) {
				return old.ready() != t.ready() || !old.objective().getString().equals(t.objective().getString());
			}
		}
		return true;
	}

	/** A step's words without its numbers. */
	private static String words(Component step) {
		return step.getString().replaceAll("[0-9]+", "");
	}

	/**
	 * The goal box (Andy's screen pick, 2026-12-27): one goal, on the left: its name, its step and roughly which way. A
	 * step done is ticked before the next takes its place, one ready to hand in turns green, and when nothing has changed for
	 * a while the box fades out. It comes back when something does, or while the player list key is held.
	 */
	private static void tracker(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		long ms = Util.getMillis();
		if (over && ms - finishedAt > OVER_MS) {
			over = false;
			goal = null;
			follow(log, log, true);
		}
		if (player == null || goal == null) {
			return;
		}
		Font font = mc.font;
		boolean ticking = !over && finished != null && ms - finishedAt < TICK_MS;
		Component where = over || ticking ? null : goal.target().map(pos -> rough(player, pos)).orElse(null);
		int now = where == null ? off : far(player, goal.target().get());
		if (now != off) {
			changedAt = off >= 0 ? ms : changedAt;
			off = now;
		}
		Component step = over ? Component.translatable("quest.jaymoskingdoms.tracker.done") : ticking ? finished : goal.objective();
		boolean green = over || ticking || goal.ready();
		List<FormattedCharSequence> lines = font.split(green ? Component.literal("\u2714 ").append(step) : step, WIDTH);
		// (what it's all for, over the step: Andy's pick "One plain aim", 2026-12-30)
		Component aim = over ? null : goal.aim().orElse(null);
		List<FormattedCharSequence> aims = aim == null ? List.of() : font.split(aim, WIDTH);
		int aimed = Math.min(2, aims.size());
		int rows = Math.min(goal.watching() && !green ? ROWS_SEEN : ROWS, lines.size()), h = 14 + (rows + (where == null ? 0 : 1) + aimed) * 10, w = WIDTH + 8;
		float a = mc.options.keyPlayerList.isDown() ? 1.0F : Ui.clamp01(1.0F - (ms - changedAt - STAY_MS) / (float)FADE_MS);
		if (a < 0.06F) {
			HudZones.rest(HudZones.RAIL, "jaymoskingdoms:goal", ROW, w, h);
			return;
		}
		int[] at = HudZones.place(HudZones.RAIL, "jaymoskingdoms:goal", ROW, w, h);
		if (at == null) {
			return;
		}
		int x = at[0], y = at[1], accent = green ? HudStyle.opaque(Ui.GOOD) : goal.royal() ? ROYAL : GOLD;
		graphics.fill(x, y, x + w, y + h, Ui.fade(HudStyle.PLATE_SOFT, a));
		graphics.fill(x, y, x + 1, y + h, Ui.fade(accent, a));
		graphics.text(font, font.split(goal.title(), WIDTH).getFirst(), x + 5, y + 3, Ui.fade(accent, a));
		int ty = y + 13;
		for (int i = 0; i < aimed; i++, ty += 10) {
			graphics.text(font, aims.get(i), x + 5, ty, Ui.fade(0xFFFFFFFF, a));
		}
		for (int i = 0; i < rows; i++, ty += 10) {
			graphics.text(font, lines.get(i), x + 5, ty, Ui.fade(green ? 0xFF66EE66 : 0xFFDDDDDD, a));
		}
		if (where != null) {
			graphics.text(font, where, x + 5, ty, Ui.fade(GREY, a));
		}
	}

	/** How many steps off {@code pos} is, from 0 (close by) to 4 (very far). */
	private static int far(LocalPlayer player, BlockPos pos) {
		double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
		double distance = Math.sqrt(dx * dx + dz * dz);
		return distance < ROUGH_HERE ? 0 : distance < ROUGH_NEAR ? 1 : distance < ROUGH_SOME ? 2 : distance < ROUGH_FAR ? 3 : 4;
	}

	/** Roughly how far and which way {@code pos} lies from the player, in words. */
	static Component rough(LocalPlayer player, BlockPos pos) {
		String[] words = {"here", "near", "some", "far", "very_far"};
		// (0 = south in Minecraft's yaw; eight points of the compass)
		String[] points = {"s", "se", "e", "ne", "n", "nw", "w", "sw"};
		double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
		int i = (int)Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dx, dz)) / 45.0), 8L);
		return Component.translatable("quest.jaymoskingdoms.tracker.rough." + words[far(player, pos)], Component.translatable("quest.jaymoskingdoms.tracker." + points[i]));
	}
}
