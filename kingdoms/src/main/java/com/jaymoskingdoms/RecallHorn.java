package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.vampires.Fledglings;
import com.jaymoskingdoms.night.vampires.Servants;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.player.gear.Gadgets;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Discipline;
import com.jaymoskingdoms.player.skills.TreeLocks;
import com.jaymoskingdoms.sailing.Ship;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The recall horn (Andy's pick c3 from the Villager Legion list, the idea only): held and blown like a goat horn, a long
 * call heard {@link #RANGE} blocks off. Everyone of yours who takes your orders ({@link Followers#takesOrders}: family,
 * hired help, your company's soldiers in any group, companions) within {@link #RANGE} blocks, in land that is loaded and
 * live, drops the post, patrol, hold, hunt or ranks they were on and comes to you, as told Come on the quick-order keys
 * ({@link QuickOrders#COME}): MCA's follow ({@link Followers#take}), and for a while they fight only what's near you.
 * Your company's group choice ({@link Company#heeds}) doesn't matter to it. Riders ride. Those far off walk the whole
 * way: while they're on it MCA's teleport to a walk target it can't reach is held ({@link Attention#heed}), and one who
 * stops gaining ground on you is given the next stretch of the way ({@link #WAYPOINT} blocks toward you) every
 * {@link #EVERY} ticks, until they're within {@link #ARRIVED} blocks, get another order, or {@link #MOST_TICKS} pass.
 * Those who refuse an order refuse this too (Truth commandments, a tongue they don't share, the possessed, the far gone
 * with the Murmur); children, sleepers and the downed are left be, and a hand aboard a ship under way keeps their station.
 * The action bar says how many heard. One entity search when it's blown; after that only those on their way are looked at.
 */
public final class RecallHorn {
	/** How far the call carries (blocks), and near enough that MCA's follow is left to bring them the rest of the way. */
	static final double RANGE = 256.0, ARRIVED = 16.0;
	/** A stretch of the way given to one who stopped gaining ground (blocks), and the least gain that counts as headway. */
	static final double WAYPOINT = 16.0, HEADWAY = 1.0;
	/** The blow, and the wait before it sounds again (ticks: a goat horn's seven seconds). */
	static final int BLOW_TICKS = 140;
	/** Those on their way are looked at this often (ticks), and left to MCA after this long (ticks). */
	static final int EVERY = 40, MOST_TICKS = 20 * 180;
	/** The goat horn call it sounds (the "call" of the eight). */
	static final int CALL = 5;
	public static Item ITEM;

	/** One on their way to whoever blew it: how far off they were at the last look (blocks). */
	private static final class Answering {
		final Villager v;
		final UUID by;
		final long until;
		double last;

		Answering(Villager v, UUID by, long until, double last) {
			this.v = v;
			this.by = by;
			this.until = until;
			this.last = last;
		}
	}

	private static final Map<UUID, Answering> ON_THE_WAY = new HashMap<>();

	private RecallHorn() {
	}

	static void register() {
		ITEM = Gadgets.item("recall_horn", Rarity.UNCOMMON, Horn::new);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ITEM));
		ServerTickEvents.END_SERVER_TICK.register(RecallHorn::tick);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> ON_THE_WAY.remove(entity.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ON_THE_WAY.clear());
	}

	/** {@code player} blew the horn: the call sounds, and those of theirs who hear it come. */
	static void blow(ServerLevel level, ServerPlayer player) {
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(CALL).value(), SoundSource.PLAYERS,
			(float)(RANGE / 16.0), 0.9F);
		player.gameEvent(GameEvent.INSTRUMENT_PLAY);
		if (!McaCompat.LOADED || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (!TreeLocks.check(player, TreeLocks.Lock.ORDERS)) {
			// (Andy's skill-tree locks) giving orders is learned: Command
			return;
		}
		// (class trees) an order given: the Warlord's
		ClassTrees.giveEvery(player, Classes.PlayerClass.WARLORD, ClassTrees.XP_ORDER, "order", 100L);
		int heard = 0;
		Villager only = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && v.distanceToSqr(player) <= RANGE * RANGE
				&& level.isPositionEntityTicking(v.blockPosition()) && Followers.takesOrders(v, player))) {
			if (!answers(v, player)) {
				continue;
			}
			call(level, v, player);
			heard++;
			only = v;
		}
		if (heard == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.recall_horn.none").withStyle(ChatFormatting.GRAY));
		} else if (heard == 1) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.recall_horn.heard_one", only.getDisplayName()).withStyle(ChatFormatting.GOLD));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.recall_horn.heard", heard).withStyle(ChatFormatting.GOLD));
		}
	}

	/** {@code v} heard {@code player}'s horn (this one, or {@link GuildHorn}): they leave their post and make their way over. */
	static void call(ServerLevel level, Villager v, ServerPlayer player) {
		Followers.take(v, player, Followers.FOLLOW);
		QuickOrders.close(v, player, QuickOrders.CLOSE_TICKS);
		LeaningDrift.ordered(v, QuickOrders.COME);
		double far = Math.sqrt(v.distanceToSqr(player));
		if (far > ARRIVED) {
			ON_THE_WAY.put(v.getUUID(), new Answering(v, player.getUUID(), level.getGameTime() + MOST_TICKS, far));
		}
	}

	/**
	 * Whether {@code v} answers {@code player}'s call: not one who won't follow by their commandments, doesn't share a
	 * tongue with them (a thrall or a fledgling at night knows their master's will without one), has turned on them or is
	 * far gone with the Murmur, and not a hand aboard a ship under way (one aboard a ship lying still steps off).
	 */
	static boolean answers(Villager v, ServerPlayer player) {
		if (Commandments.refusesCommand(v, player, "follow")) {
			return false;
		}
		if (!Languages.understands(player, v) && !Discipline.commands(player, v) && !Servants.ownedBy(v, player) && !Fledglings.heeds(v, player)) {
			if (v.distanceToSqr(player) <= Followers.ALL_RANGE * Followers.ALL_RANGE) {
				Languages.shrug(player, v);
			}
			return false;
		}
		if (Possession.held(v) || Murmur.ignores(v, player)) {
			return false;
		}
		if (v.getVehicle() instanceof Ship ship && (Crewmen.tagged(v) || Company.soldier(v))) {
			if (ship.getDeltaMovement().horizontalDistanceSqr() > Followers.STILL * Followers.STILL) {
				return false;
			}
			v.stopRiding();
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (ON_THE_WAY.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Answering> it = ON_THE_WAY.values().iterator(); it.hasNext();) {
			Answering a = it.next();
			Villager v = a.v;
			ServerPlayer player = server.getPlayerList().getPlayer(a.by);
			if (player == null || !v.isAlive() || v.isRemoved() || v.level() != player.level() || !(v.level() instanceof ServerLevel level)
				|| v.level().getGameTime() >= a.until || !a.by.equals(McaCompat.following(v))) {
				// gone, given another order, or it's taken too long: MCA's own follow has them from here
				it.remove();
				continue;
			}
			double far = Math.sqrt(v.distanceToSqr(player));
			if (far <= ARRIVED) {
				it.remove();
				continue;
			}
			step(level, v, player, a, far);
		}
	}

	/** One on their way: they walk it (no teleport), and one who has stopped gaining ground is given the next stretch. */
	private static void step(ServerLevel level, Villager v, ServerPlayer player, Answering a, double far) {
		Attention.heed(v);
		boolean headway = a.last - far >= HEADWAY;
		a.last = far;
		LivingEntity foe = Comrades.target(v);
		if (headway || foe != null || v.isSleeping() || Downed.isDowned(v)) {
			return;
		}
		double dx = player.getX() - v.getX(), dz = player.getZ() - v.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0) {
			return;
		}
		double step = Math.min(WAYPOINT, len);
		BlockPos column = BlockPos.containing(v.getX() + dx / len * step, v.getY(), v.getZ() + dz / len * step);
		BlockPos goal = column;
		if (Loaded.made(level, column)) {
			// on the open ground where it's near their own height; under a roof or in a cave, at their height
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(top.getY() - v.getY()) <= 6.0) {
				goal = top;
			}
		}
		// (a rider's way steers their horse, as MCA's own follow does)
		v.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, v.isPassenger() ? 1.4 : 0.8);
	}

	static final class Horn extends Item {
		Horn(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			player.startUsingItem(hand);
			player.getCooldowns().addCooldown(stack, BLOW_TICKS);
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				blow(server, sp);
				sp.awardStat(Stats.ITEM_USED.get(this));
			}
			return InteractionResult.CONSUME;
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return ItemUseAnimation.TOOT_HORN;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return BLOW_TICKS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.recall_horn").withStyle(ChatFormatting.GRAY));
		}
	}
}
