package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Food offered to you (Andy 2026-12-09, picks f2 to f4): Frig said "You'd be welcome to a bowl" and gave nothing. Now an
 * offer of food is a real one, put to you as a question with Accept and Decline ({@link Menus#ask}, a hail you answer):
 * <ul>
 * <li>Accepted: at a meal at home just now, they take you to their table and you're served with them ({@link Meals#seat});
 * otherwise they hand you something from what they carry, a stew or soup first. Gone by then, they say so.</li>
 * <li>Declined: they leave you be. No answer: they carry on.</li>
 * <li>Only one with food on them offers it ({@link Replies}: one with nothing says so instead).</li>
 * <li>A gentle or kindhearted soul, or one who likes you, seeing you go hungry (your hunger low) offers once a day, unasked.</li>
 * </ul>
 */
public final class Offers {
	/** How often a hungry player is looked at (ticks), and the hunger (of 20) at or under which they're offered food. */
	static final int CHECK = 100, HUNGRY = 6;
	/** How near one must be to see you go hungry (blocks). */
	static final double RANGE = 10.0;
	/** Lines of each kind. */
	static final int LINES = 3;
	/** After one offer, how long before another is offered to the same player by anyone (ticks). */
	static final long PLAYER_GAP = 1200L;
	private static final long DAY = 24000L;

	/** "villager/player" → the day they last offered unasked; player → the time anyone last did. */
	private static final Map<String, Long> OFFERED = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Offers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Offers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OFFERED.clear();
			LAST.clear();
		});
	}

	/** Whether {@code who} carries food they could share. */
	static boolean hasFood(LivingEntity who) {
		return slot(pack(who)) >= 0;
	}

	private static @Nullable SimpleContainer pack(LivingEntity who) {
		return who instanceof InventoryCarrier carrier ? carrier.getInventory() : null;
	}

	/** The slot of {@code pack} to share from: a stew or soup first, else the first plain food; -1 if none. */
	private static int slot(@Nullable SimpleContainer pack) {
		if (pack == null) {
			return -1;
		}
		int any = -1;
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			if (stack.isEmpty() || !stack.has(DataComponents.FOOD) || Approaches.NOT_FOOD.contains(stack.getItem())) {
				continue;
			}
			if (stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW) || stack.is(Items.BEETROOT_SOUP)) {
				return i;
			}
			if (any < 0) {
				any = i;
			}
		}
		return any;
	}

	/** {@code who} says {@code words}, an offer of food, and {@code player} answers it: Accept or Decline. */
	static void food(ServerPlayer player, LivingEntity who, Component words) {
		Menus.ask(player, who, words, List.of(
			Menus.Choice.of(Component.translatable("offer.jaymoskingdoms.food.accept"), p -> accepted(p, who)),
			Menus.Choice.of(Component.translatable("offer.jaymoskingdoms.food.decline"), p -> declined(p, who))));
	}

	private static void accepted(ServerPlayer player, LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level)) {
			return;
		}
		RandomSource random = who.getRandom();
		Component name = Recollections.nameTo(player, who);
		if (who instanceof Villager v && Meals.seat(v, player)) {
			// at their table now: served with them when you come and sit
			Speech.sayTo(level, who, player, Component.translatable("offer.jaymoskingdoms.food.table." + random.nextInt(LINES), name), Speech.WHITE);
			return;
		}
		SimpleContainer pack = pack(who);
		int slot = slot(pack);
		if (pack == null || slot < 0) {
			Speech.sayTo(level, who, player, Component.translatable("offer.jaymoskingdoms.food.gone." + random.nextInt(LINES), name), Speech.WHITE);
			return;
		}
		ItemStack stack = pack.removeItem(slot, 1);
		if (who instanceof net.minecraft.world.entity.Mob mob) {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		who.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (!player.getInventory().add(stack)) {
			player.spawnAtLocation(level, stack);
		}
		player.getInventory().setChanged();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
		Speech.sayTo(level, who, player, Component.translatable("offer.jaymoskingdoms.food.given." + random.nextInt(LINES), name, stack.getHoverName()),
			Speech.WHITE);
	}

	private static void declined(ServerPlayer player, LivingEntity who) {
		if (who.level() instanceof ServerLevel level) {
			Speech.sayTo(level, who, player, Component.translatable("offer.jaymoskingdoms.food.declined." + SharedHistory.toneNoGreed(who).key() + "."
				+ who.getRandom().nextInt(LINES), Recollections.nameTo(player, who)), Speech.WHITE);
		}
	}

	// ---- seeing you go hungry --------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || player.isCreative() || !player.isAlive() || player.getFoodData().getFoodLevel() > HUNGRY
				|| Downed.isDowned(player) || PowersCompat.fainted(player) || Menus.asking(player)
				|| !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			Long last = LAST.get(player.getUUID());
			if (last != null && now - last < PLAYER_GAP) {
				continue;
			}
			long day = now / DAY;
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE), v -> kind(v, player, day))) {
				LAST.put(player.getUUID(), now);
				OFFERED.put(v.getUUID() + "/" + player.getUUID(), day);
				v.getLookControl().setLookAt(player, 30.0F, 30.0F);
				food(player, v, Component.translatable("offer.jaymoskingdoms.hungry." + SharedHistory.toneNoGreed(v).key() + "."
					+ v.getRandom().nextInt(LINES), Recollections.nameTo(player, v)));
				break;
			}
		}
	}

	/** Whether {@code v} would offer {@code player} food today: kind or fond of them, free to, and with food on them. */
	private static boolean kind(Villager v, ServerPlayer player, long day) {
		if (!v.isAlive() || v.isBaby() || v.getTarget() != null || Downed.isDowned(v) || Conversations.busy(v) || !v.hasLineOfSight(player)
			|| Hails.foe(v, player) || Introductions.wary(player, v)) {
			return false;
		}
		Long offered = OFFERED.get(v.getUUID() + "/" + player.getUUID());
		if (offered != null && offered == day) {
			return false;
		}
		int hearts = McaCompat.heartsOf(v, player);
		if (hearts < RefusalHints.DISLIKE_HEARTS) {
			return false;
		}
		boolean warm = "gentle".equals(RefusalHints.tone(v)) || Temperaments.is(v, Temperaments.Temperament.KINDHEARTED)
			|| hearts >= RefusalHints.CLOSE_HEARTS;
		return warm && hasFood(v);
	}
}
