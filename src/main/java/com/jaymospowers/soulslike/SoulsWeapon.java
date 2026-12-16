package com.jaymospowers.soulslike;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * A Soulslike weapon with moves of its own (their ModdedSword and its abilities): a held use let go ({@link Moves#hold}),
 * an ability on the skill bar's key ({@link Moves#ability}, {@link SoulsBar}), what its strikes and kills do, damage it
 * adds, and for a trick weapon the form it switches to. Upgrade levels ({@link SoulsLevel}) strengthen what they say.
 */
public class SoulsWeapon extends Item {
	/** A held use let go after {@code held} ticks; whether it went (wear and cooldown are the move's own). */
	public interface Hold {
		boolean release(ServerPlayer player, ItemStack stack, int held);
	}

	/** The ability on the skill bar's key; whether it went. */
	public interface Ability {
		boolean cast(ServerPlayer player, ItemStack stack);
	}

	/** What a strike that landed does besides its damage. */
	public interface Hit {
		void hit(ServerPlayer player, ItemStack stack, LivingEntity target);
	}

	/** What a kill with it in hand does. */
	public interface Kill {
		void kill(ServerPlayer player, ItemStack stack, LivingEntity victim);
	}

	/** Damage it adds to its holder's own strikes on {@code target}. */
	public interface Bonus {
		float bonus(ServerPlayer player, ItemStack stack, LivingEntity target);
	}

	/** Damage its holder takes with it in hand, as it lets it through. */
	public interface Guard {
		float guard(ServerPlayer player, ItemStack stack, net.minecraft.world.damagesource.DamageSource source, float damage);
	}

	/** Each tick it's carried ({@code held}: in the main hand). */
	public interface Tick {
		void tick(ServerPlayer player, ItemStack stack, boolean held);
	}

	/** A tooltip line: a lang key and its arguments, in a colour. */
	public record Tip(String key, ChatFormatting colour, Object... args) {
	}

	/** Everything a weapon does beyond cutting. */
	public static final class Moves {
		@Nullable Hold hold;
		ItemUseAnimation pose = ItemUseAnimation.SPEAR;
		@Nullable Ability ability, use, swing;
		@Nullable Supplier<Item> trick;
		@Nullable Guard guard;
		boolean trickBack;
		final List<Hit> hits = new ArrayList<>();
		final List<Kill> kills = new ArrayList<>();
		final List<Bonus> bonuses = new ArrayList<>();
		final List<Tick> ticks = new ArrayList<>();
		final List<Tip> tips = new ArrayList<>();

		public Moves hold(Hold hold) {
			this.hold = hold;
			return this;
		}

		public Moves pose(ItemUseAnimation pose) {
			this.pose = pose;
			return this;
		}

		/** What a swing does (at something or at the air), as a sword beam. */
		public Moves swing(Ability swing) {
			this.swing = swing;
			return this;
		}

		/** A use (right click) that goes at once, as a shot. */
		public Moves use(Ability use) {
			this.use = use;
			return this;
		}

		public Moves ability(Ability ability) {
			this.ability = ability;
			return this;
		}

		public Moves trick(Supplier<Item> other) {
			this.trick = other;
			return this;
		}

		/** A trick form reached from several weapons (the Silver Sword): it switches back to the one it came from. */
		public Moves trickBack(Supplier<Item> otherwise) {
			this.trick = otherwise;
			this.trickBack = true;
			return this;
		}

		public Moves guard(Guard guard) {
			this.guard = guard;
			return this;
		}

		public Moves hit(Hit hit) {
			this.hits.add(hit);
			return this;
		}

		public Moves kill(Kill kill) {
			this.kills.add(kill);
			return this;
		}

		public Moves bonus(Bonus bonus) {
			this.bonuses.add(bonus);
			return this;
		}

		public Moves tick(Tick tick) {
			this.ticks.add(tick);
			return this;
		}

		/** Tooltip lines {@code tooltip.jaymospowers.soulslike.<key>.1}, {@code .2} and on, gold for the move's name, grey after. */
		public Moves tip(String key, int lines, Object... args) {
			this.tips.add(new Tip("tooltip.jaymospowers.soulslike." + key, ChatFormatting.GOLD));
			for (int n = 1; n <= lines; n++) {
				this.tips.add(new Tip("tooltip.jaymospowers.soulslike." + key + "." + n, ChatFormatting.GRAY, args));
			}
			return this;
		}
	}

	/** How long a hold can last (ticks). */
	static final int HOLD = 72000;

	final Moves moves;

	public SoulsWeapon(Properties properties, Moves moves) {
		super(properties);
		this.moves = moves;
	}

	public boolean hasAbility() {
		return this.moves.ability != null;
	}

	/** The form a trick weapon switches to: for a form that switches back, the weapon it came from if that's known. */
	public @Nullable Item trick(ItemStack stack) {
		if (this.moves.trickBack && TRICK_FROM != null && stack.has(TRICK_FROM)) {
			Item from = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(stack.get(TRICK_FROM));
			if (from instanceof SoulsWeapon) {
				return from;
			}
		}
		return this.moves.trick == null ? null : this.moves.trick.get();
	}

	/** Whether this form switches back to where it came from. */
	boolean switchesBack() {
		return this.moves.trickBack;
	}

	/** Which weapon a trick form that switches back came from. */
	public static net.minecraft.core.component.@Nullable DataComponentType<net.minecraft.resources.Identifier> TRICK_FROM;

	static void init() {
		TRICK_FROM = net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE,
			com.jaymospowers.JaymosPowers.id("souls_trick_from"), net.minecraft.core.component.DataComponentType.<net.minecraft.resources.Identifier>builder()
				.persistent(net.minecraft.resources.Identifier.CODEC).networkSynchronized(net.minecraft.resources.Identifier.STREAM_CODEC).build());
	}

	/** What its guard lets through of {@code damage}. */
	float guard(ServerPlayer player, ItemStack stack, net.minecraft.world.damagesource.DamageSource source, float damage) {
		return this.moves.guard == null ? damage : this.moves.guard.guard(player, stack, source, damage);
	}

	/** A swing with it in the main hand. */
	void swung(ServerPlayer player, ItemStack stack) {
		if (this.moves.swing != null && !player.getCooldowns().isOnCooldown(stack)) {
			this.moves.swing.cast(player, stack);
		}
	}

	/** The ability from the skill bar, if it's ready. */
	boolean ability(ServerPlayer player, ItemStack stack) {
		return this.moves.ability != null && !player.getCooldowns().isOnCooldown(stack) && this.moves.ability.cast(player, stack);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (this.moves.use != null) {
			ItemStack stack = player.getItemInHand(hand);
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			return !server.getCooldowns().isOnCooldown(stack) && this.moves.use.cast(server, stack) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		if (this.moves.hold == null) {
			return super.use(level, player, hand);
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return this.moves.hold != null ? this.moves.pose : super.getUseAnimation(stack);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return this.moves.hold != null ? HOLD : super.getUseDuration(stack, user);
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingUseTicks) {
		if (this.moves.hold == null || !(user instanceof ServerPlayer player) || player.getCooldowns().isOnCooldown(stack)) {
			return false;
		}
		return this.moves.hold.release(player, stack, this.getUseDuration(stack, user) - remainingUseTicks);
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.postHurtEnemy(stack, target, attacker);
		if (attacker instanceof ServerPlayer player) {
			for (Hit hit : this.moves.hits) {
				hit.hit(player, stack, target);
			}
		}
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		super.inventoryTick(stack, level, owner, slot);
		if (owner instanceof ServerPlayer player) {
			for (Tick tick : this.moves.ticks) {
				tick.tick(player, stack, slot == EquipmentSlot.MAINHAND);
			}
		}
	}

	void killed(ServerPlayer player, ItemStack stack, LivingEntity victim) {
		for (Kill kill : this.moves.kills) {
			kill.kill(player, stack, victim);
		}
	}

	float bonus(ServerPlayer player, ItemStack stack, LivingEntity target) {
		float out = 0.0F;
		for (Bonus bonus : this.moves.bonuses) {
			out += bonus.bonus(player, stack, target);
		}
		return out;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
		TooltipFlag flag) {
		int level = SoulsLevel.of(stack);
		if (level > 0) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.upgrade", level, SoulsLevel.MAX).withStyle(ChatFormatting.AQUA));
		}
		if (SoulHarvest.SOULS != null && stack.has(SoulHarvest.SOULS)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.souls", SoulHarvest.of(stack)).withStyle(ChatFormatting.DARK_AQUA));
		}
		for (Tip tip : this.moves.tips) {
			builder.accept(Component.translatable(tip.key(), tip.args()).withStyle(tip.colour()));
		}
		if (this.moves.ability != null) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.ability_key").withStyle(ChatFormatting.DARK_AQUA));
		}
		if (this.moves.trick != null) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.trick_key", java.util.Objects.requireNonNull(this.trick(stack)).getDefaultInstance().getHoverName())
				.withStyle(ChatFormatting.DARK_AQUA));
		}
		SoulsLore.lore(this, builder);
	}

	/** The hand slot {@code player} is using {@code stack} in (for its wear). */
	static EquipmentSlot slot(ServerPlayer player, ItemStack stack) {
		return player.getOffhandItem() == stack ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
	}
}
