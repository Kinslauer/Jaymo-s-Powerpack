package com.jaymoskingdoms;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The fire a hermit lights to say that another world is coming (Andy's Sky-watchers picks, 2026-12-30: violet fires on the floating islands): an
 * iron bowl out in the open by where they live, on an island in the air or at a tower out at sea, burning violet, with a tall flame that's seen
 * from {@link #SEEN} blocks off. Never in an oak. It burns for as long as anything's falling that can be seen from home, and then goes out and is
 * put away. Nobody can take it: broken, there's nothing left of it, and the hermit lights another.
 */
final class HermitFire extends Block {
	/** How far off the flame is seen (blocks), and how often it's drawn (ticks). */
	private static final double SEEN = 320.0;
	private static final int DRAWN_EVERY = 8, LIGHT = 15;
	/** How far from the hermit it's lit (blocks). */
	private static final int NEAR = 7;
	/** How often a hermit thinks of it (ticks). */
	private static final int LIGHTS_EVERY = 200;
	private static final int VIOLET = 0xA05CFF, PALE = 0xE2C8FF, SMOKE = 0x3A2050;
	private static final int LINES = 2;
	private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 14.0, 14.0);

	static Block FIRE;
	/** On a hermit: where they lit theirs. */
	static final AttachmentType<BlockPos> LIT = AttachmentRegistry.create(JaymosKingdoms.id("hermit_fire"), b -> b.persistent(BlockPos.CODEC));

	private HermitFire(BlockBehaviour.Properties properties) {
		super(properties);
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("hermit fire attachment: {}", LIT);
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("hermit_fire"));
		FIRE = Registry.register(BuiltInRegistries.BLOCK, key, new HermitFire(BlockBehaviour.Properties.of().setId(key)
			.mapColor(MapColor.COLOR_PURPLE).sound(SoundType.IRON).strength(1.0F, 6.0F).noOcclusion().noLootTable().pushReaction(PushReaction.IMMOVEABLE).lightLevel(state -> LIGHT)));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (SkyWord.falls(level.getServer()).isEmpty()) {
			level.removeBlock(pos, false);
			level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 0.8F);
			return;
		}
		double x = pos.getX() + 0.5, y = pos.getY() + 1.0, z = pos.getZ() + 0.5;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(x, y, z) <= SEEN * SEEN) {
				level.sendParticles(p, Fx.mote(random.nextInt(4) == 0 ? PALE : VIOLET, 3.5F), true, true, x, y + 0.6, z, 2, 0.18, 0.5, 0.18, 0.02);
				level.sendParticles(p, Fx.mote(VIOLET, 2.5F), true, true, x, y + 2.2, z, 1, 0.12, 0.9, 0.12, 0.03);
				if (random.nextInt(3) == 0) {
					level.sendParticles(p, Fx.miasma(SMOKE, 3.0F), true, true, x, y + 4.0, z, 1, 0.3, 1.2, 0.3, 0.02);
				}
			}
		}
		if (random.nextInt(6) == 0) {
			level.playSound(null, pos, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 1.0F, 0.7F);
		}
		level.scheduleTick(pos, this, DRAWN_EVERY);
	}

	/** (from {@link Hermits#step}, once a second) {@code hermit} lights one if something is falling and there isn't one by. */
	static void tend(ServerLevel level, PathfinderMob hermit) {
		if (hermit.tickCount % LIGHTS_EVERY != 0 || HermitCaller.is(hermit) || hermit.entityTags().contains(Hermits.OAK_HERMIT) || SkyWord.falls(level.getServer()).isEmpty()) {
			return;
		}
		BlockPos at = hermit.blockPosition();
		BlockPos lit = hermit.getAttached(LIT);
		if (lit != null && level.getBlockState(lit).is(FIRE)) {
			return;
		}
		for (int r = 2; r <= NEAR; r++) {
			for (int i = 0; i < 8; i++) {
				double a = Math.PI * i / 4.0;
				BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at.offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r)));
				if (Math.abs(spot.getY() - at.getY()) <= 6 && level.getBlockState(spot).isAir() && level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), Direction.UP)) {
					light(level, spot);
					hermit.setAttached(LIT, spot.immutable());
					Speech.say(level, hermit, Component.translatable("talk.jaymoskingdoms.watch.fire." + hermit.getRandom().nextInt(LINES)), Hermits.COLOR, Hermits.SPEECH_RANGE);
					return;
				}
			}
		}
	}

	/** One is lit at {@code spot}. */
	static void light(ServerLevel level, BlockPos spot) {
		level.setBlock(spot, FIRE.defaultBlockState(), 3);
		level.scheduleTick(spot, FIRE, 1);
		level.playSound(null, spot, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 0.6F);
	}
}
