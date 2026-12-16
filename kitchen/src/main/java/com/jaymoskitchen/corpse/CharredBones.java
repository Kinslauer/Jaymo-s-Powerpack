package com.jaymoskitchen.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.butchery.Skeletons;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Fire and full vaporization leave a blackened skeleton. Butchering exposes the unburned frame instead.
 * Both use the corpse lifetime and interaction range. Animals retain their look for their species and size.
 * Charred bones never get up, never catch fire again and have nothing to search. Each right click picks a piece out of them
 * ({@link #pick}): charcoal ({@link #CHARCOAL}), a bone ({@link #BONE}) or a pinch of ash (the rest), until
 * {@link #PIECES} (a big body's more) are taken and the last of them crumbles away. Jaymo's Powers' vaporizing leaves
 * the same bones when it burns a body through ({@link #VAPORIZED_TAG}).
 */
public final class CharredBones {
	/** On the skeleton left by a burned-out body. */
	public static final String TAG = "jaymoskitchen.charred_bones";
	/** Jaymo's Powers puts this on a body vaporized through (every part singed): it leaves charred bones and no corpse. */
	public static final String VAPORIZED_TAG = "jaymospowers_singed_all";
	/** How many picks the bones give before they crumble, for a body a man's height; and for the biggest. */
	static final int PIECES = 4, MOST_PIECES = 8;
	/** A pick's chance of charcoal, and of a bone (the rest is ash). */
	static final float CHARCOAL = 0.4F, BONE = 0.35F;
	/** Picks taken so far are counted on the body's tags: this, then the count. */
	static final String TAKEN = "jaymoskitchen.charred_taken_";
	/** Who leaves bones: people and anything built like them (Kitchen's body plans, {@code body/humanoid}). */
	static final TagKey<EntityType<?>> PEOPLE = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("body/humanoid"));
	/** The skeleton's own height (blocks), which its scale is set against. */
	static final float SKELETON_HEIGHT = 1.99F;

	private CharredBones() {
	}

	/** Whether {@code corpse} is a burned body's charred bones. */
	public static boolean is(CorpseEntity corpse) {
		return corpse.entityTags().contains(TAG);
	}

	public static final String VAPOR = "jaymospowers_vaporized";

	public static boolean killedByHeat(LivingEntity mob) {
		var source = mob.getLastDamageSource();
		return mob.entityTags().contains(VAPOR) || mob.entityTags().contains(VAPORIZED_TAG)
			|| source != null && (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) || mob.isOnFire() && source.getEntity() != null)
				&& !Corpses.isMachine(mob.getType()) && !mob.isInLava();
	}

	public static void fromDeath(ServerLevel level, LivingEntity mob) {
		if (!Corpses.isMachine(mob.getType())) {
			lay(level, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, mob.getDimensions(Pose.STANDING).height(),
				mob.getType(), Corpses.look(mob), true, 0);
		}
	}

	static void leave(ServerLevel level, CorpseEntity burned) {
		if (!is(burned) && !burned.isInLava()) {
			remains(level, burned, true);
		}
	}

	static void butchered(ServerLevel level, CorpseEntity body) {
		if (!body.isRemoved()) {
			remains(level, body, false);
			body.discard();
		}
	}

	private static void remains(ServerLevel level, CorpseEntity body, boolean charred) {
		EntityType<?> type = body.isPlayerCorpse() ? EntityTypes.PLAYER : body.sourceType();
		if (type != null && !Corpses.isMachine(type)) {
			lay(level, body.getX(), body.getY(), body.getZ(), body.getYRot(),
				type.getDimensions().height() * lookScale(body.look()), type, body.look(), charred, body.missing());
		}
	}

	private static void lay(ServerLevel level, double x, double y, double z, float yaw, float height,
			EntityType<?> type, String look, boolean charred, int missing) {
		var dimensions = type.getDimensions();
		boolean animal = !type.builtInRegistryHolder().is(PEOPLE) && !type.builtInRegistryHolder().is(Corpses.SKELETON_CORPSES)
			&& RagdollShapes.of(type, dimensions.width(), dimensions.height()) != RagdollRig.Shape.HUMANOID;
		if (animal) {
			CorpseEntity frame = new CorpseEntity(Corpses.CORPSE, level);
			frame.snapTo(x, y, z, yaw, 0.0F);
			frame.setUp(look, CorpseKind.SKELETON, List.of(), 0);
			frame.setMissing(missing);
			finish(level, frame, charred);
			return;
		}
		Skeleton skeleton = EntityTypes.SKELETON.create(level, EntitySpawnReason.TRIGGERED);
		if (skeleton == null) {
			return;
		}
		skeleton.snapTo(x, y, z, yaw, 0.0F);
		float scale = Mth.clamp(height / SKELETON_HEIGHT, 0.3F, 3.0F);
		AttributeInstance size = skeleton.getAttribute(Attributes.SCALE);
		if (size != null && Math.abs(scale - 1.0F) > 0.01F) {
			size.setBaseValue(scale);
		}
		CorpseEntity bones = new CorpseEntity(Corpses.CORPSE, level);
		bones.snapTo(x, y, z, yaw, 0.0F);
		bones.setUp(Corpses.look(skeleton), CorpseKind.SKELETON, List.of(), 0);
		RandomSource random = level.getRandom();
		RagdollRig rig = RagdollShapes.rig(EntityTypes.SKELETON, 0.6F * scale, SKELETON_HEIGHT * scale);
		bones.startRagdoll(RagdollBody.lying(rig, x, y, z, yaw, random.nextBoolean(), random.nextLong()));
		bones.setMissing(missing);
		finish(level, bones, charred);
	}

	private static void finish(ServerLevel level, CorpseEntity bones, boolean charred) {
		bones.setWear(Wear.withFlag(charred ? Wear.with(0, Wear.CHAR, Wear.LEVELS) : 0, Wear.FRAME_BIT, true));
		if (charred) {
			bones.addTag(TAG);
		}
		level.addFreshEntity(bones);
	}

	static void collect(ServerLevel level, CorpseEntity frame, Player player) {
		if (frame.isRemoved()) {
			return;
		}
		var type = frame.sourceType();
		var id = type == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(type);
		ItemStack stack = id != null && Skeletons.ANIMALS.containsKey(id) ? Skeletons.frame(id)
			: new ItemStack(Items.BONE, 1 + level.getRandom().nextInt(CorpseEntity.CARCASS_BONES));
		if (stack.is(Items.BONE) && type != null && type.builtInRegistryHolder().is(Corpses.GIANT_CARCASSES)) {
			stack.grow(2 + level.getRandom().nextInt(CorpseEntity.GIANT_BONES));
		}
		if (!player.getInventory().add(stack)) {
			frame.spawnAtLocation(level, stack, 0.3F);
		}
		frame.discard();
	}

	/** The scale a body's look was drawn at ({@code minecraft:scale}'s base, kept in the look), 1 if none. */
	static float lookScale(String look) {
		CompoundTag tag = CorpseEntity.parse(look);
		if (tag == null) {
			return 1.0F;
		}
		for (Tag entry : tag.getListOrEmpty("attributes")) {
			if (entry instanceof CompoundTag attribute && attribute.getStringOr("id", "").equals("minecraft:scale")) {
				return (float) attribute.getDoubleOr("base", 1.0);
			}
		}
		return 1.0F;
	}

	/** A right click on charred bones: a piece picked out of them, and the last of them crumbles. */
	static void pick(ServerLevel level, CorpseEntity bones, Player player) {
		RandomSource random = level.getRandom();
		float roll = random.nextFloat();
		ItemStack piece = roll < CHARCOAL ? new ItemStack(Items.CHARCOAL)
			: roll < CHARCOAL + BONE ? new ItemStack(Items.BONE) : new ItemStack(Corpses.ASH_PILE.asItem());
		if (!player.getInventory().add(piece)) {
			bones.spawnAtLocation(level, piece, 0.3F);
		}
		level.sendParticles(ParticleTypes.ASH, bones.getX(), bones.getY() + 0.2, bones.getZ(), 10, 0.3, 0.1, 0.3, 0.02);
		level.sendParticles(ParticleTypes.SMOKE, bones.getX(), bones.getY() + 0.2, bones.getZ(), 3, 0.2, 0.05, 0.2, 0.01);
		level.playSound(null, bones.getX(), bones.getY(), bones.getZ(), SoundEvents.SKELETON_STEP, SoundSource.NEUTRAL, 0.7F,
			0.7F + random.nextFloat() * 0.2F);
		int taken = taken(bones) + 1;
		if (taken >= pieces(bones)) {
			level.sendParticles(ParticleTypes.ASH, bones.getX(), bones.getY() + 0.2, bones.getZ(), 30, 0.5, 0.15, 0.5, 0.03);
			level.sendParticles(ParticleTypes.WHITE_ASH, bones.getX(), bones.getY() + 0.2, bones.getZ(), 20, 0.5, 0.15, 0.5, 0.02);
			level.playSound(null, bones.getX(), bones.getY(), bones.getZ(), SoundEvents.SAND_BREAK, SoundSource.NEUTRAL, 1.0F, 1.2F);
			bones.discard();
			return;
		}
		bones.removeTag(TAKEN + (taken - 1));
		bones.addTag(TAKEN + taken);
	}

	private static int taken(CorpseEntity bones) {
		for (String tag : bones.entityTags()) {
			if (tag.startsWith(TAKEN)) {
				try {
					return Integer.parseInt(tag.substring(TAKEN.length()));
				} catch (NumberFormatException e) {
					return 0;
				}
			}
		}
		return 0;
	}

	/** How many picks these bones give: more for a bigger body. */
	private static int pieces(CorpseEntity bones) {
		return Mth.clamp(Math.round(PIECES * Math.max(lookScale(bones.look()), 1.0F)), PIECES, MOST_PIECES);
	}
}
