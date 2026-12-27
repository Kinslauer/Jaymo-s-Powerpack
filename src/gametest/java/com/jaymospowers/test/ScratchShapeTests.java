package com.jaymospowers.test;

import java.io.InputStream;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Scratch, not for merging: writes the shapes of the world-making classes to the log. */
public class ScratchShapeTests {
	private static final String L = "net.minecraft.world.level.";
	private static final String[] SHAPES = {L + "chunk.ChunkGenerator", L + "levelgen.NoiseBasedChunkGenerator", L + "biome.BiomeSource", L + "biome.BiomeResolver",
		L + "biome.BiomeManager", L + "biome.BiomeManager$NoiseBiomeSource", L + "StructureManager", L + "chunk.ProtoChunk", L + "chunk.ChunkAccess",
		L + "chunk.LevelChunkSection", L + "chunk.PalettedContainerFactory", L + "levelgen.WorldGenerationContext", L + "levelgen.VerticalAnchor",
		L + "levelgen.VerticalAnchor$Absolute", L + "levelgen.VerticalAnchor$BelowTop", L + "levelgen.RandomState", L + "levelgen.blending.Blender",
		L + "chunk.storage.RegionFileStorage", L + "chunk.storage.IOWorker", L + "chunk.storage.SimpleRegionStorage", L + "chunk.storage.SectionStorage",
		L + "chunk.storage.EntityStorage", "net.minecraft.server.level.ChunkMap", "net.minecraft.server.level.WorldGenRegion", L + "levelgen.FlatLevelSource",
		L + "levelgen.structure.StructureCheck", L + "chunk.status.ChunkStatusTasks", L + "levelgen.Heightmap", L + "NoiseColumn", L + "levelgen.WorldGenSettings",
		L + "chunk.ChunkGeneratorStructureState", L + "biome.Climate$Sampler"};
	private static final String[][] BODIES = {{L + "chunk.ChunkGenerator", "createBiomes", "doCreateBiomes", "applyBiomeDecoration", "createStructures", "createReferences", "getWritableArea"},
		{L + "levelgen.NoiseBasedChunkGenerator", "createBiomes", "doCreateBiomes", "fillFromNoise", "doFill", "buildSurface", "applyCarvers", "buildTerrain", "createNoiseChunk", "getBaseHeight", "iterateNoiseColumn"},
		{L + "levelgen.FlatLevelSource", "fillFromNoise", "createState", "getBaseColumn"}, {L + "chunk.ChunkAccess", "fillBiomesFromNoise"},
		{L + "chunk.status.ChunkStatusTasks", "*"}, {L + "chunk.storage.RegionFileStorage", "getRegionFile", "read", "write"},
		{L + "biome.BiomeSource", "*"}, {"net.minecraft.server.level.ChunkMap", "<init>", "save", "readChunk", "scheduleChunkLoad"}};

	@GameTest
	public void shapes(GameTestHelper helper) throws Exception {
		for (String name : SHAPES) {
			Class<?> c;
			try {
				c = Class.forName(name);
			} catch (ClassNotFoundException e) {
				System.out.println("SHAPE none " + name);
				continue;
			}
			System.out.println("SHAPE class " + c.toGenericString() + " extends " + c.getGenericSuperclass() + " " + Arrays.toString(c.getInterfaces()));
			for (var f : c.getDeclaredFields()) {
				System.out.println("SHAPE   f " + f.toGenericString());
			}
			for (var k : c.getDeclaredConstructors()) {
				System.out.println("SHAPE   c " + k.toGenericString());
			}
			for (var m : c.getDeclaredMethods()) {
				if ((m.getModifiers() & Opcodes.ACC_SYNTHETIC) == 0 && !m.getName().contains("$")) {
					System.out.println("SHAPE   m " + Modifier.toString(m.getModifiers()) + " " + m.toGenericString());
				}
			}
		}
		for (String[] body : BODIES) {
			try (InputStream in = Class.forName(body[0]).getClassLoader().getResourceAsStream(body[0].replace('.', '/') + ".class")) {
				if (in == null) {
					System.out.println("SHAPE nobody " + body[0]);
					continue;
				}
				new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
					@Override
					public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] thrown) {
						boolean wanted = Arrays.asList(body).contains("*");
						for (int i = 1; i < body.length; i++) {
							wanted |= name.equals(body[i]) || name.startsWith("lambda$" + body[i] + "$");
						}
						if (!wanted) {
							return null;
						}
						System.out.println("SHAPE calls " + body[0] + "." + name + desc);
						return new MethodVisitor(Opcodes.ASM9) {
							@Override
							public void visitMethodInsn(int op, String owner, String method, String d, boolean itf) {
								System.out.println("SHAPE     > " + owner.substring(owner.lastIndexOf('/') + 1) + "." + method + d);
							}
						};
					}
				}, 0);
			}
		}
		helper.succeed();
	}
}
