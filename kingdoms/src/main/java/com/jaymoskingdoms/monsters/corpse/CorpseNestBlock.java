package com.jaymoskingdoms.monsters.corpse;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A corpse nest (Hunter's Road 3, row F1; kingdoms/art/corpse_nest): a mound of bones, filth and sinew round a dark vent. It
 * grows where the dead were left lying for days, and under the hanging trees ({@link CorpseEaters}), and slowly breeds
 * corpse-eaters while it is dark round it: gnawers in the open, bone-burrowers anywhere out of the sky's reach, never more than
 * {@link #NEST_CAP} about it. Fire doesn't take it and hands and ordinary tools can't break it: only a blast (an explosion, a
 * hunter's bomb) or a shovel with Efficiency {@link #SHOVEL_EFFICIENCY} or better. Broken, it gives up bones and filth, and
 * now and then an enchanted book from its hoard (its loot table), and whatever was inside comes boiling out.
 */
public class CorpseNestBlock extends Block {
	// ---- tuning ----
	/** Its hardness against everything but the right shovel (obsidian's), its blast resistance (a blast breaks it). */
	static final float HARDNESS = 50.0F, BLAST_RESISTANCE = 0.5F;
	/** How hard it is to a well-enchanted shovel, and the Efficiency that takes. */
	static final float SHOVEL_HARDNESS = 4.0F;
	static final int SHOVEL_EFFICIENCY = 4;
	/** One random tick in this many breeds one, while it is dark there and someone is within {@link #WAKES_FOR}. */
	static final int BREED_ODDS = 6;
	static final double WAKES_FOR = 48.0, CAP_REACH = 16.0;
	static final int NEST_CAP = 3, DARK = 7;
	/** How many come boiling out when it is broken (at most). */
	static final int BROKEN_OUT = 3;

	static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 14.0, 16.0);

	public CorpseNestBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
		super.onPlace(state, level, pos, old, movedByPiston);
		if (level instanceof ServerLevel server && !old.is(this)) {
			CorpseEaters.noteNest(server, pos);
		}
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		CorpseEaters.forgetNest(level, pos);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean cave = CorpseEaters.underground(level, pos);
		if (!cave) {
			CorpseEaters.noteNest(level, pos);
		}
		if (random.nextInt(BREED_ODDS) != 0 || level.getMaxLocalRawBrightness(pos.above()) > DARK
			|| level.getNearestPlayer(pos.getX(), pos.getY(), pos.getZ(), WAKES_FOR, false) == null) {
			return;
		}
		if (cave ? CorpseEaters.eatersNear(level, pos, CAP_REACH) >= NEST_CAP
			: CorpseEaters.gnawersForNest(level, pos, pos) >= CorpseEaters.NEST_PATROL_CAP) {
			return;
		}
		this.breed(level, pos, random, true);
	}

	/** One crawls out of the vent: a gnawer (or its pack leader) in the open, a burrower underground. */
	private void breed(ServerLevel level, BlockPos pos, RandomSource random, boolean assignNest) {
		EntityType<? extends Mob> type = kind(level, pos, random, assignNest);
		BlockPos at = CorpseEaters.groundNear(level, pos.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1));
		Mob spawned = at != null && !at.equals(pos) ? CorpseEaters.spawn(level, type, at, random) : null;
		if (spawned != null) {
			if (assignNest && spawned instanceof GraveGnawer gnawer) {
				gnawer.setNest(pos);
			}
			level.playSound(null, pos, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.5F);
			level.sendParticles(com.jaymoskingdoms.PowersCompat.blood(0x3A2A1A, 1.2F), pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
				12, 0.3, 0.2, 0.3, 0.05);
		}
	}

	/**
	 * What a nest at {@code pos} breeds: a burrower (now and then a heavy one) anywhere out of the sky's reach, at any height
	 * ({@link CorpseEaters#underground}), else a gnawer, or its pack's leader if it has none.
	 */
	public static EntityType<? extends Mob> kind(ServerLevel level, BlockPos pos, RandomSource random, boolean assignNest) {
		if (CorpseEaters.underground(level, pos)) {
			return random.nextInt(4) == 0 ? CorpseEaters.BONE_BURROWER_HEAVY : CorpseEaters.BONE_BURROWER;
		}
		if (assignNest && !CorpseEaters.leaderForNest(level, pos, pos) && random.nextFloat() < CorpseEaters.LEADER_CHANCE) {
			return CorpseEaters.GRAVE_GNAWER_LEADER;
		}
		return CorpseEaters.GRAVE_GNAWER;
	}

	/** Only a shovel with Efficiency enough digs it (at {@link #SHOVEL_HARDNESS}); nothing else in the hand makes a mark. */
	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		ItemStack tool = player.getMainHandItem();
		if (!tool.is(ItemTags.SHOVELS)) {
			return 0.0F;
		}
		int efficiency = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.EFFICIENCY)
			.map(holder -> EnchantmentHelper.getItemEnchantmentLevel((Holder<Enchantment>) holder, tool)).orElse(0);
		if (efficiency < SHOVEL_EFFICIENCY) {
			return 0.0F;
		}
		return player.getDestroySpeed(state) / SHOVEL_HARDNESS / 30.0F;
	}

	@Override
	public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
		super.wasExploded(level, pos, explosion);
		this.boilOut(level, pos);
	}

	@Override
	public void playerDestroy(ServerLevel level, net.minecraft.server.level.ServerPlayer player, BlockPos pos, BlockState state,
		net.minecraft.world.level.block.entity.@org.jspecify.annotations.Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		this.boilOut(level, pos);
	}

	/** Broken open: what was inside comes out, a few at most, whatever is about already. */
	private void boilOut(ServerLevel level, BlockPos pos) {
		CorpseEaters.forgetNest(level, pos);
		RandomSource random = level.getRandom();
		int out = 1 + random.nextInt(BROKEN_OUT);
		for (int i = 0; i < out; i++) {
			this.breed(level, pos, random, false);
		}
		level.playSound(null, pos, SoundEvents.SLIME_DEATH, SoundSource.HOSTILE, 1.2F, 0.4F);
	}
}
