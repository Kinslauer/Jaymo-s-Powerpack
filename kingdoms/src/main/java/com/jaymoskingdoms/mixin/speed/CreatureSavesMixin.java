package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.SpreadSave;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.Consumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The creatures' part of an autosave, a chunk at a time, for {@link SpreadSave}. */
@Mixin(PersistentEntitySectionManager.class)
abstract class CreatureSavesMixin<T extends EntityAccess> implements SpreadSave.Creatures {
	@Shadow
	@Final
	private EntitySectionStorage<T> sectionStorage;
	@Shadow
	@Final
	private Long2ObjectMap<Visibility> chunkVisibility;

	@Shadow
	private LongSet getAllChunksToSave() {
		throw new AssertionError();
	}

	@Shadow
	private boolean processChunkUnload(long chunkKey) {
		throw new AssertionError();
	}

	@Shadow
	private boolean storeChunkSections(long chunkPos, Consumer<T> savedEntityVisitor) {
		throw new AssertionError();
	}

	@Override
	public LongLinkedOpenHashSet jaymoskingdoms$all() {
		return new LongLinkedOpenHashSet(this.getAllChunksToSave());
	}

	@Override
	public void jaymoskingdoms$saveOne(long chunk) {
		if (this.chunkVisibility.get(chunk) == Visibility.HIDDEN) {
			this.processChunkUnload(chunk);
		} else {
			this.storeChunkSections(chunk, e -> {
			});
		}
	}

	@Override
	public void jaymoskingdoms$saving(@Nullable LongLinkedOpenHashSet left) {
		((SpreadSave.Moves) this.sectionStorage).jaymoskingdoms$tell(left);
	}
}
