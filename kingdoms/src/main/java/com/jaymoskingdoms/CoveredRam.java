package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Bombardment;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (siege-covered-ram) A covered ram (our own): an iron-headed log slung on ropes under a planked roof on four wheels.
 * It strikes what's right before it: draw the ram back with an empty hand, then sit inside and attack to swing it.
 * Wooden doors, gates, trapdoors and fences go at the first blow; a wall cracks and gives way after a few, timber before stone
 * ({@code sailing.WallWear}), two blocks high, straight ahead. Anyone standing there takes the blow too. Its roof is
 * for show: it turns to your view and rolls; it isn't laid.
 * Crewed, it swings only at the walls of land another realm holds.
 */
public final class CoveredRam extends SiegeEngine {
	public static final int STEPS = 1;
	/** How far ahead of its middle the ram's head strikes (blocks), and how hard it hits anyone there. */
	public static final double REACH = 2.0;
	static final float BLOW = 9.0F;
	/** The ram's swing on the client: back, then forward this long. */
	public static final int SWING_TICKS = 6;

	/** The frame, the ram log, the roof, the iron head, the slings. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.LOGS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS),
		new Part(SiegeEngines.IRON), new Part(SiegeEngines.ROPE));
	public static final int PARTS_DRAWN = PARTS.size();

	/** Each blow's number for the walls it cracks ({@code WallWear}): negative, so never a shot's entity id. */
	private static int blows;

	public static EntityType<CoveredRam> TYPE;

	public CoveredRam(EntityType<? extends CoveredRam> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("covered_ram"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<CoveredRam>of(CoveredRam::new, MobCategory.MISC)
			.noLootTable()
			.sized(2.0F, 2.2F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	@Override
	public boolean aimed() {
		return false;
	}

	@Override
	public List<Part> parts() {
		return PARTS;
	}

	@Override
	public boolean mobile() {
		return true;
	}

	@Override
	public float health() {
		return 120.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.COVERED_RAM_PLANS;
	}

	@Override
	protected Vec3 seat() {
		// under the roof, beside the ram
		return new Vec3(0.0, 0.1, -0.6);
	}

	@Override
	protected float traverse() {
		return 2.0F;
	}

	@Override
	public float minLay() {
		return 0.0F;
	}

	@Override
	public float maxLay() {
		return 0.0F;
	}

	@Override
	public double shotSpeed() {
		return 1.0;
	}

	@Override
	public double shotGravity() {
		return 0.05;
	}

	@Override
	public Vec3 muzzle(float yaw, float lay) {
		return this.position().add(new Vec3(0.0, 1.0, REACH).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return 0.5;
	}

	@Override
	public int steps() {
		return STEPS;
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		if (this.step() > 0 || !held.isEmpty()) {
			return false;
		}
		this.setStep(STEPS);
		level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.NEUTRAL, 1.0F, 0.4F);
		return true;
	}

	@Override
	protected Component loadingHint() {
		return Component.translatable(this.step() < STEPS ? "hud.jaymoskingdoms.engine.covered_ram.draw" : "hud.jaymoskingdoms.engine.ready");
	}

	/** The blocks the ram's head strikes: the two straight ahead of it, at its foot and above. */
	private BlockPos[] struck() {
		Vec3 head = this.position().add(Vec3.directionFromRotation(0.0F, this.getYRot()).scale(REACH));
		BlockPos low = BlockPos.containing(head.x, this.getY() + 0.5, head.z);
		return new BlockPos[] {low, low.above()};
	}

	/** (siege-war-ram) A war party's rammers loose it once it's up to the gate: at what it can break on another realm's land. */
	@Override
	protected boolean warLoose(ServerLevel level, net.minecraft.world.entity.PathfinderMob by) {
		if (this.haul == null || this.haul.to != null) {
			return false;
		}
		int own = by instanceof Worker w ? w.factionId() : -1;
		for (BlockPos pos : this.struck()) {
			Faction there = Factions.at(level.getServer(), level, pos);
			// (walled-city picks) a city's wall and gate are its own, though they stand past the land it claims
			if (Bombardment.batterable(level, pos) && (there != null && there.id() != own || there == null && CitySieges.othersWall(level, pos, by))) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected boolean crewLoose(ServerLevel level, Player by) {
		Faction own = Factions.of(level.getServer(), by.getUUID());
		for (BlockPos pos : this.struck()) {
			Faction there = Factions.at(level.getServer(), level, pos);
			if (Bombardment.batterable(level, pos) && (there != null && (own == null || there.id() != own.id())
				|| there == null && CitySieges.othersWall(level, pos, by))) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
		Vec3 dir = Vec3.directionFromRotation(0.0F, this.getYRot());
		int blow = -(++blows & 0x7FFFFFF) - 1;
		boolean hit = false;
		boolean leaf = false;
		for (BlockPos pos : this.struck()) {
			hit |= Bombardment.batterable(level, pos);
			// (walled-city pick s1) a besieged city's portcullis or gate doors come down whole, after enough blows (one a swing)
			if (CitySieges.rammed(level, pos, by, !leaf)) {
				leaf = true;
				continue;
			}
			Bombardment.batter(level, pos, dir, by, blow);
		}
		// whoever stands before it takes the blow, but not those it answers to
		Vec3 head = this.position().add(dir.scale(REACH));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(head, head).inflate(0.8, 0.0, 0.8).expandTowards(0.0, 2.0, 0.0),
			e -> e.isAlive() && e != by && !e.isPassengerOfSameVehicle(this) && e.getVehicle() != this
				&& !(by instanceof Player p && Company.ownedBy(e, p)))) {
			hit = true;
			var blowSource = this.damageSources().mobAttack(by);
			e.hurtServer(level, blowSource, BLOW);
			e.knockback(1.2, -dir.x, -dir.z, blowSource, 0.0F);
		}
		level.playSound(null, head.x, head.y + 1.0, head.z, hit ? SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR : SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL,
			hit ? 2.0F : 0.8F, 0.5F);
	}
}
