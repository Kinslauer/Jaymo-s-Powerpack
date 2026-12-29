package com.jaymospowers.foundrelics;

import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The guardian's gaze lens: the eye of one of a sea temple's elder guardians, still looking. Hold use and rest it on a foe
 * and the beam takes hold, thin at first, then brighter and thicker, as a guardian's does; kept on them for {@link #BUILD}
 * ticks it burns through them. If they get out of sight or reach, or the holder looks away, the beam breaks and has to
 * begin again.
 */
public final class GazeLens extends Item {
	/** How far it holds a foe (blocks), how long the beam builds (ticks; an elder's own time) and what it does at the end. */
	static final double REACH = 24.0;
	static final int BUILD = 60;
	static final float HARM = 14.0F;
	/** How far off the foe the holder's look may stray before the beam breaks (the cosine of the angle: some 20 degrees). */
	static final double STEADY = 0.94;
	/** The wait after the beam has burned, and after it broke (ticks). */
	static final int WAIT = 20 * 45, BROKEN_WAIT = 20 * 2;
	/** The beam: drawn again this often and lasting this long (ticks), from thin to thick, from the sea's colour to the eye's. */
	static final int DRAW_EVERY = 2, DRAW_TICKS = 5;
	static final float THIN = 0.03F, THICK = 0.13F;
	static final int COLD = 0x4A7F9E, HOT = 0xFFC24A;
	/** Held as long as the holder likes: a use has no end of its own. */
	private static final int USE_TICKS = 72000;

	/** On whom a holder's beam rests, and since when (game time). */
	private record Gaze(LivingEntity foe, long since) {
	}

	private static final Map<UUID, Gaze> GAZES = new HashMap<>();

	GazeLens(Properties properties) {
		super(properties);
	}

	static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GAZES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GAZES.clear());
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.SPYGLASS;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return USE_TICKS;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer holder) {
			if (FoundRelics.left(holder, this) > 0) {
				return InteractionResult.FAIL;
			}
			GAZES.remove(holder.getUUID());
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
		if (level instanceof ServerLevel server && user instanceof ServerPlayer holder) {
			look(server, holder);
		}
	}

	/** A tick of holding the lens up: finds a foe under the crosshair, or keeps the beam on the one it has. */
	void look(ServerLevel level, ServerPlayer holder) {
		Gaze gaze = GAZES.get(holder.getUUID());
		if (gaze == null) {
			LivingEntity foe = FoundRelics.sighted(holder, REACH, body -> FoundRelics.fair(holder, body));
			if (foe != null) {
				GAZES.put(holder.getUUID(), new Gaze(foe, level.getGameTime()));
				level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 0.9F, 1.0F);
			}
			return;
		}
		LivingEntity foe = gaze.foe();
		if (!foe.isAlive()) {
			// (somebody else finished them: it looks for the next, with nothing lost)
			GAZES.remove(holder.getUUID());
			return;
		}
		if (!holds(holder, foe)) {
			GAZES.remove(holder.getUUID());
			FoundRelics.spend(holder, this, BROKEN_WAIT);
			holder.stopUsingItem();
			FoundRelics.nothing(holder, "lens.broken");
			return;
		}
		long held = level.getGameTime() - gaze.since();
		Vec3 from = FoundRelics.held(holder), to = foe.getBoundingBox().getCenter();
		if (held < BUILD) {
			if (held % DRAW_EVERY == 0) {
				float built = (float)held / BUILD;
				MagicFx.beam(level, from, to, THIN + (THICK - THIN) * built, ARGB.srgbLerp(built, COLD, HOT) & 0xFFFFFF, DRAW_TICKS);
			}
			return;
		}
		GAZES.remove(holder.getUUID());
		MagicFx.beam(level, from, to, THICK * 1.6F, HOT, 10);
		MagicFx.blast(level, to, foe.getBbWidth() * 0.7F, HOT);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.ELDER_GUARDIAN_HURT, SoundSource.PLAYERS, 0.8F, 1.4F);
		foe.hurtServer(level, level.damageSources().indirectMagic(holder, holder), HARM);
		FoundRelics.spend(holder, this, WAIT);
		holder.stopUsingItem();
	}

	/** Whether {@code holder} still has {@code foe}: near enough, still a fair foe, looked at, nothing between them. */
	private static boolean holds(ServerPlayer holder, LivingEntity foe) {
		if (foe.level() != holder.level() || foe.distanceToSqr(holder) > REACH * REACH || !FoundRelics.fair(holder, foe) || !holder.hasLineOfSight(foe)) {
			return false;
		}
		// (a big or near foe is on the crosshair well off its middle)
		Vec3 to = foe.getBoundingBox().getCenter().subtract(holder.getEyePosition());
		return foe.getBoundingBox().inflate(0.5).contains(holder.getEyePosition()) || to.normalize().dot(holder.getLookAngle()) >= STEADY
			|| foe.getBoundingBox().inflate(0.5).clip(holder.getEyePosition(), holder.getEyePosition().add(holder.getLookAngle().scale(REACH))).isPresent();
	}

	/** Whom {@code holder}'s beam rests on now, or null. */
	static @Nullable LivingEntity on(ServerPlayer holder) {
		Gaze gaze = GAZES.get(holder.getUUID());
		return gaze == null ? null : gaze.foe();
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
		if (!level.isClientSide()) {
			GAZES.remove(user.getUUID());
		}
		return false;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.guardians_gaze_lens").withStyle(ChatFormatting.GRAY));
	}
}
