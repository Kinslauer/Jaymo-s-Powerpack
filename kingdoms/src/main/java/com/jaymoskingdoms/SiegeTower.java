package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (siege-tower) A siege tower (our own): a timber tower {@link #HEIGHT} blocks high, skinned in planks on its front and
 * sides, with a platform on top. Built against a wall (it stays where it's built), it's solid: you can stand on its top
 * and walk off onto the wall, and arrows and stones stop in its sides. Use it with an empty hand to climb the ladder
 * inside to the top; on top, use it again to climb back down behind it. Nobody sits at it and there's nothing to load.
 */
public final class SiegeTower extends SiegeEngine {
	/** Its height to the top of its platform, and its width (blocks). */
	public static final float HEIGHT = 6.0F, WIDTH = 2.8F;
	/**
	 * (walled-city pick s1) The great tower's height: a war party's, pushed against a city wall ({@link CitySieges}), whose
	 * parapet stands up to seventeen blocks over the land outside it; where it stands lower, those on top drop down onto it.
	 * Built the same way, only taller; no plans for it are sold.
	 */
	public static final float GREAT_HEIGHT = 16.0F;

	/** Its posts, its floors and braces, its lower skin, its upper skin, its platform, its inner ladder, its iron. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.LOGS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS),
		new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.ROPE), new Part(SiegeEngines.IRON));
	public static final int PARTS_DRAWN = PARTS.size();

	public static EntityType<SiegeTower> TYPE, GREAT_TYPE;

	/** (siege-war-escalade) A war party's: set against the wall where it's to go up ({@link Escalade}). */
	boolean warPlaced;

	public SiegeTower(EntityType<? extends SiegeTower> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("siege_tower"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SiegeTower>of(SiegeTower::new, MobCategory.MISC)
			.noLootTable()
			.sized(WIDTH, HEIGHT)
			.clientTrackingRange(12)
			.updateInterval(5)
			.build(key));
		ResourceKey<EntityType<?>> great = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("great_siege_tower"));
		GREAT_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, great, EntityType.Builder.<SiegeTower>of(SiegeTower::new, MobCategory.MISC)
			.noLootTable()
			.sized(WIDTH, GREAT_HEIGHT)
			.clientTrackingRange(16)
			.updateInterval(5)
			.build(great));
	}

	/** Its height to the top of its platform (blocks): {@link #HEIGHT}, or a great tower's {@link #GREAT_HEIGHT}. */
	public float height() {
		return this.getType().getDimensions().height();
	}

	/** Takes {@code who} up the ladder inside to its top, or (from its top) down behind it. True if they went. */
	public boolean climb(LivingEntity who) {
		if (!this.finished()) {
			return false;
		}
		Vec3 to;
		if (who.getY() >= this.getY() + this.height() - 0.5) {
			Vec3 back = new Vec3(0.0, 0.0, -(WIDTH * 0.5 + 0.6)).yRot(-this.getYRot() * Mth.DEG_TO_RAD);
			to = this.position().add(back);
		} else {
			to = this.position().add(0.0, this.height(), 0.0);
			AABB room = who.getDimensions(who.getPose()).makeBoundingBox(to);
			// (lifted a hair off the platform: the tower is solid itself, and its own top would count as in the way)
			if (!this.level().noCollision(who, room.move(0.0, 0.01, 0.0))) {
				return false;
			}
		}
		who.stopRiding();
		who.teleportTo(to.x, to.y, to.z);
		who.resetFallDistance();
		this.level().playSound(null, this.getX(), this.getY() + this.height() * 0.5, this.getZ(), SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 1.0F, 0.8F);
		return true;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (hand == InteractionHand.MAIN_HAND && this.finished() && player.getMainHandItem().isEmpty() && !player.isShiftKeyDown()) {
			if (this.level() instanceof ServerLevel && !this.climb(player)) {
				player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.siege_tower.blocked").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.SUCCESS;
		}
		return super.interact(player, hand, location);
	}

	@Override
	protected boolean warBuild() {
		return this.warPlaced;
	}

	/** Solid once it's up: you stand on it, and walk into its sides as into a wall. */
	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return this.finished() && !(other instanceof SiegeEngine);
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
	protected boolean canAddPassenger(Entity passenger) {
		return false;
	}

	@Override
	public List<Part> parts() {
		return PARTS;
	}

	@Override
	public float health() {
		return 200.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.SIEGE_TOWER_PLANS;
	}

	@Override
	protected Vec3 seat() {
		return new Vec3(0.0, 0.0, -2.0);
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
		return this.position().add(0.0, this.height(), 0.0);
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
		return Component.translatable("hud.jaymoskingdoms.engine.siege_tower.climb");
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
	}

	/** Who stands on its top (for a war party's use: they go over from here). */
	public List<LivingEntity> onTop() {
		AABB top = new AABB(this.getX() - WIDTH * 0.5, this.getY() + this.height() - 0.1, this.getZ() - WIDTH * 0.5, this.getX() + WIDTH * 0.5,
			this.getY() + this.height() + 2.0, this.getZ() + WIDTH * 0.5);
		return this.level().getEntitiesOfClass(LivingEntity.class, top, LivingEntity::isAlive);
	}

	/** The block in front of its top, where its platform meets the wall. */
	public BlockPos frontOfTop() {
		Vec3 front = this.position().add(new Vec3(0.0, this.height() + 0.5, WIDTH * 0.5 + 0.5).yRot(-this.getYRot() * Mth.DEG_TO_RAD));
		return BlockPos.containing(front);
	}
}
