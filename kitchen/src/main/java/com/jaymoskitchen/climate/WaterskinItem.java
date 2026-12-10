package com.jaymoskitchen.climate;

import com.jaymoskitchen.KMth;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * (0.5.25) A leather waterskin ({@link Thirst}): use it on water to fill it ({@link #SIPS} drinks, dirty), hold use to
 * drink one. Boil it over a lit campfire like a bottle and what's in it is clean. Its bar shows how much is left.
 * <p>
 * (0.5.80) Comes in three tiers: Leather (3 sips), Iron (6 sips), Dragon (8 sips, cleans water as it fills).
 * <p>
 * Filling it drinks up the water block it came from, the way Thirsty Bottles makes glass bottles do (Andy's Hardrock
 * picks): a lone pool runs dry, while a river or the sea, where water flows back in, keeps giving.
 */
public final class WaterskinItem extends Item {

	/** The tier of this waterskin. */
	public enum Tier {
		LEATHER(3, false, "leather"),
		IRON(6, false, "iron"),
		DRAGON(8, true, "dragon"),
		/** A dried bladder ({@link WaterCarriers}): no leather needed. */
		BLADDER(2, false, "bladder"),
		/** A fired clay jug ({@link WaterCarriers}): heavier than a skin, and it never breaks. */
		JUG(4, false, "clay_jug");

		public final int sips;
		public final boolean cleansOnFill;
		public final String id;

		Tier(int sips, boolean cleansOnFill, String id) {
			this.sips = sips;
			this.cleansOnFill = cleansOnFill;
			this.id = id;
		}

		public static Tier byId(String id) {
			for (Tier tier : values()) {
				if (tier.id.equals(id)) return tier;
			}
			return LEATHER;
		}
	}

	/** Water from a drink of it, dirty or boiled. Dirty water's chance of a parasite is the water it came from's ({@link WaterQuality}). */
	static final int DIRTY = 4, CLEAN = 6;
	/** Whether filling up takes the water block (a source, or a waterlogged block's water) with it. */
	static final boolean DRINKS_SOURCE = true;

	/**
	 * What's in it. (Hardrock picks) {@code temp} is 1 for water hot off the fire, -1 for water chilled in snow or ice,
	 * 0 otherwise, and it holds until the game time {@code until} ({@link Warmth#SKIN_KEEPS}).
	 */
	public record Water(int sips, boolean clean, int temp, long until) {
		public static final Water EMPTY = new Water(0, false);
		public static final Codec<Water> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("sips").forGetter(Water::sips),
			Codec.BOOL.fieldOf("clean").forGetter(Water::clean),
			Codec.INT.optionalFieldOf("temp", 0).forGetter(Water::temp),
			Codec.LONG.optionalFieldOf("until", 0L).forGetter(Water::until)
		).apply(i, Water::new));
		public static final StreamCodec<ByteBuf, Water> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Water::sips,
			ByteBufCodecs.BOOL, Water::clean,
			ByteBufCodecs.VAR_INT, Water::temp,
			ByteBufCodecs.VAR_LONG, Water::until,
			Water::new);

		public Water(int sips, boolean clean) {
			this(sips, clean, 0, 0L);
		}

		/** Hot (1), cold (-1) or neither (0) at game time {@code now}. */
		public int tempAt(long now) {
			return sips > 0 && now < until ? temp : 0;
		}

		/** One sip less, the warmth or chill kept. */
		Water sipped() {
			return sips <= 1 ? EMPTY : new Water(sips - 1, clean, temp, until);
		}
	}

	private final Tier tier;

	public WaterskinItem(Tier tier, Item.Properties properties) {
		super(properties);
		this.tier = tier;
	}

	public Tier tier() {
		return tier;
	}

	public int maxSips() {
		return tier.sips;
	}

	public boolean cleansOnFill() {
		return tier.cleansOnFill;
	}

	public static Water water(ItemStack stack) {
		Water water = stack.getOrDefault(Climate.WATERSKIN_WATER, Water.EMPTY);
		// a waterskin from before the tiers held 5 sips: never show more than this tier holds
		if (stack.getItem() instanceof WaterskinItem skin && water.sips() > skin.maxSips()) {
			return new Water(skin.maxSips(), water.clean(), water.temp(), water.until());
		}
		return water;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
		Water water = water(stack);
		if (hit.getType() == HitResult.Type.BLOCK && water.sips() < maxSips()) {
			BlockPos pos = hit.getBlockPos();
			if (level.mayInteract(player, pos) && level.getFluidState(pos).is(FluidTags.WATER)) {
				level.playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.0F, 0.8F);
				level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
				// topping up clean water with river water makes it all dirty, unless this tier cleans on fill
				boolean ground = !level.isClientSide() && WaterSources.clean(level, pos);
				// clean groundwater fills it clean, but topping up dirty water with it leaves it dirty
				boolean clean = cleansOnFill() || ground && (water.sips() == 0 || water.clean());
				if (!clean && !level.isClientSide()) {
					// it remembers the water it came from; topped up, the worse of what was in it and what went in
					float chance = WaterQuality.chanceAt(level, pos);
					WaterQuality.stamp(stack, water.sips() > 0 && !water.clean() ? Math.max(chance, WaterQuality.carried(stack)) : chance);
				}
				stack.set(Climate.WATERSKIN_WATER, new Water(maxSips(), clean));
				if (DRINKS_SOURCE && !level.isClientSide()) {
					BlockState state = level.getBlockState(pos);
					if (state.getBlock() instanceof BucketPickup pickup) {
						pickup.pickupBlock(player, level, pos, state);
						if (ground && level instanceof net.minecraft.server.level.ServerLevel server) {
							WaterSources.drawn(server, pos);
						}
					}
				}
				return InteractionResult.SUCCESS;
			}
		}
		if (water.sips() <= 0) {
			return InteractionResult.PASS;
		}
		return super.use(level, player, hand);
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
		Water water = water(stack);
		if (water.sips() <= 0) {
			return stack;
		}
		if (entity instanceof ServerPlayer player) {
			if (water.clean()) {
				Thirst.drink(player, CLEAN, true, 0.0F);
			} else {
				Thirst.drinkWater(player, DIRTY, WaterQuality.carried(stack), null);
			}
			int temp = water.tempAt(level.getGameTime());
			if (temp != 0) {
				// (Hardrock picks) a warm drink keeps the cold off a while, a cold one the heat
				Warmth.drink(player, temp > 0);
			} else if (water.clean()) {
				BodyHeat.cool(player, Thirst.CLEAN_COOL / 2.0F);
			}
		}
		if (!(entity instanceof Player player && player.getAbilities().instabuild)) {
			stack.set(Climate.WATERSKIN_WATER, water.sipped());
		}
		return stack;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return water(stack).sips() > 0;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return KMth.clamp(Math.round(13.0F * water(stack).sips() / maxSips()), 0, 13);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return water(stack).clean() ? 0x60C0FF : 0x8A8450;
	}
}