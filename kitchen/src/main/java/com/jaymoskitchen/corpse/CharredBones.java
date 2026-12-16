package com.jaymoskitchen.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.butchery.Skeletons;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-13): "when bodies burn out, their charred skeleton should remain, after the shrunken ashes are kicked away
 * ... the ash piles and full skeleton will sell the effect, and you can right click the charred bones for a chance at
 * charcoal, bones, or ash." A body that burns out leaves, once its ashes are scattered ({@code CorpseEntity#scatterAshes}),
 * its whole skeleton lying where it lay, charred black ({@link Wear#CHAR}), marked {@link #TAG}. Only bodies with a skeleton
 * to leave ({@link #hasSkeleton}): people (anything built like one, {@link #PEOPLE}, players and the walking dead; not a
 * skeleton, which leaves its bones in the ash as before) and the animals with a skeleton model ({@link Skeletons#ANIMALS}),
 * whose frame is drawn lying on its side.
 * <p>
 * Charred bones never get up, never catch fire again and have nothing to search. Each right click picks a piece out of them
 * ({@link #pick}): charcoal ({@link #CHARCOAL}), a bone ({@link #BONE}) or a pinch of ash (the rest), until
 * {@link #PIECES} (a big body's more) are taken and the last of them crumbles away. Jaymo's Powers' vaporizing leaves
 * the same bones when it burns a body through ({@link #VAPORIZED_TAG}) or burns its trunk away ({@link #VAPOR}): no corpse,
 * its gear loose, its skeleton where it stood. A body dying any other way by fire keeps its corpse, which burns out as above.
 * <p>
 * Butchered to the bone ({@link #butchered}), the same animals and people leave their unburned frame ({@link Wear#FRAME_BIT}),
 * which a right click picks up ({@link #collect}): an animal's frame bones for a bone stand, a person's a few bones.
 */
public final class CharredBones {
	/** On the skeleton left by a burned-out body. */
	public static final String TAG = "jaymoskitchen.charred_bones";
	/** Jaymo's Powers puts this on a body vaporized through (every part singed): it leaves charred bones and no corpse. */
	public static final String VAPORIZED_TAG = "jaymospowers_singed_all";
	/**
	 * Jaymo's Powers puts this on a body whose trunk was vaporized ({@code Vaporize#TAG}): no corpse, and the game's own death
	 * is left to play out as the unmaking ({@link #VAPOR_TICKS}), so its skeleton is laid once that's done.
	 */
	public static final String VAPOR = "jaymospowers_vaporized";
	/** How long Jaymo's Powers' unmaking plays on the dying body (its {@code Vaporize#TICKS}). */
	static final int VAPOR_TICKS = 20;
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
	/** How far below a hook a frame taken off it is let down to find the floor (blocks). */
	static final int HOOK_DROP = 8;

	/** A vaporized body's skeleton, to be laid once its unmaking has played ({@link #VAPOR_TICKS}). */
	private record Pending(ServerLevel level, long at, double x, double y, double z, float yaw, float height, EntityType<?> type,
			String look) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	private CharredBones() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (PENDING.isEmpty()) {
				return;
			}
			for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
				Pending p = it.next();
				if (p.level().getGameTime() >= p.at()) {
					it.remove();
					lay(p.level(), p.x(), p.y(), p.z(), p.yaw(), p.height(), p.type(), p.look(), true, 0);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
	}

	/** Whether {@code corpse} is a burned body's charred bones. */
	public static boolean is(CorpseEntity corpse) {
		return corpse.entityTags().contains(TAG);
	}

	/** Whether {@code mob} was vaporized (Jaymo's Powers): it leaves its charred skeleton, if it has one, and no corpse. */
	public static boolean vaporized(LivingEntity mob) {
		return mob.entityTags().contains(VAPOR) || mob.entityTags().contains(VAPORIZED_TAG);
	}

	/** Whether a body of {@code type} has a skeleton to leave: people, and the animals with a skeleton model. */
	static boolean hasSkeleton(@Nullable EntityType<?> type) {
		if (type == null || Corpses.isMachine(type)) {
			return false;
		}
		if (type == EntityTypes.PLAYER || type.builtInRegistryHolder().is(PEOPLE) || type.builtInRegistryHolder().is(Corpses.SKELETON_CORPSES)) {
			return true;
		}
		return Skeletons.ANIMALS.containsKey(BuiltInRegistries.ENTITY_TYPE.getKey(type));
	}

	/** A vaporized {@code mob} (see {@link #vaporized}) dies: its charred skeleton where it stood, after the unmaking if it plays. */
	public static void fromDeath(ServerLevel level, LivingEntity mob) {
		EntityType<?> type = mob.getType();
		if (!hasSkeleton(type)) {
			return;
		}
		float height = mob.getDimensions(Pose.STANDING).height();
		String look = Corpses.look(mob);
		if (mob.entityTags().contains(VAPOR)) {
			PENDING.add(new Pending(level, level.getGameTime() + VAPOR_TICKS, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, height,
				type, look));
		} else {
			lay(level, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, height, type, look, true, 0);
		}
	}

	/**
	 * The ashes of {@code burned} (a burned-out body, as they're scattered) leave its skeleton lying where it lay, as tall
	 * as it was, its head the way its head was.
	 */
	static void leave(ServerLevel level, CorpseEntity burned) {
		if (!is(burned) && !burned.isInLava() && burned.kind() != CorpseKind.SKELETON) {
			remains(level, burned, true);
		}
	}

	/** {@code body} is butchered to the bone: it's gone, and its frame is left where it was (let down to the floor off a hook). */
	static void butchered(ServerLevel level, CorpseEntity body) {
		if (!body.isRemoved()) {
			remains(level, body, false);
			body.discard();
		}
	}

	private static void remains(ServerLevel level, CorpseEntity body, boolean charred) {
		EntityType<?> type = body.isPlayerCorpse() ? EntityTypes.PLAYER : body.sourceType();
		if (type == null || !hasSkeleton(type)) {
			return;
		}
		double y = body.getY();
		if (body.onHook()) {
			// off the hook: down to the floor under it
			BlockPos.MutableBlockPos pos = BlockPos.containing(body.getX(), y, body.getZ()).mutable();
			for (int i = 0; i < HOOK_DROP && pos.getY() > level.getMinY()
					&& level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty(); i++) {
				pos.move(0, -1, 0);
			}
			y = pos.getY();
		}
		lay(level, body.getX(), y, body.getZ(), body.getYRot(), type.getDimensions().height() * lookScale(body.look()), type,
			body.look(), charred, body.missing());
	}

	/**
	 * Lays a skeleton {@code height} blocks tall at {@code x}, {@code y}, {@code z}, its head toward {@code yaw}: an animal's
	 * frame (drawn from its bone stand model), or a person's skeleton as a ragdoll; charred, or bare from butchering.
	 */
	private static void lay(ServerLevel level, double x, double y, double z, float yaw, float height,
			EntityType<?> type, String look, boolean charred, int missing) {
		if (Skeletons.ANIMALS.containsKey(BuiltInRegistries.ENTITY_TYPE.getKey(type))) {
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
