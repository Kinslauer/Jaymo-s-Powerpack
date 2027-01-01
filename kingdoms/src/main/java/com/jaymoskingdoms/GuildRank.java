package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Gadgets;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A player's own name in the adventurers' guild (Andy's RPG ports picks ga-rank and ga-mark, 2026-12-28), beside the
 * renown of any tavern they hold ({@link TavernGuild}) and not instead of it.
 * <ul>
 * <li><b>Rank.</b> Five steps ({@link #STEPS}), by how many jobs they've finished: every one {@link GuildHouses} is told of
 * (a trip or a raid won by their party, a bounty, a paid quest). From the third step a guild tavern's folk have harder work
 * for them, once a day ({@link #STARS}), and better adventurers come to a tavern they're near ({@link #HIRE_LEVELS}). It
 * never adds to a blow.</li>
 * <li><b>The mark.</b> A token that shows the rank and changes with it, asked of a guild tavern's folk once a job is done, and
 * asked of them again if it's lost. Those who see it on you greet you by it.</li>
 * </ul>
 * It's kept on the Overworld by the name the houses know the player by ({@link GuildHouses#key}: a mask's own while they wear
 * one), so it lives through death, and counts while they're away. The horn is {@link GuildHorn}'s, the seals {@link GuildSeals}'.
 */
final class GuildRank {
	/** How many finished jobs each step starts at: Fresh Hand, Steady Hand, Proven Hand, Old Hand, First Hand. */
	static final int[] STEPS = {0, 5, 15, 35, 70};
	/** The stars of the harder work a guild tavern's folk have for each step (0: none). */
	static final int[] STARS = {0, 0, 3, 4, 5};
	/** So many levels more for the adventurers who come to a tavern the player is near, at each step. */
	static final int[] HIRE_LEVELS = {0, 0, 1, 2, 3};
	/** The step from which they'll trust you with the guild's horn. */
	static final int HORN_AT = 1;
	/** A mark is looked at this often (ticks); held up, one of the company this near answers it (blocks), and it rests this long (ticks). */
	static final int LOOK_EVERY = 40, SHOW_REST = 60;
	static final double SHOWN = 8.0;

	private static final String OWNER = "guild_owner", NAME = "guild_owner_name";
	static Item MARK;

	/**
	 * What the guild keeps on one player: jobs finished, the last step they were congratulated on, the last day they were given
	 * the guild's harder work, whether they've had a mark and a horn, and the house whose seal is theirs ("" for none).
	 */
	record Name(int jobs, int told, long day, boolean marked, boolean horn, String seal) {
		static final Name NEW = new Name(0, 0, -1L, false, false, "");
		static final Codec<Name> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("jobs", 0).forGetter(Name::jobs), Codec.INT.optionalFieldOf("told", 0).forGetter(Name::told),
			Codec.LONG.optionalFieldOf("day", -1L).forGetter(Name::day), Codec.BOOL.optionalFieldOf("marked", false).forGetter(Name::marked),
			Codec.BOOL.optionalFieldOf("horn", false).forGetter(Name::horn), Codec.STRING.optionalFieldOf("seal", "").forGetter(Name::seal)).apply(i, Name::new));

		Name withJobs(int n) {
			return new Name(n, this.told, this.day, this.marked, this.horn, this.seal);
		}

		Name withTold(int step) {
			return new Name(this.jobs, step, this.day, this.marked, this.horn, this.seal);
		}

		Name withDay(long today) {
			return new Name(this.jobs, this.told, today, this.marked, this.horn, this.seal);
		}

		Name withMark() {
			return new Name(this.jobs, this.told, this.day, true, this.horn, this.seal);
		}

		Name withHorn() {
			return new Name(this.jobs, this.told, this.day, this.marked, true, this.seal);
		}

		Name withSeal(String house) {
			return new Name(this.jobs, this.told, this.day, this.marked, this.horn, house);
		}
	}

	/** On the Overworld: player (or mask) → what the guild keeps on them. */
	static final AttachmentType<Map<String, Name>> NAMES = AttachmentRegistry.create(JaymosKingdoms.id("guild_names"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Name.CODEC)));

	private GuildRank() {
	}

	static void register() {
		MARK = Gadgets.item("guild_mark", Rarity.UNCOMMON, Mark::new);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(MARK));
	}

	// ---- the rank ------------------------------------------------------------------------------------------------------

	static Name of(MinecraftServer server, String who) {
		return Factions.level(server).getAttachedOrElse(NAMES, Map.<String, Name>of()).getOrDefault(who, Name.NEW);
	}

	static Name of(ServerPlayer player) {
		return of(player.level().getServer(), GuildHouses.key(player));
	}

	static void change(MinecraftServer server, String who, UnaryOperator<Name> how) {
		ServerLevel level = Factions.level(server);
		Map<String, Name> all = new HashMap<>(level.getAttachedOrElse(NAMES, Map.of()));
		all.put(who, how.apply(all.getOrDefault(who, Name.NEW)));
		level.setAttached(NAMES, Map.copyOf(all));
	}

	static void change(ServerPlayer player, UnaryOperator<Name> how) {
		change(player.level().getServer(), GuildHouses.key(player), how);
	}

	/** {@code who} finished a job (from {@link GuildHouses}, which hears of each once). */
	static void finished(MinecraftServer server, String who) {
		change(server, who, n -> n.withJobs(n.jobs() + 1));
	}

	/** The step {@code jobs} finished jobs come to, 0 (Fresh Hand) to 4 (First Hand). */
	static int step(int jobs) {
		int s = 0;
		for (int i = 0; i < STEPS.length; i++) {
			if (jobs >= STEPS[i]) {
				s = i;
			}
		}
		return s;
	}

	static int step(ServerPlayer player) {
		return step(of(player).jobs());
	}

	static Component word(int step) {
		return Component.translatable("guild_rank.jaymoskingdoms." + step);
	}

	/** The rank and what it takes to go up one: the ledger's line, and what a mark held up shows. */
	static Component line(ServerPlayer player) {
		int jobs = of(player).jobs(), step = step(jobs);
		return step == STEPS.length - 1 ? Component.translatable("guild_rank.jaymoskingdoms.line.top", word(step), jobs)
			: Component.translatable("guild_rank.jaymoskingdoms.line", word(step), jobs, STEPS[step + 1] - jobs, word(step + 1));
	}

	/** So many levels more for an adventurer who comes to a tavern with {@code player} near it. */
	static int hireLevels(@Nullable ServerPlayer player) {
		return player == null ? 0 : HIRE_LEVELS[step(player)];
	}

	// ---- what's given in someone's name (the mark, the seals) ------------------------------------------------------------

	/** {@code stack} made out to {@code player}, by the name the guild knows them by. */
	static ItemStack made(ItemStack stack, ServerPlayer player) {
		CompoundTag tag = new CompoundTag();
		tag.putString(OWNER, GuildHouses.key(player));
		// (a mask's things carry nobody's name)
		if (GuildHouses.key(player).equals(player.getStringUUID())) {
			tag.putString(NAME, player.getGameProfile().name());
		}
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** {@code stack} was made out to {@code player}, as they go now. */
	static boolean owns(ServerPlayer player, ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && GuildHouses.key(player).equals(data.copyTag().getStringOr(OWNER, ""));
	}

	/** Whose it is, for its tooltip; null where it carries no name. */
	static @Nullable Component ownerLine(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String name = data == null ? "" : data.copyTag().getStringOr(NAME, "");
		return name.isEmpty() ? null : Component.translatable("tooltip.jaymoskingdoms.guild_owner", name).withStyle(ChatFormatting.GRAY);
	}

	/** The look {@code stack} has now (its model's case), or "". */
	static String look(ItemStack stack) {
		CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
		return data == null || data.strings().isEmpty() ? "" : data.strings().getFirst();
	}

	static void look(ItemStack stack, String look) {
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(look), List.of()));
	}

	static void give(ServerPlayer player, Villager from, ItemStack stack) {
		from.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 0.9F);
	}

	// ---- the mark ------------------------------------------------------------------------------------------------------

	static ItemStack mark(ServerPlayer player) {
		ItemStack stack = made(new ItemStack(MARK), player);
		look(stack, Integer.toString(step(player)));
		return stack;
	}

	/** {@code player} has their own mark on them. */
	static boolean marked(ServerPlayer player) {
		return carries(player, stack -> stack.is(MARK) && owns(player, stack));
	}

	static boolean carries(ServerPlayer player, Predicate<ItemStack> what) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (what.test(player.getInventory().getItem(i))) {
				return true;
			}
		}
		return false;
	}

	// ---- at a guild tavern's table -----------------------------------------------------------------------------------------

	/**
	 * How {@code v} greets {@code player} for their mark, {@code usual} being what they'd say anyway: a step up is
	 * congratulated once, by anyone who isn't cold or wary; else ({@code plain}: nothing warmer to say) by the rank it shows.
	 */
	static Component greeting(ServerPlayer player, Villager v, Component usual, boolean plain) {
		if (!marked(player) || Introductions.wary(player, v)) {
			return usual;
		}
		Name n = of(player);
		int step = step(n.jobs());
		if (step > n.told()) {
			change(player, x -> x.withTold(step));
			if (v.level() instanceof ServerLevel level) {
				level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
			}
			return Component.translatable("adventurer.jaymoskingdoms.rank.rose", word(step));
		}
		return plain && step > 0 ? Component.translatable("adventurer.jaymoskingdoms.rank.greet." + step) : usual;
	}

	/** {@code player} asks {@code v}, in a tavern of {@code house}, about their own name in the guild: what it's worth, and what it can have. */
	static void ask(ServerPlayer player, Villager v, GuildHouses.House house) {
		if (!(v.level() instanceof ServerLevel level)) {
			return;
		}
		Name n = of(player);
		int step = step(n.jobs());
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.rank.ask.mark" + (n.marked() ? "_again" : "")),
			n.jobs() > 0 && !marked(player), p -> hand(p, v, () -> {
				give(p, v, mark(p));
				change(p, x -> x.withMark().withTold(Math.max(x.told(), step(x.jobs()))));
				say(level, v, p, n.marked() ? "mark_again" : "mark");
			})));
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.rank.ask.horn" + (n.horn() ? "_again" : "")),
			step >= HORN_AT && !carries(player, s -> s.is(GuildHorn.ITEM)), p -> hand(p, v, () -> {
				give(p, v, new ItemStack(GuildHorn.ITEM));
				change(p, Name::withHorn);
				say(level, v, p, n.horn() ? "horn_again" : "horn");
			})));
		Faction f = Quests.settlement(level, v);
		if (STARS[step] > 0 && f != null) {
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.rank.ask.work", "★".repeat(STARS[step])), n.day() != today(level),
				p -> work(level, p, v, f)));
		}
		boolean trusted = GuildHouses.step(player, house) >= GuildSeals.GIVEN_AT, has = GuildSeals.has(player, house);
		boolean others = !n.seal().isEmpty() && !n.seal().equals(house.key);
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.rank.ask.seal" + (others ? "_change" : ""), house.title()), trusted && !has,
			p -> hand(p, v, () -> {
				if (GuildHouses.step(p, house) >= GuildSeals.GIVEN_AT) {
					change(p, x -> x.withSeal(house.key));
					give(p, v, GuildSeals.make(p, house));
					say(level, v, p, "seal." + house.key);
				}
			})));
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.leave"), p -> {
		}));
		Menus.ask(player, v, Component.translatable("adventurer.jaymoskingdoms.rank.card", line(player)), choices);
	}

	/** Something is handed over, if both are still there for it. */
	private static void hand(ServerPlayer player, Villager v, Runnable what) {
		if (v.isAlive() && !Downed.isDowned(v) && v.level() == player.level() && v.distanceToSqr(player) < SHOWN * SHOWN) {
			what.run();
		}
	}

	private static void say(ServerLevel level, Villager v, ServerPlayer player, String key) {
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.rank.said." + key), Speech.WHITE);
	}

	private static long today(ServerLevel level) {
		return level.getOverworldClockTime() / 24000L;
	}

	/** The guild's harder work for the day: real board work ({@link BoardWork}), as many stars as the player's rank is good for. */
	private static void work(ServerLevel level, ServerPlayer player, Villager v, Faction f) {
		int stars = STARS[step(player)];
		long today = today(level);
		if (stars == 0 || of(player).day() == today) {
			return;
		}
		boolean ok = BoardWork.hard(level, player, v, f, stars);
		if (ok) {
			change(player, x -> x.withDay(today));
			Adventurers.stayOn(level, v);
		}
		say(level, v, player, ok ? "work" : "work_none");
	}

	/** {@code player} holds their mark up: the rank on it, and a word from the nearest of a guild tavern's company. */
	private static void show(ServerLevel level, ServerPlayer player, ItemStack stack) {
		if (!owns(player, stack)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.guild_mark.other").withStyle(ChatFormatting.GRAY));
			return;
		}
		player.sendOverlayMessage(line(player).copy().withStyle(ChatFormatting.GOLD));
		Villager near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SHOWN),
			v -> v.isAlive() && Adventurers.is(v) && !v.isSleeping() && !Downed.isDowned(v) && v.hasLineOfSight(player)).stream()
			.min(Comparator.comparingDouble(v -> v.distanceToSqr(player))).orElse(null);
		if (near == null || Introductions.wary(player, near)) {
			return;
		}
		GuildHouses.House house = GuildHouses.here(level, near.blockPosition());
		if (house == null || GuildHouses.step(player, house) == GuildHouses.COLD && !TavernMembers.of(near, player)) {
			return;
		}
		near.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, near, player, Component.translatable("adventurer.jaymoskingdoms.rank.shown." + step(player)), Speech.WHITE);
	}

	static final class Mark extends Item {
		Mark(Properties properties) {
			super(properties);
		}

		@Override
		public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
			if (owner.tickCount % LOOK_EVERY == 0 && owner instanceof ServerPlayer player) {
				refresh(level, player, stack);
			}
		}

		/** The mark on its owner shows the rank they have now; it rings when that has gone up. */
		static void refresh(ServerLevel level, ServerPlayer player, ItemStack stack) {
			String now = Integer.toString(step(player));
			if (!owns(player, stack) || look(stack).equals(now)) {
				return;
			}
			look(stack, now);
			level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.1F);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			player.getCooldowns().addCooldown(stack, SHOW_REST);
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				show(server, sp, stack);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			String look = look(stack);
			builder.accept(Component.translatable("guild_rank.jaymoskingdoms." + (look.isEmpty() ? "0" : look)).withStyle(ChatFormatting.GOLD));
			Component owner = ownerLine(stack);
			if (owner != null) {
				builder.accept(owner);
			}
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.guild_mark").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
