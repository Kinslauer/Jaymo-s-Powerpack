package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Speech;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Words spoken in the world, floating over the speaker's head and fading (the client half of {@link Speech}; MCA
 * villagers' talk comes here too, through {@code McaVillagerMessageMixin}). Newest line at the bottom, older ones pushed
 * up, a few at most per speaker.
 */
public final class SpeechBubbles {
	/** How long a line stays: a base, plus a little per letter, capped (milliseconds). */
	static final long BASE_MS = 3000, PER_CHAR_MS = 60, MAX_MS = 9000;
	/** The last stretch of it, fading out (milliseconds). */
	static final long FADE_MS = 800;
	/** (0.7.51) The same line from the same speaker within this long shows once (milliseconds). */
	static final long REPEAT_MS = 1500;
	/** Lines kept per speaker; a longer line wraps at this width (font pixels). */
	static final int MAX_LINES = 3, WRAP_WIDTH = 170;
	/** Seen from no farther than this (blocks), as chat reached before. */
	static final double MAX_DISTANCE = 24.0;
	/**
	 * Where a name tag sits over the name tag spot (blocks, as vanilla draws it), and the gap left above it: the bubble's
	 * bottom sits there, so a name tag never runs into the words.
	 */
	static final double NAME_TAG_TOP = 0.5, NAME_TAG_GAP = 0.08;
	/** Text size in the world (blocks per font pixel), as a name tag's. */
	static final float SCALE = 0.025F;
	/**
	 * Andy's clip: words from a villager a block or two away filled the screen and ran off its top. Nearer than this
	 * (blocks) the words shrink with the distance, so they look the size they would from here.
	 */
	static final double FULL_SIZE_FROM = 5.0;
	/** Rows shown per speaker at most (the oldest go first), so a long talk doesn't tower over them. */
	static final int MAX_ROWS = 5;
	/** Background behind the words: black at this opacity (0-255), faded with the words; dark enough to read over sky or snow. */
	static final int BACKGROUND_ALPHA = 0xB0;
	/** (0.7.597) How strongly the words show through a block in the way (of their full opacity). */
	static final float SEE_THROUGH_ALPHA = 0.5F;
	/**
	 * Andy, 2026-12-02: a hail back to you, and anything else said to you alone, gets a solid background (this colour, fully
	 * opaque at full fade) so it reads plainly and is obviously meant for you, not overheard.
	 */
	static final int TO_YOU_BACKGROUND = 0x1B1714;
	/** A startled "!" ({@link #exclaim}): how long it stays, how long it pops in, its size over a line's, and its colour. */
	static final long EXCLAIM_MS = 1800, EXCLAIM_POP_MS = 220;
	static final float EXCLAIM_SCALE = 3.0F;
	static final int EXCLAIM_COLOR = 0xFFD966;

	private record Line(String said, List<FormattedCharSequence> rows, int color, long shownAt, long until, boolean toYou) {
	}

	/** What a speaker shows this frame, taken off the entity for the renderer; {@code toYou}, per row, as {@link Line#toYou}. */
	public record Bubble(List<FormattedCharSequence> rows, List<Integer> colors, List<Boolean> toYou, Vec3 attachment, long exclaimAge) {
	}

	private static final Map<Integer, Deque<Line>> SAID = new HashMap<>();
	/** Who has a startled "!" over their head, and since when (ms). */
	private static final Map<Integer, Long> EXCLAIMED = new HashMap<>();

	static final RenderStateDataKey<Bubble> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:speech");

