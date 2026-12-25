package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * An eagle someone has raised (Andy's pick {@code ea_tame}, 2026-12-23: only as a chick, and only with raw chicken). It wears
 * a band on its leg that takes dye, follows its owner on foot or on the wing ({@link EagleKeep}), sits when told and goes for
 * whatever its owner fights. Cube Animals' golden eagle is no tamable animal of the game's, so whose it is and whether it
 * sits are kept here for it. Alex's bald eagle, once raised, goes by Alex's own falconry; only the band is ours.
 */
public final class EagleBond {
	/** The odds of one piece of raw chicken winning a chick over (Primal's), and how much older it makes any chick (a share of what's left). */
	static final int TAME_ODDS = 6;
	static final float GROWN_BY = 0.1F;
	/** What a piece of meat heals. */
	static final float HEALED = 4.0F;
	/** What {@link #owner}'s last fight is worth to it (ticks). */
	static final int FRESH = 100;

	/** The colour of its leg band; one that's tame and has none yet wears red. */
	private static final AttachmentType<DyeColor> BAND = AttachmentRegistry.create(JaymosKingdoms.id("eagle_band"),
		builder -> builder.persistent(DyeColor.CODEC).syncWith(DyeColor.STREAM_CODEC, AttachmentSyncPredicate.all()));
	private static final AttachmentType<UUID> OWNER = AttachmentRegistry.create(JaymosKingdoms.id("eagle_owner"),
		builder -> builder.persistent(UUIDUtil.CODEC).syncWith(UUIDUtil.STREAM_CODEC, AttachmentSyncPredicate.all()));
	private static final AttachmentType<Boolean> SITS = AttachmentRegistry.create(JaymosKingdoms.id("eagle_sits"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Alex's food for taming a grown bald eagle. */
	private static final TagKey<Item> ALEX_TAMING = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("alexsmobs", "bald_eagle_tameables"));

	private EagleBond() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> entity instanceof Mob mob && EagleNests.eagle(mob) && mob.isAlive()
			&& !player.isSpectator() ? use(player, level, hand, mob) : InteractionResult.PASS);
	}

	// ---- whose -----------------------------------------------------------------------------------------------------------

	/** (For Cube's eagle, which the game doesn't keep an owner for) whose it is, or null. */
	public static @Nullable UUID kept(Mob mob) {
		return mob.getAttached(OWNER);
	}

	public static boolean tame(Mob mob) {
		return mob instanceof TamableAnimal t ? t.isTame() : mob.hasAttached(OWNER);
	}

	static @Nullable LivingEntity owner(Mob mob) {
		return tame(mob) && mob instanceof OwnableEntity o ? o.getOwner() : null;
	}

	static boolean ownedBy(Mob mob, Entity by) {
		return tame(mob) && mob instanceof OwnableEntity o && o.getOwnerReference() != null && by.getUUID().equals(o.getOwnerReference().getUUID());
	}

	/** Whether {@code mob} takes the order to sit though it's no tamable animal of the game's. */
	public static boolean sits(Entity mob) {
		return mob instanceof Mob m && !(m instanceof TamableAnimal) && m.hasAttached(OWNER);
	}

	public static boolean sitting(Entity mob) {
		return mob instanceof TamableAnimal t ? t.isOrderedToSit() : Boolean.TRUE.equals(mob.getAttached(SITS));
	}

	public static void sit(Mob mob, boolean sit) {
		if (mob instanceof TamableAnimal t) {
			t.setOrderedToSit(sit);
			t.setInSittingPose(sit);
		} else if (sit) {
			mob.setAttached(SITS, true);
		} else {
			mob.removeAttached(SITS);
		}
		mob.getNavigation().stop();
		mob.setTarget(null);
	}

	/** The band to draw on {@code mob}'s leg, or null. Either side. */
	public static @Nullable DyeColor band(Entity mob) {
		return mob instanceof Mob m && EagleNests.eagle(m) && tame(m) ? m.getAttachedOrElse(BAND, DyeColor.RED) : null;
	}

	/** Whether {@code e} is one of the eagles. Either side. */
	public static boolean eagle(Entity e) {
		return e instanceof LivingEntity living && EagleNests.eagle(living);
	}

	/** Whether {@code eagle} would go for {@code on} for {@code owner}. */
	static boolean strikes(Mob eagle, LivingEntity owner, LivingEntity on) {
		return on != eagle && on != owner && EagleMind.fair(on) && !(on instanceof ArmorStand) && !(on instanceof Creeper)
			&& !(on instanceof OwnableEntity o && o.getOwner() == owner) && !(on instanceof Player p && owner instanceof Player by && !by.canHarmPlayer(p));
	}

	// ---- hands on it -----------------------------------------------------------------------------------------------------

	static boolean meat(ItemStack stack) {
		return stack.is(Items.CHICKEN) || stack.is(Items.RABBIT);
	}

	private static InteractionResult use(Player player, Level level, InteractionHand hand, Mob mob) {
		ItemStack held = player.getItemInHand(hand);
		EagleMind mind = PrimalEagles.mind(mob);
		boolean tame = tame(mob), mine = tame && ownedBy(mob, player);
		if (mob.isBaby() && (tame ? meat(held) : held.is(Items.CHICKEN))) {
			if (level instanceof ServerLevel server) {
				held.consume(1, player);
				raise(server, player, mob, tame);
			}
			return InteractionResult.SUCCESS;
		}
		if (!tame && held.is(ALEX_TAMING) && EagleBreed.of(mob.getType()) == EagleBreed.BALD) {
			// (Andy: only a chick is won over, and only with raw chicken)
			if (level instanceof ServerLevel server) {
				puff(server, mob, ParticleTypes.SMOKE);
			}
			return InteractionResult.SUCCESS;
		}
		if (!mine) {
			return InteractionResult.PASS;
		}
		DyeColor dye = held.get(DataComponents.DYE);
		if (dye != null) {
			if (band(mob) == dye) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				held.consume(1, player);
				mob.setAttached(BAND, dye);
				mob.playSound(SoundEvents.DYE_USE, 1.0F, 1.0F);
			}
			return InteractionResult.SUCCESS;
		}
		if (EagleBreed.of(mob.getType()) == EagleBreed.BALD) {
			// (the rest is Alex's: its food, its hood, its glove, its orders)
			return InteractionResult.PASS;
		}
		if (meat(held)) {
			boolean hurt = mob.getHealth() < mob.getMaxHealth();
			if (!hurt && !(mob instanceof Animal a && a.canFallInLove() && a.getAge() == 0)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				held.consume(1, player);
				mob.playSound(PrimalEagles.EAT, 0.8F, mob.getVoicePitch());
				if (hurt) {
					mob.heal(HEALED);
				} else {
					((Animal) mob).setInLove(player);
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (held.isEmpty() && hand == InteractionHand.MAIN_HAND && mind != null) {
			if (!level.isClientSide()) {
				sit(mob, !sitting(mob));
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** A chick is fed: it grows a little, and an untamed one may take to {@code player}. */
	private static void raise(ServerLevel level, Player player, Mob chick, boolean tame) {
		chick.playSound(PrimalEagles.EAT, 0.8F, 1.6F);
		chick.heal(HEALED);
		if (tame) {
			if (chick instanceof AgeableMob young) {
				young.ageUp(Math.max(1, (int) (-young.getAge() / 20 * GROWN_BY)), true);
			}
			return;
		}
		if (level.getRandom().nextInt(TAME_ODDS) != 0) {
			puff(level, chick, ParticleTypes.SMOKE);
			return;
		}
		if (chick instanceof TamableAnimal t) {
			t.tame(player);
		} else {
			chick.setAttached(OWNER, player.getUUID());
			if (player instanceof ServerPlayer p && chick instanceof Animal a) {
				CriteriaTriggers.TAME_ANIMAL.trigger(p, a);
			}
		}
		chick.removeAttached(EagleMind.NEST);
		if (chick instanceof EagleGuest.Host host) {
			host.jaymoskingdoms$raised();
		}
		chick.setPersistenceRequired();
		chick.setTarget(null);
		puff(level, chick, ParticleTypes.HEART);
	}

	private static void puff(ServerLevel level, Mob mob, ParticleOptions what) {
		level.sendParticles(what, mob.getX(), mob.getY() + mob.getBbHeight() + 0.2, mob.getZ(), 7, 0.3, 0.2, 0.3, 0.02);
	}
}
