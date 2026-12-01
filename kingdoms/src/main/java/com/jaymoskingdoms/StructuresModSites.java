package com.jaymoskingdoms;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * What Kingdoms changes inside GaraKrral's Structures buildings as they are placed, without touching the mod's own files
 * (its licence allows the jar in a modpack only unchanged): each of its pieces gets {@link Changes} added to its place
 * settings ({@code mixin.dungeon.StructuresModPieceMixin}), and its saved creatures pass {@link #keeps}
 * ({@code mixin.dungeon.StructuresModEntityMixin}). Placement itself is {@link PlacementReasons}'.
 * <ul>
 * <li><b>Tree swings</b>: the wild wolves saved beside them are left out; a swing stands by a home, and wild wolves there
 * would be at the family's sheep. The acacia swing's starter bonus chest is a plain house chest instead.</li>
 * <li><b>Silverfish keep</b>: its zombie spawners raise draugr and its skeleton spawners silver skeletons, the Stormborn
 * Tomb's dead (Andy, 2026-12-01: "another stormborn tomb with draugr and a skeleton lord"); a sleeping
 * {@link SkeletonLord} stands in the middle of its top floor.</li>
 * <li><b>Illager fort</b>: its pillager and vindicator spawners are gone; in their place stands a garrison
 * ({@link #GARRISON} each) that stays, so the fort is held, not a mob farm.</li>
 * </ul>
 */
public final class StructuresModSites {
	public static final String MOD = "structures";
	/** Illagers standing where each of the fort's spawners was. */
	static final int GARRISON = 2;
	/** Where the keep's Skeleton Lord sleeps, in its template's own frame: the middle of its top floor. */
	static final BlockPos LORD_AT = new BlockPos(12, 14, 18);
	/** The keep's spawners, re-made: what each raised before, and what it raises now. */
	static final Map<String, String> KEEP_SPAWNERS = Map.of(
		"minecraft:zombie", "jaymoskingdoms:draugr",
		"minecraft:skeleton", "jaymoskingdoms:silver_skeleton");

	/** The template being placed on this thread, while one of the mod's pieces is ({@link #placing}). */
	private static final ThreadLocal<@Nullable Identifier> PLACING = new ThreadLocal<>();

	private StructuresModSites() {
	}

	/** Called as a pool piece starts placing {@code template} (null to clear when it ends). */
	public static void placing(@Nullable Identifier template) {
		if (template == null) {
			PLACING.remove();
		} else {
			PLACING.set(template);
		}
	}

	/** The changes for {@code template}'s placing, or null if it isn't one of the Structures mod's. */
	public static @Nullable StructureProcessor changes(Identifier template) {
		return template.getNamespace().equals(MOD) ? new Changes(template.getPath()) : null;
	}

	/** Whether a creature saved in the template being placed comes into the world. */
	public static boolean keeps(Entity entity) {
		Identifier template = PLACING.get();
		return template == null || !template.getNamespace().equals(MOD) || !template.getPath().startsWith("swing")
			|| entity.getType() != EntityTypes.WOLF;
	}

	/** The block changes for one of the mod's templates, by its name ({@code dungeon}, {@code pillager_castle}...). */
	static final class Changes implements StructureProcessor {
		private static final MapCodec<Changes> CODEC = MapCodec.unit(() -> new Changes(""));
		private final String template;

		Changes(String template) {
			this.template = template;
		}

		@Override
		public MapCodec<? extends StructureProcessor> codec() {
			return CODEC;
		}

		@Override
		public List<StructureTemplate.StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pivot,
			List<StructureTemplate.StructureBlockInfo> originals, List<StructureTemplate.StructureBlockInfo> processed, StructurePlaceSettings settings) {
			List<StructureTemplate.StructureBlockInfo> out = new ArrayList<>(processed.size());
			for (StructureTemplate.StructureBlockInfo info : processed) {
				out.add(change(level, info, settings));
			}
			if (this.template.equals("dungeon")) {
				BlockPos at = StructureTemplate.calculateRelativePosition(settings, LORD_AT).offset(offset);
				if (settings.getBoundingBox() != null && settings.getBoundingBox().isInside(at) && level instanceof WorldGenLevel gen) {
					sleepingLord(gen, at);
				}
			}
			return out;
		}

		private StructureTemplate.StructureBlockInfo change(ServerLevelAccessor level, StructureTemplate.StructureBlockInfo info, StructurePlaceSettings settings) {
			CompoundTag nbt = info.nbt();
			if (nbt == null) {
				return info;
			}
			if (nbt.getStringOr("LootTable", "").equals("minecraft:chests/spawn_bonus_chest")) {
				CompoundTag copy = nbt.copy();
				copy.putString("LootTable", "minecraft:chests/village/village_plains_house");
				return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), copy);
			}
			if (!info.state().is(Blocks.SPAWNER)) {
				return info;
			}
			String raised = nbt.getCompoundOrEmpty("SpawnData").getCompoundOrEmpty("entity").getStringOr("id", "");
			if (this.template.equals("dungeon") && KEEP_SPAWNERS.containsKey(raised)) {
				CompoundTag copy = nbt.copy();
				CompoundTag entity = new CompoundTag();
				entity.putString("id", KEEP_SPAWNERS.get(raised));
				CompoundTag data = new CompoundTag();
				data.put("entity", entity);
				copy.put("SpawnData", data);
				copy.remove("SpawnPotentials");
				return new StructureTemplate.StructureBlockInfo(info.pos(), info.state(), copy);
			}
			if (this.template.equals("pillager_castle")) {
				if (settings.getBoundingBox() != null && settings.getBoundingBox().isInside(info.pos())) {
					garrison(level, info.pos(), raised);
				}
				return new StructureTemplate.StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null);
			}
			return info;
		}
	}

	/** {@link #GARRISON} of what a fort spawner raised, standing at {@code at}, kept (they hold the fort). */
	static void garrison(ServerLevelAccessor level, BlockPos at, String raised) {
		Identifier id = Identifier.tryParse(raised);
		EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		if (type == null) {
			return;
		}
		for (int i = 0; i < GARRISON; i++) {
			Entity e = type.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (!(e instanceof Mob mob)) {
				return;
			}
			mob.snapTo(at.getX() + 0.5 + (i - 0.5) * 0.6, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.STRUCTURE, null);
			mob.setPersistenceRequired();
			level.addFreshEntityWithPassengers(mob);
		}
	}

	/** The keep's Skeleton Lord, asleep at {@code at} (as {@link GolemLairs} lays one), if he fits there. */
	static void sleepingLord(WorldGenLevel level, BlockPos at) {
		SkeletonLord lord = SkeletonLord.TYPE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (lord == null) {
			return;
		}
		float yaw = level.getRandom().nextFloat() * 360.0F;
		lord.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		lord.yHeadRot = yaw;
		lord.yBodyRot = yaw;
		if (level.noCollision(lord)) {
			lord.sleep();
			level.addFreshEntityWithPassengers(lord);
		}
	}
}
