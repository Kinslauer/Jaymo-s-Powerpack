package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Log hooks (Sable Trees' log hook, MIT, its art kept with its notice; our own code). Hold use on a fallen log to hook it
 * and drag it toward you: it pulls hard along the ground and lifts little. It lets go once the log is further than its
 * reach (plus {@link #SLACK}), once you look away from it, or when you stop holding use or put the hook away. Works on
 * our lying trees ({@link FallingTree#drag}, a settled one waking first) and Felled's ({@link FelledCompat#pull}).
 * Andy picked both hooks: a crude one of bone and flint from the grid, and a stronger iron one forged through Tinkers.
 */
public final class LogHook extends Item {
	/** Crude: uses, reach, drag speed (blocks a tick, ours), logs pulled at full speed, Felled pull (blocks a second, most gained a tick), lift. */
	static final int CRUDE_USES = 40, IRON_USES = 250;
	/** How far past its reach the log may get before the hook slips off. */
	static final double SLACK = 1.5;
	/** Looking further off it than this (the dot of the look and the way to it) and the hook comes away. */
	static final double AIM = 0.6;
	/** Closer than this (level), it's at your feet: no more pull. */
	static final double CLOSE = 1.5;
	/** A use worn off the hook every this many ticks of pulling. */
	static final int WEAR_TICKS = 20;

	public static Item CRUDE, IRON;

	private final double reach, speed, felledSpeed, felledMost, lift;
	private final int fullLogs;

	/** What a player has hooked: one of our logs, or a Felled tree's cell. */
	private record Hold(@Nullable FallingTree tree, FallingTree.@Nullable Piece piece, FelledCompat.@Nullable Cell cell, long lastTick) {
		Hold at(long tick) {
			return new Hold(tree, piece, cell, tick);
		}
	}

	private static final Map<Player, Hold> HOLDS = new WeakHashMap<>();

	private LogHook(Item.Properties properties, double reach, double speed, int fullLogs, double felledSpeed, double felledMost, double lift) {
		super(properties);
		this.reach = reach;
		this.speed = speed;
		this.fullLogs = fullLogs;
		this.felledSpeed = felledSpeed;
		this.felledMost = felledMost;
		this.lift = lift;
	}

	public static void register() {
		CRUDE = item("crude_log_hook", p -> new LogHook(p.durability(CRUDE_USES), 4.0, 0.04, 6, 1.2, 0.15, 0.1));
		IRON = item("iron_log_hook", p -> new LogHook(p.durability(IRON_USES), 5.0, 0.07, 12, 2.4, 0.3, 0.2));
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES)
			.register(output -> {
				output.accept(new ItemStack(CRUDE));
				output.accept(new ItemStack(IRON));
			});
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key).stacksTo(1)));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.SPEAR;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
		if (!(level instanceof ServerLevel server) || !(user instanceof Player player)) {
			return;
		}
		long now = server.getGameTime();
		Hold hold = HOLDS.get(player);
		if (hold != null && now - hold.lastTick() > 2) {
			// (from an earlier pull)
			hold = null;
		}
		if (hold == null) {
			if (now % 4 != 0) {
				return;
			}
			hold = this.grab(server, player, now);
			if (hold == null) {
				HOLDS.remove(player);
				return;
			}
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 0.7F);
		}
		Vec3 at = hold.tree() != null ? hold.tree().at(hold.piece()) : FelledCompat.at(hold.cell());
		Vec3 eye = player.getEyePosition();
		if (at == null || at.distanceTo(eye) > this.reach + SLACK || player.getViewVector(1.0F).dot(at.subtract(eye).normalize()) < AIM) {
			this.letGo(server, player, at);
			return;
		}
		HOLDS.put(player, hold.at(now));
		Vec3 flat = new Vec3(player.getX() - at.x, 0.0, player.getZ() - at.z);
		if (flat.length() < CLOSE) {
			return;
		}
		Vec3 way = flat.normalize();
		boolean moved = hold.tree() != null
			? hold.tree().drag(server, hold.piece(), way, this.speed, this.fullLogs)
			: FelledCompat.pull(hold.cell(), way.add(0.0, this.lift, 0.0).normalize(), this.felledSpeed, this.felledMost, this.fullLogs);
		if (moved && (now % WEAR_TICKS) == 0) {
			stack.hurtAndBreak(1, player, player.getUsedItemHand() == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND);
			player.causeFoodExhaustion(0.05F);
			server.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6F, 0.6F);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
		if (user instanceof Player player) {
			HOLDS.remove(player);
		}
		return true;
	}

	private void letGo(ServerLevel level, Player player, @Nullable Vec3 at) {
		HOLDS.remove(player);
		Vec3 where = at == null ? player.position() : at;
		level.playSound(null, where.x, where.y, where.z, SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.6F, 1.2F);
		player.stopUsingItem();
	}

	/** The log the player is looking at within reach, hooked: a settled tree's wakes first. */
	private @Nullable Hold grab(ServerLevel level, Player player, long now) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		for (double d = 0.5; d <= this.reach; d += 0.25) {
			Vec3 at = eye.add(look.scale(d));
			BlockPos pos = BlockPos.containing(at);
			if (SettledTrees.settled(level, pos)) {
				SettledTrees.wake(level, pos);
			}
			FallingTree.LogHit hit = FallingTree.logAt(level, at);
			if (hit != null) {
				return new Hold(hit.tree(), hit.piece(), null, now);
			}
			FelledCompat.Cell cell = FelledCompat.logAt(level, at);
			if (cell != null) {
				return new Hold(null, null, cell, now);
			}
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return null;
			}
		}
		return null;
	}
}
