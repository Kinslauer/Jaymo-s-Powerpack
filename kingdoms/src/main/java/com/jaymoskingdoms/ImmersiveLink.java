package com.jaymoskingdoms;

import java.util.Optional;
import java.util.UUID;
import net.conczin.immersive_paintings.ImmersivePaintings;
import net.conczin.immersive_paintings.Painting;
import net.conczin.immersive_paintings.ServerPaintingManager;
import net.conczin.immersive_paintings.entity.ImmersivePaintingEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The only class that touches Immersive Paintings' own classes (GPL-3.0-only, by Conczin / Luke100000). Only
 * {@link ImmersiveArt} calls it, and only while the mod is loaded, so nothing here is looked up without it. Every
 * signature is vanilla, so a class that calls in never needs his classes to be checked.
 */
final class ImmersiveLink {
	private ImmersiveLink() {
	}

	private static String id(Identifier id) {
		return id.equals(ImmersivePaintings.NONE_LOCATION) ? "" : id.toString();
	}

	static String motive(HangingEntity picture) {
		return id(((ImmersivePaintingEntity)picture).getMotive());
	}

	static String frame(HangingEntity picture) {
		return id(((ImmersivePaintingEntity)picture).getFrame());
	}

	static String material(HangingEntity picture) {
		return id(((ImmersivePaintingEntity)picture).getMaterial());
	}

	static int depth(HangingEntity picture) {
		return ((ImmersivePaintingEntity)picture).getDepthOffset();
	}

	static int width(HangingEntity picture) {
		return ((ImmersivePaintingEntity)picture).getPaintingWidth();
	}

	static int height(HangingEntity picture) {
		return ((ImmersivePaintingEntity)picture).getPaintingHeight();
	}

	static Item item(HangingEntity picture) {
		return ((ImmersivePaintingEntity)picture).getItem();
	}

	static boolean graffiti(HangingEntity picture) {
		return ((ImmersivePaintingEntity)picture).isGraffiti();
	}

	/** Puts what {@code canvas} remembers (picture, frame, material, depth) back on {@code entity}, before it is hung. */
	static void restore(Entity entity, Artworks.Canvas canvas) {
		if (!(entity instanceof ImmersivePaintingEntity p)) {
			return;
		}
		if (canvas.painted()) {
			Identifier motive = Identifier.tryParse(canvas.motive());
			if (motive != null) {
				p.setMotive(motive);
			}
		}
		Identifier frame = canvas.frame().isEmpty() ? null : Identifier.tryParse(canvas.frame());
		if (frame != null) {
			p.setFrame(frame);
		}
		Identifier material = canvas.material().isEmpty() ? null : Identifier.tryParse(canvas.material());
		if (material != null) {
			p.setMaterial(material);
		}
		p.setDepthOffset(canvas.depth());
	}

	private static Optional<Painting> picture(MinecraftServer server, String motive) {
		Identifier id = Identifier.tryParse(motive);
		return id == null ? Optional.empty() : ServerPaintingManager.getPainting(server, id);
	}

	/** The size in blocks of uploaded picture {@code motive}, or null if the server doesn't know it. */
	static int @Nullable [] size(MinecraftServer server, String motive) {
		return picture(server, motive).map(p -> new int[] {Math.max(1, p.width()), Math.max(1, p.height())}).orElse(null);
	}

	/** Its name as its uploader gave it (blank if none). */
	static String name(MinecraftServer server, String motive) {
		return picture(server, motive).map(Painting::name).orElse("");
	}

	/** Who uploaded it, or null. */
	static @Nullable UUID author(MinecraftServer server, String motive) {
		return picture(server, motive).map(Painting::authorUUID).orElse(null);
	}

	/**
	 * A picture of {@code stack}'s kind at {@code pos}, facing {@code facing}, with what {@code canvas} remembers, if it fits
	 * there (not yet added to the level).
	 */
	static @Nullable HangingEntity create(ServerLevel level, ItemStack stack, BlockPos pos, Direction facing, Artworks.Canvas canvas) {
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(BuiltInRegistries.ITEM.getKey(stack.getItem()));
		if (!(type.create(level, EntitySpawnReason.SPAWN_ITEM_USE) instanceof ImmersivePaintingEntity p)) {
			return null;
		}
		p.setPos(pos);
		p.setDirection(facing, 0);
		restore(p, canvas);
		return p.survives() ? p : null;
	}
}
