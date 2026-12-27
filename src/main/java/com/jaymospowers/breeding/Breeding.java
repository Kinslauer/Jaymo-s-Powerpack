package com.jaymospowers.breeding;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.breeding.BreedingRules.Rule;
import com.jaymospowers.fishing.WildFish;
import com.jaymospowers.young.Younglings;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;

public final class Breeding {
	private static final AttachmentType<Long> READY = AttachmentRegistry.create(JaymosPowers.id("breed_after"),
		builder -> builder.persistent(Codec.LONG));
	private static final Identifier TROPICAL = JaymosPowers.id("tropical_fish");
	private static final Map<Identifier, TraitHandler> TRAITS = new HashMap<>();
	private static final int MAX_LOVERS = 128;
	private record Love(Rule rule, long until) {}
	private static final Map<Mob, Love> LOVERS = new LinkedHashMap<>();

	private Breeding() {}

	/** Register during mod initialization, before the first server data reload. */
	public static void registerTrait(Identifier id, TraitHandler handler) {
		if (TRAITS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(handler)) != null) {
			throw new IllegalArgumentException("Duplicate breeding trait " + id);
		}
	}

	static boolean valid(TraitHandler.Spec spec) {
		return TRAITS.containsKey(spec.handler()) && (!TROPICAL.equals(spec.handler()) || TropicalInheritance.valid(spec));
	}

	public static void init() {
		registerTrait(TROPICAL, TropicalInheritance::inherit);
		registerTrait(JaymosPowers.id("scale_baby"), (level, a, b, child, spec) -> {
			if (child instanceof AgeableMob ageable) ageable.setBaby(true);
			else Younglings.makeYoung(child, -AgeableMob.BABY_START_AGE);
		});
		BreedingRules.init();
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
			world instanceof ServerLevel level && entity instanceof Mob mob && !player.isSpectator()
				? feed(level, player, hand, mob) : InteractionResult.PASS);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!LOVERS.isEmpty() && server.getTickCount() % 10 == 0) pair();
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LOVERS.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	static void clear() {
		LOVERS.clear();
	}

	static InteractionResult feed(ServerLevel level, Player player, InteractionHand hand, Mob mob) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || !mob.isAlive()) return InteractionResult.PASS;
		Rule rule = BreedingRules.find(mob, stack);
		if (rule == null) return InteractionResult.PASS;
		long now = level.getGameTime();
		if (mob.isBaby() || Younglings.young(mob) || mob instanceof WildFish fish && fish.isPup() || rule.inWater() && !mob.isInWater()
			|| mob.getAttachedOrElse(READY, 0L) > now || LOVERS.containsKey(mob) || LOVERS.size() >= MAX_LOVERS) {
			return InteractionResult.FAIL;
		}
		LOVERS.put(mob, new Love(rule, now + rule.loveTicks()));
		consume(player, hand);
		hearts(level, mob);
		return InteractionResult.SUCCESS;
	}

	static void consume(Player player, InteractionHand hand) {
		if (player.hasInfiniteMaterials()) return;
		ItemStack stack = player.getItemInHand(hand);
		var remainder = stack.getItem().getCraftingRemainder(stack);
		if (remainder != null) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, remainder.create()));
		} else if (stack.getItem() instanceof MobBucketItem) {
			player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.WATER_BUCKET)));
		} else stack.shrink(1);
	}

	private static void hearts(ServerLevel level, Mob mob) {
		level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getY(1), mob.getZ(), 3, 0.2, 0.1, 0.2, 0);
	}

	// Only fed mobs participate. Remove both from this pass even if they're still swimming together.
	static void pair() {
		LOVERS.entrySet().removeIf(e -> !e.getKey().isAlive() || e.getKey().level().getGameTime() >= e.getValue().until());
		var available = new ArrayList<>(LOVERS.keySet());
		while (available.size() > 1) {
			Mob a = available.removeFirst();
			Rule rule = LOVERS.get(a).rule();
			if (rule.inWater() && !a.isInWater()) continue;
			Mob mate = null;
			double nearest = 8 * 8;
			for (Mob b : available) {
				if (b.level() != a.level() || LOVERS.get(b).rule() != rule || rule.inWater() && !b.isInWater()
					|| rule.sameKind() && b.getType() != a.getType()) continue;
				double distance = a.distanceToSqr(b);
				if (distance <= nearest && a.hasLineOfSight(b)) {
					mate = b;
					nearest = distance;
				}
			}
			if (mate == null) continue;
			available.remove(mate);
			// (big ones can't get their middles within two blocks of each other)
			double meet = Math.max(2.0, (a.getBbWidth() + mate.getBbWidth()) * 0.75);
			if (nearest > meet * meet) {
				a.getNavigation().moveTo(mate, 1.0);
				mate.getNavigation().moveTo(a, 1.0);
			} else if (birth((ServerLevel)a.level(), a, mate, rule)) {
				LOVERS.remove(a);
				LOVERS.remove(mate);
			}
		}
	}

	private static boolean birth(ServerLevel level, Mob a, Mob b, Rule rule) {
		var count = rule.offspringCount();
		int total = count.min() + a.getRandom().nextInt(count.max() - count.min() + 1);
		boolean born = false;
		for (int i = 0; i < total; i++) {
			// For a mixed tag, the first parent supplies the species and a safe position in the water.
			if (!(a.getType().create(level, EntitySpawnReason.BREEDING) instanceof Mob child)) break;
			child.snapTo(a.position(), a.getYRot(), 0);
			for (var spec : rule.traits()) TRAITS.get(spec.handler()).inherit(level, a, b, child, spec);
			child.setPersistenceRequired();
			born |= level.addFreshEntity(child);
		}
		if (!born) return false;
		long ready = level.getGameTime() + rule.cooldownTicks();
		a.setAttached(READY, ready);
		b.setAttached(READY, ready);
		hearts(level, a);
		hearts(level, b);
		level.playSound(null, a.blockPosition(), rule.inWater() ? SoundEvents.BUBBLE_COLUMN_BUBBLE_POP
			: SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.NEUTRAL, 0.6F, 1.2F);
		return true;
	}
}
