package vn.persistentballistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class BlockHpData extends SavedData {
   public static final String DATA_KEY = "persistent_ballistics_damaged_blocks_v1";
   /** Kept in the level's data in the original's own NBT layout (a "blocks" list), so the codec only wraps load and save. */
   static final Codec<BlockHpData> CODEC = CompoundTag.CODEC.xmap(BlockHpData::load, data -> data.save(new CompoundTag()));
   static final SavedDataType<BlockHpData> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath("taczoverhaul", DATA_KEY), BlockHpData::new, CODEC, null);
   private final Map<Long, BlockHpData.Wound> wounds = new HashMap<>();
   private final Map<Long, Set<Long>> chunkIndex = new HashMap<>();

   private static long chunkKey(int var0, int var1) {
      return (long)var0 << 32 ^ var1 & 4294967295L;
   }

   private void index(long var1) {
      BlockPos var3 = BlockPos.of(var1);
      this.chunkIndex.computeIfAbsent(chunkKey(var3.getX() >> 4, var3.getZ() >> 4), var0 -> new HashSet<>()).add(var1);
   }

   private void deindex(long var1) {
      BlockPos var3 = BlockPos.of(var1);
      long var4 = chunkKey(var3.getX() >> 4, var3.getZ() >> 4);
      Set var6 = this.chunkIndex.get(var4);
      if (var6 != null) {
         var6.remove(var1);
         if (var6.isEmpty()) {
            this.chunkIndex.remove(var4);
         }
      }
   }

   public List<Entry<Long, BlockHpData.Wound>> inChunk(int var1, int var2) {
      ArrayList var3 = new ArrayList();

      for (Long var5 : this.chunkIndex.getOrDefault(chunkKey(var1, var2), Set.of())) {
         BlockHpData.Wound var6 = this.wounds.get(var5);
         if (var6 != null) {
            var3.add(Map.entry(var5, var6));
         }
      }

      return var3;
   }

   public static BlockHpData load(CompoundTag var0) {
      BlockHpData var1 = new BlockHpData();
      ListTag var2 = var0.getListOrEmpty("blocks");

      for (int var3 = 0; var3 < var2.size(); var3++) {
         CompoundTag var4 = var2.getCompoundOrEmpty(var3);
         String var5 = var4.getStringOr("state", "");
         int var6 = var4.getIntOr("max", 0);
         int var7 = var4.getIntOr("hp", 0);
         if (!var5.isEmpty() && var6 > 0 && var7 > 0 && var7 < var6) {
            long var8 = var4.getLongOr("pos", 0L);
            var1.wounds.put(var8, new BlockHpData.Wound(var5, var6, var7));
            var1.index(var8);
         }
      }

      return var1;
   }

   public static BlockHpData get(ServerLevel var0) {
      return var0.getDataStorage().computeIfAbsent(TYPE);
   }

   public BlockHpData.Wound get(BlockPos var1) {
      return this.wounds.get(var1.asLong());
   }

   public BlockHpData.Wound damage(BlockPos var1, String var2, int var3, int var4) {
      long var5 = var1.asLong();
      BlockHpData.Wound var7 = this.wounds.get(var5);
      if (var7 == null || !var7.state.equals(var2)) {
         var7 = new BlockHpData.Wound(var2, var3, var3);
      } else if (var7.maxHp != var3) {
         int var8 = Math.max(1, Math.min(var3 - 1, (int)Math.round((double)var3 * var7.hp / Math.max(1, var7.maxHp))));
         var7 = new BlockHpData.Wound(var2, var3, var8);
      }

      var7.hp = Math.max(0, var7.hp - Math.max(1, var4));
      if (var7.hp > 0) {
         this.wounds.put(var5, var7);
         this.index(var5);
      } else {
         this.wounds.remove(var5);
         this.deindex(var5);
      }

      this.setDirty();
      return var7;
   }

   public boolean clear(BlockPos var1) {
      if (this.wounds.remove(var1.asLong()) != null) {
         this.deindex(var1.asLong());
         this.setDirty();
         return true;
      } else {
         return false;
      }
   }

   public Iterable<Entry<Long, BlockHpData.Wound>> entries() {
      return this.wounds.entrySet();
   }

   public int count() {
      return this.wounds.size();
   }

   public CompoundTag save(CompoundTag var1) {
      ListTag var2 = new ListTag();

      for (Entry<Long, BlockHpData.Wound> var4 : this.wounds.entrySet()) {
         BlockHpData.Wound var5 = (BlockHpData.Wound)var4.getValue();
         if (var5.hp > 0 && var5.hp < var5.maxHp) {
            CompoundTag var6 = new CompoundTag();
            var6.putLong("pos", (Long)var4.getKey());
            var6.putString("state", var5.state);
            var6.putInt("max", var5.maxHp);
            var6.putInt("hp", var5.hp);
            var2.add(var2.size(), var6);
         }
      }

      var1.put("blocks", var2);
      return var1;
   }

   public static final class Wound {
      public final String state;
      public final int maxHp;
      public int hp;

      public Wound(String var1, int var2, int var3) {
         this.state = var1;
         this.maxHp = var2;
         this.hp = var3;
      }
   }
}
