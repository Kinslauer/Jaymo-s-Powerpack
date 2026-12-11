package com.jaymoskitchen.pw.fishing;

import java.util.Locale;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Track D, as Kitchen keeps it: a fish lands alive ({@link FishCatch#ALIVE_TICKS}, longer in a keepnet). Putting it back
 * by using it on water (catch and release) stays in Powers (Andy's Vanilla+ pick c8). Sneak and use to look it over: what it
 * is, its weight and length, who caught it and when, and how long it has left out of the water; alive, it's held up in
 * your arms ({@link LiveFish}).
 */
public final class CatchRelease {
	private CatchRelease() {
	}

	static void init() {
		UseItemCallback.EVENT.register(CatchRelease::use);
		LiveFish.init();
	}

	private static InteractionResult use(Player player, Level level, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		FishCatch.Info info = FishCatch.info(stack);
		if (info == null) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			if (player instanceof ServerPlayer sp) {
				// looked over, and held up for all to see while it lives
				if (info.alive(level.getGameTime()) && hand == InteractionHand.MAIN_HAND) {
					LiveFish.holdUp(sp, stack, info);
				}
				sp.sendOverlayMessage(describe(info, level.getGameTime()));
			}
			return InteractionResult.SUCCESS;
		}
		// (Kitchen: putting a landed fish back by using it on water is Powers' catch and release; Andy kept that in Powers)
		return InteractionResult.PASS;
	}

	/** The live fish {@code info} tells of, at {@code at}, not yet in the world; null if there's no live kind to make. */
	static @Nullable Entity make(ServerLevel level, Vec3 at, FishCatch.Info info) {
		Species sp = info.kind();
		EntityType<?> type = sp == null ? null : typeOf(sp);
		Entity e = type == null ? null : type.create(level, EntitySpawnReason.BUCKET);
		if (e == null) {
			return null;
		}
		e.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		if (e instanceof WildFish fish) {
			if (!info.legend().isEmpty()) {
				fish.makeLegend(info.legend(), info.kg());
			} else {
				fish.setWeight(info.kg());
				fish.markReleased();
				fish.setBornDay(level.getOverworldClockTime() / 24000L);
			}
		} else if (e instanceof Critter critter) {
			critter.setWeight(info.kg());
			critter.setPersistenceRequired();
		} else if (e instanceof Mob mob) {
			mob.setPersistenceRequired();
			if (mob instanceof net.minecraft.world.entity.animal.fish.AbstractFish fish) {
				// let go by a player, as from a bucket: Kingdoms thins kept vanilla fish that aren't (its WorldgenFishMixin)
				fish.setFromBucket(true);
			}
		}
		return e;
	}

	/** The live entity for {@code sp}: ours, the skipjack, or vanilla's own fish. */
	static @Nullable EntityType<?> typeOf(Species sp) {
		return switch (sp) {
			case COD -> net.minecraft.world.entity.EntityTypes.COD;
			case SALMON -> net.minecraft.world.entity.EntityTypes.SALMON;
			case PUFFERFISH -> net.minecraft.world.entity.EntityTypes.PUFFERFISH;
			case TROPICAL -> net.minecraft.world.entity.EntityTypes.TROPICAL_FISH;
			case TUNA -> Skipjack.SKIPJACK;
			default -> FishSpecies.type(sp);
		};
	}

	/** A landed fish looked over: kind, weight, length, angler, day, and whether it's still alive. */
	public static MutableComponent describe(FishCatch.Info info, long now) {
		Species sp = info.kind();
		MutableComponent name = info.legend().isEmpty() ? Component.translatable(sp == null ? "species.jaymoskitchen.other" : sp.nameKey())
			: Component.literal(info.legend());
		MutableComponent out = Component.translatable("message.jaymoskitchen.fishing.catch_stats", name,
			String.format(Locale.ROOT, "%.1f", info.kg()), info.cm(), info.angler().isEmpty() ? "?" : info.angler(), info.day());
		if (info.alive(now)) {
			out.append(Component.translatable("message.jaymoskitchen.fishing.catch_alive", (info.aliveUntil() - now) / 20L));
		}
		return out.withStyle(ChatFormatting.AQUA);
	}
}
