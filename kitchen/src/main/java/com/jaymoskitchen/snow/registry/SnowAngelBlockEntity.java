package com.jaymoskitchen.snow.registry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.AngelShape;

public class SnowAngelBlockEntity
extends BlockEntity {
    public static final int MAX = 4;
    private final List<AngelShape.Angel> angels = new ArrayList<AngelShape.Angel>();
    private static final AtomicInteger VERSIONS = new AtomicInteger();
    private int version;

    public SnowAngelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.SNOW_ANGEL_ENTITY, pos, state);
    }

    public List<AngelShape.Angel> angels() {
        return this.angels;
    }

    public int version() {
        return this.version;
    }

    public void put(AngelShape.Angel angel) {
        this.angels.removeIf(a -> a.seed() == angel.seed());
        this.angels.add(angel);
        while (this.angels.size() > 4) {
            this.angels.removeFirst();
        }
        this.changed();
    }

    public boolean has(long seed) {
        for (AngelShape.Angel a : this.angels) {
            if (a.seed() != seed) continue;
            return true;
        }
        return false;
    }

    private void changed() {
        this.version = VERSIONS.incrementAndGet();
        this.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = this.getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, 3);
        }
    }

    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.angels.clear();
        for (AngelShape.Angel a : view.listOrEmpty("angels", AngelShape.Angel.CODEC)) {
            this.angels.add(a);
        }
        this.version = VERSIONS.incrementAndGet();
    }

    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        ValueOutput.TypedOutputList list = view.list("angels", AngelShape.Angel.CODEC);
        for (AngelShape.Angel a : this.angels) {
            list.add(a);
        }
    }

    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create((BlockEntity)this);
    }

    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }
}

