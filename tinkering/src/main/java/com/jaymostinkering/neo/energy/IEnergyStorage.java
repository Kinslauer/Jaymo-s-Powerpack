package com.jaymostinkering.neo.energy;

/**
 * Stored energy, as NeoForge's IEnergyStorage. Nothing else in the pack uses Forge-style energy on Fabric, so Tinkers'
 * tools only offer it to each other.
 */
public interface IEnergyStorage {
  int receiveEnergy(int toReceive, boolean simulate);

  int extractEnergy(int toExtract, boolean simulate);

  int getEnergyStored();

  int getMaxEnergyStored();

  boolean canExtract();

  boolean canReceive();
}
