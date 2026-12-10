package com.jaymoskitchen.olive;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.brewing.Brew;
import com.jaymoskitchen.brewing.Brewing;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What an amphora holds (k7, C2-C3): one kind of thing at a time, {@link #held} (its count is the olives or the servings).
 * <ul>
 * <li><b>Olives</b>, put in one at a time, up to {@link #OLIVES_MOST}. Sealed with a lump of clay and set over a flame (a
 * lit campfire, fire, a lit furnace, magma or lava right under it) for {@link #FIRE_TICKS}, they become olive oil: one
 * serving for each {@link #OLIVES_PER_SERVING} olives.</li>
 * <li><b>Olive oil and wine</b> (the cask's grape, berry and black wines), poured in a bottle at a time and drawn out
 * the same way, up to {@link #SERVINGS} servings. Wine keeps its year.</li>
 * </ul>
 * A sealed amphora can't be filled or drawn from: sneak and use it with an empty hand to break the seal. Picked up, it
 * keeps what it holds and its seal ({@link Olives#AMPHORA_CONTENTS}); the Pillared ruins' amphorae are set full this way
 * by Kingdoms, through the {@code Held} and {@code Sealed} tags.
 */
public class AmphoraEntity extends BlockEntity {
	// ===== the knobs ================================================================================================
	/** Olives an amphora takes; servings of oil or wine it holds. */
	public static final int OLIVES_MOST = 8, SERVINGS = 4;
	/** Olives that fire into one serving of oil (a full jar of olives gives a full jar of oil). */
	public static final int OLIVES_PER_SERVING = OLIVES_MOST / SERVINGS;
	/** Ticks over a flame a sealed jar of olives takes to fire: a minute. */
	public static final int FIRE_TICKS = 1200;
	/** The firing is looked at this often (ticks). */
	static final int FIRE_STEP = 20;
	// ================================================================================================================

	/** An amphora's contents as an item carries them: what it holds (its count is how many) and whether it is sealed. */
	public record Contents(ItemStack held, boolean sealed) {
		public static final Contents EMPTY = new Contents(ItemStack.EMPTY, false);
		public static final Codec<Contents> CODEC = RecordCodecBuilder.create(i -> i.group(
				ItemStack.OPTIONAL_CODEC.optionalFieldOf("held", ItemStack.EMPTY).forGetter(Contents::held),
				Codec.BOOL.optionalFieldOf("sealed", false).forGetter(Contents::sealed))
			.apply(i, Contents::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Contents> STREAM_CODEC = StreamCodec.composite(
			ItemStack.OPTIONAL_STREAM_CODEC, Contents::held, ByteBufCodecs.BOOL, Contents::sealed, Contents::new);

		@Override
		public boolean equals(Object o) {
			return o instanceof Contents c && c.sealed == this.sealed && ItemStack.matches(c.held, this.held);
		}

		@Override
		public int hashCode() {
			return ItemStack.hashItemAndComponents(this.held) * 31 + this.held.getCount() * 2 + (this.sealed ? 1 : 0);
		}
	}

	private ItemStack held = ItemStack.EMPTY;
	private boolean sealed;
	private int fired;

	public AmphoraEntity(BlockPos pos, BlockState state) {
		super(Olives.AMPHORA_ENTITY, pos, state);
	}

	public Contents contents() {
		return new Contents(this.held.copy(), this.sealed);
	}

	/** Whether {@code stack} is something poured into an amphora: olive oil or a wine. */
	public static boolean pourable(ItemStack stack) {
		if (stack.is(Olives.OLIVE_OIL)) {
			return true;
		}
		Brew brew = Brewing.brewOf(stack);
		return brew == Brew.GRAPE_WINE || brew == Brew.BERRY_WINE || brew == Brew.BLACK_WINE;
	}

	InteractionResult use(Player player, InteractionHand hand, ItemStack held) {
		if (!(this.level instanceof ServerLevel)) {
			return InteractionResult.SUCCESS;
		}
		boolean creative = player.getAbilities().instabuild;
		if (this.sealed) {
			if (held.isEmpty() && player.isShiftKeyDown()) {
				this.sealed = false;
				this.fired = 0;
				play(BlockSfx.hit(SoundEvents.DECORATED_POT), 1.2F);
				changed();
				return InteractionResult.SUCCESS_SERVER;
			}
			tell(player);
			return InteractionResult.SUCCESS_SERVER;
		}
		// olives, one at a time
		if (held.is(Olives.OLIVE)) {
			if (!this.held.isEmpty() && (!this.held.is(Olives.OLIVE) || this.held.getCount() >= OLIVES_MOST)) {
				tell(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			this.held = this.held.isEmpty() ? new ItemStack(Olives.OLIVE) : this.held.copyWithCount(this.held.getCount() + 1);
			if (!creative) {
				held.shrink(1);
			}
			play(SoundEvents.DECORATED_POT_INSERT, 0.8F + 0.04F * this.held.getCount());
			changed();
			return InteractionResult.SUCCESS_SERVER;
		}
		// oil or wine, a bottle at a time
		if (pourable(held)) {
			if (!this.held.isEmpty() && (!ItemStack.isSameItemSameComponents(this.held, held) || this.held.getCount() >= SERVINGS)) {
				tell(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			this.held = held.copyWithCount(this.held.isEmpty() ? 1 : this.held.getCount() + 1);
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.GLASS_BOTTLE)));
			play(SoundEvents.BOTTLE_EMPTY, 0.9F);
			changed();
			return InteractionResult.SUCCESS_SERVER;
		}
		if (held.is(Items.GLASS_BOTTLE) && pourable(this.held)) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, this.held.copyWithCount(1)));
			this.held = this.held.getCount() <= 1 ? ItemStack.EMPTY : this.held.copyWithCount(this.held.getCount() - 1);
			play(SoundEvents.BOTTLE_FILL, 0.9F);
			changed();
			return InteractionResult.SUCCESS_SERVER;
		}
		// a lump of clay seals it
		if (held.is(Items.CLAY_BALL) && !this.held.isEmpty()) {
			this.sealed = true;
			this.fired = 0;
			if (!creative) {
				held.shrink(1);
			}
			play(BlockSfx.place(SoundEvents.MUD), 1.0F);
			changed();
			return InteractionResult.SUCCESS_SERVER;
		}
		if (held.isEmpty()) {
			if (player.isShiftKeyDown() && this.held.is(Olives.OLIVE)) {
				// an olive taken back out
				player.getInventory().placeItemBackInInventory(new ItemStack(Olives.OLIVE), net.minecraft.util.Prediction.SERVER_ONLY);
				this.held = this.held.getCount() <= 1 ? ItemStack.EMPTY : this.held.copyWithCount(this.held.getCount() - 1);
				play(SoundEvents.DECORATED_POT_INSERT, 0.6F);
				changed();
			} else {
				tell(player);
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		return InteractionResult.PASS;
	}

	/** What it holds, said over the hotbar. */
	private void tell(Player player) {
		Component what;
		if (this.held.isEmpty()) {
			what = Component.translatable("message.jaymoskitchen.amphora.empty");
		} else if (this.held.is(Olives.OLIVE)) {
			what = Component.translatable("message.jaymoskitchen.amphora.olives", this.held.getCount(), OLIVES_MOST);
		} else {
			what = Component.translatable("message.jaymoskitchen.amphora.servings", this.held.getCount(), SERVINGS, this.held.getHoverName());
		}
		if (this.sealed) {
			what = Component.translatable(firing() ? "message.jaymoskitchen.amphora.firing" : "message.jaymoskitchen.amphora.sealed", what);
		}
		player.sendOverlayMessage(what);
	}

	/** Whether it is a sealed jar of olives over a flame. */
	boolean firing() {
		return this.sealed && this.held.is(Olives.OLIVE) && this.held.getCount() >= OLIVES_PER_SERVING && this.level != null
			&& heat(this.level.getBlockState(this.worldPosition.below()));
	}

	/** A flame under it: a lit campfire, fire, a lit furnace (of any kind), magma or lava. */
	public static boolean heat(BlockState below) {
		if (below.is(BlockTags.CAMPFIRES)) {
			return below.getValue(CampfireBlock.LIT);
		}
		if (below.getBlock() instanceof AbstractFurnaceBlock) {
			return below.getValue(AbstractFurnaceBlock.LIT);
		}
		return below.is(BlockTags.FIRE) || below.is(Blocks.MAGMA_BLOCK) || below.is(Blocks.LAVA);
	}

	static void serverTick(Level level, BlockPos pos, BlockState state, AmphoraEntity jar) {
		if (level.getGameTime() % FIRE_STEP != 0 || !(level instanceof ServerLevel server) || !jar.firing()) {
			return;
		}
		jar.fired += FIRE_STEP;
		server.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 2, 0.08, 0.02, 0.08, 0.01);
		if (jar.fired >= FIRE_TICKS) {
			jar.held = new ItemStack(Olives.OLIVE_OIL, jar.held.getCount() / OLIVES_PER_SERVING);
			jar.fired = 0;
			jar.play(SoundEvents.FIRECHARGE_USE, 1.6F);
			server.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 6, 0.15, 0.1, 0.15, 0.02);
		}
		jar.changed();
	}

	private void play(SoundEvent sound, float pitch) {
		if (this.level != null) {
			this.level.playSound(null, this.worldPosition, sound, SoundSource.BLOCKS, 1.0F, pitch);
		}
	}

	/** Saved, and the block's seal shown to match. */
	private void changed() {
		setChanged();
		if (this.level != null) {
			BlockState state = getBlockState();
			if (state.hasProperty(AmphoraBlock.SEALED) && state.getValue(AmphoraBlock.SEALED) != this.sealed) {
				this.level.setBlock(this.worldPosition, state.setValue(AmphoraBlock.SEALED, this.sealed), Block.UPDATE_CLIENTS);
			}
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.held = input.read("Held", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
		this.sealed = input.getBooleanOr("Sealed", false);
		this.fired = input.getIntOr("Fired", 0);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		if (!this.held.isEmpty()) {
			output.store("Held", ItemStack.OPTIONAL_CODEC, this.held);
		}
		output.putBoolean("Sealed", this.sealed);
		output.putInt("Fired", this.fired);
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		if (!this.held.isEmpty() || this.sealed) {
			components.set(Olives.AMPHORA_CONTENTS, contents());
		}
	}

	@Override
	protected void applyImplicitComponents(DataComponentGetter components) {
		super.applyImplicitComponents(components);
		Contents c = components.getOrDefault(Olives.AMPHORA_CONTENTS, Contents.EMPTY);
		this.held = c.held().copy();
		this.sealed = c.sealed();
		this.fired = 0;
	}

	@Override
	public void removeComponentsFromTag(ValueOutput output) {
		super.removeComponentsFromTag(output);
		output.discard("Held");
		output.discard("Sealed");
		output.discard("Fired");
	}
}
