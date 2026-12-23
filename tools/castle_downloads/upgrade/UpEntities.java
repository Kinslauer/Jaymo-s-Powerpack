// Brings the entity chunks pick.py split out up to the game's current format with its own fixer (../README.md).
import java.nio.file.*;
import java.io.*;
import net.minecraft.nbt.*;
public class UpEntities {
  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    var fixer = net.minecraft.util.datafix.DataFixers.getDataFixer();
    int target = net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version();
    Path in = Path.of(a[0]), out = Path.of(a[1]); Files.createDirectories(out);
    int n = 0, bad = 0;
    try (var s = Files.list(in)) {
      for (Path p : s.toList()) {
        CompoundTag tag;
        try (var din = new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))) { tag = NbtIo.read(din, NbtAccounter.unlimitedHeap()); }
        int v = NbtUtils.getDataVersion(tag, 99);
        CompoundTag ctx = new CompoundTag(); ctx.putString("dimension", "minecraft:overworld"); ctx.putString("generator", "minecraft:noise");
        tag.put("__context", ctx);
        try {
          tag = net.minecraft.util.datafix.DataFixTypes.ENTITY_CHUNK.update(fixer, tag, v, target);
          tag.remove("__context"); NbtUtils.addDataVersion(tag, target);
          try (var dout = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(out.resolve(p.getFileName()))))) { NbtIo.write(tag, dout); }
          n++;
        } catch (Exception e) { bad++; if (bad < 3) e.printStackTrace(); }
      }
    }
    System.out.println("upgraded " + n + " failed " + bad + " to " + target);
  }
}