	private SpeechBubbles() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Speech.Said.TYPE, (payload, context) -> add(payload.entityId(), payload.text(), payload.color(), payload.toYou()));
		ClientTickEvents.END_CLIENT_TICK.register(client -> prune());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			SAID.clear();
			EXCLAIMED.clear();
		});
	}

	/** An MCA villager (by UUID) says {@code text}; false when it isn't in sight here (then it goes to chat as before). */
	public static boolean say(UUID speaker, Component text) {
		Minecraft mc = Minecraft.getInstance();
		Entity entity = mc.level != null ? mc.level.getEntity(speaker) : null;
		if (entity == null || mc.player == null || entity.distanceToSqr(mc.player) > MAX_DISTANCE * MAX_DISTANCE) {
			return false;
		}
		add(entity.getId(), text, Speech.WHITE);
		return true;
	}

	static void add(int entityId, Component text, int color) {
		add(entityId, text, color, false);
	}

	static void add(int entityId, Component text, int color, boolean toYou) {
		// (an illager's line, as far as you know their tongue)
		text = IllagerWords.resolve(text);
		// (an illager you are talking with: its words box has it too)
		IllagerTalkScreen.heard(entityId, text);
		// (the villager you're talking with speaks in the talk's box, not over their head)
		if (DialogueCinematic.said(entityId, text)) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		long now = Util.getMillis();
		long lasts = Math.min(MAX_MS, BASE_MS + PER_CHAR_MS * text.getString().length());
		Deque<Line> lines = SAID.computeIfAbsent(entityId, id -> new ArrayDeque<>());
		// (0.7.51) the same words twice at once (said to you and overheard, or one line sent to several of us) show once
		// (0.7.597) and words still showing aren't stacked again under themselves: they just stay up longer
		String said = text.getString();
		for (java.util.Iterator<Line> it = lines.iterator(); it.hasNext(); ) {
			Line old = it.next();
			if (old.said.equals(said) && (now - old.shownAt < REPEAT_MS || old.until - FADE_MS > now)) {
				if (now - old.shownAt < REPEAT_MS && (old.toYou || !toYou)) {
					return;
				}
				it.remove();
				lines.addLast(new Line(said, old.rows, color, old.shownAt, Math.max(old.until, now + lasts), old.toYou || toYou));
				return;
			}
		}
		lines.addLast(new Line(said, font.split(text, WRAP_WIDTH), color, now, now + lasts, toYou));
		while (lines.size() > MAX_LINES) {
			lines.removeFirst();
		}
	}

	/** The words still showing over {@code entityId}'s head, newest last, with their colours (the player's own head is not drawn in first person, so a small HUD repeats it). */
	static List<Map.Entry<List<FormattedCharSequence>, Integer>> own(int entityId) {
		Deque<Line> lines = SAID.get(entityId);
		List<Map.Entry<List<FormattedCharSequence>, Integer>> out = new java.util.ArrayList<>();
		long now = Util.getMillis();
		if (lines != null) {
			for (Line line : lines) {
				if (line.until > now) {
					out.add(Map.entry(line.rows, line.color));
				}
			}
		}
		return out;
	}

	/**
	 * A startled "!" pops up over {@code entityId}'s head (Andy, 2026-12-02: when someone with a word for you catches your
	 * eye, "so you dont generally miss it").
	 */
	public static void exclaim(int entityId) {
		EXCLAIMED.put(entityId, Util.getMillis());
	}

	/** The newest words over {@code entityId}'s head first shown at or after {@code since} ({@code Util.getMillis()}) and still showing, with their colour; null if none. */
	static Map.@org.jspecify.annotations.Nullable Entry<List<FormattedCharSequence>, Integer> newestSince(int entityId, long since) {
		Deque<Line> lines = SAID.get(entityId);
		long now = Util.getMillis();
		if (lines != null) {
			for (java.util.Iterator<Line> it = lines.descendingIterator(); it.hasNext(); ) {
				Line line = it.next();
				if (line.until > now && line.shownAt >= since) {
					return Map.entry(line.rows, line.color);
				}
			}
		}
		return null;
	}

	private static void prune() {
		long now = Util.getMillis();
		EXCLAIMED.values().removeIf(at -> now - at > EXCLAIM_MS);
		SAID.values().removeIf(lines -> {
			lines.removeIf(line -> line.until <= now);
			return lines.isEmpty();
		});
	}

	/** Render-state extraction: the entity's lines this frame, with their fade. */
	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		Deque<Line> lines = SAID.isEmpty() ? null : SAID.get(entity.getId());
		Long exclaimed = EXCLAIMED.isEmpty() ? null : EXCLAIMED.get(entity.getId());
		long now = Util.getMillis();
		long exclaimAge = exclaimed == null || now - exclaimed > EXCLAIM_MS ? -1L : now - exclaimed;
		if ((lines == null || lines.isEmpty()) && exclaimAge < 0 || entity.isInvisible()) {
			state.setData(KEY, null);
			return;
		}
		if (lines == null) {
			lines = new ArrayDeque<>();
		}
		List<FormattedCharSequence> rows = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		List<Boolean> toYou = new ArrayList<>();
		for (Line line : lines) {
			float alpha = Math.clamp((line.until - now) / (float)FADE_MS, 0.0F, 1.0F) * Math.clamp((now - line.shownAt) / 150.0F, 0.0F, 1.0F);
			if (alpha <= 0.02F) {
				continue;
			}
			for (FormattedCharSequence row : line.rows) {
				rows.add(row);
				colors.add(ARGB.color(alpha, line.color));
				toYou.add(line.toYou);
			}
		}
		while (rows.size() > MAX_ROWS) {
			rows.removeFirst();
			colors.removeFirst();
			toYou.removeFirst();
		}
		Vec3 at = entity.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, entity.getYRot(partialTicks));
		if (at == null) {
			at = new Vec3(0.0, entity.getBbHeight(), 0.0);
		}
		state.setData(KEY, rows.isEmpty() && exclaimAge < 0 ? null : new Bubble(rows, colors, toYou, at, exclaimAge));
	}

	/** Draws them, facing the camera, over the name tag (the pose is at the entity's feet). */
	public static void submit(EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		@Nullable Bubble bubble = state.getData(KEY);
		if (bubble == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		poseStack.pushPose();
		int n = bubble.rows().size();
		// (2026-11-19) Andy's clip: in a captain's film, red words filled the top of the screen and ran off it. The shrink went by the
		// speaker's feet, but a film's camera sits up by the words, a block or so from them and several from the feet; it goes by
		// how far the words themselves are now
		double away = Math.sqrt(state.distanceToCameraSq);
		if (camera.pos != null) {
			Vec3 words = new Vec3(state.x, state.y, state.z).add(bubble.attachment())
				.add(0.0, NAME_TAG_TOP + NAME_TAG_GAP + n * (font.lineHeight + 1) * SCALE / 2.0, 0.0);
			away = words.distanceTo(camera.pos);
		}
		float scale = SCALE * (float)Math.min(1.0, away / FULL_SIZE_FROM);
		// (the bottom row's foot just above the name tag; rows are drawn from their top, down)
		double lift = NAME_TAG_TOP + NAME_TAG_GAP + font.lineHeight * scale;
		poseStack.translate(bubble.attachment().x, bubble.attachment().y + lift, bubble.attachment().z);
		poseStack.rotate(camera.orientation);
		poseStack.scale(scale, -scale, scale);
		for (int i = 0; i < n; i++) {
			FormattedCharSequence row = bubble.rows().get(i);
			int color = bubble.colors().get(i);
			boolean mine = bubble.toYou().get(i);
			int background = mine ? ARGB.color(ARGB.alpha(color), TO_YOU_BACKGROUND)
				: ARGB.color((int)(ARGB.alpha(color) / 255.0F * BACKGROUND_ALPHA), 0);
			float x = -font.width(row) / 2.0F;
			float y = (i - n + 1) * (font.lineHeight + 1);
			// (0.7.597) Andy's clip showed words cut off where a wall stood between them and the camera: like a name tag, a
			// faint copy shows through blocks, and the full words wherever nothing is in the way
			int faint = ARGB.color((int)(ARGB.alpha(color) * SEE_THROUGH_ALPHA), color);
			collector.submitText(poseStack, x, y, row, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, faint, background, 0);
			// (words to you: the solid background is drawn again in front, so a wall behind can't thin it)
			collector.submitText(poseStack, x, y, row, true, Font.DisplayMode.NORMAL, 0xF000F0, color, mine ? background : 0, 0);
		}
		if (bubble.exclaimAge() >= 0) {
			// the "!": over any words, popping up big and settling, then fading
			long age = bubble.exclaimAge();
			float pop = age < EXCLAIM_POP_MS ? 1.35F * age / EXCLAIM_POP_MS : 1.0F + 0.35F * Math.max(0.0F, 1.0F - (age - EXCLAIM_POP_MS) / 160.0F);
			float alpha = Math.clamp((EXCLAIM_MS - age) / 400.0F, 0.0F, 1.0F);
			int color = ARGB.color(alpha, EXCLAIM_COLOR);
			FormattedCharSequence bang = Component.literal("!").getVisualOrderText();
			float size = EXCLAIM_SCALE * pop;
			poseStack.pushPose();
			poseStack.translate(0.0F, -(n * (font.lineHeight + 1)) - 2.0F, 0.0F);
			poseStack.scale(size, size, size);
			float bx = -font.width(bang) / 2.0F, by = -font.lineHeight;
			collector.submitText(poseStack, bx, by, bang, false, Font.DisplayMode.SEE_THROUGH, 0xF000F0, ARGB.color((int)(ARGB.alpha(color) * SEE_THROUGH_ALPHA), color), 0, 0);
			collector.submitText(poseStack, bx, by, bang, true, Font.DisplayMode.NORMAL, 0xF000F0, color, 0, 0);
			poseStack.popPose();
		}
		poseStack.popPose();
	}
}
