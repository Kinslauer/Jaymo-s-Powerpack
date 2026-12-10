package com.jaymoskitchen.brewing;

import com.jaymoskitchen.fresh.Freshness;
import com.jaymoskitchen.vintner.Juice;
import com.jaymoskitchen.vintner.Vintage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A cask's workings: fill it with water ({@link #CAPACITY} bottles) and {@link #BASE_PER_BATCH} of one base
 * ingredient (see {@link Brew}), and it seals and ferments for {@link #FERMENT_TICKS}. Then it holds
 * {@link #DRINKS_PER_BATCH} drinks, drawn off one glass bottle at a time. Tuning: the constants below.
 */
public class CaskEntity extends BlockEntity {
	/** Bottles of water a cask takes (a bucket fills it). */
	public static final int CAPACITY = 3;
	/** How many of the base ingredient a batch takes. */
	public static final int BASE_PER_BATCH = 3;
	/** Half a Minecraft day. */
	public static final int FERMENT_TICKS = 12000;
	public static final int DRINKS_PER_BATCH = 3;
	/** How often (ticks) a finished batch in a cool cellar is counted as ageing (see Vintage). */
	private static final int AGE_STEP = 200;

	private int water;
	private @Nullable Brew base;
	private int baseCount;
	/** How many of {@link #baseCount} are glow berries (Berry Wine takes either kind of berry). */
	private int glowCount;
	/** Ticks fermented so far (only counts while sealed). */
	private int progress;
	/** Drinks waiting (of {@link #base}); 0 unless the batch is done. */
	private int left;
	/** The in-game year the waiting batch was done (-1 if unknown), and ticks it has aged in a cool cellar since. */
	private int vintageYear = -1;
	private long aged;
	/**
	 * Bean sauce (Wok & Bowl): a cask with no drink in it takes {@link #SAUCE_BEANS} soybeans and {@link #SAUCE_SALT}
	 * salt instead, seals, and after {@link #FERMENT_TICKS} holds {@link #SAUCE_YIELD} bottles of bean sauce.
	 */
	private int sauceBeans, sauceSalt, sauceProgress, sauceLeft;
	public static final int SAUCE_BEANS = 3, SAUCE_SALT = 1, SAUCE_YIELD = 3;

	public CaskEntity(BlockPos pos, BlockState state) {
		super(Brewing.CASK_ENTITY, pos, state);
	}

	public int water() {
		return water;
	}

	public int baseCount() {
		return baseCount;
	}

	public int drinksLeft() {
		return left;
	}

	public @Nullable Brew base() {
		return base;
	}

	/** Full of water and base, and fermenting. */
	public boolean sealed() {
		return left == 0 && base != null && baseCount >= BASE_PER_BATCH && water >= CAPACITY;
	}

	// --- using it ---

	public InteractionResult use(Player player, InteractionHand hand, ItemStack held) {
		if (!(level instanceof ServerLevel)) {
			return InteractionResult.SUCCESS;
		}
		InteractionResult sauce = useForSauce(player, hand, held);
		if (sauce != null) {
			return sauce;
		}
		if (left > 0) {
			if (held.is(Items.GLASS_BOTTLE) && base != null) {
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, drink()));
				left--;
				if (left == 0) {
					base = null;
				}
				play(SoundEvents.BOTTLE_FILL, 1.0F);
				markUpdated();
				return InteractionResult.SUCCESS_SERVER;
			}
		} else if (!sealed()) {
			if (held.is(Items.WATER_BUCKET) && water < CAPACITY) {
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.BUCKET)));
				water = CAPACITY;
				play(SoundEvents.BUCKET_EMPTY, 1.0F);
				afterFilling(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			if (isWaterBottle(held) && water < CAPACITY) {
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.GLASS_BOTTLE)));
				water++;
				play(SoundEvents.BOTTLE_EMPTY, 1.0F);
				afterFilling(player);
				return InteractionResult.SUCCESS_SERVER;
			}
			Juice juice = Juice.ofBottle(held);
			if (juice != null) {
				// a bottle of juice is a bottle of water and a third of the base at once
				if (base != null && base != juice.brew) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.mixed"));
				} else if (baseCount >= BASE_PER_BATCH) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.base_full"));
				} else {
					player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.GLASS_BOTTLE)));
					base = juice.brew;
					baseCount++;
					water = Math.min(CAPACITY, water + 1);
					play(SoundEvents.BOTTLE_EMPTY, 1.0F);
					afterFilling(player);
				}
				return InteractionResult.SUCCESS_SERVER;
			}
			Brew brew = Brewing.baseOf(held);
			if (brew != null) {
				if (base != null && base != brew) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.mixed"));
				} else if (baseCount >= BASE_PER_BATCH) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.base_full"));
				} else {
					if (held.is(Items.HONEY_BOTTLE)) {
						player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.GLASS_BOTTLE)));
					} else if (!player.getAbilities().instabuild) {
						held.shrink(1);
					}
					if (held.is(Items.GLOW_BERRIES) && brew == Brew.BERRY_WINE) {
						glowCount++;
					}
					base = brew;
					baseCount++;
					play(SoundEvents.ITEM_PICKUP, 0.8F);
					afterFilling(player);
				}
				return InteractionResult.SUCCESS_SERVER;
			}
			if (held.isEmpty() && player.isSecondaryUseActive() && base != null && baseCount > 0) {
				if (base.baseItem() == Items.HONEY_BOTTLE && !takeGlassBottle(player)) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.need_bottle"));
					return InteractionResult.SUCCESS_SERVER;
				}
				if (glowCount > 0) {
					give(player, new ItemStack(Items.GLOW_BERRIES));
					glowCount--;
				} else {
					give(player, new ItemStack(base.baseItem()));
				}
				baseCount--;
				if (baseCount == 0) {
					base = null;
					glowCount = 0;
				}
				play(SoundEvents.ITEM_PICKUP, 0.8F);
				markUpdated();
				return InteractionResult.SUCCESS_SERVER;
			}
		}
		if (!held.isEmpty()) {
			return InteractionResult.PASS;
		}
		status(player);
		return InteractionResult.SUCCESS_SERVER;
	}

	/** Whether the cask is making (or holds) bean sauce rather than a drink. */
	private boolean sauceStarted() {
		return sauceBeans > 0 || sauceSalt > 0 || sauceLeft > 0;
	}

	private boolean sauceSealed() {
		return sauceLeft == 0 && sauceBeans >= SAUCE_BEANS && sauceSalt >= SAUCE_SALT;
	}

	/** A click that's about bean sauce, or null if it isn't. */
	private @Nullable InteractionResult useForSauce(Player player, InteractionHand hand, ItemStack held) {
		boolean idle = left == 0 && base == null && baseCount == 0 && water == 0;
		boolean bean = com.jaymoskitchen.cooking.Step.SOYBEANS.matches(held), salt = held.is(com.jaymoskitchen.tanning.Hides.SALT);
		if (!sauceStarted() && !(idle && (bean || salt))) {
			return null;
		}
		if (sauceLeft > 0) {
			if (held.is(Items.GLASS_BOTTLE)) {
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(com.jaymoskitchen.wok.WokBowl.BEAN_SAUCE)));
				sauceLeft--;
				play(SoundEvents.BOTTLE_FILL, 0.8F);
				markUpdated();
				return InteractionResult.SUCCESS_SERVER;
			}
		} else if (!sauceSealed() && (bean && sauceBeans < SAUCE_BEANS || salt && sauceSalt < SAUCE_SALT)) {
			if (!player.getAbilities().instabuild) {
				held.shrink(1);
			}
			if (bean) {
				sauceBeans++;
			} else {
				sauceSalt++;
			}
			play(SoundEvents.ITEM_PICKUP, 0.8F);
			if (sauceSealed()) {
				sauceProgress = 0;
				play(SoundEvents.BARREL_CLOSE, 0.8F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.sealed"));
			} else {
				sauceStatus(player);
			}
			markUpdated();
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!held.isEmpty() && !bean && !salt && !held.is(Items.GLASS_BOTTLE)) {
			// no water or a drink's base in a cask of beans
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.mixed"));
			return InteractionResult.SUCCESS_SERVER;
		}
		sauceStatus(player);
		return InteractionResult.SUCCESS_SERVER;
	}

	private void sauceStatus(Player player) {
		if (sauceLeft > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.sauce_ready", sauceLeft));
		} else if (sauceSealed()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.fermenting", Math.min(99, sauceProgress * 100 / FERMENT_TICKS)));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.sauce_filling", sauceBeans, SAUCE_BEANS, sauceSalt, SAUCE_SALT));
		}
	}

	/** One drink of the waiting batch, with the year it was made and how well it has aged. */
	private ItemStack drink() {
		ItemStack drink = new ItemStack(Brewing.drink(base));
		if (vintageYear >= 0) {
			Vintage.stamp(drink, vintageYear, (int)Math.min(Vintage.MAX_AGE, aged / Vintage.ticksPerYear()));
		}
		return drink;
	}

	private static boolean isWaterBottle(ItemStack stack) {
		if (!stack.is(Items.POTION)) {
			return false;
		}
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(Potions.WATER);
	}

	/** Something went in: seal it if that was the last of it. */
	private void afterFilling(Player player) {
		if (sealed()) {
			progress = 0;
			play(SoundEvents.BARREL_CLOSE, 0.8F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.sealed"));
		} else {
			status(player);
		}
		markUpdated();
	}

	private void status(Player player) {
		if (left > 0 && base != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.ready", left, brewName(base)));
		} else if (sealed()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.fermenting",
				Math.min(99, progress * 100 / FERMENT_TICKS)));
		} else if (base != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.filling", water, CAPACITY, baseCount,
				BASE_PER_BATCH, brewName(base)));
		} else if (water > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.water", water, CAPACITY));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.cask.empty"));
		}
	}

	private static Component brewName(Brew brew) {
		return Component.translatable("item.jaymoskitchen." + brew.id);
	}

	/** Takes one glass bottle from the player (none needed in creative), reversing the refund for adding honey. */
	private static boolean takeGlassBottle(Player player) {
		if (player.getAbilities().instabuild) {
			return true;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.GLASS_BOTTLE)) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	private static void give(Player player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}

	// --- fermenting ---

	public static void serverTick(Level level, BlockPos pos, BlockState state, CaskEntity cask) {
		if (level instanceof ServerLevel server && cask.sauceSealed()) {
			cask.sauceProgress++;
			if (server.getGameTime() % 80L == 0L) {
				server.sendParticles(ParticleTypes.BUBBLE_POP, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 1, 0.2, 0.03, 0.2, 0.01);
			}
			if (cask.sauceProgress >= FERMENT_TICKS) {
				cask.sauceLeft = SAUCE_YIELD;
				cask.sauceBeans = 0;
				cask.sauceSalt = 0;
				cask.sauceProgress = 0;
				cask.play(SoundEvents.BREWING_STAND_BREW, 0.8F);
				cask.markUpdated();
			} else if (cask.sauceProgress % 200 == 0) {
				cask.setChanged();
			}
			return;
		}
		if (level instanceof ServerLevel server && cask.sealed()) {
			cask.progress++;
			if (server.getGameTime() % 80L == 0L) {
				server.sendParticles(ParticleTypes.BUBBLE_POP, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 2, 0.2, 0.03, 0.2, 0.01);
			}
			com.jaymoskitchen.sound.KitchenSounds.cask(server, pos);
			if (cask.progress >= FERMENT_TICKS) {
				cask.finish();
			} else if (cask.progress % 200 == 0) {
				cask.setChanged();
			}
		} else if (level instanceof ServerLevel server && cask.left > 0 && server.getGameTime() % AGE_STEP == 0L
			&& cask.aged < Vintage.MAX_AGE * Vintage.ticksPerYear() && Freshness.cellar(server, pos)) {
			// the wine waiting in the cask improves in a cool cellar
			cask.aged += AGE_STEP;
			cask.setChanged();
		}
	}

	private void finish() {
		left = DRINKS_PER_BATCH;
		vintageYear = level == null ? -1 : Vintage.yearOf(level);
		aged = 0;
		water = 0;
		baseCount = 0;
		glowCount = 0;
		progress = 0;
		play(SoundEvents.BREWING_STAND_BREW, 1.0F);
		markUpdated();
	}

	/** The cask's going: the base and the drinks in it spill. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level instanceof ServerLevel server && water > 0) {
			if (water >= CAPACITY) {
				Block.popResource(server, pos, new ItemStack(Items.WATER_BUCKET));
			} else {
				Block.popResource(server, pos, PotionContents.createItemStack(Items.POTION, Potions.WATER).copyWithCount(water));
			}
		}
		if (level instanceof ServerLevel server && sauceStarted()) {
			if (sauceBeans > 0) {
				Block.popResource(server, pos, new ItemStack(com.jaymoskitchen.cooking.Step.SOYBEANS.item(), sauceBeans));
			}
			if (sauceSalt > 0) {
				Block.popResource(server, pos, new ItemStack(com.jaymoskitchen.tanning.Hides.SALT, sauceSalt));
			}
			if (sauceLeft > 0) {
				Block.popResource(server, pos, new ItemStack(com.jaymoskitchen.wok.WokBowl.BEAN_SAUCE, sauceLeft));
			}
		}
		if (level instanceof ServerLevel server && base != null) {
			if (baseCount > 0) {
				if (glowCount > 0) {
					Block.popResource(server, pos, new ItemStack(Items.GLOW_BERRIES, glowCount));
				}
				if (baseCount - glowCount > 0) {
					Block.popResource(server, pos, new ItemStack(base.baseItem(), baseCount - glowCount));
				}
			}
			if (left > 0) {
				ItemStack drink = drink();
				drink.setCount(left);
				Block.popResource(server, pos, drink);
			}
		}
	}

	private void play(SoundEvent sound, float pitch) {
		if (level != null) {
			level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, 1.0F, pitch);
		}
	}

	private void markUpdated() {
		setChanged();
		if (level != null) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
		}
	}

	// --- saving and syncing ---

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		water = input.getIntOr("Water", 0);
		base = Brew.byName(input.getStringOr("Base", ""));
		baseCount = input.getIntOr("BaseCount", 0);
		glowCount = Math.min(baseCount, input.getIntOr("GlowCount", 0));
		progress = input.getIntOr("Progress", 0);
		left = input.getIntOr("Left", 0);
		vintageYear = input.getIntOr("VintageYear", -1);
		aged = input.getLongOr("Aged", 0L);
		sauceBeans = input.getIntOr("SauceBeans", 0);
		sauceSalt = input.getIntOr("SauceSalt", 0);
		sauceProgress = input.getIntOr("SauceProgress", 0);
		sauceLeft = input.getIntOr("SauceLeft", 0);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		writeShared(output);
	}

	private void writeShared(ValueOutput output) {
		output.putInt("Water", water);
		output.putString("Base", base == null ? "" : base.name());
		output.putInt("BaseCount", baseCount);
		output.putInt("GlowCount", glowCount);
		output.putInt("Progress", progress);
		output.putInt("Left", left);
		output.putInt("VintageYear", vintageYear);
		output.putLong("Aged", aged);
		output.putInt("SauceBeans", sauceBeans);
		output.putInt("SauceSalt", sauceSalt);
		output.putInt("SauceProgress", sauceProgress);
		output.putInt("SauceLeft", sauceLeft);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		writeShared(output);
		return output.buildResult();
	}
}
