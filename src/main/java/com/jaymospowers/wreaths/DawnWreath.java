package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Starlight Dawn, the restoration wreath, for one who has borne the seven colours or one of the Solmeri ({@link WreathRanks#worthy}). While
 * it has the charge its wearer doesn't die ({@link #saves}).
 * <ul>
 * <li><b>Life</b>: mends your side near you, and burns the dead.</li>
 * <li><b>Purge</b>: mends one friend you aim at, or burns one foe.</li>
 * <li><b>Bloom</b>: crops round you grow, and animals are mended and ready to breed.</li>
 * <li><b>Radiance</b>: a stronger Life, further.</li>
 * <li><b>The First Dawn</b>: your side is made whole and kept so a while, monsters forget their fight, and the dead burn.</li>
 * </ul>
 */
final class DawnWreath implements WreathKit {
	static final String LIFE = "wreath_dawn_life", PURGE = "wreath_dawn_purge", BLOOM = "wreath_dawn_bloom", RADIANCE = "wreath_dawn_radiance", FIRST = "wreath_dawn_first";
	static final int COLOR = SigilWreath.DAWN.color, GOLD = 0xFFD98A;

	// ---- tuning ----
	static final double LIFE_RADIUS = 12.0, PURGE_REACH = 24.0, RADIANCE_RADIUS = 14.0, FIRST_RADIUS = 20.0;
	static final int BLOOM_RADIUS = 7, BLOOM_HIGH = 2;
	static final float LIFE_HEAL = 6.0F, LIFE_BURN = 10.0F, PURGE_HEAL = 10.0F, PURGE_BURN = 12.0F, RADIANCE_HEAL = 8.0F, RADIANCE_BURN = 12.0F, FIRST_BURN = 10.0F;
	static final int FIRST_TICKS = 200, CALM_TICKS = 160;
	/** What a death turned away takes, and the share of their health it leaves its wearer. */
	static final int SAVE_COST = 125;
	static final float SAVE_HEALTH = 0.4F;

	@Override
	public List<String> moves() {
		return List.of(LIFE, PURGE, BLOOM, RADIANCE, FIRST);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case LIFE -> 34;
			case PURGE -> 28;
			case BLOOM -> 24;
			case RADIANCE -> 48;
			default -> 200;
		};
	}

	@Override
	public String idle(String move) {
		return LIFE.equals(move) || RADIANCE.equals(move) ? "message.jaymospowers.sigil_wreath.no_need"
			: BLOOM.equals(move) ? "message.jaymospowers.sigil_wreath.nothing_grows" : WreathKit.super.idle(move);
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case LIFE -> light(cast, LIFE_RADIUS, LIFE_HEAL, LIFE_BURN, false);
			case PURGE -> purge(cast);
			case BLOOM -> bloom(cast);
			case RADIANCE -> light(cast, RADIANCE_RADIUS, RADIANCE_HEAL, RADIANCE_BURN, true);
			case FIRST -> first(cast);
			default -> false;
		};
	}

	/**
	 * Whether {@code player}'s wreath turns this death away: it takes the charge and leaves them on their feet. Not the void or a kill
	 * command, nor one already down (being finished is another matter).
	 */
	static boolean saves(ServerPlayer player, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || Downed.isDowned(player)) {
			return false;
		}
		ItemStack wreath = SigilWreaths.worn(player, SigilWreath.DAWN);
		if (wreath.isEmpty() || SigilWreaths.charge(wreath) < SAVE_COST) {
			return false;
		}
		SigilWreaths.addCharge(wreath, -SAVE_COST);
		player.setHealth(player.getMaxHealth() * SAVE_HEALTH);
		player.clearFire();
		WreathWork.give(player, player, MobEffects.RESISTANCE, 40, 2);
		ServerLevel level = player.level();
		MagicFx.blast(level, WreathWork.chest(player), 2.6F, COLOR, 16);
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 4.0F, GOLD);
		WreathWork.sound(level, player.position(), SoundEvents.TOTEM_USE, 0.7F, 1.3F);
		return true;
	}

	/** Burns {@code body} with light: the sort that lights nothing. */
	private static boolean sear(Cast cast, LivingEntity body, float damage) {
		if (!body.hurtServer(cast.level(), cast.player().damageSources().source(DamageTypes.INDIRECT_MAGIC, cast.player()), damage)) {
			return false;
		}
		Vec3 at = body.getBoundingBox().getCenter();
		MagicFx.beam(cast.level(), at.add(0.0, 6.0, 0.0), at, 0.14F, GOLD, 9);
		cast.level().sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 6, 0.25, 0.4, 0.25, 0.02);
		return true;
	}

	private static boolean light(Cast cast, double radius, float heal, float burn, boolean great) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		boolean any = false;
		for (LivingEntity body : WreathWork.friends(level, player, player.position(), radius)) {
			if (WreathWork.heal(body, heal * cast.strength())) {
				any = true;
				WreathWork.motes(level, body, COLOR, 10);
			}
		}
		for (LivingEntity body : WreathWork.foes(level, player, player.position(), radius)) {
			if (WreathWork.undead(body)) {
				any |= sear(cast, body, burn * cast.strength());
			}
		}
		if (any) {
			Vec3 at = player.position();
			MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) radius, COLOR);
			if (great) {
				MagicFx.orb(level, at.add(0.0, 3.2, 0.0), 0.8F, COLOR, 24);
				for (int i = 0; i < 8; i++) {
					double a = Math.PI * i / 4.0;
					MagicFx.beam(level, at.add(0.0, 3.2, 0.0), at.add(Math.cos(a) * radius * 0.7, 0.1, Math.sin(a) * radius * 0.7), 0.07F, GOLD, 16);
				}
			}
			WreathWork.sound(level, at, SoundEvents.BEACON_POWER_SELECT, 0.8F, great ? 1.2F : 1.6F);
			WreathWork.sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.3F);
		}
		return any;
	}

	private static boolean purge(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.aimed(player, PURGE_REACH, e -> WreathWork.friend(player, e) ? e.getHealth() < e.getMaxHealth() : WreathWork.fair(player, e));
		if (mark == null) {
			return false;
		}
		Vec3 from = WreathWork.chest(player), to = mark.getBoundingBox().getCenter();
		if (WreathWork.friend(player, mark)) {
			WreathWork.heal(mark, PURGE_HEAL * cast.strength());
			WreathWork.motes(cast.level(), mark, COLOR, 14);
		} else {
			sear(cast, mark, PURGE_BURN * cast.strength());
			MagicFx.blast(cast.level(), to, 1.3F, GOLD);
		}
		MagicFx.beam(cast.level(), from, to, 0.13F, COLOR, 9);
		WreathWork.sound(cast.level(), to, SoundEvents.BEACON_POWER_SELECT, 0.7F, 1.8F);
		return true;
	}

	private static boolean bloom(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		BlockPos middle = player.blockPosition();
		boolean any = false;
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-BLOOM_RADIUS, -BLOOM_HIGH, -BLOOM_RADIUS), middle.offset(BLOOM_RADIUS, BLOOM_HIGH, BLOOM_RADIUS))) {
			BlockState state = level.getBlockState(pos);
			if (state.is(BlockTags.CROPS) && state.getBlock() instanceof BonemealableBlock crop && crop.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)) {
				BlockPos at = pos.immutable();
				crop.performBonemeal(level, level.getRandom(), at, state, BonemealSource.INTERACTION);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.0);
				any = true;
			}
		}
		for (Animal animal : level.getEntitiesOfClass(Animal.class, new AABB(middle).inflate(BLOOM_RADIUS, BLOOM_HIGH + 1.0, BLOOM_RADIUS), a -> a.isAlive() && !(a instanceof Enemy))) {
			boolean good = WreathWork.heal(animal, animal.getMaxHealth());
			if (animal.getAge() == 0 && animal.canFallInLove()) {
				animal.setInLove(player);
				good = true;
			}
			if (good) {
				WreathWork.motes(level, animal, COLOR, 4);
				any = true;
			}
		}
		if (any) {
			MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), BLOOM_RADIUS, 0xBFE8A0);
			WreathWork.sound(level, player.position(), SoundEvents.BONE_MEAL_USE, 1.0F, 0.9F);
			WreathWork.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.5F);
		}
		return any;
	}

	private static boolean first(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		Vec3 at = player.position();
		int ticks = Math.round(FIRST_TICKS * cast.strength());
		for (LivingEntity body : WreathWork.friends(level, player, at, FIRST_RADIUS)) {
			body.heal(body.getMaxHealth());
			WreathWork.give(body, player, MobEffects.RESISTANCE, ticks, 1);
			WreathWork.give(body, player, MobEffects.ABSORPTION, ticks, 1);
			WreathWork.motes(level, body, COLOR, 16);
		}
		for (LivingEntity body : WreathWork.foes(level, player, at, FIRST_RADIUS)) {
			if (WreathWork.undead(body)) {
				sear(cast, body, FIRST_BURN * cast.strength());
			}
			if (body instanceof Mob && body.isAlive() && !WreathWork.boss(body)) {
				WreathHolds.hold(level, body, WreathHolds.Kind.CALM, at, Math.round(CALM_TICKS * cast.strength()), 0.0F);
			}
		}
		// the sun coming up over them: a line of light along the ground, then the whole of it
		MagicFx.beam(level, at, at.add(0.0, 30.0, 0.0), 0.8F, COLOR, 30);
		MagicFx.orb(level, at.add(0.0, 5.0, 0.0), 2.2F, COLOR, 40);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), null, (float) FIRST_RADIUS, COLOR, 30);
		MagicFx.ring(level, at.add(0.0, 0.3, 0.0), null, (float) FIRST_RADIUS * 0.6F, GOLD, 22);
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), 6.0F, GOLD, 60);
		WreathWork.sound(level, at, SoundEvents.BEACON_ACTIVATE, 1.6F, 1.2F);
		WreathWork.sound(level, at, SoundEvents.TOTEM_USE, 0.6F, 1.5F);
		return true;
	}
}
