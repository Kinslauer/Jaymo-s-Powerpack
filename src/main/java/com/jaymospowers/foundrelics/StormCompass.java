package com.jaymospowers.foundrelics;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.mixin.LightningBoltAccess;
import com.jaymospowers.power.nanite.server.LightningRodServer;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The storm compass, from old wrecks. Its needle turns to the nearest thunderstorm (Kingdoms' storm cells; it wanders when
 * there is none, or without Kingdoms, where a storm is everywhere at once). Lightning that strikes within
 * {@link #DRAW} blocks of someone carrying an empty one fills it, and the compass
 * hums; the bolt still strikes as any does. It holds one. Used full, it lets the strike go where its holder looks, on whoever is there, them too.
 */
public final class StormCompass extends Item {
	/** How near lightning must strike to fill it, and how far it throws a strike (blocks). */
	static final double DRAW = 24.0, REACH = 48.0;
	/** What the strike does to each body in it, before what a bolt does by itself, and how wide and high it catches them (a bolt's own reach). */
	static final float HARM = 9.0F;
	static final double WIDE = 3.0, HIGH = 9.0;
	/** How long it leaves a player alight (seconds; lightning's own). */
	static final float ALIGHT = 8.0F;
	/** The wait after a strike (ticks). */
	static final int WAIT = 20 * 60;
	/** How often the needle looks for the storm (ticks), and how far the storm must have moved for it to turn (blocks). */
	static final int LOOK_EVERY = 20, TURN = 8;
	static final int COLOR = 0xBFE4FF;
	/** Custom data: set while it holds a strike. */
	static final String FULL = "jaymos_storm";
	/** On a bolt a compass let go: no compass drinks it again. */
	static final String OURS = "jaymospowers.compass_bolt";

	StormCompass(Properties properties) {
		super(properties);
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LightningBolt bolt) {
				struck(level, bolt);
			}
		});
	}

	static boolean full(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(FULL, false);
	}

	static void fill(ItemStack stack, boolean full) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (full) {
				tag.putBoolean(FULL, true);
			} else {
				tag.remove(FULL);
			}
		});
	}

	// ---- filling it --------------------------------------------------------------------------------------------------

	/**
	 * A bolt has come down: the nearest carrier's empty compass drinks from it. The bolt itself still does all it came for,
	 * whoever sent it (a trident, a god's smiting, a storm waking what lies under a rod).
	 */
	private static void struck(ServerLevel level, LightningBolt bolt) {
		if (bolt.entityTags().contains(OURS) || ((LightningBoltAccess)bolt).jaymospowers$isVisualOnly()) {
			return;
		}
		ServerPlayer nearest = null;
		ItemStack empty = ItemStack.EMPTY;
		double best = DRAW * DRAW;
		for (ServerPlayer player : level.players()) {
			double away = player.distanceToSqr(bolt);
			if (away > DRAW * DRAW || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			ItemStack stack = away <= best ? empty(player) : ItemStack.EMPTY;
			if (!stack.isEmpty()) {
				best = away;
				nearest = player;
				empty = stack;
			}
		}
		if (nearest == null) {
			return;
		}
		fill(empty, true);
		MagicFx.bolt(level, bolt.position(), nearest.position().add(0.0, nearest.getBbHeight() * 0.6, 0.0), 0.12F, COLOR, 10);
		level.sendParticles(MagicFx.CRACKLE, nearest.getX(), nearest.getY(0.6), nearest.getZ(), 12, 0.3, 0.4, 0.3, 0.05);
		level.playSound(null, nearest.getX(), nearest.getY(), nearest.getZ(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	private static ItemStack empty(ServerPlayer player) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (stack.getItem() instanceof StormCompass && !full(stack)) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	// ---- the needle --------------------------------------------------------------------------------------------------

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		if (owner.tickCount % LOOK_EVERY != 0) {
			return;
		}
		BlockPos storm = KingdomsCompat.nearestThunder(level, owner.getX(), owner.getZ());
		LodestoneTracker needle = stack.get(DataComponents.LODESTONE_TRACKER);
		if (storm == null) {
			if (needle != null) {
				stack.remove(DataComponents.LODESTONE_TRACKER);
			}
			return;
		}
		GlobalPos was = needle == null ? null : needle.target().orElse(null);
		if (was == null || was.dimension() != level.dimension() || was.pos().distSqr(storm) >= TURN * TURN) {
			stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(level.dimension(), storm)), false));
		}
	}

	/** The needle turning, or the charge coming and going, doesn't take the compass out of the hand and back. */
	@Override
	public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
		return false;
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return full(stack) || super.isFoil(stack);
	}

	// ---- letting it go -----------------------------------------------------------------------------------------------

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer holder)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = holder.getItemInHand(hand);
		if (FoundRelics.left(holder, this) > 0) {
			return InteractionResult.FAIL;
		}
		if (!full(stack) && !holder.hasInfiniteMaterials()) {
			FoundRelics.nothing(holder, "storm.empty");
			return InteractionResult.FAIL;
		}
		LivingEntity body = FoundRelics.sighted(holder, REACH, LivingEntity::isAlive);
		HitResult wall = FoundRelics.wall(holder, REACH);
		if (body == null && wall.getType() == HitResult.Type.MISS) {
			FoundRelics.nothing(holder, "storm.nowhere");
			return InteractionResult.FAIL;
		}
		strike(server, holder, body != null ? body.position() : wall.getLocation());
		fill(stack, false);
		FoundRelics.spend(holder, this, WAIT);
		return InteractionResult.SUCCESS;
	}

	/**
	 * The one strike at {@code at}, its harm laid to whoever threw it. It spares nobody standing in it, the thrower too, but
	 * for a player they may not fight. The bolt itself is only for show, as its own harm has no owner and would ask no such
	 * leave: what lightning does to a body is done here, and it sets no blocks alight.
	 */
	private static void strike(ServerLevel level, ServerPlayer holder, Vec3 at) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt == null) {
			return;
		}
		bolt.addTag(OURS);
		bolt.setCause(holder);
		bolt.setVisualOnly(true);
		bolt.snapTo(at);
		MagicFx.bolt(level, FoundRelics.held(holder), at, 0.16F, COLOR, 10);
		level.addFreshEntity(bolt);
		DamageSource source = level.damageSources().source(DamageTypes.LIGHTNING_BOLT, bolt, holder);
		AABB caught = new AABB(at.x - WIDE, at.y - WIDE, at.z - WIDE, at.x + WIDE, at.y + HIGH, at.z + WIDE);
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, caught, LivingEntity::isAlive)) {
			if (body instanceof Player player && player != holder && !holder.canHarmPlayer(player)) {
				continue;
			}
			if (body instanceof ServerPlayer player && LightningRodServer.grounds(player)) {
				// (the rod inside a nanite host takes it, and is fed)
				body.thunderHit(level, bolt);
			} else if (body.hurtServer(level, source, HARM) && body.isAlive()) {
				// (only whoever the strike was let hurt: a party at peace refuses it, and lightning's own touch wouldn't ask)
				if (body instanceof Player) {
					body.igniteForSeconds(ALIGHT);
				} else {
					// (alight, and a creeper charged, a pig or a villager changed)
					body.thunderHit(level, bolt);
				}
			}
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.storm_compass").withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable("tooltip.jaymospowers.storm_compass." + (full(stack) ? "full" : "empty")).withStyle(ChatFormatting.AQUA));
	}
}
