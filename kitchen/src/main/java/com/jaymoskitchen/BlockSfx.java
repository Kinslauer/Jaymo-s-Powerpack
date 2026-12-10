package com.jaymoskitchen;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.sounds.BlockSoundCollection;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 26.4 took the block sound events (WOOD_HIT, WOOL_BREAK...) out of SoundEvents and grouped them by material
 * (SoundEvents.WOOD is a collection of its five sounds), and a block's sounds became a data-driven sound set. These
 * pick one sound out, falling back to silence if the set leaves it empty.
 */
public final class BlockSfx {
	/** Vanilla's silent sound, for a set that leaves a slot empty. */
	private static final SoundEvent SILENT = SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("intentionally_empty"));

	private BlockSfx() {}

	public static SoundEvent step(BlockSoundCollection<Optional<Holder<SoundEvent>>> c) { return get(c.stepSound()); }

	public static SoundEvent place(BlockSoundCollection<Optional<Holder<SoundEvent>>> c) { return get(c.placeSound()); }

	public static SoundEvent breakOf(BlockSoundCollection<Optional<Holder<SoundEvent>>> c) { return get(c.breakSound()); }

	public static SoundEvent hit(BlockSoundCollection<Optional<Holder<SoundEvent>>> c) { return get(c.hitSound()); }

	public static SoundEvent fall(BlockSoundCollection<Optional<Holder<SoundEvent>>> c) { return get(c.fallSound()); }

	/** A placed block's own sounds, from its sound set. */
	public static SoundEvent stepOf(BlockState state, LevelReader level) { return get(state.getSounds(level).stepSound()); }

	public static SoundEvent placeOf(BlockState state, LevelReader level) { return get(state.getSounds(level).placeSound()); }

	public static SoundEvent breakOf(BlockState state, LevelReader level) { return get(state.getSounds(level).breakSound()); }

	public static SoundEvent hitOf(BlockState state, LevelReader level) { return get(state.getSounds(level).hitSound()); }

	/** Whether a block sounds like glass (its sound set is vanilla's glass one). */
	public static boolean isGlass(BlockState state) {
		return state.getSounds().filter(net.minecraft.world.level.block.sounds.BlockSoundSets.GLASS::equals).isPresent();
	}

	/** One sound out of a sound set, or silence if the set leaves it empty. */
	public static SoundEvent get(Optional<Holder<SoundEvent>> sound) {
		return sound.map(Holder::value).orElse(SILENT);
	}
}
