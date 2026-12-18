package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * (siege-mantlet) A mantlet (our own): a chest-high wall of planks on two small wheels, propped from behind, with a
 * slit to look through. It's a shield to walk behind: arrows, bolts and stones that reach it stop in it (they wear it,
 * and enough of them break it up). Crouched behind it you're hidden; stand up and you can shoot over it, so archers
 * can come up close behind it. Crouch and walk into it to push it; it can be
 * hitched to a horse or mule. Nobody sits at it and there's nothing to load or loose.
 */
public final class Mantlet extends SiegeEngine {
	/** The frame and wheels, the face, the second skin of planks. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.PLANKS));
	public static final int PARTS_DRAWN = PARTS.size();

	public static EntityType<Mantlet> TYPE;

	public Mantlet(EntityType<? extends Mantlet> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("mantlet"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Mantlet>of(Mantlet::new, MobCategory.MISC)
			.noLootTable()
			.sized(1.8F, 1.45F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	@Override
	public boolean aimed() {
		return false;
	}

	@Override
	protected boolean crewable() {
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
		return 60.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.MANTLET_PLANS;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return false;
	}

	@Override
	protected Vec3 seat() {
		return new Vec3(0.0, 0.0, -1.2);
	}

	@Override
	protected float traverse() {
		return 0.0F;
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
		return this.position().add(new Vec3(0.0, 1.0, 1.0).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return 0.0;
	}

	@Override
	public int steps() {
		return 0;
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		return false;
	}

	@Override
	protected Component loadingHint() {
		return Component.translatable("hud.jaymoskingdoms.engine.mantlet.push");
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
	}
}
