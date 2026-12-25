package com.jaymostinkering.neo.transfer;

import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;

/** Opens a Fabric transaction from NeoForge-style code, nesting inside one that is already open on this thread. */
final class TransactionHelper {
  private TransactionHelper() {}

  static Transaction open() {
    return Transaction.isOpen() ? Transaction.getCurrentUnsafe().openNested() : Transaction.openOuter();
  }
}
