package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The level's entities walked once a frame and shared by the effects drawn over them ({@link ShackleTether},
 * {@link TomeFloat}, {@link RubberStomachView}, {@link NetRender}, the Reaper, the spirits and the Fallen Icon's beam), in
 * place of each walking {@code entitiesForRendering()} itself. Each effect keeps its own check of which ones it draws, and
 * its own place in the frame's order: the list is gathered in a phase of the level's draw that runs before all of theirs
 * and let go in one after, so it is never kept from one frame to the next or past the level it came from.
 */
public final class FrameEntities {
	/** Phases of the level's draw before and after everyone's own (which is in the default phase). */
	private static final Identifier GATHER = JaymosKingdoms.id("frame_entities_gather"), LET_GO = JaymosKingdoms.id("frame_entities_let_go");

	private static final List<Entity> ALL = new ArrayList<>();
	private static final List<LivingEntity> LIVING = new ArrayList<>();
	private static final List<Entity> ALL_VIEW = Collections.unmodifiableList(ALL);
	private static final List<LivingEntity> LIVING_VIEW = Collections.unmodifiableList(LIVING);
	/** The level this frame's list came from, or null when none is held. */
	private static @Nullable ClientLevel gathered;

	private FrameEntities() {
	}

	static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.addPhaseOrdering(GATHER, Event.DEFAULT_PHASE);
		LevelRenderEvents.COLLECT_SUBMITS.addPhaseOrdering(Event.DEFAULT_PHASE, LET_GO);
		LevelRenderEvents.COLLECT_SUBMITS.register(GATHER, context -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				letGo();
			} else {
				gather(level);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(LET_GO, context -> letGo());
	}

	/** Every entity {@code level} draws this frame, in the order {@code entitiesForRendering()} gives them (not to be changed). */
	public static List<Entity> all(ClientLevel level) {
		if (gathered != level) {
			gather(level);
		}
		return ALL_VIEW;
	}

	/** The living ones of {@link #all}, in the same order (not to be changed). */
	public static List<LivingEntity> living(ClientLevel level) {
		if (gathered != level) {
			gather(level);
		}
		return LIVING_VIEW;
	}

	private static void gather(ClientLevel level) {
		ALL.clear();
		LIVING.clear();
		for (Entity entity : level.entitiesForRendering()) {
			ALL.add(entity);
			if (entity instanceof LivingEntity living) {
				LIVING.add(living);
			}
		}
		gathered = level;
	}

	private static void letGo() {
		ALL.clear();
		LIVING.clear();
		gathered = null;
	}
}
