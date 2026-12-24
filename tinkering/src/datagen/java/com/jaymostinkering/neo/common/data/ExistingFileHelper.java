package com.jaymostinkering.neo.common.data;

/**
 * NeoForge's helper for checking that files a data generator refers to exist. Fabric's data generator has no such
 * check, so this carries nothing; it is here so the generators keep their constructors.
 */
public final class ExistingFileHelper {
  public static final ExistingFileHelper INSTANCE = new ExistingFileHelper();

  private ExistingFileHelper() {}
}
