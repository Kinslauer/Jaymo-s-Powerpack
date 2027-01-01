package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.phys.Vec3;

/** The old druid keeps one home even when a fight or a wounded beast leads them away. */
public final class GroveKeeper {
	private static final AttachmentType<BlockPos> HOME = AttachmentRegistry.create(JaymosKingdoms.id("grove_home"),
		b -> b.persistent(BlockPos.CODEC));
	private static final AttachmentType<Long> ELDER_DAY = AttachmentRegistry.create(JaymosKingdoms.id("grove_elder_day"),
		b -> b.persistent(Codec.LONG));
	private static final AttachmentType<GroveKeeper> ROUTINE = AttachmentRegistry.create(JaymosKingdoms.id("grove_rounds"), b -> {});
	/** A client-only model cached on its owner, never spawned into the world or saved. */
	public static final AttachmentType<Mob> MODEL = AttachmentRegistry.create(JaymosKingdoms.id("grove_model"), b -> {});
	private static final Identifier HEALTH = JaymosKingdoms.id("grove_shape_health");
	private static final int RANGE = 12;
	private long nextWalk, nextReturn, nextCare, nextHit, nextIvy, nextBark, shedAt, nextFox;
	private LivingEntity target;

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && Groves.is(v) && !Downed.isDowned(v)) {
				// Keepers saved before they had rounds were spawned with NoAI.
				v.setNoAi(false);
			}
		});
	}

	static void home(Villager v, BlockPos pos) {
		v.setAttached(HOME, pos);
	}

	public static boolean step(ServerLevel level, Villager v) {
		if (!Groves.is(v)) {
			return false;
		}
		if ((v.tickCount + v.getId()) % 5 == 0) {
			v.getAttachedOrCreate(ROUTINE, GroveKeeper::new).think(level, v, v.getAttachedOrCreate(HOME, v::blockPosition));
		}
		return true;
	}

	private void think(ServerLevel level, Villager v, BlockPos home) {
		long now = level.getGameTime();
		if (nextBark != 0 && now >= nextBark) {
			WildShapes.unbark(v);
			nextBark = 0;
		}
		if (Downed.isDowned(v) || v.isPassenger() || v.isSleeping() || v.isTrading() || McaCompat.busy(v)) {
			v.getNavigation().stop();
			target = null;
			shedAt = 0;
			shape(level, v, "");
			for (var player : level.players()) {
				if (McaCompat.interactingWith(v, player)) {
					v.getLookControl().setLookAt(player, 45, 40);
					break;
				}
			}
			return;
		}
		if (WoodWalk.crossing(level, v, home)) {
			return;
		}
		if (level.getNearestPlayer(v, 48) == null) {
			target = null;
			shedAt = 0;
			shape(level, v, "");
			v.getNavigation().stop();
			return;
		}
		boolean close = home.closerThan(v.blockPosition(), RANGE + 3);
		LivingEntity attacker = v.getLastHurtByMob();
		if (close && attacker != null && v.tickCount - v.getLastHurtByMobTimestamp() < 100 && valid(v, attacker, home)) {
			target = attacker;
		}
		if (target != null && (!close || !valid(v, target, home) || !v.hasLineOfSight(target))) {
			target = null;
		}
		if (close && target == null && (v.tickCount + v.getId()) % 20 == 0) {
			for (Mob m : level.getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(RANGE), m -> m instanceof Enemy)) {
				if (valid(v, m, home) && (target == null || v.distanceToSqr(m) < v.distanceToSqr(target)) && v.hasLineOfSight(m)) {
					target = m;
				}
			}
		}
		if (target != null) {
			fight(level, v, target, now);
			return;
		}
		if (now >= shedAt) {
			shape(level, v, "");
		}
		if (!home.closerThan(v.blockPosition(), 9)) {
			if (now >= nextReturn) {
				v.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.8);
				nextReturn = now + 40;
			}
			return;
		}
		if (now < shedAt && !WildShapes.FOX.equals(v.getAttached(Druids.FORM))) {
			v.getNavigation().stop();
			return;
		}
		if (now >= nextCare) {
			nextCare = now + 60;
			String wild = DruidAnimals.field(level, v, null);
			if (!wild.isEmpty()) {
				shape(level, v, wild);
				shedAt = now + 50;
				return;
			}
			if (tend(level, v, home)) {
				nextWalk = now + 60;
				return;
			}
		}
		if (now >= nextWalk && v.getNavigation().isDone()) {
			nextWalk = now + 40 + v.getRandom().nextInt(40);
			if (nextFox == 0) {
				nextFox = now + 80;
			} else if (now >= nextFox && now >= shedAt) {
				shape(level, v, WildShapes.FOX);
				shedAt = now + 160;
				nextFox = now + 600;
			}
			if (WildShapes.FOX.equals(v.getAttached(Druids.FORM)) && WoodWalk.round(level, v, home)) {
				return;
			}
			Vec3 to = LandRandomPos.getPos(v, 6, 2);
			if (to != null && home.closerThan(BlockPos.containing(to), 10)) {
				v.getNavigation().moveTo(to.x, to.y, to.z, 0.65);
			}
		}
	}

	private boolean tend(ServerLevel level, Villager v, BlockPos home) {
		for (Animal a : level.getEntitiesOfClass(Animal.class, v.getBoundingBox().inflate(8),
			a -> a.isAlive() && a.getHealth() < a.getMaxHealth() && !Downed.isDowned(a))) {
			if (!home.closerThan(a.blockPosition(), 9) || !v.hasLineOfSight(a)) {
				continue;
			}
			v.getLookControl().setLookAt(a);
			if (v.distanceToSqr(a) > 9) {
				return v.getNavigation().moveTo(a, 0.7);
			}
			v.getNavigation().stop();
			a.heal(GreenArts.GIVE);
			level.sendParticles(ParticleTypes.HEART, a.getX(), a.getY(1), a.getZ(), 3, 0.25, 0.15, 0.25, 0);
			return true;
		}
		BlockPos here = v.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(here.offset(-2, -1, -2), here.offset(2, 1, 2))) {
			if (!Loaded.made(level, pos)) {
				continue;
			}
			var state = level.getBlockState(pos);
			if (state.is(BlockTags.SAPLINGS) && state.getBlock() instanceof BonemealableBlock plant
				&& plant.isValidBonemealTarget(level, pos, state, BonemealSource.MOB)) {
				v.getNavigation().stop();
				v.getLookControl().setLookAt(Vec3.atCenterOf(pos));
				plant.performBonemeal(level, level.getRandom(), pos.immutable(), state, BonemealSource.MOB);
				level.levelEvent(1505, pos, 0);
				return true;
			}
		}
		return false;
	}

	public static boolean foe(LivingEntity v, LivingEntity e) {
		return e != v && e.isAlive() && !e.isRemoved() && !e.isInvulnerable() && !e.isSpectator() && !Downed.isDowned(e) && !v.isAlliedTo(e)
			&& !Groves.is(e) && !(e instanceof Player p && p.isCreative())
			&& (e instanceof Enemy && !(e instanceof Villager) || v.getLastHurtByMob() == e);
	}

	private boolean valid(Villager v, LivingEntity e, BlockPos home) {
		return e.level() == v.level() && home.closerThan(e.blockPosition(), RANGE) && foe(v, e);
	}

	private void fight(ServerLevel level, Villager v, LivingEntity enemy, long now) {
		v.getLookControl().setLookAt(enemy, 45, 40);
		String form = v.getAttachedOrElse(Druids.FORM, "");
		if (form.isEmpty() || form.equals(WildShapes.FOX)) {
			long day = Deeds.today(level.getServer());
			boolean elder = v.getAttachedOrElse(ELDER_DAY, -1L) != day;
			if (elder) {
				v.setAttached(ELDER_DAY, day);
			}
			nextWalk = now;
			form = elder ? WildShapes.TREANT : DruidAnimals.battleForm(level, v, "");
			shape(level, v, form);
		}
		shedAt = now + 60;
		nextFox = now + 400;
		if (nextBark == 0) {
			WildShapes.bark(level, v);
			nextBark = now + WildShapes.BARK_TICKS;
		}
		if (now >= nextIvy && v.distanceTo(enemy) <= GreenArts.IVY_REACH) {
			GreenArts.ivy(level, v, enemy);
			nextIvy = now + GreenArts.IVY_COOLDOWN;
		}
		if (enemy.is(EntityTypeTags.UNDEAD) && !Fields.has(v.getUUID(), Fields.Kind.MOONBEAM)) {
			Moonbeam.shine(level, v, enemy.position(), Moonbeam.TICKS);
		}
		if ((v.tickCount + v.getId()) % 20 == 0) {
			Druids.buffs(v, form);
			DruidAnimals.strike(level, v, enemy, form);
			if (form.equals(Druids.BEAR)) {
				ShapeMoves.guard(level, v);
			}
		}
		if (v.distanceToSqr(enemy) > 6.25) {
			if (now >= nextWalk) {
				v.getNavigation().moveTo(enemy, 1.15);
				nextWalk = now + 10;
			}
		} else {
			v.getNavigation().stop();
			if (now >= nextHit) {
				nextHit = now + 20;
				v.swingForAttack(InteractionHand.MAIN_HAND);
				double hit = AdventurerClasses.DAMAGE + ClassTrees.MAX_LEVEL * AdventurerClasses.DAMAGE_A_LEVEL;
				enemy.hurtServer(level, level.damageSources().mobAttack(v), (float)hit * (1 + WildShapes.MOON_HIT));
			}
		}
	}

	private void shape(ServerLevel level, Villager v, String form) {
		if (form.equals(v.getAttachedOrElse(Druids.FORM, ""))) {
			return;
		}
		v.setAttached(Druids.FORM, form);
		var health = v.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.removeModifier(HEALTH);
			v.setHealth(Math.min(v.getHealth(), v.getMaxHealth()));
			if (form.equals(WildShapes.TREANT) || form.equals(Druids.BEAR)) {
				double extra = form.equals(Druids.BEAR) ? Druids.BEAR_HEALTH : WildShapes.TREANT_HEALTH;
				health.addTransientModifier(new AttributeModifier(HEALTH, extra, AttributeModifier.Operation.ADD_VALUE));
				v.heal((float)extra + WildShapes.MOON_HEAL);
			}
		}
		ShapeFx.vines(v, !form.isEmpty());
		level.playSound(null, v.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.NEUTRAL, 0.8F, form.isEmpty() ? 0.9F : 1.3F);
	}
}
