package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Night Lich and what goes with it (Bosses of Mass Destruction; LGPL-3.0, miyo6032): its frost missiles and comets,
 * the soul star that finds and wakes it, the altars of its tower, and Ancient Anima, which it drops.
 */
public final class Lich {
	/** Every this many undead a player slays, the last drops a soul star (the old mod's default). */
	static final int KILLS_PER_STAR = 50;
	/** The undead that count toward a soul star. */
	static Set<EntityType<?>> counted;

	public static EntityType<NightLich> NIGHT_LICH;
	public static EntityType<LichMissile> MISSILE;
	public static EntityType<Comet> COMET;
	public static EntityType<SoulStarEye> SOUL_STAR_EYE;
	public static Item SOUL_STAR, ANCIENT_ANIMA;
	public static LichAltarBlock ALTAR;
	/** The towers a thrown soul star flies to. */
	public static final TagKey<Structure> SOUL_STAR_TARGET = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("soul_star_target"));

	private Lich() {
	}

	static void register() {
		NIGHT_LICH = Beasts.type("night_lich", EntityType.Builder.of(NightLich::new, MobCategory.MONSTER).sized(1.8F, 3.0F).clientTrackingRange(10)
			.updateInterval(1), NightLich.createAttributes());
		MISSILE = Bomd.type("lich_missile", EntityType.Builder.<LichMissile>of(LichMissile::new, MobCategory.MISC).sized(0.25F, 0.25F)
			.clientTrackingRange(6).updateInterval(1));
		COMET = Bomd.type("comet", EntityType.Builder.<Comet>of(Comet::new, MobCategory.MISC).sized(0.25F, 0.25F).clientTrackingRange(6)
			.updateInterval(1));
		SOUL_STAR_EYE = Bomd.type("soul_star", EntityType.Builder.<SoulStarEye>of(SoulStarEye::new, MobCategory.MISC).sized(0.25F, 0.25F)
			.clientTrackingRange(4).updateInterval(4));

		SOUL_STAR = Bomd.item("soul_star", SoulStarItem::new, new Item.Properties());
		ANCIENT_ANIMA = Bomd.item("ancient_anima", Item::new, new Item.Properties().rarity(Rarity.RARE));
		ALTAR = Bomd.block("chiseled_stone_altar", LichAltarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
			.strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.STONE).pushReaction(PushReaction.IMMOVEABLE)
			.lightLevel(state -> state.getValue(LichAltarBlock.LIT) ? 11 : 0));
		Item altar = Bomd.blockItem(ALTAR);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(SOUL_STAR);
			output.accept(ANCIENT_ANIMA);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(altar));

		counted = Set.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.DROWNED, EntityTypes.GIANT, EntityTypes.HUSK, EntityTypes.PHANTOM,
			EntityTypes.SKELETON_HORSE, EntityTypes.STRAY, EntityTypes.WITHER, EntityTypes.WITHER_SKELETON, EntityTypes.ZOGLIN,
			EntityTypes.ZOMBIE_HORSE, EntityTypes.ZOMBIE_VILLAGER, EntityTypes.ZOMBIFIED_PIGLIN);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && counted.contains(entity.getType()) && entity.level() instanceof ServerLevel level) {
				int kills = 0;
				for (EntityType<?> type : counted) {
					kills += player.getStats().getValue(Stats.ENTITY_KILLED.get(type));
				}
				if (kills > 0 && kills % KILLS_PER_STAR == 0) {
					level.sendParticles(Fx.mote(NightLich.BLUE, 1.0F), entity.getX(), entity.getY() + 1.0, entity.getZ(), 15, 0.5, 0.5, 0.5, 0.02);
					entity.spawnAtLocation(level, new ItemStack(SOUL_STAR));
				}
			}
		});
	}

	/**
	 * Brings the Night Lich 15 to 30 blocks from {@code pos} (or five blocks off it if there's no room), turned on
	 * {@code caller} if one is given and it can fight them: it comes at night, 30 blocks is farther than it sees one standing
	 * still in the dark, and it would only wander.
	 */
	public static NightLich summon(ServerLevel level, BlockPos pos, @Nullable Player caller) {
		NightLich lich = NIGHT_LICH.create(level, EntitySpawnReason.EVENT);
		if (lich == null) {
			return null;
		}
		Vec3 center = Vec3.atBottomCenterOf(pos);
		Vec3 at = center.add(5.0, 0.0, 0.0);
		for (int i = 0; i < 200; i++) {
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			double r = 15.0 + level.getRandom().nextDouble() * 15.0;
			Vec3 p = center.add(Math.cos(angle) * r, 0.0, Math.sin(angle) * r);
			AABB box = NIGHT_LICH.getDimensions().makeBoundingBox(p);
			BlockPos b = BlockPos.containing(p);
			if (Loaded.made(level, b) && level.noCollision(box) && !level.containsAnyLiquid(box)) {
				at = p;
				break;
			}
		}
		lich.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		if (caller != null && caller.level() == level && !caller.isRemoved() && caller.canBeSeenAsEnemy()) {
			lich.setTarget(caller);
		}
		level.addFreshEntity(lich);
		return lich;
	}
}
