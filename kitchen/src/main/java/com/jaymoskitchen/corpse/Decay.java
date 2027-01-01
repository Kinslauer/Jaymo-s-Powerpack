package com.jaymoskitchen.corpse;

import net.minecraft.util.Mth;

/**
 * How a body weathers while it lies ({@link Wear}), worked out on the server a few times a second. Fire blackens and
 * then greys it to ash while flattening it, leaving a flat ashen body at {@link CorpseEntity#burnEnd}. Rot, over the time
 * it has before it rots away (or, for the dead that get up, before they do): the joints lock (rigor), the body goes grey
 * and its belly swells ({@link Wear#swelling}), the belly bursts as the first sores open, the sores spread out from it, what's
 * left dries onto the bones ({@link Wear#drying}) and falls away from them, and it sinks slowly into the ground. Every stage
 * runs on the one share of its time, which clients are told ({@link CorpseEntity#rotShare}).
 */
final class Decay {
	/** How often (ticks) a body's wear is worked out. */
	static final int EVERY = 10;
	/** Shares of a body's time (0 to 1) at which each stage begins and ends. */
	static final float STIFF_AT = 0.1F, GREY_FROM = 0.15F, GREY_TO = 0.7F, DARK_FROM = 0.4F, DARK_TO = 0.8F, BARE_FROM = 0.7F, BARE_TO = 1.0F,
		SINK_FROM = 0.6F, SINK_TO = 1.0F;
	/** The dead that get up never rot to bone, only this share of the way (a skeleton's body; a zombie's rots on its full clock). */
	static final float RISER_SHARE = 0.75F;
	/**
	 * Remains' scraps of flesh ({@link Wear#SCRAPS}) bleach away one step every this many ticks (Andy's pick, 2026-12-17:
	 * "a bloody skeleton ... which bleaches clean over time"): from the most to clean in 10 minutes.
	 */
	static final int BLEACH_STEP = 4000;
	/** Shares of a burn at which the char finishes, the ash-grey wash starts, and flattening starts. */
	static final float CHAR_TO = 0.6F, ASHEN_FROM = 0.62F, SHRINK_FROM = 0.3F;

	private Decay() {
	}

	/** One stage's level (0 to {@link Wear#LEVELS}) for how far {@code at} is from {@code from} to {@code to}. */
	private static int level(float at, float from, float to) {
		if (at <= from) {
			return 0;
		}
		return Math.min(Wear.LEVELS, 1 + (int) (Mth.clamp((at - from) / (to - from), 0.0F, 1.0F) * (Wear.LEVELS - 0.001F)));
	}

	/** How far to flatten a body at this share of its burn. */
	static float shrink(float burn) {
		return Mth.clamp((burn - SHRINK_FROM) / (1.0F - SHRINK_FROM), 0.0F, 1.0F);
	}

	/** Works out {@code corpse}'s wear from its age and its burn, and stiffens its joints; sets it if it changed. */
	static void tick(CorpseEntity corpse) {
		// (and on its first tick, so a body loaded half rotted isn't seen fresh)
		if (corpse.tickCount % EVERY != 0 && corpse.tickCount > 1 || corpse.isMachine()) {
			return;
		}
		int wear = corpse.wear();
		if (Wear.frozen(wear) || Wear.fading(wear)) {
			return;
		}
		if (Wear.flag(wear, Wear.FRAME_BIT)) {
			// bones left lying don't rot: what flesh is on them bleaches away, and that's all
			int scraps = Math.min(Wear.get(wear, Wear.SCRAPS), Math.max(0, Wear.SCRAPS_MOST - corpse.age() / BLEACH_STEP));
			corpse.setWear(Wear.with(wear, Wear.SCRAPS, scraps));
			return;
		}
		int limit = corpse.rotLimit();
		float share = corpse.rises() && corpse.kind() != CorpseKind.ZOMBIE ? RISER_SHARE : 1.0F;
		float rot = limit <= 0 ? 0.0F : Math.min(1.0F, corpse.age() / (float) limit) * share;
		float burn = corpse.burnTicks() <= 0 ? 0.0F : Math.min(1.0F, corpse.burnTicks() / (float) corpse.burnEnd());
		int charred = level(burn, 0.0F, CHAR_TO);
		// fire leaves ash-grey skin, not the bare-bone stage that belongs to rot
		int bare = level(rot, BARE_FROM, BARE_TO);
		int dark = level(rot, DARK_FROM, DARK_TO);
		int grey = Math.max(level(rot, GREY_FROM, GREY_TO), level(burn, ASHEN_FROM, 1.0F));
		corpse.setBurnShrink(shrink(burn));
		int sink = (int) (Mth.clamp((rot - SINK_FROM) / (SINK_TO - SINK_FROM), 0.0F, 1.0F) * Wear.SINK_PERCENT);
		// (never less than it was: a fire put out leaves the char, and the burnt stay burnt)
		int now = wear;
		now = Wear.with(now, Wear.CHAR, Math.max(charred, Wear.get(wear, Wear.CHAR)));
		now = Wear.with(now, Wear.DARK, Math.max(dark, Wear.get(wear, Wear.DARK)));
		now = Wear.with(now, Wear.BARE, Math.max(bare, Wear.get(wear, Wear.BARE)));
		now = Wear.with(now, Wear.GREY, Math.max(grey, Wear.get(wear, Wear.GREY)));
		now = Wear.with(now, Wear.SINK, Math.max(sink, Wear.get(wear, Wear.SINK)));
		corpse.setWear(now);
		corpse.stiffen(rot >= STIFF_AT ? 1.0F : 0.0F);
		corpse.setRot(rot, swells(corpse, now, rot));
	}

	/** Whether gas can gather in it: flesh on it, and nothing that has let it out (a knife, an eater, fire). */
	private static boolean swells(CorpseEntity corpse, int wear, float rot) {
		return corpse.kind() != CorpseKind.SKELETON && corpse.burnTicks() <= 0 && Wear.get(wear, Wear.CHAR) == 0
			&& (corpse.dressed() & (CorpseEntity.DRESSED_GUTTED | CorpseEntity.DRESSED_CUT_MASK << CorpseEntity.DRESSED_CUT_SHIFT)) == 0
			&& (rot >= BARE_FROM || Wear.get(wear, Wear.BARE) == 0);
	}
}
