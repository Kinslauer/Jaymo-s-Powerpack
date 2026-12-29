package com.jaymospowers.wreaths;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Verdant Resolve, the earth wreath: it stands. Everything it does takes a quarter less charge ({@link SigilWreaths#price}), and it gains
 * a little near a friend who wears Azure Hope, as earth does from water.
 * <ul>
 * <li><b>Steadfast</b>: shakes off everything bad laid on you, and hardens you.</li>
 * <li><b>Force Blast</b>: a run of stone thrown straight ahead; whoever it meets is hurt and thrown back. Friends are passed by.</li>
 * <li><b>Aegis</b>: a dome that stands where you raised it. Foes' shots from outside break on it, and friends inside are harder to hurt.</li>
 * <li><b>Ground Slam</b>: the ground breaks up where you look, and throws up whoever stands there.</li>
 * </ul>
 */
final class ResolveWreath implements WreathKit {
	static final String STEADFAST = "wreath_resolve_steadfast", BLAST = "wreath_resolve_blast", AEGIS = "wreath_resolve_aegis", SLAM = "wreath_resolve_slam";
	static final int COLOR = SigilWreath.RESOLVE.color, STONE = 0x7D7A6E;

	// ---- tuning ----
	/** The share of a power's charge this wreath takes. */
	static final float THRIFT = 0.75F;
	static final int STEADFAST_TICKS = 160, AEGIS_TICKS = 160;
	static final double BLAST_REACH = 16.0, BLAST_WIDTH = 2.2, AEGIS_RADIUS = 6.0, SLAM_REACH = 20.0, SLAM_RADIUS = 4.0;
	static final float BLAST_DAMAGE = 7.0F, SLAM_DAMAGE = 9.0F;
	/** The extra hearts of Steadfast and of an Aegis (as the absorption effect's level). */
	static final int STEADFAST_HEARTS = 1, AEGIS_HEARTS = 0;
	private static final int BLESS_EVERY = 20;

	private record Dome(ServerPlayer by, ServerLevel level, Vec3 at, long until) {
	}

	private static final List<Dome> DOMES = new ArrayList<>();

	@Override
	public List<String> moves() {
		return List.of(STEADFAST, BLAST, AEGIS, SLAM);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case STEADFAST -> 30;
			case BLAST -> 24;
			case AEGIS -> 40;
			default -> 34;
		};
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case STEADFAST -> steadfast(cast);
			case BLAST -> blast(cast);
			case AEGIS -> aegis(cast);
			case SLAM -> slam(cast);
			default -> false;
		};
	}

	private static boolean steadfast(Cast cast) {
		ServerPlayer player = cast.player();
		List<Holder<MobEffect>> bad = new ArrayList<>();
		for (MobEffectInstance effect : player.getActiveEffects()) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				bad.add(effect.getEffect());
			}
		}
		bad.forEach(player::removeEffect);
		int ticks = Math.round(STEADFAST_TICKS * cast.strength());
		WreathWork.give(player, player, MobEffects.RESISTANCE, ticks, 1);
		WreathWork.give(player, player, MobEffects.ABSORPTION, ticks, STEADFAST_HEARTS);
		Vec3 feet = player.position();
		for (int i = 0; i < 6; i++) {
			double a = Math.PI * i / 3.0;
			Vec3 from = feet.add(Math.cos(a) * 1.3, 0.0, Math.sin(a) * 1.3);
			MagicFx.boulder(cast.level(), from, from.add(-Math.cos(a) * 0.6, 1.1, -Math.sin(a) * 0.6), 0.4F, STONE, 12);
		}
		MagicFx.ring(cast.level(), feet.add(0.0, 0.1, 0.0), 2.4F, COLOR);
		WreathWork.sound(cast.level(), feet, SoundEvents.DEEPSLATE_PLACE, 1.2F, 0.6F);
		WreathWork.sound(cast.level(), feet, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8F, 0.7F);
		return true;
	}

	private static boolean blast(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		Vec3 from = WreathWork.chest(player), end = WreathWork.look(player, BLAST_REACH), way = player.getLookAngle();
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(BLAST_WIDTH), e -> WreathWork.foe(player, e) && WreathWork.fair(player, e))) {
			Vec3 at = body.getBoundingBox().getCenter();
			double along = Math.clamp(at.subtract(from).dot(way), 0.0, from.distanceTo(end));
			if (at.distanceTo(from.add(way.scale(along))) > BLAST_WIDTH + body.getBbWidth() * 0.5 || !player.hasLineOfSight(body)) {
				continue;
			}
			if (body.hurtServer(level, WreathWork.magic(player), BLAST_DAMAGE * cast.strength())) {
				WreathWork.push(body, way.multiply(1.0, 0.0, 1.0).scale(1.3 * cast.strength()).add(0.0, 0.35, 0.0));
			}
		}
		Vec3 side = new Vec3(-way.z, 0.0, way.x).normalize();
		for (int i = -2; i <= 2; i++) {
			MagicFx.boulder(level, from.add(side.scale(i * 0.35)), end.add(side.scale(i * 0.8)), 0.45F + 0.1F * (2 - Math.abs(i)), STONE, 10 + Math.abs(i));
		}
		MagicFx.beam(level, from, end, 0.12F, COLOR, 8);
		MagicFx.ring(level, from.add(way), way, 1.6F, COLOR, 8);
		MagicFx.blast(level, end, 1.4F, COLOR);
		Shakes.around(level, from, 10.0, 0.8F);
		WreathWork.sound(level, from, SoundEvents.DEEPSLATE_BREAK, 1.3F, 0.5F);
		WreathWork.sound(level, end, SoundEvents.GENERIC_EXPLODE.value(), 0.4F, 1.5F);
		return true;
	}

	private static boolean aegis(Cast cast) {
		int ticks = Math.round(AEGIS_TICKS * cast.strength());
		Vec3 at = cast.player().position();
		DOMES.removeIf(dome -> dome.by == cast.player());
		Dome dome = new Dome(cast.player(), cast.level(), at, cast.level().getGameTime() + ticks);
		DOMES.add(dome);
		bless(dome, true);
		WreathShapes.at(cast.level(), WreathShapes.DOME, at, AEGIS_RADIUS, AEGIS_RADIUS, COLOR, ticks);
		MagicFx.ring(cast.level(), at.add(0.0, 0.1, 0.0), (float) AEGIS_RADIUS, COLOR);
		WreathWork.sound(cast.level(), at, SoundEvents.BEACON_ACTIVATE, 0.9F, 0.8F);
		WreathWork.sound(cast.level(), at, SoundEvents.DEEPSLATE_PLACE, 1.2F, 0.5F);
		return true;
	}

	private static void bless(Dome dome, boolean first) {
		for (LivingEntity body : WreathWork.friends(dome.level, dome.by, dome.at, AEGIS_RADIUS)) {
			WreathWork.give(body, dome.by, MobEffects.RESISTANCE, BLESS_EVERY * 2, 1);
			if (first) {
				WreathWork.give(body, dome.by, MobEffects.ABSORPTION, (int) (dome.until - dome.level.getGameTime()), AEGIS_HEARTS);
			}
		}
	}

	private static boolean slam(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		Vec3 at = WreathWork.spot(player, SLAM_REACH);
		for (LivingEntity body : WreathWork.foes(level, player, at, SLAM_RADIUS)) {
			if (body.hurtServer(level, WreathWork.magic(player), SLAM_DAMAGE * cast.strength())) {
				WreathWork.push(body, WreathWork.away(at, body, player.getLookAngle()).scale(0.25).add(0.0, 0.75, 0.0));
			}
		}
		breaks(level, at);
		return true;
	}

	/** The ground breaking up at {@code at}, as it's seen, felt and heard. */
	static void breaks(ServerLevel level, Vec3 at) {
		for (int i = 0; i < 9; i++) {
			double a = Math.PI * 2.0 * i / 9.0 + level.getRandom().nextDouble() * 0.4, r = SLAM_RADIUS * (0.3 + 0.6 * level.getRandom().nextDouble());
			Vec3 base = at.add(Math.cos(a) * r, -0.5, Math.sin(a) * r);
			MagicFx.boulder(level, base, base.add(Math.cos(a) * 0.8, 1.6 + level.getRandom().nextDouble() * 1.4, Math.sin(a) * 0.8), 0.6F, STONE, 14);
		}
		MagicFx.scorch(level, at.add(0.0, 0.03, 0.0), null, (float) SLAM_RADIUS, COLOR, 0x3A3A2E, 80);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) SLAM_RADIUS + 1.0F, COLOR);
		Shakes.around(level, at, 16.0, 1.6F);
		WreathWork.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.7F, 0.7F);
		WreathWork.sound(level, at, SoundEvents.DEEPSLATE_BREAK, 1.6F, 0.5F);
	}

	/** Every tick: the domes still up. */
	static void tick() {
		if (!DOMES.isEmpty()) {
			DOMES.removeIf(dome -> !hold(dome));
		}
	}

	static void clear() {
		DOMES.clear();
	}

	private static boolean hold(Dome dome) {
		long left = dome.until - dome.level.getGameTime();
		if (left <= 0 || dome.by.isRemoved() || !dome.by.isAlive() || dome.by.level() != dome.level) {
			return false;
		}
		if (left % BLESS_EVERY == 0) {
			bless(dome, false);
		}
		for (Projectile shot : dome.level.getEntitiesOfClass(Projectile.class, new AABB(dome.at, dome.at).inflate(AEGIS_RADIUS + 0.5), p -> p.isAlive() && !(p instanceof FishingHook))) {
			Entity owner = shot.getOwner();
			// (only what comes in from outside: a foe who has got in shoots freely)
			if (owner == null || !WreathWork.foe(dome.by, owner) || owner.position().distanceTo(dome.at) <= AEGIS_RADIUS || shot.position().distanceTo(dome.at) > AEGIS_RADIUS
				|| shot.getDeltaMovement().lengthSqr() < 0.01) {
				continue;
			}
			Vec3 where = shot.position();
			shot.discard();
			MagicFx.ring(dome.level, where, where.subtract(dome.at), 0.9F, COLOR, 8);
			WreathWork.sound(dome.level, where, SoundEvents.SHIELD_BLOCK.value(), 0.8F, 1.3F);
		}
		return true;
	}
}
