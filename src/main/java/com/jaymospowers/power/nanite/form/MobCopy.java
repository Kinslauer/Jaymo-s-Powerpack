package com.jaymospowers.power.nanite.form;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The body copying a mob: what kind it is, how big (a baby or grown), and how it looks (its color,
 * pattern or breed, and its name tag if it had one). The hitbox is the mob's own box.
 *
 * @param type   the kind of mob
 * @param baby   copied from a baby
 * @param width  the hitbox, as the copied mob had it
 * @param height (blocks)
 * @param eye    eye height (where your view sits)
 * @param looks  what makes this one look like itself: its variant, color, collar, name...
 * @param extra  the rest of its look that the game keeps in its saved data: a villager's job, a sheared sheep, a charged
 *               creeper, a slime's size, a panda's genes, a goat's horns, a snow golem's pumpkin, what an enderman carries
 */
public record MobCopy(EntityType<?> type, boolean baby, float width, float height, float eye, DataComponentPatch looks, CompoundTag extra) {
	/** Numbers for stand-ins (see {@link #makeStandIn}): negative, so never a real entity's. */
	private static final java.util.concurrent.atomic.AtomicInteger STAND_IN_IDS = new java.util.concurrent.atomic.AtomicInteger(-1000);

	/** The biggest mob the body can copy (the iron golem and the warden fit; ghasts, ravagers and bosses don't). */
	public static final float MAX_WIDTH = 1.5F;
	public static final float MAX_HEIGHT = 3.0F;

	public static final Codec<MobCopy> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		BuiltInRegistries.ENTITY_TYPE.byNameCodec().fieldOf("type").forGetter(MobCopy::type),
		Codec.BOOL.optionalFieldOf("baby", false).forGetter(MobCopy::baby),
		Codec.FLOAT.fieldOf("width").forGetter(MobCopy::width),
		Codec.FLOAT.fieldOf("height").forGetter(MobCopy::height),
		Codec.FLOAT.fieldOf("eye").forGetter(MobCopy::eye),
		DataComponentPatch.CODEC.optionalFieldOf("looks", DataComponentPatch.EMPTY).forGetter(MobCopy::looks),
		CompoundTag.CODEC.optionalFieldOf("extra", new CompoundTag()).forGetter(MobCopy::extra)
	).apply(instance, MobCopy::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, MobCopy> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.registry(Registries.ENTITY_TYPE), MobCopy::type,
		ByteBufCodecs.BOOL, MobCopy::baby,
		ByteBufCodecs.FLOAT, MobCopy::width,
		ByteBufCodecs.FLOAT, MobCopy::height,
		ByteBufCodecs.FLOAT, MobCopy::eye,
		DataComponentPatch.STREAM_CODEC, MobCopy::looks,
		ByteBufCodecs.COMPOUND_TAG, MobCopy::extra,
		MobCopy::new
	);

	/** The parts of a mob's saved data that only change how it looks (all small; nothing about where it is or what it owns). */
	private static final List<String> LOOK_KEYS = List.of(
		"VillagerData", "Sheared", "powered", "Size", "size", "MainGene", "HiddenGene", "HasLeftHorn", "HasRightHorn", "Pumpkin", "carriedBlockState"
	);

	/** The hitbox while copying (the same on both sides, so moving around agrees). */
	public EntityDimensions dimensions() {
		return EntityDimensions.fixed(this.width, this.height).withEyeHeight(this.eye);
	}

	/**
	 * Can the body copy this? Mobs only (not players, mannequins or armor stands), alive, and no bigger
	 * than an iron golem. Bosses never.
	 */
	public static boolean copyable(final Entity entity) {
		if (!(entity instanceof Mob mob) || !mob.isAlive() || entity instanceof EnderDragon || entity instanceof WitherBoss) {
			return false;
		}
		final EntityDimensions size = mob.getDimensions(Pose.STANDING);
		return size.width() <= MAX_WIDTH && size.height() <= MAX_HEIGHT && size.width() > 0.05F && size.height() > 0.05F;
	}

	/** A copy of this mob as it looks right now. */
	public static MobCopy of(final Mob mob) {
		final EntityDimensions size = mob.getDimensions(Pose.STANDING);
		final DataComponentPatch.Builder looks = DataComponentPatch.builder();
		for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
			if (type != DataComponents.CUSTOM_DATA && !type.isTransient()) {
				copyLook(mob, type, looks);
			}
		}
		return new MobCopy(mob.getType(), mob.isBaby(), size.width(), size.height(), size.eyeHeight(), looks.build(), lookData(mob));
	}

	/** The look-only parts of the mob's saved data (see {@link #LOOK_KEYS}). */
	private static CompoundTag lookData(final Mob mob) {
		final CompoundTag extra = new CompoundTag();
		try {
			final TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, mob.registryAccess());
			mob.saveWithoutId(output);
			final CompoundTag saved = output.buildResult();
			for (String key : LOOK_KEYS) {
				final Tag value = saved.get(key);
				if (value != null) {
					extra.put(key, value.copy());
				}
			}
		} catch (RuntimeException e) {
			// a mob that won't save: it just gets its kind's usual look
		}
		return extra;
	}

	private static <T> void copyLook(final Mob mob, final DataComponentType<T> type, final DataComponentPatch.Builder looks) {
		final T value = mob.get(type);
		if (value != null) {
			looks.set(type, value);
		}
	}

	/**
	 * A stand-in for the copied mob that's never added to the world: it gives the copy its sounds,
	 * and (on your screen) is what gets drawn once the change has finished. Null if it can't be made.
	 */
	public @Nullable Mob makeStandIn(final Level level) {
		final Entity made = this.type.create(level, EntitySpawnReason.LOAD);
		if (!(made instanceof Mob mob)) {
			return null;
		}
		// an entity only gets its number when it joins a world, and a lot of the game asks for it (it's how entities
		// are told apart): a stand-in gets one from a separate, negative range, so it can never be mistaken for a real one
		mob.setId(STAND_IN_IDS.getAndDecrement());
		if (!this.extra.isEmpty()) {
			try {
				mob.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), this.extra));
			} catch (RuntimeException e) {
				// couldn't take that look: the kind's usual one will do
			}
		}
		mob.setBaby(this.baby);
		for (TypedDataComponent<?> look : this.looks.split().added()) {
			applyLook(mob, look);
		}
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		return mob;
	}

	private static <T> void applyLook(final Mob mob, final TypedDataComponent<T> look) {
		mob.setComponent(look.type(), look.value());
	}

	/** The copy's name tag (a named mob's name), if it had one. */
	public Optional<net.minecraft.network.chat.Component> name() {
		final DataComponentPatch.SplitResult split = this.looks.split();
		return Optional.ofNullable(split.added().get(DataComponents.CUSTOM_NAME));
	}
}
